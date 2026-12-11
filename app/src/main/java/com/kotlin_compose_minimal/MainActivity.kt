package com.kotlin_compose_minimal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kotlin_compose_minimal.ui.theme.KotlinComposeMinimalTheme
import com.solanamobile.seekerconnect.WalletAvailability
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import io.longtail.seeker.ScanPanel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            KotlinComposeMinimalTheme {
                val walletState by model.uiState.collectAsStateWithLifecycle()
                val walletTarget = remember { BringIntoViewRequester() }
                val focus = LocalFocusManager.current
                val scope = rememberCoroutineScope()
                Scaffold(modifier = Modifier.fillMaxSize()) { insets ->
                    Column(
                        modifier = Modifier.fillMaxSize().padding(insets).imePadding()
                            .verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        Text("LONG TAIL  /  SEEKER MOBILE", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "Scan first.\nPay informed.",
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.displaySmall,
                        )
                        Text("Preview a Solana token or payment request before opening a wallet.")
                        OutlinedButton(onClick = {
                            focus.clearFocus()
                            model.refreshWalletAvailability()
                            scope.launch { walletTarget.bringIntoView() }
                        }) { Text("Go to wallet test") }
                        ScanPanel()
                        WalletDemo(
                            state = walletState,
                            headingAndControl = Modifier.bringIntoViewRequester(walletTarget),
                            onConnect = { model.connect(this@MainActivity) },
                            onSignMessage = { model.signMessage(this@MainActivity) },
                            onDisconnect = { model.disconnect() },
                            onRefresh = { model.refreshWalletAvailability() },
                        )
                    }
                }
                SeekerConnectDialogs(model.dialogs)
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
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Column(headingAndControl, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Wallet connection test", style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() })
                Text("Devnet only. Use a test wallet with no funds. This can sign a text challenge, not a transfer.")
                when (state.availability) {
                    null -> {
                        Text("Wallet availability has not been checked.")
                        OutlinedButton(onClick = onRefresh) { Text("Check for wallet") }
                    }
                    WalletAvailability.NONE -> {
                        Text(NO_WALLET_COPY, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        Text("Install Fake Wallet on a test device or use a compatible Solana wallet.")
                        OutlinedButton(onClick = onRefresh) { Text("Check again") }
                    }
                    else -> if (state.address == null) {
                        val connectModifier = Modifier.testTag("wallet-connect")
                        if (state.availability == WalletAvailability.CERTIFIED) {
                            SeekerConnectButton(modifier = connectModifier, onClick = onConnect, enabled = !state.isLoading)
                        } else {
                            Button(modifier = connectModifier, onClick = onConnect, enabled = !state.isLoading) {
                                Text("Connect test wallet")
                            }
                        }
                    } else {
                        val label = if (state.confirmedThisSession) "Connected" else "Saved authorization"
                        Text("$label: ${state.address.take(4)}…${state.address.takeLast(4)}")
                        Button(onClick = onSignMessage, enabled = !state.isLoading) { Text("Sign test message") }
                    }
                }
                if (state.address != null) {
                    OutlinedButton(onClick = onDisconnect, enabled = !state.isLoading) { Text("Forget wallet here") }
                }
            }
            if (state.isLoading) Text("Waiting for wallet…", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            state.challenge?.let { SelectionContainer { Text(it, style = MaterialTheme.typography.bodySmall) } }
            state.message?.let { message ->
                SelectionContainer {
                    Text(message, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
        }
    }
}
