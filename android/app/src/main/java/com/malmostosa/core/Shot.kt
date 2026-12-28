package com.malmostosa.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/**
 * Reads an Instagram DM screenshot from the text lines OCR found on it (text + box) and a few pixels.
 *
 * Layout facts (measured on real screenshots, as fractions of the width so any resolution works):
 *  - who wrote it comes from alignment, not colour (themes change colours): their text starts right after the
 *    avatar column (< 0.195 W), mine ends at the right margin (> 0.927 W);
 *  - "Ti ha risposto" / "Risposta inviata" + the next bubble = a quote of an older message, not a new one;
 *  - "Hai risposto alla sua storia" / "Ha risposto alla tua storia" mark the next bubble as a story reply;
 *  - a screenshot taken while swiping left shows every message's time in a column on the right, at the same
 *    height as in the normal screenshot: pairing the two gives minute-precise times;
 *  - centred separators ("MER 21:38", "20 DIC, 00:49", "IERI 22:10") give the day.
 */
object Shot {
    data class Line(val text: String, val l: Int, val t: Int, val r: Int, val b: Int) {
        val cy get() = (t + b) / 2
        val h get() = b - t
    }

    enum class Kind { TEXT, PHOTO, VIDEO, AUDIO, SHARE }

    data class Message(
        val mine: Boolean, val text: String, val kind: Kind,
        val top: Int, val bottom: Int, val blockTop: Int,      // blockTop includes its reply label and quote
        val story: Boolean = false, val quote: String? = null, val reacted: Boolean = false,
        val day: LocalDate? = null, val time: LocalTime? = null,
    )

    data class Page(
        val handle: String?, val name: String?, val width: Int, val height: Int,
        val messages: List<Message>, val separators: List<Pair<Int, String>>, val times: List<Pair<Int, LocalTime>>,
        val swiped: Boolean, val lines: List<Line> = emptyList(),   // body text lines, to check two shots show the same spot
    )

    /** ARGB pixel reader; null when only text is available. */
    fun interface Pixels { fun argb(x: Int, y: Int): Int }

    private val HANDLE = Regex("^[a-z0-9._]{3,30}$")
    private val TIME = Regex("^(\\d{1,2})[:.](\\d{2})$")
    private val WEEKDAYS = mapOf("lun" to DayOfWeek.MONDAY, "mar" to DayOfWeek.TUESDAY, "mer" to DayOfWeek.WEDNESDAY,
        "gio" to DayOfWeek.THURSDAY, "ven" to DayOfWeek.FRIDAY, "sab" to DayOfWeek.SATURDAY, "dom" to DayOfWeek.SUNDAY)
    private val MONTHS = listOf("gen", "feb", "mar", "apr", "mag", "giu", "lug", "ago", "set", "ott", "nov", "dic")
    private val SEP_WEEKDAY = Regex("^(lun|mar|mer|gio|ven|sab|dom)\\w*\\.?,? (\\d{1,2})[:.](\\d{2})$", RegexOption.IGNORE_CASE)
    private val SEP_DATE = Regex("^(\\d{1,2}) (gen|feb|mar|apr|mag|giu|lug|ago|set|ott|nov|dic)\\w*\\.?(?: (\\d{4}))?,? (\\d{1,2})[:.](\\d{2})$", RegexOption.IGNORE_CASE)
    private val SEP_REL = Regex("^(oggi|ieri)?,? ?(\\d{1,2})[:.](\\d{2})$", RegexOption.IGNORE_CASE)
    // labels Instagram puts above quotes and story replies; OCR misreads them ("Hal risposto ala sua storia",
    // "TỈ ha risposto"), so they are matched loosely
    private const val REPLY_THEIRS = "reply_theirs"; private const val REPLY_MINE = "reply_mine"; private const val STORY_MINE = "story_mine"; private const val STORY_THEIRS = "story_theirs"
    private val LABELS = listOf("ti ha risposto" to REPLY_THEIRS, "risposta inviata" to REPLY_MINE, "hai risposto" to REPLY_MINE,
        "ha risposto" to REPLY_THEIRS, "hai risposto alla sua storia" to STORY_MINE, "ha risposto alla tua storia" to STORY_THEIRS,
        "hai risposto alla sua istantanea" to STORY_MINE, "ha risposto alla tua istantanea" to STORY_THEIRS)

    private fun label(text: String): String? {
        val s = plain(text)
        if (s.length > 40) return null
        return LABELS.map { (l, k) -> k to similarity(s, l) }.filter { it.second >= 0.8 }.maxByOrNull { it.second }?.first
    }

    /** Lowercase letters, digits and single spaces, accents removed. */
    fun plain(s: String): String = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "").replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    fun similarity(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) {
                val tmp = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return 1.0 - d[b.length].toDouble() / maxOf(a.length, b.length)
    }
    private val NOISE = Regex("^(visualizzato|inviato|consegnato|visto|modificato|storia non disponibile)\\b.*|^scrivi un messaggio.*", RegexOption.IGNORE_CASE)
    private val MEDIA = Regex("^(foto|video|messaggio vocale|audio|\\[vocale\\])\\W{0,3}\\w?$", RegexOption.IGNORE_CASE)
    // voice message: a duration inside the bubble and "Visualizza trascrizione" under the waveform
    private val DURATION = Regex("^\\d{1,2}:\\d{2}$")
    private val TRANSCRIPT = Regex("^visualizza trascrizione$", RegexOption.IGNORE_CASE)
    // an opened transcript: the spoken text inside the voice bubble, closed by "Mostra meno" (or "Mostra altro")
    private val TRANSCRIPT_END = Regex("^mostra (meno|altro|di più)$", RegexOption.IGNORE_CASE)
    // the profile card Instagram shows at the very start of a chat ends with this button
    private val PROFILE_BUTTON = Regex("^visualizza profilo$", RegexOption.IGNORE_CASE)

    private enum class Side { THEIRS, MINE, OTHER }
    private class Group(val side: Side, val lines: MutableList<Line>, val label: String?)

    fun read(lines: List<Line>, width: Int, height: Int, pixels: Pixels? = null, shotDate: LocalDate? = null): Page {
        val w = width.toDouble()
        val sorted = lines.filter { it.text.isNotBlank() }.sortedWith(compareBy({ it.t }, { it.l }))

        // header: the @handle under the display name, top of the screen
        // header: display name (may be emoji only, or a script OCR cannot read) above the @handle; the handle is
        // the lowest header line
        val header = sorted.filter { it.t > 0.035 * height && it.b < 0.11 * height && it.l > 0.2 * w && it.l < 0.7 * w }
        val handleLine = header.lastOrNull()?.takeIf { HANDLE.matches(cleanHandle(it.text)) }
        val nameLine = handleLine?.let { h -> header.lastOrNull { it.b <= h.t + 4 } }
        val profileCard = sorted.firstOrNull { PROFILE_BUTTON.matches(it.text.trim()) }
        val contentTop = profileCard?.let { it.b + (0.01 * w).toInt() }
            ?: handleLine?.let { it.b + (0.01 * w).toInt() } ?: (0.095 * height).toInt()
        val input = sorted.firstOrNull { it.t > 0.8 * height && it.text.lowercase().startsWith("scrivi un messagg") }
        val contentBottom = input?.let { it.t - (0.02 * w).toInt() } ?: (0.93 * height).toInt()
        val body = sorted.filter { it.t >= contentTop && it.b <= contentBottom }

        // right-hand time column (swiped screenshot) and centred separators
        val times = body.filter { it.l > 0.78 * w && TIME.matches(it.text.trim()) }
        val swiped = times.size >= 2
        val separators = body.filter { it !in times && kotlin.math.abs((it.l + it.r) / 2 - w / 2) < 0.1 * w && isSeparator(it.text.trim()) }
        val rest = body.filter { it !in times && it !in separators && !NOISE.matches(it.text.trim()) && !DURATION.matches(it.text.trim()) }
            .map { if (TRANSCRIPT.matches(it.text.trim())) it.copy(text = "[vocale]") else it }
        val timeList = times.map { it.cy to parseTime(it.text.trim())!! }
        val sepList = separators.map { it.cy to it.text.trim() }
        if (swiped) return Page(handleLine?.let { cleanHandle(it.text) }, nameLine?.let { cleanName(it.text) }, width, height, emptyList(), sepList, timeList, true, rest)

        // group the remaining lines into bubbles (labels stay single lines)
        val groups = mutableListOf<Group>()
        for (ln in rest) {
            val txt = ln.text.trim()
            val lab = label(txt)
            if (lab != null) {
                groups += Group(Side.OTHER, mutableListOf(ln), lab); continue
            }
            // lines of one bubble share its left edge (text is left-aligned inside every bubble) and sit close
            val last = groups.lastOrNull()?.takeIf { it.label == null }
            val prev = last?.lines?.last()
            val sameBubble = prev != null && ln.t - prev.t < maxOf(1.6 * prev.h, 0.075 * w) && kotlin.math.abs(ln.l - prev.l) < 0.025 * w
            if (sameBubble) last!!.lines += ln else groups += Group(Side.OTHER, mutableListOf(ln), null)
        }
        // whose bubble: decided on the whole bubble (a wrapped last line of mine does not reach the margin)
        groups.replaceAll { g ->
            if (g.label != null) g else Group(when {
                g.lines.minOf { it.l } < 0.205 * w -> Side.THEIRS
                g.lines.maxOf { it.r } > 0.927 * w -> Side.MINE
                // "Foto ▶": the icon is not text, so the line stops short of the margin
                g.lines.size == 1 && MEDIA.matches(g.lines[0].text.trim()) ->
                    if ((g.lines[0].l + g.lines[0].r) / 2 > w / 2) Side.MINE else Side.THEIRS
                else -> Side.OTHER
            }, g.lines, null)
        }

        val out = mutableListOf<Message>()
        var i = 0
        var pendingStory: Boolean? = null       // true = my story reply follows, false = theirs
        var pendingLabelTop: Int? = null
        while (i < groups.size) {
            val g = groups[i]
            val top = g.lines.minOf { it.t }; val bottom = g.lines.maxOf { it.b }
            when {
                g.label == STORY_MINE || g.label == STORY_THEIRS -> {
                    pendingStory = g.label == STORY_MINE; pendingLabelTop = top; i++
                }
                g.label != null -> {
                    // reply label: the next bubble is the quoted (older) message, the one after is the real reply;
                    // the label says whose reply it is, which beats geometry for bubbles near the thresholds
                    val quote = groups.getOrNull(i + 1)?.takeIf { it.label == null }
                    val reply = groups.getOrNull(i + 2)?.takeIf { it.label == null }
                    if (quote != null && reply != null) {
                        val side = if (g.label == REPLY_MINE) Side.MINE else Side.THEIRS
                        out += message(Group(side, reply.lines, null), top, pendingStory, quote.lines.joinToString(" ") { it.text.trim() }, pixels, w)
                        pendingStory = null; pendingLabelTop = null
                        i += 3
                    } else i++
                }
                // a bubble cut by the top edge whose label is off screen (e.g. a quote): nothing reliable in it
                g.side == Side.OTHER && top < contentTop + 0.06 * w -> i++
                g.side == Side.OTHER -> {
                    // text inside a shared post / video thumbnail; a caption right below that starts with the
                    // card's account name belongs to the card too
                    // card account name, then the picture (whose text may look like bubbles), then a caption that
                    // starts with the account name again: everything up to that caption is the card
                    val owner = g.lines.first().text.trim().split(" ").first()
                    // the picture can hold lots of text (many groups), so look as far as a card can reach: about
                    // 1.6 widths below the account name (a square or 4:5 picture plus header)
                    val reach = top + 1.6 * w
                    val caption = if (owner.length >= 3 && HANDLE.matches(owner)) (i + 1 until groups.size)
                        .takeWhile { groups[it].lines.first().t < reach }
                        .firstOrNull { groups[it].label != null || groups[it].lines.first().text.trim().startsWith("$owner ") }
                        ?.takeIf { groups[it].label == null } else null
                    var end = i + 1
                    if (caption != null) end = caption + 1
                    else while (end < groups.size && groups[end].label == null && groups[end].side == Side.OTHER) end++
                    val all = groups.subList(i, end).flatMap { it.lines }
                    val mine = all.map { (it.l + it.r) / 2 }.average() > w / 2
                    out += Message(mine, owner, Kind.SHARE, all.minOf { it.t }, all.maxOf { it.b }, all.minOf { it.t })
                    i = end
                }
                else -> {
                    out += message(g, pendingLabelTop ?: top, pendingStory, null, pixels, w)
                    pendingStory = null; pendingLabelTop = null
                    i++
                }
            }
        }

        val dated = assignDays(out, sepList, shotDate)
        return Page(handleLine?.let { cleanHandle(it.text) }, nameLine?.let { cleanName(it.text) }, width, height, dated, sepList, timeList, false, rest)
    }

    private fun message(g: Group, blockTop: Int, story: Boolean?, quote: String?, pixels: Pixels?, w: Double): Message {
        val transcript = g.lines.size > 1 && TRANSCRIPT_END.matches(g.lines.last().text.trim())
        val lines = if (transcript) g.lines.dropLast(1) else g.lines
        val mine = g.side == Side.MINE
        // a transcript is joined with spaces: its line breaks are only wrapping
        val text = if (transcript) lines.joinToString(" ") { it.text.trim() } else lines.joinToString("\n") { it.text.trim() }
        val kind = if (transcript) Kind.AUDIO else if (lines.size == 1 && MEDIA.matches(text)) when (text.lowercase().substringBefore(' ').take(5)) {
            "video" -> Kind.VIDEO; "messa", "audio", "[voca" -> Kind.AUDIO; else -> Kind.PHOTO
        } else Kind.TEXT
        val top = lines.minOf { it.t }; val bottom = lines.maxOf { it.b }
        val left = lines.minOf { it.l }
        return Message(mine, text, kind, top, bottom, minOf(blockTop, top),
            story = story != null && story == mine, quote = quote,
            reacted = pixels != null && hasReaction(pixels, left, bottom, w))
    }

    /** A reaction is a small pill just below the bubble's left side holding a bright warm emoji (❤️ 😂 🔥 …). */
    private fun hasReaction(px: Pixels, textLeft: Int, textBottom: Int, w: Double): Boolean {
        val x0 = (textLeft - 0.06 * w).toInt().coerceAtLeast(0); val x1 = (textLeft + 0.07 * w).toInt()
        val y0 = (textBottom + 0.035 * w).toInt(); val y1 = (textBottom + 0.095 * w).toInt()
        var hits = 0
        for (y in y0 until y1 step 2) for (x in x0 until x1 step 2) {
            val c = px.argb(x, y)
            val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
            val max = maxOf(r, g, b); val min = minOf(r, g, b)
            if (max < 190 || max - min < 110) continue           // bright and saturated only
            if (r == max && b < 0.6 * r) hits++                    // red / orange / yellow hues
        }
        return hits >= 12
    }

    private fun cleanHandle(s: String) = s.trim().replace('–', '_').replace('—', '_').replace(" ", "")
    private fun cleanName(s: String) = s.trim().removeSuffix(">").trim()

    /**
     * The stored chat this page belongs to. The export has no usernames (its folder names come from the display
     * name), so the evidence is the text: the chat holding most of the page's messages, else the display name.
     */
    fun findChat(page: Page, chats: List<Chat>): Chat? = findChat(page.messages, page.name, chats)

    fun findChat(messages: List<Message>, displayName: String?, chats: List<Chat>): Chat? {
        val texts = messages.filter { it.kind == Kind.TEXT }.map { plain(it.text) }.filter { it.length >= 4 }
        if (texts.isNotEmpty()) {
            val best = chats.map { c ->
                val theirs = c.messages.takeLast(3000).mapNotNull { m -> m.text?.let(::plain) }.toHashSet()
                c to texts.count { t -> t in theirs || theirs.any { it.length in (t.length * 3 / 4)..(t.length * 4 / 3 + 1) && similarity(it, t) >= 0.85 } }
            }.maxByOrNull { it.second }
            if (best != null && best.second >= maxOf(2, texts.size / 3)) return best.first
        }
        val name = displayName?.let(::plain)?.takeIf { it.isNotEmpty() } ?: return null
        return chats.filter { plain(it.name) == name || it.handle.lowercase() == name.replace(" ", "") }.singleOrNull()
    }

    private fun isSeparator(s: String) = SEP_WEEKDAY.matches(s) || SEP_DATE.matches(s) || SEP_REL.matches(s)

    private fun parseTime(s: String): LocalTime? = TIME.find(s)?.let { m ->
        val h = m.groupValues[1].toInt(); val mi = m.groupValues[2].toInt()
        if (h in 0..23 && mi in 0..59) LocalTime.of(h, mi) else null
    }

    /** Day and time stated by a separator, relative to the date the screenshot was taken. */
    fun parseSeparator(s: String, shotDate: LocalDate): Pair<LocalDate, LocalTime>? {
        SEP_DATE.matchEntire(s)?.let { m ->
            val (d, mon, y, h, mi) = m.destructured
            val month = MONTHS.indexOf(mon.lowercase().take(3)) + 1
            var date = LocalDate.of(if (y.isNotEmpty()) y.toInt() else shotDate.year, month, d.toInt())
            if (y.isEmpty() && date.isAfter(shotDate)) date = date.minusYears(1)
            return date to LocalTime.of(h.toInt(), mi.toInt())
        }
        SEP_WEEKDAY.matchEntire(s)?.let { m ->
            val (wd, h, mi) = m.destructured
            val dow = WEEKDAYS.getValue(wd.lowercase().take(3))
            var date = shotDate.minusDays(1)
            while (date.dayOfWeek != dow) date = date.minusDays(1)
            return date to LocalTime.of(h.toInt(), mi.toInt())
        }
        SEP_REL.matchEntire(s)?.let { m ->
            val (rel, h, mi) = m.destructured
            return (if (rel.equals("ieri", true)) shotDate.minusDays(1) else shotDate) to LocalTime.of(h.toInt(), mi.toInt())
        }
        return null
    }

    /** Day from the nearest separator above; the first message after a separator also gets its time. */
    private fun assignDays(msgs: List<Message>, seps: List<Pair<Int, String>>, shotDate: LocalDate?): List<Message> {
        if (shotDate == null) return msgs
        val parsed = seps.mapNotNull { (y, s) -> parseSeparator(s, shotDate)?.let { y to it } }
        return msgs.map { m ->
            val sep = parsed.lastOrNull { it.first < m.blockTop } ?: return@map m
            val first = msgs.firstOrNull { it.blockTop > sep.first } === m
            m.copy(day = sep.second.first, time = if (first) sep.second.second else m.time)
        }
    }

    /**
     * Whether [swiped] was taken at the same spot as [page]: same chat, and most bubbles of the page have a line
     * at the same height in the swiped shot with the same text (theirs cut on the left, so: its ending).
     */
    fun sameSpot(page: Page, swiped: Page): Boolean {
        if (!swiped.swiped || page.swiped || page.handle != swiped.handle || page.messages.isEmpty()) return false
        val slack = 0.015 * page.width
        val hits = page.messages.count { m ->
            val first = page.lines.firstOrNull { it.t == m.top }?.let { plain(it.text) } ?: return@count false
            swiped.lines.any { s -> kotlin.math.abs(s.t - m.top) < slack && plain(s.text).let { t -> t.length >= 2 && first.endsWith(t.takeLast(maxOf(2, t.length - 2))) } }
        }
        return hits >= 0.6 * page.messages.size
    }

    /** Times from a swiped screenshot of the same spot: the time whose height falls in the message's block. */
    fun withTimes(page: Page, swiped: Page): Page {
        if (swiped.times.isEmpty()) return page
        val slack = (0.012 * page.width).toInt()
        return page.copy(messages = page.messages.map { m ->
            val c = (m.blockTop + m.bottom) / 2
            val t = swiped.times.filter { it.first in (m.blockTop - slack)..(m.bottom + slack) }.minByOrNull { kotlin.math.abs(it.first - c) }
            if (t != null) m.copy(time = t.second) else m
        })
    }
}
