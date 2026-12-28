package com.malmostosa

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.github.takahirom.roborazzi.captureRoboImage
import com.malmostosa.ui.MalmostosaApp
import com.malmostosa.ui.ThemeChoice
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the real screens on the JVM (Poco F3-sized: 393 x 873 dp) and saves PNGs to
 * app/build/screenshots, so the UI can be checked without a phone.
 * Run: ./gradlew :app:recordRoborazziDebug
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h873dp-440dpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun vm(theme: ThemeChoice, onboarded: Boolean = true, profile: com.malmostosa.core.Profile = com.malmostosa.core.Profile.DEFAULT): AppViewModel {
        // the profile is read when the view model starts, like after a restart of the app
        RuntimeEnvironment.getApplication().getSharedPreferences("malmostosa", android.content.Context.MODE_PRIVATE).edit()
            .putString("me", profile.me.name).putString("them", profile.them.name).commit()
        val vm = AppViewModel(RuntimeEnvironment.getApplication())
        val until = System.currentTimeMillis() + 30_000
        while (vm.loaded.value == null && System.currentTimeMillis() < until) Thread.sleep(50)
        vm.setTheme(theme)
        if (onboarded) vm.finishOnboarding() else vm.onboarded.value = false
        return vm
    }

    private fun shot(name: String) = rule.onRoot().captureRoboImage("build/screenshots/$name.png")

    private fun tour(theme: ThemeChoice, tag: String, pf: com.malmostosa.core.Profile = com.malmostosa.core.Profile.DEFAULT,
                     accent: com.malmostosa.ui.Accent = com.malmostosa.ui.Accent.FUCHSIA) {
        val vm = vm(theme, profile = pf)
        vm.setAccent(accent)
        rule.setContent { MalmostosaApp(vm) }
        rule.waitForIdle()
        shot("${tag}_1_rispondi")
        shot("${tag}_2_risposte")
        rule.onNodeWithText(pf.love).performClick(); rule.waitForIdle()
        shot("${tag}_8_falla_innamorarla")
        rule.onNodeWithText("Da ricontattare").performClick(); rule.waitForIdle()
        shot("${tag}_8b_da_ricontattare")
        rule.onNodeWithText("Malmosto-\nmetro").performClick(); rule.waitForIdle()
        shot("${tag}_5_ragazze")
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("Crea il recap")); rule.waitForIdle()
        shot("${tag}_3g_livello")
        rule.onNodeWithText("Crea il recap").performClick(); rule.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/screenshots/${tag}_3h_recap.png")
        rule.onNodeWithText("Sfondo bianco").performClick(); rule.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/screenshots/${tag}_3i_recap_bianco.png")
        rule.onNodeWithText("Chiudi").performClick(); rule.waitForIdle()
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("Occasioni perse")); rule.waitForIdle()
        shot("${tag}_5b_occasioni_perse")
        rule.onNodeWithText("Analytics").performClick(); rule.waitForIdle()
        shot("${tag}_3_analytics")
        rule.onNodeWithText("è una stima", substring = true).performScrollTo(); rule.waitForIdle()
        shot("${tag}_3b_analytics_risposte")
        rule.onNodeWithText("gli ultimi 3 mesi contro i 3 prima", substring = true).performScrollTo(); rule.waitForIdle()
        shot("${tag}_3c_chi_ti_cerca")
        rule.onNodeWithText("Nei suoi messaggi: quando", substring = true).performScrollTo(); rule.waitForIdle()
        shot("${tag}_3d_malamente")
        rule.onNodeWithText("Dalla chat all'appuntamento").performScrollTo(); rule.waitForIdle()
        shot("${tag}_3f_funnel")
        rule.onNodeWithText("Chat senza profilo").performScrollTo(); rule.waitForIdle()
        shot("${tag}_3e_senza_profilo")
        rule.onNodeWithText(pf.liars).performClick(); rule.waitForIdle()
        shot("${tag}_4_malmostose")
    }

    // a girl reading boys: boy mascot in the tabs, Malmostosa for her own side; fuchsia by default, the other accents from Settings
    @Test fun girlDark() = tour(ThemeChoice.DARK, "lei_dark", com.malmostosa.core.Profile(com.malmostosa.core.Sex.F, com.malmostosa.core.Sex.M))

    @Test fun girlLightRed() = tour(ThemeChoice.LIGHT, "lei_light_rosso", com.malmostosa.core.Profile(com.malmostosa.core.Sex.F, com.malmostosa.core.Sex.M), com.malmostosa.ui.Accent.RED)

    @Test fun girlDarkCobalt() = tour(ThemeChoice.DARK, "lei_dark_cobalto", com.malmostosa.core.Profile(com.malmostosa.core.Sex.F, com.malmostosa.core.Sex.M), com.malmostosa.ui.Accent.COBALT)

    @Test fun dark() = tour(ThemeChoice.DARK, "dark")

    @Test fun light() = tour(ThemeChoice.LIGHT, "light")

    @Test fun whoCounts() {
        val vm = vm(ThemeChoice.DARK)
        vm.setOnlyMarked(true)
        vm.setLabel(vm.loaded.value!!.contacts.first().id, false)   // the friend switched off by hand
        rule.setContent { MalmostosaApp(vm) }
        rule.waitForIdle()
        rule.onNodeWithText("Analytics").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Scegli chi conta").performScrollTo().performClick(); rule.waitForIdle()
        rule.onAllNodesWithText("Chiara").onFirst().performScrollTo(); rule.waitForIdle()
        shot("dark_6_chi_conta")
    }

    @Test fun onboarding() {
        val vm = vm(ThemeChoice.DARK, onboarded = false)
        rule.setContent { MalmostosaApp(vm) }
        rule.waitForIdle()
        shot("dark_0_onboarding")
    }

    @Test fun settings() {
        val vm = vm(ThemeChoice.DARK)
        rule.setContent { MalmostosaApp(vm) }
        rule.waitForIdle()
        rule.onNodeWithContentDescriptionCompat("Impostazioni")
        shot("dark_5_impostazioni")
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onNodeWithContentDescriptionCompat(d: String) {
        onNode(androidx.compose.ui.test.hasContentDescription(d)).performClick()
        waitForIdle()
    }

    /** Preview of shared screenshots (made-up messages): two already stored, three new. */
    private fun shotsPreview(theme: ThemeChoice, tag: String) {
        val vm = vm(theme)
        val chat = vm.loaded.value!!.data.chats.first()
        val d = java.time.LocalDate.of(2026, 12, 20)
        fun m(mine: Boolean, text: String, kind: com.malmostosa.core.Shot.Kind = com.malmostosa.core.Shot.Kind.TEXT,
              time: java.time.LocalTime? = null, quote: String? = null, reacted: Boolean = false) =
            com.malmostosa.core.Shot.Message(mine, text, kind, 0, 0, 0, quote = quote, reacted = reacted, day = d, time = time)
        val known = chat.messages.filter { it.text != null }.takeLast(2).map { m(it.mine, it.text!!) }
        val fresh = listOf(
            m(false, "Alla fine resto a casa", time = java.time.LocalTime.of(0, 49), quote = "ma stasera chi ti viene a prendere"),
            m(false, "Niente di che, la macchina aveva una gomma a terra e ho passato il pomeriggio dal gommista", com.malmostosa.core.Shot.Kind.AUDIO),
            m(true, "giusto hahah", reacted = true),
        )
        val page = com.malmostosa.core.Shot.Page("utente_x", chat.name, 1080, 2400, known + fresh, emptyList(), emptyList(), false)
        vm.shots.value = ShotState.Preview(com.malmostosa.core.ShotImport.plan(listOf(page), listOf(chat), chat), listOf(page))
        rule.setContent { MalmostosaApp(vm) }
        rule.waitForIdle()
        shot("${tag}_7_screenshot_anteprima")
    }

    @Test fun shotsDark() = shotsPreview(ThemeChoice.DARK, "dark")

    @Test fun shotsLight() = shotsPreview(ThemeChoice.LIGHT, "light")

    /** The two characters side by side, as Compose draws them: Malmostosa and Preciosa. */
    @Test fun moods() {
        rule.setContent {
            com.malmostosa.ui.MalmTheme(ThemeChoice.DARK) {
                val c = com.malmostosa.ui.LocalMalm.current
                androidx.compose.foundation.layout.Row(
                    androidx.compose.ui.Modifier.background(c.bg).padding(16.dp),
                ) {
                    com.malmostosa.ui.Mascot(com.malmostosa.ui.Mood.GRUMPY, androidx.compose.ui.Modifier.width(110.dp))
                    com.malmostosa.ui.Mascot(com.malmostosa.ui.Mood.PRECIOSA, androidx.compose.ui.Modifier.width(110.dp))
                    com.malmostosa.ui.Mascot(com.malmostosa.ui.Mood.MALAMENTE, androidx.compose.ui.Modifier.width(110.dp))
                }
            }
        }
        rule.waitForIdle()
        shot("mascotte_malmostosa_preciosa_malamente")
    }

    /** The boy, as the people a girl reads: misterioso, precioso, malamente. */
    @Test fun boyMoods() {
        rule.setContent {
            com.malmostosa.ui.MalmTheme(ThemeChoice.DARK, com.malmostosa.core.Profile(com.malmostosa.core.Sex.F, com.malmostosa.core.Sex.M)) {
                val c = com.malmostosa.ui.LocalMalm.current
                androidx.compose.foundation.layout.Row(androidx.compose.ui.Modifier.background(c.bg).padding(16.dp)) {
                    for (m in listOf(com.malmostosa.ui.Mood.SMILE, com.malmostosa.ui.Mood.PRECIOSA, com.malmostosa.ui.Mood.GRUMPY))
                        com.malmostosa.ui.Mascot(m, androidx.compose.ui.Modifier.width(110.dp))
                }
            }
        }
        rule.waitForIdle()
        shot("mascotte_misterioso_precioso_malamente")
    }
}
