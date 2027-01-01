package id.rae.superdex.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Matte-Black Tactical Palette
val RaeVoidBlack = Color(0xFF08090C)
val RaeSurfaceDark = Color(0xFF101217)
val RaeSurfaceCard = Color(0xFF161920)
val RaeSurfaceElevated = Color(0xFF1E222B)
val RaeBorderSubtle = Color(0xFF282D39)

// Signature Racing / Tactical Accents
val RaeOrange = Color(0xFFFF6B00)
val RaeOrangeDim = Color(0xFFCC5500)
val RaeEmerald = Color(0xFF00E5A0)
val RaeCrimson = Color(0xFFFF3B5C)
val RaeAmber = Color(0xFFFFB020)
val RaeCyan = Color(0xFF38BDF8)

val RaeTextPrimary = Color(0xFFF3F4F6)
val RaeTextSecondary = Color(0xFF9CA3AF)
val RaeTextMuted = Color(0xFF6B7280)

private val RaeDarkColorScheme = darkColorScheme(
    primary = RaeOrange,
    onPrimary = Color(0xFF0A0A0A),
    primaryContainer = Color(0xFF3A1C05),
    onPrimaryContainer = Color(0xFFFFD8BE),
    secondary = RaeEmerald,
    onSecondary = Color(0xFF051F16),
    secondaryContainer = Color(0xFF0B3527),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = RaeCyan,
    background = RaeVoidBlack,
    onBackground = RaeTextPrimary,
    surface = RaeSurfaceDark,
    onSurface = RaeTextPrimary,
    surfaceVariant = RaeSurfaceCard,
    onSurfaceVariant = RaeTextSecondary,
    outline = RaeBorderSubtle,
    error = RaeCrimson,
    onError = Color.White
)

private val RaeTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        letterSpacing = 0.5.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        letterSpacing = 0.3.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.4.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        letterSpacing = 0.6.sp
    )
)

@Composable
fun RaeSuperDexTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RaeDarkColorScheme,
        typography = RaeTypography,
        content = content
    )
}
