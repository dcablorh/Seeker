package io.longtail.seeker

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontFamily
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Public hosted proxy (no secrets): judges get live CoinGecko lookups on first launch. Editable in "Configure market proxy". */
const val DEFAULT_PROXY_ORIGIN = "https://seeker-proxy.vercel.app"

private data class Market(
    val name: String,
    val symbol: String,
    val price: String?,
    val reserve: String?,
    val signal: String,
    val lookupAt: String?,
    val demo: Boolean,
    val volume24h: String? = null,
    val change24h: String? = null,
    val topPool: String? = null,
    val safety: String? = null,
    val flags: List<String> = emptyList(),
)

private fun optDecimal(o: org.json.JSONObject?, key: String): String? =
    if (o == null || o.isNull(key)) null else o.optString(key).takeIf { it.isNotEmpty() }

private fun summarizePool(p: org.json.JSONObject?): String? {
    if (p == null) return null
    val name = safeText(p.optString("name"), "Pool")
    val dex = if (p.isNull("dex")) null else safeText(p.optString("dex"), "")
    val reserve = formatUsd(optDecimal(p, "reserveUsd"))
    return name + (if (dex.isNullOrEmpty()) "" else " on $dex") + " · reserves $reserve"
}

private fun summarizeSafety(s: org.json.JSONObject?): String? {
    if (s == null) return null
    fun f(key: String) = if (s.isNull(key)) "unavailable" else safeText(s.optString(key), "unavailable")
    val score = if (s.isNull("gtScore")) "unavailable" else s.optDouble("gtScore").toString()
    val top10 = if (s.isNull("top10HolderPct")) "unavailable" else safeText(s.optString("top10HolderPct"), "unavailable") + "%"
    return "Mint authority: " + f("mintAuthority") + " · Freeze authority: " + f("freezeAuthority") + " · Honeypot: " + f("honeypot") + "\n" +
        "GT score: $score · Top 10 holders: $top10"
}

private fun formatPct(s: String?): String {
    if (s == null || s.length > 40 || !Regex("""-?[0-9]+(\.[0-9]+)?""").matches(s)) return "Unavailable"
    val n = BigDecimal(s).setScale(2, RoundingMode.HALF_UP)
    return (if (n.signum() > 0) "+" else "") + n.toPlainString() + "%"
}

private enum class Recovery { None, Market, Proxy }
private data class Feedback(
    val title: String, val explanation: String, val tone: FieldTone, val recovery: Recovery = Recovery.None,
)

@Composable
fun ScanPanel(
    walletAddress: String? = null,
    walletBusy: Boolean = false,
    paySummary: String? = null,
    payResult: String? = null,
    onPay: (proxyOrigin: String, request: ScanInput) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var code by rememberSaveable { mutableStateOf("") }
    var origin by rememberSaveable { mutableStateOf<String?>(DEFAULT_PROXY_ORIGIN) }
    var request by remember { mutableStateOf<ScanInput?>(null) }
    var market by remember { mutableStateOf<Market?>(null) }
    var status by remember { mutableStateOf<Feedback?>(null) }
    var lookup by remember { mutableStateOf<Job?>(null) }
    var photoPending by rememberSaveable { mutableStateOf(false) }
    var photoReading by remember { mutableStateOf(false) }
    var cameraVersion by remember { mutableStateOf(0) }
    var showProxy by rememberSaveable { mutableStateOf(false) }

    fun clearUi() {
        lookup?.cancel()
        request = null
        market = null
        status = null
    }

    fun inspect(value: String, isExample: Boolean) {
        clearUi()
        val input = try { ScanInput.parse(value) }
        catch (e: IllegalArgumentException) {
            status = Feedback("Check the code", e.message ?: "Enter a valid Solana mint or transfer request.", FieldTone.Error)
            return
        }
        focus.clearFocus()
        request = input
        val mint = input.mint
        val proxyOrigin = origin
        when {
            isExample -> {
                market = Market("USD Coin", "USDC", "1.00", "152000", "Example market data", null, true)
                status = Feedback("Offline example", "Illustrative values only. No network lookup or wallet action.", FieldTone.Info)
            }
            mint == null -> status = Feedback("Review the request", "This is a native SOL request. No token market lookup is needed.", FieldTone.Info)
            proxyOrigin == null -> status = Feedback("Market data is offline", "Connect your team’s data proxy for CoinGecko lookups, or try a clearly marked example.", FieldTone.Warning, Recovery.Proxy)
            else -> {
                status = Feedback("Checking market data", "Waiting for your CoinGecko proxy. The transfer preview stays on this device.", FieldTone.Working)
                lookup = scope.launch {
                    try {
                        val e = withContext(Dispatchers.IO) { MarketClient.lookup(proxyOrigin, mint) }
                        market = Market(
                            safeText(e.optString("name"), "Solana token"), safeText(e.optString("symbol"), "Unknown"),
                            if (e.isNull("priceUsd")) null else e.optString("priceUsd"),
                            if (e.isNull("reserveUsd")) null else e.optString("reserveUsd"),
                            safeText(e.optString("decision"), "Market data incomplete"),
                            safeText(e.optString("fetchedAt"), "unavailable"), false,
                            volume24h = optDecimal(e, "volume24hUsd"),
                            change24h = optDecimal(e, "priceChange24hPct"),
                            topPool = summarizePool(e.optJSONObject("topPool")),
                            safety = summarizeSafety(e.optJSONObject("safety")),
                            flags = e.optJSONArray("flags")?.let { a -> (0 until minOf(a.length(), 6)).map { safeText(a.optString(it), "") }.filter { it.isNotEmpty() } }.orEmpty(),
                        )
                        status = Feedback("Market data received", "CoinGecko context is available below. This is not a quote or token-safety guarantee.", FieldTone.Ready)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (e: IllegalStateException) {
                        status = Feedback("Could not load market data", e.message ?: "The proxy did not return a current result.", FieldTone.Warning, Recovery.Market)
                    } catch (_: Exception) {
                        status = Feedback("Could not reach the proxy", "Check your connection and retry. No wallet or payment action took place.", FieldTone.Warning, Recovery.Market)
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
            status = Feedback("Photo canceled", "Take another photo, paste a code, or try an offline example.", FieldTone.Info)
        } else {
            status = Feedback("Reading QR photo", "Looking for one QR code on this device.", FieldTone.Working)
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
                    if (decoded == null) status = Feedback("No QR code found", "Frame the code closer and retake the photo, or paste the text directly.", FieldTone.Warning)
                    else {
                        code = decoded.take(1501)
                        inspect(code, false)
                    }
                }
            }
        }
    }

    FieldPanel {
        FieldStamp("01 / CAPTURE")
        FieldHeading("Inspect a code")
        Text("Use a QR photo, clipboard, or a Solana mint or payment request you type in.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FieldReticle(Modifier.fillMaxWidth())
        Button(modifier = Modifier.fillMaxWidth().heightIn(min = ActionHeight), shape = ControlCorner,
            enabled = !photoPending && !photoReading, onClick = {
                val capture = ScanPhotoProvider.file(context)
                if (capture.exists() && !capture.delete()) {
                    status = Feedback("Could not prepare the camera", "Paste a code or try an offline example.", FieldTone.Error)
                    return@Button
                }
                clearUi()
                val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                    .putExtra(MediaStore.EXTRA_OUTPUT, ScanPhotoProvider.URI)
                    .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                intent.clipData = ClipData.newRawUri("temporary QR photo", ScanPhotoProvider.URI)
                try {
                    photoPending = true
                    status = Feedback("Waiting for camera", "Take a photo in your camera app or return to cancel.", FieldTone.Working)
                    photo.launch(intent)
                } catch (_: RuntimeException) {
                    photoPending = false
                    status = Feedback("Camera unavailable", "Paste a code or use an offline example.", FieldTone.Warning)
                }
        }) { Text(if (photoPending) "Camera open" else if (photoReading) "Reading photo" else "Take QR photo") }
        OutlinedButton(
            modifier = Modifier.fillMaxWidth().heightIn(min = ActionHeight), shape = ControlCorner,
            onClick = {
                val value = try {
                    val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                    clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
                } catch (_: SecurityException) { null }
                if (value.isNullOrBlank()) {
                    status = Feedback("No text to paste", "Copy a Solana mint or payment request, or enter one below.", FieldTone.Info)
                } else {
                    cameraVersion++
                    clearUi()
                    code = value.take(1501)
                    status = Feedback("Clipboard text added", "Review the input and select Inspect input when you’re ready.", FieldTone.Info)
                }
            },
        ) { Text("Paste from clipboard") }
        OutlinedTextField(
                value = code,
                onValueChange = { code = it.take(1501); cameraVersion++; clearUi() },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Mint or Solana Pay request") },
                shape = ControlCorner,
                minLines = 1,
                maxLines = 3,
            )
        OutlinedButton(
            modifier = Modifier.fillMaxWidth().heightIn(min = ActionHeight), shape = ControlCorner,
            enabled = code.isNotBlank(),
            onClick = { cameraVersion++; inspect(code, false) },
        ) { Text("Inspect input") }
    }
    FieldReveal(status != null) {
        status?.let { feedback ->
            FieldStatus(feedback.title, feedback.explanation, feedback.tone, action = when (feedback.recovery) {
                Recovery.None -> null
                Recovery.Market -> { { TextButton(onClick = { inspect(code, false) }) { Text("Retry market lookup") } } }
                Recovery.Proxy -> { { TextButton(onClick = { showProxy = true }) { Text("Set up data source") } } }
            })
        }
    }
    FieldPanel {
        FieldStamp("OFFLINE / SAMPLES")
        Text("Get a feel for the flow without a proxy or wallet.", style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { cameraVersion++; code = ScanInput.USDC; inspect(code, true) }) {
            Text("Use offline token example")
        }
        TextButton(onClick = { cameraVersion++; code = ScanInput.DEMO_PAYMENT; inspect(code, true) }) {
            Text("Use offline payment example")
        }
        TextButton(onClick = { cameraVersion++; code = ScanInput.LIVE_DEMO_PAYMENT; inspect(code, false) }) {
            Text("Use live devnet SOL payment")
        }
    }
    request?.takeIf { it.payment() }?.let { input ->
        FieldPanel {
            FieldStamp(if (input.example) "DEMO REQUEST" else "UNVERIFIED REQUEST",
                if (input.example) FieldTone.Info else FieldTone.Warning)
            FieldHeading("Transfer preview")
            val token = when (input.mint) {
                null -> " SOL"
                ScanInput.USDC -> " USDC"
                else -> " tokens"
            }
            Text("REQUESTED AMOUNT", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            SelectionContainer {
                Text(input.amount?.toPlainString()?.plus(token) ?: "Not specified",
                    style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            }
            input.label?.takeIf { it.isNotEmpty() }?.let { Detail("Label supplied by request", it) }
            Detail("Recipient encoded in request", input.recipient, isIdentifier = true)
            input.mint?.let { Detail("Requested token mint", it, isIdentifier = true) }
            when {
                input.example -> FieldStatus("Preview only", "Offline fixture. No live payment intent is built.", FieldTone.Info)
                input.mint != null -> FieldStatus(
                    "SPL settle not live yet",
                    "Native SOL Solana Pay requests can prepare a real unsigned transfer on solana:devnet. SPL/USDC settle is not wired in this build.",
                    FieldTone.Warning,
                )
                origin == null -> FieldStatus(
                    "Proxy required for live pay",
                    "Configure the HTTPS backend origin, connect a wallet, then prepare the unsigned transfer.",
                    FieldTone.Warning,
                    action = { TextButton(onClick = { showProxy = true }) { Text("Set up data source") } },
                )
                walletAddress == null -> FieldStatus(
                    "Wallet required",
                    "Connect a Solana wallet (Fake Wallet on emulator is fine), then prepare the unsigned transfer. No signature is invented.",
                    FieldTone.Warning,
                )
                else -> {
                    FieldStatus(
                        "Ready for live intent",
                        "Builds an unsigned SOL transfer via the backend using a real solana:devnet blockhash, then asks the wallet to sign and send.",
                        FieldTone.Ready,
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth().heightIn(min = ActionHeight),
                        shape = ControlCorner,
                        enabled = !walletBusy,
                        onClick = { onPay(origin!!, input) },
                    ) { Text(if (walletBusy) "Waiting on wallet…" else "Prepare & sign live payment") }
                }
            }
            paySummary?.let { FieldStatus("Payment intent", it, FieldTone.Info) }
            payResult?.let { result ->
                val ok = result.startsWith("Wallet returned a payment signature")
                FieldStatus(if (ok) "Wallet signature returned" else "Payment update", result,
                    if (ok) FieldTone.Ready else FieldTone.Warning)
            }
        }
    }
    market?.let { data ->
        FieldPanel {
            FieldStamp(if (data.demo) "DEMO MARKET DATA" else "SOLANA MARKET DATA")
            FieldHeading("${data.name} · ${data.symbol}")
            request?.mint?.let { Detail("Mint", it, isIdentifier = true) }
            Detail("Price in USD", formatUsd(data.price))
            Detail("Reported pool reserves", formatUsd(data.reserve))
            if (!data.demo) {
                Detail("24h volume", formatUsd(data.volume24h))
                Detail("24h price change", formatPct(data.change24h))
                Detail("Top pool", data.topPool ?: "Unavailable")
                Detail("CoinGecko security signals", data.safety ?: "Unavailable")
                data.flags.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            }
            Detail("Market signal", data.signal)
            Text("Reserves are not a quote. This does not detect scams or verify a recipient.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (data.demo) {
                Text("Illustrative values. No CoinGecko response was fetched.", style = MaterialTheme.typography.bodySmall)
            } else {
                TextButton(onClick = { uriHandler.openUri("https://www.coingecko.com/en/api") }) {
                    Text("Data by CoinGecko API")
                }
                Text("Lookup time: ${data.lookupAt}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    FieldPanel {
        FieldStamp("02 / DATA SOURCE")
        FieldHeading("Market data")
        Text(if (origin == null) "Offline examples are available. Live lookup needs your team’s HTTPS data proxy."
            else if (origin == DEFAULT_PROXY_ORIGIN) "Using the hosted Seeker proxy (seeker-proxy.vercel.app). Only public mints are sent for lookup; the CoinGecko key stays on the server."
            else "A custom data proxy is configured for this session. Only public mints are sent for lookup.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = { showProxy = true }, shape = ControlCorner, modifier = Modifier.heightIn(min = ActionHeight)) {
            Text("Configure market proxy")
        }
    }
    if (showProxy) {
        var draft by remember { mutableStateOf(origin.orEmpty()) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showProxy = false },
            shape = FieldCorner,
            title = { Text("CoinGecko data proxy", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Use a team-controlled HTTPS origin. The public mint is the only scan data sent. Default: $DEFAULT_PROXY_ORIGIN (clear the field to go offline).")
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it.take(500); error = null },
                        label = { Text("HTTPS origin") },
                        shape = ControlCorner,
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
                        status = Feedback("Data source updated", if (origin == null) "Market proxy cleared." else "Proxy set. Inspect a mint to look it up.", FieldTone.Info)
                    } catch (e: IllegalArgumentException) { error = e.message }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showProxy = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Detail(label: String, value: String, isIdentifier: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer {
            Text(value, style = MaterialTheme.typography.bodyMedium,
                fontFamily = if (isIdentifier) FontFamily.Monospace else null)
        }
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
