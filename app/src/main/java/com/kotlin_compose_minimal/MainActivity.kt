package com.kotlin_compose_minimal

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kotlin_compose_minimal.ui.theme.KotlinComposeMinimalTheme
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import io.longtail.seeker.ActionHeight
import io.longtail.seeker.ControlCorner
import io.longtail.seeker.FieldHeading
import io.longtail.seeker.FieldPanel
import io.longtail.seeker.FieldReveal
import io.longtail.seeker.FieldStamp
import io.longtail.seeker.FieldStatus
import io.longtail.seeker.FieldTone
import io.longtail.seeker.ScanPanel
import io.longtail.seeker.SeekerMasthead
import io.longtail.seeker.ScanIntro
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()
    // Must be created in onCreate, before the Activity is STARTED.
    private lateinit var sender: ActivityResultSender

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sender = ActivityResultSender(this)
        if (savedInstanceState == null) model.onRedirect(intent?.data)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(0xFFF6F5F4.toInt(), 0xFF1D1C1B.toInt()),
        )
        setContent {
            KotlinComposeMinimalTheme {
                val walletState by model.uiState.collectAsStateWithLifecycle()
                val walletTarget = remember { BringIntoViewRequester() }
                val focus = LocalFocusManager.current
                val scope = rememberCoroutineScope()
                Scaffold(modifier = Modifier.fillMaxSize(), containerColor = MaterialTheme.colorScheme.background) { insets ->
                    Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                        Column(
                            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                                .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            SeekerMasthead {
                                focus.clearFocus()
                                model.refreshWalletAvailability()
                                scope.launch { walletTarget.bringIntoView() }
                            }
                            ScanIntro()
                            ScanPanel(
                                walletAddress = walletState.address,
                                walletBusy = walletState.isLoading,
                                payRequest = walletState.payRequest,
                                paySignatureReturned = walletState.paySignatureReturned,
                                paySummary = walletState.paySummary,
                                payResult = walletState.payResult,
                                onPay = { origin, request ->
                                    model.prepareAndSignPayment(this@MainActivity, sender, origin, request)
                                },
                            )
                            WalletDemo(
                                state = walletState,
                                headingAndControl = Modifier.bringIntoViewRequester(walletTarget),
                                onConnect = { model.connect(this@MainActivity, sender) },
                                onConnectPhantom = { model.connectWithPhantom(this@MainActivity) },
                                onSignMessage = { model.signMessage(this@MainActivity, sender) },
                                onDisconnect = { model.disconnect() },
                                onRefresh = { model.refreshWalletAvailability() },
                            )
                            Text("Payments use Solana Devnet",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "Data by CoinGecko API",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                WalletDialogs(model.dialogs)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        model.onRedirect(intent.data)
    }

    override fun onResume() {
        super.onResume()
        model.refreshWalletAvailability()
        model.onResumeFromWallet()
    }
}

@Composable
private fun WalletDemo(
    state: WalletUiState,
    headingAndControl: Modifier,
    onConnect: () -> Unit,
    onConnectPhantom: () -> Unit,
    onSignMessage: () -> Unit,
    onDisconnect: () -> Unit,
    onRefresh: () -> Unit,
) {
    FieldPanel {
        Column(headingAndControl, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FieldHeading("Wallet handoff")
            Text("Use an empty Devnet wallet. The test message does not authorize a transfer.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when (state.availability) {
                null -> {
                    FieldStatus("Not checked", "Check whether a wallet is available on this device.", FieldTone.Info)
                    OutlinedButton(onClick = onRefresh, shape = ControlCorner, modifier = Modifier.heightIn(min = ActionHeight)) {
                        Text("Check for wallet")
                    }
                }
                else -> if (state.address == null) {
                    if (state.availability == WalletAvailability.NONE) {
                        FieldStatus("No wallet app detected", "No Mobile Wallet Adapter wallet answered. Phantom can still connect through its link.", FieldTone.Warning)
                    }
                    Button(modifier = Modifier.testTag("wallet-connect").heightIn(min = ActionHeight), onClick = onConnect,
                        shape = ControlCorner, enabled = !state.isLoading) {
                        Text("Connect test wallet")
                    }
                    OutlinedButton(modifier = Modifier.testTag("wallet-connect-phantom").heightIn(min = ActionHeight), onClick = onConnectPhantom,
                        shape = ControlCorner, enabled = !state.isLoading) {
                        Text("Connect with Phantom (deeplink)")
                    }
                } else {
                    val label = if (state.confirmedThisSession) "Connected" else "Saved authorization"
                    FieldStamp("$label: ${state.address.take(4)}…${state.address.takeLast(4)}",
                        if (state.confirmedThisSession) FieldTone.Ready else FieldTone.Info)
                    if (!state.confirmedThisSession) {
                        Text("Saved on this device. The wallet must still approve any new request.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    state.seekerSignals?.let { FieldStatus("Seeker perks", it, FieldTone.Info) }
                    Button(onClick = onSignMessage, shape = ControlCorner,
                        modifier = Modifier.heightIn(min = ActionHeight), enabled = !state.isLoading) {
                        Text("Sign test message")
                    }
                }
            }
            if (state.address != null) {
                OutlinedButton(onClick = onDisconnect, shape = ControlCorner,
                    modifier = Modifier.heightIn(min = ActionHeight), enabled = !state.isLoading) {
                    Text("Forget wallet here")
                }
            }
        }
        FieldReveal(state.isLoading) {
            state.work?.let { work ->
                val (title, detail) = when (work) {
                    WalletWork.Restore -> "Checking saved authorization" to "Reading wallet preferences on this phone."
                    WalletWork.Connect -> "Waiting for wallet" to "Follow the connection prompt in the wallet, or cancel there."
                    WalletWork.Sign -> "Waiting for test message" to "Review the text challenge in your wallet. No transfer is being prepared."
                    WalletWork.Pay -> "Waiting for payment signature" to "Review the Devnet transfer in your wallet. A signature is not settlement confirmation."
                    WalletWork.Forget -> "Forgetting saved authorization" to "Clearing this app’s local wallet record."
                }
                FieldStatus(title, detail, FieldTone.Working)
            }
        }
        state.challenge?.let { SelectionContainer { Text(it, style = MaterialTheme.typography.bodySmall) } }
        state.message?.let { message ->
            val signed = message.startsWith("Wallet returned a signed test message.")
            SelectionContainer {
                FieldStatus(if (signed) "Test message returned" else "Wallet update", message,
                    if (signed) FieldTone.Ready else FieldTone.Warning)
            }
        }
    }
}
