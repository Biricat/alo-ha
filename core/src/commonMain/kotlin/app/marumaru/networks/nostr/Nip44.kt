package app.marumaru

import fr.acinq.secp256k1.Secp256k1

/**
 * NIP-44 v2 encryption for Nostr private messages: secp256k1 ECDH, HKDF-SHA256, ChaCha20 and HMAC-SHA256, written in
 * common Kotlin (raw ChaCha20 is missing on Android 26-27 and in CryptoKit). Checked against NIP-44's official vectors.
 */
object Nip44 {
    /** The key two people share: HKDF-extract over the x coordinate of their ECDH point, salted "nip44-v2". */
    fun conversationKey(secret: ByteArray, peerPub: ByteArray): ByteArray {
        val point = Secp256k1.pubKeyTweakMul(Secp256k1.pubkeyParse(byteArrayOf(2) + peerPub), secret)
        return hmacSha256("nip44-v2".encodeToByteArray(), point.copyOfRange(1, 33))
    }

    /** ChaCha key, ChaCha nonce and HMAC key for one message (HKDF-expand to 76 bytes, [nonce] as info). */
    fun messageKeys(conversationKey: ByteArray, nonce: ByteArray): Triple<ByteArray, ByteArray, ByteArray> {
        val okm = ByteArray(76)
        var t = ByteArray(0)
        var filled = 0
        var counter = 1
        while (filled < 76) {
            t = hmacSha256(conversationKey, t + nonce + byteArrayOf(counter.toByte()))
            t.copyInto(okm, filled, 0, minOf(32, 76 - filled))
            filled += 32; counter++
        }
        return Triple(okm.copyOfRange(0, 32), okm.copyOfRange(32, 44), okm.copyOfRange(44, 76))
    }

    /** The padded length NIP-44 uses, so message lengths leak only roughly. */
    fun paddedLength(len: Int): Int {
        if (len <= 32) return 32
        var high = 1
        while (high < len - 1) high = high shl 1
        val chunk = if (high <= 256) 32 else high / 8
        return chunk * ((len - 1) / chunk + 1)
    }

    fun encrypt(plaintext: String, conversationKey: ByteArray, nonce: ByteArray = secureRandom(32)): String {
        val (chachaKey, chachaNonce, hmacKey) = messageKeys(conversationKey, nonce)
        val text = plaintext.encodeToByteArray()
        require(text.size in 1..65535) { "A message must be 1 to 65535 bytes." }
        val padded = ByteArray(2 + paddedLength(text.size)).also {
            it[0] = (text.size shr 8).toByte(); it[1] = text.size.toByte()
            text.copyInto(it, 2)
        }
        val cipher = chacha20(chachaKey, chachaNonce, padded)
        val mac = hmacSha256(hmacKey, nonce + cipher)
        return kotlin.io.encoding.Base64.Default.encode(byteArrayOf(2) + nonce + cipher + mac)
    }

    fun decrypt(payload: String, conversationKey: ByteArray): String {
        require(payload.isNotEmpty() && payload[0] != '#') { "Unknown NIP-44 version" }
        val data = kotlin.io.encoding.Base64.Default.decode(payload)
        require(data.size in 99..65603 && data[0] == 2.toByte()) { "Unknown NIP-44 version or length" }
        val nonce = data.copyOfRange(1, 33)
        val cipher = data.copyOfRange(33, data.size - 32)
        val mac = data.copyOfRange(data.size - 32, data.size)
        val (chachaKey, chachaNonce, hmacKey) = messageKeys(conversationKey, nonce)
        require(hmacSha256(hmacKey, nonce + cipher).contentEquals(mac)) { "Invalid MAC" }
        val padded = chacha20(chachaKey, chachaNonce, cipher)
        val len = ((padded[0].toInt() and 0xff) shl 8) or (padded[1].toInt() and 0xff)
        require(len in 1..65535 && padded.size == 2 + paddedLength(len)) { "Invalid padding" }
        return padded.copyOfRange(2, 2 + len).decodeToString()
    }

    /** ChaCha20 (RFC 8439) with a 32-bit counter starting at 0, as NIP-44 uses it. */
    internal fun chacha20(key: ByteArray, nonce: ByteArray, input: ByteArray): ByteArray {
        fun le(b: ByteArray, i: Int) = (b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8) or ((b[i + 2].toInt() and 0xff) shl 16) or ((b[i + 3].toInt() and 0xff) shl 24)
        val state = IntArray(16)
        state[0] = 0x61707865; state[1] = 0x3320646e; state[2] = 0x79622d32; state[3] = 0x6b206574
        for (i in 0 until 8) state[4 + i] = le(key, i * 4)
        for (i in 0 until 3) state[13 + i] = le(nonce, i * 4)
        val out = ByteArray(input.size)
        val x = IntArray(16)
        var counter = 0
        var off = 0
        while (off < input.size) {
            state[12] = counter++
            state.copyInto(x)
            fun qr(a: Int, b: Int, c: Int, d: Int) {
                x[a] += x[b]; x[d] = (x[d] xor x[a]).rotateLeft(16)
                x[c] += x[d]; x[b] = (x[b] xor x[c]).rotateLeft(12)
                x[a] += x[b]; x[d] = (x[d] xor x[a]).rotateLeft(8)
                x[c] += x[d]; x[b] = (x[b] xor x[c]).rotateLeft(7)
            }
            repeat(10) {
                qr(0, 4, 8, 12); qr(1, 5, 9, 13); qr(2, 6, 10, 14); qr(3, 7, 11, 15)
                qr(0, 5, 10, 15); qr(1, 6, 11, 12); qr(2, 7, 8, 13); qr(3, 4, 9, 14)
            }
            for (i in 0 until 16) {
                val w = x[i] + state[i]
                for (j in 0 until 4) {
                    val k = off + i * 4 + j
                    if (k < input.size) out[k] = (input[k].toInt() xor (w ushr (8 * j))).toByte()
                }
            }
            off += 64
        }
        return out
    }
}
