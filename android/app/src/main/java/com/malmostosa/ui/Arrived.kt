package com.malmostosa.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.malmostosa.core.Inbox
import com.malmostosa.notify.IgListener
import com.malmostosa.notify.InboxStore

/** Android's page to give this app access to notifications (straight to the app where the system allows it). */
fun openNotificationAccess(ctx: Context) {
    val direct = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(ctx, IgListener::class.java).flattenToString())
    runCatching { ctx.startActivity(direct) }.onFailure { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
}

/** Whether the app may read notifications, checked again each time the screen comes back. */
@Composable
fun notificationAccess(): Boolean {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(InboxStore.enabled(ctx)) }
    LifecycleResumeEffect(Unit) { on = InboxStore.enabled(ctx); onPauseOrDispose { } }
    return on
}

private fun ago(ts: Long, now: Long): String {
    val m = (now - ts) / 60_000
    return when { m < 1 -> "ora"; m < 60 -> "$m min fa"; m < 1440 -> "${m / 60} h fa"; else -> "${m / 1440} g fa" }
}

/**
 * Top of Rispondi: who wrote on Instagram, from the notifications. Tapping one puts their last messages in
 * "Ti ha scritto" and opens their chat when the app can tell which one it is.
 */
@Composable
fun ArrivedList(list: List<Inbox.Arrived>, chatFor: (String) -> String?, onPick: (chatId: String?, text: String) -> Unit, onClear: () -> Unit) {
    val c = LocalMalm.current
    val ctx = LocalContext.current
    val access = notificationAccess()
    if (!access) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface).padding(Space.s3), verticalAlignment = Alignment.CenterVertically) {
            Text("Leggi i DM dalle notifiche di Instagram: arrivano qui da soli, e restano sul telefono.",
                style = Type.small.copy(color = c.ink2), modifier = Modifier.weight(1f))
            HGap(Space.s2)
            LineButton("Attiva") { openNotificationAccess(ctx) }
        }
        Gap(Space.s4)
        return
    }
    if (list.isEmpty()) return
    val now = System.currentTimeMillis()
    // one row per person, the most recent first
    val senders = list.asReversed().map { it.sender }.distinct().take(5)
    Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Arrivati su Instagram", style = Type.label.copy(color = c.ink), modifier = Modifier.weight(1f))
            Text("svuota", style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2),
                modifier = Modifier.clickable(role = Role.Button, onClick = onClear).padding(Space.s1))
        }
        senders.forEach { s ->
            val run = Inbox.lastRun(list, s)
            val chatId = chatFor(s)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface)
                    .clickable(role = Role.Button) { onPick(chatId, run.joinToString("\n") { it.text }) }
                    .padding(Space.s3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(s, size = 34.dp); HGap(Space.s3)
                Column(Modifier.weight(1f)) {
                    Text(s + (if (chatId == null) " · chat non trovata" else ""), style = Type.label.copy(color = c.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(run.last().text, style = Type.small.copy(fontSize = 12.5.sp, color = c.ink2), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                HGap(Space.s2)
                Text(ago(run.last().ts, now) + (if (run.size > 1) " · ${run.size}" else ""), style = Type.tiny.copy(color = c.pinkInk))
            }
        }
    }
    Gap(Space.s5)
}
