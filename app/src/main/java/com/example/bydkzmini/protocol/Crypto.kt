package com.example.bydkzmini.protocol

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Bydkz-Linux/src/byd/crypto.js 的 Kotlin 移植。 */
object Crypto {
    fun md5Hex(value: String): String = digest("MD5", value.toByteArray(Charsets.UTF_8)).uppercase()

    fun sha256Hex(value: String): String = digest("SHA-256", value.toByteArray(Charsets.UTF_8))

    fun pwdLoginKey(password: String): String = md5Hex(md5Hex(password))

    fun sha1Mixed(value: String): String {
        val bytes = digestBytes("SHA-1", value.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder()
        for (i in bytes.indices) {
            val b = bytes[i].toInt() and 0xFF
            val hex = "%02x".format(b)
            if (i % 2 == 0) sb.append(hex.uppercase()) else sb.append(hex)
        }
        val mixed = sb.toString()
        val out = StringBuilder()
        for (i in mixed.indices) {
            if (mixed[i] == '0' && i % 2 == 0) continue
            out.append(mixed[i])
        }
        return out.toString()
    }

    fun buildSignString(fields: Map<String, Any?>, password: String): String {
        val sorted = fields.entries.sortedBy { it.key }
        return sorted.joinToString("&") { "${it.key}=${it.value}" } + "&password=$password"
    }

    fun randomHex16(): String {
        val buf = ByteArray(16)
        SecureRandom().nextBytes(buf)
        return buf.joinToString("") { "%02x".format(it.toInt() and 0xFF) }.uppercase()
    }

    fun aesEncryptHex(plainUtf8: String, keyHex: String): String {
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        val key = SecretKeySpec(hex(keyHex), "AES")
        cipher.init(Cipher.ENCRYPT_MODE, key, IvParameterSpec(ByteArray(16)))
        val padded = pkcs7(plainUtf8.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(padded).joinToString("") { "%02x".format(it.toInt() and 0xFF) }.uppercase()
    }

    fun aesDecryptUtf8(cipherHex: String, keyHex: String): String {
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        val key = SecretKeySpec(hex(keyHex), "AES")
        cipher.init(Cipher.DECRYPT_MODE, key, IvParameterSpec(ByteArray(16)))
        val plain = cipher.doFinal(hex(cipherHex))
        return String(stripPkcs7(plain), Charsets.UTF_8)
    }

    private fun pkcs7(data: ByteArray): ByteArray {
        val pad = 16 - data.size % 16
        return data + ByteArray(pad) { pad.toByte() }
    }

    private fun stripPkcs7(data: ByteArray): ByteArray {
        if (data.isEmpty()) return data
        val pad = data.last().toInt() and 0xFF
        if (pad < 1 || pad > 16 || pad > data.size) return data
        for (i in data.size - pad until data.size) if ((data[i].toInt() and 0xFF) != pad) return data
        return data.copyOf(data.size - pad)
    }

    private fun hex(s: String): ByteArray =
        s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun digest(alg: String, data: ByteArray): String =
        digestBytes(alg, data).joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    private fun digestBytes(alg: String, data: ByteArray): ByteArray =
        MessageDigest.getInstance(alg).digest(data)
}
