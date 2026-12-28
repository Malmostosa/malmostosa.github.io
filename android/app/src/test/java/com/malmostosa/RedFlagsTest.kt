package com.malmostosa

import com.malmostosa.core.Chat
import com.malmostosa.core.Msg
import com.malmostosa.core.RedFlags
import com.malmostosa.core.ExportData
import com.malmostosa.core.Verdicts
import com.malmostosa.core.Profile
import com.malmostosa.core.Sex
import org.junit.Assert.assertEquals
import org.junit.Test

class RedFlagsTest {
    private fun chat(vararg hers: String) = Chat("c", "Giulia", "giulia", hers.mapIndexed { i, t -> Msg(mine = false, ts = i * 1000L, text = t, share = false, story = false) })
    private fun kinds(vararg hers: String) = RedFlags.of(chat(*hers)).associate { it.kind to it.count }

    @Test fun vocative_only() {
        assertEquals(mapOf(RedFlags.BRO to 4), kinds("grazie bro", "Bro non so", "si zio", "Ok fra❤️",
            "vado da mio zio", "fra poco esco", "fra me e te", "devo andare da mio fratello", "il bro lo vedo preciso"))
    }

    @Test fun boyfriend_and_distance() {
        assertEquals(mapOf(RedFlags.TAKEN to 1, RedFlags.DISTANCE to 2),
            kinds("Sono fidanzata haha", "restiamo solo amici", "non cerco niente adesso", "il mio tipo è strano"))
    }

    @Test fun my_messages_ignored() {
        val c = Chat("c", "G", "g", listOf(Msg(mine = true, ts = 0, text = "grazie bro", share = false, story = false)))
        assertEquals(emptyList<RedFlags.Flag>(), RedFlags.of(c))
    }

    @Test fun verdict_carries_flags() {
        val msgs = (0 until 10).map { Msg(mine = it % 2 == 0, ts = 1_000_000L + it * 60_000L, text = if (it == 9) "grazie bro" else "ciao come va", share = false) }
        val v = Verdicts.compute(ExportData(null, listOf(Chat("c", "G", "g", msgs)), emptyMap(), emptyMap(), 1), setOf("c"), 2_000_000L).single()
        assertEquals(listOf("ti chiama bro, zio o fra (una volta)"), v.flags)
    }

    private fun kindsAs(p: Profile, vararg theirs: String) = RedFlags.of(chat(*theirs), p).associate { it.kind to it.count }

    @Test fun girl_reading_boys() {
        val p = Profile(me = Sex.F, them = Sex.M)
        assertEquals(mapOf(RedFlags.BRO to 2, RedFlags.TAKEN to 1), kindsAs(p, "grazie sorella", "ok bro", "sono fidanzato da un anno", "mia sorella è a casa"))
        assertEquals("parla della sua ragazza", RedFlags.titles(p)[RedFlags.TAKEN])
    }

    @Test fun same_sex_has_no_bro_flag() {
        assertEquals(mapOf(RedFlags.TAKEN to 1), kindsAs(Profile(me = Sex.M, them = Sex.M), "grazie bro", "il mio ragazzo arriva"))
        assertEquals(emptyMap<String, Int>(), kindsAs(Profile(me = Sex.F, them = Sex.F), "grazie sis"))
    }

    @Test fun labels_by_profile() {
        val p = Profile(me = Sex.F, them = Sex.M)
        assertEquals("malamente", p.label("malmostosa")); assertEquals("precioso", p.label("preciosa"))
        assertEquals("malmostosa", p.myLabel("malmostosa")); assertEquals("Sei una Malmostosa?", p.myTitle)
        assertEquals("malamente", Profile.DEFAULT.myLabel("malmostosa")); assertEquals("preciose", Profile.DEFAULT.labels("preciosa"))
    }
}
