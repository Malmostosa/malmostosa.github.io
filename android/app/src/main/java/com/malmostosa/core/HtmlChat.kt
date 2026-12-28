package com.malmostosa.core

import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Reads a chat from an HTML export (messages/inbox/<folder>/message_N.html) into the same raw messages as JSON.
 *
 * Measured on a real export: one "uiBoxWhite noborder" block per message, newest first, with the sender in <h2>,
 * the content's children (text | shared post or story | - | - | photos, audio, video, reactions) and the date to the
 * minute in US Pacific time ("dic 19, 2026 3:52 pm" = 23:52 UTC). The page names no participants, only the chat's
 * title (her name for a 1:1 chat): participants are the title plus whoever wrote.
 */
object HtmlChat {
    private val PACIFIC: ZoneId = ZoneId.of("America/Los_Angeles")
    private val TITLE = Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)
    private val SENDER = Regex("<h2[^>]*>(.*?)</h2>", RegexOption.DOT_MATCHES_ALL)
    private val DATE = Regex("_a6-o\">([A-Za-zà]{3}) (\\d{1,2}), (\\d{4}) (\\d{1,2}):(\\d{2}) ([ap]m)<")
    private val HREF = Regex("href=\"([^\"]+)\"")
    private val TAG = Regex("<[^>]+>")
    private val BIDI = Regex("[\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069]")
    private val MONTHS = "gen feb mar apr mag giu lug ago set ott nov dic".split(" ").withIndex().associate { it.value to it.index + 1 } +
        "jan feb mar apr may jun jul aug sep oct nov dec".split(" ").withIndex().associate { it.value to it.index + 1 }

    fun unescape(s: String): String = Regex("&(#x?[0-9a-fA-F]+|amp|lt|gt|quot|apos|nbsp);").replace(s) { m ->
        when (val e = m.groupValues[1]) {
            "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"; "nbsp" -> " "
            else -> (if (e.startsWith("#x")) e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull())?.let { String(Character.toChars(it)) } ?: m.value
        }
    }

    /** Visible text of a fragment: tags dropped, <br> as new lines, entities decoded, direction marks removed. */
    fun text(fragment: String): String =
        BIDI.replace(unescape(TAG.replace(fragment.replace(Regex("<br\\s*/?>"), "\n"), "")), "").trim()

    /** Inner HTML of the top-level <div> elements of a fragment. */
    fun children(fragment: String): List<String> {
        val out = ArrayList<String>()
        var depth = 0; var start = -1; var i = 0
        while (i < fragment.length) {
            if (fragment.startsWith("<div", i)) {
                val end = fragment.indexOf('>', i)
                val selfClosing = end > 0 && fragment[end - 1] == '/'
                if (!selfClosing) { if (depth == 0) start = end + 1; depth++ }
                i = end + 1; continue
            }
            if (fragment.startsWith("</div>", i)) {
                depth--
                if (depth == 0 && start >= 0) { out += fragment.substring(start, i); start = -1 }
                i += 6; continue
            }
            i++
        }
        return out
    }

    private fun date(m: MatchResult): Long? {
        val (mon, day, year, hh, mm, ap) = m.destructured
        val month = MONTHS[mon.lowercase()] ?: return null
        val h = hh.toInt() % 12 + if (ap == "pm") 12 else 0
        return LocalDateTime.of(year.toInt(), month, day.toInt(), h, mm.toInt()).atZone(PACIFIC).toInstant().toEpochMilli()
    }

    private val STORY_USER = Regex("instagram\\.com/stories/([A-Za-z0-9._]+)/")
    private val REACTION = Regex("<li><span>(.*?)</span></li>", RegexOption.DOT_MATCHES_ALL)

    /** Adds the page's messages to the thread (title and senders become participants). */
    fun read(html: String, t: ExportParser.RawThread) {
        TITLE.find(html)?.let { text(it.groupValues[1]) }?.takeIf { it.isNotEmpty() }?.let { t.participants.add(it) }
        val blocks = html.split("uiBoxWhite noborder").drop(1)
        val senders = blocks.mapNotNull { b -> SENDER.find(b)?.let { text(it.groupValues[1]) } }.toSet()
        t.participants.addAll(senders)
        val names = t.participants.sortedByDescending { it.length }
        for (b in blocks) {
            val sender = SENDER.find(b)?.let { text(it.groupValues[1]) } ?: continue
            val ts = DATE.find(b)?.let(::date) ?: continue
            val bodyStart = b.indexOf("_a6-p\">").takeIf { it >= 0 } ?: continue
            val bodyEnd = b.indexOf("<div class=\"_3-94 _a6-o\">").takeIf { it > bodyStart } ?: continue
            val c = children(b.substring(bodyStart + 7, bodyEnd)).firstOrNull()?.let(::children).orEmpty()
            val content = c.getOrNull(1)?.let(::text)?.takeIf { it.isNotEmpty() }
            // the third child holds a shared post or story; it can come without a link (content no longer available)
            val shareBlock = c.getOrNull(2)?.takeIf { it.isNotBlank() }
            val link = shareBlock?.let { HREF.find(it)?.groupValues?.get(1)?.let(::unescape) }
            val rest = c.drop(4).joinToString("")
            val media = when {
                "<audio" in rest -> Msg.Media.AUDIO
                "<video" in rest || "Clicca per il video" in rest -> Msg.Media.VIDEO
                "<img" in rest -> Msg.Media.PHOTO
                else -> Msg.Media.NONE
            }
            // reactions: "<emoji><name>", the name being one of the participants
            val reactions = REACTION.toPattern().matcher(rest).let { mm -> generateSequence { if (mm.find()) text(mm.group(1)!!) else null }.toList() }.map { r ->
                val who = names.firstOrNull { r.endsWith(it) }
                (who ?: r.dropWhile { !it.isLetter() }) to (if (who != null) r.removeSuffix(who) else r.takeWhile { !it.isLetter() })
            }
            t.messages.add(ExportParser.RawMsg(sender, ts, content, shareBlock != null, link?.contains("/stories/") == true,
                reactions.map { it.first }, STORY_USER.find(link.orEmpty())?.groupValues?.get(1)?.lowercase(), null,
                media, 0, link, reactions.map { it.second }, coarse = true))
        }
    }
}
