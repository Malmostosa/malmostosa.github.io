package com.malmostosa

import com.malmostosa.core.ExportParser
import com.malmostosa.core.Merge
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Optional: memory used while importing the owner's zips the way the app does (REAL_EXPORTS, path-separated). */
class ImportMemCheck {
    private fun used(): Long { System.gc(); Thread.sleep(200); System.gc(); val r = Runtime.getRuntime(); return (r.totalMemory() - r.freeMemory()) / 1_000_000 }

    @Test fun import_memory() {
        val zips = System.getenv("REAL_EXPORTS"); assumeTrue(zips != null)
        var peak = 0L
        val watcher = Thread { while (true) { val r = Runtime.getRuntime(); peak = maxOf(peak, (r.totalMemory() - r.freeMemory()) / 1_000_000); try { Thread.sleep(20) } catch (_: InterruptedException) { break } } }.apply { isDaemon = true; start() }
        println("inizio: ${used()} MB")
        val b = ExportParser.Builder()
        for (z in zips!!.split(File.pathSeparator)) {
            val t0 = System.currentTimeMillis()
            File(z).inputStream().use { input ->
                ExportParser.readZip(input) { path, text ->
                    val before = peak
                    b.add(path, text)
                    if (text.length > 5_000_000) println("  ${path.substringAfterLast('/')}: ${text.length / 1_000_000} M caratteri, picco ${peak} MB (prima ${before})")
                }
            }
            println("${File(z).name}: ${(System.currentTimeMillis() - t0) / 1000} s, in uso ${used()} MB, picco ${peak} MB")
        }
        val d = Merge.merge(null, b.raw(), zips.split(File.pathSeparator), 0).data
        println("dopo il merge: in uso ${used()} MB, picco $peak MB, chat ${d.chats.size}")
        val zone = java.time.ZoneId.of("Europe/Rome"); val now = System.currentTimeMillis()
        fun step(name: String, f: () -> Any?) { val t = System.currentTimeMillis(); peak = 0; f(); println("  $name: ${System.currentTimeMillis() - t} ms, picco $peak MB") }
        val end = com.malmostosa.core.Stats.exportEnd(d, now)
        step("Stats.contacts") { com.malmostosa.core.Stats.contacts(d, now, end) }
        step("Stats.analytics") { com.malmostosa.core.Stats.analytics(d, zone, now, end) }
        step("Gender") { d.chats.associate { it.id to com.malmostosa.core.Gender.guess(it) } }
        step("StyleProfile") { com.malmostosa.core.StyleProfile.of(d) }
        val ids = d.chats.map { it.id }.toSet()
        var v: List<com.malmostosa.core.Verdicts.Verdict> = emptyList()
        step("Verdicts") { v = com.malmostosa.core.Verdicts.compute(d, ids, end) }
        step("Phases") { com.malmostosa.core.Phases.compute(d, ids, v, end) }
        step("Links") { com.malmostosa.core.Links.automatic(d, ids) }
        step("Store.save") { com.malmostosa.core.Store(java.nio.file.Files.createTempDirectory("m").toFile()).save(d) }
        watcher.interrupt()
    }
}
