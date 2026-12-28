package com.malmostosa.core

/**
 * "Falla innamorarla", by steps of falling for someone, from the owner's chats of the last 3 years that developed
 * (200+ messages, or a proposal to meet, or preciosa today). Measured on his chats (first 10 messages, developed
 * against died before 20): what sets them apart is mostly what SHE does (answers soon, asks back, writes more,
 * reopens); on his side, opening from one of her stories and a longer first conversation help, interview-style
 * questions ("di dove sei", "cosa studi") go with the chats that died. So: his real lines that worked, per step,
 * plus those numbers, recomputed on the phone.
 */
object Phases {
    private const val H = 3_600_000L
    private const val DAY = 24 * H
    private const val NEW_CONV = 6 * H
    const val YEARS = 3
    private const val REHOOK_DAYS = 21

    enum class Phase {
        HOOK, FIRST_TALK, SHE_ANSWERS, REHOOK, PROPOSAL;

        fun title(p: Profile = Profile.DEFAULT) = when (this) {
            HOOK -> "L'aggancio"; FIRST_TALK -> "La prima chiacchierata"; SHE_ANSWERS -> "${p.leiCap} ricambia"
            REHOOK -> "Il riaggancio"; PROPOSAL -> "La proposta"
        }
        fun note(p: Profile = Profile.DEFAULT) = when (this) {
            HOOK -> "Come hai aperto le chat che poi sono andate avanti."
            FIRST_TALK -> "Come hai tenuto viva la prima conversazione: è lì che si decide molto."
            SHE_ANSWERS -> "Da qui in poi decide soprattutto ${p.lei}: questi sono i segnali da guardare."
            REHOOK -> "Come hai riaperto la chat dopo settimane di silenzio, e ${p.lei} è ${p.t("ripartita", "ripartito")}."
            PROPOSAL -> "Le tue proposte di vedervi che hanno avuto un sì."
        }
    }

    /** An excerpt of a chat; [key] are the indexes of my lines worth reusing (copied, or used as a draft). */
    data class Example(val chatId: String, val name: String, val ts: Long, val phase: Phase,
                       val messages: List<Msg>, val key: Set<Int>, val outcome: List<String>)

    data class Fact(val label: String, val developed: String, val died: String)

    data class Result(val examples: Map<Phase, List<Example>>, val facts: List<Fact>, val proposalAt: Int?, val developed: Int, val died: Int)

    private val INTERVIEW = Regex("\\b(di dove sei|dove abiti|cosa studi|che studi|che fai nella vita|lavori|quanti anni|di che anno|dove studi|che lavoro|che facolt)", RegexOption.IGNORE_CASE)
    // a proposal to meet (narrower than Stats.DATE, which also catches "non ci vediamo da un po'" or "whatsapp")
    private val PROPOSE = Regex("\\b(usciamo|uscire insieme|vediamoci|ci vediamo (?!da)|prendiamo (un|qualcosa)|caff[eè] insieme|aperitiv|ti va di|" +
        "organizziamo|organizzare (un|una|qualcosa)|il tuo numero|mio numero|ti lascio il (mio )?numero|beviamo|andiamo a|ci becchiamo)", RegexOption.IGNORE_CASE)
    // her answer: a yes in any form she used ("Ti prego", "Adoro", "topp allora ti scrivo"); "no" alone is not a refusal ("nono" is often a yes)
    private val YES = Regex("\\b(s[iì]+|certo|volentieri|ok+|va bene|perch[eé] no|ci sto|assolutamente|sicur[oa]|yes|adoro|ti prego|top+|vengo|ti scrivo|bella idea|mi piace|quando|dai)\\b", RegexOption.IGNORE_CASE)
    private val NO = Regex("\\b(non posso|non riesco|purtroppo|magari un'?altra volta|sono impegnat[ao]|no grazie|non mi va)\\b", RegexOption.IGNORE_CASE)

    private fun text(m: Msg) = m.text?.takeIf { it.isNotBlank() && !Stats.SYSTEM.containsMatchIn(it) }
    private fun proposal(m: Msg) = m.mine && text(m)?.let { PROPOSE.containsMatchIn(it) } == true

    /** A proposal to meet, by either side ("usciamo", "ci vediamo", "il tuo numero"). */
    internal fun proposes(m: Msg) = text(m)?.let { PROPOSE.containsMatchIn(it) } == true
    /** My proposal to meet that got a yes: her first three messages within a day hold a yes and no refusal. */
    internal fun accepted(ms: List<Msg>): Boolean = ms.indices.any { i ->
        proposal(ms[i]) && ms.drop(i + 1).filter { !it.mine && it.ts - ms[i].ts <= DAY }.take(3)
            .let { a -> a.any { text(it)?.let(YES::containsMatchIn) == true } && !NO.containsMatchIn(a.mapNotNull(::text).joinToString(" ")) }
    }

    /** years: how far back from the end of the export (null = everything). */
    fun compute(data: ExportData, ids: Set<String>, verdicts: List<Verdicts.Verdict>, exportEndMs: Long, p: Profile = Profile.DEFAULT,
                years: Int? = YEARS): Result {
        val since = years?.let { exportEndMs - it * 365L * DAY } ?: Long.MIN_VALUE
        val label = verdicts.associate { it.id to it.label }
        val ex = Phase.entries.associateWith { ArrayList<Example>() }
        data class Early(val dev: Boolean, val story: Boolean, val firstReplyMin: Double?, val herQ: Int, val interview: Int, val herShare: Double, val herReopens: Boolean)
        val early = ArrayList<Early>()
        val proposalIdx = ArrayList<Int>()

        for (c in data.chats) {
            if (c.id !in ids) continue
            val ms = c.messages
            if (ms.isEmpty() || ms[0].ts !in since until exportEndMs - 30 * DAY) continue
            val dateAt = ms.take(300).indexOfFirst { m -> text(m)?.let { Stats.DATE.containsMatchIn(it) } == true }.takeIf { it >= 0 }
            val developed = ms.size >= 200 || dateAt != null || label[c.id] == "preciosa"
            val sessions = ArrayList<List<Msg>>().also { out ->
                var cur = ArrayList<Msg>()
                for (m in ms) { if (cur.isNotEmpty() && m.ts - cur.last().ts >= NEW_CONV) { out += cur; cur = ArrayList() }; cur += m }
                if (cur.isNotEmpty()) out += cur
            }

            // the numbers: first 10 messages, same length for every chat
            if ((developed || ms.size < 20) && ms.size >= 10) {
                val f = ms.take(10)
                val firstReply = ms.firstOrNull { it.mine != ms[0].mine }?.let { (it.ts - ms[0].ts) / 60000.0 }
                early += Early(developed, ms[0].story, firstReply, f.count { !it.mine && text(it)?.contains('?') == true },
                    f.count { text(it)?.let(INTERVIEW::containsMatchIn) == true }, f.count { !it.mine } / 10.0,
                    sessions.size > 1 && !sessions[1][0].mine)
            }
            if (!developed) continue
            val why = listOfNotNull(if (dateAt != null) "si è parlato di vedersi" else null,
                if (label[c.id] == "preciosa") "oggi è ${p.label("preciosa")}" else null, "${ms.size} messaggi")

            // 1. the hook: my opening turn, her answer, and what came next
            if (ms[0].mine) {
                val turn = ms.takeWhile { it.mine }.size
                val excerpt = ms.take(minOf(ms.size, turn + 3))
                ex.getValue(Phase.HOOK) += Example(c.id, c.name, ms[0].ts, Phase.HOOK, excerpt,
                    (0 until turn).filter { text(excerpt[it]) != null || excerpt[it].story }.toSet(),
                    (if (ms[0].story) listOf("da una sua storia") else emptyList()) + why)
            }
            // 2. the first talk: the rest of the first conversation, my lines she answered (no interview questions)
            val s0 = sessions[0]
            if (s0.size >= 6) {
                val excerpt = s0.drop(2).take(8)
                val key = excerpt.indices.filter { i ->
                    val m = excerpt[i]; val t = text(m)
                    m.mine && t != null && !INTERVIEW.containsMatchIn(t) && excerpt.drop(i + 1).firstOrNull { x -> !x.mine } != null
                }.toSet()
                if (key.isNotEmpty()) ex.getValue(Phase.FIRST_TALK) += Example(c.id, c.name, s0[2].ts, Phase.FIRST_TALK, excerpt, key,
                    listOf("prima conversazione di ${s0.size} messaggi") + why)
            }
            // 4. re-hooks: my message after a long silence that started a real conversation again
            for (i in 1 until ms.size) {
                val m = ms[i]
                if (!m.mine || m.ts - ms[i - 1].ts < REHOOK_DAYS * DAY || m.ts < since || m.ts > exportEndMs - 30 * DAY) continue
                var j = i + 1
                while (j < ms.size && ms[j].ts - ms[j - 1].ts < NEW_CONV) j++
                val conv = ms.subList(i, j)
                if (conv.count { !it.mine } >= 4 && conv.size >= 10 && text(m) != null) {
                    ex.getValue(Phase.REHOOK) += Example(c.id, c.name, m.ts, Phase.REHOOK, conv.take(6), setOf(0),
                        listOf("dopo ${(m.ts - ms[i - 1].ts) / DAY} giorni di silenzio", "${conv.size} messaggi di fila"))
                    break
                }
            }
            // 5. the proposal: my first proposal to meet that got a yes
            ms.indices.firstOrNull { proposal(ms[it]) }?.let { proposalIdx += it }
            val pi = ms.indices.firstOrNull { i -> proposal(ms[i]) && ms.drop(i + 1).filter { !it.mine && it.ts - ms[i].ts <= DAY }.take(3)
                .let { a -> a.any { text(it)?.let(YES::containsMatchIn) == true } && !NO.containsMatchIn(a.mapNotNull(::text).joinToString(" ")) } }
            if (pi != null) {
                // her first three messages within a day: one yes and no refusal
                val answers = ms.drop(pi + 1).filter { !it.mine && it.ts - ms[pi].ts <= DAY }.take(3)
                val said = answers.mapNotNull(::text).joinToString(" ")
                val reply = answers.firstOrNull { text(it)?.let(YES::containsMatchIn) == true }
                if (reply != null && !NO.containsMatchIn(said)) {
                    val from = maxOf(0, pi - 2)
                    val excerpt = ms.subList(from, minOf(ms.size, ms.indexOf(reply) + 2))
                    ex.getValue(Phase.PROPOSAL) += Example(c.id, c.name, ms[pi].ts, Phase.PROPOSAL, excerpt.take(8), setOf(pi - from),
                        listOf("al messaggio n. ${pi + 1}", "ha detto sì"))
                }
            }
        }

        val dev = early.filter { it.dev }; val died = early.filter { !it.dev }
        fun pct(l: List<Early>, f: (Early) -> Boolean) = if (l.isEmpty()) "–" else "${Math.round(100.0 * l.count(f) / l.size)}%"
        fun avg(l: List<Early>, f: (Early) -> Double) = if (l.isEmpty()) "–" else "%.1f".format(l.sumOf(f) / l.size)
        fun med(l: List<Early>) = l.mapNotNull { it.firstReplyMin }.sorted().let { if (it.isEmpty()) "–" else "${Math.round(it[it.size / 2])} min" }
        val facts = listOf(
            Fact("hai aperto da una sua storia", pct(dev) { it.story }, pct(died) { it.story }),
            Fact("la sua prima risposta è arrivata dopo", med(dev), med(died)),
            Fact("le sue domande nei primi 10 messaggi", avg(dev) { it.herQ.toDouble() }, avg(died) { it.herQ.toDouble() }),
            Fact("la sua parte dei primi 10 messaggi", "${Math.round(100 * dev.sumOf { it.herShare } / maxOf(1, dev.size))}%",
                "${Math.round(100 * died.sumOf { it.herShare } / maxOf(1, died.size))}%"),
            Fact("la seconda conversazione la riapre ${p.lei}", pct(dev) { it.herReopens }, pct(died) { it.herReopens }),
            Fact("domande da colloquio (di dove sei, cosa studi…)", avg(dev) { it.interview.toDouble() }, avg(died) { it.interview.toDouble() }),
        )
        val sorted = ex.mapValues { (_, l) -> l.sortedByDescending { it.ts } }
        return Result(sorted, facts, proposalIdx.sorted().let { if (it.isEmpty()) null else it[it.size / 2] + 1 }, dev.size, died.size)
    }
}
