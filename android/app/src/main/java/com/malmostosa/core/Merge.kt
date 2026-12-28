package com.malmostosa.core

/**
 * Port of merge.py: merges Instagram exports into one history, so a later export can cover just the last month.
 *  - chats are keyed by the number at the end of their export folder ("giulia.rx_123" -> "123"): the username in
 *    front can change, the number is the conversation;
 *  - a message counts once across exports; within one export nothing is collapsed (two photos sent in the same
 *    millisecond are two messages);
 *  - "mine" is decided when a message is imported, so a later change of my display name doesn't matter;
 *  - follower snapshots are taken only from exports that look complete.
 */
object Merge {
    const val PARTIAL_RATIO = 0.7   // a follower list shorter than 70% of the previous one: probably a date-limited export
    private val KEY = Regex("_(\\d+)$")

    fun threadKey(folder: String) = KEY.find(folder)?.groupValues?.get(1) ?: folder

    /** Same message in two exports: same instant, same text, same kind. The sender is left out: display names change. */
    private data class MsgKey(val ts: Long, val text: String?, val share: Boolean, val story: Boolean)
    private fun key(m: Msg) = MsgKey(m.ts, m.text, m.share, m.story)

    /** moved: screenshot-only chat id -> the export chat it became (links and labels follow it). */
    data class Result(val data: ExportData, val report: ImportReport, val moved: Map<String, String> = emptyMap())

    /** The owner is in every thread. With few threads counts tie, so a name known from earlier imports wins. */
    fun detectMe(raw: ExportParser.RawExport, known: List<String>): String? {
        val counts = LinkedHashMap<String, Int>()
        raw.threads.values.forEach { t -> t.participants.forEach { counts[it] = (counts[it] ?: 0) + 1 } }
        val max = counts.values.maxOrNull() ?: return null
        known.asReversed().firstOrNull { counts[it] == max }?.let { return it }
        return counts.entries.first { it.value == max }.key
    }

    /** Per key keep max(old copies, new copies), newer copies first (they carry reactions added since), then a
     *  stable sort by time. Identical to merge.py, so the order never depends on hashing. */
    private fun mergeMessages(old: List<Msg>, new: List<Msg>): Pair<List<Msg>, Int> {
        val newCount = new.groupingBy(::key).eachCount()
        val oldCount = old.groupingBy(::key).eachCount()
        val seen = HashMap<MsgKey, Int>()
        val out = ArrayList(new)
        for (m in old) {
            val k = key(m)
            val s = (seen[k] ?: 0) + 1
            seen[k] = s
            if (s > (newCount[k] ?: 0)) out.add(m)
        }
        out.sortBy { it.ts }
        return out to newCount.entries.sumOf { (k, c) -> maxOf(0, c - (oldCount[k] ?: 0)) }
    }

    private fun sameText(a: Msg) = Triple(a.mine, a.share, a.text?.let(Shot::plain))

    /** Old minute-precise copies of messages the new import has precisely are dropped; new minute-precise messages
     *  already stored (either way) are skipped. Same sender, same text (punctuation aside), within a minute. */
    private fun acrossFormats(old: List<Msg>, new: List<Msg>): Pair<List<Msg>, List<Msg>> {
        if (old.none { it.coarse } && new.none { it.coarse }) return old to new
        fun index(ms: List<Msg>) = ms.groupBy(::sameText).mapValues { (_, v) -> v.map { it.ts } }
        val newFine = index(new.filter { !it.coarse })
        fun near(ix: Map<Triple<Boolean, Boolean, String?>, List<Long>>, m: Msg) = ix[sameText(m)]?.any { kotlin.math.abs(it - m.ts) < 60_000 } == true
        val keptOld = old.filterNot { it.coarse && near(newFine, it) }
        val oldAll = index(keptOld)
        val keptNew = new.filterNot { it.coarse && oldAll[sameText(it)]?.any { t -> kotlin.math.abs(t - it.ts) < 60_000 && t != it.ts } == true }
        return keptOld to keptNew
    }

    fun merge(old: ExportData?, raw: ExportParser.RawExport, sources: List<String>, nowMs: Long): Result {
        val meNames = old?.meNames.orEmpty().toMutableList()
        val me = detectMe(raw, meNames) ?: old?.me
        if (me != null && me !in meNames) meNames.add(me)
        val chats = LinkedHashMap<String, Chat>().apply { old?.chats?.forEach { put(it.id, it) } }
        val otherThreads = old?.otherThreads.orEmpty().toMutableSet()
        var newMessages = 0; var newChats = 0; var renamed = 0

        for ((folder, t) in raw.threads) {
            val k = threadKey(folder)
            if (k !in chats && k !in otherThreads) newChats++
            val others = (t.participants - setOfNotNull(me)).sorted()
            if (others.size != 1) {   // a group: counted, its messages aren't used
                chats.remove(k); otherThreads.add(k)
                continue
            }
            val msgs = t.messages.map { m ->
                val mineRx = m.reactors.count { it == me }
                val emo = m.reactors.indices.groupBy { i -> m.reactors[i] == me }.mapValues { (_, ix) -> ix.mapNotNull { m.emojis.getOrNull(it) }.joinToString("") }
                Msg(mine = m.sender == me, ts = m.ts, text = m.text, share = m.share, story = m.story, theirRx = m.reactors.size - mineRx, myRx = mineRx,
                    media = m.media, callSec = m.callSec, link = m.link, theirEmoji = emo[false].orEmpty(), myEmoji = emo[true].orEmpty(), coarse = m.coarse)
            }
            val prev = chats[k]
            // HTML exports may name the folder with the number only: then the username part is not news
            val name = others[0]; val handle = if ('_' in folder) folder.substringBeforeLast("_") else prev?.handle ?: folder
            var names = prev?.names.orEmpty()
            val last = names.lastOrNull()
            if (last == null || last.name != name || last.handle != handle) {
                if (last != null) renamed++
                names = names + Alias(name, handle, nowMs)
            }
            // messages read from screenshots give way to the export's copies: the export covers its whole span
            val coveredUntil = msgs.maxOfOrNull { it.ts }
            val exportTexts = msgs.mapNotNull { m -> m.text?.let { (m.mine to Shot.plain(it)) } }.toHashSet()
            val kept = prev?.messages.orEmpty().filterNot { o ->
                o.shot && coveredUntil != null && (o.ts <= coveredUntil || (o.text != null && (o.mine to Shot.plain(o.text)) in exportTexts))
            }
            // like notices leave the messages (not news); their times join the chat's likes
            // which account she is: the story of hers I replied to names her, so does a post of hers she sent
            // A story link in a message of mine is a story of hers I replied to: it names her. One in a message of hers
            // is a story of mine she replied to: it names me (kept as "~user", to tell my own usernames apart).
            // Shared posts are left out: she often sends other people's posts. Max with the previous import.
            val seen = HashMap<String, Int>()
            for (m in t.messages) {
                val u = m.storyUser ?: continue
                val key = if (m.sender == me) u else "~$u"
                seen[key] = (seen[key] ?: 0) + 1
            }
            val hints = HashMap(prev?.hints.orEmpty())
            for ((u, n) in seen) hints[u] = maxOf(hints[u] ?: 0, n)
            val (notices, real) = msgs.partition(Likes::isNotice)
            val likes = (prev?.likes.orEmpty() + notices.filter { !it.mine }.map { it.ts }).distinct().sorted()
            // one message read to the minute (HTML) and to the millisecond (JSON) is one message: the precise copy wins
            val (kept2, real2) = acrossFormats(kept, real)
            val (merged, added) = mergeMessages(kept2, real2)
            newMessages += added
            if (merged.isEmpty()) { otherThreads.add(k); continue }
            otherThreads.remove(k)
            chats[k] = Chat(k, name, handle, merged, names, likes, hints)
        }

        // a chat known only from screenshots ("shot:…") becomes the export's chat once the export holds it
        val touched = raw.threads.keys.map(::threadKey).toSet()
        val moved = LinkedHashMap<String, String>()
        for (s in chats.values.filter { it.id.startsWith("shot:") }) {
            val target = shotTarget(s, chats.values.filter { it.id in touched }) ?: continue
            val coveredUntil = target.messages.maxOf { it.ts }
            val texts = target.messages.mapNotNull { m -> m.text?.let { m.mine to Shot.plain(it) } }.toHashSet()
            val rest = s.messages.filterNot { o -> o.ts <= coveredUntil || (o.text != null && (o.mine to Shot.plain(o.text)) in texts) }
            chats[target.id] = target.copy(messages = (target.messages + rest).sortedBy { it.ts })
            chats.remove(s.id)
            moved[s.id] = target.id
        }

        var follow = old?.follow.orEmpty()
        val followStatus = when {
            raw.followers != null && raw.following != null -> {
                val snap = FollowSnap(nowMs, raw.followers, raw.following, raw.followFormat)
                val prev = follow.lastOrNull()
                if (prev != null && (snap.followers.size < PARTIAL_RATIO * prev.followers.size || snap.following.size < PARTIAL_RATIO * prev.following.size)) {
                    "partial"   // kept out: it would show half your followers as gone
                } else { follow = follow + snap; "used" }
            }
            raw.followers != null || raw.following != null -> "incomplete"
            else -> "missing"
        }
        val report = ImportReport(sources, nowMs, newMessages, newChats, raw.threads.size, renamed, followStatus)
        val list = chats.values.sortedWith(compareBy<Chat>({ -it.messages.size }, { it.id }))
        val snap = follow.lastOrNull()
        return Result(
            ExportData(
                me = me, chats = list, followers = snap?.followers.orEmpty(), following = snap?.following.orEmpty(),
                threadCount = list.size + otherThreads.size, meNames = meNames, otherThreads = otherThreads, follow = follow,
                imports = old?.imports.orEmpty() + report,
                outside = Outside.merge(old?.outside.orEmpty(), raw.outside),
            ),
            report,
            moved,
        )
    }

    /** The export chat a screenshot-only chat is: at least two of its texts (same sender) in that chat, or one plus
     *  the same name. Only a single clear match counts: a duplicate is better than two people merged into one. */
    private fun shotTarget(s: Chat, candidates: List<Chat>): Chat? {
        val mine = s.messages.mapNotNull { m -> m.text?.let { m.mine to Shot.plain(it) } }.filter { it.second.length >= 6 }.toSet()   // "ciao", "ahah" are in every chat
        if (mine.isEmpty()) return null
        val hits = candidates.mapNotNull { c ->
            val texts = c.messages.mapNotNull { m -> m.text?.let { m.mine to Shot.plain(it) } }.toHashSet()
            val n = mine.count { it in texts }
            val sameName = s.name.isNotBlank() && (c.name.equals(s.name, true) || c.names.any { it.name.equals(s.name, true) })
            c.takeIf { n >= 2 || (n >= 1 && sameName) }
        }
        return hits.singleOrNull()
    }

    data class Rename(val from: String, val to: String)
    data class FollowChanges(
        val since: Long, val at: Long,
        val unfollowedYou: List<String>, val newFollowers: List<String>,
        val youUnfollowed: List<String>, val youFollowed: List<String>,
        val renamed: List<Rename>, val renamesChecked: Boolean,
    )

    /** A rename looks like one account gone and one new; the follow date (to the second) stays, so a gone/new pair with
     *  the same, unique date is taken as a rename. Dates are compared only between snapshots of the same format. */
    fun followChanges(prev: FollowSnap, new: FollowSnap): FollowChanges {
        val comparable = prev.format == new.format
        fun diff(a0: Map<String, Long?>, b0: Map<String, Long?>): Triple<List<String>, List<String>, List<Rename>> {
            val a = if (comparable) a0 else a0.mapValues { null }
            val b = if (comparable) b0 else b0.mapValues { null }
            val gone = a.keys - b.keys; val added = b.keys - a.keys
            val goneTs = gone.mapNotNull { a[it] }.groupingBy { it }.eachCount()
            val addedByTs = added.filter { b[it] != null }.groupBy { b[it]!! }
            val renames = gone.sorted().mapNotNull { u ->
                val t = a[u] ?: return@mapNotNull null
                val cands = addedByTs[t].orEmpty()
                if (goneTs[t] == 1 && cands.size == 1) Rename(u, cands[0]) else null
            }
            val froms = renames.map { it.from }.toSet(); val tos = renames.map { it.to }.toSet()
            return Triple((gone - froms).sorted(), (added - tos).sorted(), renames)
        }
        val (lost, gained, r1) = diff(prev.followers, new.followers)
        val (dropped, followed, r2) = diff(prev.following, new.following)
        return FollowChanges(prev.at, new.at, lost, gained, dropped, followed, (r1 + r2).distinct().sortedBy { it.from }, comparable)
    }

    fun changes(d: ExportData): FollowChanges? = if (d.follow.size >= 2) followChanges(d.follow[d.follow.size - 2], d.follow.last()) else null
}
