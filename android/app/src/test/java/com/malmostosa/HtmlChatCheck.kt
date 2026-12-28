package com.malmostosa

import com.malmostosa.core.ExportParser
import com.malmostosa.core.Merge
import com.malmostosa.core.Shot
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Optional, never committed: the HTML export read like the JSON one, on the owner's files (JSON_ZIP, HTML_ZIP). */
class HtmlChatCheck {
    private fun read(z: String) = ExportParser.Builder().apply { File(z).inputStream().use { ExportParser.readZip(it, ::add) } }.raw()

    @Test fun html_matches_json() {
        val jz = System.getenv("JSON_ZIP"); val hz = System.getenv("HTML_ZIP"); assumeTrue(jz != null && hz != null)
        val json = Merge.merge(null, read(jz!!), listOf("json"), 0).data
        val htmlRes = Merge.merge(null, read(hz!!), listOf("html"), 0)
        val html = htmlRes.data
        val jsonEnd = json.chats.maxOf { c -> c.messages.maxOf { it.ts } }
        val htmlStart = html.chats.minOf { c -> c.messages.minOf { it.ts } }
        println("JSON: ${json.chats.size} chat, me=${json.me} | HTML: ${html.chats.size} chat (+${html.otherThreads.size} gruppi/vuote), me=${html.me}")
        var both = 0; var matched = 0; var sideOk = 0; var nameSame = 0; var chatsBoth = 0
        val misses = ArrayList<String>()
        for (h in html.chats) {
            val j = json.chats.firstOrNull { it.id == h.id } ?: continue
            chatsBoth++; if (j.name == h.name) nameSame++
            val jw = j.messages.filter { it.ts in (htmlStart + 60_000) until (jsonEnd - 60_000) }
            for (m in h.messages.filter { it.ts in (htmlStart + 60_000) until (jsonEnd - 60_000) }) {
                both++
                val hit = jw.firstOrNull { kotlin.math.abs(it.ts - m.ts) < 60_000 && Shot.plain(it.text.orEmpty()) == Shot.plain(m.text.orEmpty()) && it.share == m.share }
                if (hit != null) { matched++; if (hit.mine == m.mine) sideOk++ }
                else if (misses.size < 8) misses += "${if (m.mine) "io" else "lei"} share=${m.share} media=${m.media} «${m.text.orEmpty().take(30)}» | JSON vicino: " +
                    j.messages.filter { kotlin.math.abs(it.ts - m.ts) < 120_000 }.joinToString { "${if (it.mine) "io" else "lei"} share=${it.share} media=${it.media} link=${it.link != null} «${it.text.orEmpty().take(25)}» Δ${(it.ts - m.ts) / 1000}s" }
            }
        }
        println("chat in comune: $chatsBoth (stesso nome: $nameSame) | messaggi HTML nel periodo comune: $both, ritrovati nel JSON: $matched, lato giusto: $sideOk")
        misses.forEach { println("  non ritrovato: $it") }
        // HTML imported on top of the JSON: only what came after the JSON should be new, no doubles
        val merged = Merge.merge(json, read(hz), listOf("html"), 1)
        val after = html.chats.sumOf { c -> c.messages.count { it.ts >= jsonEnd + 60_000 } }
        val doubles = merged.data.chats.sumOf { c -> c.messages.zipWithNext().count { (a, b) -> a.coarse != b.coarse && b.ts - a.ts < 60_000 && Shot.plain(a.text.orEmpty()) == Shot.plain(b.text.orEmpty()) && a.mine == b.mine } }
        println("HTML sopra JSON: messaggi nuovi ${merged.report.newMessages} (dopo la fine del JSON: $after) | doppioni rimasti: $doubles | chat rinominate: ${merged.report.renamedChats}")
        val reverse = Merge.merge(html, read(jz), listOf("json"), 2).data
        val coarseLeft = reverse.chats.sumOf { c -> c.messages.count { it.coarse && it.ts < jsonEnd - 60_000 } }
        val dup2 = reverse.chats.sumOf { c -> c.messages.zipWithNext().count { (a, b) -> b.ts - a.ts < 60_000 && a.coarse != b.coarse && Shot.plain(a.text.orEmpty()) == Shot.plain(b.text.orEmpty()) && a.mine == b.mine } }
        println("JSON sopra HTML: copie al minuto rimaste nel periodo del JSON: $coarseLeft | doppioni: $dup2 | messaggi: ${reverse.chats.sumOf { it.messages.size }} contro ${merged.data.chats.sumOf { it.messages.size }} nell'altro ordine")
        println("reazioni lette in HTML: ${html.chats.sumOf { c -> c.messages.sumOf { it.theirRx + it.myRx } }} | media: " + html.chats.flatMap { it.messages }.groupingBy { it.media }.eachCount() + " | storie: ${html.chats.sumOf { c -> c.messages.count { it.story } }}")
        println("attività storie in HTML: " + read(hz).outside.mapValues { it.value.values.sumOf { l -> l.size } })
    }
}
