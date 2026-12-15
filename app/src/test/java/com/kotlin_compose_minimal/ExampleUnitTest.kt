package com.kotlin_compose_minimal

import io.longtail.seeker.ScanInput
import com.solanamobile.seekerconnect.SeekerConnectException.Code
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
        assertEquals("No compatible Solana wallet is installed.", walletFailureCopy(Code.NO_WALLET_FOUND))
        assertEquals("Wallet connection declined.", walletFailureCopy(Code.AUTHORIZATION_DECLINED))
        assertEquals("The wallet closed before the request finished.", walletFailureCopy(Code.SESSION_CLOSED))
    }

    @Test
    fun rejectsWrongDecodedMintLength() {
        assertFalse(ScanInput.pubkey("1".repeat(44)))
        assertTrue(ScanInput.pubkey(ScanInput.WRAPPED_SOL))
    }

    @Test
    fun walletDialogCopyIsWalletNeutralForEveryFailure() {
        Code.entries.forEach { code ->
            val copy = walletDialogCopy(code)
            assertTrue(copy.isNotBlank())
            assertFalse("$code copy names one wallet brand", copy.contains("Seeker", ignoreCase = true))
        }
        assertFalse(WALLET_PROGRESS_TITLE.contains("Seeker", ignoreCase = true))
        assertFalse(WALLET_PROGRESS_BODY.contains("Seeker", ignoreCase = true))
    }
}
