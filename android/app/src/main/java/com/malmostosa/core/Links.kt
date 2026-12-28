package com.malmostosa.core

import java.text.Normalizer

/**
 * Which Instagram account a chat is. The export does not say: a chat folder is named after the display name
 * ("ليلى سمير" -> "laylasamir"), while follower lists hold usernames. So a link is
 *  - automatic only when the chat's name matches exactly one account among followers and following;
 *  - taken from a screenshot (its header shows the username);
 *  - or chosen by hand, which always wins.
 * With the links, the chances lost and the ones dropped: preciose who no longer follow you ("sfuggenti"), and the
 * ones who still follow you while you stopped ("trattate malamente").
 */
object Links {
    /** Lowercase ASCII letters and digits: stylised letters and accents folded, everything else dropped. */
    fun norm(s: String): String = Normalizer.normalize(Normalizer.normalize(s, Normalizer.Form.NFKC), Normalizer.Form.NFKD)
        .lowercase().replace(Regex("[^a-z0-9]"), "")

    fun accounts(d: ExportData): Set<String> = d.followers.keys + d.following.keys

    /**
     * chat id -> username. First from the chat's shares (a story of hers I replied to, a post of hers she sent): a
     * username seen in 3 or more chats is mine (they reply to my stories everywhere) and is skipped. Then the name,
     * only where it matches exactly one account and that account no other chat.
     */
    fun automatic(d: ExportData, ids: Collection<String>): Map<String, String> {
        // my own usernames: in stories they replied to ("~user") in 3 or more chats (a single one is a story of
        // someone else she forwarded); and any of hers seen in 3 or more chats
        val mine = d.chats.flatMap { c -> c.hints.keys.filter { it.startsWith("~") }.map { it.drop(1) } }
            .groupingBy { it }.eachCount().filterValues { it >= 3 }.keys
        val spread = d.chats.flatMap { c -> c.hints.keys.filter { !it.startsWith("~") } }.groupingBy { it }.eachCount()
        val fromShares = ids.mapNotNull { id ->
            val c = d.chats.firstOrNull { it.id == id } ?: return@mapNotNull null
            c.hints.filterKeys { !it.startsWith("~") && it !in mine && (spread[it] ?: 0) < 3 }
                .entries.sortedWith(compareBy({ -it.value }, { it.key })).firstOrNull()?.let { id to it.key }
        }.toMap()
        return byName(d, ids.filter { it !in fromShares }).filterValues { it !in fromShares.values } + fromShares
    }

    private fun byName(d: ExportData, ids: Collection<String>): Map<String, String> {
        val byNorm = accounts(d).groupBy(::norm)
        val hits = ids.mapNotNull { id ->
            val c = d.chats.firstOrNull { it.id == id } ?: return@mapNotNull null
            val keys = setOf(norm(c.handle), norm(c.name)).filter { it.length >= 3 }
            val found = keys.flatMap { byNorm[it].orEmpty() }.distinct()
            found.singleOrNull()?.let { id to it }
        }
        val taken = hits.groupingBy { it.second }.eachCount()
        return hits.filter { taken[it.second] == 1 }.toMap()
    }

    /** Most likely accounts for a chat, best first: exact name, then usernames containing the name, by similarity. */
    fun candidates(d: ExportData, chat: Chat, limit: Int = 6): List<String> {
        val keys = setOf(norm(chat.handle), norm(chat.name)).filter { it.length >= 3 }
        if (keys.isEmpty()) return emptyList()
        return accounts(d).mapNotNull { u ->
            val nu = norm(u)
            val s = keys.maxOf { k -> if (nu == k) 2.0 else if (k.length >= 4 && nu.contains(k)) 1.0 + Shot.similarity(k, nu) / 2 else Shot.similarity(k, nu) }
            if (s >= 0.6) u to s else null
        }.sortedWith(compareBy({ -it.second }, { it.first })).take(limit).map { it.first }
    }

    /** The username read on a screenshot, matched to a known account when OCR got a letter wrong. */
    fun fromScreenshot(d: ExportData, handle: String): String {
        val all = accounts(d)
        if (handle in all) return handle
        return all.maxByOrNull { Shot.similarity(it, handle) }?.takeIf { Shot.similarity(it, handle) >= 0.85 } ?: handle
    }

    data class Chance(val verdict: Verdicts.Verdict, val username: String, val since: Long?)

    /** Preciose who don't follow you any more (since: the first snapshot without them, after one with them). */
    fun lost(d: ExportData, verdicts: List<Verdicts.Verdict>, links: Map<String, String>): List<Chance> =
        chances(d, verdicts, links, { it.followers }) { u -> u !in d.followers }

    /** Preciose who still follow you, while you don't follow them (since: when you stopped, if a snapshot shows it). */
    fun dropped(d: ExportData, verdicts: List<Verdicts.Verdict>, links: Map<String, String>): List<Chance> =
        chances(d, verdicts, links, { it.following }) { u -> u in d.followers && u !in d.following }

    private fun chances(d: ExportData, verdicts: List<Verdicts.Verdict>, links: Map<String, String>,
                        side: (FollowSnap) -> Map<String, Long?>, test: (String) -> Boolean): List<Chance> {
        if (d.followers.isEmpty() && d.following.isEmpty()) return emptyList()
        return verdicts.filter { it.label == "preciosa" }.mapNotNull { v ->
            val u = links[v.id] ?: return@mapNotNull null
            if (!test(u)) return@mapNotNull null
            val snaps = d.follow
            val lastWith = snaps.indexOfLast { u in side(it) }
            val since = if (lastWith >= 0 && lastWith + 1 < snaps.size) snaps[lastWith + 1].at else null
            Chance(v, u, since)
        }
    }
}
