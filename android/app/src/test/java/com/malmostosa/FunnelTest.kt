package com.malmostosa

import android.graphics.Bitmap
import com.malmostosa.core.Chat
import com.malmostosa.core.ExportData
import com.malmostosa.core.GirlsFunnel
import com.malmostosa.core.Msg
import com.malmostosa.core.MyLevel
import com.malmostosa.core.Profile
import com.malmostosa.core.Sex
import com.malmostosa.ui.Recap
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FunnelTest {
    private val H = 3_600_000L
    private fun chat(id: String, vararg m: Pair<Boolean, String>, gapH: Long = 1) =
        Chat(id, id, id, m.mapIndexed { i, (mine, t) -> Msg(mine, 1_700_000_000_000L + i * gapH * H, t, false) })

    private fun data(vararg c: Chat) = ExportData("me", c.toList(), emptyMap(), emptyMap(), c.size, listOf("me"), emptySet(), emptyList(), emptyList())

    @Test fun each_step_keeps_only_the_chats_of_the_step_before() {
        val silent = chat("a", true to "ciao")
        val short = chat("b", true to "ciao", false to "ciao a te")
        // 20+ messages, she comes back after 7 hours, I propose, she says yes
        val talk = (1..18).map { (it % 2 == 0) to "messaggio numero $it" }
        val good = chat("c", *(talk + listOf(true to "usciamo sabato?", false to "sì dai volentieri")).toTypedArray(), gapH = 7)
        val steps = GirlsFunnel.compute(data(silent, short, good), setOf("a", "b", "c"), null)
        assertEquals(listOf(3, 2, 1, 1, 1, 1), steps.map { it.n })
        // a chat that is not counted never enters
        assertEquals(2, GirlsFunnel.compute(data(silent, short, good), setOf("a", "b"), null)[0].n)
    }

    @Test fun the_level_climbs_toward_malmostosa() {
        assertEquals("preciosa", MyLevel.overall(1, 1, 5))
        val n = MyLevel.next(1, 1, 5)
        assertEquals("misteriosa", n.label)
        assertEquals(2, n.chats)          // 1,3,3: no longer more preciose than misteriose
        assertEquals("malmostosa", MyLevel.next(2, 4, 0).label)
        assertEquals(2, MyLevel.next(2, 4, 0).chats)   // 4,2,0
        assertEquals(null, MyLevel.next(5, 1, 0).label)
        assertEquals(0.5f, MyLevel.next(2, 4, 2).progress, 0.001f)   // (2 + 4/2) / 8
    }

    @Test fun recap_phrases_follow_the_level() {
        val boy = Profile.DEFAULT; val girl = Profile(Sex.F, Sex.M)
        fun d(label: String) = Recap.Data(label, 0, 0, 0, emptyList(), null, 0f)
        assertEquals("♪ \u201CBello e impossibile\u201D." to "Riesci a fare peggio di me?", Recap.lines(boy, d("malmostosa")))
        assertEquals("♪ \u201CBella stronza\u201D, una vera spezzacuori.", Recap.lines(girl, d("malmostosa")).first)
        assertEquals("Gli occhi, chico. Non mentono mai.", Recap.lines(boy, d("misteriosa")).first)
        assertEquals("Metà angelo, metà visualizzato.", Recap.lines(girl, d("misteriosa")).first)
        assertEquals("Wifey material: non prenderla per sottona.", Recap.lines(girl, d("preciosa")).first)
        assertEquals("Scommetti che sei più malmostosa di me?", Recap.lines(girl, d("preciosa")).second)
    }

    /** Draws the shareable recap for both profiles, to look at (build/screenshots). */
    @Test fun recap_draws_for_boys_and_girls() {
        val ctx = RuntimeEnvironment.getApplication()
        for ((name, p, light) in listOf(Triple("recap_lui", Profile.DEFAULT, false), Triple("recap_lei", Profile(Sex.F, Sex.M), false),
                Triple("recap_lui_chiaro", Profile.DEFAULT, true), Triple("recap_lei_chiaro", Profile(Sex.F, Sex.M), true))) {
            val bmp = Recap.draw(ctx, p, Recap.Data("misteriosa", 2, 4, 2, listOf("scrivi poco", "chiudi tu le conversazioni"), "malmostosa", 0.5f), light)
            for ((lv, data) in listOf("top" to Recap.Data("malmostosa", 5, 1, 0, emptyList(), null, 0.92f), "basso" to Recap.Data("preciosa", 0, 1, 5, emptyList(), "misteriosa", 0.08f))) {
                File("build/screenshots/${name}_$lv.png").outputStream().use { Recap.draw(ctx, p, data, light).compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            assertEquals(1080, bmp.width); assertEquals(1920, bmp.height)
            // the QR code on it opens the site
            val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
            val read = com.google.zxing.MultiFormatReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(
                com.google.zxing.RGBLuminanceSource(bmp.width, bmp.height, px))))
            assertEquals(Recap.SITE, read.text)
            File("build/screenshots").mkdirs()
            File("build/screenshots/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
