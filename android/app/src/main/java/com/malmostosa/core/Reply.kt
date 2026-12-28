package com.malmostosa.core

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/** "They wrote X, you answered Y, and then they did / didn't answer within 24 h." */
/** How the owner writes, measured on their own messages. Goes into the prompt. */
data class StyleProfile(
    val avgChars: Int,
    val emojiShare: Double,
    val lowercaseStart: Double,
    val questionShare: Double,
    val noFinalPeriod: Double,
    val laughter: String?,
    val topEmojis: List<String>,
) {
    fun describe(): String = buildList {
        add("Messaggi brevi, in media $avgChars caratteri.")
        if (lowercaseStart > 0.6) add("Scrivi quasi sempre tutto in minuscolo.")
        if (noFinalPeriod > 0.8) add("Non metti il punto alla fine.")
        if (emojiShare > 0.15) add("Usi spesso emoji, soprattutto ${topEmojis.take(3).joinToString(" ")}.")
        else add("Usi poche emoji.")
        laughter?.let { add("Quando ridi scrivi \"$it\".") }
    }.joinToString(" ")

    companion object {
        private val LAUGH = Regex("\\b(a?h?ah(ah)+h*|ha(ha)+|ahah\\w*|hahah\\w*)\\b", RegexOption.IGNORE_CASE)
        private val EMOJI = Regex("[\\x{1F300}-\\x{1FAFF}\\u2600-\\u27BF]")

        fun of(data: ExportData): StyleProfile {
            val mine = data.chats.flatMap { c -> c.messages.filter { it.mine && !it.text.isNullOrBlank() && !Stats.SYSTEM.containsMatchIn(it.text) }.map { it.text!! } }
            if (mine.isEmpty()) return StyleProfile(40, 0.0, 0.0, 0.0, 0.0, null, emptyList())
            val n = mine.size.toDouble()
            val emojis = mine.flatMap { t -> EMOJI.findAll(t).map { it.value }.toList() }
            val laughs = mine.mapNotNull { LAUGH.find(it)?.value?.lowercase() }.groupingBy { it }.eachCount()
            return StyleProfile(
                avgChars = mine.sumOf { it.length }.div(mine.size),
                emojiShare = mine.count { EMOJI.containsMatchIn(it) } / n,
                lowercaseStart = mine.count { it.first().isLowerCase() } / n,
                questionShare = mine.count { it.trimEnd().endsWith("?") } / n,
                noFinalPeriod = mine.count { !it.trimEnd().endsWith(".") } / n,
                laughter = laughs.maxByOrNull { it.value }?.key,
                topEmojis = emojis.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key },
            )
        }
    }
}
