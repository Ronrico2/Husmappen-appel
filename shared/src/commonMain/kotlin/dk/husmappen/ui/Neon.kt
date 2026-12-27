package dk.husmappen.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Rene neonfarver til brug i grafik og forløb. Kort og tekst bruger i stedet temaets farver. */
object Neon {
    val Cyan = Color(0xFF5CF2FF)
    val Pink = Color(0xFFFF5CA8)
    val Amber = Color(0xFFFFC24D)
    val Violet = Color(0xFFB79CFF)
}

/** Sandt når animationer er slået til i både appen og telefonen. */
val LocalAnimations = staticCompositionLocalOf { true }

@Composable
fun isDarkUi(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** Baggrund bag hele appen: mørk gradient i det mørke tema, ellers ensfarvet. */
@Composable
fun appBackground(): Brush {
    val c = MaterialTheme.colorScheme
    return if (isDarkUi()) {
        Brush.verticalGradient(
            0f to c.background,
            0.6f to c.background,
            1f to Color(0xFF1A0E24),
        )
    } else {
        SolidColor(c.background)
    }
}

/** Blød glød bag et element (tegnes uden for elementets kant). */
fun Modifier.glowBehind(color: Color, alpha: Float = 0.4f, spread: Float = 1f): Modifier =
    drawBehind {
        val r = size.minDimension * 0.5f * (1f + spread)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = alpha), Color.Transparent),
                center = center,
                radius = r,
            ),
            radius = r,
            center = center,
        )
    }

/** Skala der trykker kortet let ind, mens det holdes nede. */
@Composable
fun rememberPressScale(source: InteractionSource): Float {
    val on = LocalAnimations.current
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && on) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "press",
    )
    return scale
}

/** Lader et element glide ind nedefra og tone frem, forskudt efter [index]. Spilles kun første gang. */
fun Modifier.appear(index: Int = 0): Modifier = composed {
    val on = LocalAnimations.current
    var played by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (on && !played) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (on && !played) {
            progress.animateTo(
                1f,
                tween(durationMillis = 420, delayMillis = index.coerceIn(0, 8) * 55, easing = FastOutSlowInEasing),
            )
        }
        played = true
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 28.dp.toPx()
    }
}

/** Tæller op fra 0 til [target] første gang og glider til nye værdier bagefter. */
@Composable
fun animatedInt(target: Int, durationMs: Int = 900): Int {
    val on = LocalAnimations.current
    val anim = remember { Animatable(if (on) 0f else target.toFloat()) }
    LaunchedEffect(target, on) {
        if (on) {
            anim.animateTo(target.toFloat(), tween(durationMs, easing = FastOutSlowInEasing))
        } else {
            anim.snapTo(target.toFloat())
        }
    }
    return anim.value.roundToInt()
}

/** Pulserende værdi mellem 0,55 og 1 når [active]; ellers altid 1. */
@Composable
fun rememberPulse(active: Boolean): Float {
    val on = LocalAnimations.current
    if (!active || !on) return 1f
    val transition = rememberInfiniteTransition(label = "pulse")
    val value by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = InfiniteRepeatableSpec(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulseValue",
    )
    return value
}

/** Accentfarve efter hvor presset en frist er. Null hvis der ikke er nogen frist. */
@Composable
fun statusAccent(days: Int?): Color? {
    val c = MaterialTheme.colorScheme
    return when {
        days == null -> null
        days < 0 -> c.error
        days <= 14 -> c.secondary
        else -> null
    }
}
