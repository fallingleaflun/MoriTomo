package dev.moritomo.dictionary.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColors = lightColorScheme(
    primary = Color(0xFF264E45),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7E5DE),
    onPrimaryContainer = Color(0xFF0D2E27),
    secondary = Color(0xFFB65A3C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDBCF),
    background = Color(0xFFF8F4EC),
    surface = Color(0xFFFFFBF4),
    surfaceVariant = Color(0xFFE9E2D7),
    onSurface = Color(0xFF1D1B18),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA9CCBF),
    onPrimary = Color(0xFF12372F),
    primaryContainer = Color(0xFF264E45),
    onPrimaryContainer = Color(0xFFD7E5DE),
    secondary = Color(0xFFFFB59E),
    onSecondary = Color(0xFF63210D),
    background = Color(0xFF171613),
    surface = Color(0xFF1F1E1A),
    surfaceVariant = Color(0xFF4A463F),
    onSurface = Color(0xFFE9E2D7),
)

@Composable
fun MoriTomoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = colors.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
            window.isNavigationBarContrastEnforced = false
        }
    }
    MaterialTheme(
        colorScheme = colors,
        content = content,
    )
}

