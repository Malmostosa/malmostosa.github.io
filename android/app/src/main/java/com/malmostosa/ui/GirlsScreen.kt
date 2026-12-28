package com.malmostosa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.malmostosa.AppViewModel
import com.malmostosa.Loaded
import com.malmostosa.core.Verdicts.Verdict
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class Group(val label: String, val title: String, val note: String, val mood: Mood)

private fun groups(p: com.malmostosa.core.Profile) = listOf(
    Group("malmostosa", p.labels("malmostosa"), "${p.t("Chiuse", "Chiusi")} in chat: scrivono poco, lasciano fare tutto a te.", Mood.GRUMPY),
    Group("preciosa", p.labels("preciosa"), "Rispondono bene e ci mettono del loro: approfondisci la conoscenza.", Mood.PRECIOSA),
    Group("misteriosa", p.labels("misteriosa"), "Segnali misti, o troppo pochi messaggi per dire.", Mood.SMILE),
)
private val MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ITALIAN)

/** "Malmostometro": the chats that count, by how much she invests: malmostose, preciose, misteriose. */
@Composable
fun GirlsScreen(vm: AppViewModel, l: Loaded, onOpenContact: () -> Unit) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    val all by vm.verdicts.collectAsState()
    val links by vm.links.collectAsState()
    var showFew by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf(setOf<String>()) }
    val list = all
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Space.s4)) {
        if (l.demo) item { DemoBanner(); Gap(Space.s4) }
        item {
            ScreenTitle("Malmostometro", "Quanto ci mettono in chat con te, nell'ultimo mese. Con chi hai scritto poco di recente conta lo storico.")
        }
        if (list == null) { item { Text("Un attimo…", style = Type.small.copy(color = c.ink2)) }; return@LazyColumn }
        for (g in groups(pf)) {
            // recent first, then the ones judged on their history; chats with too few messages folded away
            val inGroup = list.filter { it.label == g.label }
            val judged = inGroup.filter { it.her != null }.sortedWith(compareBy({ it.source != "recenti" }, { -(it.her ?: 0) }))
            val few = inGroup.filter { it.her == null }
            val isOpen = g.label in open
            // closed: the group's totals only; a tap opens the chats
            item(key = "h-${g.label}") {
                GroupHeader(g, judged.size + few.size, isOpen, summary(inGroup, pf)) { open = if (isOpen) open - g.label else open + g.label }
            }
            if (isOpen) {
                if (judged.isEmpty() && few.isEmpty()) item { Text("${pf.t("Nessuna", "Nessuno")}, per ora.", style = Type.small.copy(color = c.ink2), modifier = Modifier.padding(bottom = Space.s4)) }
                items(judged, key = { "v-${it.id}" }) { v -> VerdictRow(v, extra = chasing(l, v.id, links, pf)) { vm.focusContact.value = v.id; onOpenContact() } }
                if (few.isNotEmpty()) {
                    item(key = "few-${g.label}") {
                        LineButton(if (showFew) "Nascondi ${pf.t("le", "i")} ${few.size} con pochi messaggi" else "Mostra ${pf.t("le", "i")} ${few.size} con pochi messaggi",
                            modifier = Modifier.padding(vertical = Space.s2)) { showFew = !showFew }
                    }
                    if (showFew) items(few, key = { "f-${it.id}" }) { v -> VerdictRow(v) { vm.focusContact.value = v.id; onOpenContact() } }
                }
            }
            item { Gap(Space.s5) }
        }
        // your own side of the same chats, right before the chances you lost
        item(key = "me") {
            Panel(pf.myTitle, note = "Il tuo lato di ogni chat, con la stessa formula ${pf.t("delle ragazze", "dei ragazzi")}: quanto scrivi, quanto porti avanti la conversazione, chi chiude, monosillabi, risposte alle sue storie. Stesse soglie: ${pf.myLabel("preciosa")}, ${pf.myLabel("misteriosa")} o ${pf.myLabel("malmostosa")}.") {
                MalamentePanel(list) { vm.focusContact.value = it; onOpenContact() }
            }
            Gap(Space.s5)
        }
        // chances lost and dropped: need each chat linked to its account, and the follower lists
        val chances = Chances(l, list, links)
        item(key = "chances") { ChancesHeader(chances) }
        for ((title, note, rows) in listOf(
            Triple("${pf.labels("preciosa")} sfuggenti", "${pf.labels("preciosa").replaceFirstChar { it.uppercase() }} che non ti seguono più: ${pf.t("le hai perse", "li hai persi")}.", chances.lost),
            Triple("${pf.t("trattate", "trattati")} malamente", "${pf.t("Le hai trattate", "Li hai trattati")} malamente: ti seguono ancora, ma tu non ${pf.t("le", "li")} segui più.", chances.dropped),
        )) {
            item(key = "t-$title") {
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = Space.s3)) {
                    Text("${rows.size}", style = Type.paint.copy(fontSize = 34.sp, lineHeight = 36.sp, color = c.pinkInk))
                    HGap(Space.s2)
                    Text(title, style = Type.brush.copy(fontSize = 28.sp, color = c.ink))
                }
                Text(note, style = Type.small.copy(color = c.ink2))
            }
            if (rows.isEmpty()) item { Text("${pf.t("Nessuna tra quelle collegate", "Nessuno tra quelli collegati")}.", style = Type.small.copy(color = c.ink2), modifier = Modifier.padding(vertical = Space.s2)) }
            items(rows, key = { "c-$title-${it.verdict.id}" }) { ch ->
                val day = ch.since?.let { DAY.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) }
                val what = if (rows === chances.lost) (if (day != null) "ha smesso di seguirti il $day" else "non ti segue")
                    else (if (day != null) "hai smesso di seguir${pf.la} il $day" else "non ${pf.la} segui")
                VerdictRow(ch.verdict, extra = "@${ch.username} · $what") { vm.focusContact.value = ch.verdict.id; onOpenContact() }
            }
        }
    }
}

internal val DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ITALIAN)

private class Chances(l: Loaded, list: List<Verdict>, links: Map<String, String>) {
    val noFollowData = l.data.followers.isEmpty() && l.data.following.isEmpty()
    val lost = com.malmostosa.core.Links.lost(l.data, list, links)
    val dropped = com.malmostosa.core.Links.dropped(l.data, list, links)
    val unlinked = list.count { it.label == "preciosa" && it.id !in links }
}

@Composable
private fun ChancesHeader(ch: Chances) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    Text("Occasioni perse", style = Type.title.copy(fontSize = 22.sp, color = c.ink))
    Gap(Space.s1)
    val text = when {
        ch.noFollowData -> "Serve un export con «Follower e seguiti» per vedere chi hai perso."
        ch.unlinked > 0 -> "${ch.unlinked} ${pf.labels("preciosa")} non hanno ancora un profilo collegato: apri${pf.t("le", "li")} in Rispondi e tocca «Collega profilo», " +
            "oppure condividi uno screenshot della chat. Finché non sono ${pf.t("collegate", "collegati")} qui non compaiono."
        else -> "${pf.t("Tutte le", "Tutti i")} ${pf.labels("preciosa")} hanno un profilo collegato."
    }
    Text(text, style = Type.small.copy(color = c.ink2))
}

/** A group's totals in one line: how much they write on average against you, and how many messages in all. */
private fun summary(vs: List<Verdict>, p: com.malmostosa.core.Profile): String? {
    val scored = vs.filter { it.her != null }
    if (vs.isEmpty()) return null
    val parts = mutableListOf("${vs.sumOf { it.messages }} messaggi")
    if (scored.isNotEmpty()) {
        parts.add(0, "in media ${p.lei} ${scored.sumOf { it.her!! } / scored.size}, tu ${scored.sumOf { it.me ?: 0 } / scored.size}")
    }
    val flagged = vs.count { it.flags.isNotEmpty() }
    if (flagged > 0) parts += "$flagged con red flag"
    return parts.joinToString(" · ")
}

@Composable
private fun GroupHeader(g: Group, n: Int, open: Boolean, summary: String?, onToggle: () -> Unit) {
    val c = LocalMalm.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onToggle).padding(bottom = Space.s2),
        verticalAlignment = Alignment.Bottom) {
        Mascot(g.mood, Modifier.width(78.dp), strokeWidth = 12f)
        HGap(Space.s3)
        Column(Modifier.weight(1f).padding(bottom = Space.s2)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$n", style = Type.paint.copy(fontSize = 38.sp, lineHeight = 40.sp, color = c.pinkInk))
                HGap(Space.s2)
                Text(g.title.lowercase(), style = Type.brush.copy(fontSize = 30.sp, color = c.ink), modifier = Modifier.weight(1f))
                Text(if (open) "Chiudi" else "Apri", style = Type.tiny.copy(color = c.ink2), modifier = Modifier.padding(bottom = 6.dp))
            }
            Text(g.note, style = Type.small.copy(color = c.ink2))
            if (summary != null) Text(summary, style = Type.small.copy(fontSize = 12.5.sp, color = c.pinkInk))
        }
    }
}

@Composable
internal fun VerdictRow(v: Verdict, extra: String? = null, reasons: Boolean = true, onClick: () -> Unit) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    val recent = System.currentTimeMillis() - v.last < 30L * 24 * 3_600_000
    val meta = listOfNotNull(
        extra,
        // judged on the history: because the chat is quiet, or just because the last month had few messages
        if (v.source == "storico" && v.her != null) (if (recent) "pochi messaggi nell'ultimo mese, conta anche lo storico"
            else "dallo storico · ultimo messaggio ${MONTH.format(Instant.ofEpochMilli(v.last).atZone(ZoneId.systemDefault()))}") else null,
        v.before?.let { "prima era ${pf.label(it)}" },
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Space.s3, horizontal = Space.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(v.name, size = 40.dp)
        HGap(Space.s3)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(v.name, style = Type.label.copy(color = c.ink), maxLines = 1, modifier = Modifier.weight(1f))
                if (v.her != null) {
                    Text("${pf.lei} ${v.her}", style = Type.tiny.copy(color = c.pinkInk, fontWeight = FontWeight.Bold),
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(c.pinkSoft).padding(horizontal = Space.s2, vertical = 2.dp))
                    HGap(Space.s1)
                    Text("tu ${v.me}", style = Type.tiny.copy(color = c.ink2, fontWeight = FontWeight.Bold),
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(c.surface2).padding(horizontal = Space.s2, vertical = 2.dp))
                }
            }
            if (reasons && v.reasons.isNotEmpty()) Text(v.reasons.joinToString(" · ").replaceFirstChar { it.uppercase() }, style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
            if (v.flags.isNotEmpty()) Text("Red flag: " + v.flags.joinToString(" · "), style = Type.small.copy(fontSize = 12.5.sp, color = c.pinkInk, fontWeight = FontWeight.Bold))
            if (meta.isNotEmpty()) Text(meta, style = Type.tiny.copy(color = c.ink2))
        }
    }
}

/** "la insegui": many likes to her stories from me, no replies to mine from her (last 12 months). */
private fun chasing(l: Loaded, id: String, links: Map<String, String>, p: com.malmostosa.core.Profile): String? {
    val u = links[id] ?: return null
    val o = com.malmostosa.core.Outside.summary(l.data, l.data.chats.firstOrNull { it.id == id }, u,
        com.malmostosa.core.Stats.exportEnd(l.data, System.currentTimeMillis()))
    return if (o.chasing) "${p.la} insegui: ${o.storyLikes + o.stickers} tuoi like e risposte alle sue storie, ${p.lei} 0 alle tue" else null
}
