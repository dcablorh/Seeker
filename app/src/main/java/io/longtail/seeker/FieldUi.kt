package io.longtail.seeker

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kotlin_compose_minimal.R

internal val ActionHeight = 52.dp
internal val FieldCorner = RoundedCornerShape(12.dp)
internal val ControlCorner = RoundedCornerShape(8.dp)
internal val InputCorner = RoundedCornerShape(8.dp)

internal enum class FieldTone { Info, Working, Warning, Error, Ready }

@Composable
internal fun FieldStamp(text: String, tone: FieldTone = FieldTone.Info) {
    val colors = MaterialTheme.colorScheme
    val (foreground, background) = when (tone) {
        FieldTone.Ready, FieldTone.Working -> colors.onPrimaryContainer to colors.primaryContainer
        FieldTone.Warning -> colors.onTertiaryContainer to colors.tertiaryContainer
        FieldTone.Error -> colors.onErrorContainer to colors.errorContainer
        FieldTone.Info -> colors.onSurfaceVariant to colors.surfaceVariant
    }
    Surface(shape = CircleShape, color = background, contentColor = foreground) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
    }
}

@Composable
internal fun FieldPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = FieldCorner,
        color = colors.surface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
internal fun FieldHeading(text: String) = Text(
    text,
    modifier = Modifier.semantics { heading() },
    style = MaterialTheme.typography.titleLarge,
)

@Composable
internal fun FieldStatus(
    title: String,
    explanation: String,
    tone: FieldTone,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val (surface, front) = when (tone) {
        FieldTone.Warning -> colors.tertiaryContainer to colors.onTertiaryContainer
        FieldTone.Error -> colors.errorContainer to colors.onErrorContainer
        FieldTone.Working, FieldTone.Ready -> colors.primaryContainer to colors.onPrimaryContainer
        FieldTone.Info -> colors.surfaceVariant to colors.onSurfaceVariant
    }
    Surface(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = InputCorner, color = surface, contentColor = front,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                if (tone == FieldTone.Working && ValueAnimator.areAnimatorsEnabled()) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = front, strokeWidth = 2.dp)
                }
                Text(title, style = MaterialTheme.typography.labelLarge)
            }
            Text(explanation, style = MaterialTheme.typography.bodyMedium)
            action?.invoke()
        }
    }
}

@Composable
internal fun FieldReveal(visible: Boolean, content: @Composable () -> Unit) {
    val move = with(LocalDensity.current) { 4.dp.roundToPx() }
    val animates = ValueAnimator.areAnimatorsEnabled()
    AnimatedVisibility(
        visible = visible,
        enter = if (animates) fadeIn(tween(170)) + slideInVertically(tween(200)) { move } else fadeIn(tween(0)),
        exit = fadeOut(tween(if (animates) 180 else 0)),
    ) { content() }
}

@Composable
internal fun SeekerMasthead(onWallet: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Image(painterResource(R.drawable.ic_copper_mark), contentDescription = null, modifier = Modifier.size(32.dp))
        Text(stringResource(R.string.app_name), color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        TextButton(onClick = onWallet, shape = ControlCorner, modifier = Modifier.heightIn(min = ActionHeight)) {
            Text("Wallet test")
        }
    }
}

@Composable
internal fun ScanIntro() {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Check a Solana code",
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.displayMedium,
            color = colors.onBackground,
        )
        Text(
            "Read the token or payment details before opening your wallet.",
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
        )
    }
}
