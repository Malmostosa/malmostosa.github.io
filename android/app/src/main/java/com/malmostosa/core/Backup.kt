package com.malmostosa.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * A copy of everything the app keeps (the archive and the owner's choices), encrypted with a password, to move it
 * to a new phone or survive an uninstall without the exports. AES-256-GCM, key from PBKDF2-HMAC-SHA256.
 * File: "MALMBK1" | salt (16) | iv (12) | ciphertext. Without the password nobody can read it, not even the owner.
 */
object Backup {
    private val MAGIC = "MALMBK1".toByteArray()
    private const val ITERATIONS = 210_000

    class WrongPassword : Exception("Password sbagliata, o il file non è una copia di Malmostosa.")

    data class Content(val archive: ByteArray, val choices: Map<String, Set<String>>)

    private fun key(password: CharArray, salt: ByteArray) = SecretKeySpec(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password, salt, ITERATIONS, 256)).encoded, "AES")

    fun seal(c: Content, password: CharArray): ByteArray {
        val plain = ByteArrayOutputStream().also { b ->
            DataOutputStream(b).use { o ->
                o.writeInt(c.choices.size)
                for ((k, v) in c.choices) { o.writeUTF(k); o.writeInt(v.size); v.forEach { s -> val x = s.toByteArray(); o.writeInt(x.size); o.write(x) } }
                o.writeInt(c.archive.size); o.write(c.archive)
            }
        }.toByteArray()
        val rnd = SecureRandom(); val salt = ByteArray(16).also(rnd::nextBytes); val iv = ByteArray(12).also(rnd::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv)) }
        return MAGIC + salt + iv + cipher.doFinal(plain)
    }

    fun open(bytes: ByteArray, password: CharArray): Content {
        if (bytes.size < MAGIC.size + 28 || !bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw WrongPassword()
        val salt = bytes.copyOfRange(MAGIC.size, MAGIC.size + 16); val iv = bytes.copyOfRange(MAGIC.size + 16, MAGIC.size + 28)
        val plain = try {
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv)) }
                .doFinal(bytes, MAGIC.size + 28, bytes.size - MAGIC.size - 28)
        } catch (_: AEADBadTagException) { throw WrongPassword() }
        DataInputStream(ByteArrayInputStream(plain)).use { i ->
            val choices = LinkedHashMap<String, Set<String>>()
            repeat(i.readInt()) {
                val k = i.readUTF()
                choices[k] = List(i.readInt()) { ByteArray(i.readInt()).also(i::readFully).toString(Charsets.UTF_8) }.toSet()
            }
            val archive = ByteArray(i.readInt()).also(i::readFully)
            return Content(archive, choices)
        }
    }
}
