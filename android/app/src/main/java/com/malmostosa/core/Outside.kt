package com.malmostosa.core

/**
 * What I do toward an account outside the chat, from the export's activity files: likes to her stories, stories of
 * hers I watched, answers to the stickers in her stories (polls, quizzes, questions, sliders...), likes to her posts.
 * The export holds only my own actions: what she does toward my stories and posts (besides replying in chat) is
 * not in it.
 */
object Outside {
    enum class Kind { STORY_LIKE, STORY_VIEW, STICKER, POST_LIKE }

    // JSON or HTML: the export comes in the format chosen when requesting it
    private val FILES = listOf(
        Regex("story_interactions/story_likes\\.(json|html)$") to Kind.STORY_LIKE,
        Regex("story_interactions/stories_viewed\\.(json|html)$") to Kind.STORY_VIEW,
        Regex("story_interactions/(polls|quizzes|questions|emoji_sliders|countdowns|story_reaction_sticker_reactions|question_music_response)\\.(json|html)$") to Kind.STICKER,
        Regex("likes/liked_posts\\.(json|html)$") to Kind.POST_LIKE,
    )
    private val STORY = Regex("instagram\\.com/stories/([A-Za-z0-9._]+)/")
    private val HANDLE = Regex("^[A-Za-z0-9._]{2,30}$")

    fun kindOf(path: String): Kind? = FILES.firstOrNull { it.first.containsMatchIn(path) }?.second

    private fun walk(x: Any?, path: String, out: MutableList<Pair<String, Any?>>) {
        when (x) {
            is Map<*, *> -> x.forEach { (k, v) -> walk(v, "$path/$k", out) }
            is List<*> -> x.forEachIndexed { i, v -> walk(v, "$path[$i]", out) }
            else -> out += path to x
        }
    }

    /** username -> times (ms). Each item: the username from a story link, a "Nome utente"/"Username" field, or the title. */
    fun parse(text: String): Map<String, List<Long>> {
        val data = Json.parse(text)
        val items = (data as? List<*>) ?: ((data as? Map<*, *>)?.values?.firstOrNull() as? List<*>).orEmpty()
        val out = HashMap<String, MutableList<Long>>()
        for (item in items) {
            val vals = ArrayList<Pair<String, Any?>>().also { walk(item, "", it) }
            val byPath = vals.toMap()
            val user = vals.firstNotNullOfOrNull { (_, v) -> (v as? String)?.let { STORY.find(it)?.groupValues?.get(1) } }
                ?: vals.firstOrNull { (p, v) -> p.endsWith("/label") && (v == "Nome utente" || v == "Username") }
                    ?.let { (p, _) -> byPath[p.removeSuffix("/label") + "/value"] as? String }
                ?: ((item as? Map<*, *>)?.get("title") as? String)?.takeIf { HANDLE.matches(it) }
            val ts = vals.firstOrNull { (p, v) -> p.endsWith("timestamp") && v is Number }?.second as? Number
            if (user.isNullOrBlank() || ts == null) continue
            val ms = ts.toLong().let { if (it < 100_000_000_000L) it * 1000 else it }
            out.getOrPut(user.lowercase()) { ArrayList() } += ms
        }
        return out
    }

    private val TEXT = Regex(">([^<>]+)<")
    private val DATE = Regex("^([A-Za-zà]{3}) (\\d{1,2}), (\\d{4}) (\\d{1,2}):(\\d{2}) ([ap]m)$")
    private val MONTHS = "gen feb mar apr mag giu lug ago set ott nov dic".split(" ").withIndex().associate { it.value to it.index + 1 } +
        "jan feb mar apr may jun jul aug sep oct nov dec".split(" ").withIndex().associate { it.value to it.index + 1 }
    private val URL_USER = Regex("instagram\\.com/(?:stories/)?([A-Za-z0-9._]+)/")
    private val NOT_USERS = setOf("p", "reel", "reels", "tv", "explore", "stories")

    /**
     * HTML export: each item lists the post or story link, then its owner ("Nome utente" / "Username", last one before
     * the date), then the date ("dic 27, 2026 4:18 am", to the minute). Read as a stream of the page's texts.
     */
    fun parseHtml(html: String): Map<String, List<Long>> {
        val out = HashMap<String, MutableList<Long>>()
        var owner: String? = null; var fromUrl: String? = null; var nextIsUser = false
        // one matcher for the whole page: on Android, Regex.findAll makes a new native matcher per match, each
        // copying the whole page (43 MB of liked posts -> gigabytes of native memory, and the app is killed)
        val m = TEXT.toPattern().matcher(html)
        while (m.find()) {
            val t = m.group(1)!!.trim()
            if (t.isEmpty()) continue
            if (nextIsUser) { owner = t; nextIsUser = false; continue }
            if (t == "Nome utente" || t == "Username") { nextIsUser = true; continue }
            if (fromUrl == null && t.startsWith("https://www.instagram.com/")) {
                fromUrl = URL_USER.find(t)?.groupValues?.get(1)?.takeIf { it.lowercase() !in NOT_USERS }
                continue
            }
            val d = DATE.matchEntire(t) ?: continue
            val (mon, day, year, hh, mm, ap) = d.destructured
            val month = MONTHS[mon.lowercase()]
            val user = (owner ?: fromUrl)?.lowercase()
            if (month != null && user != null && HANDLE.matches(user)) {
                val h = hh.toInt() % 12 + if (ap == "pm") 12 else 0
                val ts = java.time.LocalDateTime.of(year.toInt(), month, day.toInt(), h, mm.toInt()).toEpochSecond(java.time.ZoneOffset.UTC) * 1000
                out.getOrPut(user) { ArrayList() } += ts
            }
            owner = null; fromUrl = null
        }
        return out
    }

    /** Union of two imports: every time once. */
    fun merge(a: Map<Kind, Map<String, List<Long>>>, b: Map<Kind, Map<String, List<Long>>>): Map<Kind, Map<String, List<Long>>> =
        (a.keys + b.keys).associateWith { k ->
            val x = a[k].orEmpty(); val y = b[k].orEmpty()
            (x.keys + y.keys).associateWith { u -> (x[u].orEmpty() + y[u].orEmpty()).distinct().sorted() }
        }

    data class Summary(val storyLikes: Int, val storyViews: Int, val stickers: Int, val postLikes: Int, val herStoryReplies: Int) {
        val mine get() = storyLikes + stickers + postLikes
        /** I keep reaching out to her stories, she never answers mine. */
        val chasing get() = storyLikes + stickers >= 10 && herStoryReplies == 0
    }

    /** What I did toward her account in the 12 months before the export's end, and her replies to my stories. */
    fun summary(d: ExportData, chat: Chat?, username: String, exportEndMs: Long): Summary {
        val from = exportEndMs - 365L * 24 * 3_600_000
        fun n(k: Kind) = d.outside[k]?.get(username.lowercase()).orEmpty().count { it >= from }
        val herReplies = chat?.messages.orEmpty().count { !it.mine && it.story && it.ts >= from }
        return Summary(n(Kind.STORY_LIKE), n(Kind.STORY_VIEW), n(Kind.STICKER), n(Kind.POST_LIKE), herReplies)
    }
}
