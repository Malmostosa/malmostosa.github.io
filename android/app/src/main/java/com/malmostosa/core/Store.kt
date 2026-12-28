package com.malmostosa.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Keeps the merged history (every export imported, see Merge) on the phone in one compact binary file,
 * in app-private storage. Follower snapshots and the list of imports live inside it.
 */
class Store(private val dir: File) {
    private val dataFile get() = File(dir, "export.bin.gz")

    fun hasData() = dataFile.exists()

    fun save(d: ExportData) {
        dir.mkdirs()
        val tmp = File(dir, "export.bin.gz.tmp")
        DataOutputStream(GZIPOutputStream(tmp.outputStream().buffered())).use { o ->
            o.writeInt(VERSION)
            o.writeUTF(d.me ?: ""); o.writeInt(d.threadCount)
            writeStrings(o, d.meNames); writeStrings(o, d.otherThreads.toList())
            o.writeInt(d.chats.size)
            for (c in d.chats) {
                o.writeUTF(c.id); o.writeUTF(c.name); o.writeUTF(c.handle)
                o.writeInt(c.names.size)
                for (a in c.names) { o.writeUTF(a.name); o.writeUTF(a.handle); o.writeLong(a.seen) }
                o.writeInt(c.messages.size)
                for (m in c.messages) {
                    o.writeLong(m.ts)
                    val rx = m.theirRx > 0 || m.myRx > 0
                    o.writeByte((if (m.mine) 1 else 0) or (if (m.share) 2 else 0) or (if (m.text != null) 4 else 0) or
                        (if (m.story) 8 else 0) or (if (rx) 16 else 0) or (if (m.shot) 32 else 0) or (if (m.estTs) 64 else 0) or
                        (if (m.extras) 128 else 0))
                    m.text?.let { writeLong(o, it) }
                    if (rx) { o.writeShort(m.theirRx.coerceAtMost(Short.MAX_VALUE.toInt())); o.writeShort(m.myRx.coerceAtMost(Short.MAX_VALUE.toInt())) }
                    if (m.extras) {   // version 4, after the reactions: media kind, call length, shared link, reaction emoji
                        o.writeByte(m.media.ordinal or (if (m.coarse) 0x80 else 0)); o.writeInt(m.callSec); writeLong(o, m.link ?: "")
                        o.writeUTF(m.theirEmoji); o.writeUTF(m.myEmoji)
                    }
                }
            }
            o.writeInt(d.follow.size)
            for (f in d.follow) { o.writeLong(f.at); o.writeUTF(f.format); writeMap(o, f.followers); writeMap(o, f.following) }
            o.writeInt(d.imports.size)
            for (r in d.imports) {
                writeStrings(o, r.sources); o.writeLong(r.at)
                o.writeInt(r.newMessages); o.writeInt(r.newChats); o.writeInt(r.chats); o.writeInt(r.renamedChats); o.writeUTF(r.follow)
            }
            // added later, at the end so older files stay readable: when they liked my messages, per chat
            val withLikes = d.chats.filter { it.likes.isNotEmpty() }
            o.writeInt(withLikes.size)
            for (c in withLikes) { o.writeUTF(c.id); o.writeInt(c.likes.size); c.likes.forEach(o::writeLong) }
            // added after the likes, same reason: usernames seen in each chat's shares
            val withHints = d.chats.filter { it.hints.isNotEmpty() }
            o.writeInt(withHints.size)
            for (c in withHints) { o.writeUTF(c.id); o.writeInt(c.hints.size); c.hints.forEach { (u, n) -> o.writeUTF(u); o.writeInt(n) } }
            // added after the hints: my activity outside the chats (likes to stories, views, stickers, likes to posts)
            o.writeInt(d.outside.size)
            for ((k, m) in d.outside) {
                o.writeUTF(k.name); o.writeInt(m.size)
                for ((u, ts) in m) { o.writeUTF(u); o.writeInt(ts.size); ts.forEach(o::writeLong) }
            }
        }
        tmp.renameTo(dataFile)
    }

    fun load(): ExportData? {
        if (!dataFile.exists()) return null
        return DataInputStream(GZIPInputStream(dataFile.inputStream().buffered())).use { i ->
            val version = i.readInt()
            if (version !in 3..VERSION) return null
            val me = i.readUTF().ifEmpty { null }
            val threads = i.readInt()
            val meNames = readStrings(i); val others = readStrings(i).toSet()
            val chats = List(i.readInt()) {
                val id = i.readUTF(); val name = i.readUTF(); val handle = i.readUTF()
                val names = List(i.readInt()) { Alias(i.readUTF(), i.readUTF(), i.readLong()) }
                val msgs = List(i.readInt()) {
                    val ts = i.readLong()
                    val f = i.readByte().toInt()
                    val text = if (f and 4 != 0) readLong(i) else null
                    val rx = f and 16 != 0
                    val their = if (rx) i.readShort().toInt() else 0
                    val my = if (rx) i.readShort().toInt() else 0
                    val base = Msg(mine = f and 1 != 0, ts = ts, text = text, share = f and 2 != 0, story = f and 8 != 0, theirRx = their, myRx = my,
                        shot = f and 32 != 0, estTs = f and 64 != 0)
                    if (version >= 4 && f and 128 != 0) {
                        val mb = i.readByte().toInt() and 0xff
                        val media = Msg.Media.entries.getOrElse(mb and 0x7f) { Msg.Media.NONE }
                        val call = i.readInt(); val link = readLong(i).ifEmpty { null }
                        base.copy(media = media, callSec = call, link = link, theirEmoji = i.readUTF(), myEmoji = i.readUTF(), coarse = mb and 0x80 != 0)
                    } else base
                }
                Chat(id, name, handle, msgs, names)
            }
            val follow = List(i.readInt()) { val at = i.readLong(); val fmt = i.readUTF(); FollowSnap(at, readMap(i), readMap(i), fmt) }
            val imports = List(i.readInt()) {
                ImportReport(readStrings(i), i.readLong(), i.readInt(), i.readInt(), i.readInt(), i.readInt(), i.readUTF())
            }
            val likes = try {
                HashMap<String, List<Long>>().apply { repeat(i.readInt()) { val id = i.readUTF(); put(id, List(i.readInt()) { i.readLong() }) } }
            } catch (_: java.io.EOFException) { emptyMap() }   // a file written before likes were kept
            val hints = try {
                HashMap<String, Map<String, Int>>().apply {
                    repeat(i.readInt()) { val id = i.readUTF(); put(id, LinkedHashMap<String, Int>().apply { repeat(i.readInt()) { put(i.readUTF(), i.readInt()) } }) }
                }
            } catch (_: java.io.EOFException) { emptyMap() }   // written before hints were kept: the next import fills them
            val outside = try {
                HashMap<Outside.Kind, Map<String, List<Long>>>().apply {
                    repeat(i.readInt()) {
                        val k = Outside.Kind.valueOf(i.readUTF())
                        put(k, HashMap<String, List<Long>>().apply { repeat(i.readInt()) { put(i.readUTF(), List(i.readInt()) { i.readLong() }) } })
                    }
                }
            } catch (_: java.io.EOFException) { emptyMap() }   // written before: the next import fills it
            // older files still hold like notices among the messages: split them now
            val withLikes = chats.map { c -> Likes.split((likes[c.id]?.let { c.copy(likes = it) } ?: c).let { x -> hints[x.id]?.let { x.copy(hints = it) } ?: x }) }
                .filter { it.messages.isNotEmpty() }
            val snap = follow.lastOrNull()
            ExportData(me, withLikes, snap?.followers.orEmpty(), snap?.following.orEmpty(), threads, meNames, others, follow, imports, outside)
        }
    }

    fun wipe() = dir.deleteRecursively()

    /** The archive file as it is on disk, for the encrypted copy (null when nothing was imported). */
    fun rawBytes(): ByteArray? = dataFile.takeIf { it.exists() }?.readBytes()

    /** Puts back an archive from a copy; it must load, or the current one stays. */
    fun restoreBytes(bytes: ByteArray): ExportData {
        dir.mkdirs()
        val bak = File(dir, "export.bin.gz.bak")
        if (dataFile.exists()) dataFile.copyTo(bak, overwrite = true) else bak.delete()
        File(dir, "restore.tmp").apply { writeBytes(bytes); renameTo(dataFile) }
        val d = runCatching { load() }.getOrNull()
        if (d == null) {
            if (bak.exists()) bak.renameTo(dataFile) else dataFile.delete()
            throw IllegalArgumentException("La copia non contiene un archivio valido.")
        }
        bak.delete()
        return d
    }

    private fun writeStrings(o: DataOutputStream, l: List<String>) { o.writeInt(l.size); l.forEach { writeLong(o, it) } }
    private fun readStrings(i: DataInputStream): List<String> = List(i.readInt()) { readLong(i) }

    private fun writeMap(o: DataOutputStream, m: Map<String, Long?>) {
        o.writeInt(m.size)
        for ((k, v) in m) { o.writeUTF(k); o.writeLong(v ?: Long.MIN_VALUE) }
    }

    private fun readMap(i: DataInputStream): Map<String, Long?> {
        val m = LinkedHashMap<String, Long?>()
        repeat(i.readInt()) { val k = i.readUTF(); val v = i.readLong(); m[k] = if (v == Long.MIN_VALUE) null else v }
        return m
    }

    // writeUTF is limited to 64 KB; a long message can exceed it
    private fun writeLong(o: DataOutputStream, s: String) { val b = s.toByteArray(); o.writeInt(b.size); o.write(b) }
    private fun readLong(i: DataInputStream): String { val b = ByteArray(i.readInt()); i.readFully(b); return String(b) }

    // 3: merged history (names, follower snapshots, imports); older: "import again". Flag bits 32/64 (screenshot
    // messages) were added later inside version 3: older files simply never set them.
    // 4: per-message extras (media kind, call length, shared link, reaction emoji), flag bit 128; version 3 files
    // still load (without them: re-importing an export fills them in).
    companion object { const val VERSION = 4 }
}
