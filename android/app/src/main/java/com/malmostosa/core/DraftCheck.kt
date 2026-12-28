package com.malmostosa.core

/**
 * Notes on a draft before sending it, computed on the phone from this chat (no model): unanswered messages in a
 * row, length against hers, questions (and whether questions get answers with her), lines that close the talk.
 * Each note says what it saw; none is a verdict.
 */
object DraftCheck {
    private const val DAY = 24 * 3_600_000L
    private val CLOSING = Regex("\\b(buona ?notte|notte|a domani|ci sentiamo|devo andare|vado a dormire)\\b", RegexOption.IGNORE_CASE)

    data class Note(val text: String, val warning: Boolean)

    private fun words(t: String) = t.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
    private fun text(m: Msg) = m.text?.takeIf { it.isNotBlank() && !Stats.SYSTEM.containsMatchIn(it) }

    /** received: what she just wrote, if pasted (then the chat is not waiting on her). */
    fun check(draft: String, chat: Chat?, received: String, p: Profile = Profile.DEFAULT): List<Note> {
        val d = draft.trim()
        if (d.isEmpty()) return emptyList()
        val ms = chat?.messages.orEmpty()
        val notes = ArrayList<Note>()

        // unanswered in a row: my messages at the end of the chat with nothing of hers after
        if (received.isBlank()) {
            val unanswered = ms.takeLastWhile { it.mine }.size
            if (unanswered >= 1) notes += Note(
                "Sarebbe il ${unanswered + 1}° messaggio di fila senza una sua risposta" +
                    (if (unanswered >= 2) ": rischi di sembrare insistente." else ". Se non è passato molto, aspetta ${p.lei}."), unanswered >= 2)
        }

        // length against hers: the median of her last 30 text messages
        val herWords = ms.filter { !it.mine }.mapNotNull(::text).takeLast(30).map(::words).sorted()
        val w = words(d)
        if (herWords.size >= 5) {
            val med = herWords[herWords.size / 2]
            if (w > 15 && w > 3 * maxOf(med, 1)) notes += Note("È lunga ($w parole) rispetto ai suoi messaggi (di solito $med): accorciala.", true)
            else if (med >= 8 && w <= 2) notes += Note("${p.leiCap} di solito scrive frasi intere ($med parole), tu rispondi con $w: rischia di sembrare ${p.i("fredda", "freddo")}.", true)
        }

        // questions: too many at once, or none when with her questions get answers
        val q = d.count { it == '?' }
        if (q >= 3) notes += Note("$q domande insieme: sembra un interrogatorio, tienine una.", true)
        if (q == 0 && ms.size >= 40) {
            // with her: share of my messages answered within a day, with and without a question
            // one pass from the end: the time of her next message after each of mine
            val nextHer = LongArray(ms.size); var after = Long.MAX_VALUE
            for (i in ms.indices.reversed()) { nextHer[i] = after; if (!ms[i].mine) after = ms[i].ts }
            val answered = ms.indices.filter { ms[it].mine && text(ms[it]) != null }.map { i ->
                ('?' in text(ms[i])!!) to (nextHer[i] != Long.MAX_VALUE && nextHer[i] - ms[i].ts <= DAY)
            }
            val yes = answered.filter { it.first }; val no = answered.filter { !it.first }
            if (yes.size >= 10 && no.size >= 10) {
                val a = yes.count { it.second } * 100 / yes.size; val b = no.count { it.second } * 100 / no.size
                if (a - b >= 10) notes += Note("Con ${p.lei} le domande funzionano: risponde nel $a% dei casi contro il $b% senza.", false)
            }
        }

        if (CLOSING.containsMatchIn(d)) notes += Note("Suona come una chiusura: va bene se vuoi chiudere tu, ma lascia a ${p.lei} l'ultima parola.", false)
        if (d.lines().size > 4) notes += Note("Tante righe: in chat meglio due o tre messaggi brevi che uno lungo.", false)
        if (notes.isEmpty()) notes += Note("Niente da segnalare.", false)
        return notes
    }
}
