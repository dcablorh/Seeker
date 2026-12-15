package com.kotlin_compose_minimal

import org.bouncycastle.crypto.engines.XSalsa20Engine
import org.bouncycastle.crypto.generators.Poly1305KeyGenerator
import org.bouncycastle.crypto.macs.Poly1305
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV
import org.bouncycastle.math.ec.rfc7748.X25519
import java.security.MessageDigest
import java.security.SecureRandom

/** NaCl crypto_box (x25519 + XSalsa20-Poly1305), the scheme Phantom's deeplink protocol uses. */
object NaclBox {
    const val NONCE_BYTES = 24
    private val random = SecureRandom()

    class KeyPair(val publicKey: ByteArray, val secretKey: ByteArray)

    fun generateKeyPair(): KeyPair {
        val sk = ByteArray(32).also { random.nextBytes(it) }
        return KeyPair(publicKeyFor(sk), sk)
    }

    fun publicKeyFor(secretKey: ByteArray): ByteArray = ByteArray(32).also { X25519.scalarMultBase(secretKey, 0, it, 0) }

    fun randomNonce(): ByteArray = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }

    /** crypto_box_beforenm: the shared key for a (their public, my secret) pair. */
    fun sharedKey(theirPublicKey: ByteArray, mySecretKey: ByteArray): ByteArray {
        require(theirPublicKey.size == 32 && mySecretKey.size == 32) { "x25519 keys are 32 bytes" }
        val dh = ByteArray(32)
        check(X25519.calculateAgreement(mySecretKey, 0, theirPublicKey, 0, dh, 0)) { "Invalid x25519 key" }
        return hsalsa20(dh, ByteArray(16))
    }

    /** crypto_secretbox_easy: 16 byte tag followed by the ciphertext. */
    fun seal(sharedKey: ByteArray, nonce: ByteArray, message: ByteArray): ByteArray {
        val engine = engine(sharedKey, nonce)
        val polyKey = ByteArray(32)
        engine.processBytes(ByteArray(32), 0, 32, polyKey, 0)
        val cipher = ByteArray(message.size)
        engine.processBytes(message, 0, message.size, cipher, 0)
        return tag(polyKey, cipher) + cipher
    }

    /** crypto_secretbox_open_easy. Returns null when the tag does not verify. */
    fun open(sharedKey: ByteArray, nonce: ByteArray, box: ByteArray): ByteArray? {
        if (box.size < 16 || nonce.size != NONCE_BYTES) return null
        val engine = engine(sharedKey, nonce)
        val polyKey = ByteArray(32)
        engine.processBytes(ByteArray(32), 0, 32, polyKey, 0)
        val cipher = box.copyOfRange(16, box.size)
        if (!MessageDigest.isEqual(tag(polyKey, cipher), box.copyOfRange(0, 16))) return null
        val plain = ByteArray(cipher.size)
        engine.processBytes(cipher, 0, cipher.size, plain, 0)
        return plain
    }

    private fun engine(key: ByteArray, nonce: ByteArray) = XSalsa20Engine().also {
        it.init(true, ParametersWithIV(KeyParameter(key), nonce))
    }

    private fun tag(polyKey: ByteArray, cipher: ByteArray): ByteArray {
        val key = polyKey.copyOf()
        Poly1305KeyGenerator.clamp(key)
        val mac = Poly1305()
        mac.init(KeyParameter(key))
        mac.update(cipher, 0, cipher.size)
        return ByteArray(16).also { mac.doFinal(it, 0) }
    }

    private fun le(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8) or ((b[o + 2].toInt() and 0xff) shl 16) or ((b[o + 3].toInt() and 0xff) shl 24)

    private fun rotl(v: Int, n: Int) = (v shl n) or (v ushr (32 - n))

    internal fun hsalsa20(k: ByteArray, n: ByteArray): ByteArray {
        val sigma = "expand 32-byte k".toByteArray(Charsets.US_ASCII)
        var x0 = le(sigma, 0); var x1 = le(k, 0); var x2 = le(k, 4); var x3 = le(k, 8)
        var x4 = le(k, 12); var x5 = le(sigma, 4); var x6 = le(n, 0); var x7 = le(n, 4)
        var x8 = le(n, 8); var x9 = le(n, 12); var x10 = le(sigma, 8); var x11 = le(k, 16)
        var x12 = le(k, 20); var x13 = le(k, 24); var x14 = le(k, 28); var x15 = le(sigma, 12)
        repeat(10) {
            x4 = x4 xor rotl(x0 + x12, 7); x8 = x8 xor rotl(x4 + x0, 9); x12 = x12 xor rotl(x8 + x4, 13); x0 = x0 xor rotl(x12 + x8, 18)
            x9 = x9 xor rotl(x5 + x1, 7); x13 = x13 xor rotl(x9 + x5, 9); x1 = x1 xor rotl(x13 + x9, 13); x5 = x5 xor rotl(x1 + x13, 18)
            x14 = x14 xor rotl(x10 + x6, 7); x2 = x2 xor rotl(x14 + x10, 9); x6 = x6 xor rotl(x2 + x14, 13); x10 = x10 xor rotl(x6 + x2, 18)
            x3 = x3 xor rotl(x15 + x11, 7); x7 = x7 xor rotl(x3 + x15, 9); x11 = x11 xor rotl(x7 + x3, 13); x15 = x15 xor rotl(x11 + x7, 18)
            x1 = x1 xor rotl(x0 + x3, 7); x2 = x2 xor rotl(x1 + x0, 9); x3 = x3 xor rotl(x2 + x1, 13); x0 = x0 xor rotl(x3 + x2, 18)
            x6 = x6 xor rotl(x5 + x4, 7); x7 = x7 xor rotl(x6 + x5, 9); x4 = x4 xor rotl(x7 + x6, 13); x5 = x5 xor rotl(x4 + x7, 18)
            x11 = x11 xor rotl(x10 + x9, 7); x8 = x8 xor rotl(x11 + x10, 9); x9 = x9 xor rotl(x8 + x11, 13); x10 = x10 xor rotl(x9 + x8, 18)
            x12 = x12 xor rotl(x15 + x14, 7); x13 = x13 xor rotl(x12 + x15, 9); x14 = x14 xor rotl(x13 + x12, 13); x15 = x15 xor rotl(x14 + x13, 18)
        }
        val out = ByteArray(32)
        intArrayOf(x0, x5, x10, x15, x6, x7, x8, x9).forEachIndexed { i, w ->
            out[i * 4] = w.toByte(); out[i * 4 + 1] = (w ushr 8).toByte(); out[i * 4 + 2] = (w ushr 16).toByte(); out[i * 4 + 3] = (w ushr 24).toByte()
        }
        return out
    }
}
