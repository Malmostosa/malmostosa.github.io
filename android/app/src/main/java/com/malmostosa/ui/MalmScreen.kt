package com.malmostosa.ui

import android.content.Intent
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.malmostosa.Loaded

@Composable
fun MalmScreen(l: Loaded) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    val ctx = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val items = l.malmostose.filter { query.isBlank() || it.username.contains(query.trim().lowercase()) }
    fun open(u: String) = ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/${Uri.encode(u)}/")))

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Space.s4)) {
        if (l.demo) item { DemoBanner(); Gap(Space.s4) }
        item(key = "me") { MyLiarPanel(l); Gap(Space.s5) }
        item {
            Row(verticalAlignment = Alignment.Bottom) {
                Mascot(Mood.GRUMPY, Modifier.width(96.dp), strokeWidth = 12f)
                HGap(Space.s4)
                Column(Modifier.padding(bottom = Space.s2)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${l.malmostose.size}", style = Type.paint.copy(fontSize = 52.sp, lineHeight = 52.sp, color = c.pinkInk))
                        HGap(Space.s3)
                        Text(pf.liars.lowercase(), style = Type.brush.copy(fontSize = 34.sp, color = c.ink))
                    }
                    Text("Account che segui ma che non ti seguono. ${pf.t("Dalle", "Dai")} più recenti.", style = Type.small.copy(color = c.ink2))
                }
            }
            Gap(Space.s5)
            Unfollowers(l)
            SearchField(query, "Cerca un nome utente", { query = it })
            Gap(Space.s3)
        }
        if (items.isEmpty()) item {
            Text(when { l.malmostose.isNotEmpty() -> "Nessun nome utente trovato."; l.data.following.isEmpty() -> "Questo export non contiene follower e seguiti. Riscaricalo da Instagram includendo «Follower e seguiti»."; else -> "${pf.t("Nessuna", "Nessun")} ${pf.liar}: ti seguono tutti." },
                style = Type.small.copy(color = c.ink2), modifier = Modifier.padding(vertical = Space.s3))
        }
        items(items, key = { it.username }) { m ->
            Column {
                Row(Modifier.fillMaxWidth().padding(vertical = Space.s3), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(m.username); HGap(Space.s3)
                    Column(Modifier.weight(1f)) {
                        Text("@${m.username}", style = Type.label.copy(fontSize = 14.sp, color = c.ink))
                        m.followedLabel?.let { Text("${pf.t("La", "Lo")} segui da ${it.removeSuffix(" fa")}", style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2)) }
                    }
                    LineButton("Profilo") { open(m.username) }
                }
                Hairline()
            }
        }
    }
}

/** "E tu sei una mentirosa?": the followers you don't follow back, as a share of all your followers. */
@Composable
private fun MyLiarPanel(l: Loaded) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    val me = remember(l) { com.malmostosa.core.Stats.myLiar(l.data) }
    Panel(pf.myLiarTitle, note = "Lo stesso conto, al contrario: chi ti segue e tu non segui.") {
        if (me == null) { Text("Serve un export con «Follower e seguiti».", style = Type.small.copy(color = c.ink2)); return@Panel }
        val pct = Math.round(me.share * 100)
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Quanto sei ${pf.myLiar}", style = Type.label.copy(color = c.ink), modifier = Modifier.weight(1f))
            Text("$pct%", style = Type.label.copy(color = c.pinkInk))
        }
        Gap(Space.s2)
        Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(c.surface2)) {
            Box(Modifier.fillMaxWidth(me.share.coerceIn(0.03f, 1f)).height(12.dp).clip(RoundedCornerShape(6.dp)).background(c.pink))
        }
        Gap(Space.s3)
        Text(myLiarVerdict(me.level, pf), style = Type.label.copy(color = c.pinkInk))
        Gap(Space.s1)
        Text("${n(me.notBack)} su ${n(me.followers)} follower ti seguono e tu non ricambi. A te non ricambiano in ${n(l.malmostose.size)}.",
            style = Type.small.copy(color = c.ink2))
    }
}

internal fun myLiarVerdict(level: String, pf: com.malmostosa.core.Profile) = when (level) {
    "si" -> "Sì, ${pf.i("una mentirosa", "un mentiroso")} di prima categoria: ti seguono e fai finta di niente."
    "poco" -> "Un po' ${pf.myLiar}: qualche follow lo lasci cadere."
    else -> "No, ricambi quasi tutti. Fin troppo ${pf.i("buona", "buono")}."
}

/** Between the last two follower snapshots: needs two complete imports at different times. */
@Composable
private fun Unfollowers(l: Loaded) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    if (l.demo) return
    val ch = l.changes
    Column(Modifier.padding(bottom = Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        Text("Cosa è cambiato", style = Type.h3.copy(color = c.ink))
        if (ch == null) {
            Text(if (l.data.follow.isEmpty()) "Importa un export con follower e seguiti." else "Al prossimo import con follower e seguiti vedrai chi se n'è andato rispetto a oggi.",
                style = Type.small.copy(color = c.ink2))
            return@Column
        }
        Text("Tra l'import del ${dateIt(ch.since)} e quello del ${dateIt(ch.at)}", style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
        @Composable fun group(title: String, users: List<String>) {
            if (users.isEmpty()) return
            Text("$title · ${users.size}", style = Type.label.copy(color = c.ink))
            Text(users.joinToString(", ") { "@$it" }, style = Type.small.copy(color = c.pinkInk))
        }
        group("Hanno smesso di seguirti", ch.unfollowedYou)
        group("Nuovi follower", ch.newFollowers)
        if (ch.renamed.isNotEmpty()) {
            Text("Hanno cambiato username · ${ch.renamed.size}", style = Type.label.copy(color = c.ink))
            Text(ch.renamed.joinToString(", ") { "@${it.from} → @${it.to}" }, style = Type.small.copy(color = c.pinkInk))
            Text("Riconosciuti dalla data del follow, uguale al secondo: non li conto come persi.", style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
        }
        if (!ch.renamesChecked) Text("Uno dei due export era in HTML (date al minuto): i cambi di username non si possono riconoscere e risultano come un account perso e uno nuovo.",
            style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
        if (ch.unfollowedYou.isEmpty() && ch.newFollowers.isEmpty() && ch.renamed.isEmpty()) Text("Nessun cambiamento nei follower.", style = Type.small.copy(color = c.ink2))
    }
}

private fun dateIt(ms: Long): String = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ITALIAN)
    .format(java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()))
