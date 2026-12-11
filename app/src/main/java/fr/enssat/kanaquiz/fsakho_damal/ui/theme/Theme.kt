package fr.enssat.kanaquiz.fsakho_damal.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColorScheme = lightColorScheme(
    primary = JapaneseRed,
    onPrimary = Color.White,
    primaryContainer = SoftRed,
    onPrimaryContainer = InkBlack,

    secondary = SageGreen,
    onSecondary = Color.White,
    secondaryContainer = SoftGreen,
    onSecondaryContainer = InkBlack,

    tertiary = MutedText,
    onTertiary = Color.White,

    background = WarmIvory,
    onBackground = InkBlack,

    surface = PaperWhite,
    onSurface = InkBlack,
    surfaceVariant = SoftBeige,
    onSurfaceVariant = MutedText,

    outline = SoftBorder,
    error = Color(0xFFBA1A1A)
)

private val DarkColorScheme = darkColorScheme(
    primary = LightRed,
    onPrimary = DarkBackground,
    primaryContainer = JapaneseRed,
    onPrimaryContainer = Color.White,

    secondary = LightSage,
    onSecondary = DarkBackground,
    secondaryContainer = SageGreen,
    onSecondaryContainer = Color.White,

    tertiary = SoftBeige,

    background = DarkBackground,
    onBackground = WarmIvory,

    surface = DarkSurface,
    onSurface = WarmIvory,
    surfaceVariant = Color(0xFF353833),
    onSurfaceVariant = SoftBeige,

    outline = MutedText
)

@Composable
fun KanaQuizTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context)
            else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}