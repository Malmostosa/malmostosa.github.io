package com.malmostosa.core

import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Preciosa / Misteriosa / Malmostosa: how much she invests in a chat. Port of verdicts.py (same numbers, checked by
 * GoldenTest): weights estimated on the owner's chats by tools/investment.py, labels by thirds of the scored chats.
 */
object Verdicts {
    private const val H = 3_600_000L
    private const val DAY = 24 * H
    private const val RECENT = 30 * DAY
    private const val HISTORY = 4 * 365 * DAY
    const val MIN_MSGS = 8
    private const val NEW_CONV = 6 * H

    private val WEIGHTS = linkedMapOf(
        "messaggi" to 0.50, "quota" to 0.25, "condivisioni" to 0.25, "chiude" to -0.25,
        "corte" to -0.15, "storie" to 0.15, "like_in_chat" to 0.15, "like_che_chiudono" to -0.10,
    )
    private val FEATURES = WEIGHTS.keys.toList()
    /** Why she (or he, per [Profile]) gets the label, and the same said to the owner about himself or herself. */
    private fun reasons(p: Profile) = mapOf(
        "messaggi" to ("scrive tanto" to "scrive poco"),
        "quota" to ("la conversazione la porta avanti ${p.lei}" to "la conversazione la porti avanti tu"),
        "condivisioni" to ("ti manda post e reel" to null),
        "chiude" to ("lascia a te l'ultima parola" to "chiude ${p.lei} le conversazioni"),
        "corte" to ("risponde con frasi vere" to "risponde a monosillabi"),
        "storie" to ("risponde alle tue storie" to null),
        "like_in_chat" to ("mette like e continua a scrivere" to null),
        "like_che_chiudono" to (null to "chiude con un like"),
    )

    // Likes: only the other person's are in the export, so never the owner's reason.
    private fun myReasons(p: Profile) = mapOf(
        "messaggi" to ("scrivi tanto" to "scrivi poco"),
        "quota" to ("la conversazione la porti avanti tu" to "la conversazione la porta avanti ${p.lei}"),
        "condivisioni" to ("${p.le} mandi post e reel" to null),
        "chiude" to ("lasci a ${p.lei} l'ultima parola" to "chiudi tu le conversazioni"),
        "corte" to ("rispondi con frasi vere" to "rispondi a monosillabi"),
        "storie" to ("rispondi alle sue storie" to null),
    )

    /** source: "recenti" (her last 30 days) or "storico" (last 4 years). her / me: 0-100, null when too few messages. */
    data class Verdict(
        val id: String, val name: String, val label: String, val source: String, val messages: Int, val last: Long,
        val her: Int?, val me: Int?, val reasons: List<String>, val before: String?,
        // red flags in her messages of the same window: shown next to the label, not in the score (see RedFlags)
        val flags: List<String> = emptyList(),
        // the owner judged with the same formula and cuts; same keys as label, said by Profile.myLabel
        val meLabel: String? = null, val meReasons: List<String> = emptyList(),
    )

    private fun log1p(x: Int) = ln(1.0 + x)
    private fun words(t: String) = t.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
    private fun text(m: Msg) = m.text?.takeIf { it.isNotEmpty() && !Stats.SYSTEM.containsMatchIn(it) }

    fun features(msgs: List<Msg>, likes: List<Long>, mine: Boolean): Map<String, Double> {
        val own = msgs.filter { it.mine == mine }
        val texts = own.mapNotNull(::text)
        val convs = ArrayList<List<Msg>>()
        var cur = ArrayList<Msg>()
        for (m in msgs) {
            if (cur.isNotEmpty() && m.ts - cur.last().ts >= NEW_CONV) { convs.add(cur); cur = ArrayList() }
            cur.add(m)
        }
        if (cur.isNotEmpty()) convs.add(cur)
        var closing = 0
        var j = 0
        for (x in likes.sorted()) {
            while (j < msgs.size && msgs[j].ts <= x) j++
            if (!(j < msgs.size && msgs[j].ts - x <= Likes.CLOSES_MS)) closing++
        }
        return mapOf(
            "messaggi" to log1p(own.size),
            "quota" to if (msgs.isNotEmpty()) own.size.toDouble() / msgs.size else 0.0,
            "condivisioni" to log1p(own.count { it.share }),
            "chiude" to if (convs.isNotEmpty()) convs.count { it.last().mine == mine }.toDouble() / convs.size else 0.0,
            "corte" to if (texts.isNotEmpty()) texts.count { words(it) <= 3 }.toDouble() / texts.size else 0.0,
            "storie" to log1p(own.count { it.story }),
            "like_in_chat" to log1p(likes.size - closing),
            "like_che_chiudono" to log1p(closing),
        )
    }

    private class Row(val c: Chat, val source: String, val messages: Int, val flags: List<String>,
                      val her: Map<String, Double>?, val me: Map<String, Double>?, val prev: Map<String, Double>?)

    fun compute(data: ExportData, ids: Set<String>, exportEndMs: Long, profile: Profile = Profile.DEFAULT): List<Verdict> {
        val REASONS = reasons(profile); val MY_REASONS = myReasons(profile)
        val rows = ids.sorted().mapNotNull { id ->
            val c = data.chats.firstOrNull { it.id == id } ?: return@mapNotNull null
            fun span(a: Long, b: Long) = c.messages.filter { it.ts in a until b } to c.likes.filter { it in a until b }
            var (rec, recL) = span(exportEndMs - RECENT, exportEndMs + 1)
            var source = "recenti"
            if (rec.size < MIN_MSGS) {
                span(exportEndMs - HISTORY, exportEndMs + 1).let { rec = it.first; recL = it.second }
                source = "storico"
            }
            val (prev, prevL) = span(exportEndMs - 2 * RECENT, exportEndMs - RECENT)
            val ok = rec.size >= MIN_MSGS
            val flags = RedFlags.of(c.copy(messages = rec), profile).map { "${RedFlags.titles(profile)[it.kind]} (${if (it.count == 1) "una volta" else "${it.count} volte"})" }
            Row(c, source, rec.size, flags,
                if (ok) features(rec, recL, false) else null,
                if (ok) features(rec, emptyList(), true) else null,
                if (ok && prev.size >= MIN_MSGS && source == "recenti") features(prev, prevL, false) else null)
        }
        val scored = rows.filter { it.her != null }
        val mean = HashMap<String, Double>(); val std = HashMap<String, Double>()
        for (f in FEATURES) {
            val vals = scored.map { it.her!![f]!! }
            val m = if (vals.isNotEmpty()) vals.sum() / vals.size else 0.0
            val v = if (vals.isNotEmpty()) vals.sumOf { (it - m) * (it - m) } / vals.size else 0.0
            mean[f] = m; std[f] = if (v > 1e-12) sqrt(v) else 1.0
        }
        fun parts(x: Map<String, Double>) = FEATURES.associateWith { f -> WEIGHTS[f]!! * (x[f]!! - mean[f]!!) / std[f]!! }
        fun score(x: Map<String, Double>) = Math.rint(parts(x).values.sum() * 1e6) / 1e6

        val herScores = scored.map { score(it.her!!) }.sorted()
        val n = herScores.size
        val loCut = if (n >= 3) herScores[n / 3] else null
        val hiCut = if (n >= 3 && n / 3 > 0) herScores[n - n / 3] else null
        fun label(s: Double) = when {
            loCut == null || hiCut == null -> "misteriosa"
            s < loCut -> "malmostosa"
            s >= hiCut -> "preciosa"
            else -> "misteriosa"
        }
        fun pct(s: Double) = if (n > 1) Math.rint(100.0 * herScores.count { it < s } / maxOf(1, n - 1)).toInt() else 50

        val out = rows.map { r ->
            val last = r.c.messages.last().ts
            if (r.her == null) Verdict(r.c.id, r.c.name, "misteriosa", r.source, r.messages, last, null, null,
                listOf("troppo pochi messaggi per giudicare"), null, r.flags)
            else {
                val s = score(r.her)
                val lab = label(s)
                val p = parts(r.her)
                val ups = FEATURES.sortedWith(compareBy({ -p[it]!! }, { it })).filter { p[it]!! > 0.05 }.mapNotNull { REASONS[it]!!.first }
                val downs = FEATURES.sortedWith(compareBy({ p[it]!! }, { it })).filter { p[it]!! < -0.05 }.mapNotNull { REASONS[it]!!.second }
                val reasons = when (lab) { "preciosa" -> ups.take(2); "malmostosa" -> downs.take(2); else -> ups.take(1) + downs.take(1) }
                val before = r.prev?.let { label(score(it)) }?.takeIf { it != lab }
                val mp = parts(r.me!!)
                val meLab = label(score(r.me))
                val myUps = FEATURES.sortedWith(compareBy({ -mp[it]!! }, { it })).filter { mp[it]!! > 0.05 }.mapNotNull { MY_REASONS[it]?.first }
                val myDowns = FEATURES.sortedWith(compareBy({ mp[it]!! }, { it })).filter { mp[it]!! < -0.05 }.mapNotNull { MY_REASONS[it]?.second }
                val myReasons = when (meLab) { "preciosa" -> myUps.take(2); "malmostosa" -> myDowns.take(2); else -> myUps.take(1) + myDowns.take(1) }
                Verdict(r.c.id, r.c.name, lab, r.source, r.messages, last, minOf(100, pct(s)), minOf(100, pct(score(r.me))), reasons, before, r.flags,
                    meLab, myReasons)
            }
        }
        val rank = mapOf("preciosa" to 0, "misteriosa" to 1, "malmostosa" to 2)
        return out.sortedWith(compareBy<Verdict>({ rank[it.label] }, { -(it.her ?: -1) }, { -it.last }, { it.id }))
    }
}
