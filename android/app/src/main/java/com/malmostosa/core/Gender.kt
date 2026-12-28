package com.malmostosa.core

/**
 * Port of gender.py: guesses whether a 1:1 chat is with a woman or a man from Italian grammar,
 * no model. Signals: how they talk about themselves ("sono stanca") and how I address them
 * ("sei seria??"). Too few or mixed signals: fall back to the first name. Undecided: null.
 */
object Gender {
    data class Guess(val guess: String?, val source: String?, val f: Int, val m: Int)

    private const val STEMS = "stanch|stanc|pront|arrivat|uscit|tornat|andat|stat|sicur|content|mort|distrutt|cott|ubriac|svegli|" +
        "nervos|incazzat|arrabbiat|innamorat|fidanzat|malat|impegnat|occupat|rimast|partit|entrat|nat|vestit|" +
        "preparat|curios|gelos|fortunat|sfigat|scem|offes|dispiaciut|preoccupat|emozionat|agitat|rilassat|" +
        "annoiat|addormentat|pers|finit|seri|brav|bell|matt|pazz|simpatic|carin|stupend|fantastic|fig"
    private const val MOD = "(?:(?:così|cosi|molto|troppo|super|davvero|proprio|già|gia|appena|ancora|parecchio|un po')\\s+)?"
    private const val TAIL = "$MOD(?:$STEMS)(?:h?issim)?([ao])\\b"
    private val SELF = Regex("\\b(?:sono|ero|sarò|saro|sarei|son)\\s+$TAIL", RegexOption.IGNORE_CASE)
    private val YOU = Regex("\\b(?:sei|eri|sarai|saresti)\\s+$TAIL", RegexOption.IGNORE_CASE)
    // How I call them after a greeting: "ciao bella", "grazie cara". Not after "ok"/"dai": "ok bella" often means "ok, nice".
    // "bro"/"fra" are left out on purpose: on the owner's real chats they go to girls too (checked against names).
    private val VOCATIVE = Regex("\\b(?:ciao|ehi|ehy|hey|ei|buongiorno|buonanotte|notte|grazie|auguri)[\\s,!]+(bell[ao]|bellissim[ao]|car[ao]|amic[ao])\\b", RegexOption.IGNORE_CASE)

    const val MIN_SIGNALS = 1   // one clear signal with nothing against it is enough
    const val MAJORITY = 0.75
    private val MALE_A = setOf("andrea", "luca", "nicola", "mattia", "elia", "enea", "tobia", "gianluca", "battista", "zaccaria", "joshua", "ilya", "misha")
    private val FEMALE_OTHER = setOf("alice", "beatrice", "irene", "rachele", "adele", "noemi", "agnese", "matilde", "ester", "carmen", "miriam", "nicole", "chloe", "sharon", "ines", "desiree", "elisabeth", "sarah", "sara", "hannah", "deborah", "rebecca", "carly", "kelly", "emily", "ashley", "lily", "lilly", "molly", "megan", "giuls", "giuly", "giuli", "marty", "ely", "elly", "bea", "cate", "chiaretta", "jessy", "jenny", "betty", "sofy", "sophie", "zoe", "zoé", "nathalie", "natalie", "isabel", "rachel", "esther", "ruth", "eleonore", "stefanie", "melanie", "valerie", "caroline", "charlotte", "jasmine", "yasmine", "rose", "grace", "eve", "elisabet", "giusi", "titti", "vivi", "lulu", "noemie")
    private val MALE_OTHER = setOf("daniele", "gabriele", "emanuele", "michele", "samuele", "raffaele", "davide", "simone", "giuseppe", "cristian", "christian", "kevin", "manuel", "joel", "gioele", "mohamed", "ivan", "omar", "ali", "andre", "adam", "nathan", "jonathan", "william", "michael", "john", "mark", "max", "leo", "teo", "matte", "pietro", "giacomo", "thomas", "tommy", "jack", "james", "david", "daniel", "samuel", "gabriel", "luis", "louis", "carlos", "ahmed", "youssef", "amir", "karim", "hamza", "angel", "miguel", "felix", "oscar", "victor", "hector", "igor", "yuri", "vlad", "denis", "alexis", "francis", "frank", "paul", "peter", "steve", "brian", "ryan", "dylan", "justin", "patrick", "edoardo", "riccardo", "lorenzo", "filippo", "giorgio", "nicolò", "nicolo", "christopher")
    private val FIRST = Regex("[a-zàèéìòù]+")

    fun fromName(name: String?): String? {
        // stylised Unicode names (𝓖𝓲𝓾𝓵𝓲𝓪) fold to plain letters
        val first = FIRST.find(java.text.Normalizer.normalize(name.orEmpty(), java.text.Normalizer.Form.NFKC).lowercase())?.value ?: return null
        return when {
            first in MALE_A || first in MALE_OTHER -> "m"
            first in FEMALE_OTHER -> "f"
            first.length >= 3 && first.endsWith("a") -> "f"
            first.length >= 3 && first.endsWith("o") -> "m"
            else -> null
        }
    }

    fun guess(chat: Chat): Guess {
        var f = 0; var m = 0
        for (msg in chat.messages) {
            val text = msg.text ?: continue
            if (text.isEmpty()) continue
            val ends = if (msg.mine) YOU.findAll(text).map { it.groupValues[1] } + VOCATIVE.findAll(text).map { it.groupValues[1].takeLast(1) }
                else SELF.findAll(text).map { it.groupValues[1] }
            for (e in ends) if (e.lowercase() == "a") f++ else m++
        }
        val total = f + m
        if (total >= MIN_SIGNALS && maxOf(f, m).toDouble() / total >= MAJORITY) return Guess(if (f > m) "f" else "m", "messaggi", f, m)
        val g = fromName(chat.name) ?: fromName(chat.handle)
        return Guess(g, if (g != null) "nome" else null, f, m)
    }
}
