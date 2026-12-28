package com.malmostosa.core

import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * story: a reply to a story (a share whose link is a /stories/ one). theirRx / myRx: reactions on this message by them / by me.
 * shot: read from a screenshot, replaced by the export's copy when an export covering it is imported.
 * estTs: the time is estimated (the screenshot showed no time for it): kept out of reply times.
 */
data class Msg(val mine: Boolean, val ts: Long, val text: String?, val share: Boolean,
               val story: Boolean = false, val theirRx: Int = 0, val myRx: Int = 0,
               val shot: Boolean = false, val estTs: Boolean = false,
               // kept so the export can be deleted: what kind of media, a call's length, the shared link, which emoji
               val media: Media = Media.NONE, val callSec: Int = 0, val link: String? = null,
               val theirEmoji: String = "", val myEmoji: String = "",
               val coarse: Boolean = false) {   // time to the minute (from an HTML export): a JSON copy replaces it
    enum class Media { NONE, PHOTO, VIDEO, AUDIO, GIF }
    val extras get() = media != Media.NONE || callSec > 0 || link != null || theirEmoji.isNotEmpty() || myEmoji.isNotEmpty() || coarse
}

/** A name and username a chat had, from the import where it was first seen. */
data class Alias(val name: String, val handle: String, val seen: Long)

/**
 * A 1:1 chat. id is the number at the end of the export folder ("giulia.rx_123" -> "123"): it stays when the
 * username changes. names: every name/username seen, oldest first; the last one is the current [name]/[handle].
 */
data class Chat(val id: String, val name: String, val handle: String, val messages: List<Msg>,
                val names: List<Alias> = listOf(Alias(name, handle, 0)),
                val likes: List<Long> = emptyList(),
                // usernames in this chat's story links: hers (stories of hers I replied to) and, as "~user", mine
                // (stories of mine she replied to); evidence of which account she is (see Links)
                val hints: Map<String, Int> = emptyMap()) {
    val aliases get() = names.dropLast(1)
}

/**
 * The notice Instagram adds as a message from them when they like / react to one of mine ("Liked a message",
 * "giulia.rx liked a message", "Reacted ❤️ to your message "). It is not a message: the reaction is already on the
 * liked message. Its time is the only record of WHEN they liked it, kept in [Chat.likes].
 */
object Likes {
    val NOTICE = Regex("^\\s*(?:[\\w.]+ )?(liked a message|reacted .{1,12} to your message|" +
        "ha messo \"?mi piace\"? a un messaggio|ha reagito con .{1,12} al tuo messaggio)\\s*$", RegexOption.IGNORE_CASE)
    // A like nobody follows up within this time closes the exchange (as much silence follows as after no answer).
    const val CLOSES_MS = 6 * 3_600_000L

    fun isNotice(m: Msg) = m.text != null && NOTICE.matches(m.text)

    /** Messages without the notices, and the times of their notices (likes by the other person). */
    fun split(c: Chat): Chat {
        if (c.messages.none(::isNotice)) return c
        val (notices, real) = c.messages.partition(::isNotice)
        return c.copy(messages = real, likes = (c.likes + notices.filter { !it.mine }.map { it.ts }).distinct().sorted())
    }
}

/** Followers and following as one import saw them. format: "json" (dates to the second) or "html" (to the minute). */
data class FollowSnap(val at: Long, val followers: Map<String, Long?>, val following: Map<String, Long?>, val format: String = "json")

/** follow: "used", "missing", "partial" (looked date-limited, kept out) or "incomplete" (only one of the two lists). */
data class ImportReport(val sources: List<String>, val at: Long, val newMessages: Int, val newChats: Int, val chats: Int,
                        val renamedChats: Int, val follow: String)

/** The merged history of every export imported (see Merge). */
data class ExportData(
    val me: String?,
    val chats: List<Chat>,
    val followers: Map<String, Long?>,   // latest snapshot: username -> followed-you-at (seconds)
    val following: Map<String, Long?>,   // latest snapshot: username -> you-followed-at (seconds)
    val threadCount: Int,
    val meNames: List<String> = listOfNotNull(me),
    val otherThreads: Set<String> = emptySet(),   // groups and empty chats: counted, not shown
    val follow: List<FollowSnap> = emptyList(),
    val imports: List<ImportReport> = emptyList(),
    // my activity toward accounts outside the chats: kind -> username -> times (see Outside)
    val outside: Map<Outside.Kind, Map<String, List<Long>>> = emptyMap(),
)

/**
 * Reads the official Instagram export ("Download your information", JSON).
 * Port of importer.py: same file patterns, same username rules, same encoding fix.
 */
object ExportParser {
    private val FOLLOWERS = Regex("followers_and_following/followers(_\\d+)?\\.json$")
    private val FOLLOWING = Regex("followers_and_following/following\\.json$")
    private val INBOX = Regex("messages/inbox/([^/]+)/message_\\d+\\.json$")
    private val INBOX_HTML = Regex("messages/inbox/([^/]+)/message_\\d+\\.html$")
    // the same two lists when the export was downloaded in HTML format
    private val FOLLOWERS_HTML = Regex("followers_and_following/followers(_\\d+)?\\.html$")
    private val FOLLOWING_HTML = Regex("followers_and_following/following\\.html$")
    private val HTML_ENTRY = Regex("href=\"https://www\\.instagram\\.com/(?:_u/)?([^\"/?#]+)[^\"]*\".*?<div>([A-Za-zà]{3}) (\\d{1,2}), (\\d{4}) (\\d{1,2}):(\\d{2}) ([ap]m)</div>", RegexOption.DOT_MATCHES_ALL)
    private val MONTHS = "gen feb mar apr mag giu lug ago set ott nov dic".split(" ").withIndex().associate { it.value to it.index + 1 } +
        "jan feb mar apr may jun jul aug sep oct nov dec".split(" ").withIndex().associate { it.value to it.index + 1 }

    fun wanted(path: String) = listOf(FOLLOWERS, FOLLOWING, INBOX, INBOX_HTML, FOLLOWERS_HTML, FOLLOWING_HTML).any { it.containsMatchIn(path) } ||
        Outside.kindOf(path) != null

    /** {username: follow date in seconds} from followers_N.html / following.html. The HTML shows the date to the
     *  minute ("dic 24, 2026 4:19 am"), read as UTC; JSON has it to the second. Port of importer.people_from_html. */
    fun peopleFromHtml(html: String): Map<String, Long?> {
        val out = LinkedHashMap<String, Long?>()
        for (block in html.split("uiBoxWhite noborder").drop(1)) {
            val g = HTML_ENTRY.find(block)?.groupValues ?: continue
            val month = MONTHS[g[2].lowercase()]
            val ts = month?.let {
                val h = g[5].toInt() % 12 + if (g[7] == "pm") 12 else 0
                java.time.LocalDateTime.of(g[4].toInt(), it, g[3].toInt(), h, g[6].toInt()).toEpochSecond(java.time.ZoneOffset.UTC)
            }
            out[g[1].lowercase()] = ts
        }
        return out
    }

    /** Every JSON we care about inside one zip, read as a stream (the zip is never extracted). */
    fun readZip(input: InputStream, sink: (String, String) -> Unit) {
        ZipInputStream(input.buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (!e.isDirectory && wanted(e.name)) sink(e.name, z.readBytes().toString(Charsets.UTF_8))
            }
        }
    }

    /** One export as read, before deciding anything: the owner's name is only known once every thread is read. */
    /** storyUser: the username in a shared story link (instagram.com/stories/<user>/...); owner: whose post was shared. */
    class RawMsg(val sender: String?, val ts: Long, val text: String?, val share: Boolean, val story: Boolean, val reactors: List<String?>,
                 val storyUser: String? = null, val owner: String? = null,
                 val media: Msg.Media = Msg.Media.NONE, val callSec: Int = 0, val link: String? = null,
                 val emojis: List<String?> = emptyList(),   // one per reactor, same order
                 val coarse: Boolean = false)               // time to the minute (HTML export), not to the millisecond
    class RawThread { val participants = LinkedHashSet<String>(); val messages = ArrayList<RawMsg>() }
    class RawExport(val threads: Map<String, RawThread>, val followers: Map<String, Long?>?, val following: Map<String, Long?>?, val followFormat: String,
                    val outside: Map<Outside.Kind, Map<String, List<Long>>> = emptyMap())

    class Builder {
        private val followers = LinkedHashMap<String, Long?>()
        private val following = LinkedHashMap<String, Long?>()
        private val threads = LinkedHashMap<String, RawThread>()
        private val outside = HashMap<Outside.Kind, Map<String, List<Long>>>()
        private val STORY_USER = Regex("instagram\\.com/stories/([A-Za-z0-9._]+)/")
        private var sawFollowers = false
        private var sawFollowing = false
        var found = false
            private set

        /** "html" when the follower lists came from an HTML export (dates to the minute). */
        var followFormat = "json"
            private set

        fun add(path: String, text: String) {
            when {
                INBOX_HTML.containsMatchIn(path) -> {
                    found = true
                    HtmlChat.read(text, threads.getOrPut(INBOX_HTML.find(path)!!.groupValues[1]) { RawThread() })
                }
                Outside.kindOf(path) != null -> {
                    found = true
                    val k = Outside.kindOf(path)!!
                    val read = if (path.endsWith(".html")) Outside.parseHtml(text) else Outside.parse(text)
                    outside[k] = Outside.merge(mapOf(k to outside[k].orEmpty()), mapOf(k to read))[k].orEmpty()
                }
                FOLLOWERS_HTML.containsMatchIn(path) -> { found = true; sawFollowers = true; followFormat = "html"; followers.putAll(peopleFromHtml(text)) }
                FOLLOWING_HTML.containsMatchIn(path) -> { found = true; sawFollowing = true; followFormat = "html"; following.putAll(peopleFromHtml(text)) }
                FOLLOWERS.containsMatchIn(path) -> {
                    found = true; sawFollowers = true
                    val data = Json.parse(text)
                    @Suppress("UNCHECKED_CAST")
                    val items = (data as? List<Any?>) ?: ((data as? Map<String, Any?>)?.get("relationships_followers") as? List<Any?>).orEmpty()
                    for (e in items) username(e)?.let { (u, ts) -> followers[u] = ts }
                }
                FOLLOWING.containsMatchIn(path) -> {
                    found = true; sawFollowing = true
                    @Suppress("UNCHECKED_CAST")
                    val items = ((Json.parse(text) as? Map<String, Any?>)?.get("relationships_following") as? List<Any?>).orEmpty()
                    for (e in items) username(e)?.let { (u, ts) -> following[u] = ts }
                }
                else -> INBOX.find(path)?.let { m ->
                    found = true
                    @Suppress("UNCHECKED_CAST")
                    val data = Json.parse(text) as? Map<String, Any?> ?: return
                    val t = threads.getOrPut(m.groupValues[1]) { RawThread() }
                    (data["participants"] as? List<*>)?.forEach { p -> ((p as? Map<*, *>)?.get("name") as? String)?.let { t.participants.add(fixText(it)) } }
                    (data["messages"] as? List<*>)?.forEach { x ->
                        @Suppress("UNCHECKED_CAST")
                        val mm = x as? Map<String, Any?> ?: return@forEach
                        val ts = mm["timestamp_ms"] as? Number ?: return@forEach
                        val share = mm["share"] as? Map<*, *>
                        val link = (share?.get("link") as? String).orEmpty()
                        val rx = (mm["reactions"] as? List<*>).orEmpty().map { it as? Map<*, *> }
                        val reactors = rx.map { r -> (r?.get("actor") as? String)?.let(::fixText) }
                        val emojis = rx.map { r -> (r?.get("reaction") as? String)?.let(::fixText) }
                        val media = when {
                            (mm["photos"] as? List<*>)?.isNotEmpty() == true -> Msg.Media.PHOTO
                            (mm["videos"] as? List<*>)?.isNotEmpty() == true -> Msg.Media.VIDEO
                            (mm["audio_files"] as? List<*>)?.isNotEmpty() == true -> Msg.Media.AUDIO
                            (mm["gifs"] as? List<*>)?.isNotEmpty() == true -> Msg.Media.GIF
                            else -> Msg.Media.NONE
                        }
                        val call = (mm["call_duration"] as? Number)?.toInt() ?: 0
                        t.messages.add(RawMsg((mm["sender_name"] as? String)?.let(::fixText), ts.toLong(),
                            (mm["content"] as? String)?.let(::fixText), mm.containsKey("share"), "/stories/" in link, reactors,
                            STORY_USER.find(link)?.groupValues?.get(1)?.lowercase(), (share?.get("original_content_owner") as? String)?.lowercase(),
                            media, call, link.ifEmpty { null }, emojis))
                    }
                }
            }
        }

        fun raw(): RawExport {
            if (!found) throw IllegalArgumentException("Nell'export non ho trovato né follower né messaggi. È in formato JSON?")
            return RawExport(threads, followers.takeIf { sawFollowers }, following.takeIf { sawFollowing }, followFormat, outside)
        }

        /** One-shot: this export alone, as a fresh history (demo, tests). */
        fun build(nowMs: Long = System.currentTimeMillis()): ExportData = Merge.merge(null, raw(), listOf("export"), nowMs).data
    }

    /** Older exports put the username in string_list_data[0].value; newer ones in title. */
    internal fun username(entry: Any?): Pair<String, Long?>? {
        val e = entry as? Map<*, *> ?: return null
        val sld = ((e["string_list_data"] as? List<*>)?.firstOrNull() as? Map<*, *>).orEmpty()
        var name = (e["title"] as? String)?.takeIf { it.isNotEmpty() } ?: (sld["value"] as? String)?.takeIf { it.isNotEmpty() }
        if (name == null) {
            name = Regex("instagram\\.com/(?:_u/)?([^/?#]+)").find(sld["href"] as? String ?: "")?.groupValues?.get(1)
        }
        val u = fixText(name ?: "").lowercase()
        return if (u.isEmpty()) null else u to (sld["timestamp"] as? Number)?.toLong()
    }
}
