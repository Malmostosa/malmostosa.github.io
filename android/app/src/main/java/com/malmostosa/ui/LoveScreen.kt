package com.malmostosa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.malmostosa.AppViewModel
import com.malmostosa.Loaded
import com.malmostosa.core.Msg
import com.malmostosa.core.Phases
import com.malmostosa.core.Stats
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val WHEN = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ITALIAN)

/** "Falla innamorarla": the steps of falling for someone, each with the owner's real lines that worked. */
@Composable
fun LoveScreen(vm: AppViewModel, l: Loaded, onUseDraft: () -> Unit) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    val r by vm.phases.collectAsState()
    var phase by rememberSaveable { mutableStateOf(Phases.Phase.HOOK) }
    var copied by rememberSaveable { mutableStateOf<String?>(null) }
    val clip = LocalClipboardManager.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Space.s4)) {
        if (l.demo) item { DemoBanner(); Gap(Space.s4) }
        item {
            Row(verticalAlignment = Alignment.Bottom) {
                Mascot(Mood.PRECIOSA, Modifier.width(84.dp), strokeWidth = 12f)
                HGap(Space.s3)
                Column(Modifier.padding(bottom = Space.s2)) {
                    Text(pf.love, style = Type.title.copy(fontSize = 24.sp, color = c.ink))
                    Text("Le chat che negli ultimi ${Phases.YEARS} anni sono andate avanti, fase per fase. Tocca una tua frase evidenziata per copiarla.",
                        style = Type.small.copy(color = c.ink2))
                }
            }
            Gap(Space.s4)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                Phases.Phase.entries.forEachIndexed { i, ph -> LineButton("${i + 1} · ${ph.title(pf)}", active = ph == phase) { phase = ph } }
            }
            Gap(Space.s4)
            Text("${Phases.Phase.entries.indexOf(phase) + 1}. ${phase.title(pf)}", style = Type.brush.copy(fontSize = 30.sp, color = c.ink))
            Text(phase.note(pf), style = Type.small.copy(color = c.ink2))
            Gap(Space.s2)
            copied?.let { Text("Copiata: «${it.take(40)}»", style = Type.tiny.copy(color = c.pinkInk)); Gap(Space.s2) }
        }
        val res = r
        if (res == null) { item { Text("Un attimo…", style = Type.small.copy(color = c.ink2)) }; return@LazyColumn }
        // the numbers that matter for this step: developed chats against chats that died before 20 messages
        item {
            val facts = when (phase) {
                Phases.Phase.HOOK -> res.facts.take(1)
                Phases.Phase.FIRST_TALK -> res.facts.filter { it.label.startsWith("domande da colloquio") }
                Phases.Phase.SHE_ANSWERS -> res.facts.drop(1).filter { !it.label.startsWith("domande da colloquio") }
                Phases.Phase.REHOOK, Phases.Phase.PROPOSAL -> emptyList()
            }
            if (facts.isNotEmpty()) FactsCard(facts, res.developed, res.died)
            when (phase) {
                Phases.Phase.FIRST_TALK -> Tip("Evita il colloquio («di dove sei», «cosa studi»): nelle chat morte quelle domande sono il triplo.")
                Phases.Phase.SHE_ANSWERS -> Tip("Se nei primi messaggi ${pf.lei} risponde presto, ti fa domande e riapre ${pf.lei} la chat, sei sulla strada giusta: è quello che hanno in comune le chat andate avanti.")
                Phases.Phase.PROPOSAL -> res.proposalAt?.let { Tip("Nelle chat andate avanti la prima proposta è arrivata, a metà strada, intorno al messaggio n. $it: non c'è fretta, conta il momento.") }
                else -> {}
            }
            Gap(Space.s3)
        }
        val list = res.examples[phase].orEmpty().take(30)
        if (phase != Phases.Phase.SHE_ANSWERS && list.isEmpty()) item { Text("Nessun esempio per questa fase, per ora.", style = Type.small.copy(color = c.ink2)) }
        items(list, key = { "${phase.name}-${it.chatId}-${it.ts}" }) { e ->
            ExampleCard(e,
                onCopy = { t -> clip.setText(AnnotatedString(t)); copied = t },
                onUse = { t -> vm.draftRequest.value = t; onUseDraft() })
            Gap(Space.s4)
        }
    }
}

@Composable
private fun FactsCard(facts: List<Phases.Fact>, developed: Int, died: Int) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface).padding(Space.s3)) {
        Row {
            Text("", modifier = Modifier.weight(1f))
            Text("andate avanti", style = Type.tiny.copy(color = c.pinkInk), modifier = Modifier.width(92.dp))
            Text("morte presto", style = Type.tiny.copy(color = c.ink2), modifier = Modifier.width(84.dp))
        }
        facts.forEach { f ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(f.label, style = Type.small.copy(color = c.ink), modifier = Modifier.weight(1f))
                Text(f.developed, style = Type.label.copy(color = c.pinkInk), modifier = Modifier.width(92.dp))
                Text(f.died, style = Type.label.copy(color = c.ink2), modifier = Modifier.width(84.dp))
            }
        }
        Text("Primi 10 messaggi: $developed chat andate avanti, $died morte prima dei 20. Pochi casi: sono tendenze, non regole.",
            style = Type.tiny.copy(color = c.ink2), modifier = Modifier.padding(top = Space.s1))
    }
    Gap(Space.s2)
}

@Composable
private fun Tip(text: String) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    Text(text, style = Type.small.copy(color = c.pinkInk), modifier = Modifier.padding(vertical = Space.s1))
}

private fun line(m: Msg) = m.text?.takeIf { it.isNotBlank() && !Stats.SYSTEM.containsMatchIn(it) }

@Composable
private fun ExampleCard(e: Phases.Example, onCopy: (String) -> Unit, onUse: (String) -> Unit) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.surface).padding(Space.s3)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(e.name, 30.dp); HGap(Space.s2)
            Column(Modifier.weight(1f)) {
                Text(e.name, style = Type.label.copy(color = c.ink), maxLines = 1)
                Text(WHEN.format(Instant.ofEpochMilli(e.ts).atZone(ZoneId.systemDefault())) + " · " + e.outcome.joinToString(" · "),
                    style = Type.tiny.copy(color = c.pinkInk))
            }
        }
        Gap(Space.s2)
        e.messages.forEachIndexed { i, m -> Bubble(m, key = i in e.key, onCopy) }
        val keyText = e.key.sorted().mapNotNull { e.messages.getOrNull(it)?.let(::line) }.joinToString("\n")
        if (keyText.isNotEmpty()) {
            Gap(Space.s2)
            LineButton("Usala come bozza") { onUse(keyText) }
        }
    }
}

/** Her lines and mine; my key lines (the ones to reuse) in full pink, the rest muted. */
@Composable
private fun Bubble(m: Msg, key: Boolean, onCopy: (String) -> Unit) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    val t = line(m)
    val label = when {
        m.story && t != null -> t
        m.story -> "risposta a una storia"
        m.share -> "post o reel"
        t == null -> when (m.media) { Msg.Media.AUDIO -> "vocale"; Msg.Media.VIDEO -> "video"; else -> "foto o video" }
        else -> t
    }
    val bg = when { t == null -> null; key -> c.pink; m.mine -> c.pinkSoft; else -> c.bubbleAlt }
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalAlignment = if (m.mine) Alignment.End else Alignment.Start) {
        Text(label,
            style = Type.small.copy(color = if (t == null) c.ink2 else if (key) c.onPink else c.ink),
            modifier = Modifier.widthIn(max = 260.dp).clip(RoundedCornerShape(14.dp))
                .let { if (bg == null) it.border(1.dp, c.line, RoundedCornerShape(14.dp)) else it.background(bg) }
                .let { if (key && t != null) it.clickable(role = Role.Button) { onCopy(t) } else it }
                .padding(horizontal = Space.s3, vertical = Space.s2))
    }
}
