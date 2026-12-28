package com.malmostosa

import com.malmostosa.core.Chat
import com.malmostosa.core.DraftCheck
import com.malmostosa.core.Msg
import com.malmostosa.core.Recontact
import com.malmostosa.core.Verdicts
import com.malmostosa.core.ExportData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class DraftCheckTest {
    private val day = 24 * 3_600_000L
    private fun chat(vararg m: Msg) = Chat("1", "Lei", "lei", m.toList())

    @Test fun unanswered_in_a_row() {
        val c = chat(Msg(false, 1, "ciao", false), Msg(true, 2, "ehi", false), Msg(true, 3, "ci sei?", false))
        val n = DraftCheck.check("allora?", c, received = "")
        assertTrue(n.first().text.startsWith("Sarebbe il 3°")); assertTrue(n.first().warning)
        // she just wrote (pasted): not waiting on her
        assertTrue(DraftCheck.check("allora?", c, received = "eccomi").none { it.text.startsWith("Sarebbe") })
    }

    @Test fun long_against_hers_and_too_many_questions() {
        val hers = (1..6).map { Msg(false, it.toLong(), "ok va bene", false) }
        val c = Chat("1", "Lei", "lei", hers)
        val long = "allora ti racconto tutta la storia di oggi perché è stata davvero una giornata assurda dall'inizio alla fine"
        assertTrue(DraftCheck.check(long, c, "x").any { it.text.startsWith("È lunga") })
        assertTrue(DraftCheck.check("come stai? che fai? dove sei?", c, "x").any { it.text.startsWith("3 domande") })
        assertEquals(listOf("Niente da segnalare."), DraftCheck.check("tutto bene dai", c, "x").map { it.text })
    }

    @Test fun recontact_window_and_order() {
        val now = 100 * day
        fun c(id: String, lastDaysAgo: Int, lastMine: Boolean) = Chat(id, id, id, listOf(Msg(!lastMine, now - (lastDaysAgo + 1) * day, "a", false), Msg(lastMine, now - lastDaysAgo * day, "b", false)))
        val d = ExportData(null, listOf(c("p", 10, true), c("m", 8, false), c("old", 60, false), c("new", 2, false)), emptyMap(), emptyMap(), 4)
        fun v(id: String, label: String) = Verdicts.Verdict(id, id, label, "recenti", 20, 0, 50, 50, emptyList(), null)
        val r = Recontact.compute(d, listOf(v("m", "misteriosa"), v("p", "preciosa"), v("old", "preciosa"), v("new", "preciosa")), now, ZoneId.of("Europe/Rome"))
        assertEquals(listOf("p" to 10, "m" to 8), r.map { it.verdict.id to it.days })
        assertTrue(r.first().lastMine)
    }
}
