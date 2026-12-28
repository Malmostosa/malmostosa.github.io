package com.malmostosa

import com.malmostosa.core.Chat
import com.malmostosa.core.ExportData
import com.malmostosa.core.ExportParser
import com.malmostosa.core.Merge
import com.malmostosa.core.Msg
import com.malmostosa.core.Shot
import com.malmostosa.core.ShotImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class ShotImportTest {
    private val zone = ZoneId.of("Europe/Rome")
    private val day = LocalDate.of(2026, 12, 20)
    private fun ms(h: Int, m: Int) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    private fun sm(mine: Boolean, text: String, time: LocalTime? = null, d: LocalDate? = null, kind: Shot.Kind = Shot.Kind.TEXT) =
        Shot.Message(mine, text, kind, 0, 0, 0, day = d, time = time)

    private fun page(vararg m: Shot.Message) = Shot.Page("utente_x", "Utente", 900, 2000, m.toList(), emptyList(), emptyList(), false)

    private val stored = Chat("42", "Utente", "utente", listOf(
        Msg(true, ms(20, 0), "ciao come va", false),
        Msg(false, ms(20, 5), "bene tu? oggi giornata lunga", false),
        Msg(true, ms(20, 6), "tutto ok, ci vediamo sabato?", false),
    ))

    @Test fun overlapping_screenshots_in_either_order() {
        val a = page(sm(true, "ciao come va"), sm(false, "bene tu? oggi giornata lunga"), sm(true, "tutto ok, ci vediamo sabato?"))
        val b = page(sm(false, "bene tu? oggi giornata lunga"), sm(true, "tutto ok, ci vediamo sabato?"), sm(false, "sì dai alle 18"))
        val down = ShotImport.combine(listOf(a, b)).map { it.text }
        val up = ShotImport.combine(listOf(b, a)).map { it.text }
        val expected = listOf("ciao come va", "bene tu? oggi giornata lunga", "tutto ok, ci vediamo sabato?", "sì dai alle 18")
        assertEquals(expected, down)
        assertEquals(expected, up)
    }

    @Test fun only_messages_after_the_last_stored_one_are_new() {
        val p = page(sm(false, "bene tu? oggi giornata lunga"), sm(true, "tutto ok, ci vediamo sabato?"),
            sm(false, "sì dai alle 18", LocalTime.of(21, 40), day), sm(true, "perfetto"), sm(false, "Foto", kind = Shot.Kind.PHOTO))
        val plan = ShotImport.plan(listOf(p), listOf(stored))
        assertEquals("42", plan.chat?.id)
        assertEquals(listOf(false, false, true, true, true), plan.items.map { it.isNew })
        val msgs = ShotImport.toMessages(plan, zone, ms(23, 0))
        assertEquals(ms(21, 40), msgs[0].ts)                   // exact: day + time from the screenshot
        assertFalse(msgs[0].estTs)
        assertTrue(msgs[1].estTs && msgs[1].ts > msgs[0].ts)   // estimated, after the previous one
        assertEquals(null, msgs[2].text)                        // photo: no text, like in the export
        assertTrue(msgs.all { it.shot })
    }

    @Test fun export_copies_replace_screenshot_messages() {
        val plan = ShotImport.plan(listOf(page(sm(true, "tutto ok, ci vediamo sabato?"), sm(false, "sì dai alle 18"))), listOf(stored))
        val base = ExportData("me", listOf(stored), emptyMap(), emptyMap(), 1, listOf("me"), emptySet(), emptyList(), emptyList())
        val withShots = ShotImport.apply(base, plan, zone, ms(23, 0))
        assertEquals(4, withShots.chats.single().messages.size)
        // the export later holds the same message with its true time: one copy remains, the export's
        val raw = ExportParser.Builder().apply {
            add("your_instagram_activity/messages/inbox/utente_42/message_1.json",
                """{"participants":[{"name":"Utente"},{"name":"me"}],"messages":[
                   {"sender_name":"Utente","timestamp_ms":${ms(20, 31)},"content":"sì dai alle 18"},
                   {"sender_name":"me","timestamp_ms":${ms(20, 6)},"content":"tutto ok, ci vediamo sabato?"}]}""")
        }.raw()
        val merged = Merge.merge(withShots, raw, listOf("export"), ms(23, 30)).data.chats.single().messages
        assertEquals(4, merged.size)
        assertTrue(merged.none { it.shot })
        assertEquals(ms(20, 31), merged.last().ts)
    }
}
