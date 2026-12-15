package com.kotlin_compose_minimal

import android.app.Application
import androidx.activity.ComponentActivity
import kotlin.coroutines.cancellation.CancellationException
import java.util.UUID
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerSignAndSendOptions
import com.solanamobile.seekerconnect.WalletAvailability
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import io.longtail.seeker.PayClient
import io.longtail.seeker.ScanInput
import io.longtail.seeker.SeekerClient
import io.longtail.seeker.DEFAULT_PROXY_ORIGIN
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class WalletWork { Restore, Connect, Sign, Forget, Pay }

data class WalletUiState(
    val address: String? = null,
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

    // Identity URI is the hosted Seeker proxy origin (serves /icon.png). Override with -PseekerIdentityOrigin.
    // See https://docs.solanamobile.com/android-native/using_mobile_wallet_adapter
    private val appName = application.getString(R.string.app_name)
    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity(appName, application.getString(R.string.wallet_identity_uri), "icon.png"),
            chain = "solana:devnet",
            // Wallets such as Phantom can take 30-60 s to cold start; keep the local session open that long.
            associationTimeoutMs = 120_000L,
        ),
        AnyWalletSeekerLink(application),
        SharedPreferencesAuthorizationCache(application),
        dialogs,
    )

    private val _uiState = MutableStateFlow(WalletUiState())
    val uiState: StateFlow<WalletUiState> = _uiState.asStateFlow()

    init {
        seekerConnect.authorization
            .onEach { authorization ->
                val address = authorization?.accounts?.firstOrNull()?.address
                val changed = address != _uiState.value.address
                _uiState.update { it.copy(address = address, seekerSignals = if (changed) null else it.seekerSignals) }
                if (address != null && changed) loadSeekerSignals(address)
            }
            .launchIn(viewModelScope)
        viewModelScope.launch { perform(WalletWork.Restore) { seekerConnect.restore(); null } }
    }

    private fun loadSeekerSignals(address: String) = viewModelScope.launch {
        _uiState.update { it.copy(seekerSignals = "Checking Seeker Genesis Token and SKR…") }
        val text = try {
            withContext(Dispatchers.IO) { SeekerClient.summary(DEFAULT_PROXY_ORIGIN, address) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            "Seeker Genesis Token and SKR check unavailable right now."
        }
        if (_uiState.value.address == address) _uiState.update { it.copy(seekerSignals = text) }
    }

    fun refreshWalletAvailability(): WalletAvailability? {
        val availability = try {
            seekerConnect.walletAvailability()
        } catch (_: Exception) {
            null
        }
        _uiState.update { it.copy(availability = availability) }
        return availability
    }

    fun connect(host: ComponentActivity) = host.lifecycleScope.launch {
        perform(WalletWork.Connect) {
            if (refreshWalletAvailability() == WalletAvailability.NONE) {
                NO_WALLET_COPY
            } else {
                seekerConnect.connect(host)
                _uiState.update { it.copy(confirmedThisSession = true) }
                null
            }
        }
    }

    fun signMessage(host: ComponentActivity) = host.lifecycleScope.launch {
        perform(WalletWork.Sign) {
            if (refreshWalletAvailability() == WalletAvailability.NONE) return@perform NO_WALLET_COPY
            val address = checkNotNull(_uiState.value.address)
            val message = "${appName} devnet demo. This message does not approve a payment or grant application permissions. Challenge: ${UUID.randomUUID()}"
            _uiState.update { it.copy(challenge = message) }
            val challenge = message.encodeToByteArray()
            val signed = seekerConnect.signMessages(host, listOf(address), listOf(challenge)).single()
            // MWA sign_messages returns the original message with the requested signatures appended.
            val signature = appendedWalletSignature(challenge, signed)
            "Wallet returned a signed test message. No payment. Signature: ${Base58.encodeToString(signature)}"
        }
    }

    fun disconnect() = viewModelScope.launch {
        perform(WalletWork.Forget) {
            seekerConnect.disconnect()
            _uiState.update { it.copy(confirmedThisSession = false, payRequest = null, paySignatureReturned = false, paySummary = null, payResult = null) }
            null
        }
    }

    /**
     * Builds a live unsigned Solana Pay transfer via the HTTPS backend, then asks the
     * wallet to sign and send. Never invents a signature if the wallet declines or fails.
     */
    fun prepareAndSignPayment(host: ComponentActivity, origin: String, request: ScanInput) =
        host.lifecycleScope.launch {
            perform(WalletWork.Pay, payRequest = request) {
                if (refreshWalletAvailability() == WalletAvailability.NONE) return@perform NO_WALLET_COPY
                val address = _uiState.value.address
                    ?: return@perform "Connect a wallet before preparing a live payment."
                // Open the wallet session first, then build the transfer inside it. Devnet blockhashes can
                // expire in well under a minute, so fetching one before a slow wallet launch made sends fail
                // with BlockhashNotFound. Fetching it after the session is ready keeps the window short.
                var prepared: PayClient.Intent? = null
                val signatures = seekerConnect.transact<List<ByteArray>>(host) { _ ->
                    val fresh = withContext(Dispatchers.IO) { PayClient.prepare(origin, address, request) }
                    prepared = fresh
                    val summary = "Network ${fresh.network}: send ${fresh.amountSol} SOL " +
                        "(${fresh.lamports} lamports) to ${fresh.recipient.take(4)}…${fresh.recipient.takeLast(4)}. " +
                        "Blockhash ${fresh.recentBlockhash.take(8)}…"
                    _uiState.update { it.copy(paySummary = summary, challenge = fresh.disclaimer) }
                    signAndSendTransactions(listOf(fresh.transaction), SeekerSignAndSendOptions())
                }
                val intent = prepared ?: return@perform "The payment intent could not be prepared."
                val signature = signatures.singleOrNull()
                    ?: return@perform "Wallet returned no payment signature. No confirmation is claimed."
                _uiState.update { it.copy(paySignatureReturned = true) }
                "Wallet returned a payment signature on ${intent.network}. " +
                    "Explorer: https://explorer.solana.com/tx/${Base58.encodeToString(signature)}?cluster=${intent.network}. " +
                    "Signature: ${Base58.encodeToString(signature)}"
            }
        }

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
        try {
            val message = action()
            if (recordAsPay) _uiState.update { it.copy(payResult = message) }
            else _uiState.update { it.copy(message = message) }
        } catch (e: SeekerConnectException) {
            if (e.code == SeekerConnectException.Code.NO_WALLET_FOUND) refreshWalletAvailability()
            val copy = walletFailureCopy(e.code)
            if (recordAsPay) _uiState.update { it.copy(payResult = copy) }
            else _uiState.update { it.copy(message = copy) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            val copy = e.message ?: "The payment intent could not be prepared."
            if (recordAsPay) _uiState.update { it.copy(payResult = copy) }
            else _uiState.update { it.copy(message = copy) }
        } catch (e: IllegalArgumentException) {
            val copy = e.message ?: "The payment request is invalid."
            if (recordAsPay) _uiState.update { it.copy(payResult = copy) }
            else _uiState.update { it.copy(message = copy) }
        } catch (_: Exception) {
            val copy = "The wallet action did not complete. Try again."
            if (recordAsPay) _uiState.update { it.copy(payResult = copy) }
            else _uiState.update { it.copy(message = copy) }
        } finally {
            _uiState.update { it.copy(work = null) }
        }
    }
}
