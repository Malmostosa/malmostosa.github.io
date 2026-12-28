package com.malmostosa

import com.malmostosa.core.Chat
import com.malmostosa.core.ExportData
import com.malmostosa.core.Inbox
import com.malmostosa.core.Inbox.Arrived
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InboxTest {
    private val now = 100L * 24 * 3_600_000

    @Test fun merge_drops_repeats_and_old() {
        val a = Arrived(now - 60_000, "giulia.rx", "ciao")
        val repeat = Arrived(now - 50_000, "giulia.rx", "ciao")          // same minute: the notification shown again
        val old = Arrived(now - Inbox.KEEP_MS - 1, "x", "vecchio")
        assertEquals(listOf(a), Inbox.merge(listOf(old, a), listOf(repeat), now))
    }

    @Test fun encode_roundtrip() {
        val l = listOf(Arrived(1, "a\tb", "riga uno\nriga due \\ fine"))
        assertEquals(l, Inbox.decode(Inbox.encode(l)))
    }

    @Test fun match_by_handle_link_or_unique_name() {
        val d = ExportData(null, listOf(Chat("1", "Giulia R.", "giulia.rx", emptyList()), Chat("2", "Sara", "sara_1", emptyList()),
            Chat("3", "Sara", "sara_2", emptyList())), emptyMap(), emptyMap(), 1)
        assertEquals("1", Inbox.match(d, emptyMap(), "Giulia.RX"))
        assertEquals("2", Inbox.match(d, mapOf("2" to "sarettina"), "sarettina"))
        assertEquals("1", Inbox.match(d, emptyMap(), "Giulia R."))
        assertNull(Inbox.match(d, emptyMap(), "Sara"))                     // two chats with that name: no guess
    }

    @Test fun last_run_is_the_burst() {
        val l = listOf(Arrived(0, "g", "ieri"), Arrived(10 * 3_600_000L, "g", "ehi"), Arrived(10 * 3_600_000L + 60_000, "o", "x"),
            Arrived(10 * 3_600_000L + 120_000, "g", "ci sei?"))
        assertEquals(listOf("ehi", "ci sei?"), Inbox.lastRun(l, "g").map { it.text })
    }
}
