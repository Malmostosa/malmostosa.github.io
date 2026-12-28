package com.malmostosa

import com.malmostosa.core.ExportParser
import com.malmostosa.core.Gender
import com.malmostosa.core.Json
import com.malmostosa.core.Stats
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId

/**
 * Optional check on the owner's real export, never committed: runs only when REAL_EXPORT points at the zip
 * and REAL_GOLDEN at the Python output for it (written to android/build/). Skipped otherwise.
 */
@Suppress("UNCHECKED_CAST")
class RealExportCheck {
    @Test fun real_export_matches_python() {
        val zip = System.getenv("REAL_EXPORT"); val golden = System.getenv("REAL_GOLDEN")
        assumeTrue(zip != null && golden != null)
        val g = Json.parse(File(golden!!).readText()) as Map<String, Any?>
        // several zips (path-separated) are read as one export, like importer.load_export on export/
        val data = ExportParser.Builder().apply { zip!!.split(File.pathSeparator).forEach { z -> File(z).inputStream().use { ExportParser.readZip(it, ::add) } } }.build()
        val now = System.currentTimeMillis()
        val a = Stats.analytics(data, ZoneId.of("Europe/Rome"), now)
        fun num(x: Any?) = (x as Number).toInt()
        assertEquals(num(g["threads"]), data.threadCount)
        assertEquals(num(g["contacts"]), data.chats.size)
        val t = g["totals"] as Map<String, Any?>
        assertEquals(listOf("messages", "sent", "received", "shares_sent", "shares_received").map { num(t[it]) },
            listOf(a.messages, a.sent, a.received, a.sharesSent, a.sharesReceived))
        val f = g["funnel"] as Map<String, Any?>
        assertEquals(listOf("opened", "replied", "talked", "date", "they_opened").map { num(f[it]) },
            a.funnel.let { listOf(it.opened, it.replied, it.talked, it.date, it.theyOpened) })
        assertEquals((g["best"] as List<Map<String, Any?>>).map { listOf(num(it["day"]), num(it["slot"]), num(it["median"]), num(it["n"])) },
            a.replySpeed.best.map { listOf(it.day, it.slot, it.median.toInt(), it.n) })
        val gi = g["interest"] as List<Map<String, Any?>>
        assertEquals(num(g["interest_count"]), a.interestCount)
        assertEquals(gi.map { listOf(it["id"], num(it["story_replies"]), num(it["reactions"]), num(it["recent"]), num(it["before"]), it["trend"], num(it["closing_likes"])) },
            a.interest.map { listOf(it.id, it.storyReplies, it.reactions, it.recent, it.before, it.trend, it.closingLikes) })
        val ids = data.chats.filter { Gender.guess(it).guess == "f" }.map { it.id }.toSet()
        val v = com.malmostosa.core.Verdicts.compute(data, ids, Stats.exportEnd(data, now))
        val gv = g["verdicts"] as List<Map<String, Any?>>
        fun ni(x: Any?) = (x as Number?)?.toInt()
        assertEquals(gv.map { listOf(it["id"], it["label"], it["source"], ni(it["messages"]), ni(it["her"]), ni(it["me"]), it["reasons"], it["before"]) },
            v.map { listOf(it.id, it.label, it.source, it.messages, it.her, it.me, it.reasons, it.before) })
        val gender = g["gender"] as Map<String, List<Any?>>
        val wrong = data.chats.filter { c ->
            val e = gender[c.id]!!; val k = Gender.guess(c)
            listOf(e[0], e[1], num(e[2]), num(e[3])) != listOf(k.guess, k.source, k.f, k.m)
        }.map { it.id }
        assertEquals("gender differs on ${wrong.size} chats", emptyList<String>(), wrong)
    }
}
