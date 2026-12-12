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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
    val safety: List<Pair<String, String>> = emptyList(),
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

private fun summarizeSafety(s: org.json.JSONObject?): List<Pair<String, String>> {
    if (s == null) return emptyList()
    fun value(key: String) = if (s.isNull(key)) "Unavailable" else safeText(s.optString(key), "Unavailable")
    val score = s.optDouble("gtScore").takeIf { it.isFinite() }?.toString() ?: "Unavailable"
    val top10 = optDecimal(s, "top10HolderPct")?.let(::formatPct)?.removePrefix("+") ?: "Unavailable"
    return listOf(
        "Mint authority" to value("mintAuthority"),
        "Freeze authority" to value("freezeAuthority"),
        "Honeypot signal" to value("honeypot"),
        "GT score" to score,
        "Top 10 holders" to top10,
    )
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
    payRequest: ScanInput? = null,
    paySignatureReturned: Boolean = false,
    paySummary: String? = null,
    payResult: String? = null,
    onPay: (proxyOrigin: String, request: ScanInput) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val resultTarget = remember { BringIntoViewRequester() }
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
    var showTools by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(request) { if (request != null) resultTarget.bringIntoView() }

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
        FieldHeading("Read a QR or mint")
        Text("Take a QR photo, paste the code, or type a mint or payment request.",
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
                shape = InputCorner,
                minLines = 1,
                maxLines = 3,
            )
        OutlinedButton(
            modifier = Modifier.fillMaxWidth().heightIn(min = ActionHeight), shape = ControlCorner,
            enabled = code.isNotBlank(),
            onClick = { cameraVersion++; inspect(code, false) },
        ) { Text("Inspect input") }
    }
    Column(Modifier.bringIntoViewRequester(resultTarget)) {
        FieldReveal(status != null) {
            status?.let { feedback ->
                FieldStatus(feedback.title, feedback.explanation, feedback.tone, action = when (feedback.recovery) {
                    Recovery.None -> null
                    Recovery.Market -> { { TextButton(onClick = { inspect(code, false) }) { Text("Retry market lookup") } } }
                    Recovery.Proxy -> { { TextButton(onClick = { showProxy = true }) { Text("Set up data source") } } }
                })
            }
        }
    }
    request?.takeIf { it.payment() }?.let { input ->
        FieldPanel {
            FieldStamp(if (input.example) "DEMO REQUEST" else "UNVERIFIED REQUEST",
                if (input.example) FieldTone.Info else FieldTone.Warning)
            FieldHeading("Transfer preview")
            Text("Check the amount and recipient before handing off to your wallet.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                input.example -> FieldStatus("Preview only", "A label doesn't verify the merchant. No transaction has been created or sent.", FieldTone.Info)
                input.mint != null -> FieldStatus(
                    "Token transfer unavailable",
                    "Only native SOL can be prepared on Devnet. This build previews SPL and USDC requests, but cannot settle them.",
                    FieldTone.Warning,
                )
                origin == null -> FieldStatus(
                    "Data source required",
                    "Set an HTTPS data source before asking the wallet to review a Devnet transfer.",
                    FieldTone.Warning,
                    action = { TextButton(onClick = { showProxy = true }) { Text("Set up data source") } },
                )
                walletAddress == null -> FieldStatus(
                    "Wallet required",
                    "Connect a compatible Devnet wallet before preparing the transfer. Nothing has been signed.",
                    FieldTone.Warning,
                )
                else -> {
                    FieldStatus(
                        "Ready for wallet review",
                        "Copper Slip prepares an unsigned SOL transfer on Devnet. Only your wallet can approve, sign, and send it.",
                        FieldTone.Ready,
                    )
                    Button(
                        modifier = Modifier.fillMaxWidth().heightIn(min = ActionHeight),
                        shape = ControlCorner,
                        enabled = !walletBusy,
                        onClick = { origin?.let { onPay(it, input) } },
                    ) { Text(if (walletBusy) "Waiting on wallet…" else "Review in Devnet wallet") }
                }
            }
        }
    }
    // A wallet response belongs to the exact displayed request, never a later scan.
    if (request != null && request === payRequest && (paySummary != null || payResult != null)) {
        FieldPanel {
            FieldHeading("Devnet receipt")
            paySummary?.let { Detail("Prepared transfer", it) }
            payResult?.let { result ->
                FieldStatus(
                    if (paySignatureReturned) "Wallet signature returned" else "Wallet response",
                    if (paySignatureReturned) "Network settlement was not checked." else "No settlement is claimed.",
                    if (paySignatureReturned) FieldTone.Info else FieldTone.Warning,
                )
                Detail("Wallet details", result, isIdentifier = paySignatureReturned)
            }
        }
    }
    market?.let { data ->
        FieldPanel {
            if (data.demo) FieldStamp("DEMO MARKET DATA")
            FieldHeading("${data.name} · ${data.symbol}")
            request?.mint?.let { Detail("Mint", it, isIdentifier = true) }
            Detail("Price in USD", formatUsd(data.price))
            Detail("Reported pool reserves", formatUsd(data.reserve))
            if (!data.demo) {
                Detail("24h volume", formatUsd(data.volume24h))
                Detail("24h price change", formatPct(data.change24h))
                Detail("Top pool", data.topPool ?: "Unavailable")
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
        if (!data.demo) {
            FieldPanel {
                FieldHeading("Safety notes")
                Text("Reported signals are not a verdict. Verify the mint and recipient yourself.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (data.safety.isEmpty()) FieldStatus("Security data unavailable",
                    "The data source did not return security indicators.", FieldTone.Info)
                data.safety.forEach { (label, value) -> Detail(label, value) }
                data.flags.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
    FieldPanel {
        OutlinedButton(
            onClick = { showTools = !showTools },
            modifier = Modifier.fillMaxWidth().heightIn(min = ActionHeight).semantics {
                stateDescription = if (showTools) "Expanded" else "Collapsed"
            },
            shape = ControlCorner,
        ) { Text(if (showTools) "Hide tools" else "More tools") }
        FieldReveal(showTools) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FieldHeading("Offline examples")
                Text("Illustrative data. These previews never contact a proxy or wallet.",
                    style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = {
                    showTools = false; cameraVersion++; code = ScanInput.USDC; inspect(code, true)
                }) { Text("Use offline token example") }
                TextButton(onClick = {
                    showTools = false; cameraVersion++; code = ScanInput.DEMO_PAYMENT; inspect(code, true)
                }) { Text("Use offline payment example") }
                HorizontalDivider()
                FieldHeading("Devnet request")
                Text("Load a SOL request without creating or sending a transaction.",
                    style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = {
                    showTools = false; cameraVersion++; code = ScanInput.LIVE_DEMO_PAYMENT; inspect(code, false)
                }) { Text("Load Devnet SOL request") }
                HorizontalDivider()
                FieldHeading("Market proxy")
                Text(
                    when (origin) {
                        null -> "Offline. Configure an HTTPS data source for live CoinGecko lookups."
                        DEFAULT_PROXY_ORIGIN -> "Using the hosted CoinGecko data proxy."
                        else -> "Using a custom data proxy for this session."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { showProxy = true }) { Text("Configure market proxy") }
            }
        }
    }
    if (showProxy) {
        var draft by remember { mutableStateOf(origin.orEmpty()) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showProxy = false },
            shape = FieldCorner,
            title = { Text("CoinGecko data proxy", style = MaterialTheme.typography.titleLarge) },
            containerColor = MaterialTheme.colorScheme.surface,
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Use a team-controlled HTTPS origin. Market lookup sends a public mint. For a Devnet transfer you explicitly review, the proxy also receives the transfer details to prepare it.")
                    Text("Default: $DEFAULT_PROXY_ORIGIN. Clear the field to use offline mode.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it.take(500); error = null },
                        label = { Text("HTTPS origin") },
                        shape = InputCorner,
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
