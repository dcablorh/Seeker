package com.kotlin_compose_minimal

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal const val WALLET_PROGRESS_TITLE = "Continue in your wallet"
internal const val WALLET_PROGRESS_BODY = "Approve the connection request in your wallet. If the wallet takes a while to open, wait for it to finish, or use Connect with Phantom."

internal fun walletDialogCopy(code: WalletFailure): String = when (code) {
    WalletFailure.NO_WALLET -> "No compatible Solana wallet is installed. Install one and try again."
    WalletFailure.ASSOCIATION_FAILED -> "We couldn't reach your wallet. Make sure a Solana wallet is set up, wait for it to finish opening, and try again."
    WalletFailure.AUTHORIZATION_DECLINED -> "You declined the connection in your wallet."
    WalletFailure.REQUEST_DECLINED -> "You declined the request in your wallet."
    WalletFailure.SESSION_CLOSED -> "The wallet closed before the request finished. Try again."
    WalletFailure.CANCELLED -> "Wallet action canceled."
    WalletFailure.WALLET_ERROR -> "Your wallet ran into an unexpected error."
}

/** Wallet-neutral progress and error dialogs for every wallet path. */
class WalletDialogState {
    sealed interface Shown {
        class Progress(val cancel: () -> Unit) : Shown
        class Error(val message: String) : Shown
    }

    var shown: Shown? by mutableStateOf(null)
        private set

    fun showProgress(cancel: () -> Unit): () -> Unit {
        val progress = Shown.Progress(cancel)
        shown = progress
        return { if (shown === progress) shown = null }
    }

    fun showFailure(error: WalletException) {
        shown = if (error.failure == WalletFailure.CANCELLED) null else Shown.Error(walletDialogCopy(error.failure))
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
