package com.kotlin_compose_minimal

enum class WalletFailure { NO_WALLET, ASSOCIATION_FAILED, AUTHORIZATION_DECLINED, REQUEST_DECLINED, SESSION_CLOSED, CANCELLED, WALLET_ERROR }

class WalletException(val failure: WalletFailure, message: String? = null, cause: Throwable? = null) : Exception(message, cause)

internal const val NO_WALLET_COPY = "No compatible Solana wallet is installed."
internal fun walletFailureCopy(code: WalletFailure): String = when (code) {
    WalletFailure.NO_WALLET -> NO_WALLET_COPY
    WalletFailure.ASSOCIATION_FAILED -> "The wallet did not connect. Return to the app and try again."
    WalletFailure.AUTHORIZATION_DECLINED -> "Wallet connection declined."
    WalletFailure.REQUEST_DECLINED -> "The wallet declined the request."
    WalletFailure.SESSION_CLOSED -> "The wallet closed before the request finished."
    WalletFailure.CANCELLED -> "Wallet action canceled."
    WalletFailure.WALLET_ERROR -> "The wallet could not complete the request. Try again."
}

internal fun appendedWalletSignature(challenge: ByteArray, signedPayload: ByteArray): ByteArray {
    require(signedPayload.size == challenge.size + 64 && challenge.indices.all {
        signedPayload[it] == challenge[it]
    }) { "The wallet response did not bind the signature to this challenge." }
    return signedPayload.copyOfRange(challenge.size, signedPayload.size)
}
