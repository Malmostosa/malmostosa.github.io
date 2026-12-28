package com.malmostosa.core

/**
 * Red flags in her messages: she calls you bro / zio / fra, she says she has a boyfriend, she keeps you at a distance.
 * Only her messages, only when the word is addressed to you ("grazie bro", "si zio"), not "mio zio" or "fra poco".
 * On the owner's export "bro" and "fra" show up more in the chats that went well (13 of 16 led to a meeting), so
 * they are shown, not scored: the context says whether it's friendzone or confidence.
 */
object RedFlags {
    data class Flag(val id: String, val name: String, val kind: String, val count: Int, val last: Long, val example: String)

    const val BRO = "bro"; const val TAKEN = "fidanzata"; const val DISTANCE = "distanza"
    fun titles(p: Profile = Profile.DEFAULT) = mapOf(
        BRO to (if (p.me == Sex.F) "ti chiama bro, fra o sorella" else "ti chiama bro, zio o fra"),
        TAKEN to "parla ${p.t("del suo ragazzo", "della sua ragazza")}",
        DISTANCE to "ti tiene a distanza",
    )

    // to a girl a boy also says "sorella" / "sis"; between two boys or two girls these words are just how friends
    // talk, so the bro flag is off when [Profile.me] and [Profile.them] are the same
    private const val W = "(bro|brò|brother|zio|zi|fra|frà|frate|fratè|fratello|socio|compà|amico mio|amica mia|bestie|sorella|sorè|sore|sis|sister)"
    private const val END = "\\s*[!?.❤♥😂🤣\\uFE0F]*\\s*$"
    private val VOC = listOf(
        // at the start: "Bro non so", not "fra poco" / "fra me e te"
        "^\\s*$W\\b(?!\\s+(poco|di|il|la|le|i|gli|un|una|me|te|noi|loro|questi|queste|quell))",
        // at the end, not "mio zio" / "da mio fratello"
        "(?<!\\bmio )(?<!\\btuo )(?<!\\bsuo )(?<!\\bil )(?<!\\blo )(?<!\\bda )(?<!\\bdi )\\b$W$END",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }
    // partner words of both sexes: in a same-sex chat "la mia ragazza" is her girlfriend
    private val KINDS = listOf(
        BRO to VOC,
        TAKEN to listOf(Regex("\\b(il mio ragazzo|mio moroso|il mio fidanzato|la mia ragazza|mia morosa|la mia fidanzata|sono fidanzat[ao]|ho il ragazzo|ho la ragazza|sto con (un|il) ragazzo|sto con (una|la) ragazza)\\b", RegexOption.IGNORE_CASE)),
        DISTANCE to listOf(Regex("\\b(solo amici|ti vedo come (un |un'|una )amic[ao]|sei come un fratello|sei come una sorella|sei un (caro |buon )?amico|sei una (cara |buona )?amica|non (sono|mi sento) pront[ao]|non cerco (niente|nessuno|una relazione)|non voglio impegni|non è il momento)\\b", RegexOption.IGNORE_CASE)),
    )

    fun of(c: Chat, p: Profile = Profile.DEFAULT): List<Flag> = KINDS.filter { (kind, _) -> kind != BRO || p.me != p.them }.mapNotNull { (kind, rxs) ->
        val hits = c.messages.filter { m ->
            val t = m.text
            !m.mine && !t.isNullOrEmpty() && !Stats.SYSTEM.containsMatchIn(t) && rxs.any { it.containsMatchIn(t) }
        }
        hits.lastOrNull()?.let { Flag(c.id, c.name, kind, hits.size, it.ts, it.text!!.take(90)) }
    }

    /** Most recent first. */
    fun all(data: ExportData, p: Profile = Profile.DEFAULT): List<Flag> = data.chats.flatMap { of(it, p) }.sortedWith(compareBy<Flag>({ -it.last }, { it.id }, { it.kind }))
}
