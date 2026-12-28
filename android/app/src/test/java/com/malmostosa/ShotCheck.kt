package com.malmostosa

import com.malmostosa.core.ExportParser
import com.malmostosa.core.Json
import com.malmostosa.core.Msg
import com.malmostosa.core.Shot
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.imageio.ImageIO

/**
 * Measures the screenshot reader against the export, which holds the true messages. Optional, never committed:
 * runs only when SHOTS points at a folder of screenshots + their .ocr.json (from OcrDump on the phone) and
 * REAL_EXPORT at the export zip. SHOT_DATE (yyyy-mm-dd) is the day the screenshots were taken.
 */
@Suppress("UNCHECKED_CAST")
class ShotCheck {
    private val zone = ZoneId.of("Europe/Rome")

    // OCR gets the count of repeated letters wrong ("Siiii" for "Siiiiii", "Giurooo00"): runs fold to one letter
    private fun norm(s: String) = Shot.plain(s).replace('0', 'o').replace(Regex("(\\p{L})\\1+"), "$1")

    private fun lev(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) {
                val tmp = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return d[b.length]
    }

    private fun sim(a: String, b: String): Double {
        val x = norm(a); val y = norm(b)
        if (x.isEmpty() && y.isEmpty()) return 1.0
        return 1.0 - lev(x, y).toDouble() / maxOf(x.length, y.length)
    }

    @Test fun shots_vs_export() {
        val dirPath = System.getenv("SHOTS"); val zip = System.getenv("REAL_EXPORT")
        assumeTrue(dirPath != null && zip != null)
        val shotDate = System.getenv("SHOT_DATE")?.let(LocalDate::parse) ?: LocalDate.now()
        val data = ExportParser.Builder().apply { File(zip!!).inputStream().use { ExportParser.readZip(it, ::add) } }.build()

        val pages = File(dirPath!!).listFiles { f -> f.name.endsWith(".ocr.json") }!!.sortedBy { it.name }.map { f ->
            val j = Json.parse(f.readText()) as Map<String, Any?>
            val lines = (j["lines"] as List<Map<String, Any?>>).map {
                Shot.Line(it["text"] as String, (it["l"] as Number).toInt(), (it["t"] as Number).toInt(), (it["r"] as Number).toInt(), (it["b"] as Number).toInt())
            }
            val img = ImageIO.read(File(f.path.removeSuffix(".ocr.json")))
            val page = Shot.read(lines, (j["width"] as Number).toInt(), (j["height"] as Number).toInt(),
                { x, y -> if (x in 0 until img.width && y in 0 until img.height) img.getRGB(x, y) else 0 }, shotDate)
            Triple(f.name.removeSuffix(".ocr.json"), page, (j["ms"] as Number).toInt())
        }

        var found = 0; var total = 0; var sideOk = 0; var errChars = 0; var chars = 0; var missed = 0
        var timeChecked = 0; var timeOk = 0
        for ((name, rawPage, ms) in pages) {
            if (rawPage.swiped) continue
            val swiped = pages.firstOrNull { Shot.sameSpot(rawPage, it.second) }?.second
            val page = if (swiped != null) Shot.withTimes(rawPage, swiped) else rawPage
            val chat = Shot.findChat(page, data.chats)
            println("\n=== $name  @${page.handle}  (${page.name})  ocr ${ms} ms  chat: ${chat?.let { it.name + " (" + it.id + ")" } ?: "NON TROVATA"}" +
                (if (swiped != null) "  + orari da screenshot trascinato" else ""))
            val msgs = chat?.messages.orEmpty()
            val matched = mutableSetOf<Int>()
            // anchor: where the longest message on the page sits in the export; short ones ("siii") match anywhere
            val pool0 = msgs.withIndex().filter { !it.value.text.isNullOrBlank() }
            val longest = page.messages.filter { it.kind == Shot.Kind.TEXT }.maxByOrNull { it.text.length }
            val anchor = longest?.let { l -> pool0.maxByOrNull { sim(it.value.text!!, l.text) }?.index }
            for (m in page.messages) {
                val tag = (if (m.mine) "TU  " else "LEI ") + (if (m.kind != Shot.Kind.TEXT) "[${m.kind}] " else "") +
                    (if (m.story) "[storia] " else "") + (if (m.reacted) "[reazione] " else "") +
                    (m.quote?.let { "[cita: ${it.take(25)}] " } ?: "") +
                    (m.day?.let { "$it " } ?: "") + (m.time?.let { "$it " } ?: "")
                if (m.kind != Shot.Kind.TEXT) { println("  $tag${m.text.replace("\n", " / ")}"); continue }
                total++
                // nearest plausible message: the export holds thousands, so look close to the ones already matched
                val pool = msgs.withIndex().filter { !it.value.text.isNullOrBlank() }
                val near = if (anchor == null) pool else pool.filter { it.index in (anchor - 60)..(anchor + 60) }
                // ties (the same "beeeene dai" twice): the copy closest to the anchor
                val score = { it: IndexedValue<Msg> -> sim(it.value.text!!, m.text) - kotlin.math.abs(it.index - (anchor ?: it.index)) * 1e-4 }
                val best = (near.maxByOrNull(score)?.takeIf { sim(it.value.text!!, m.text) >= 0.75 }
                    ?: pool.maxByOrNull { sim(it.value.text!!, m.text) })
                val s = best?.let { sim(it.value.text!!, m.text) } ?: 0.0
                var verdict = "NON TROVATO"
                if (best != null && s >= 0.75) {
                    found++; matched += best.index
                    val e: Msg = best.value
                    if (e.mine == m.mine) sideOk++
                    val a = norm(e.text!!); errChars += lev(a, norm(m.text)); chars += a.length
                    val t = Instant.ofEpochMilli(e.ts).atZone(zone)
                    var tv = ""
                    if (m.time != null) {
                        timeChecked++
                        val ok = t.toLocalTime().withSecond(0).withNano(0) == m.time && (m.day == null || m.day == t.toLocalDate())
                        if (ok) timeOk++
                        tv = if (ok) " orario ok" else " ORARIO: vero ${t.toLocalDate()} ${t.toLocalTime().withNano(0)}"
                    }
                    verdict = "%.0f%%%s%s".format(s * 100, if (e.mine == m.mine) "" else " LATO SBAGLIATO", tv)
                }
                println("  $tag${m.text.replace("\n", " / ")}   -> $verdict")
            }
            if (matched.size >= 2) {
                val lo = matched.min(); val hi = matched.max()
                val gaps = (lo..hi).filter { it !in matched && !msgs[it].text.isNullOrBlank() && !msgs[it].share }
                    .filter { i -> msgs[i].text!!.let { t -> !t.contains("reacted") && !t.contains("ha reagito") && !t.contains("Mi piace") && !t.contains("Liked a message") && !t.contains("liked a message") } }
                missed += gaps.size
                gaps.forEach { println("  MANCA: ${if (msgs[it].mine) "TU" else "LEI"} ${msgs[it].text!!.take(60)}") }
            }
        }
        println("\nmessaggi di testo letti: $total, ritrovati nell'export: $found, lato giusto: $sideOk, mancanti: $missed")
        println("caratteri sbagliati: $errChars su $chars (%.1f%%)".format(if (chars > 0) 100.0 * errChars / chars else 0.0))
        println("orari controllati: $timeChecked, giusti: $timeOk")
        println("tempo OCR: " + pages.joinToString { "${it.third} ms" })
    }
}
