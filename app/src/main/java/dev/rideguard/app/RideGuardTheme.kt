package dev.rideguard.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Navy, electric blue and aqua inspired by the RideGuard shield icon. */
private val RideGuardColors = darkColorScheme(
    primary = Color(0xFF5FE7E8),
    onPrimary = Color(0xFF00363E),
    primaryContainer = Color(0xFF0D5366),
    onPrimaryContainer = Color(0xFFC9F6FF),
    secondary = Color(0xFF74B8FC),
    onSecondary = Color(0xFF092B53),
    secondaryContainer = Color(0xFF1E466E),
    onSecondaryContainer = Color(0xFFD9EAFF),
    tertiary = Color(0xFF42D9C7),
    onTertiary = Color(0xFF003830),
    tertiaryContainer = Color(0xFF0B5D55),
    onTertiaryContainer = Color(0xFFB8F6EA),
    background = Color(0xFF091A30),
    onBackground = Color(0xFFEAF4FB),
    surface = Color(0xFF102640),
    onSurface = Color(0xFFEAF4FB),
    surfaceVariant = Color(0xFF1B3954),
    onSurfaceVariant = Color(0xFFBBD0DF),
    surfaceContainerLowest = Color(0xFF091A30),
    surfaceContainerLow = Color(0xFF122D49),
    surfaceContainer = Color(0xFF173451),
    surfaceContainerHigh = Color(0xFF1D3C5B),
    surfaceContainerHighest = Color(0xFF244563),
    outline = Color(0xFF7494AC),
    outlineVariant = Color(0xFF3A5871),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

private val DayColors = lightColorScheme(
    primary = Color(0xFF00646E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC0F3F2),
    onPrimaryContainer = Color(0xFF00363E),
    secondary = Color(0xFF1C5487),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9EAFF),
    onSecondaryContainer = Color(0xFF092B53),
    tertiary = Color(0xFF00614F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFB8F6EA),
    onTertiaryContainer = Color(0xFF003830),
    background = Color(0xFFEAF2F8),
    onBackground = Color(0xFF102640),
    surface = Color.White,
    onSurface = Color(0xFF102640),
    surfaceVariant = Color(0xFFDFEAF2),
    onSurfaceVariant = Color(0xFF374F63),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7FAFD),
    surfaceContainer = Color(0xFFF2F7FB),
    surfaceContainerHigh = Color(0xFFF7FAFD),
    surfaceContainerHighest = Color.White,
    surfaceTint = Color(0xFF00646E),
    outline = Color(0xFF586F82),
    outlineVariant = Color(0xFFAFBFCC),
    error = Color(0xFFAF2532),
    onError = Color.White,
)

@Composable
fun RideGuardTheme(light: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (light) DayColors else RideGuardColors, content = content)
}
