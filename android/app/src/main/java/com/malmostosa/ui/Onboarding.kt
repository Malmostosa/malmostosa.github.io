package com.malmostosa.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.malmostosa.AppViewModel

/** First run: what the app does, then the export it needs (can be skipped). */
@Composable
fun Onboarding(vm: AppViewModel) {
    val c = LocalMalm.current
    val loaded by vm.loaded.collectAsState()
    val importing by vm.importing.collectAsState()
    val importError by vm.importError.collectAsState()
    val pickZips = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.import(it) }
    val imported = loaded?.demo == false

    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(Space.s5),
        verticalArrangement = Arrangement.spacedBy(Space.s4),
    ) {
        Gap(Space.s4)
        Wordmark(size = 40)
        Mascot(Mood.GRUMPY, Modifier.width(150.dp).padding(top = Space.s2))
        Text("Ti scrivono. Ci penso io.", style = Type.brush.copy(fontSize = 36.sp, lineHeight = 40.sp, color = c.ink))
        Text("Malmostosa legge le tue chat di Instagram dall'export ufficiale: ti dice chi ci mette del suo, chi ricontattare e come hai aperto le chat finite bene. Le chat restano su questo telefono; per farti scrivere le risposte da Gemini decidi tu, ogni volta.",
            style = Type.body.copy(color = c.ink2))

        Step(1, "Chi sei", "Cambia le parole e i disegni. Si cambia quando vuoi dalle impostazioni.") { ProfilePicker(vm) }
        Step(2, "Il tuo export", if (imported) "Fatto: ${loaded?.data?.chats?.size} chat private importate." else
            "Su Instagram: Impostazioni › Centro gestione account › Le tue informazioni › Scarica le tue informazioni, formato JSON o HTML. Arriva in qualche ora.") {
            LineButton(importing ?: if (imported) "Importa di nuovo" else "Scegli lo zip", enabled = importing == null) { pickZips.launch(ZIP_TYPES) }
            importError?.let { Text(it, style = Type.small.copy(color = c.pinkInk)) }
        }
        Gap(Space.s2)
        PaintButton(if (imported) "Entra" else "Entra con i dati di esempio") { vm.finishOnboarding() }
        Gap(Space.s7)
    }
}

@Composable
private fun Step(n: Int, title: String, body: String, actions: @Composable () -> Unit) {
    val c = LocalMalm.current
    Row {
        Text("$n", style = Type.paint.copy(fontSize = 30.sp, color = c.pinkInk), modifier = Modifier.width(36.dp))
        Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            Text(title, style = Type.h3.copy(color = c.ink))
            Text(body, style = Type.small.copy(color = c.ink2))
            actions()
        }
    }
}
