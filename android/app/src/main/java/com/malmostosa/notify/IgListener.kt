package com.malmostosa.notify

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.malmostosa.core.Inbox
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/**
 * Reads Instagram's DM notifications (sender and preview) and keeps them on the phone, nothing else: the app has no
 * internet permission. Groups and the owner's own replies are skipped. The log has the shape of each notification
 * (channel, style, sizes), never names or text.
 */
class IgListener : NotificationListenerService() {
    // the DMs already in the notification shade when access is turned on (or the service restarts)
    override fun onListenerConnected() {
        runCatching { activeNotifications }.getOrNull()?.forEach(::onNotificationPosted)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in PACKAGES) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val ex = n.extras
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        Log.d(TAG, "channel=${n.channelId} category=${n.category} style=${style != null} group=${style?.isGroupConversation} " +
            "messages=${style?.messages?.size} title=${title?.length} text=${text?.length}")
        val dm = style != null || n.category == Notification.CATEGORY_MESSAGE || n.channelId?.contains("direct", ignoreCase = true) == true
        if (!dm || style?.isGroupConversation == true) return
        val arrived = if (style != null && style.messages.isNotEmpty()) style.messages.mapNotNull { m ->
            val who = m.person?.name?.toString() ?: return@mapNotNull null   // no person: a reply of the owner
            val t = m.text?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Inbox.Arrived(if (m.timestamp > 0) m.timestamp else sbn.postTime, who, t)
        } else {
            val who = title?.takeIf { it.isNotBlank() } ?: return
            val t = text?.removePrefix("$who: ")?.takeIf { it.isNotBlank() } ?: return
            listOf(Inbox.Arrived(sbn.postTime, who, t))
        }
        InboxStore.add(applicationContext, arrived)
    }

    companion object {
        private const val TAG = "IgListener"
        val PACKAGES = setOf("com.instagram.android", "com.instagram.lite")
    }
}

/** The DMs from notifications, shared by the listener and the screens (same process), saved in a small file. */
object InboxStore {
    val list = MutableStateFlow<List<Inbox.Arrived>>(emptyList())
    private var loaded = false
    private fun file(ctx: Context) = File(ctx.filesDir, "inbox.tsv")

    @Synchronized fun load(ctx: Context) {
        if (loaded) return
        list.value = runCatching { Inbox.decode(file(ctx).readText()) }.getOrDefault(emptyList())
        loaded = true
    }

    @Synchronized fun add(ctx: Context, new: List<Inbox.Arrived>) {
        load(ctx)
        val merged = Inbox.merge(list.value, new, System.currentTimeMillis())
        if (merged == list.value) return
        list.value = merged
        file(ctx).writeText(Inbox.encode(merged))
    }

    @Synchronized fun clear(ctx: Context) {
        list.value = emptyList(); loaded = true
        file(ctx).delete()
    }

    fun enabled(ctx: Context) = ctx.packageName in NotificationManagerCompat.getEnabledListenerPackages(ctx)
}
