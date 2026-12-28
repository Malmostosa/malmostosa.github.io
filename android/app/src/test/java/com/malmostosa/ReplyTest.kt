package com.malmostosa

import com.malmostosa.core.Chat
import com.malmostosa.core.ExportData
import com.malmostosa.core.ExportParser
import com.malmostosa.core.Msg
import com.malmostosa.core.Stats
import com.malmostosa.core.Store
import com.malmostosa.core.StyleProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.time.ZoneId

class ReplyTest {
    private val zone = ZoneId.of("Europe/Rome")
    private val H = 3_600_000L

    private fun chat(id: String, vararg turns: Pair<Boolean, Long>) =
        Chat(id, id, id, turns.map { (mine, ts) -> Msg(mine, ts, if (mine) "mia $ts" else "tua $ts", false) })

    @Test fun style_and_store_roundtrip_on_fixture() {
        val data = ExportParser.Builder().apply {
            javaClass.getResourceAsStream("/fixture.zip")!!.use { ExportParser.readZip(it, ::add) }
        }.build()
        val style = StyleProfile.of(data)
        assertTrue(style.lowercaseStart > 0.5)
        assertTrue(style.describe().isNotBlank())

        val dir = Files.createTempDirectory("malm").toFile()
        val store = Store(dir)
        store.save(data)
        val back = store.load()!!
        assertEquals(data, back)
        dir.deleteRecursively()
    }
}
