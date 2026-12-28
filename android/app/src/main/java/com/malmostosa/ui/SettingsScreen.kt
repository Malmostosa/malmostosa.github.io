package com.malmostosa.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.OutlinedTextField
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import com.malmostosa.AppViewModel

/** Zip pickers: Instagram exports arrive as one or more .zip files. */
val ZIP_TYPES = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")

@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = LocalMalm.current
    val theme by vm.theme.collectAsState()
    val loaded by vm.loaded.collectAsState()
    val importing by vm.importing.collectAsState()
    val importError by vm.importError.collectAsState()
    var confirmWipe by remember { mutableStateOf(false) }
    val pickZips = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.import(it) }
    // encrypted copy: the password is asked first, then where to write / which file to read
    var askPassword by remember { mutableStateOf<String?>(null) }
    var pendingPassword by remember { mutableStateOf<CharArray?>(null) }
    val backup by vm.backupState.collectAsState()
    val saveCopy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val p = pendingPassword; pendingPassword = null
        if (uri != null && p != null) vm.saveBackup(uri, p) else p?.fill(' ')
    }
    val openCopy = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val p = pendingPassword; pendingPassword = null
        if (uri != null && p != null) vm.restoreBackup(uri, p) else p?.fill(' ')
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).verticalScroll(rememberScrollState()).padding(Space.s4)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onBack).padding(Space.s2)) {
                Icon(Icons.back, c.ink, 24.dp, label = "Indietro")
            }
            HGap(Space.s2)
            Text("Impostazioni", style = Type.title.copy(color = c.ink))
        }
        Gap(Space.s6)

        Section("Chi sei") {
            ProfilePicker(vm)
        }

        Section("Tema") {
            Text("Sfondo", style = Type.small.copy(color = c.ink2))
            Choice(listOf(ThemeChoice.DARK to "Scuro", ThemeChoice.LIGHT to "Chiaro", ThemeChoice.SYSTEM to "Sistema"), theme) { vm.setTheme(it) }
            val accent by vm.accent.collectAsState()
            Text("Colore", style = Type.small.copy(color = c.ink2))
            Choice(Accent.entries.map { it to it.label }, accent) { vm.setAccent(it) }
        }

        Section("Notifiche") {
            val access = notificationAccess()
            val ctx = androidx.compose.ui.platform.LocalContext.current
            Text(if (access) "Attivo: i DM che arrivano su Instagram compaiono in cima a Rispondi. Solo l'anteprima della notifica (i messaggi lunghi possono arrivare tagliati), niente gruppi. Restano su questo telefono per 14 giorni."
                else "Spento. Se lo attivi, l'app legge le notifiche dei DM di Instagram e te li mette in cima a Rispondi, pronti per rispondere. Restano su questo telefono.",
                style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
            Text("Su HyperOS, se smettono di arrivare: Impostazioni › App › Malmostosa › Risparmio batteria › Nessuna restrizione.",
                style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
            LineButton(if (access) "Gestisci l'accesso" else "Attiva") { openNotificationAccess(ctx) }
        }

        Section("I tuoi dati") {
            val l = loaded
            Text(
                when {
                    l == null -> "Carico…"
                    l.demo -> "Stai vedendo un export di esempio, inventato."
                    else -> importsText(l)
                },
                style = Type.small.copy(color = c.ink2),
            )
            Text("Su Instagram: Impostazioni › Centro gestione account › Le tue informazioni › Scarica le tue informazioni, in formato JSON o HTML, come preferisci (anche misti: l'app riconosce gli stessi messaggi nei due formati). Poi scegli qui lo zip, o tutti gli zip se sono più di uno. Ogni export si aggiunge a quelli già importati: dopo il primo, basta scaricare l'ultimo mese. Dopo l'import lo zip si può cancellare: l'app tiene quello che le serve.",
                style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
            Gap(Space.s1)
            LineButton(importing ?: "Importa export (.zip)", enabled = importing == null) { pickZips.launch(ZIP_TYPES) }
            importError?.let { Text("Import non riuscito: $it", style = Type.small.copy(color = c.pinkInk)) }
        }

        Section("Copia di sicurezza") {
            Text("I dati stanno solo dentro l'app: se la disinstalli o cambi telefono si perdono, e senza gli zip non si ricostruiscono. " +
                "Salva una copia cifrata con una password (anche le tue scelte su chi conta e i profili collegati) e tienila dove vuoi.",
                style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2))
            Gap(Space.s1)
            Row {
                LineButton("Salva una copia") { askPassword = "save" }
                HGap(Space.s2)
                LineButton("Ripristina una copia") { askPassword = "restore" }
            }
            backup?.let { Text(it, style = Type.small.copy(color = c.pinkInk)) }
        }

        Section("Privacy") {
            Text("Chat e statistiche restano solo su questo telefono. L'app non ha il permesso di usare internet e i suoi dati sono esclusi dai backup. Anche i DM letti dalle notifiche restano qui. Unica eccezione: quando tocchi «Chiedi a Gemini», il testo che vedi nell'anteprima va all'app Gemini.",
                style = Type.small.copy(color = c.ink2))
            LineButton("Cancella tutti i dati") { confirmWipe = true }
        }
    }

    askPassword?.let { mode ->
        // the password never leaves this dialog: it is turned into the key and wiped
        var p1 by remember { mutableStateOf("") }
        var p2 by remember { mutableStateOf("") }
        val ok = p1.length >= 6 && (mode == "restore" || p1 == p2)
        AlertDialog(
            onDismissRequest = { askPassword = null },
            title = { Text(if (mode == "save") "Password della copia" else "Password della copia da ripristinare", style = Type.h3) },
            text = {
                Column {
                    if (mode == "save") Text("Almeno 6 caratteri. Senza questa password la copia non si apre, neanche per te.", style = Type.small)
                    else Text("Il ripristino sostituisce i dati attuali con quelli della copia.", style = Type.small)
                    Gap(Space.s2)
                    OutlinedTextField(p1, { p1 = it }, label = { Text("Password") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation())
                    if (mode == "save") OutlinedTextField(p2, { p2 = it }, label = { Text("Ripeti la password") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation())
                }
            },
            confirmButton = {
                TextButton(enabled = ok, onClick = {
                    pendingPassword = p1.toCharArray(); askPassword = null
                    if (mode == "save") saveCopy.launch("malmostosa-copia-${java.time.LocalDate.now()}.malm") else openCopy.launch(arrayOf("*/*"))
                }) { Text("Continua", style = Type.label.copy(color = c.pinkInk)) }
            },
            dismissButton = { TextButton(onClick = { askPassword = null }) { Text("Annulla", style = Type.label) } },
        )
    }

    if (confirmWipe) AlertDialog(
        onDismissRequest = { confirmWipe = false },
        title = { Text("Cancellare tutto?", style = Type.h3) },
        text = { Text("Elimina i dati importati, le foto dei follower e le tue scelte. Non si può annullare.", style = Type.body) },
        confirmButton = { TextButton(onClick = { vm.wipeAll(); confirmWipe = false }) { Text("Cancella", style = Type.label.copy(color = c.pinkInk)) } },
        dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Annulla", style = Type.label) } },
        containerColor = c.surface,
    )
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    val c = LocalMalm.current
    Column(Modifier.fillMaxWidth().padding(bottom = Space.s6), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        Text(title, style = Type.h3.copy(color = c.ink))
        content()
    }
}

private fun importsText(l: com.malmostosa.Loaded): String {
    val d = l.data
    val last = d.imports.lastOrNull() ?: return "${d.chats.size} chat private."
    val day = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ITALIAN)
        .format(java.time.Instant.ofEpochMilli(last.at).atZone(java.time.ZoneId.systemDefault()))
    val follow = when (last.follow) {
        "partial" -> " L'ultimo export ha meno follower del solito: sembra limitato a un periodo, tengo quelli precedenti."
        "incomplete" -> " L'ultimo export ha solo follower o solo seguiti: non li ho aggiornati."
        else -> if (d.follow.isEmpty()) " Senza follower e seguiti." else ""
    }
    return "${d.imports.size} ${if (d.imports.size == 1) "export importato" else "export uniti"}. L'ultimo il $day: ${last.newMessages} messaggi nuovi" +
        (if (last.renamedChats > 0) ", ${last.renamedChats} cambi di nome" else "") +
        ". ${d.chats.size} chat private · ${d.followers.size} follower · ${d.following.size} seguiti.$follow" +
        " I prossimi export si aggiungono: basta l'ultimo mese."
}

