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
import com.solanamobile.seekerconnect.WalletAvailability
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class WalletWork { Restore, Connect, Sign, Forget }

data class WalletUiState(
    val address: String? = null,
    val work: WalletWork? = null,
    val availability: WalletAvailability? = null,
    val confirmedThisSession: Boolean = false,
    val message: String? = null,
    val challenge: String? = null,
) {
    val isLoading: Boolean get() = work != null
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val dialogs = SeekerConnectDialogState()

    // Replace with your app's own domain and host a Digital Asset Links file there so
    // wallets can verify your app identity: https://docs.solanamobile.com/android-native/using_mobile_wallet_adapter
    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("Seeker Scan & Pay (devnet demo)", application.getString(R.string.wallet_identity_uri), "favicon.ico"),
            chain = "solana:devnet",
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application),
        dialogs,
    )

    private val _uiState = MutableStateFlow(WalletUiState())
    val uiState: StateFlow<WalletUiState> = _uiState.asStateFlow()

    init {
        seekerConnect.authorization
            .onEach { authorization -> _uiState.update { it.copy(address = authorization?.accounts?.firstOrNull()?.address) } }
            .launchIn(viewModelScope)
        viewModelScope.launch { perform(WalletWork.Restore) { seekerConnect.restore(); null } }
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
            val message = "Seeker Scan & Pay devnet demo. This message does not approve a payment or grant application permissions. Challenge: ${UUID.randomUUID()}"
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
            _uiState.update { it.copy(confirmedThisSession = false) }
            null
        }
    }

    private suspend fun perform(work: WalletWork, action: suspend () -> String?) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(work = work, message = null, challenge = null) }
        try {
            val message = action()
            _uiState.update { it.copy(message = message) }
        } catch (e: SeekerConnectException) {
            if (e.code == SeekerConnectException.Code.NO_WALLET_FOUND) refreshWalletAvailability()
            _uiState.update { it.copy(message = walletFailureCopy(e.code)) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _uiState.update { it.copy(message = "The wallet action did not complete. Try again.") }
        } finally {
            _uiState.update { it.copy(work = null) }
        }
    }
}
