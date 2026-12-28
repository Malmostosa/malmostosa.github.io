package com.malmostosa

import com.malmostosa.core.Shot
import com.malmostosa.core.Shot.Line
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** Layout rules on OCR lines whose positions were measured on real 900x2000 screenshots; every text is made up. */
class ShotTest {
    private val day = LocalDate.of(2026, 12, 27)   // a Sunday

    private val normal = listOf(
        Line("utente_x", 266, 138, 418, 168),
        Line("che bello che ti sei ripresa", 359, 232, 853, 272), Line("dopo ieri", 359, 278, 517, 318),
        Line("ma stasera allora chi ti viene", 388, 370, 852, 410), Line("a prendere", 388, 415, 542, 455),
        Line("20 DIC, 00:49", 369, 525, 531, 555),
        Line("Ti ha risposto", 167, 603, 338, 633), Line("pazzesco hahah", 193, 678, 410, 712),
        Line("Giaaaa", 157, 783, 333, 820),
        Line("Ti ha risposto", 167, 874, 338, 904), Line("che bello che ti sei ripresa dopo ieri", 193, 950, 765, 985),
        Line("Eccome", 157, 1055, 234, 1092),
        Line("Ti ha risposto", 167, 1146, 338, 1176), Line("ma stasera allora chi ti viene a prendere", 193, 1222, 735, 1257),
        Line("Alla fine resto a casa", 157, 1326, 535, 1365),
        Line("Fanno troppo tardi", 157, 1420, 507, 1459),
        Line("Domani mi sveglio presto", 157, 1514, 675, 1553),
        Line("Risposta inviata", 643, 1606, 844, 1636), Line("Fanno troppo tardi", 512, 1666, 816, 1702),
        Line("giusto hahah", 643, 1785, 852, 1825),
        Line("Scrivi un messaggi...", 140, 1905, 480, 1945),
    )
    private val swiped = listOf(Line("utente_x", 266, 138, 418, 168), Line("20 DIC, 00:49", 175, 525, 338, 555)) +
        listOf(258 to "23:13", 397 to "23:13", 708 to "00:49", 980 to "00:49", 1252 to "00:49", 1423 to "00:49", 1517 to "00:49", 1712 to "00:52")
            .map { (t, s) -> Line(s, 775, t, 842, t + 30) } + Line("Scrivi un messaggi...", 140, 1905, 480, 1945)

    @Test fun quotes_sides_and_days() {
        val p = Shot.read(normal, 900, 2000, null, day)
        assertEquals("utente_x", p.handle)
        assertEquals(listOf("TU che bello che ti sei ripresa\ndopo ieri", "TU ma stasera allora chi ti viene\na prendere",
            "LEI Giaaaa", "LEI Eccome", "LEI Alla fine resto a casa", "LEI Fanno troppo tardi",
            "LEI Domani mi sveglio presto", "TU giusto hahah"),
            p.messages.map { (if (it.mine) "TU " else "LEI ") + it.text })
        assertEquals(listOf(null, null, "pazzesco hahah", "che bello che ti sei ripresa dopo ieri",
            "ma stasera allora chi ti viene a prendere", null, null, "Fanno troppo tardi"), p.messages.map { it.quote })
        assertEquals(listOf(null, null) + List(6) { LocalDate.of(2026, 12, 20) }, p.messages.map { it.day })
        assertEquals(LocalTime.of(0, 49), p.messages[2].time)   // first after the separator
    }

    @Test fun swiped_screenshot_gives_every_time() {
        val s = Shot.read(swiped, 900, 2000, null, day)
        assertTrue(s.swiped)
        val p = Shot.withTimes(Shot.read(normal, 900, 2000, null, day), s)
        assertEquals(listOf("23:13", "23:13", "00:49", "00:49", "00:49", "00:49", "00:49", "00:52"), p.messages.map { it.time.toString() })
    }

    @Test fun story_reply_and_weekday_separator() {
        val p = Shot.read(listOf(
            Line("utente.y_", 266, 135, 360, 165),
            Line("Hai risposto alla sua storia", 509, 190, 843, 218),
            Line("comunque hai uno sguardo che", 361, 647, 852, 685), Line("mette un po' paura", 361, 692, 737, 730),
            Line("MER 21:38", 384, 855, 516, 887),
            Line("lo prendo come un complimento", 157, 958, 698, 998),
            Line("Foto", 709, 1100, 785, 1138),
        ), 900, 2000, null, day)
        val byText = p.messages.associateBy { it.text }
        assertTrue(byText.getValue("comunque hai uno sguardo che\nmette un po' paura").story)
        assertEquals(Shot.Kind.PHOTO, byText.getValue("Foto").kind)
        val lei = byText.getValue("lo prendo come un complimento")
        assertEquals(LocalDate.of(2026, 12, 23), lei.day)      // the Wednesday before Sunday 27
        assertEquals(LocalTime.of(21, 38), lei.time)
        assertEquals(false, lei.story)
    }

    @Test fun profile_card_voice_and_markers_are_not_messages() {
        val p = Shot.read(listOf(
            Line("persona", 266, 98, 330, 128), Line("persona.x", 266, 138, 420, 168),
            Line("persona", 408, 530, 492, 570), Line("persona.x", 324, 588, 576, 622),
            Line("Follower: 876 · Post: 15", 257, 640, 642, 676), Line("Vi seguite a vicenda su Instagram", 168, 694, 732, 730),
            Line("Visualizza profilo", 322, 835, 577, 870),
            Line("15 DIC, 16:15", 369, 1525, 531, 1555),
            Line("Hai risposto alla sua istantanea", 449, 1185, 843, 1215).copy(t = 1600, b = 1630),
            Line("Storia non disponibile", 566, 1655, 843, 1685),
            Line("testo di prova", 529, 1730, 852, 1770),
        ), 900, 2000, null, day)
        assertEquals("persona.x", p.handle)
        assertEquals(listOf("TU testo di prova"), p.messages.map { (if (it.mine) "TU " else "LEI ") + it.text })
        assertTrue(p.messages[0].story)

        val v = Shot.read(listOf(
            Line("persona.x", 266, 138, 420, 168),
            Line("altro testo", 157, 870, 508, 905),
            Line("0:22", 670, 1090, 725, 1120), Line("Visualizza trascrizione", 171, 1188, 458, 1218),
            Line("Modificato", 68, 805, 210, 832).copy(t = 1290, b = 1318), Line("ultimo testo", 157, 1340, 572, 1378),
        ), 900, 2000, null, day)
        assertEquals(listOf("LEI TEXT", "LEI AUDIO", "LEI TEXT"), v.messages.map { (if (it.mine) "TU " else "LEI ") + it.kind })
    }

    @Test fun shared_post_with_lots_of_text_in_the_picture_is_one_share() {
        // positions from a real 1080x2400 screenshot; the picture text and caption are made up
        val p = Shot.read(listOf(
            Line("persona.x", 320, 164, 494, 200),
            Line("ciao come va", 192, 454, 370, 500),
            Line("07:03", 499, 919, 577, 950),
            Line("account_post", 305, 1060, 498, 1100),
            Line("profilo", 317, 1233, 350, 1250), Line("483", 323, 1260, 349, 1275), Line("post", 324, 1278, 346, 1292),
            Line("Scienza e altro", 221, 1328, 511, 1345), Line("una riga", 230, 1369, 442, 1385), Line("link.ee/x", 249, 1394, 348, 1410),
            Line("t Seguito", 530, 1513, 717, 1550), Line("marchio", 451, 1669, 518, 1690),
            Line("TITOLO GRANDE", 236, 1721, 758, 1775), Line("SECONDA RIGA DEL TITOLO", 206, 1783, 769, 1837), Line("TERZA RIGA", 274, 1847, 723, 1900),
            Line("account_post didascalia del post", 192, 2021, 756, 2060), Line("che continua qui ...", 193, 2073, 759, 2110),
            Line("Scrivi un messaggi.", 189, 2287, 558, 2330),
        ), 1080, 2400, null, day)
        assertEquals(listOf("LEI TEXT ciao come va", "LEI SHARE account_post"),
            p.messages.map { (if (it.mine) "TU " else "LEI ") + it.kind + " " + it.text })
        assertEquals(LocalTime.of(7, 3), p.messages[1].time)
        assertEquals(day, p.messages[1].day)
    }
}
