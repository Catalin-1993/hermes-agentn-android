package com.mobilefork.hermesagent.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Semantic colors for Hermes' original translucent, refractive panel language. */
@Immutable
data class HermesGlassTokens(
    val panel: Color,
    val elevatedPanel: Color,
    val border: Color,
    val highlight: Color,
    val accentGlow: Color,
    val secondaryGlow: Color,
    val backdropTop: Color,
    val backdropMiddle: Color,
    val backdropBottom: Color,
    val tabBar: Color,
    val tabSelected: Color,
    val bubbleAgent: Color,
    val bubbleUser: Color,
    val accentContainer: Color,
    val success: Color,
    val successContainer: Color,
    val mutedText: Color,
    val softShadow: Color,
    val glassFillTop: Color,
    val glassFillBottom: Color,
    val glassRimTop: Color,
    val glassRimBottom: Color,
    val lightCanvas: Boolean,
) {
    val rim: Brush = Brush.verticalGradient(listOf(highlight, border, border, accentGlow))
}

val LocalHermesGlassTokens = staticCompositionLocalOf {
    HermesGlassTokens(
        panel = Color(0xFFFFFFFF),
        elevatedPanel = Color(0xFFF5F5F6),
        border = Color(0xFFEBEBED),
        highlight = Color(0x57FFFFFF),
        accentGlow = Color(0x2E0066D6),
        secondaryGlow = Color(0x1F0A9B3C),
        backdropTop = Color(0xFFEBF3FC),
        backdropMiddle = Color(0xFFFFFFFF),
        backdropBottom = Color(0xFFF2FAF5),
        tabBar = Color(0xFFFFFFFF),
        tabSelected = Color(0xFFEBEBED),
        bubbleAgent = Color(0xFFEBEBED),
        bubbleUser = Color(0xFFCFE5FB),
        accentContainer = Color(0xFFCCE0F7),
        success = Color(0xFF0A9B3C),
        successContainer = Color(0xFFCEEBD8),
        mutedText = Color(0xFF6B6F76),
        softShadow = Color(0x1F16324F),
        glassFillTop = Color(0xDBFFFFFF),
        glassFillBottom = Color(0xA8FFFFFF),
        glassRimTop = Color(0xF2FFFFFF),
        glassRimBottom = Color(0x14111318),
        lightCanvas = true,
    )
}

internal fun hermesGlassTokens(
    primary: Color,
    secondary: Color,
    background: Color,
    surface: Color,
    surfaceVariant: Color,
    onSurface: Color,
    lightCanvas: Boolean,
): HermesGlassTokens {
    return HermesGlassTokens(
        panel = surface.copy(alpha = if (lightCanvas) 0.82f else 0.76f),
        elevatedPanel = surfaceVariant.copy(alpha = if (lightCanvas) 0.92f else 0.88f),
        border = lerp(surfaceVariant, onSurface, if (lightCanvas) 0.04f else 0.50f).copy(alpha = 0.92f),
        highlight = Color.White.copy(alpha = if (lightCanvas) 0.34f else 0.20f),
        accentGlow = primary.copy(alpha = if (lightCanvas) 0.18f else 0.24f),
        secondaryGlow = secondary.copy(alpha = if (lightCanvas) 0.12f else 0.18f),
        // A near-neutral canvas: the accent is a breath at the top, not a wash over the page.
        backdropTop = lerp(lerp(background, Color(0xFF8A94A6), if (lightCanvas) 0.07f else 0f), primary, if (lightCanvas) 0.035f else 0.10f),
        backdropMiddle = background,
        backdropBottom = lerp(lerp(background, Color(0xFF8A94A6), if (lightCanvas) 0.09f else 0f), secondary, if (lightCanvas) 0.015f else 0.05f),
        tabBar = surface,
        tabSelected = surfaceVariant,
        bubbleAgent = surfaceVariant,
        bubbleUser = lerp(surface, primary, if (lightCanvas) 0.19f else 0.34f),
        accentContainer = lerp(surface, primary, if (lightCanvas) 0.20f else 0.28f),
        success = secondary,
        successContainer = lerp(surface, secondary, if (lightCanvas) 0.20f else 0.28f),
        mutedText = lerp(onSurface, surface, if (lightCanvas) 0.42f else 0.32f),
        // A soft, low, cool shadow: surfaces lift off the canvas without a grey halo around them.
        softShadow = if (lightCanvas) lerp(Color.Black, primary, 0.20f).copy(alpha = 0.075f) else Color.Black.copy(alpha = 0.34f),
        // Light panels read as near-solid paper; dark ones keep a little of the canvas through them.
        glassFillTop = surface.copy(alpha = if (lightCanvas) 0.96f else 0.66f),
        glassFillBottom = surface.copy(alpha = if (lightCanvas) 0.88f else 0.54f),
        glassRimTop = Color.White.copy(alpha = if (lightCanvas) 0.95f else 0.14f),
        glassRimBottom = onSurface.copy(alpha = if (lightCanvas) 0.06f else 0.08f),
        lightCanvas = lightCanvas,
    )
}

/** The one canvas under every page: pages draw on it and never paint their own background. */
private const val BACKDROP_MIDDLE_STOP = 0.44f

// A tinted light canvas stays tinted all the way down, so white cards lift off it.
private fun HermesGlassTokens.backdropCenter(): Color =
    if (lightCanvas) lerp(backdropTop, backdropBottom, 0.5f) else backdropMiddle

/** The canvas colour at a height, from 0 at the top of the window to 1 at the bottom. */
fun HermesGlassTokens.backdropColorAt(fraction: Float): Color {
    val at = fraction.coerceIn(0f, 1f)
    return if (at <= BACKDROP_MIDDLE_STOP) {
        lerp(backdropTop, backdropCenter(), at / BACKDROP_MIDDLE_STOP)
    } else {
        lerp(backdropCenter(), backdropBottom, (at - BACKDROP_MIDDLE_STOP) / (1f - BACKDROP_MIDDLE_STOP))
    }
}

@Composable
fun HermesBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = LocalHermesGlassTokens.current
    val backdrop = remember(tokens) {
        Brush.verticalGradient(
            0.0f to tokens.backdropTop,
            BACKDROP_MIDDLE_STOP to tokens.backdropCenter(),
            1.0f to tokens.backdropBottom,
        )
    }
    val glow = remember(tokens) { Brush.radialGradient(
        0.0f to tokens.accentGlow, 0.56f to Color.Transparent, radius = 920f,
    ) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backdrop)
            .then(if (tokens.lightCanvas) Modifier else Modifier.background(glow)),
        content = content,
    )
}

/** Transparent top-level surface color; panels use Material surface-container roles. */
fun hermesPanelColor(): Color = Color.Transparent

/** Backgrounds for generated agent faces: each carries white features on any canvas. */
val hermesAvatarPalette = listOf(
    Color(0xFF3F6FD8),
    Color(0xFF7A5CC9),
    Color(0xFFC2558B),
    Color(0xFFD0704A),
    Color(0xFF2F9486),
    Color(0xFF4C8F3F),
    Color(0xFF4A5A73),
    Color(0xFFB0822C),
)

/**
 * The category tiles behind settings icons: one quiet, mid-tone colour per area, each carrying a white
 * glyph on light and dark canvases alike. They mark where a row leads; they are never used as an accent.
 */
object HermesTileColors {
    val blue = Color(0xFF2F7CF6)
    val orange = Color(0xFFEE8530)
    val pink = Color(0xFFE0507F)
    val amber = Color(0xFFE2A21A)
    val slate = Color(0xFF627083)
    val teal = Color(0xFF169F9C)
    val green = Color(0xFF2E9E5B)
    val violet = Color(0xFF7D63E0)
    val red = Color(0xFFE0524A)
}
