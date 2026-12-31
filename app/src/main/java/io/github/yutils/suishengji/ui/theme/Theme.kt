package io.github.yutils.suishengji.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.yutils.suishengji.AppContainer
import io.github.yutils.suishengji.core.data.AppSettings

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
val LocalNotifier = staticCompositionLocalOf<(String) -> Unit> { {} }

private data class Palette(
    val primary: Color, val onPrimary: Color, val primaryContainer: Color, val onPrimaryContainer: Color,
    val accent: Color, val secondaryContainer: Color,
    val darkPrimary: Color, val darkOnPrimary: Color, val darkPrimaryContainer: Color, val darkOnPrimaryContainer: Color,
    val darkAccent: Color, val darkSecondaryContainer: Color
)

private val Palettes = mapOf(
    "teal" to Palette(
        Color(0xFF0F766E), Color.White, Color(0xFFCCFBF1), Color(0xFF134E4A),
        Color(0xFFD97706), Color(0xFFFEF3C7),
        Color(0xFF5EEAD4), Color(0xFF042F2E), Color(0xFF115E59), Color(0xFFCCFBF1),
        Color(0xFFFBBF24), Color(0xFF78350F)
    ),
    "blue" to Palette(
        Color(0xFF2563EB), Color.White, Color(0xFFDBEAFE), Color(0xFF1E3A8A),
        Color(0xFF0D9488), Color(0xFFCCFBF1),
        Color(0xFF93C5FD), Color(0xFF172554), Color(0xFF1E40AF), Color(0xFFDBEAFE),
        Color(0xFF2DD4BF), Color(0xFF134E4A)
    ),
    "purple" to Palette(
        Color(0xFF7C3AED), Color.White, Color(0xFFEDE9FE), Color(0xFF4C1D95),
        Color(0xFFDB2777), Color(0xFFFCE7F3),
        Color(0xFFC4B5FD), Color(0xFF2E1065), Color(0xFF5B21B6), Color(0xFFEDE9FE),
        Color(0xFFF472B6), Color(0xFF831843)
    ),
    "orange" to Palette(
        Color(0xFFEA580C), Color.White, Color(0xFFFFEDD5), Color(0xFF7C2D12),
        Color(0xFF0F766E), Color(0xFFCCFBF1),
        Color(0xFFFDBA74), Color(0xFF431407), Color(0xFF9A3412), Color(0xFFFFEDD5),
        Color(0xFF5EEAD4), Color(0xFF115E59)
    )
)

@Composable
fun SuiShengJiTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val palette = Palettes[settings.colorTheme] ?: Palettes["teal"]!!
    val context = LocalContext.current

    val colorScheme = if (settings.dynamicColor && Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) {
        darkColorScheme(
            primary = palette.darkPrimary,
            onPrimary = palette.darkOnPrimary,
            primaryContainer = palette.darkPrimaryContainer,
            onPrimaryContainer = palette.darkOnPrimaryContainer,
            secondary = palette.darkPrimary,
            onSecondary = palette.darkOnPrimary,
            secondaryContainer = Color(0xFF134E4A),
            onSecondaryContainer = Color(0xFFCCFBF1),
            tertiary = Color(0xFFA5B4FC),
            background = Color(0xFF0C1214),
            onBackground = Color(0xFFE8F0EE),
            surface = Color(0xFF141D20),
            onSurface = Color(0xFFE8F0EE),
            surfaceVariant = Color(0xFF1D2A2E),
            onSurfaceVariant = Color(0xFF9BB0B3),
            outline = Color(0xFF314348),
            outlineVariant = Color(0xFF233237),
            error = Color(0xFFF87171)
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.onPrimaryContainer,
            secondary = palette.accent,
            onSecondary = Color.White,
            secondaryContainer = palette.primaryContainer,
            onSecondaryContainer = palette.onPrimaryContainer,
            tertiary = Color(0xFF4F46E5),
            background = Color(0xFFF6F8F7),
            onBackground = Color(0xFF122124),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF122124),
            surfaceVariant = Color(0xFFEEF3F1),
            onSurfaceVariant = Color(0xFF526568),
            outline = Color(0xFFBCCBC8),
            outlineVariant = Color(0xFFDCE6E3),
            error = Color(0xFFDC2626)
        )
    }

    val typography = Typography(
        headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold),
        headlineMedium = TextStyle(fontSize = 23.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold),
        titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
        titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
        titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
        bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 25.sp, fontWeight = FontWeight.Normal),
        bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal),
        bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
        labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
        labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium)
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        content = content
    )
}
