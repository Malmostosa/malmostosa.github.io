package com.malmostosa

import com.malmostosa.core.ExportParser
import com.malmostosa.core.Gender
import com.malmostosa.core.Json
import com.malmostosa.core.Links
import com.malmostosa.core.Merge
import com.malmostosa.core.Stats
import com.malmostosa.core.Verdicts
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Optional, never committed: how many chats link to an account on the owner's real exports (REAL_EXPORTS = zips
 *  imported in order, path-separated; LABELS = labels.json for the chats that count). Prints, asserts nothing. */
class LinksCheck {
    @Suppress("UNCHECKED_CAST")
    @Test fun links_on_real_export() {
        val zips = System.getenv("REAL_EXPORTS"); assumeTrue(zips != null)
        var d: com.malmostosa.core.ExportData? = null
        for (z in zips!!.split(File.pathSeparator)) {
            val raw = ExportParser.Builder().apply { File(z).inputStream().use { ExportParser.readZip(it, ::add) } }.raw()
            d = Merge.merge(d, raw, listOf(z), System.currentTimeMillis()).data
        }
        val data = d!!
        val lab = System.getenv("LABELS")?.let { Json.parse(File(it).readText()) as Map<String, Any?> }.orEmpty()
        val ids = data.chats.filter { (lab[it.id] as? Boolean) ?: (Gender.guess(it).guess == "f") }.map { it.id }.toSet()
        val links = Links.automatic(data, ids)
        val v = Verdicts.compute(data, ids, Stats.exportEnd(data, System.currentTimeMillis()))
        val accounts = Links.accounts(data)
        val pre = v.filter { it.label == "preciosa" }
        println("chat che contano: ${ids.size} | collegate da sole: ${links.size} (dai link condivisi: ${ids.count { id -> data.chats.first { it.id == id }.hints.isNotEmpty() }} con indizi) | nelle liste follower/seguiti: ${links.values.count { it in accounts }}")
        println("i miei nomi utente: " + data.chats.flatMap { c -> c.hints.keys.filter { it.startsWith("~") }.map { it.drop(1) } }.groupingBy { it }.eachCount().entries.sortedBy { -it.value }.take(5))
        println("esempi: " + links.entries.take(25).joinToString { (id, u) -> data.chats.first { it.id == id }.name + "=@" + u })
        println("preciose: ${pre.size} | collegate: ${pre.count { it.id in links }}")
        val end = Stats.exportEnd(data, System.currentTimeMillis())
        println("attività fuori chat (account): " + data.outside.mapValues { it.value.size }.toString() + " | like ai post in tutto: " + data.outside[com.malmostosa.core.Outside.Kind.POST_LIKE]?.values?.sumOf { it.size })
        v.filter { it.id in links }.take(12).forEach { x ->
            val o = com.malmostosa.core.Outside.summary(data, data.chats.first { it.id == x.id }, links[x.id]!!, end)
            println("  ${x.label} ${x.name.take(14)} @${links[x.id]}: like storie ${o.storyLikes}, like post ${o.postLikes}, adesivi ${o.stickers}, lei risposte ${o.herStoryReplies}${if (o.chasing) " LA INSEGUI" else ""}")
        }
        val all = data.chats.flatMap { it.messages }
        println("chiamate: ${all.count { it.callSec > 0 }} (${all.sumOf { it.callSec } / 3600} ore) | media: " + all.groupingBy { it.media }.eachCount() +
            " | link condivisi: ${all.count { it.link != null }} | emoji reazioni sue: " + all.flatMap { m -> Regex("\\X").findAll(m.theirEmoji).map { it.value }.toList() }.groupingBy { it }.eachCount().entries.sortedBy { -it.value }.take(5))
        println("sfuggenti: " + Links.lost(data, v, links).joinToString { "${it.verdict.name}=@${it.username}" })
        println("trattate malamente: " + Links.dropped(data, v, links).joinToString { "${it.verdict.name}=@${it.username}" })
    }
}
