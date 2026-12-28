package com.malmostosa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.malmostosa.AppViewModel

// ---------------- icons: same strokes as the web app's SVG symbols (24 x 24) ----------------

object Icons {
    val chat = listOf("M4.5 12a7.5 7.5 0 1 1 3.4 6.3L4.5 19.5l1.2-3.3A7.4 7.4 0 0 1 4.5 12z")
    val chart = listOf("M4.5 19.5h15M7.5 16v-5M12 16V6.5M16.5 16v-8")
    val sulk = listOf("M7.5 9a4.5 4.5 0 1 0 9 0a4.5 4.5 0 1 0 -9 0", "M4.5 20c.8-3.6 3.8-5.5 7.5-5.5s6.7 1.9 7.5 5.5M7 18.5l10-1.5")
    val gear = listOf("M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0", "M12 3.5v2.2M12 18.3v2.2M20.5 12h-2.2M5.7 12H3.5M18 6l-1.6 1.6M7.6 16.4 6 18M18 18l-1.6-1.6M7.6 7.6 6 6")
    val copy = listOf("M11 8.5h6a2.5 2.5 0 0 1 2.5 2.5v6a2.5 2.5 0 0 1-2.5 2.5h-6A2.5 2.5 0 0 1 8.5 17v-6A2.5 2.5 0 0 1 11 8.5z", "M15.5 8.5V6a1.5 1.5 0 0 0-1.5-1.5H6A1.5 1.5 0 0 0 4.5 6v8A1.5 1.5 0 0 0 6 15.5h2.5")
    val check = listOf("M5 12.5l4.5 4.5L19 7.5")
    val back = listOf("M14.5 5.5 8 12l6.5 6.5")
    val out = listOf("M13.5 4.5h6v6M19.5 4.5l-8 8M17.5 13.5v4.5a1.5 1.5 0 0 1-1.5 1.5H6a1.5 1.5 0 0 1-1.5-1.5V8A1.5 1.5 0 0 1 6 6.5h4.5")
    val smile = listOf("M7 14c2.5 3.5 7.5 3.5 10 0", "M9 9.5v1M15 9.5v1")
    val spark = listOf("M12 3.5c.6 4.2 2.3 5.9 6.5 6.5-4.2.6-5.9 2.3-6.5 6.5-.6-4.2-2.3-5.9-6.5-6.5 4.2-.6 5.9-2.3 6.5-6.5z", "M18.5 15.5v4M16.5 17.5h4")
    val heart = listOf("M12 19.5s-7.5-4.4-7.5-9.6A4 4 0 0 1 12 7.6a4 4 0 0 1 7.5 2.3c0 5.2-7.5 9.6-7.5 9.6z")
}

@Composable
fun Icon(paths: List<String>, color: Color, size: Dp = 20.dp, label: String? = null) {
    val parsed = androidx.compose.runtime.remember(paths) { paths.map { PathParser().parsePathString(it).toPath() } }
    Canvas(Modifier.size(size).let { if (label != null) it.semantics { contentDescription = label } else it }) {
        val s = this.size.width / 24f
        scale(s, s, pivot = Offset.Zero) {
            parsed.forEach { drawPath(it, color, style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        }
    }
}

// ---------------- shell ----------------

enum class Tab(val icon: List<String>) {
    REPLY(Icons.chat), GIRLS(Icons.heart), LOVE(Icons.spark), STATS(Icons.chart), MALM(Icons.sulk);

    fun label(p: com.malmostosa.core.Profile) = when (this) {
        // "Malmostometro" is too long for one line: break it where it reads well
        REPLY -> "Rispondi"; GIRLS -> "Malmosto-\nmetro"; LOVE -> p.love; STATS -> "Analytics"; MALM -> p.liars
    }
}

@Composable
fun MalmostosaApp(vm: AppViewModel) {
    val themeChoice by vm.theme.collectAsState()
    val profile by vm.profile.collectAsState()
    val accent by vm.accent.collectAsState()
    MalmTheme(themeChoice, profile, accent) {
        val c = LocalMalm.current
        val onboarded by vm.onboarded.collectAsState()
        val loaded by vm.loaded.collectAsState()
        val shared by vm.shared.collectAsState()
        val shots by vm.shots.collectAsState()
        var tab by rememberSaveable { mutableStateOf(Tab.REPLY) }
        var settings by rememberSaveable { mutableStateOf(false) }

        LaunchedEffect(shared) { if (shared != null) { tab = Tab.REPLY; settings = false } }
        BackHandler(enabled = settings) { settings = false }

        Box(Modifier.fillMaxSize().background(c.bg)) {
            when {
                !onboarded -> Onboarding(vm)
                settings -> SettingsScreen(vm, onBack = { settings = false })
                else -> Column(Modifier.fillMaxSize()) {
                    TopBar(onSettings = { settings = true })
                    Box(Modifier.weight(1f)) {
                        val l = loaded
                        if (l == null) Loading()
                        else when (tab) {
                            Tab.REPLY -> ReplyScreen(vm, l)
                            Tab.GIRLS -> GirlsScreen(vm, l, onOpenContact = { tab = Tab.REPLY })
                            Tab.LOVE -> LoveScreen(vm, l, onUseDraft = { tab = Tab.REPLY })
                            Tab.STATS -> StatsScreen(vm, l, onOpenContact = { tab = Tab.REPLY })
                            Tab.MALM -> MalmScreen(l)
                        }
                    }
                    BottomBar(tab, malmCount = loaded?.malmostose?.size, onSelect = { tab = it })
                }
            }
            shots?.let { ShotScreen(vm, it, loaded?.takeIf { l -> !l.demo }?.data?.chats.orEmpty()) }
        }
    }
}

@Composable
private fun Loading() {
    val c = LocalMalm.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Mascot(Mood.THINKING, Modifier.size(120.dp))
        Gap(Space.s4)
        Text("Un attimo…", style = Type.brush.copy(color = c.ink))
    }
}

@Composable
private fun TopBar(onSettings: () -> Unit) {
    val c = LocalMalm.current
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(start = Space.s4, end = Space.s2, top = Space.s2, bottom = Space.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Wordmark(Modifier.weight(1f), size = 26)
        Box(
            Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onSettings).padding(Space.s3),
        ) { Icon(Icons.gear, c.ink2, 24.dp, label = "Impostazioni") }
    }
}

@Composable
private fun BottomBar(tab: Tab, malmCount: Int?, onSelect: (Tab) -> Unit) {
    val c = LocalMalm.current
    val p = LocalProfile.current
    Column(Modifier.fillMaxWidth().background(c.bg)) {
        Hairline()
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = Space.s2, vertical = Space.s2),
            horizontalArrangement = Arrangement.spacedBy(Space.s1),
        ) {
            Tab.entries.forEach { t ->
                val on = t == tab
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (on) c.pinkSoft else Color.Transparent)
                        .clickable(role = Role.Tab) { onSelect(t) }.padding(vertical = Space.s2),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(t.icon, if (on) c.pinkInk else c.ink2, 22.dp)
                        if (t == Tab.MALM && malmCount != null) {
                            HGap(Space.s1)
                            Text("$malmCount", style = Type.label.copy(fontFamily = Fonts.paint, fontSize = 15.sp, color = if (on) c.pinkInk else c.ink2))
                        }
                    }
                    Gap(2.dp)
                    // "Falla innamorarla" is long: it may take two lines, centred
                    Text(t.label(p), style = Type.tiny.copy(fontSize = 11.sp, lineHeight = 13.sp, color = if (on) c.pinkInk else c.ink2,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center), maxLines = 2)
                }
            }
        }
    }
}

/** Shared header for the three sections. */
@Composable
fun ScreenTitle(title: String, subtitle: String?) {
    val c = LocalMalm.current
    Column(Modifier.padding(bottom = Space.s5)) {
        Text(title, style = Type.title.copy(color = c.ink))
        if (subtitle != null) { Gap(Space.s1); Text(subtitle, style = Type.small.copy(color = c.ink2)) }
    }
}

@Composable
fun DemoBanner(onImport: (() -> Unit)? = null) {
    val c = LocalMalm.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.pinkSoft).padding(Space.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Dati di esempio. Importa il tuo export dalle impostazioni per vedere le tue chat.",
            style = Type.small.copy(color = c.ink), modifier = Modifier.weight(1f),
        )
        if (onImport != null) { HGap(Space.s2); LineButton("Importa", onClick = onImport) }
    }
}
