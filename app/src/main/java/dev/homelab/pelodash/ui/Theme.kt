package dev.homelab.pelodash.ui

import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect

internal object Palette {
    val Background = Color(0xFF0B0E13)
    val Surface = Color(0xFF171C24)
    val Line = Color(0xFF29313C)
    val Text = Color(0xFFE8ECF1)
    val Muted = Color(0xFFA0ABBA)
    val Warning = Color(0xFFFFB4A8)

    val Power = Color(0xFFFFB82E)
    val Cadence = Color(0xFF45D68B)
    val Resistance = Color(0xFF7C9DFF)
    val Speed = Color(0xFF4FD8E8)
    val Calories = Color(0xFFFF8A3D)
    val HeartRate = Color(0xFFFF5C6C)

    /** Checked as a set for colour-blind separation and contrast on [Background]; keep the order. */
    val Riders = listOf(
        Color(0xFF3987E5), Color(0xFFD95926), Color(0xFF199E70), Color(0xFFC98500),
        Color(0xFFD55181), Color(0xFF008300), Color(0xFF9085E9), Color(0xFFE66767),
    )
}

private val Condensed = FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL))

/** Instrument numerals: fixed-width digits so live values do not jitter. */
internal fun numerals(size: Int) = TextStyle(
    fontFamily = Condensed,
    fontSize = size.sp,
    lineHeight = size.sp,
    fontFeatureSettings = "tnum",
)

internal object Type {
    val Title = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Medium)
    val Heading = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium)
    val Body = TextStyle(fontSize = 18.sp, lineHeight = 24.sp)
    val Small = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontFeatureSettings = "tnum")
}

@Composable
internal fun PeloDashTheme(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Text,
            onPrimary = Palette.Background,
            background = Palette.Background,
            onBackground = Palette.Text,
            surface = Palette.Background,
            onSurface = Palette.Text,
            surfaceContainerHighest = Palette.Surface,
            onSurfaceVariant = Palette.Muted,
            outline = Palette.Muted,
            outlineVariant = Palette.Line,
        ),
    ) {
        // The ride screen is a fixed panel already sized for reading at 1 m, so large system
        // font settings would only push numbers off it.
        CompositionLocalProvider(
            LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.1f)),
            content = content,
        )
    }
}

private val ButtonShape = RoundedCornerShape(12.dp)
private val ButtonPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)

@Composable
internal fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, modifier.heightIn(min = 60.dp), enabled, shape = ButtonShape, contentPadding = ButtonPadding) {
        Text(text, style = Type.Heading)
    }
}

@Composable
internal fun SecondaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick,
        modifier.heightIn(min = 60.dp),
        shape = ButtonShape,
        border = BorderStroke(1.dp, Palette.Muted),
        contentPadding = ButtonPadding,
    ) {
        Text(text, style = Type.Heading)
    }
}

@Composable
internal fun AppIcon(packageName: String, size: Dp) {
    val context = LocalContext.current
    val icon by produceState(AppIcons.cached(packageName), packageName) {
        value = AppIcons.load(context, packageName)
    }
    val bitmap = icon
    if (bitmap != null) {
        Image(bitmap, contentDescription = null, Modifier.size(size))
    } else {
        Box(Modifier.size(size).clip(RoundedCornerShape(16.dp)).background(Palette.Surface))
    }
}

/** For system state that changes in another app's screen: re-read whenever we come back. */
@Composable
internal fun <T> rememberOnResume(read: () -> T): State<T> {
    val state = remember { mutableStateOf(read()) }
    LifecycleResumeEffect(Unit) {
        state.value = read()
        onPauseOrDispose { }
    }
    return state
}
