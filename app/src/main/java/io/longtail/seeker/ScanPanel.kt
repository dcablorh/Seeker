package io.longtail.seeker

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Market(
    val name: String,
    val symbol: String,
    val price: String?,
    val reserve: String?,
    val signal: String,
    val lookupAt: String?,
    val demo: Boolean,
)

@Composable
fun ScanPanel() {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var code by rememberSaveable { mutableStateOf("") }
    var origin by rememberSaveable { mutableStateOf<String?>(null) }
    var request by remember { mutableStateOf<ScanInput?>(null) }
    var market by remember { mutableStateOf<Market?>(null) }
    var status by remember { mutableStateOf("") }
    var lookup by remember { mutableStateOf<Job?>(null) }
    var photoPending by rememberSaveable { mutableStateOf(false) }
    var photoReading by remember { mutableStateOf(false) }
    var cameraVersion by remember { mutableStateOf(0) }
    var showProxy by rememberSaveable { mutableStateOf(false) }

    fun clearUi() {
        lookup?.cancel()
        request = null
        market = null
        status = ""
    }

    fun inspect(value: String, isExample: Boolean) {
        clearUi()
        val input = try { ScanInput.parse(value) }
        catch (e: IllegalArgumentException) {
            status = e.message ?: "Enter a valid Solana mint or transfer request."
            return
        }
        focus.clearFocus()
        request = input
        val mint = input.mint
        val proxyOrigin = origin
        when {
            isExample -> {
                market = Market("USD Coin", "USDC", "1.00", "152000", "Example market data", null, true)
                status = "Example only. No live market lookup."
            }
            mint == null -> status = "Native SOL request. No token market lookup needed."
            proxyOrigin == null -> status = "Market data isn’t configured. Set up a proxy or try the marked example."
            else -> {
                status = "Checking CoinGecko market data…"
                lookup = scope.launch {
                    try {
                        val e = withContext(Dispatchers.IO) { MarketClient.lookup(proxyOrigin, mint) }
                        market = Market(
                            safeText(e.optString("name"), "Solana token"), safeText(e.optString("symbol"), "Unknown"),
                            if (e.isNull("priceUsd")) null else e.optString("priceUsd"),
                            if (e.isNull("reserveUsd")) null else e.optString("reserveUsd"),
                            safeText(e.optString("decision"), "Market data incomplete"),
                            safeText(e.optString("fetchedAt"), "unavailable"), false,
                        )
                        status = "Market data available."
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (e: IllegalStateException) {
                        status = e.message ?: "Market data is unavailable."
                    } catch (_: Exception) {
                        status = "Can’t reach the data proxy. Check your connection and retry."
                    }
                }
            }
        }
    }

    val photo = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        photoPending = false
        val capture = ScanPhotoProvider.file(context)
        context.revokeUriPermission(ScanPhotoProvider.URI,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        if (result.resultCode != Activity.RESULT_OK) {
            capture.delete()
            status = "Photo not taken. You can still paste a code."
        } else {
            status = "Reading QR photo…"
            photoReading = true
            val version = ++cameraVersion
            scope.launch {
                val decoded = try {
                    withContext(Dispatchers.IO) {
                        try { QrPhoto.decode(capture) }
                        catch (_: Exception) { null }
                        finally { capture.delete() }
                    }
                } finally { photoReading = false }
                if (version == cameraVersion) {
                    if (decoded == null) status = "No QR code found. Frame it closer, retake, or paste."
                    else {
                        code = decoded.take(1501)
                        inspect(code, false)
                    }
                }
            }
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Inspect a QR code", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() })
            Text("Take a photo or paste a mint address or Solana Pay transfer request.")
            Button(enabled = !photoPending && !photoReading, onClick = {
                val capture = ScanPhotoProvider.file(context)
                if (capture.exists() && !capture.delete()) {
                    status = "Couldn’t prepare a temporary photo. Paste a code instead."
                    return@Button
                }
                clearUi()
                val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                    .putExtra(MediaStore.EXTRA_OUTPUT, ScanPhotoProvider.URI)
                    .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                intent.clipData = ClipData.newRawUri("temporary QR photo", ScanPhotoProvider.URI)
                try {
                    photoPending = true
                    photo.launch(intent)
                } catch (_: RuntimeException) {
                    photoPending = false
                    status = "Camera unavailable. Paste a code or use an example."
                }
            }) { Text("Take QR photo") }
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.take(1501); cameraVersion++; clearUi() },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Mint or Solana Pay request") },
                minLines = 1,
                maxLines = 3,
            )
            OutlinedButton(onClick = { cameraVersion++; inspect(code, false) }) { Text("Inspect input") }
            TextButton(onClick = {
                cameraVersion++; code = ScanInput.USDC; inspect(code, true)
            }) { Text("Use offline token example") }
            TextButton(onClick = {
                cameraVersion++; code = ScanInput.DEMO_PAYMENT; inspect(code, true)
            }) { Text("Use offline payment example") }
        }
    }
    if (status.isNotEmpty()) Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    request?.takeIf { it.payment() }?.let { input ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (input.example) "DEMO REQUEST" else "UNVERIFIED REQUEST",
                    style = MaterialTheme.typography.labelLarge)
                val token = when (input.mint) {
                    null -> " SOL"
                    ScanInput.USDC -> " USDC"
                    else -> " tokens"
                }
                Text("Transfer preview", style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() })
                Detail("Amount", input.amount?.toPlainString()?.plus(token) ?: "Not specified")
                input.label?.takeIf { it.isNotEmpty() }?.let { Detail("Label supplied by request", it) }
                Detail("Recipient encoded in request", input.recipient)
                input.mint?.let { Detail("Requested token mint", it) }
                Text("A label doesn't verify the merchant. No transaction has been created or sent.")
            }
        }
    }
    market?.let { data ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (data.demo) "DEMO MARKET DATA" else "SOLANA MARKET DATA",
                    style = MaterialTheme.typography.labelLarge)
                Text("${data.name} · ${data.symbol}", style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() })
                request?.mint?.let { Detail("Mint", it) }
                Detail("Price in USD", formatUsd(data.price))
                Detail("Reported pool reserves", formatUsd(data.reserve))
                Detail("Market signal", data.signal)
                Text("Reserves are not a quote. This does not detect scams or verify a recipient.")
                if (data.demo) Text("Illustrative values. No CoinGecko response was fetched.")
                else {
                    TextButton(onClick = { uriHandler.openUri("https://www.coingecko.com/en/api") }) {
                        Text("Data by CoinGecko API")
                    }
                    Text("Lookup time: ${data.lookupAt}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    OutlinedButton(onClick = { showProxy = true }) { Text("Configure market proxy") }
    if (showProxy) {
        var draft by remember { mutableStateOf(origin.orEmpty()) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showProxy = false },
            title = { Text("CoinGecko data proxy") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Use a team-controlled HTTPS origin. The public mint is the only scan data sent.")
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it.take(500); error = null },
                        label = { Text("HTTPS origin") },
                        singleLine = true,
                        isError = error != null,
                        supportingText = { error?.let { Text(it) } },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        origin = if (draft.isBlank()) null else MarketClient.origin(draft)
                        cameraVersion++; clearUi(); showProxy = false
                        status = if (origin == null) "Market proxy cleared." else "Proxy set. Inspect a mint to look it up."
                    } catch (e: IllegalArgumentException) { error = e.message }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showProxy = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodyMedium) }
    }
}

private fun formatUsd(s: String?): String {
    if (s == null || s.length > 120 || !Regex("""[0-9]+(\.[0-9]+)?""").matches(s)) return "Unavailable"
    val n = BigDecimal(s)
    if (n.signum() > 0 && n < BigDecimal("0.00000001")) return "< \$0.00000001"
    return "\$" + n.setScale(n.scale().coerceIn(2, 8), RoundingMode.HALF_UP).toPlainString()
}

private fun safeText(s: String?, fallback: String): String = s.orEmpty()
    .replace(Regex("""[\p{Cc}\p{Cf}]"""), "").trim().take(100).ifEmpty { fallback }
