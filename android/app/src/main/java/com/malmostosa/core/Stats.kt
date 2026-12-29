package com.malmostosa.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId

/**
 * Port of importer.py (_thread_stats, _relative, malmostose) and analytics.py.
 * Rounding matches Python's round() (half-even on the exact binary value), so the
 * numbers are identical to the web app on the same export.
 */
object Stats {
    const val H = 3_600_000L
    const val DAY = 86_400_000L
    const val REPLY_WINDOW_MS = 24 * H
    const val RECENT_CUTOFF_MS = 14 * DAY      // the export ends here: recent silence is unknown, not real
    const val NEW_CONVERSATION_MS = 6 * H

    fun round2(x: Double) = BigDecimal(x).setScale(2, RoundingMode.HALF_EVEN).toDouble()
    fun roundInt(x: Double) = Math.rint(x).toLong()

    fun median(xs: List<Double>): Double? {
        if (xs.isEmpty()) return null
        val s = xs.sorted()
        val n = s.size
        return if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2.0
    }

    fun relative(tsMs: Long, nowMs: Long): String {
        val days = Math.floorDiv(nowMs - tsMs, DAY)
        return when {
            days <= 0 -> "oggi"
            days == 1L -> "ieri"
            days < 14 -> "$days giorni fa"
            days < 60 -> "${days / 7} settimane fa"
            days < 730 -> "${days / 30} mesi fa"
            else -> "${days / 365} anni fa"
        }
    }

    private val MESI = "gen feb mar apr mag giu lug ago set ott nov dic".split(" ")
    fun monthLabel(tsMs: Long, zone: ZoneId): String {
        val d = Instant.ofEpochMilli(tsMs).atZone(zone)
        return "${MESI[d.monthValue - 1]} ${d.year}"
    }

    fun exportEnd(data: ExportData, nowMs: Long): Long = data.chats.maxOfOrNull { c -> c.messages.maxOf { it.ts } } ?: nowMs

    // ---------------- contacts ----------------

    data class Contact(
        val id: String, val name: String, val handle: String, val messages: Int, val last: String,
        val replyRate: Double?, val medianReplyMin: Long?, val myTurns: Int,
    )

    private class Turn(val mine: Boolean, val start: Long, var end: Long)

    private fun turns(msgs: List<Msg>): List<Turn> {
        val out = ArrayList<Turn>()
        for (m in msgs) {
            val last = out.lastOrNull()
            if (last != null && last.mine == m.mine) last.end = m.ts else out.add(Turn(m.mine, m.ts, m.ts))
        }
        return out
    }

    fun contacts(data: ExportData, nowMs: Long, exportEndMs: Long = exportEnd(data, nowMs)): List<Contact> = data.chats.map { c ->
        val t = turns(c.messages)
        var asked = 0
        var answered = 0
        val gaps = ArrayList<Double>()
        t.forEachIndexed { i, turn ->
            if (!turn.mine || turn.end > exportEndMs - RECENT_CUTOFF_MS) return@forEachIndexed
            asked++
            val next = t.getOrNull(i + 1)
            if (next != null && next.start - turn.end <= REPLY_WINDOW_MS) {
                answered++
                gaps.add((next.start - turn.end) / 60000.0)
            }
        }
        Contact(
            id = c.id, name = c.name, handle = c.handle, messages = c.messages.size,
            last = relative(c.messages.maxOf { it.ts }, nowMs),
            replyRate = if (asked > 0) round2(answered.toDouble() / asked) else null,
            medianReplyMin = median(gaps)?.let(::roundInt),
            myTurns = asked,
        )
    }

    // ---------------- malmostose ----------------

    data class Malmostosa(val username: String, val followedAt: Long?, val followedLabel: String?)

    fun malmostose(data: ExportData, nowMs: Long): List<Malmostosa> =
        data.following.filterKeys { it !in data.followers }
            .map { (u, ts) -> Malmostosa(u, ts, ts?.let { relative(it * 1000, nowMs) }) }
            .sortedByDescending { it.followedAt ?: 0 }

    /** The same count the other way round: who follows you and you don't follow back. Level "si" from half up, "poco" from a fifth. */
    data class MyLiar(val followers: Int, val notBack: Int, val share: Float, val level: String)

    fun myLiar(data: ExportData): MyLiar? {
        if (data.followers.isEmpty()) return null
        val notBack = data.followers.keys.count { it !in data.following }
        val share = notBack.toFloat() / data.followers.size
        return MyLiar(data.followers.size, notBack, share, if (share >= 0.5f) "si" else if (share >= 0.2f) "poco" else "no")
    }


    // ---------------- analytics ----------------

    // Lines Instagram writes in place of a real message (reactions, deleted messages, ...).
    // "ha inviato un allegato": the placeholder the export writes as the text of a shared post or reel
    val SYSTEM = Regex("(mi piace|liked a message|reacted|ha reagito|unsent a message|ha annullato l'invio|inviato un allegato|sent an attachment)", RegexOption.IGNORE_CASE)
    // Words that usually mean "let's meet" or "give me your number". Approximate on purpose.
    val DATE = Regex("\\b(usciamo|uscire insieme|ci vediamo|vediamoci|caff[eè]|aperitiv|cena insieme|il tuo numero|mio numero|whatsapp)", RegexOption.IGNORE_CASE)
    const val LONG_CHAT = 20      // messages for a chat to count as a real conversation
    const val DATE_WITHIN = 150   // look for DATE only in a chat's first messages: later, friends say "ci vediamo" all the time
    const val SLOT_H = 4          // reply-speed grid: 6 slots of 4 hours per weekday
    const val INTEREST_MONTHS = 12   // "chi ti cerca": signals over the export's last 12 months
    const val MIN_REPLIES = 15    // fewer replies than this in a slot: not shown

    data class TopContact(val id: String, val name: String, val messages: Int, val mineShare: Double, val startedByMe: Double?)
    data class Pending(val id: String, val name: String, val ts: Long, val since: String)
    data class Month(val month: String, val sent: Int, val received: Int)
    data class Funnel(val opened: Int, val replied: Int, val talked: Int, val date: Int, val theyOpened: Int)
    data class Best(val day: Int, val slot: Int, val median: Long, val n: Int)
    data class Interest(
        val id: String, val name: String, val storyReplies: Int, val reactions: Int, val myStoryReplies: Int, val myReactions: Int,
        val monthly: IntArray, val recent: Int, val before: Int, val trend: String,
        val closingLikes: Int = 0,   // their likes nobody followed up (Likes.CLOSES_MS): a closing, not interest
    )
    fun trend(recent: Int, before: Int) = when {
        recent >= 3 && recent > before && 2 * recent >= 3 * before -> "up"
        before >= 3 && before > recent && 2 * before >= 3 * recent -> "down"
        else -> "flat"
    }
    data class ReplySpeed(val median: List<Array<Long?>>, val n: List<IntArray>, val best: List<Best>)
    data class Analytics(
        val rangeFrom: String?, val rangeTo: String?,
        val contacts: Int, val messages: Int, val sent: Int, val received: Int,
        val sharesSent: Int, val sharesReceived: Int,
        val startedByMe: Double?, val replyMinutesMe: Long?, val replyMinutesThem: Long?,
        val heatmap: List<IntArray>, val monthly: List<Month>,
        val topContacts: List<TopContact>, val pending: List<Pending>, val pendingCount: Int,
        val redFlags: List<RedFlags.Flag>,
        val funnel: Funnel, val replySpeed: ReplySpeed,
        val interest: List<Interest>, val interestCount: Int,
    )


    fun analytics(data: ExportData, zone: ZoneId, nowMs: Long, exportEndMs: Long = exportEnd(data, nowMs), profile: Profile = Profile.DEFAULT): Analytics {
        var sent = 0; var received = 0; var sharesSent = 0; var sharesReceived = 0
        var starts = 0; var startsMe = 0
        val heat = List(7) { IntArray(24) }
        val months = HashMap<String, IntArray>()
        val myGaps = ArrayList<Double>(); val theirGaps = ArrayList<Double>()
        val top = ArrayList<TopContact>(); val pending = ArrayList<Pending>()
        var first: Long? = null; var lastTs: Long? = null
        val endDt = Instant.ofEpochMilli(exportEndMs).atZone(zone)
        val endMonth = endDt.year * 12 + endDt.monthValue
        val interest = ArrayList<Interest>()
        var fOpened = 0; var fReplied = 0; var fTalked = 0; var fDate = 0; var fTheyOpened = 0
        // minutes until they answer a message of mine that reopens the chat (after NEW_CONVERSATION_MS of silence),
        // by when I wrote it. Replies inside a running conversation take seconds everywhere and say nothing about timing.
        val speed = List(7) { List(24 / SLOT_H) { ArrayList<Double>() } }

        for (c in data.chats) {
            var cMine = 0; var cStarts = 0; var cStartsMe = 0
            var prev: Msg? = null
            var gotReply = false; var dateTalk = false
            var openedAt: Long? = null   // my message that reopened the chat, still waiting for their answer
            // signals that come from them unprompted: replies to my stories, reactions to my messages (last 12 months)
            var sStory = 0; var sRx = 0; var sMyStory = 0; var sMyRx = 0
            val sMonths = IntArray(INTEREST_MONTHS)
            for ((i, m) in c.messages.withIndex()) {
                val dt = Instant.ofEpochMilli(m.ts).atZone(zone)
                first = minOf(first ?: m.ts, m.ts); lastTs = maxOf(lastTs ?: m.ts, m.ts)
                val row = months.getOrPut("%04d-%02d".format(dt.year, dt.monthValue)) { IntArray(2) }
                row[if (m.mine) 0 else 1]++
                if (m.mine) {
                    sent++; cMine++
                    heat[dt.dayOfWeek.value - 1][dt.hour]++
                    if (m.share) sharesSent++
                } else {
                    received++
                    gotReply = true
                    if (m.share) sharesReceived++
                    val o = openedAt
                    if (o != null && !m.estTs && m.ts - o <= REPLY_WINDOW_MS) {
                        val pd = Instant.ofEpochMilli(o).atZone(zone)
                        speed[pd.dayOfWeek.value - 1][pd.hour / SLOT_H].add((m.ts - o) / 60000.0)
                    }
                    openedAt = null
                }
                val k = endMonth - (dt.year * 12 + dt.monthValue)
                if (k in 0 until INTEREST_MONTHS) {
                    if (m.mine) { if (m.story) sMyStory++ } else if (m.story) sStory++
                    sRx += m.theirRx; sMyRx += m.myRx
                    sMonths[INTEREST_MONTHS - 1 - k] += (if (m.story && !m.mine) 1 else 0) + m.theirRx
                }
                val tx = m.text.orEmpty()
                if (!dateTalk && i < DATE_WITHIN && DATE.containsMatchIn(tx) && !SYSTEM.containsMatchIn(tx)) dateTalk = true
                val p = prev
                if (p == null || m.ts - p.ts >= NEW_CONVERSATION_MS) {
                    openedAt = if (m.mine && !m.estTs) m.ts else null
                    starts++; cStarts++
                    if (m.mine) { startsMe++; cStartsMe++ }
                } else if (p.mine != m.mine && !m.estTs && !p.estTs && m.ts - p.ts <= REPLY_WINDOW_MS) {
                    (if (m.mine) myGaps else theirGaps).add((m.ts - p.ts) / 60000.0)
                }
                prev = m
            }
            top.add(TopContact(c.id, c.name, c.messages.size, round2(cMine.toDouble() / c.messages.size),
                if (cStarts > 0) round2(cStartsMe.toDouble() / cStarts) else null))
            // their likes: one nobody follows up closes the exchange; out of the interest signals, shown on its own
            var closing = 0
            var j = 0
            for (like in c.likes.sorted()) {
                while (j < c.messages.size && c.messages[j].ts <= like) j++
                if (j < c.messages.size && c.messages[j].ts - like <= Likes.CLOSES_MS) continue
                val ld = Instant.ofEpochMilli(like).atZone(zone)
                val k = endMonth - (ld.year * 12 + ld.monthValue)
                if (k in 0 until INTEREST_MONTHS) {
                    closing++
                    val idx = INTEREST_MONTHS - 1 - k
                    if (sMonths[idx] > 0) { sMonths[idx]--; sRx = maxOf(0, sRx - 1) }
                }
            }
            if (sMonths.sum() > 0) {
                val recent = sMonths.takeLast(3).sum(); val before = sMonths.slice(INTEREST_MONTHS - 6 until INTEREST_MONTHS - 3).sum()
                interest.add(Interest(c.id, c.name, sStory, sRx, sMyStory, sMyRx, sMonths, recent, before, trend(recent, before), closing))
            }
            if (c.messages.first().ts < exportEndMs - DAY * 14) {  // too recent: the answer may still come
                if (c.messages.first().mine) {
                    fOpened++
                    if (gotReply) fReplied++
                    if (gotReply && c.messages.size >= LONG_CHAT) fTalked++
                    if (gotReply && c.messages.size >= LONG_CHAT && dateTalk) fDate++
                } else fTheyOpened++
            }
            val tail = c.messages.last()
            if (tail.mine && tail.ts < exportEndMs - Stats.DAY * 14) pending.add(Pending(c.id, c.name, tail.ts, monthLabel(tail.ts, zone)))
        }
        val sortedTop = top.sortedWith(compareBy<TopContact>({ -it.messages }, { it.id }))
        val sortedPending = pending.sortedWith(compareBy<Pending>({ -it.ts }, { it.id }))
        val keys = months.keys.sorted().takeLast(24)
        val speedN = speed.map { row -> IntArray(row.size) { row[it].size } }
        val speedMed = speed.map { row -> Array(row.size) { k -> if (row[k].size >= MIN_REPLIES) median(row[k])?.let(::roundInt) else null } }
        val best = (0 until 7).flatMap { d -> speedMed[d].indices.mapNotNull { k -> speedMed[d][k]?.let { Best(d, k, it, speedN[d][k]) } } }
            .sortedWith(compareBy<Best>({ it.median }, { -it.n }, { it.day }, { it.slot })).take(3)
        return Analytics(
            rangeFrom = first?.let { monthLabel(it, zone) }, rangeTo = lastTs?.let { monthLabel(it, zone) },
            contacts = data.chats.size, messages = sent + received, sent = sent, received = received,
            sharesSent = sharesSent, sharesReceived = sharesReceived,
            startedByMe = if (starts > 0) round2(startsMe.toDouble() / starts) else null,
            replyMinutesMe = median(myGaps)?.let(::roundInt), replyMinutesThem = median(theirGaps)?.let(::roundInt),
            heatmap = heat,
            monthly = keys.map { Month(it, months[it]!![0], months[it]!![1]) },
            topContacts = sortedTop.take(8), pending = sortedPending.take(6), pendingCount = sortedPending.size,
            redFlags = RedFlags.all(data, profile),
            funnel = Funnel(fOpened, fReplied, fTalked, fDate, fTheyOpened),
            replySpeed = ReplySpeed(speedMed, speedN, best),
            interest = interest.sortedWith(compareBy<Interest>({ -it.recent }, { -it.monthly.sum() }, { it.id })).take(10),
            interestCount = interest.size,
        )
    }
}
