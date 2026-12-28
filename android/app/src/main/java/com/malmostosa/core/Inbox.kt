package com.malmostosa.core

/**
 * DMs read from Instagram's notifications, kept on the phone to answer quickly in Rispondi.
 * A notification shows a preview only (long texts cut, "ti ha inviato un reel" for media), so these never go
 * into the chat history: the export stays the full source.
 */
object Inbox {
    data class Arrived(val ts: Long, val sender: String, val text: String)

    const val KEEP_MS = 14 * 24 * 3_600_000L
    const val MAX = 300

    /** Adds the new ones (same sender, text and minute = the same message shown again), drops the old. */
    fun merge(old: List<Arrived>, new: List<Arrived>, nowMs: Long): List<Arrived> {
        fun key(a: Arrived) = Triple(a.sender, a.text, a.ts / 60_000)
        val seen = old.map(::key).toHashSet()
        return (old + new.filter { seen.add(key(it)) })
            .filter { nowMs - it.ts <= KEEP_MS }
            .sortedBy { it.ts }
            .takeLast(MAX)
    }

    /** The chat this sender is: the username Instagram shows, or the name, against the stored chats. */
    fun match(data: ExportData, links: Map<String, String>, sender: String): String? {
        val s = norm(sender)
        if (s.isEmpty()) return null
        data.chats.firstOrNull { norm(it.handle) == s || links[it.id]?.let(::norm) == s }?.let { return it.id }
        return data.chats.filter { norm(it.name) == s }.singleOrNull()?.id   // a name shared by two chats: don't guess
    }

    private fun norm(x: String) = java.text.Normalizer.normalize(x, java.text.Normalizer.Form.NFKC).trim().removePrefix("@").lowercase()

    /** The last messages from one sender in a row (what to answer), oldest first. */
    fun lastRun(list: List<Arrived>, sender: String): List<Arrived> {
        val mine = list.filter { it.sender == sender }
        val last = mine.lastOrNull() ?: return emptyList()
        return mine.takeLastWhile { last.ts - it.ts <= 30 * 60_000L }   // a burst: within half an hour of the last
    }

    // one line per message: ts, sender, text (tabs and newlines escaped)
    fun encode(list: List<Arrived>): String = list.joinToString("\n") { "${it.ts}\t${esc(it.sender)}\t${esc(it.text)}" }

    fun decode(s: String): List<Arrived> = s.lineSequence().mapNotNull { line ->
        val p = line.split('\t')
        if (p.size != 3) null else p[0].toLongOrNull()?.let { Arrived(it, unesc(p[1]), unesc(p[2])) }
    }.toList()

    private fun esc(x: String) = x.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
    private fun unesc(x: String) = buildString {
        var i = 0
        while (i < x.length) {
            val ch = x[i]
            if (ch == '\\' && i + 1 < x.length) {
                append(when (x[i + 1]) { 't' -> '\t'; 'n' -> '\n'; else -> x[i + 1] }); i += 2
            } else { append(ch); i++ }
        }
    }
}
