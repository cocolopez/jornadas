package com.perez.jornadas

import android.app.Activity
import android.graphics.Typeface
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Una paleta completa: colores de marca, acentos y fondos para modo claro y oscuro. */
class AppPalette(
    val id: String, val name: String,
    val primary: Color, val secondary: Color, val tertiary: Color,
    val primaryDark: Color, val secondaryDark: Color, val tertiaryDark: Color,
    val brand: List<Color>,
    val bgLight: Color, val inkLight: Color, val bgDark: Color, val surfaceDark: Color
)

val AppPalettes = listOf(
    AppPalette(
        "atardecer", "Atardecer",
        primary = Color(0xFF6D3BD6), secondary = Color(0xFFFF6B57), tertiary = Color(0xFFF5A623),
        primaryDark = Color(0xFFB9A0FF), secondaryDark = Color(0xFFFF9A8A), tertiaryDark = Color(0xFFFFC966),
        brand = listOf(Color(0xFF4C1D95), Color(0xFF7C3AED), Color(0xFFF2603F)),
        bgLight = Color(0xFFFAF6FF), inkLight = Color(0xFF1F1535), bgDark = Color(0xFF120B1F), surfaceDark = Color(0xFF1B1230)
    ),
    AppPalette(
        "oceano", "Océano",
        primary = Color(0xFF0B66C3), secondary = Color(0xFFFF8A3D), tertiary = Color(0xFFF2C230),
        primaryDark = Color(0xFF8CC8FF), secondaryDark = Color(0xFFFFAE78), tertiaryDark = Color(0xFFFFD866),
        brand = listOf(Color(0xFF0B3B8F), Color(0xFF0B66C3), Color(0xFF0EA5E9)),
        bgLight = Color(0xFFF2F8FD), inkLight = Color(0xFF0B2239), bgDark = Color(0xFF08121D), surfaceDark = Color(0xFF0E1C2B)
    ),
    AppPalette(
        "menta", "Menta",
        primary = Color(0xFF0F766E), secondary = Color(0xFFE8654B), tertiary = Color(0xFFE2A12B),
        primaryDark = Color(0xFF5FD3BF), secondaryDark = Color(0xFFFF9B85), tertiaryDark = Color(0xFFF2C466),
        brand = listOf(Color(0xFF0B6B63), Color(0xFF22B59B)),
        bgLight = Color(0xFFFAF7F2), inkLight = Color(0xFF1E211F), bgDark = Color(0xFF0F1514), surfaceDark = Color(0xFF151C1B)
    ),
    AppPalette(
        "bosque", "Bosque",
        primary = Color(0xFF237A3B), secondary = Color(0xFFD97706), tertiary = Color(0xFF84CC16),
        primaryDark = Color(0xFF7BE08F), secondaryDark = Color(0xFFFFB454), tertiaryDark = Color(0xFFB7F05A),
        brand = listOf(Color(0xFF14532D), Color(0xFF237A3B), Color(0xFF4FA83D)),
        bgLight = Color(0xFFF6F9F1), inkLight = Color(0xFF15240F), bgDark = Color(0xFF0D150E), surfaceDark = Color(0xFF132016)
    ),
    AppPalette(
        "frutilla", "Frutilla",
        primary = Color(0xFFC2185B), secondary = Color(0xFF7C3AED), tertiary = Color(0xFFF59E0B),
        primaryDark = Color(0xFFFF8FBF), secondaryDark = Color(0xFFC4A5FF), tertiaryDark = Color(0xFFFFC266),
        brand = listOf(Color(0xFF9D174D), Color(0xFFDB2777), Color(0xFFEA580C)),
        bgLight = Color(0xFFFFF5F8), inkLight = Color(0xFF2D0F1D), bgDark = Color(0xFF1A0A12), surfaceDark = Color(0xFF26121C)
    )
)

/** Degradado de marca de la paleta elegida; lo usan el encabezado, la pantalla de entrada y las tarjetas de total. */
class Brand(val brush: Brush, val start: Color)

val LocalBrand = staticCompositionLocalOf {
    Brand(Brush.linearGradient(listOf(Color(0xFF4C1D95), Color(0xFFF2603F))), Color(0xFF4C1D95))
}

private fun Color.mix(o: Color, t: Float): Color = lerp(this, o, t)
private fun onOf(c: Color): Color = if (c.luminance() > 0.40f) Color(0xFF14110F) else Color.White

/** Arma el esquema de Material a partir de los pocos colores de la paleta. */
private fun buildScheme(p: AppPalette, dark: Boolean): ColorScheme {
    val bg = if (dark) p.bgDark else p.bgLight
    val surface = if (dark) p.surfaceDark else Color.White
    val ink = if (dark) Color.White.mix(p.primaryDark, 0.10f) else p.inkLight
    val pri = if (dark) p.primaryDark else p.primary
    val sec = if (dark) p.secondaryDark else p.secondary
    val ter = if (dark) p.tertiaryDark else p.tertiary
    val a = if (dark) 0.30f else 0.15f
    fun cont(c: Color) = c.copy(alpha = a).compositeOver(surface)
    fun onCont(c: Color) = if (dark) c.mix(Color.White, 0.55f) else c.mix(Color.Black, 0.45f)
    fun over(x: Float) = ink.copy(alpha = x).compositeOver(surface)
    val outline = ink.copy(alpha = 0.45f).compositeOver(bg)
    val outlineVar = ink.copy(alpha = 0.14f).compositeOver(bg)
    val onVar = ink.mix(bg, 0.32f)
    val lowest = if (dark) bg.mix(Color.Black, 0.25f) else Color.White
    return if (dark) darkColorScheme(
        primary = pri, onPrimary = onOf(pri), primaryContainer = cont(pri), onPrimaryContainer = onCont(pri),
        secondary = sec, onSecondary = onOf(sec), secondaryContainer = cont(sec), onSecondaryContainer = onCont(sec),
        tertiary = ter, onTertiary = onOf(ter), tertiaryContainer = cont(ter), onTertiaryContainer = onCont(ter),
        background = bg, onBackground = ink, surface = surface, onSurface = ink,
        surfaceVariant = over(0.10f), onSurfaceVariant = onVar, surfaceTint = pri,
        outline = outline, outlineVariant = outlineVar,
        surfaceContainerLowest = lowest, surfaceContainerLow = over(0.03f), surfaceContainer = over(0.06f),
        surfaceContainerHigh = over(0.09f), surfaceContainerHighest = over(0.12f)
    ) else lightColorScheme(
        primary = pri, onPrimary = onOf(pri), primaryContainer = cont(pri), onPrimaryContainer = onCont(pri),
        secondary = sec, onSecondary = onOf(sec), secondaryContainer = cont(sec), onSecondaryContainer = onCont(sec),
        tertiary = ter, onTertiary = onOf(ter), tertiaryContainer = cont(ter), onTertiaryContainer = onCont(ter),
        background = bg, onBackground = ink, surface = surface, onSurface = ink,
        surfaceVariant = over(0.07f), onSurfaceVariant = onVar, surfaceTint = pri,
        outline = outline, outlineVariant = outlineVar,
        surfaceContainerLowest = lowest, surfaceContainerLow = over(0.03f), surfaceContainer = over(0.05f),
        surfaceContainerHigh = over(0.08f), surfaceContainerHighest = over(0.11f)
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

// Letra condensada y fuerte para títulos y montos: le da carácter propio
private val Display = FontFamily(Typeface.create("sans-serif-condensed", Typeface.BOLD))

private val AppTypography = Typography(
    headlineLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 27.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp)
)

/** mode: "auto" (sigue al celu), "light" o "dark". */
@Composable
fun AppTheme(paletteId: String, mode: String, content: @Composable () -> Unit) {
    val pal = AppPalettes.firstOrNull { it.id == paletteId } ?: AppPalettes[0]
    val dark = when (mode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val scheme = remember(pal, dark) { buildScheme(pal, dark) }
    val brand = remember(pal) { Brand(Brush.linearGradient(pal.brand), pal.brand.first()) }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.window?.statusBarColor = pal.brand.first().toArgb()
        }
    }
    CompositionLocalProvider(LocalBrand provides brand) {
        MaterialTheme(colorScheme = scheme, shapes = AppShapes, typography = AppTypography, content = content)
    }
}
