package com.kotlin_compose_minimal

import io.longtail.seeker.ScanInput
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun preservesExactTransferRequestFields() {
        val sample = ScanInput.parse(ScanInput.DEMO_PAYMENT)
        assertTrue(sample.payment())
        assertTrue(sample.example)
        assertEquals("12.50", sample.amount.toPlainString())
        assertEquals(ScanInput.USDC, sample.mint)
        assertEquals(ScanInput.EXAMPLE_RECIPIENT, sample.recipient)
    }

    @Test
    fun parsesLiveDevnetSolPaymentWithoutMarkingOffline() {
        val live = ScanInput.parse(ScanInput.LIVE_DEMO_PAYMENT)
        assertTrue(live.payment())
        assertFalse(live.example)
        assertEquals(null, live.mint)
        assertEquals("0.001", live.amount.toPlainString())
        assertEquals(ScanInput.LIVE_DEMO_MERCHANT, live.recipient)
        assertEquals("Seeker devnet demo", live.label)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsRemoteTransactionRequests() {
        ScanInput.parse("solana:https%3A%2F%2Fexample.invalid%2Ftransaction")
    }

    @Test
    fun keepsOnlySignatureFromBoundChallenge() {
        val proof = ByteArray(64) { (it + 1).toByte() }
        val message = "no-payment-test".encodeToByteArray()
        assertArrayEquals(proof, appendedWalletSignature(message, message + proof))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWalletResponseForDifferentChallenge() {
        appendedWalletSignature(byteArrayOf(1), byteArrayOf(2) + ByteArray(64))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOversizedInputEvenWhenWhitespaceCouldHideTruncation() {
        ScanInput.parse(ScanInput.USDC + " ".repeat(1500))
    }

    @Test
    fun explainsMissingWalletAndDeclineWithoutTechnicalCodes() {
        assertEquals("No compatible Solana wallet is installed.", walletFailureCopy(WalletFailure.NO_WALLET))
        assertEquals("Wallet connection declined.", walletFailureCopy(WalletFailure.AUTHORIZATION_DECLINED))
        assertEquals("The wallet closed before the request finished.", walletFailureCopy(WalletFailure.SESSION_CLOSED))
    }

    @Test
    fun rejectsWrongDecodedMintLength() {
        assertFalse(ScanInput.pubkey("1".repeat(44)))
        assertTrue(ScanInput.pubkey(ScanInput.WRAPPED_SOL))
    }

    @Test
    fun walletDialogCopyIsWalletNeutralForEveryFailure() {
        WalletFailure.entries.forEach { code ->
            val copy = walletDialogCopy(code)
            assertTrue(copy.isNotBlank())
            assertFalse("$code copy names one wallet brand", copy.contains("Seeker", ignoreCase = true))
        }
        assertFalse(WALLET_PROGRESS_TITLE.contains("Seeker", ignoreCase = true))
        assertFalse(WALLET_PROGRESS_BODY.contains("Seeker", ignoreCase = true))
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test
    fun nacl_box_matches_libsodium_vector_and_round_trips() {
        val skA = hex("0102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f20")
        val pkA = hex("07a37cbc142093c8b755dc1b10e86cb426374ad16aa853ed0bdfc0b2b86d1c7c")
        val skB = hex("65666768696a6b6c6d6e6f707172737475767778797a7b7c7d7e7f8081828384")
        val pkB = hex("5714769d116bf76436ae74bc793d2c30ad1903c59ac5273805c7e2698b410c36")
        val nonce = hex("32333435363738393a3b3c3d3e3f40414243444546474849")
        val message = hex("7b227075626c69635f6b6579223a22616263222c2273657373696f6e223a2278797a227d2068656c6c6f20c3a9")
        val expected = hex("df7c91e71c133e2dd05dcea70d6f853422b69206e5261a118dec1f722314dff8b8596e7fbfb68034744c1c5409608598c9a769fac850b31aad031fb9c4")
        assertArrayEquals(pkA, NaclBox.publicKeyFor(skA))
        assertArrayEquals(pkB, NaclBox.publicKeyFor(skB))
        val sharedA = NaclBox.sharedKey(pkB, skA)
        assertArrayEquals(sharedA, NaclBox.sharedKey(pkA, skB))
        assertArrayEquals(expected, NaclBox.seal(sharedA, nonce, message))
        assertArrayEquals(message, NaclBox.open(sharedA, nonce, expected))
        val tampered = expected.copyOf().also { it[20] = (it[20].toInt() xor 1).toByte() }
        assertEquals(null, NaclBox.open(sharedA, nonce, tampered))
    }

    @Test
    fun seekerPerksReadAsOptionalAndFormatBalances() {
        assertEquals(io.longtail.seeker.SeekerClient.NO_PERKS, io.longtail.seeker.SeekerClient.describe(false, "0"))
        assertTrue(io.longtail.seeker.SeekerClient.NO_PERKS.startsWith("Seeker perks are optional"))
        assertEquals("Seeker Genesis Token \u2713", io.longtail.seeker.SeekerClient.describe(true, "0"))
        assertEquals("SKR: 1,234.5", io.longtail.seeker.SeekerClient.describe(false, "1234.5"))
        assertEquals("Seeker Genesis Token \u2713\nSKR: 5,254,837,131.53", io.longtail.seeker.SeekerClient.describe(true, "5254837131.530367"))
        assertEquals("SKR: <0.01", io.longtail.seeker.SeekerClient.describe(false, "0.001"))
    }
}
