package com.kotlin_compose_minimal

import android.app.Application
import android.content.SharedPreferences
import android.net.Uri
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import com.solana.mobilewalletadapter.clientlib.ConnectionIdentity
import com.solana.mobilewalletadapter.clientlib.MobileWalletAdapter
import com.solana.mobilewalletadapter.clientlib.Solana
import com.solana.mobilewalletadapter.clientlib.TransactionResult
import com.funkatronics.encoders.Base58

/**
 * Standard Mobile Wallet Adapter client (the official clientlib-ktx) for every MWA wallet: Seeker wallet / Seed Vault,
 * Phantom, Solflare, Backpack and the Fake Wallet. The `ActivityResultSender` must be created in the Activity's onCreate.
 */
class MwaWallet(application: Application, private val prefs: SharedPreferences) {

    private val identityUri = application.getString(R.string.wallet_identity_uri)
    private val identityName = application.getString(R.string.app_name)

    private val adapter = MobileWalletAdapter(
        connectionIdentity = ConnectionIdentity(Uri.parse(identityUri), Uri.parse("icon.png"), identityName),
        timeout = SESSION_TIMEOUT_MS,
    ).apply {
        blockchain = Solana.Devnet
        authToken = prefs.getString(K_AUTH_TOKEN, null)
    }

    val hasAuthorization: Boolean get() = adapter.authToken != null

    /** Authorizes with the wallet and returns the base58 account address. */
    suspend fun connect(sender: ActivityResultSender): String {
        val result = adapter.transact(sender) { }
        return when (result) {
            is TransactionResult.Success -> {
                val auth = result.authResult
                prefs.edit().putString(K_AUTH_TOKEN, auth.authToken).apply()
                Base58.encodeToString(auth.accounts.first().publicKey)
            }
            is TransactionResult.NoWalletFound -> throw WalletException(WalletFailure.NO_WALLET, result.message)
            is TransactionResult.Failure -> throw failure(result.message, result.e)
        }
    }

    /** MWA sign_messages: the wallet returns the message with the 64 byte signature appended. */
    suspend fun signMessage(sender: ActivityResultSender, address: String, message: ByteArray): ByteArray {
        val result = adapter.transact(sender) { _ ->
            signMessages(arrayOf(message), arrayOf(Base58.decode(address))).signedPayloads.first()
        }
        return unwrap(result)
    }

    /**
     * Opens one wallet session, lets [prepare] build the transaction inside it (so a Devnet blockhash is fresh), then
     * signs and sends it. Returns the signature.
     */
    suspend fun signAndSend(sender: ActivityResultSender, prepare: suspend () -> ByteArray): ByteArray {
        val result = adapter.transact(sender) { _ ->
            signAndSendTransactions(arrayOf(prepare())).signatures.firstOrNull()
        }
        return unwrap(result) ?: throw WalletException(WalletFailure.WALLET_ERROR, "Wallet returned no payment signature.")
    }

    fun forget() {
        adapter.authToken = null
        prefs.edit().remove(K_AUTH_TOKEN).apply()
    }

    private fun <T> unwrap(result: TransactionResult<T>): T = when (result) {
        is TransactionResult.Success -> result.payload
        is TransactionResult.NoWalletFound -> throw WalletException(WalletFailure.NO_WALLET, result.message)
        is TransactionResult.Failure -> throw failure(result.message, result.e)
    }

    private fun failure(message: String, cause: Exception): WalletException {
        val text = (message + " " + (cause.cause?.message ?: cause.message ?: "")).lowercase()
        val kind = when {
            "did not authorize" in text || "declin" in text -> WalletFailure.REQUEST_DECLINED
            "timed out" in text || "association" in text -> WalletFailure.ASSOCIATION_FAILED
            "cancel" in text -> WalletFailure.CANCELLED
            "interrupt" in text -> WalletFailure.SESSION_CLOSED
            else -> WalletFailure.WALLET_ERROR
        }
        return WalletException(kind, message, cause)
    }

    private companion object {
        const val K_AUTH_TOKEN = "mwa_auth_token"
        const val SESSION_TIMEOUT_MS = 120_000
    }
}
