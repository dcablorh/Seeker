package com.kotlin_compose_minimal

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.ComponentActivity
import com.solana.mobilewalletadapter.clientlib.protocol.MobileWalletAdapterClient
import com.solana.mobilewalletadapter.clientlib.scenario.LocalAssociationIntentCreator
import com.solana.mobilewalletadapter.clientlib.scenario.LocalAssociationScenario
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerLink
import com.solanamobile.seekerconnect.SeekerWallet
import com.solanamobile.seekerconnect.WalletAvailability
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solana.mobilewalletadapter.common.protocol.SessionProperties
import com.solana.mobilewalletadapter.common.util.NotifyOnCompleteFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeoutException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Mobile Wallet Adapter transport that works with any MWA wallet (Seeker wallet, Phantom, Solflare,
 * Backpack, Exodus, Fake Wallet).
 *
 * It opens the standard `solana-wallet:` local association (or the Seeker wallet's endpoint-specific
 * App Link when that wallet is installed) with a plain `startActivity`. The session is kept alive by the
 * local WebSocket handshake, not by the wallet activity's result code. Several wallets open through a
 * trampoline or new-task activity that reports an immediate result to the caller, so tying the session to
 * that result would close it before the wallet has connected.
 */
class AnyWalletSeekerLink(context: Context) : SeekerLink<ComponentActivity> {
    private val packageManager: PackageManager = context.applicationContext.packageManager
    private val availability = MwaSeekerLink(context)

    override fun walletAvailability(config: SeekerConnectConfig): WalletAvailability =
        availability.walletAvailability(config)

    override suspend fun <T> transact(
        host: ComponentActivity,
        config: SeekerConnectConfig,
        lastWalletBaseUri: String?,
        block: suspend (SeekerWallet) -> T,
    ): T {
        val (endpointPrefix, walletPackage) = target(config, lastWalletBaseUri)
        val scenario = LocalAssociationScenario(ASSOCIATION_CLIENT_TIMEOUT_MS)
        val wallet = try {
            val intent = LocalAssociationIntentCreator.createAssociationIntent(endpointPrefix, scenario.port, scenario.session)
            if (walletPackage != null) intent.setPackage(walletPackage)
            // Start listening before the wallet is launched so it can connect straight away.
            val clientFuture = scenario.start()
            withContext(Dispatchers.Main.immediate) {
                try {
                    host.startActivity(intent)
                } catch (e: ActivityNotFoundException) {
                    throw SeekerConnectException(SeekerConnectException.Code.NO_WALLET_FOUND, "No Mobile Wallet Adapter wallet is installed", e)
                }
            }
            val client = withTimeoutOrNull(config.associationTimeoutMs) { clientFuture.await() }
                ?: throw SeekerConnectException(SeekerConnectException.Code.ASSOCIATION_FAILED, "No wallet completed association within ${config.associationTimeoutMs} ms")
            newWallet(client, scenario.session.sessionProperties.protocolVersion, config)
        } catch (e: CancellationException) {
            closeQuietly(scenario)
            throw e
        } catch (e: Throwable) {
            closeQuietly(scenario)
            throw toSeekerConnectException(e)
        }
        try {
            return block(wallet)
        } finally {
            closeQuietly(scenario)
        }
    }

    private suspend fun closeQuietly(scenario: LocalAssociationScenario) = withContext(NonCancellable) {
        withTimeoutOrNull(CLOSE_TIMEOUT_MS) {
            try {
                scenario.close().await()
            } catch (_: Exception) {
            }
        }
        Unit
    }

    /** The Seeker wallet's own App Link when installed, otherwise the generic solana-wallet scheme. */
    private fun target(config: SeekerConnectConfig, lastWalletBaseUri: String?): Pair<Uri?, String?> {
        for (base in listOfNotNull(lastWalletBaseUri, config.firstConnectWalletBaseUri)) {
            val pkg = walletFor(base) ?: continue
            return Uri.parse(base) to pkg
        }
        if (mwaWallets().isEmpty()) {
            throw SeekerConnectException(SeekerConnectException.Code.NO_WALLET_FOUND, "No Mobile Wallet Adapter wallet is installed")
        }
        return null to null
    }

    private fun walletFor(baseUri: String): String? {
        val resolved = packageManager.resolveActivity(viewIntent(associationUri(Uri.parse(baseUri))), PackageManager.MATCH_DEFAULT_ONLY)
        val pkg = resolved?.activityInfo?.packageName ?: return null
        return pkg.takeIf { it in mwaWallets() }
    }

    private fun mwaWallets(): Set<String> =
        packageManager.queryIntentActivities(viewIntent(associationUri(null)), PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }
            .toSet()

    private fun viewIntent(uri: Uri) = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)

    private fun associationUri(base: Uri?): Uri {
        val builder = base?.buildUpon()?.clearQuery()?.fragment(null) ?: Uri.Builder().scheme("solana-wallet")
        return builder.appendEncodedPath("v1/associate/local").build()
    }

    /** The SDK's own wallet client wrapper (authorize, sign messages, sign and send) is package-private, so build it reflectively. */
    private fun newWallet(client: MobileWalletAdapterClient, version: SessionProperties.ProtocolVersion, config: SeekerConnectConfig): SeekerWallet =
        Class.forName(WALLET_CLASS)
            .getConstructor(MobileWalletAdapterClient::class.java, SessionProperties.ProtocolVersion::class.java, SeekerConnectConfig::class.java)
            .newInstance(client, version, config) as SeekerWallet

    private fun toSeekerConnectException(e: Throwable): SeekerConnectException {
        if (e is SeekerConnectException) return e
        val cause = (e as? ExecutionException)?.cause ?: e
        if (cause is SeekerConnectException) return cause
        val code = when (cause) {
            is LocalAssociationScenario.ConnectionFailedException -> SeekerConnectException.Code.ASSOCIATION_FAILED
            is TimeoutException -> SeekerConnectException.Code.ASSOCIATION_FAILED
            else -> SeekerConnectException.Code.SESSION_CLOSED
        }
        return SeekerConnectException(code, cause.message ?: "The wallet session did not start", cause)
    }

    private suspend fun <R> NotifyOnCompleteFuture<R>.await(): R = suspendCancellableCoroutine { cont ->
        notifyOnComplete { future ->
            try {
                cont.resume(future.get())
            } catch (e: Throwable) {
                cont.resumeWithException(e)
            }
        }
        cont.invokeOnCancellation { cancel(true) }
    }

    private companion object {
        const val WALLET_CLASS = "com.solanamobile.seekerconnect.android.MwaSeekerWallet"
        const val ASSOCIATION_CLIENT_TIMEOUT_MS = 90_000
        const val CLOSE_TIMEOUT_MS = 5_000L
    }
}
