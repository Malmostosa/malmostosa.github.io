package com.malmostosa

import com.malmostosa.core.Chat
import com.malmostosa.core.GeminiPrompt
import com.malmostosa.core.Msg
import com.malmostosa.core.Verdicts
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class GeminiPromptTest {
    private val chat = Chat("1", "Giulia Rossi", "giulia.rx", listOf(
        Msg(true, 1_000, "ciao! com'è andato l'esame?", false),
        Msg(false, 2_000, "benissimo 30", false),
        Msg(false, 3_000, null, true, story = true),
        Msg(false, 4_000, "tu che fai stasera?", false),
    ))
    private val v = Verdicts.Verdict("1", "Giulia Rossi", "preciosa", "recenti", 40, 4_000, 80, 60, listOf("scrive tanto"), null)

    @Test fun context_style_goal_and_no_names() {
        val p = GeminiPrompt.build("tu che fai stasera?", chat, "Scrivi quasi sempre tutto in minuscolo.", v, "niente di che, tu?", ZoneId.of("Europe/Rome"))
        assertTrue(p.contains("Io: ciao! com'è andato l'esame?"))
        assertTrue(p.contains("Lei: [risposta a una storia]"))
        assertTrue(p.contains("\"tu che fai stasera?\""))
        assertFalse("the received message is not repeated in the context", p.contains("Lei: tu che fai stasera?"))
        assertTrue(p.contains("proporre di vedersi"))
        assertTrue(p.contains("Io risponderei così: \"niente di che, tu?\""))
        assertFalse(p.contains("Giulia")); assertFalse(p.contains("giulia.rx"))
    }
}
