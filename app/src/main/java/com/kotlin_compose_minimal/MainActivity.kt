package com.kotlin_compose_minimal

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kotlin_compose_minimal.ui.theme.KotlinComposeMinimalTheme
import com.solanamobile.seekerconnect.WalletAvailability
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import io.longtail.seeker.ActionHeight
import io.longtail.seeker.ControlCorner
import io.longtail.seeker.FieldHeading
import io.longtail.seeker.FieldPanel
import io.longtail.seeker.FieldReveal
import io.longtail.seeker.FieldStamp
import io.longtail.seeker.FieldStatus
import io.longtail.seeker.FieldTone
import io.longtail.seeker.ScanPanel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            KotlinComposeMinimalTheme {
                val walletState by model.uiState.collectAsStateWithLifecycle()
                val walletTarget = remember { BringIntoViewRequester() }
                val focus = LocalFocusManager.current
                val scope = rememberCoroutineScope()
                Scaffold(modifier = Modifier.fillMaxSize(), containerColor = MaterialTheme.colorScheme.background) { insets ->
                    Box(Modifier.fillMaxSize().padding(insets).imePadding(), contentAlignment = Alignment.TopCenter) {
                        Column(
                            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                                .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            FieldStamp("SEEKER  /  FIELDKIT", FieldTone.Ready)
                            Text(
                                "Know the code.",
                                modifier = Modifier.semantics { heading() },
                                style = MaterialTheme.typography.displayMedium,
                            )
                            Text(
                                "Read a Solana mint or payment request before opening a wallet.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(
                                modifier = Modifier.heightIn(min = ActionHeight), shape = ControlCorner,
                                onClick = {
                                    focus.clearFocus()
                                    model.refreshWalletAvailability()
                                    scope.launch { walletTarget.bringIntoView() }
                                },
                            ) { Text("Go to wallet test") }
                            ScanPanel(
                                walletAddress = walletState.address,
                                walletBusy = walletState.isLoading,
                                paySummary = walletState.paySummary,
                                payResult = walletState.payResult,
                                onPay = { origin, request ->
                                    model.prepareAndSignPayment(this@MainActivity, origin, request)
                                },
                            )
                            WalletDemo(
                                state = walletState,
                                headingAndControl = Modifier.bringIntoViewRequester(walletTarget),
                                onConnect = { model.connect(this@MainActivity) },
                                onSignMessage = { model.signMessage(this@MainActivity) },
                                onDisconnect = { model.disconnect() },
                                onRefresh = { model.refreshWalletAvailability() },
                            )
                            Text("Devnet live path  •  Signatures only from the wallet",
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
                SeekerConnectDialogs(model.dialogs, darkTheme = true)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        model.refreshWalletAvailability()
    }
}

@Composable
private fun WalletDemo(
    state: WalletUiState,
    headingAndControl: Modifier,
    onConnect: () -> Unit,
    onSignMessage: () -> Unit,
    onDisconnect: () -> Unit,
    onRefresh: () -> Unit,
) {
    FieldPanel {
        Column(headingAndControl, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FieldStamp("03 / DEVNET")
            FieldHeading("Wallet connection test")
            Text("Use an empty test wallet. This is a text challenge, not a transfer.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when (state.availability) {
                null -> {
                    FieldStatus("Not checked", "Check whether a wallet is available on this device.", FieldTone.Info)
                    OutlinedButton(onClick = onRefresh, shape = ControlCorner, modifier = Modifier.heightIn(min = ActionHeight)) {
                        Text("Check for wallet")
                    }
                }
                WalletAvailability.NONE -> {
                    FieldStatus("Wallet not available", NO_WALLET_COPY, FieldTone.Warning)
                    Text("Install Fake Wallet on a test device or use a compatible Solana wallet.", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onRefresh, shape = ControlCorner, modifier = Modifier.heightIn(min = ActionHeight)) {
                        Text("Check again")
                    }
                }
                else -> if (state.address == null) {
                    val connectModifier = Modifier.testTag("wallet-connect").heightIn(min = ActionHeight)
                    if (state.availability == WalletAvailability.CERTIFIED) {
                        SeekerConnectButton(modifier = connectModifier, onClick = onConnect, enabled = !state.isLoading)
                    } else {
                        Button(modifier = connectModifier, onClick = onConnect, shape = ControlCorner, enabled = !state.isLoading) {
                            Text("Connect test wallet")
                        }
                    }
                } else {
                    val label = if (state.confirmedThisSession) "Connected" else "Saved authorization"
                    FieldStamp("$label: ${state.address.take(4)}…${state.address.takeLast(4)}",
                        if (state.confirmedThisSession) FieldTone.Ready else FieldTone.Info)
                    if (!state.confirmedThisSession) {
                        Text("Saved on this device. The wallet must still approve any new request.",
                            style = MaterialTheme.typography.bodySmall)
                    }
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
                    WalletWork.Pay -> "Waiting for payment signature" to "Review the unsigned transfer in your wallet. Confirmation only if the wallet returns a signature."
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
