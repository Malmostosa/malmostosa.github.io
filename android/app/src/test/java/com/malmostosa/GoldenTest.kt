package com.malmostosa

import com.malmostosa.core.ExportParser
import com.malmostosa.core.Gender
import com.malmostosa.core.Json
import com.malmostosa.core.Stats
import com.malmostosa.core.fixText
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

/**
 * The Kotlin port must give the same numbers as the Python reference (importer.py + analytics.py)
 * on the same export. Fixture and golden file come from tools/make_android_fixture.py.
 */
@Suppress("UNCHECKED_CAST")
class GoldenTest {
    private val golden = Json.parse(javaClass.getResource("/golden.json")!!.readText()) as Map<String, Any?>
    private val now = (golden["now_ms"] as Number).toLong()
    private val zone = ZoneId.of("Europe/Rome")
    private val data = ExportParser.Builder().apply {
        javaClass.getResourceAsStream("/fixture.zip")!!.use { ExportParser.readZip(it, ::add) }
    }.build()

    private fun num(x: Any?): Double? = (x as? Number)?.toDouble()

    @Test fun owner_and_counts() {
        assertEquals(golden["me"], data.me)
        val counts = golden["counts"] as Map<String, Any?>
        assertEquals(num(counts["followers"]), data.followers.size.toDouble())
        assertEquals(num(counts["following"]), data.following.size.toDouble())
        assertEquals(num(counts["threads"]), data.threadCount.toDouble())
    }

    @Test fun contacts_match() {
        val g = golden["contacts"] as List<Map<String, Any?>>
        val k = Stats.contacts(data, now)
        assertEquals(g.map { it["id"] }, k.map { it.id })
        g.zip(k).forEach { (a, b) ->
            assertEquals(a["name"], b.name)
            assertEquals(a["handle"], b.handle)
            assertEquals(num(a["messages"]), b.messages.toDouble())
            assertEquals(a["last"], b.last)
            assertEquals("reply rate ${b.id}", num(a["reply_rate"]), b.replyRate)
            assertEquals("median ${b.id}", num(a["median_reply_min"]), b.medianReplyMin?.toDouble())
            assertEquals(num(a["my_turns"]), b.myTurns.toDouble())
        }
    }

    @Test fun malmostose_match() {
        val g = golden["malmostose"] as List<Map<String, Any?>>
        val k = Stats.malmostose(data, now)
        assertEquals(g.map { it["username"] }, k.map { it.username })
        assertEquals(g.map { it["followed_label"] }, k.map { it.followedLabel })
    }

    @Test fun analytics_match() {
        val g = golden["analytics"] as Map<String, Any?>
        val a = Stats.analytics(data, zone, now)
        val t = g["totals"] as Map<String, Any?>
        assertEquals(num(t["messages"]), a.messages.toDouble())
        assertEquals(num(t["sent"]), a.sent.toDouble())
        assertEquals(num(t["received"]), a.received.toDouble())
        assertEquals(num(t["shares_sent"]), a.sharesSent.toDouble())
        assertEquals(num(t["shares_received"]), a.sharesReceived.toDouble())
        assertEquals(num(g["started_by_me"]), a.startedByMe)
        val rm = g["reply_minutes"] as Map<String, Any?>
        assertEquals(num(rm["me"]), a.replyMinutesMe?.toDouble())
        assertEquals(num(rm["them"]), a.replyMinutesThem?.toDouble())
        val range = g["range"] as Map<String, Any?>
        assertEquals(range["from"], a.rangeFrom)
        assertEquals(range["to"], a.rangeTo)
        val heat = (g["heatmap"] as List<List<Number>>).map { r -> r.map { it.toInt() } }
        assertEquals(heat, a.heatmap.map { it.toList() })
        val monthly = (g["monthly"] as List<Map<String, Any?>>).map { Triple(it["month"], num(it["sent"])!!.toInt(), num(it["received"])!!.toInt()) }
        assertEquals(monthly, a.monthly.map { Triple(it.month, it.sent, it.received) })
        val top = (g["top_contacts"] as List<Map<String, Any?>>)
        assertEquals(top.map { it["id"] }, a.topContacts.map { it.id })
        assertEquals(top.map { num(it["mine_share"]) }, a.topContacts.map { it.mineShare })
        assertEquals(top.map { num(it["started_by_me"]) }, a.topContacts.map { it.startedByMe })
        val pend = g["pending"] as List<Map<String, Any?>>
        assertEquals(pend.map { it["id"] to it["since"] }, a.pending.map { it.id to it.since })
        assertEquals(num(g["pending_count"]), a.pendingCount.toDouble())
    }

    @Test fun funnel_and_reply_speed_match() {
        val g = golden["analytics"] as Map<String, Any?>
        val a = Stats.analytics(data, zone, now)
        val f = g["funnel"] as Map<String, Any?>
        assertEquals(listOf("opened", "replied", "talked", "date", "they_opened").map { num(f[it])!!.toInt() },
            a.funnel.let { listOf(it.opened, it.replied, it.talked, it.date, it.theyOpened) })
        val rs = g["reply_speed"] as Map<String, Any?>
        assertEquals((rs["n"] as List<List<Number>>).map { r -> r.map { it.toInt() } }, a.replySpeed.n.map { it.toList() })
        assertEquals((rs["median"] as List<List<Number?>>).map { r -> r.map { it?.toLong() } }, a.replySpeed.median.map { it.toList() })
        assertEquals((rs["best"] as List<Map<String, Any?>>).map { listOf(num(it["day"]), num(it["slot"]), num(it["median"]), num(it["n"])) },
            a.replySpeed.best.map { listOf(it.day.toDouble(), it.slot.toDouble(), it.median.toDouble(), it.n.toDouble()) })
    }

    @Test fun gender_guess_matches() {
        val g = golden["contacts"] as List<Map<String, Any?>>
        val byId = data.chats.associateBy { it.id }
        g.forEach { c ->
            val e = c["gender"] as Map<String, Any?>
            val k = Gender.guess(byId[c["id"]]!!)
            assertEquals("gender ${c["id"]}", listOf(e["guess"], e["source"], num(e["f"])!!.toInt(), num(e["m"])!!.toInt()), listOf(k.guess, k.source, k.f, k.m))
        }
    }

    @Test fun marked_analytics_match() {
        val g = golden["analytics_marked"] as Map<String, Any?>
        val keep = data.chats.filter { Gender.guess(it).guess == "f" }.map { it.id }.toSet()
        val a = Stats.analytics(data.copy(chats = data.chats.filter { it.id in keep }), zone, now, Stats.exportEnd(data, now))
        val t = g["totals"] as Map<String, Any?>
        assertEquals(num(t["contacts"]), a.contacts.toDouble())
        assertEquals(num(t["messages"]), a.messages.toDouble())
        val f = g["funnel"] as Map<String, Any?>
        assertEquals(listOf("opened", "replied", "talked", "date", "they_opened").map { num(f[it])!!.toInt() },
            a.funnel.let { listOf(it.opened, it.replied, it.talked, it.date, it.theyOpened) })
        val rs = g["reply_speed"] as Map<String, Any?>
        assertEquals((rs["median"] as List<List<Number?>>).map { r -> r.map { it?.toLong() } }, a.replySpeed.median.map { it.toList() })
    }

    @Test fun interest_matches() {
        val g = golden["analytics"] as Map<String, Any?>
        val a = Stats.analytics(data, zone, now)
        assertEquals(num(g["interest_count"]), a.interestCount.toDouble())
        val gi = g["interest"] as List<Map<String, Any?>>
        assertEquals(gi.map { listOf(it["id"], num(it["story_replies"]), num(it["reactions"]), num(it["my_story_replies"]), num(it["my_reactions"]),
            (it["monthly"] as List<Number>).map { v -> v.toInt() }, num(it["recent"]), num(it["before"]), it["trend"], num(it["closing_likes"])) },
            a.interest.map { listOf(it.id, it.storyReplies.toDouble(), it.reactions.toDouble(), it.myStoryReplies.toDouble(), it.myReactions.toDouble(),
                it.monthly.toList(), it.recent.toDouble(), it.before.toDouble(), it.trend, it.closingLikes.toDouble()) })
    }

    @Test fun verdicts_match() {
        val ids = data.chats.filter { com.malmostosa.core.Gender.guess(it).guess == "f" }.map { it.id }.toSet()
        val v = com.malmostosa.core.Verdicts.compute(data, ids, Stats.exportEnd(data, now))
        val g = golden["verdicts"] as List<Map<String, Any?>>
        fun n(x: Any?) = (x as Number?)?.toInt()
        assertEquals(g.map { listOf(it["id"], it["label"], it["source"], n(it["messages"]), n(it["her"]), n(it["me"]), it["reasons"], it["before"]) },
            v.map { listOf(it.id, it.label, it.source, it.messages, it.her, it.me, it.reasons, it.before) })
    }

    @Test fun encoding_fix() {
        assertEquals("Città", fixText("Città".toByteArray().toString(Charsets.ISO_8859_1)))
        assertEquals("plain", fixText("plain"))
        assertEquals("già 😭", fixText("già 😭"))  // already correct text is left alone
    }
}
