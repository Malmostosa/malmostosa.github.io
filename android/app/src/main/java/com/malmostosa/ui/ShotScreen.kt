package com.malmostosa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.malmostosa.AppViewModel
import com.malmostosa.ShotState
import com.malmostosa.core.Chat
import com.malmostosa.core.Shot
import com.malmostosa.core.ShotImport
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Full-screen panel over the app while shared screenshots are read and confirmed. */
@Composable
fun ShotScreen(vm: AppViewModel, state: ShotState, chats: List<Chat>) {
    val c = LocalMalm.current
    BackHandler { vm.closeShots() }
    Column(
        Modifier.fillMaxSize().background(c.bg).windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = Space.s4),
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = Space.s3), verticalAlignment = Alignment.CenterVertically) {
            Text("Dagli screenshot", style = Type.title.copy(color = c.ink), modifier = Modifier.weight(1f))
            Box(Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { vm.closeShots() }.padding(Space.s2)) {
                Icon(Icons.back, c.ink2, 22.dp, label = "Chiudi")
            }
        }
        when (state) {
            is ShotState.Reading -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Mascot(Mood.THINKING, Modifier.size(120.dp))
                Gap(Space.s4)
                Text("Leggo lo screenshot ${state.done + 1} di ${state.total}…", style = Type.body.copy(color = c.ink))
                Gap(Space.s2)
                Text("Sul telefono, senza internet.", style = Type.small.copy(color = c.ink2))
            }
            is ShotState.Failed -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(state.message, style = Type.body.copy(color = c.ink))
                Gap(Space.s4)
                LineButton("Chiudi") { vm.closeShots() }
            }
            is ShotState.Preview -> Preview(vm, state.plan, chats)
        }
    }
}

@Composable
private fun ColumnScope.Preview(vm: AppViewModel, plan: ShotImport.Plan, chats: List<Chat>) {
    val c = LocalMalm.current
    var picking by remember { mutableStateOf(false) }
    if (picking) { ChatPicker(plan, chats, onPick = { vm.reassignShots(it); picking = false }, onBack = { picking = false }); return }

    // which chat
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface).padding(Space.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(plan.chat?.name ?: plan.name ?: plan.handle ?: "?")
        HGap(Space.s3)
        Column(Modifier.weight(1f)) {
            Text(plan.chat?.name ?: "Chat nuova", style = Type.h3.copy(color = c.ink))
            Text(
                listOfNotNull(plan.handle?.let { "@$it" }, if (plan.chat == null) "non c'è nel tuo export" else null).joinToString(" · "),
                style = Type.small.copy(color = c.ink2),
            )
        }
        LineButton("Cambia") { picking = true }
    }
    Gap(Space.s3)
    val known = plan.items.size - plan.newCount
    Text(
        buildString {
            append("${plan.newCount} ${if (plan.newCount == 1) "messaggio nuovo" else "messaggi nuovi"}")
            if (known > 0) append(", $known già salvati")
            append(" · da ${plan.screenshots} screenshot")
            if (plan.withTimes > 0) append(", ${plan.withTimes} con gli orari")
        },
        style = Type.small.copy(color = c.ink2),
    )
    Gap(Space.s2)
    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        items(plan.items) { ShotBubble(it) }
    }
    Gap(Space.s3)
    Row(Modifier.fillMaxWidth().padding(bottom = Space.s6), verticalAlignment = Alignment.CenterVertically) {
        LineButton("Annulla") { vm.closeShots() }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            PaintButton(if (plan.newCount == 0) "Niente da aggiungere" else "Aggiungi ${plan.newCount}", enabled = plan.newCount > 0) { vm.applyShots() }
        }
    }
}

private val DAY_FMT = DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN)

@Composable
private fun ShotBubble(item: ShotImport.Item) {
    val c = LocalMalm.current
    val m = item.msg
    val label = when (m.kind) {
        Shot.Kind.TEXT -> m.text
        Shot.Kind.PHOTO -> "Foto"
        Shot.Kind.VIDEO -> "Video"
        Shot.Kind.AUDIO -> if (m.text.startsWith("[")) "Vocale" else "Vocale: ${m.text}"
        Shot.Kind.SHARE -> "Post condiviso"
    }
    val meta = listOfNotNull(
        if (!item.isNew) "già salvato" else null,
        m.day?.let { d -> DAY_FMT.format(d) + (m.time?.let { " $it" } ?: "") } ?: m.time?.toString(),
        if (item.isNew && m.time == null) "orario stimato" else null,
        if (m.story) "risposta a una storia" else null,
        if (m.reacted) "reazione" else null,
        m.quote?.let { "risponde a «${it.take(30)}»" },
    ).joinToString(" · ")
    Column(Modifier.fillMaxWidth().alpha(if (item.isNew) 1f else 0.45f), horizontalAlignment = if (m.mine) Alignment.End else Alignment.Start) {
        Box(
            Modifier.widthIn(max = 290.dp).clip(RoundedCornerShape(18.dp))
                .let { if (m.mine) it.background(c.pink) else it.background(c.bubbleAlt) }
                .let { if (m.kind != Shot.Kind.TEXT) it.border(1.dp, c.line, RoundedCornerShape(18.dp)) else it }
                .padding(horizontal = Space.s3, vertical = Space.s2),
        ) { Text(label, style = Type.body.copy(color = if (m.mine) c.onPink else c.ink)) }
        if (meta.isNotEmpty()) Text(meta, style = Type.tiny.copy(color = c.ink2), modifier = Modifier.padding(horizontal = Space.s2, vertical = 2.dp))
    }
}

@Composable
private fun ColumnScope.ChatPicker(plan: ShotImport.Plan, chats: List<Chat>, onPick: (String?) -> Unit, onBack: () -> Unit) {
    val c = LocalMalm.current
    var q by remember { mutableStateOf(plan.name ?: "") }
    BackHandler(onBack = onBack)
    SearchField(q, "Cerca per nome", onChange = { q = it })
    Gap(Space.s3)
    val needle = Shot.plain(q)
    val shown = chats.filter { needle.isEmpty() || Shot.plain(it.name).contains(needle) || it.handle.contains(needle.replace(" ", "")) }.take(60)
    LazyColumn(Modifier.weight(1f)) {
        item {
            PickRow("Chat nuova", plan.handle?.let { "@$it · non c'è nel tuo export" } ?: "non c'è nel tuo export") { onPick(null) }
        }
        items(shown, key = { it.id }) { ch -> PickRow(ch.name, "${ch.messages.size} messaggi") { onPick(ch.id) } }
    }
    Gap(Space.s3)
    Row(Modifier.padding(bottom = Space.s5)) { LineButton("Indietro", onClick = onBack) }
}

@Composable
private fun PickRow(title: String, sub: String, onClick: () -> Unit) {
    val c = LocalMalm.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = Space.s2, horizontal = Space.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(title, 36.dp)
        HGap(Space.s3)
        Column {
            Text(title, style = Type.label.copy(color = c.ink))
            Text(sub, style = Type.tiny.copy(color = c.ink2))
        }
    }
}
