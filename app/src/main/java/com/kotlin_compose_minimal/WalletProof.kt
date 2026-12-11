package com.kotlin_compose_minimal

import com.solanamobile.seekerconnect.SeekerConnectException.Code

internal const val NO_WALLET_COPY = "No compatible Solana wallet is installed."
internal fun walletFailureCopy(code: Code): String = when (code) {
    Code.NO_WALLET_FOUND -> NO_WALLET_COPY
    Code.ASSOCIATION_FAILED -> "The wallet did not connect. Return to the app and try again."
    Code.AUTHORIZATION_DECLINED -> "Wallet connection declined."
    Code.REQUEST_DECLINED -> "The wallet declined the request."
    Code.SESSION_CLOSED -> "The wallet closed before the request finished."
    Code.CANCELLED -> "Wallet action canceled."
    Code.WALLET_ERROR -> "The wallet could not complete the request. Try again."
}


internal fun appendedWalletSignature(challenge: ByteArray, signedPayload: ByteArray): ByteArray {
    require(signedPayload.size == challenge.size + 64 && challenge.indices.all {
        signedPayload[it] == challenge[it]
    }) { "The wallet response did not bind the signature to this challenge." }
    return signedPayload.copyOfRange(challenge.size, signedPayload.size)
}
