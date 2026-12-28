package com.malmostosa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.malmostosa.core.Chat
import com.malmostosa.core.ExportData
import com.malmostosa.core.Links

/** Pick which Instagram account a chat is: likely ones first, then search among followers and following. */
@Composable
fun LinkPicker(data: ExportData, chat: Chat, current: String?, onPick: (String?) -> Unit, onBack: () -> Unit) {
    val c = LocalMalm.current
    BackHandler(onBack = onBack)
    var q by remember { mutableStateOf("") }
    val likely = remember(chat.id) { Links.candidates(data, chat) }
    val all = remember(data) { Links.accounts(data).sorted() }
    val needle = Links.norm(q)
    val found = if (needle.length < 2) emptyList() else all.filter { Links.norm(it).contains(needle) }.take(80)
    Column(Modifier.fillMaxSize().padding(Space.s4)) {
        Text("Che profilo è ${chat.name}?", style = Type.title.copy(fontSize = 22.sp, color = c.ink))
        Gap(Space.s1)
        Text("L'export non collega le chat agli account: scegli tu, una volta sola. Serve a vedere chi hai perso o lasciato andare.",
            style = Type.small.copy(color = c.ink2))
        Gap(Space.s3)
        SearchField(q, "Cerca tra follower e seguiti", { q = it })
        Gap(Space.s3)
        LazyColumn(Modifier.weight(1f)) {
            val shown = if (needle.length < 2) likely else found
            if (needle.length < 2 && likely.isNotEmpty()) item { Text("Più probabili", style = Type.label.copy(color = c.ink2), modifier = Modifier.padding(vertical = Space.s1)) }
            items(shown, key = { it }) { u ->
                AccountRow(u, sub = listOfNotNull(if (u in data.followers) "ti segue" else null, if (u in data.following) "la segui" else null).joinToString(" · "),
                    on = u == current) { onPick(u) }
            }
            if (shown.isEmpty()) item {
                Text(if (needle.length < 2) "Nessun candidato: cerca il nome utente." else "Nessun account trovato.",
                    style = Type.small.copy(color = c.ink2), modifier = Modifier.padding(vertical = Space.s2))
            }
        }
        Gap(Space.s3)
        Row(Modifier.padding(bottom = Space.s5), verticalAlignment = Alignment.CenterVertically) {
            LineButton("Indietro", onClick = onBack)
            HGap(Space.s2)
            LineButton("Non è tra questi") { onPick("") }
            if (current != null) { HGap(Space.s2); LineButton("Automatico") { onPick(null) } }
        }
    }
}

@Composable
private fun AccountRow(u: String, sub: String, on: Boolean, onClick: () -> Unit) {
    val c = LocalMalm.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = Space.s2, horizontal = Space.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(u, 36.dp)
        HGap(Space.s3)
        Column(Modifier.weight(1f)) {
            Text("@$u", style = Type.label.copy(color = if (on) c.pinkInk else c.ink))
            if (sub.isNotEmpty()) Text(sub, style = Type.tiny.copy(color = c.ink2))
        }
    }
}
