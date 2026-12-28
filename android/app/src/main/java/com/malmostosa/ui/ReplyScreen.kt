package com.malmostosa.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.malmostosa.AppViewModel
import com.malmostosa.Loaded
import com.malmostosa.core.Stats
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private fun pct(p: Double?) = if (p == null || p.isNaN()) "—" else "${(p * 100).roundToInt()}%"
private fun minutes(m: Long?) = when { m == null -> "—"; m < 60 -> "$m min"; m < 1440 -> "${(m / 60.0).roundToInt()} h"; else -> "${(m / 1440.0).roundToInt()} g" }

@Composable
fun ReplyScreen(vm: AppViewModel, l: Loaded) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    val shared by vm.shared.collectAsState()
    var contactId by rememberSaveable { mutableStateOf(l.contacts.maxByOrNull { l.lastTs[it.id] ?: 0 }?.id) }
    var query by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var draft by rememberSaveable { mutableStateOf("") }
    var geminiText by rememberSaveable { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    val askedDraft by vm.draftRequest.collectAsState()
    LaunchedEffect(askedDraft) { askedDraft?.let { draft = it; vm.draftRequest.value = null } }

    LaunchedEffect(shared) {
        shared?.let { message = it; vm.consumeShared() }
    }
    val focus by vm.focusContact.collectAsState()
    LaunchedEffect(focus) { focus?.let { contactId = it; vm.focusContact.value = null } }
    val contact = l.contacts.firstOrNull { it.id == contactId }
    val links by vm.links.collectAsState()
    var linking by rememberSaveable { mutableStateOf(false) }
    val chatForLink = contact?.let { ct -> l.data.chats.firstOrNull { it.id == ct.id } }
    if (linking && chatForLink != null) {
        LinkPicker(l.data, chatForLink, links[chatForLink.id], onPick = { vm.setLink(chatForLink.id, it); linking = false }, onBack = { linking = false })
        return
    }
    val mood = Mood.GRUMPY

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.s4, vertical = Space.s4)) {
        if (l.demo) { DemoBanner(); Gap(Space.s4) }

        // DMs from Instagram's notifications: tap one to answer it
        val inbox by vm.inbox.collectAsState()
        val linksNow by vm.links.collectAsState()
        ArrivedList(inbox, chatFor = { com.malmostosa.core.Inbox.match(l.data, linksNow, it) },
            onPick = { id, text -> if (id != null) contactId = id; message = text }, onClear = vm::clearInbox)

        // who wrote to you: most recent chats first
        SearchField(query, "Cerca un contatto", { query = it })
        Gap(Space.s3)
        val shown = l.contacts
            .filter { query.isBlank() || it.name.contains(query, true) || it.handle.contains(query, true) }
            .sortedByDescending { l.lastTs[it.id] ?: 0 }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            shown.take(30).forEach { ct ->
                val on = ct.id == contactId
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(if (on) c.surface else c.bg)
                        .border(1.dp, if (on) c.pink else c.line, RoundedCornerShape(50))
                        .clickable(role = Role.RadioButton) { contactId = ct.id }
                        .padding(start = Space.s1, end = Space.s3, top = Space.s1, bottom = Space.s1),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(ct.name, 30.dp); HGap(Space.s2)
                    Text(ct.name, style = Type.label.copy(color = c.ink))
                }
            }
            if (shown.isEmpty()) Text("Nessun contatto trovato.", style = Type.small.copy(color = c.ink2))
        }

        Gap(Space.s6)
        val verdicts by vm.verdicts.collectAsState()
        if (contact != null) ContactHeader(contact, l.data.chats.firstOrNull { it.id == contact.id }, verdicts?.firstOrNull { it.id == contact.id },
            links[contact.id], onLink = { linking = true },
            outside = links[contact.id]?.let { u -> com.malmostosa.core.Outside.summary(l.data, l.data.chats.firstOrNull { it.id == contact.id }, u,
                Stats.exportEnd(l.data, System.currentTimeMillis())) })

        // the received message, with the mascot leaning on it
        Gap(Space.s7)
        Box(Modifier.fillMaxWidth()) {
            Column {
                Text("Ti ha scritto", style = Type.brush.copy(color = c.ink))
                Gap(Space.s3)
                BasicTextField(
                    message, { message = it },
                    textStyle = Type.body.copy(color = c.ink), cursorBrush = SolidColor(c.pinkInk),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp)
                        .clip(RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)).background(c.surface)
                        .border(1.dp, c.line, RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp))
                        .padding(start = Space.s4, top = Space.s4, bottom = Space.s4, end = 92.dp),  // her arms rest on the top-right corner
                    decorationBox = { inner ->
                        Box { if (message.isEmpty()) Text("Incolla qui il messaggio…", style = Type.body.copy(color = c.ink2)); inner() }
                    },
                )
            }
            Mascot(mood, Modifier.align(Alignment.TopEnd).width(104.dp).offset(x = 6.dp, y = (-62).dp).rotate(4f), knock = c.surface, strokeWidth = 12f)
        }

        Gap(Space.s3)
        // same as sharing screenshots from the gallery: read on the phone, previewed, then added to the chat
        val pickShots = androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(10)) { vm.readShots(it) }
        LineButton("Allega screenshot") {
            pickShots.launch(androidx.activity.result.PickVisualMediaRequest(
                androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        Gap(Space.s4)
        // your own attempt, optional: Gemini says whether it works
        BasicTextField(
            draft, { draft = it },
            textStyle = Type.body.copy(color = c.ink), cursorBrush = SolidColor(c.pinkInk),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface)
                .border(1.dp, c.line, RoundedCornerShape(16.dp)).padding(Space.s4),
            decorationBox = { inner -> Box { if (draft.isEmpty()) Text("La tua bozza (facoltativa)", style = Type.body.copy(color = c.ink2)); inner() } },
        )
        // notes on the draft, from this chat: computed on the phone while you type
        val draftChat = contact?.let { ct -> l.data.chats.firstOrNull { it.id == ct.id } }
        val notes = remember(draft, message, draftChat) { com.malmostosa.core.DraftCheck.check(draft, draftChat, message, pf) }
        notes.forEach { n ->
            Gap(Space.s1)
            Text((if (n.warning) "! " else "· ") + n.text, style = Type.small.copy(color = if (n.warning) c.pinkInk else c.ink2))
        }
        Gap(Space.s4)
        // replies are written by Gemini: the prompt is built here, the text leaves only after the preview
        PaintButton("Chiedi a Gemini", enabled = message.isNotBlank() || draft.isNotBlank()) {
            val chat = contact?.let { ct -> l.data.chats.firstOrNull { it.id == ct.id } }
            geminiText = com.malmostosa.core.GeminiPrompt.build(message, chat, l.style.describe(),
                verdicts?.firstOrNull { it.id == contact?.id }, draft, java.time.ZoneId.systemDefault(), pf)
        }
        geminiText?.let { text ->
            // what leaves the phone, shown before it does: the owner decides each time
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { geminiText = null },
                title = { Text("Questo testo va a Gemini (Google)", style = Type.h3.copy(color = c.ink)) },
                text = {
                    Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                        Text("Niente nomi né nomi utente. Si apre l'app Gemini con il testo pronto: decidi tu se inviarlo.", style = Type.small.copy(color = c.ink2))
                        Gap(Space.s3)
                        Text(text, style = Type.small.copy(color = c.ink))
                    }
                },
                confirmButton = { LineButton("Apri Gemini") { openGemini(ctx, text); geminiText = null } },
                dismissButton = { LineButton("Annulla") { geminiText = null } },
                containerColor = c.surface,
            )
        }
        Gap(Space.s6)
        Text("Incolla il suo messaggio, scrivi se vuoi la tua bozza: Gemini ti propone tre risposte nel tuo stile e ti dice se la bozza funziona.",
            style = Type.small.copy(color = c.ink2))
        Gap(Space.s7)
    }
}

@Composable
private fun ContactHeader(ct: Stats.Contact, chat: com.malmostosa.core.Chat?, verdict: com.malmostosa.core.Verdicts.Verdict?,
                          username: String?, onLink: () -> Unit, outside: com.malmostosa.core.Outside.Summary? = null) {
    val c = LocalMalm.current
    val pf = LocalProfile.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(ct.name, 52.dp); HGap(Space.s4)
        Column(Modifier.padding(end = 96.dp)) {   // room for the mascot below-right
            Text(ct.name, style = Type.title.copy(fontSize = 22.sp, color = c.ink))
            aliasText(chat)?.let { Text(it, style = Type.small.copy(color = c.ink2, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) }
            Gap(Space.s1)
            val stats = if (ct.replyRate == null) "Troppi pochi messaggi per le statistiche"
            else "Ti risponde ${pct(ct.replyRate)} delle volte · di solito dopo ${minutes(ct.medianReplyMin)}"
            Text(stats, style = Type.small.copy(color = c.ink2))
            // the export's folder name is not the username: show the linked account, or offer to link it
            Text("${ct.messages} messaggi" + (username?.let { " · @$it" } ?: ""), style = Type.small.copy(color = c.ink2))

            // preciosa / misteriosa / malmostosa, with her and my index when there is enough to judge
            verdict?.let { v ->
                Gap(Space.s1)
                Text(pf.label(v.label).replaceFirstChar { it.uppercase() } + (if (v.her != null) " · ${pf.lei} ${v.her}, tu ${v.me}" else "") +
                    (if (v.source == "storico" && v.her != null) " · dallo storico" else ""),
                    style = Type.label.copy(color = c.pinkInk))
                if (v.flags.isNotEmpty()) Text("Red flag: " + v.flags.joinToString(" · "), style = Type.small.copy(color = c.pinkInk))
            }
            // outside the chat, last 12 months: what I did toward her account, and her replies to my stories
            outside?.takeIf { it.mine + it.storyViews + it.herStoryReplies > 0 }?.let { o ->
                Gap(Space.s1)
                val mine = listOfNotNull(
                    if (o.storyLikes > 0) "${o.storyLikes} like alle sue storie" else null,
                    if (o.storyViews > 0) "${o.storyViews} storie viste" else null,
                    if (o.stickers > 0) "${o.stickers} risposte ai suoi sondaggi" else null,
                    if (o.postLikes > 0) "${o.postLikes} like ai suoi post" else null,
                ).joinToString(" · ").ifEmpty { "niente" }
                Text("Fuori dalla chat (12 mesi): tu $mine · ${pf.lei} ${o.herStoryReplies} risposte alle tue storie" + if (o.chasing) " · ${pf.la} insegui" else "",
                    style = Type.small.copy(color = if (o.chasing) c.pinkInk else c.ink2))
            }
            Gap(Space.s2)
            LineButton(if (username == null) "Collega profilo" else "Cambia profilo", onClick = onLink)
        }
    }
}

/** Opens the Gemini app with the prompt ready; without it, the share sheet (any assistant or notes app). */
private fun openGemini(ctx: android.content.Context, text: String) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
    try {
        ctx.startActivity(android.content.Intent(send).setPackage(com.malmostosa.core.GeminiPrompt.PACKAGE))
    } catch (_: android.content.ActivityNotFoundException) {
        ctx.startActivity(android.content.Intent.createChooser(send, "Chiedi a…"))
    }
}
