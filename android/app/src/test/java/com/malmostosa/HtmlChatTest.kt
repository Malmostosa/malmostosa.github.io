package com.malmostosa

import com.malmostosa.core.ExportParser
import com.malmostosa.core.Merge
import com.malmostosa.core.Msg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime
import java.time.ZoneOffset

/** HTML chat pages, shaped like the real export (made-up people and texts). */
class HtmlChatTest {
    private fun block(sender: String, date: String, body: String) =
        """<div class="pam _3-95 _2ph- _a6-g uiBoxWhite noborder"><h2 class="_3-95 _2pim _a6-h _a6-i">$sender</h2><div class="_3-95 _a6-p"><div>$body</div></div><div class="_3-94 _a6-o">$date</div></div>"""
    private fun text(t: String, extra: String = "") = "<div></div><div>$t</div><div></div><div></div>$extra"

    private val page = "<html><head><title>‎Giulia R.‎</title></head><body><main>" +
        block("Io Tu", "dic 19, 2026 3:52 pm", text("ci vediamo sabato?")) +
        block("Giulia R.", "dic 19, 2026 3:49 pm", text("certo &#064;sabato", "<div><ul class=\"_a6-q\"><li><span>❤Io Tu</span></li></ul></div>")) +
        block("Io Tu", "dic 19, 2026 3:40 pm", "<div></div><div>Figa</div><div><div><div><a href=\"https://www.instagram.com/stories/giulia.rx/123/\">x</a></div></div></div><div></div>") +
        block("Giulia R.", "dic 19, 2026 3:30 pm", "<div></div><div></div><div></div><div></div><div><div><audio src=\"a.mp4\"><a href=\"a.mp4\">Clicca per l&#039;audio</a></audio></div></div>") +
        "</main></body></html>"

    // a second chat: the owner is the one in every chat (as in a real export)
    private val other = "<html><head><title>Marta</title></head><body><main>" + block("Io Tu", "dic 18, 2026 9:00 pm", text("ciao")) + "</main></body></html>"

    private fun raw() = ExportParser.Builder().apply {
        add("your_instagram_activity/messages/inbox/giulia_42/message_1.html", page)
        add("your_instagram_activity/messages/inbox/7/message_1.html", other)
    }.raw()

    @Test fun reads_like_json() {
        val d = Merge.merge(null, raw(), listOf("html"), 0).data
        val c = d.chats.first { it.id == "42" }
        assertEquals("Giulia R.", c.name)              // direction marks dropped
        val m = c.messages
        assertEquals(listOf("lei", "io", "lei", "io"), m.map { if (it.mine) "io" else "lei" })
        assertEquals(Msg.Media.AUDIO, m[0].media)
        assertTrue(m[1].story && m[1].share)
        assertEquals("certo @sabato", m[2].text)
        assertEquals(1, m[2].myRx); assertEquals("❤", m[2].myEmoji)
        assertTrue(m.all { it.coarse })
        // US Pacific time: 3:52 pm on 19 Dec = 23:52 UTC
        assertEquals(ZonedDateTime.of(2026, 12, 19, 23, 52, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli(), m[3].ts)
    }

    @Test fun json_copy_replaces_the_minute_one() {
        val html = Merge.merge(null, raw(), listOf("html"), 0).data
        val ts = ZonedDateTime.of(2026, 12, 19, 23, 52, 31, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        val json = ExportParser.Builder().apply {
            add("your_instagram_activity/messages/inbox/giulia.rx_42/message_1.json",
                """{"participants":[{"name":"Giulia R."},{"name":"Io Tu"}],"messages":[{"sender_name":"Io Tu","timestamp_ms":$ts,"content":"ci vediamo sabato?"}]}""")
        }.raw()
        val m = Merge.merge(html, json, listOf("json"), 1).data.chats.first { it.id == "42" }.messages
        assertEquals(4, m.size)
        assertEquals(ts, m.last().ts); assertTrue(!m.last().coarse)
    }
}
