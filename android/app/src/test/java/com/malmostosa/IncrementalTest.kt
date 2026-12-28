package com.malmostosa

import com.malmostosa.core.ExportData
import com.malmostosa.core.ExportParser
import com.malmostosa.core.Json
import com.malmostosa.core.Merge
import com.malmostosa.core.Stats
import com.malmostosa.core.Store
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

/**
 * Four exports merged one after the other must give what merge.py gives on the same zips
 * (tools/make_android_fixture.py writes incr_*.zip and incr_golden.json; the scenario is described
 * in tests/incremental_fixture.py). Every step also goes through the phone store and back.
 */
@Suppress("UNCHECKED_CAST")
class IncrementalTest {
    private val golden = Json.parse(javaClass.getResource("/incr_golden.json")!!.readText()) as Map<String, Any?>
    private fun num(x: Any?) = (x as Number).toLong()

    private fun raw(name: String) = ExportParser.Builder().apply {
        javaClass.getResourceAsStream("/$name.zip")!!.use { ExportParser.readZip(it, ::add) }
    }.raw()

    @Test fun merges_like_python() {
        val now = num(golden["now"]); val day = num(golden["day"])
        val steps = golden["steps"] as List<Map<String, Any?>>
        val dir = Files.createTempDirectory("incr").toFile()
        val store = Store(dir)
        var data: ExportData? = null
        listOf("incr_a", "incr_b", "incr_c", "incr_d").forEachIndexed { i, name ->
            val at = now + i * day
            val r = Merge.merge(store.load(), raw(name), listOf(name), at)
            store.save(r.data)
            data = store.load()!!
            assertEquals("store round trip, step $name", r.data, data)
            val g = steps[i]
            val rep = g["report"] as Map<String, Any?>
            assertEquals("report $name", listOf(num(rep["new_messages"]), num(rep["new_chats"]), num(rep["chats"]), num(rep["renamed_chats"]), rep["follow"]),
                listOf(r.report.newMessages.toLong(), r.report.newChats.toLong(), r.report.chats.toLong(), r.report.renamedChats.toLong(), r.report.follow))
            val d = data!!
            assertEquals(g["me"], d.me)
            val counts = g["counts"] as Map<String, Any?>
            assertEquals("counts $name", listOf(num(counts["followers"]), num(counts["following"]), num(counts["threads"])),
                listOf(d.followers.size.toLong(), d.following.size.toLong(), d.threadCount.toLong()))
            val gc = g["contacts"] as List<Map<String, Any?>>
            val kc = Stats.contacts(d, at)
            assertEquals("contacts $name", gc.map { listOf(it["id"], it["name"], it["handle"], num(it["messages"]), num(it["my_turns"]), it["aliases"]) },
                kc.map { c ->
                    val chat = d.chats.first { it.id == c.id }
                    listOf(c.id, c.name, c.handle, c.messages.toLong(), c.myTurns.toLong(), chat.aliases.map { listOf(it.name, it.handle) })
                })
            val gch = g["follow_changes"] as Map<String, Any?>?
            val kch = Merge.changes(d)
            if (gch == null) assertEquals(null, kch) else {
                kch!!
                assertEquals("changes $name", listOf(gch["unfollowed_you"], gch["new_followers"], gch["you_unfollowed"], gch["you_followed"],
                    (gch["renamed"] as List<Map<String, Any?>>).map { listOf(it["from"], it["to"]) }, gch["renames_checked"]),
                    listOf(kch.unfollowedYou, kch.newFollowers, kch.youUnfollowed, kch.youFollowed, kch.renamed.map { listOf(it.from, it.to) }, kch.renamesChecked))
            }
        }
        dir.deleteRecursively()
    }
}
