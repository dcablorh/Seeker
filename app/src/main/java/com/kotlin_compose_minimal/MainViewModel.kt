package com.kotlin_compose_minimal

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import io.longtail.seeker.DEFAULT_PROXY_ORIGIN
import io.longtail.seeker.PayClient
import io.longtail.seeker.ScanInput
import io.longtail.seeker.SeekerClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

enum class WalletWork { Restore, Connect, Sign, Forget, Pay }

enum class WalletAvailability { NONE, AVAILABLE }

enum class WalletSource { Mwa, Phantom }

data class WalletUiState(
    val address: String? = null,
    val source: WalletSource? = null,
    val work: WalletWork? = null,
    val availability: WalletAvailability? = null,
    val confirmedThisSession: Boolean = false,
    val message: String? = null,
    val challenge: String? = null,
    val payRequest: ScanInput? = null,
    val paySignatureReturned: Boolean = false,
    val paySummary: String? = null,
    val payResult: String? = null,
    val seekerSignals: String? = null,
) {
    val isLoading: Boolean get() = work != null
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val dialogs = WalletDialogState()

    private val appName = application.getString(R.string.app_name)
    private val prefs = application.getSharedPreferences("qrious_wallet", android.content.Context.MODE_PRIVATE)
    private val mwa = MwaWallet(application, prefs)
    private val phantom = PhantomLink(prefs, application.getString(R.string.wallet_identity_uri))

    /** Kind of Phantom request awaiting a redirect: connect, sign or send. */
    private var pendingPhantom: String? = null

    private val _uiState = MutableStateFlow(WalletUiState())
    val uiState: StateFlow<WalletUiState> = _uiState.asStateFlow()

    init {
        val saved = prefs.getString(K_ADDRESS, null)
        val source = prefs.getString(K_SOURCE, null)?.let { runCatching { WalletSource.valueOf(it) }.getOrNull() }
        val usable = when (source) {
            WalletSource.Mwa -> mwa.hasAuthorization
            WalletSource.Phantom -> phantom.hasSession
            null -> false
        }
        if (saved != null && usable) applyAddress(saved, source, confirmed = false)
        refreshWalletAvailability()
    }

    private fun applyAddress(address: String?, source: WalletSource?, confirmed: Boolean) {
        val changed = address != _uiState.value.address
        _uiState.update {
            it.copy(address = address, source = source, confirmedThisSession = confirmed && address != null,
                seekerSignals = if (changed) null else it.seekerSignals)
        }
        if (address != null) {
            prefs.edit().putString(K_ADDRESS, address).putString(K_SOURCE, source?.name).apply()
            phantom.rememberAddress(address)
            if (changed) loadSeekerSignals(address)
        } else {
            prefs.edit().remove(K_ADDRESS).remove(K_SOURCE).apply()
        }
    }

    private fun loadSeekerSignals(address: String) = viewModelScope.launch {
        // The perks card stays hidden while loading and when the lookup fails; it never shows a guessed zero.
        val text = try {
            withContext(Dispatchers.IO) { SeekerClient.summary(DEFAULT_PROXY_ORIGIN, address) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (_uiState.value.address == address) _uiState.update { it.copy(seekerSignals = text) }
    }

    /** Any app that handles the standard solana-wallet association scheme counts as an MWA wallet. */
    fun refreshWalletAvailability(): WalletAvailability {
        val pm = getApplication<Application>().packageManager
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("solana-wallet:/v1/associate/local")).addCategory(Intent.CATEGORY_BROWSABLE)
        val found = try {
            pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
        } catch (_: Exception) {
            false
        }
        val availability = if (found) WalletAvailability.AVAILABLE else WalletAvailability.NONE
        _uiState.update { it.copy(availability = availability) }
        return availability
    }

    // ---- Mobile Wallet Adapter (any MWA wallet, including Seeker wallet / Seed Vault) ----

    fun connect(host: ComponentActivity, sender: ActivityResultSender) = host.lifecycleScope.launch {
        perform(WalletWork.Connect) {
            val address = mwa.connect(sender)
            applyAddress(address, WalletSource.Mwa, confirmed = true)
            null
        }
    }

    fun signMessage(host: ComponentActivity, sender: ActivityResultSender) = host.lifecycleScope.launch {
        val state = _uiState.value
        if (state.source == WalletSource.Phantom) return@launch signMessageWithPhantom(host)
        perform(WalletWork.Sign) {
            val address = checkNotNull(state.address)
            val message = challengeText()
            _uiState.update { it.copy(challenge = message) }
            val challenge = message.encodeToByteArray()
            val signature = appendedWalletSignature(challenge, mwa.signMessage(sender, address, challenge))
            "Wallet returned a signed test message. No payment. Signature: ${Base58.encodeToString(signature)}"
        }
    }

    fun prepareAndSignPayment(host: ComponentActivity, sender: ActivityResultSender, origin: String, request: ScanInput) =
        host.lifecycleScope.launch {
            val state = _uiState.value
            if (state.source == WalletSource.Phantom) return@launch payWithPhantom(host, origin, request)
            perform(WalletWork.Pay, payRequest = request) {
                val address = state.address ?: return@perform "Connect a wallet before preparing a live payment."
                // The transfer is built inside the open wallet session so its Devnet blockhash is fresh.
                var prepared: PayClient.Intent? = null
                val signature = mwa.signAndSend(sender) {
                    val fresh = withContext(Dispatchers.IO) { PayClient.prepare(origin, address, request) }
                    prepared = fresh
                    _uiState.update { it.copy(paySummary = paySummary(fresh), challenge = fresh.disclaimer) }
                    fresh.transaction
                }
                val intent = prepared ?: return@perform "The payment intent could not be prepared."
                _uiState.update { it.copy(paySignatureReturned = true) }
                paymentReceipt(intent.network, Base58.encodeToString(signature))
            }
        }

    // ---- Phantom deeplink (no Mobile Wallet Adapter session) ----

    fun connectWithPhantom(host: ComponentActivity) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(message = "Approve the connection in Phantom. You will return to QRious automatically.") }
        launchPhantom(host, phantom.connectUri(), "connect")
    }

    private fun signMessageWithPhantom(host: ComponentActivity) {
        val message = challengeText()
        val uri = phantom.signMessageUri(message.encodeToByteArray())
            ?: return _uiState.update { it.copy(message = "Connect Phantom again to sign.") }
        _uiState.update { it.copy(challenge = message, message = "Review the test message in Phantom. You will return to QRious automatically.") }
        launchPhantom(host, uri, "sign")
    }

    private fun payWithPhantom(host: ComponentActivity, origin: String, request: ScanInput) {
        val address = _uiState.value.address ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(payRequest = request, paySignatureReturned = false, payResult = null, work = WalletWork.Pay) }
            try {
                val fresh = withContext(Dispatchers.IO) { PayClient.prepare(origin, address, request) }
                val uri = phantom.signAndSendUri(fresh.transaction)
                if (uri == null) {
                    _uiState.update { it.copy(payResult = "Connect Phantom again to pay.") }
                } else {
                    prefs.edit().putString(K_PAY_NETWORK, fresh.network).apply()
                    _uiState.update { it.copy(paySummary = paySummary(fresh), challenge = fresh.disclaimer) }
                    launchPhantom(host, uri, "send")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                _uiState.update { it.copy(payResult = e.message ?: "The payment intent could not be prepared.") }
            } catch (e: IllegalArgumentException) {
                _uiState.update { it.copy(payResult = e.message ?: "The payment request is invalid.") }
            } catch (_: Exception) {
                _uiState.update { it.copy(payResult = "The wallet action did not complete. Try again.") }
            } finally {
                _uiState.update { it.copy(work = null) }
            }
        }
    }

    private fun launchPhantom(host: ComponentActivity, uri: Uri, kind: String) {
        try {
            pendingPhantom = kind
            host.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {
            pendingPhantom = null
            _uiState.update { it.copy(message = "Phantom could not be opened. Install Phantom and try again.") }
        }
    }

    /** Called with the redirect Phantom opens after the user approves or declines. */
    fun onRedirect(uri: Uri?) {
        if (uri == null || !phantom.isRedirect(uri)) return
        pendingPhantom = null
        when (val result = phantom.handle(uri)) {
            is PhantomLink.Result.Connected -> {
                applyAddress(result.address, WalletSource.Phantom, confirmed = true)
                _uiState.update { it.copy(message = null) }
            }
            is PhantomLink.Result.Signed -> _uiState.update {
                it.copy(message = "Wallet returned a signed test message. No payment. Signature: ${result.signature}" +
                    if (result.verified) " (verified against your address)" else "")
            }
            is PhantomLink.Result.Sent -> {
                val network = prefs.getString(K_PAY_NETWORK, "devnet") ?: "devnet"
                _uiState.update { it.copy(paySignatureReturned = true, payResult = paymentReceipt(network, result.signature)) }
            }
            is PhantomLink.Result.Failed -> {
                val kind = if (_uiState.value.payRequest != null && _uiState.value.paySummary != null && _uiState.value.payResult == null) "pay" else "msg"
                _uiState.update { if (kind == "pay") it.copy(payResult = result.message) else it.copy(message = result.message) }
            }
            is PhantomLink.Result.Cancelled -> showCancelled(result.kind)
            PhantomLink.Result.Ignored -> Unit
        }
    }

    /** Back in the app with no reply from Phantom (the sheet was closed): treat the pending request as cancelled. */
    fun onResumeFromWallet() {
        val kind = pendingPhantom ?: return
        pendingPhantom = null
        showCancelled(kind)
    }

    private fun showCancelled(kind: String) = _uiState.update {
        when (kind) {
            "send" -> it.copy(payResult = "Payment request cancelled in your wallet.", paySignatureReturned = false, work = null)
            "sign" -> it.copy(message = "Signature request cancelled in your wallet.", challenge = null)
            else -> it.copy(message = "Connection request cancelled in your wallet.")
        }
    }

    fun disconnect() = viewModelScope.launch {
        perform(WalletWork.Forget) {
            mwa.forget()
            phantom.forget()
            applyAddress(null, null, confirmed = false)
            _uiState.update { it.copy(payRequest = null, paySignatureReturned = false, paySummary = null, payResult = null) }
            null
        }
    }

    private fun challengeText() =
        "$appName devnet demo. This message does not approve a payment or grant application permissions. Challenge: ${UUID.randomUUID()}"

    private fun paySummary(fresh: PayClient.Intent) =
        "Network ${fresh.network}: send ${fresh.amountSol} SOL (${fresh.lamports} lamports) to " +
            "${fresh.recipient.take(4)}…${fresh.recipient.takeLast(4)}. Blockhash ${fresh.recentBlockhash.take(8)}…"

    private fun paymentReceipt(network: String, signature: String) =
        "Wallet returned a payment signature on $network. " +
            "Explorer: https://explorer.solana.com/tx/$signature?cluster=$network. Signature: $signature"

    private suspend fun perform(work: WalletWork, payRequest: ScanInput? = null, action: suspend () -> String?) {
        val recordAsPay = payRequest != null
        if (_uiState.value.isLoading) return
        _uiState.update {
            it.copy(
                work = work,
                message = if (recordAsPay) it.message else null,
                challenge = null,
                payRequest = payRequest ?: it.payRequest,
                paySignatureReturned = if (recordAsPay) false else it.paySignatureReturned,
                paySummary = if (recordAsPay) null else it.paySummary,
                payResult = if (recordAsPay) null else it.payResult,
            )
        }
        val dismiss = if (work == WalletWork.Connect || work == WalletWork.Sign || work == WalletWork.Pay) {
            val job = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
            dialogs.showProgress { job?.cancel() }
        } else null
        fun report(copy: String) {
            if (recordAsPay) _uiState.update { it.copy(payResult = copy) } else _uiState.update { it.copy(message = copy) }
        }
        try {
            val message = action()
            if (recordAsPay) _uiState.update { it.copy(payResult = message) } else _uiState.update { it.copy(message = message) }
        } catch (e: WalletException) {
            dismiss?.invoke()
            dialogs.showFailure(e)
            report(walletFailureCopy(e.failure))
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            report(e.message ?: "The payment intent could not be prepared.")
        } catch (e: IllegalArgumentException) {
            report(e.message ?: "The payment request is invalid.")
        } catch (_: Exception) {
            report("The wallet action did not complete. Try again.")
        } finally {
            dismiss?.invoke()
            _uiState.update { it.copy(work = null) }
        }
    }

    private companion object {
        const val K_ADDRESS = "address"
        const val K_SOURCE = "source"
        const val K_PAY_NETWORK = "pay_network"
    }
}
