package com.malmostosa.core

import java.time.Instant
import java.time.ZoneId

/**
 * "Da ricontattare": preciose and misteriose whose chat has gone quiet for 1 to 4 weeks, with when she usually
 * writes. Older silences are not a reminder any more (Falla innamorarla has the re-hooks that worked).
 */
object Recontact {
    private const val DAY = 24 * 3_600_000L
    const val MIN_DAYS = 7
    const val MAX_DAYS = 30
    private val DAYS = listOf("lunedì", "martedì", "mercoledì", "giovedì", "venerdì", "sabato", "domenica")
    private val SLOTS = listOf("di notte", "la mattina presto", "la mattina", "il primo pomeriggio", "il tardo pomeriggio", "la sera")

    data class Item(val verdict: Verdicts.Verdict, val days: Int, val lastMine: Boolean, val when_: String?)

    /** When she writes most: the weekday and 4-hour slot with most of her messages in the last year (10+ needed). */
    fun usualTime(chat: Chat, nowMs: Long, zone: ZoneId): String? {
        val hers = chat.messages.filter { !it.mine && it.ts >= nowMs - 365 * DAY }
        if (hers.size < 10) return null
        val zoned = hers.map { Instant.ofEpochMilli(it.ts).atZone(zone) }
        val day = zoned.groupingBy { it.dayOfWeek.value - 1 }.eachCount().maxByOrNull { it.value }!!.key
        val slot = zoned.groupingBy { it.hour / 4 }.eachCount().maxByOrNull { it.value }!!.key
        return "${DAYS[day]}, ${SLOTS[slot]}"
    }

    fun compute(data: ExportData, verdicts: List<Verdicts.Verdict>, nowMs: Long, zone: ZoneId): List<Item> {
        val rank = mapOf("preciosa" to 0, "misteriosa" to 1)
        return verdicts.filter { it.label in rank && it.her != null }.mapNotNull { v ->
            val c = data.chats.firstOrNull { it.id == v.id } ?: return@mapNotNull null
            val last = c.messages.lastOrNull() ?: return@mapNotNull null
            val days = ((nowMs - last.ts) / DAY).toInt()
            if (days !in MIN_DAYS..MAX_DAYS) return@mapNotNull null
            Item(v, days, last.mine, usualTime(c, nowMs, zone))
        }.sortedWith(compareBy({ rank[it.verdict.label] }, { it.days }))
    }
}
