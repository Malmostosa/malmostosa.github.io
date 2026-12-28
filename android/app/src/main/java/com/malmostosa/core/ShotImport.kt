package com.malmostosa.core

import java.time.LocalDate
import java.time.ZoneId

/**
 * Turns shared screenshots of one chat into messages for the stored history:
 *  1. each normal screenshot takes its times from a swiped one of the same spot (Shot.sameSpot);
 *  2. consecutive screenshots overlap: the repeated part is kept once, in either scrolling direction;
 *  3. the last message already stored marks where the new ones start;
 *  4. new messages get exact times where the screenshot showed them, estimated ones (marked) elsewhere.
 */
object ShotImport {
    data class Item(val msg: Shot.Message, val isNew: Boolean)

    data class Plan(
        val chat: Chat?, val handle: String?, val name: String?, val items: List<Item>,
        val screenshots: Int, val withTimes: Int,
    ) {
        val newCount get() = items.count { it.isNew }
    }

    private fun same(a: Shot.Message, b: Shot.Message) =
        a.mine == b.mine && a.kind == b.kind && (a.kind != Shot.Kind.TEXT || Shot.similarity(Shot.plain(a.text), Shot.plain(b.text)) >= 0.85)

    /** Longest k such that the last k of [a] equal the first k of [b]. */
    private fun overlap(a: List<Shot.Message>, b: List<Shot.Message>): Int {
        for (k in minOf(a.size, b.size) downTo 1) {
            if ((0 until k).all { same(a[a.size - k + it], b[it]) }) return k
        }
        return 0
    }

    /** One message list from several screenshots of the same chat. */
    fun combine(pages: List<Shot.Page>): List<Shot.Message> {
        val swiped = pages.filter { it.swiped }
        var seq = emptyList<Shot.Message>()
        for (p in pages.filter { !it.swiped }) {
            val page = swiped.firstOrNull { Shot.sameSpot(p, it) }?.let { Shot.withTimes(p, it) } ?: p
            val m = page.messages
            seq = when {
                seq.isEmpty() -> m
                overlap(seq, m) > 0 -> seq + m.drop(overlap(seq, m))
                overlap(m, seq) > 0 -> m + seq.drop(overlap(m, seq))   // shared while scrolling up
                else -> seq + m
            }
        }
        // a day stated above carries down to the messages below it
        var day: LocalDate? = null
        return seq.map { m -> if (m.day != null) { day = m.day; m } else m.copy(day = day) }
    }

    private fun matches(m: Shot.Message, e: Msg) = m.mine == e.mine && when (m.kind) {
        Shot.Kind.TEXT -> e.text != null && Shot.similarity(Shot.plain(m.text), Shot.plain(e.text)) >= 0.85
        Shot.Kind.SHARE -> e.share
        else -> e.text == null && !e.share
    }

    fun plan(pages: List<Shot.Page>, chats: List<Chat>, chatOverride: Chat? = null): Plan {
        val seq = combine(pages)
        val head = pages.firstOrNull { !it.swiped && it.handle != null } ?: pages.firstOrNull()
        val chat = chatOverride ?: Shot.findChat(seq, head?.name, chats)
        val existing = chat?.messages.orEmpty().takeLast(600)
        // anchor: the last screenshot message (with text) found among the stored ones
        var anchorSeq = -1; var anchorExisting = -1
        for (j in seq.indices.reversed()) {
            if (seq[j].kind != Shot.Kind.TEXT || Shot.plain(seq[j].text).length < 2) continue
            val e = existing.indices.reversed().firstOrNull { matches(seq[j], existing[it]) } ?: continue
            anchorSeq = j; anchorExisting = e; break
        }
        val later = if (anchorExisting >= 0) existing.drop(anchorExisting + 1) else emptyList()
        val items = seq.mapIndexed { j, m ->
            Item(m, isNew = j > anchorSeq && later.none { matches(m, it) })
        }
        return Plan(chat, head?.handle, head?.name, items, pages.count { !it.swiped },
            pages.count { p -> !p.swiped && pages.any { Shot.sameSpot(p, it) } })
    }

    /** Messages ready for the store: exact times where known, estimated ones in between, never going back in time. */
    fun toMessages(plan: Plan, zone: ZoneId, nowMs: Long): List<Msg> {
        val fresh = plan.items.filter { it.isNew }.map { it.msg }
        if (fresh.isEmpty()) return emptyList()
        fun exact(m: Shot.Message) = if (m.day != null && m.time != null) m.day.atTime(m.time).atZone(zone).toInstant().toEpochMilli() else null
        val start = plan.chat?.messages?.lastOrNull()?.ts ?: (nowMs - fresh.size * 60_000L)
        var prev = start
        return fresh.mapIndexed { i, m ->
            var ts = exact(m)
            val est = ts == null
            if (ts == null && m.time != null) {
                // time without a day: the day of the previous message, or the next one if that goes back in time
                val d = java.time.Instant.ofEpochMilli(prev).atZone(zone).toLocalDate()
                ts = d.atTime(m.time).atZone(zone).toInstant().toEpochMilli().let { if (it < prev) it + 86_400_000L else it }
            }
            if (ts == null) {
                // nothing shown: just after the previous one, but before the next exact time if there is one
                val next = fresh.drop(i + 1).firstNotNullOfOrNull { exact(it) }
                ts = if (next != null && next > prev) prev + minOf(60_000L, (next - prev) / (fresh.size + 1)) else prev + 60_000L
            }
            ts = maxOf(ts, prev + 1)
            prev = ts
            Msg(
                mine = m.mine, ts = ts, text = if (m.kind == Shot.Kind.TEXT) m.text else null,
                share = m.kind == Shot.Kind.SHARE, story = m.story,
                theirRx = if (m.mine && m.reacted) 1 else 0, myRx = if (!m.mine && m.reacted) 1 else 0,
                shot = true, estTs = est,
            )
        }
    }

    /** The history with the plan's new messages added (to its chat, or to a new chat for an unknown one). */
    fun apply(data: ExportData, plan: Plan, zone: ZoneId, nowMs: Long): ExportData {
        val msgs = toMessages(plan, zone, nowMs)
        if (msgs.isEmpty()) return data
        val chat = plan.chat
        val updated = if (chat != null) chat.copy(messages = (chat.messages + msgs).sortedBy { it.ts })
            else Chat("shot:" + (plan.handle ?: nowMs.toString()), plan.name ?: plan.handle ?: "?", plan.handle ?: "", msgs)
        val chats = data.chats.filter { it.id != updated.id } + updated
        return data.copy(chats = chats.sortedWith(compareBy<Chat>({ -it.messages.size }, { it.id })),
            threadCount = if (chat == null) data.threadCount + 1 else data.threadCount)
    }
}
