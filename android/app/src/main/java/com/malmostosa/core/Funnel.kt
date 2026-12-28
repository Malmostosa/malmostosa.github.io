package com.malmostosa.core

/**
 * From the chats that count (girls by the gender guess, plus the ones marked by hand) to the ones that went well.
 * Each step keeps only the chats that passed the one before, so every percentage is "of those still in".
 * Same definitions as Phases (a chat dies before 20 messages; a proposal and her yes as in "Falla innamorarla").
 */
object GirlsFunnel {
    private const val H = 3_600_000L
    private const val DAY = 24 * H
    private const val NEW_CONV = 6 * H
    const val TALKED = 20

    data class Step(val label: String, val n: Int)

    /** sinceMs: messages before it are left out (null = the whole history). */
    fun compute(data: ExportData, ids: Set<String>, sinceMs: Long?, p: Profile = Profile.DEFAULT): List<Step> {
        val counts = IntArray(6)
        for (c in data.chats) {
            if (c.id !in ids) continue
            val ms = if (sinceMs == null) c.messages else c.messages.filter { it.ts >= sinceMs }
            if (ms.isEmpty()) continue
            counts[0]++
            if (ms.none { it.mine } || ms.none { !it.mine }) continue
            counts[1]++
            if (ms.size < TALKED) continue
            counts[2]++
            // she came back on her own: a message of hers after six hours of silence
            if ((1 until ms.size).none { i -> !ms[i].mine && ms[i].ts - ms[i - 1].ts >= NEW_CONV }) continue
            counts[3]++
            if (ms.none(Phases::proposes)) continue
            counts[4]++
            // went well: my proposal got her yes, or she was the one to propose
            if (!Phases.accepted(ms) && ms.none { !it.mine && Phases.proposes(it) }) continue
            counts[5]++
        }
        val labels = listOf(
            "Chat con ${p.girls}", "${p.leiCap} ha risposto", "$TALKED+ messaggi",
            "Ti ha cercato ${p.lei}", "Proposta di vedersi", "Ha detto sì",
        )
        return labels.zip(counts.toList()) { l, n -> Step(l, n) }
    }
}

/**
 * Where the owner stands with the same formula used on her, and how far from the top: being malamente (a boy) or
 * malmostosa (a girl) is the goal here, on purpose. The levels go preciosa, misteriosa, malmostosa.
 */
object MyLevel {
    private val ORDER = listOf("preciosa", "misteriosa", "malmostosa")

    /** The overall label: the one that holds most chats; a tie stays misteriosa. */
    fun overall(mal: Int, mis: Int, pre: Int) = when {
        mal > maxOf(mis, pre) -> "malmostosa"
        pre > maxOf(mis, mal) -> "preciosa"
        else -> "misteriosa"
    }

    data class Next(val label: String?, val chats: Int, val progress: Float)

    /**
     * The next label toward malmostosa and how many chats must each drop one level to get there, the nearest first
     * (a misteriosa turns malmostosa before a preciosa turns misteriosa). progress: how far along to malmostosa, 0 to 1.
     */
    fun next(mal: Int, mis: Int, pre: Int): Next {
        val now = overall(mal, mis, pre)
        val total = maxOf(1, mal + mis + pre)
        val target = ORDER.getOrNull(ORDER.indexOf(now) + 1) ?: return Next(null, 0, 1f)
        var a = mal; var b = mis; var c = pre; var k = 0
        while (ORDER.indexOf(overall(a, b, c)) < ORDER.indexOf(target)) {
            if (target == "malmostosa" && b > 0) { b--; a++ } else if (c > 0) { c--; b++ } else if (b > 0) { b--; a++ } else break
            k++
        }
        // the share of the way to the top: a chat counts 1 when malmostosa, half when misteriosa
        return Next(target, k, ((mal + 0.5f * mis) / total).coerceIn(0f, 1f))
    }
}
