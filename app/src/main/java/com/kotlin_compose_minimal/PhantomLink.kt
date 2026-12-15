package com.kotlin_compose_minimal

import android.content.SharedPreferences
import android.net.Uri
import com.funkatronics.encoders.Base58
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.json.JSONObject

/**
 * Phantom's documented deeplink protocol (https://docs.phantom.com/phantom-deeplinks). It needs no Mobile Wallet
 * Adapter session: the request opens Phantom, Phantom asks the user, then returns to this app through a redirect link.
 * Requests and responses are NaCl boxes keyed with a per-install x25519 key pair kept in app-private preferences.
 */
class PhantomLink(private val prefs: SharedPreferences, private val appUrl: String, private val cluster: String = "devnet") {

    sealed interface Result {
        data class Connected(val address: String) : Result
        data class Signed(val signature: String, val verified: Boolean) : Result
        data class Sent(val signature: String) : Result
        data class Failed(val message: String) : Result
        data class Cancelled(val kind: String) : Result
        data object Ignored : Result
    }

    val hasSession: Boolean get() = prefs.getString(K_SESSION, null) != null && prefs.getString(K_PHANTOM_PK, null) != null

    fun connectUri(): Uri {
        val pair = NaclBox.generateKeyPair()
        prefs.edit()
            .putString(K_DAPP_PK, Base58.encodeToString(pair.publicKey))
            .putString(K_DAPP_SK, Base58.encodeToString(pair.secretKey))
            .remove(K_PHANTOM_PK).remove(K_SESSION)
            .apply()
        return Uri.parse("https://phantom.app/ul/v1/connect").buildUpon()
            .appendQueryParameter("app_url", appUrl)
            .appendQueryParameter("dapp_encryption_public_key", Base58.encodeToString(pair.publicKey))
            .appendQueryParameter("redirect_link", redirect("connect"))
            .appendQueryParameter("cluster", cluster)
            .build()
    }

    fun signMessageUri(message: ByteArray): Uri? {
        prefs.edit().putString(K_PENDING_MESSAGE, Base58.encodeToString(message)).apply()
        return requestUri("signMessage", "sign", JSONObject().put("message", Base58.encodeToString(message)).put("display", "utf8"))
    }

    fun signAndSendUri(transaction: ByteArray): Uri? =
        requestUri("signAndSendTransaction", "send", JSONObject().put("transaction", Base58.encodeToString(transaction)))

    fun forget() {
        prefs.edit().remove(K_DAPP_PK).remove(K_DAPP_SK).remove(K_PHANTOM_PK).remove(K_SESSION).remove(K_PENDING_MESSAGE).apply()
    }

    fun isRedirect(uri: Uri?): Boolean = uri != null && uri.scheme == SCHEME && uri.host == HOST

    fun handle(uri: Uri): Result {
        if (!isRedirect(uri)) return Result.Ignored
        val kind = uri.lastPathSegment ?: return Result.Ignored
        uri.getQueryParameter("errorCode")?.let { code ->
            val message = uri.getQueryParameter("errorMessage").orEmpty()
            return if (isUserRejection(code, message)) Result.Cancelled(kind)
            else Result.Failed(message.takeIf { it.isNotBlank() } ?: "Phantom could not complete the request.")
        }
        return try {
            val nonce = Base58.decode(uri.getQueryParameter("nonce") ?: return Result.Failed("Phantom returned no data."))
            val data = Base58.decode(uri.getQueryParameter("data") ?: return Result.Failed("Phantom returned no data."))
            val dappSk = Base58.decode(prefs.getString(K_DAPP_SK, null) ?: return Result.Failed("This request expired. Try again."))
            if (kind == "connect") {
                val phantomPk = Base58.decode(uri.getQueryParameter("phantom_encryption_public_key") ?: return Result.Failed("Phantom returned no key."))
                val shared = NaclBox.sharedKey(phantomPk, dappSk)
                val json = JSONObject(String(NaclBox.open(shared, nonce, data) ?: return Result.Failed("Phantom's reply could not be verified."), Charsets.UTF_8))
                prefs.edit().putString(K_PHANTOM_PK, Base58.encodeToString(phantomPk)).putString(K_SESSION, json.getString("session")).apply()
                Result.Connected(json.getString("public_key"))
            } else {
                val phantomPk = Base58.decode(prefs.getString(K_PHANTOM_PK, null) ?: return Result.Failed("Connect Phantom first."))
                val shared = NaclBox.sharedKey(phantomPk, dappSk)
                val json = JSONObject(String(NaclBox.open(shared, nonce, data) ?: return Result.Failed("Phantom's reply could not be verified."), Charsets.UTF_8))
                val signature = json.getString("signature")
                if (kind == "sign") Result.Signed(signature, verifyPendingMessage(signature)) else Result.Sent(signature)
            }
        } catch (e: Exception) {
            Result.Failed("Phantom's reply could not be read. Try again.")
        }
    }

    private fun requestUri(method: String, kind: String, payload: JSONObject): Uri? {
        val session = prefs.getString(K_SESSION, null) ?: return null
        val phantomPk = Base58.decode(prefs.getString(K_PHANTOM_PK, null) ?: return null)
        val dappPk = prefs.getString(K_DAPP_PK, null) ?: return null
        val dappSk = Base58.decode(prefs.getString(K_DAPP_SK, null) ?: return null)
        val shared = NaclBox.sharedKey(phantomPk, dappSk)
        val nonce = NaclBox.randomNonce()
        val box = NaclBox.seal(shared, nonce, payload.put("session", session).toString().toByteArray(Charsets.UTF_8))
        return Uri.parse("https://phantom.app/ul/v1/$method").buildUpon()
            .appendQueryParameter("dapp_encryption_public_key", dappPk)
            .appendQueryParameter("nonce", Base58.encodeToString(nonce))
            .appendQueryParameter("redirect_link", redirect(kind))
            .appendQueryParameter("payload", Base58.encodeToString(box))
            .build()
    }

    private fun verifyPendingMessage(signature: String): Boolean = try {
        val message = Base58.decode(prefs.getString(K_PENDING_MESSAGE, null) ?: return false)
        val address = Base58.decode(prefs.getString(K_ADDRESS, null) ?: return false)
        Ed25519Signer().run {
            init(false, Ed25519PublicKeyParameters(address, 0))
            update(message, 0, message.size)
            verifySignature(Base58.decode(signature))
        }
    } catch (_: Exception) {
        false
    }

    fun rememberAddress(address: String) {
        prefs.edit().putString(K_ADDRESS, address).apply()
    }

    private fun isUserRejection(code: String, message: String): Boolean =
        code == "4001" || message.contains("reject", true) || message.contains("denied", true) ||
            message.contains("cancel", true) || message.contains("declin", true)

    private fun redirect(kind: String) = "$SCHEME://$HOST/$kind"

    companion object {
        const val SCHEME = "qrious"
        const val HOST = "phantom"
        private const val K_DAPP_PK = "phantom_dapp_pk"
        private const val K_DAPP_SK = "phantom_dapp_sk"
        private const val K_PHANTOM_PK = "phantom_pk"
        private const val K_SESSION = "phantom_session"
        private const val K_PENDING_MESSAGE = "phantom_pending_message"
        private const val K_ADDRESS = "phantom_address"
    }
}
