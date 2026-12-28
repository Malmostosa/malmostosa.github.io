package com.malmostosa

import com.malmostosa.core.Backup
import com.malmostosa.core.Chat
import com.malmostosa.core.ExportData
import com.malmostosa.core.Msg
import com.malmostosa.core.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.file.Files

class BackupTest {
    private val data = ExportData("me", listOf(Chat("1", "Lei", "lei", listOf(
        Msg(true, 1, "ciao", false),
        Msg(false, 2, null, false, theirRx = 1, media = Msg.Media.AUDIO, theirEmoji = "❤️"),
        Msg(true, 3, null, false, callSec = 754),
        Msg(false, 4, null, true, link = "https://www.instagram.com/reel/abc/"),
    ), likes = listOf(5L), hints = mapOf("lei.x" to 2))), mapOf("lei.x" to 1L), emptyMap(), 1)

    @Test fun archive_keeps_the_extras() {
        val dir = Files.createTempDirectory("store").toFile()
        Store(dir).save(data)
        val back = Store(dir).load()!!.chats.single()
        assertEquals(data.chats.single().messages, back.messages)
        assertEquals(listOf(5L), back.likes); assertEquals(mapOf("lei.x" to 2), back.hints)
    }

    @Test fun copy_opens_only_with_its_password() {
        val dir = Files.createTempDirectory("store").toFile()
        Store(dir).save(data)
        val sealed = Backup.seal(Backup.Content(Store(dir).rawBytes()!!, mapOf("links" to setOf("1\tlei.x"))), "segreta1".toCharArray())
        assertThrows(Backup.WrongPassword::class.java) { Backup.open(sealed, "sbagliata".toCharArray()) }
        assertThrows(Backup.WrongPassword::class.java) { Backup.open(sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }, "segreta1".toCharArray()) }
        val c = Backup.open(sealed, "segreta1".toCharArray())
        assertEquals(setOf("1\tlei.x"), c.choices["links"])
        // restore into an empty phone
        val other = Files.createTempDirectory("store2").toFile()
        assertEquals(data.chats.single().messages, Store(other).restoreBytes(c.archive).chats.single().messages)
    }

    @Test fun a_broken_copy_leaves_the_current_archive() {
        val dir = Files.createTempDirectory("store").toFile()
        Store(dir).save(data)
        assertThrows(IllegalArgumentException::class.java) { Store(dir).restoreBytes(byteArrayOf(1, 2, 3)) }
        assertEquals(4, Store(dir).load()!!.chats.single().messages.size)
    }
}
