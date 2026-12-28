package com.malmostosa.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The text handed to the Gemini app when the owner asks it for a reply. It leaves the phone only on that tap,
 * after the owner has seen it. No names or usernames: "Lei" (or "Lui") and "Io". Context: the chat's last messages, how the
 * owner writes, and how the chat is going (preciosa / misteriosa / malmostosa, with the reasons).
 */
object GeminiPrompt {
    const val PACKAGE = "com.google.android.apps.bard"   // the Gemini app; without it the share sheet opens
    private const val CONTEXT = 12
    private val DAY = DateTimeFormatter.ofPattern("d MMMM", Locale.ITALIAN)

    private fun line(m: Msg, p: Profile): String? {
        val who = if (m.mine) "Io" else p.leiCap
        val t = m.text?.takeIf { it.isNotBlank() && !Stats.SYSTEM.containsMatchIn(it) }
        val what = when {
            m.story && t != null -> "(risponde a una storia) $t"
            m.story -> "[risposta a una storia]"
            m.share -> "[post o reel condiviso]"
            t == null -> "[foto, video o vocale]"
            else -> t
        }
        return "$who: ${what.replace("\n", " / ")}"
    }

    private fun goal(v: Verdicts.Verdict?, p: Profile): String = label(v, p) +
        (if (!v?.flags.isNullOrEmpty()) " Attenzione, nei suoi messaggi: ${v!!.flags.joinToString(", ")}: potrebbe vederti come ${p.i("un'amica", "un amico")}." else "")

    private fun label(v: Verdicts.Verdict?, p: Profile): String = when (v?.label) {
        "preciosa" -> "Risponde bene e ci mette del suo" + (if (v.reasons.isNotEmpty()) " (${v.reasons.joinToString(", ")})" else "") +
            ". Obiettivo: approfondire la conoscenza e, se il momento è giusto, proporre di vedersi."
        "malmostosa" -> "È piuttosto ${p.t("chiusa", "chiuso")}" + (if (v.reasons.isNotEmpty()) " (${v.reasons.joinToString(", ")})" else "") +
            ". Obiettivo: un messaggio leggero e breve, senza pressione e senza domande a raffica."
        "misteriosa" -> if (v.her == null) "Ci siamo scritti poco, non so ancora com'è. Obiettivo: incuriosir${p.la} con leggerezza."
            else "Segnali misti" + (if (v.reasons.isNotEmpty()) " (${v.reasons.joinToString(", ")})" else "") +
                ". Obiettivo: stimolar${p.la} con una domanda leggera, senza insistere."
        else -> "Obiettivo: tenere viva la conversazione con leggerezza."
    }

    /**
     * received: what she just wrote (pasted or from a screenshot); draft: the owner's own attempt, if any.
     * chat: the stored chat, for the messages before; style: how the owner writes (StyleProfile.describe()).
     */
    fun build(received: String, chat: Chat?, style: String, verdict: Verdicts.Verdict?, draft: String?, zone: ZoneId, p: Profile = Profile.DEFAULT): String {
        val got = received.trim()
        val before = chat?.messages.orEmpty().takeLast(CONTEXT)
            .let { ms -> if (got.isNotEmpty() && ms.lastOrNull()?.let { !it.mine && it.text?.trim() == got } == true) ms.dropLast(1) else ms }
            .mapNotNull { line(it, p) }
        val lastTs = chat?.messages?.lastOrNull()?.ts
        return buildString {
            appendLine("Aiutami a rispondere in una chat su Instagram con ${p.t("una ragazza", "un ragazzo")} che mi interessa. Sono ${p.i("una ragazza", "un ragazzo")}.")
            if (before.isNotEmpty()) {
                appendLine()
                append("Gli ultimi messaggi tra noi, dal più vecchio")
                if (lastTs != null) append(" (fino al ${DAY.format(Instant.ofEpochMilli(lastTs).atZone(zone))})")
                appendLine(":")
                before.forEach { appendLine(it) }
            }
            if (got.isNotEmpty()) {
                appendLine()
                appendLine("Il suo ultimo messaggio, a cui devo rispondere:")
                appendLine("\"${got.replace("\n", " / ")}\"")
            }
            appendLine()
            appendLine("Come scrivo io: $style")
            appendLine("Com'è la situazione: ${goal(verdict, p)}")
            val d = draft?.trim().orEmpty()
            if (d.isNotEmpty()) {
                appendLine()
                appendLine("Io risponderei così: \"${d.replace("\n", " / ")}\". Dimmi se va bene e come migliorarla.")
            }
            appendLine()
            append("Proponimi 3 risposte diverse, brevi e nel mio stile (come scriverei davvero in chat, non frasi da manuale), " +
                "ognuna con una riga sul perché funziona. Niente insistenza, niente formalità.")
        }
    }
}
