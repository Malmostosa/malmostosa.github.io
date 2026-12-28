package com.malmostosa

import com.malmostosa.core.Store
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Optional, never committed: the archive pulled from the phone (PHONE_STORE = its folder) still loads. */
class PhoneStoreCheck {
    @Test fun phone_archive_loads() {
        val dir = System.getenv("PHONE_STORE"); assumeTrue(dir != null)
        val d = Store(File(dir!!)).load() ?: error("non si legge")
        println("chat ${d.chats.size}, messaggi ${d.chats.sumOf { it.messages.size }}, like-orari ${d.chats.sumOf { it.likes.size }}, import ${d.imports.size}")
        val all = d.chats.flatMap { it.messages }
        println("indizi nomi utente: ${d.chats.count { it.hints.isNotEmpty() }} chat | attività fuori chat: " + d.outside.mapValues { it.value.values.sumOf { l -> l.size } } +
            " | media: " + all.groupingBy { it.media }.eachCount() + " | messaggi al minuto (HTML): ${all.count { it.coarse }} | ultimo messaggio: " +
            java.time.Instant.ofEpochMilli(all.maxOf { it.ts }))
        println("follower: ${d.followers.size}, seguiti: ${d.following.size}, foto follower: ${d.follow.size} | import: " + d.imports.joinToString { "${it.sources.size} zip +${it.newMessages} msg ${it.follow}" })
        println("collegate in automatico: ${com.malmostosa.core.Links.automatic(d, d.chats.map { it.id }).size}")
    }
}
