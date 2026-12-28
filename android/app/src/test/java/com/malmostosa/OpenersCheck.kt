package com.malmostosa

import com.malmostosa.core.ExportParser
import com.malmostosa.core.Gender
import com.malmostosa.core.Json
import com.malmostosa.core.Merge
import com.malmostosa.core.Stats
import com.malmostosa.core.Verdicts
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Optional, never committed: what "Falla innamorarla" finds on the owner's real export. Prints, asserts nothing. */
class OpenersCheck {
    @Suppress("UNCHECKED_CAST")
    @Test fun openers_on_real_export() {
        val zips = System.getenv("REAL_EXPORTS"); assumeTrue(zips != null)
        var d: com.malmostosa.core.ExportData? = null
        for (z in zips!!.split(File.pathSeparator)) {
            val raw = ExportParser.Builder().apply { File(z).inputStream().use { ExportParser.readZip(it, ::add) } }.raw()
            d = Merge.merge(d, raw, listOf(z), System.currentTimeMillis()).data
        }
        val data = d!!
        val lab = System.getenv("LABELS")?.let { Json.parse(File(it).readText()) as Map<String, Any?> }.orEmpty()
        val ids = data.chats.filter { (lab[it.id] as? Boolean) ?: (Gender.guess(it).guess == "f") }.map { it.id }.toSet()
        val end = Stats.exportEnd(data, System.currentTimeMillis())
        val ph = com.malmostosa.core.Phases.compute(data, ids, Verdicts.compute(data, ids, end), end)
        println("FASI: sviluppate ${ph.developed}, morte ${ph.died}, proposta al messaggio n. ${ph.proposalAt}")
        ph.examples.forEach { (k, l) -> println("  $k: ${l.size} esempi" + (l.firstOrNull()?.let { e -> " | es. ${e.outcome} | " + e.messages.withIndex().joinToString(" / ") { (i, m) -> (if (i in e.key) "*" else "") + (if (m.mine) "io: " else "lei: ") + (m.text ?: "[media]").take(30) } } ?: "")) }
        ph.facts.forEach { println("  ${it.label}: ${it.developed} contro ${it.died}") }
        val again = com.malmostosa.core.Recontact.compute(data, Verdicts.compute(data, ids, end), System.currentTimeMillis(), java.time.ZoneId.of("Europe/Rome"))
        println("da ricontattare: " + again.joinToString { "${it.verdict.label} ${it.verdict.name.take(12)} ${it.days}gg ${if (it.lastMine) "ultimo tuo" else "ultimo suo"} ${it.when_ ?: ""}" })
    }
}
