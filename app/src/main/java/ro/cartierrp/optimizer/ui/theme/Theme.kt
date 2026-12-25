package ro.cartierrp.optimizer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ro.cartierrp.optimizer.R

object CartierColors {
    val Void = Color(0xFF04020A)
    val Ground = Color(0xFF07050D)
    val Ground2 = Color(0xFF0B0716)
    val Panel = Color(0xFF110A1F)
    val Panel2 = Color(0xFF180F2C)
    val Panel3 = Color(0xFF21153A)
    val Line = Color(0xFF2B1F4B)
    val LineStrong = Color(0xFF3D2B68)
    val EdgeTop = Color(0xFF6A3DFF)
    val Violet = Color(0xFF8B5CFF)
    val Violet2 = Color(0xFFA98BFF)
    val VioletDeep = Color(0xFF4B21B8)
    val Gold = Color(0xFFF5B82E)
    val GoldBright = Color(0xFFFFD166)
    val GoldBg = Color(0xFF2B2009)
    val Cyan = Color(0xFF33DCF2)
    val Ink = Color(0xFFF1EEFB)
    val Ink2 = Color(0xFFC3BCD8)
    val Ink3 = Color(0xFF9790B1)
    val Success = Color(0xFF55E67C)
    val SuccessBg = Color(0xFF0E2A18)
    val Warning = Color(0xFFFFC04D)
    val WarningBg = Color(0xFF2E210E)
    val Danger = Color(0xFFFF5F73)
    val DangerBg = Color(0xFF34101A)
    val DangerFill = Color(0xFF8A1D33)
}

val TekturFontFamily = FontFamily(
    Font(R.font.tektur_bold, FontWeight.Bold),
)

val OnestFontFamily = FontFamily(
    Font(R.font.onest_medium, FontWeight.Medium),
)

private val CartierColorScheme = darkColorScheme(
    primary = CartierColors.Violet,
    onPrimary = Color.White,
    primaryContainer = CartierColors.VioletDeep,
    onPrimaryContainer = CartierColors.Ink,
    secondary = CartierColors.Gold,
    onSecondary = CartierColors.Void,
    secondaryContainer = CartierColors.GoldBg,
    onSecondaryContainer = CartierColors.GoldBright,
    tertiary = CartierColors.Cyan,
    onTertiary = CartierColors.Void,
    background = CartierColors.Ground,
    onBackground = CartierColors.Ink,
    surface = CartierColors.Panel,
    onSurface = CartierColors.Ink,
    surfaceVariant = CartierColors.Panel2,
    onSurfaceVariant = CartierColors.Ink2,
    outline = CartierColors.LineStrong,
    error = CartierColors.Danger,
    onError = Color.White,
)

private val CartierTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = TekturFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = CartierColors.Ink,
    ),
    titleMedium = TextStyle(
        fontFamily = TekturFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        color = CartierColors.Ink,
    ),
    titleSmall = TextStyle(
        fontFamily = TekturFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = CartierColors.GoldBright,
    ),
    bodyMedium = TextStyle(
        fontFamily = OnestFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = CartierColors.Ink2,
    ),
    bodySmall = TextStyle(
        fontFamily = OnestFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = CartierColors.Ink3,
    ),
    labelLarge = TextStyle(
        fontFamily = TekturFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = OnestFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

@Composable
fun CartierOptimizerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CartierColorScheme,
        typography = CartierTypography,
        content = content,
    )
}
