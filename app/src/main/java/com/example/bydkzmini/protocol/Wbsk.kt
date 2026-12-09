package com.example.bydkzmini.protocol

import android.util.Base64
import kotlin.experimental.and

/** Bydkz-Linux/src/byd/wbsk.js 的 Kotlin 移植：WBSK 白盒 AES 两层信封。 */
object Wbsk {
    private const val OUTER_ENCRYPT_KEY = "4dca015d9f0488cdea45e890de3b9c4d16c9f82e1082e295c8312d34da7214b805bdec33d8473ab04c84a51eebee4fd5efee21ed403a159a083dbb2854c92719d8f24dd3002ce675c4b930fd5f410ebe56d9594532f9c109b7f2dc58eebd83a83cc948fd3dc0b696add8b06d19efa7c8c04d17f60d144d943e21ef4add5af566ef14241de9c3bb03cf9b9d3c5d042caa1fcdf222e02ba7cf577cc70375d0b4e7e3340278e56ddee1a180451b3a04f25fe34f0d1f05ec426b0de801e7d7382ecf2c3ab7be923c2d5ff0c33eaa4c45c71b258045f68bd7ad0f594ff86785611f67f30da78dfa9b427f04d625a2c61e2db62e1fe7d4"
    private const val OUTER_DECRYPT_KEY = "72ca0163b22e2973656a67ac1ae1490a61133824a0cd235bcfcd6032dba79d3ca51b1c4d1b03068566ff084645dcc9e6e8a28b39c71e72dec3fe4074109a84f5564d3f43f4854fb634bf633dabe218a5b73470dff70b07161b76c74d92bffa15bcb7fa4fc448a0fe83b62c9dd97f36d1d1d7613028041bb1dd328397bbf8c8bf6f81321f5e2d4982761a375bded52a1de198169839fabad771bc677b57f806c1ca385f43627e9a5081c43d7c9d9fa86e7e78cc0a8050a2420a76c842abbe93eb38f2487bdf93087cd24097a16539da2f86feb693432daf8f0618cbf97ffea3a762b7b91050f8634a8d3ceb25ea7d2b3264a77337"
    private const val INNER_ENCRYPT_KEY = "9fca018f72712b15e23c275ea5e06a92d8b98404cf0bf960955596ff47dd2adf8f9e0c3ca1363e8be88cb6fced211933e5c3484c20c7bc3ae1eb8541027fef4a20b2f302d93582f7f4349fef05c16d389956ae9f2a7aea278fd5232229e38caca017ffbaf5138d2cadbca917b4694fb2882a64809c095387b7353608ca3a17913e5863770465986995c684ea7db01e0c35c69fd169a8e14ec5123beb5b8dad6e1c5198f34ed1c44d5f9b15035673df5953e5e42351f58052c1483fa4cf93c646a396081355a46d5a7e0ce30d54049802829cd78c1a77c7db8f74acb244b73c5147f161ee25bd702112cec97c339a6b3314527d12"
    private const val INNER_DECRYPT_KEY = "71ca0160b689febe1c11e07bc8f8cec81decf71b6c3e0be299a35211888c2fb177958e57a6e971d0a874ecb50991786faf3a34b178f13a668bd14b81a82d3f799f6f0c8bd002406c8b6fdd54b3bb30c0c7d27c906dba87decde28717a0874abacf41755646b4a2c06854615ab00ae53136cbea3302b047659e7a42f792a7369fc130d8ffdc114a7a2cf2fa669b9b337905ff58fe3cc40b9b1edf37ebe50d36b3416abbd32837895b8ea1f22b9eab35efd791d9153208630297b8b953a9ca33265854c33959979b9eb1d049326986851170f4b51d151f43a30c6298a8c03503477336b2000c49746181ca30eabded6d3088b7f615"
    private const val OUTER_ENCRYPT_IV = "91339992399838993130933138923692"
    private const val OUTER_DECRYPT_IV = "54cc5558c551c155c4c05cc4c158ca58"
    private const val INNER_ENCRYPT_IV = "a8bb9ab895ba95363a81b1949da68184"

    private fun byteTable(b64: String): IntArray {
        val buf = Base64.decode(b64, Base64.DEFAULT)
        require(buf.size == 256)
        return IntArray(256) { buf[it].toInt() and 0xFF }
    }

    private fun u32Table(b64: String): IntArray {
        val buf = Base64.decode(b64, Base64.DEFAULT)
        require(buf.size == 1024)
        return IntArray(256) { i ->
            (buf[i * 4].toInt() and 0xFF) or
                ((buf[i * 4 + 1].toInt() and 0xFF) shl 8) or
                ((buf[i * 4 + 2].toInt() and 0xFF) shl 16) or
                ((buf[i * 4 + 3].toInt() and 0xFF) shl 24)
        }
    }

    private val ENC_INIT_XOR = byteTable(WbskTables.encInitXor)
    private val ENC_ROUND_XOR = byteTable(WbskTables.encRoundXor)
    private val ENC_SBOX = byteTable(WbskTables.encSbox)
    private val ENC_FINAL_XOR = byteTable(WbskTables.encFinalXor)
    private val ENC_TE0 = u32Table(WbskTables.encTe0)
    private val ENC_TE1 = u32Table(WbskTables.encTe1)
    private val ENC_TE2 = u32Table(WbskTables.encTe2)
    private val ENC_TE3 = u32Table(WbskTables.encTe3)
    private val DEC_INIT_XOR = byteTable(WbskTables.decInitXor)
    private val DEC_ROUND_XOR = byteTable(WbskTables.decRoundXor)
    private val DEC_INV_SBOX = byteTable(WbskTables.decInvSbox)
    private val DEC_FINAL_XOR = byteTable(WbskTables.decFinalXor)
    private val DEC_TD0 = u32Table(WbskTables.decTd0)
    private val DEC_TD1 = u32Table(WbskTables.decTd1)
    private val DEC_TD2 = u32Table(WbskTables.decTd2)
    private val DEC_TD3 = u32Table(WbskTables.decTd3)

    private fun protXor(table: IntArray, a: Int, b: Int): Int {
        val hi = table[((a shr 4) shl 4) xor (b shr 4)] and 0xF0
        val lo = (table[((a and 0xF) shl 4) xor (b and 0xF)] shr 4) and 0x0F
        return hi or lo
    }

    private data class WbcKey(val keyData: ByteArray, val numRounds: Int)

    private fun parseWbcKey(hexStr: String): WbcKey {
        val raw = hexStr.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        require(raw.size >= 5)
        val mode = (raw[0].toInt() xor raw[3].toInt()) and 0xFF
        val keyData = ByteArray(raw.size - 4) { i -> (raw[i + 4].toInt() xor raw[(i + 4) % 3].toInt()).toByte() }
        val keySizeBits = when (mode) {
            0, 1, 4, 5, 10, 11, 12, 13, 22, 23 -> 0x80
            2, 3, 8, 9, 14, 15, 20, 21 -> 0xC0
            6, 7, 18, 19 -> 0x40
            16, 17 -> 0x100
            else -> throw IllegalArgumentException("Unknown WBC mode: 0x${mode.toString(16)}")
        }
        return WbcKey(keyData, (keySizeBits shr 5) + 6)
    }

    private fun wbcEncryptBlock(input: ByteArray, key: WbcKey): ByteArray {
        val state = ByteArray(16)
        val temp1 = ByteArray(16)
        val temp2 = ByteArray(16)
        for (i in 0 until 16) state[i] = protXor(ENC_INIT_XOR, input[i].toInt() and 0xFF, key.keyData[i].toInt() and 0xFF).toByte()
        for (r in 1 until key.numRounds) {
            val te0i = intArrayOf(0, 4, 8, 12)
            val te1i = intArrayOf(5, 9, 13, 1)
            val te2i = intArrayOf(10, 14, 2, 6)
            val te3i = intArrayOf(15, 3, 7, 11)
            fun apply(t: IntArray, idx: IntArray) {
                for (c in 0 until 4) {
                    val v = t[state[idx[c]].toInt() and 0xFF]
                    temp2[c * 4] = (v shr 24).toByte()
                    temp2[c * 4 + 1] = (v shr 16).toByte()
                    temp2[c * 4 + 2] = (v shr 8).toByte()
                    temp2[c * 4 + 3] = v.toByte()
                }
            }
            for (c in 0 until 4) {
                val v = ENC_TE0[state[te0i[c]].toInt() and 0xFF]
                temp1[c * 4] = (v shr 24).toByte()
                temp1[c * 4 + 1] = (v shr 16).toByte()
                temp1[c * 4 + 2] = (v shr 8).toByte()
                temp1[c * 4 + 3] = v.toByte()
            }
            apply(ENC_TE1, te1i)
            for (i in 0 until 16) temp1[i] = protXor(ENC_ROUND_XOR, temp1[i].toInt() and 0xFF, temp2[i].toInt() and 0xFF).toByte()
            apply(ENC_TE2, te2i)
            for (i in 0 until 16) temp1[i] = protXor(ENC_ROUND_XOR, temp1[i].toInt() and 0xFF, temp2[i].toInt() and 0xFF).toByte()
            apply(ENC_TE3, te3i)
            for (i in 0 until 16) temp1[i] = protXor(ENC_ROUND_XOR, temp1[i].toInt() and 0xFF, temp2[i].toInt() and 0xFF).toByte()
            for (i in 0 until 16) state[i] = protXor(ENC_ROUND_XOR, temp1[i].toInt() and 0xFF, key.keyData[r * 16 + i].toInt() and 0xFF).toByte()
        }
        val sr = intArrayOf(0, 5, 10, 15, 4, 9, 14, 3, 8, 13, 2, 7, 12, 1, 6, 11)
        val out = ByteArray(16)
        for (i in 0 until 16) temp1[i] = ENC_SBOX[state[sr[i]].toInt() and 0xFF].toByte()
        for (i in 0 until 16) out[i] = protXor(ENC_FINAL_XOR, temp1[i].toInt() and 0xFF, key.keyData[key.numRounds * 16 + i].toInt() and 0xFF).toByte()
        return out
    }

    private fun wbcDecryptBlock(input: ByteArray, key: WbcKey): ByteArray {
        val state = ByteArray(16)
        val temp1 = ByteArray(16)
        val temp2 = ByteArray(16)
        for (i in 0 until 16) state[i] = protXor(DEC_INIT_XOR, input[i].toInt() and 0xFF, key.keyData[i].toInt() and 0xFF).toByte()
        for (r in 1 until key.numRounds) {
            val td0i = intArrayOf(0, 4, 8, 12)
            val td1i = intArrayOf(13, 1, 5, 9)
            val td2i = intArrayOf(10, 14, 2, 6)
            val td3i = intArrayOf(7, 11, 15, 3)
            fun apply(t: IntArray, idx: IntArray) {
                for (c in 0 until 4) {
                    val v = t[state[idx[c]].toInt() and 0xFF]
                    temp2[c * 4] = (v shr 24).toByte()
                    temp2[c * 4 + 1] = (v shr 16).toByte()
                    temp2[c * 4 + 2] = (v shr 8).toByte()
                    temp2[c * 4 + 3] = v.toByte()
                }
            }
            for (c in 0 until 4) {
                val v = DEC_TD0[state[td0i[c]].toInt() and 0xFF]
                temp1[c * 4] = (v shr 24).toByte()
                temp1[c * 4 + 1] = (v shr 16).toByte()
                temp1[c * 4 + 2] = (v shr 8).toByte()
                temp1[c * 4 + 3] = v.toByte()
            }
            apply(DEC_TD1, td1i)
            for (i in 0 until 16) temp1[i] = protXor(DEC_ROUND_XOR, temp1[i].toInt() and 0xFF, temp2[i].toInt() and 0xFF).toByte()
            apply(DEC_TD2, td2i)
            for (i in 0 until 16) temp1[i] = protXor(DEC_ROUND_XOR, temp1[i].toInt() and 0xFF, temp2[i].toInt() and 0xFF).toByte()
            apply(DEC_TD3, td3i)
            for (i in 0 until 16) temp1[i] = protXor(DEC_ROUND_XOR, temp1[i].toInt() and 0xFF, temp2[i].toInt() and 0xFF).toByte()
            for (i in 0 until 16) state[i] = protXor(DEC_ROUND_XOR, temp1[i].toInt() and 0xFF, key.keyData[r * 16 + i].toInt() and 0xFF).toByte()
        }
        val invSr = intArrayOf(0, 13, 10, 7, 4, 1, 14, 11, 8, 5, 2, 15, 12, 9, 6, 3)
        val out = ByteArray(16)
        for (i in 0 until 16) temp1[i] = DEC_INV_SBOX[state[invSr[i]].toInt() and 0xFF].toByte()
        for (i in 0 until 16) out[i] = protXor(DEC_FINAL_XOR, temp1[i].toInt() and 0xFF, key.keyData[key.numRounds * 16 + i].toInt() and 0xFF).toByte()
        return out
    }

    private fun encryptCbc(plain: ByteArray, key: WbcKey, iv: ByteArray): ByteArray {
        require(plain.size % 16 == 0)
        val out = ByteArray(plain.size)
        var prev = iv
        var b = 0
        while (b < plain.size / 16) {
            val block = ByteArray(16) { i -> (plain[b * 16 + i].toInt() xor prev[i].toInt()).toByte() }
            val enc = wbcEncryptBlock(block, key)
            enc.copyInto(out, b * 16)
            prev = enc
            b++
        }
        return out
    }

    private fun decryptCbc(cipher: ByteArray, key: WbcKey, iv: ByteArray): ByteArray {
        require(cipher.size % 16 == 0)
        val out = ByteArray(cipher.size)
        var prev = iv
        var b = 0
        while (b < cipher.size / 16) {
            val block = cipher.copyOfRange(b * 16, b * 16 + 16)
            val dec = wbcDecryptBlock(block, key)
            for (i in 0 until 16) out[b * 16 + i] = (dec[i].toInt() xor prev[i].toInt()).toByte()
            prev = block
            b++
        }
        return out
    }

    private val NIBBLE_ENCODE = intArrayOf(0x0, 0x8, 0x4, 0xc, 0x1, 0x9, 0x5, 0xd, 0x2, 0xa, 0x6, 0xe, 0x3, 0xb, 0x7, 0xf)
    private val NIBBLE_DECODE = intArrayOf(0x0, 0x4, 0x8, 0xc, 0x2, 0x6, 0xa, 0xe, 0x1, 0x5, 0x9, 0xd, 0x3, 0x7, 0xb, 0xf)

    private fun nibbleEncode(buf: ByteArray) = ByteArray(buf.size) { i ->
        ((NIBBLE_ENCODE[(buf[i].toInt() and 0xFF) shr 4] shl 4) or NIBBLE_ENCODE[buf[i].toInt() and 0x0F]).toByte()
    }

    private fun nibbleDecode(buf: ByteArray) = ByteArray(buf.size) { i ->
        ((NIBBLE_DECODE[(buf[i].toInt() and 0xFF) shr 4] shl 4) or NIBBLE_DECODE[buf[i].toInt() and 0x0F]).toByte()
    }

    private fun stripPkcs7(buf: ByteArray): ByteArray {
        if (buf.isEmpty()) return buf
        val pad = buf.last().toInt() and 0xFF
        if (pad < 1 || pad > 16 || pad > buf.size) return buf
        for (i in buf.size - pad until buf.size) if ((buf[i].toInt() and 0xFF) != pad) return buf
        return buf.copyOf(buf.size - pad)
    }

    private val MYSTERY_ENCODE = IntArray(16) { n -> NIBBLE_ENCODE[NIBBLE_ENCODE[n xor 8]] }

    private fun wbcInputEncode(buf: ByteArray) = ByteArray(buf.size) { i ->
        ((MYSTERY_ENCODE[(buf[i].toInt() and 0xFF) shr 4] shl 4) or MYSTERY_ENCODE[buf[i].toInt() and 0x0F]).toByte()
    }

    private fun wbcOutputDecode(buf: ByteArray) = ByteArray(buf.size) { i ->
        val b = buf[i].toInt() and 0xFF
        ((NIBBLE_ENCODE[NIBBLE_ENCODE[b shr 4]] shl 4) or NIBBLE_ENCODE[NIBBLE_ENCODE[b and 0x0F]]).toByte()
    }

    private fun addWbcPkcs7(buf: ByteArray): ByteArray {
        val remainder = buf.size % 16
        val padN = if (remainder == 0) 16 else 16 - remainder
        val padByte = ((MYSTERY_ENCODE[padN shr 4] shl 4) or MYSTERY_ENCODE[padN and 0x0F]).toByte()
        return buf + ByteArray(padN) { padByte }
    }

    fun encryptEnvelope(plaintext: String): String {
        val plainBuf = plaintext.toByteArray(Charsets.UTF_8)
        val innerPadded = addWbcPkcs7(wbcInputEncode(plainBuf))
        val innerKey = parseWbcKey(INNER_ENCRYPT_KEY)
        val innerIv = INNER_ENCRYPT_IV.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val innerEncrypted = encryptCbc(innerPadded, innerKey, innerIv)
        val innerRaw = wbcOutputDecode(innerEncrypted)
        val innerB64 = Base64.encodeToString(innerRaw, Base64.NO_WRAP)
        val outerContentPlain = innerB64.toByteArray(Charsets.ISO_8859_1) + wbcOutputDecode(innerIv)
        val outerMystery = addWbcPkcs7(wbcInputEncode(outerContentPlain))
        val outerKey = parseWbcKey(OUTER_ENCRYPT_KEY)
        val outerIv = OUTER_ENCRYPT_IV.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val outerEncrypted = encryptCbc(outerMystery, outerKey, outerIv)
        return Base64.encodeToString(wbcOutputDecode(outerEncrypted), Base64.NO_WRAP)
    }

    fun decryptEnvelope(base64Str: String): String {
        val raw = Base64.decode(base64Str.trim(), Base64.DEFAULT)
        val outerEncoded = nibbleEncode(raw) + ByteArray(256)
        val outerKey = parseWbcKey(OUTER_DECRYPT_KEY)
        val outerIv = OUTER_DECRYPT_IV.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val outerDecrypted = decryptCbc(outerEncoded, outerKey, outerIv)
        val outerContent = stripPkcs7(nibbleDecode(outerDecrypted.copyOfRange(0, raw.size)))
        val contentLen = outerContent.size
        val innerBase64 = String(outerContent.copyOfRange(0, contentLen - 16), Charsets.ISO_8859_1)
        val innerIv = outerDecrypted.copyOfRange(contentLen - 16, contentLen)
        val innerRaw = Base64.decode(innerBase64, Base64.DEFAULT)
        val innerEncoded = nibbleEncode(innerRaw) + ByteArray(256)
        val innerKey = parseWbcKey(INNER_DECRYPT_KEY)
        val innerDecrypted = decryptCbc(innerEncoded, innerKey, innerIv)
        val innerContent = stripPkcs7(nibbleDecode(innerDecrypted.copyOfRange(0, innerRaw.size)))
        return String(innerContent, Charsets.UTF_8)
    }
}
