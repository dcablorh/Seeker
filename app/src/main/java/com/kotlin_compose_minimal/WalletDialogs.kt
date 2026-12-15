package com.kotlin_compose_minimal

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerConnectException.Code
import com.solanamobile.seekerconnect.SeekerConnectPresenter

internal const val WALLET_PROGRESS_TITLE = "Continue in your wallet"
internal const val WALLET_PROGRESS_BODY = "Approve the connection request in your wallet. Some wallets take up to a minute to open the first time."

internal fun walletDialogCopy(code: Code): String = when (code) {
    Code.NO_WALLET_FOUND -> "No compatible Solana wallet is installed. Install one and try again."
    Code.ASSOCIATION_FAILED -> "We couldn't reach your wallet. Make sure a Solana wallet is set up, wait for it to finish opening, and try again."
    Code.AUTHORIZATION_DECLINED -> "You declined the connection in your wallet."
    Code.REQUEST_DECLINED -> "You declined the request in your wallet."
    Code.SESSION_CLOSED -> "The wallet closed before the request finished. Try again."
    Code.CANCELLED -> "Wallet action canceled."
    Code.WALLET_ERROR -> "Your wallet ran into an unexpected error."
}

/** Wallet-neutral replacement for the SDK's Seeker-branded dialogs. Works with any Mobile Wallet Adapter wallet. */
class WalletDialogState : SeekerConnectPresenter {
    sealed interface Shown {
        class Progress(val cancel: () -> Unit) : Shown
        class Error(val message: String) : Shown
    }

    var shown: Shown? by mutableStateOf(null)
        private set

    override fun interactionStarted(cancel: () -> Unit): () -> Unit {
        val progress = Shown.Progress(cancel)
        shown = progress
        return { if (shown === progress) shown = null }
    }

    override fun interactionFailed(error: SeekerConnectException) {
        shown = if (error.code == Code.CANCELLED) null else Shown.Error(walletDialogCopy(error.code))
    }

    fun dismiss() {
        shown = null
    }
}

@Composable
fun WalletDialogs(state: WalletDialogState) {
    when (val current = state.shown) {
        null -> Unit
        is WalletDialogState.Shown.Progress -> AlertDialog(
            onDismissRequest = {},
            icon = { CircularProgressIndicator() },
            title = { Text(WALLET_PROGRESS_TITLE) },
            text = { Text(WALLET_PROGRESS_BODY) },
            confirmButton = { TextButton(onClick = { current.cancel() }) { Text("Cancel") } },
        )
        is WalletDialogState.Shown.Error -> AlertDialog(
            onDismissRequest = { state.dismiss() },
            title = { Text("Wallet not connected") },
            text = { Text(current.message) },
            confirmButton = { TextButton(onClick = { state.dismiss() }) { Text("OK") } },
        )
    }
}
