package dk.husmappen.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import dk.husmappen.platform.PlatformSystemBars
import dk.husmappen.platform.platformAnimationsEnabled
import dk.husmappen.platform.platformDynamicColorScheme
import dk.husmappen.platform.supportsDynamicColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dk.husmappen.core.ItemType
import dk.husmappen.core.Settings

/** Lyst tema (den oprindelige "Skov"-palet). */
private val LightColors = lightColorScheme(
    primary = Color(0xFF2E6F62),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3EBE3),
    onPrimaryContainer = Color(0xFF0B3A31),
    secondary = Color(0xFF8A6A2F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3E6C8),
    onSecondaryContainer = Color(0xFF3F2E08),
    tertiary = Color(0xFF4F6A8F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDAE5F6),
    onTertiaryContainer = Color(0xFF16273F),
    background = Color(0xFFF5F4EF),
    onBackground = Color(0xFF1B1F1E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B1F1E),
    surfaceVariant = Color(0xFFE9E8E1),
    onSurfaceVariant = Color(0xFF5B605E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F7F3),
    surfaceContainer = Color(0xFFF1F0EA),
    surfaceContainerHigh = Color(0xFFEBEAE3),
    surfaceContainerHighest = Color(0xFFE5E4DC),
    outline = Color(0xFF8B908D),
    outlineVariant = Color(0xFFDDDCD3),
    error = Color(0xFFB3402F),
    onError = Color.White,
    errorContainer = Color(0xFFFBE0DA),
    onErrorContainer = Color(0xFF410E08),
)

/** Neon: mørk marineblå med cyan, rav, lilla og pink. */
private val NeonColors = darkColorScheme(
    primary = Color(0xFF5CF2FF),
    onPrimary = Color(0xFF00363B),
    primaryContainer = Color(0xFF0F3A52),
    onPrimaryContainer = Color(0xFFB8F6FF),
    secondary = Color(0xFFFFC24D),
    onSecondary = Color(0xFF3A2800),
    secondaryContainer = Color(0xFF3D2E0F),
    onSecondaryContainer = Color(0xFFFFE2A8),
    tertiary = Color(0xFFB79CFF),
    onTertiary = Color(0xFF2A1A66),
    tertiaryContainer = Color(0xFF2D2260),
    onTertiaryContainer = Color(0xFFE3D8FF),
    background = Color(0xFF0A0F1E),
    onBackground = Color(0xFFE6ECFF),
    surface = Color(0xFF0E1631),
    onSurface = Color(0xFFE6ECFF),
    surfaceVariant = Color(0xFF1A2347),
    onSurfaceVariant = Color(0xFF9AA7CC),
    surfaceContainerLowest = Color(0xFF080C18),
    surfaceContainerLow = Color(0xFF0C1329),
    surfaceContainer = Color(0xFF111A38),
    surfaceContainerHigh = Color(0xFF16204A),
    surfaceContainerHighest = Color(0xFF1C2858),
    outline = Color(0xFF5F6D99),
    outlineVariant = Color(0xFF243262),
    error = Color(0xFFFF5CA8),
    onError = Color(0xFF4A0027),
    errorContainer = Color(0xFF4A1233),
    onErrorContainer = Color(0xFFFFC2DD),
)

private fun typography(): Typography {
    val base = Typography()
    return base.copy(
        headlineLarge = base.headlineLarge.copy(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
        headlineMedium = base.headlineMedium.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
        headlineSmall = base.headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

private val HusShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun HusTheme(settings: Settings, content: @Composable () -> Unit) {
    // 0 = Neon (mørk, standard), 1 = Lys, 2 = følg systemet
    val neon = settings.theme == 0
    val dark = when (settings.theme) {
        1 -> false
        2 -> isSystemInDarkTheme()
        else -> true
    }
    val dynamic: ColorScheme? = if (!neon && settings.dynamicColor && supportsDynamicColor()) platformDynamicColorScheme(dark) else null
    val scheme: ColorScheme = dynamic ?: if (dark) NeonColors else LightColors
    val animationsOn = settings.animations && platformAnimationsEnabled()
    PlatformSystemBars(darkBackground = dark)
    CompositionLocalProvider(LocalAnimations provides animationsOn) {
        MaterialTheme(colorScheme = scheme, typography = typography(), shapes = HusShapes, content = content)
    }
}

/** Farver for hver posttype: (baggrund, indhold). I det mørke tema er indholdet neon-accenten. */
@Composable
fun typeColors(type: ItemType): Pair<Color, Color> {
    val c = MaterialTheme.colorScheme
    if (isDarkUi()) {
        return when (type) {
            ItemType.DOKUMENT -> c.surfaceContainerHigh to c.primary
            ItemType.UDSTYR -> c.surfaceContainerHigh to c.secondary
            ItemType.VAERDIER -> c.surfaceContainerHigh to c.tertiary
        }
    }
    return when (type) {
        ItemType.DOKUMENT -> c.tertiaryContainer to c.onTertiaryContainer
        ItemType.UDSTYR -> c.secondaryContainer to c.onSecondaryContainer
        ItemType.VAERDIER -> c.primaryContainer to c.onPrimaryContainer
    }
}

/** Accentfarve for en posttype (kantfarve på kort). */
@Composable
fun typeAccent(type: ItemType): Color {
    val c = MaterialTheme.colorScheme
    return when (type) {
        ItemType.DOKUMENT -> c.primary
        ItemType.UDSTYR -> c.secondary
        ItemType.VAERDIER -> c.tertiary
    }
}
