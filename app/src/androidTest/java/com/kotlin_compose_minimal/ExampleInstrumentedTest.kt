package com.kotlin_compose_minimal

import android.content.ClipData
import android.content.ClipboardManager
import android.os.SystemClock
import io.longtail.seeker.ScanInput
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @get:Rule
    val app = createAndroidComposeRule<MainActivity>()

    @Test
    fun offlinePaymentExampleIsReadOnlyAndVisiblyLabeled() {
        app.onNodeWithText("Use offline payment example").assertDoesNotExist()
        app.onNodeWithText("More tools").performScrollTo().performClick()
        app.onNodeWithText("Use offline payment example").performScrollTo().performClick()
        app.onNodeWithText("DEMO REQUEST").assertExists()
        app.onNodeWithText("12.50 USDC").assertExists()
        app.onNodeWithText("DEMO MARKET DATA").assertExists()
        app.onNodeWithText("A label doesn't verify the merchant. No transaction has been created or sent.").assertExists()
    }

    @Test
    fun walletShortcutMakesMissingWalletAndRetryReachable() {
        // The base emulator run has no wallet installed. Explicitly skip this fixture
        // on a run configured to exercise Fake Wallet.
        assumeTrue(InstrumentationRegistry.getArguments().getString("fakeWalletSmoke") != "true")
        app.onNodeWithText("Wallet test").assertIsDisplayed().performClick()
        app.onNodeWithText("Wallet handoff").assertIsDisplayed()
        app.onNodeWithText("No compatible Solana wallet is installed.").performScrollTo().assertIsDisplayed()
        app.onNodeWithText("Check again").performScrollTo().assertIsDisplayed().performClick()
        app.onNodeWithTag("wallet-connect").assertDoesNotExist()
        app.onNodeWithText("Sign test message").assertDoesNotExist()
    }

    @Test
    fun clipboardStagesTextWithoutAutomaticallyInspectingOrOpeningWallet() {
        app.onNodeWithText("More tools").performScrollTo().performClick()
        app.onNodeWithText("Configure market proxy").performScrollTo().performClick()
        app.onNodeWithText("HTTPS origin").performTextClearance()
        app.onNodeWithText("Save", substring = false).performClick()
        app.activityRule.scenario.onActivity { activity ->
            activity.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                ClipData.newPlainText("Demo mint", ScanInput.USDC),
            )
        }
        app.onNodeWithText("Paste from clipboard").performScrollTo().performClick()
        app.onNodeWithText("Clipboard text added").assertExists()
        app.onNodeWithText("DEMO MARKET DATA").assertDoesNotExist()
        app.onNodeWithText("Transfer preview").assertDoesNotExist()
        app.onNodeWithText("Inspect input").performScrollTo().performClick()
        app.onNodeWithText("Market data is offline").assertExists()
        app.onNodeWithText("Set up data source").assertExists()
    }

    @Test
    fun devnetRequestRemainsUnverifiedWithoutWallet() {
        app.onNodeWithText("More tools").performScrollTo().performClick()
        app.onNodeWithText("Load Devnet SOL request").performScrollTo().performClick()
        app.onNodeWithText("UNVERIFIED REQUEST").assertExists()
        app.onNodeWithText("Transfer preview").assertExists()
        app.onNodeWithText("Wallet required").assertExists()
        app.onNodeWithText("Devnet receipt").assertDoesNotExist()
        app.onNodeWithText("Review in Devnet wallet").assertDoesNotExist()
    }

    @Test
    fun proxyRejectsHttp() {
        app.onNodeWithText("More tools").performScrollTo().performClick()
        app.onNodeWithText("Configure market proxy").performScrollTo().performClick()
        app.onNodeWithText("HTTPS origin").performTextClearance()
        app.onNodeWithText("HTTPS origin").performTextInput("http://example.test")
        app.onNodeWithText("Save", substring = false).performClick()
        app.onNodeWithText("Use an HTTPS origin with no path, query, or login.").assertExists()
        app.onNodeWithText("Cancel", substring = false).performClick()
        app.onNodeWithText("CoinGecko data proxy").assertDoesNotExist()
    }

    @Test
    fun opensOnlyDisposableFakeWalletWithoutAuthorization() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("fakeWalletSmoke") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val fakePackage = "com.solana.mobilewalletadapter.fakewallet"
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("solana-wallet:/v1/associate/local"))
            .addCategory(android.content.Intent.CATEGORY_BROWSABLE)
        // Do not launch any wallet if the test device has a different handler as well.
        val packages = instrumentation.targetContext.packageManager
            .queryIntentActivities(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }.toSet()
        assertTrue("This smoke requires a disposable emulator with only official Fake Wallet installed",
            packages == setOf(fakePackage))
        app.onNodeWithText("Wallet test").assertIsDisplayed().performClick()
        app.onNodeWithText("Connect test wallet").assertIsDisplayed()
        app.onNodeWithTag("wallet-connect").performClick()
        val deadline = SystemClock.elapsedRealtime() + 25_000
        var fakeOpened = false
        while (SystemClock.elapsedRealtime() < deadline) {
            if (instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString() == fakePackage) {
                fakeOpened = true
                break
            }
            SystemClock.sleep(250)
        }
        assertTrue("The SDK did not launch Fake Wallet from the test action", fakeOpened)
        // Never create/import a seed, approve authorization, select Sign, or submit a payment.
    }
}
