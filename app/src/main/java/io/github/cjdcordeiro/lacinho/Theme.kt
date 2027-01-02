package io.github.cjdcordeiro.lacinho

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// A ribbon with two sides, on midnight. See docs/design.md.
val Midnight = Color(0xFF1E2148)
val Marigold = Color(0xFFF2B234)
val Teal = Color(0xFF3FBFA3)
private val DeepTeal = Color(0xFF17695B)

private val light = lightColorScheme(
    primary = Midnight, onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE9B8), onPrimaryContainer = Color(0xFF4A3816),
    secondary = DeepTeal, onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDEBDD), onSecondaryContainer = Color(0xFF0C3827),
    background = Color.White, onBackground = Midnight,
    surface = Color.White, onSurface = Midnight,
    surfaceVariant = Color(0xFFEDEFF8), onSurfaceVariant = Color(0xFF585C86),
    surfaceContainerLow = Color(0xFFF5F6FB), surfaceContainer = Color(0xFFF5F6FB),
    surfaceContainerHigh = Color(0xFFEDEFF8), surfaceContainerHighest = Color(0xFFE4E7F4),
    outline = Color(0xFF7C80A6), outlineVariant = Color(0xFFD3D6E8),
)

private val dark = darkColorScheme(
    primary = Marigold, onPrimary = Midnight,
    primaryContainer = Color(0xFF5A4726), onPrimaryContainer = Color(0xFFFFE9B8),
    secondary = Color(0xFF8FD6B6), onSecondary = Color(0xFF0C3827),
    secondaryContainer = Color(0xFF1D5540), onSecondaryContainer = Color(0xFFCDEBDD),
    background = Color(0xFF12142E), onBackground = Color(0xFFECEDFA),
    surface = Color(0xFF12142E), onSurface = Color(0xFFECEDFA),
    surfaceVariant = Color(0xFF2A2D57), onSurfaceVariant = Color(0xFFB9BCDD),
    surfaceContainerLow = Color(0xFF1F2246), surfaceContainer = Color(0xFF1F2246),
    surfaceContainerHigh = Color(0xFF2A2D57), surfaceContainerHighest = Color(0xFF353965),
    outline = Color(0xFF8E92BD), outlineVariant = Color(0xFF41456F),
)

private val bricolage = FontFamily(
    Font(R.font.bricolage_regular, FontWeight.Normal),
    Font(R.font.bricolage_bold, FontWeight.Bold),
)

private fun type(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = bricolage, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

private val typography = Typography(
    displaySmall = type(40, 42, FontWeight.Bold),
    headlineLarge = type(32, 36, FontWeight.Bold),
    headlineSmall = type(24, 28, FontWeight.Bold),
    titleLarge = type(20, 26, FontWeight.Bold),
    titleMedium = type(17, 22, FontWeight.Bold),
    titleSmall = type(14, 18, FontWeight.Bold),
    bodyLarge = type(16, 24),
    bodyMedium = type(14, 20),
    bodySmall = type(13, 18),
    labelLarge = type(15, 20, FontWeight.Bold),
    labelMedium = type(13, 16),
    labelSmall = type(11, 14),
)

@Composable
fun LacinhoTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (isSystemInDarkTheme()) dark else light,
    typography = typography,
    shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(20.dp)),
    content = content,
)
