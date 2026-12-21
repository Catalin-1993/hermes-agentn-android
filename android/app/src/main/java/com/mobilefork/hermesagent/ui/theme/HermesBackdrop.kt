package com.mobilefork.hermesagent.ui.theme

import kotlin.math.hypot
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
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
    /** The canvas: lit from the top left corner, itself over most of the page, deepest at the bottom right. */
    val canvasLit: Color,
    val canvas: Color,
    val canvasDeep: Color,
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
        border = Color(0xFFE3E5EA),
        highlight = Color(0x57FFFFFF),
        accentGlow = Color(0x2E1D64D8),
        secondaryGlow = Color(0x1F12804A),
        canvasLit = Color(0xFFFEFEFE),
        canvas = Color(0xFFF5F6F8),
        canvasDeep = Color(0xFFEAECF0),
        tabBar = Color(0xFFFFFFFF),
        tabSelected = Color(0xFFECEEF2),
        bubbleAgent = Color(0xFFECEEF2),
        bubbleUser = Color(0xFFD4E0F8),
        accentContainer = Color(0xFFD2E0F7),
        success = Color(0xFF12804A),
        successContainer = Color(0xFFD0E6DB),
        mutedText = Color(0xFF62656B),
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
    // White cards need a canvas a shade under white to lift off.
    val paper = if (lightCanvas && background.luminance() > 0.97f) lerp(background, Color(0xFF8A94A6), 0.07f) else background
    return HermesGlassTokens(
        panel = surface.copy(alpha = if (lightCanvas) 0.82f else 0.76f),
        elevatedPanel = surfaceVariant.copy(alpha = if (lightCanvas) 0.92f else 0.88f),
        border = lerp(surfaceVariant, onSurface, if (lightCanvas) 0.04f else 0.14f).copy(alpha = 0.92f),
        highlight = Color.White.copy(alpha = if (lightCanvas) 0.34f else 0.20f),
        accentGlow = primary.copy(alpha = if (lightCanvas) 0.18f else 0.24f),
        secondaryGlow = secondary.copy(alpha = if (lightCanvas) 0.12f else 0.18f),
        // One light, from the top left corner, and nothing else: neutral, with a breath of the accent in it.
        canvasLit = if (lightCanvas) lerp(paper, Color.White, 0.90f) else lerp(lerp(background, Color.White, 0.085f), primary, 0.05f),
        canvas = paper,
        canvasDeep = if (lightCanvas) lerp(paper, Color(0xFF8A94A6), 0.10f) else lerp(background, Color.Black, 0.35f),
        tabBar = surface,
        tabSelected = surfaceVariant,
        bubbleAgent = surfaceVariant,
        bubbleUser = lerp(surface, primary, if (lightCanvas) 0.19f else 0.34f),
        accentContainer = lerp(surface, primary, if (lightCanvas) 0.20f else 0.28f),
        success = secondary,
        successContainer = lerp(surface, secondary, if (lightCanvas) 0.20f else 0.28f),
        mutedText = lerp(onSurface, surface, if (lightCanvas) 0.34f else 0.32f),
        // A soft, low, cool shadow: surfaces lift off the canvas without a grey halo around them.
        softShadow = if (lightCanvas) lerp(Color.Black, primary, 0.20f).copy(alpha = 0.075f) else Color.Black.copy(alpha = 0.34f),
        // Light panels read as near-solid paper; dark ones keep a little of the canvas through them.
        glassFillTop = surface.copy(alpha = if (lightCanvas) 0.96f else 0.66f),
        glassFillBottom = surface.copy(alpha = if (lightCanvas) 0.88f else 0.54f),
        glassRimTop = Color.White.copy(alpha = if (lightCanvas) 0.95f else 0.10f),
        glassRimBottom = onSurface.copy(alpha = if (lightCanvas) 0.06f else 0.08f),
        lightCanvas = lightCanvas,
    )
}

/** How the light falls off from its corner: no edge anywhere, so it never reads as a spot. */
private const val LIGHT_STEPS = 10

/**
 * The canvas colour at a distance from the lit corner: 0 in it, 1 in the corner opposite. The light is
 * spent by the middle of the page; from there on it only deepens.
 */
fun HermesGlassTokens.canvasAt(distance: Float): Color {
    val at = distance.coerceIn(0f, 1f)
    val lit = (1f - at / 0.62f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    val deep = ((at - 0.45f) / 0.55f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    return lerp(lerp(canvas, canvasLit, lit), canvasDeep, deep)
}

/** The canvas colour at a height of the window, half way across it, for pages that paint one flat colour. */
fun HermesGlassTokens.backdropColorAt(fraction: Float): Color = canvasAt(0.2f + 0.8f * fraction.coerceIn(0f, 1f))

/**
 * The canvas of a whole window, opaque, as a shader for something whose own top left corner lies at
 * [origin] in it. Whatever paints itself with this disappears into the page.
 */
internal fun HermesGlassTokens.canvasShader(window: Size, origin: Offset = Offset.Zero): android.graphics.Shader {
    val reach = hypot(window.width, window.height).coerceAtLeast(1f)
    return android.graphics.RadialGradient(
        -origin.x,
        -origin.y,
        reach,
        IntArray(LIGHT_STEPS + 1) { canvasAt(it / LIGHT_STEPS.toFloat()).toArgb() },
        FloatArray(LIGHT_STEPS + 1) { it / LIGHT_STEPS.toFloat() },
        android.graphics.Shader.TileMode.CLAMP,
    )
}

@Composable
fun HermesBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = LocalHermesGlassTokens.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val light = ShaderBrush(tokens.canvasShader(size))
                onDrawBehind { drawRect(light) }
            },
        content = content,
    )
}

/**
 * Covers what lies here with the page's own canvas, as opaque at each height as [alphas] says (height from
 * 0 to 1, then how opaque). The colours are those the page has at that very spot, so a fading text goes
 * and the light behind it stays as it was.
 */
@Composable
internal fun Modifier.canvasVeil(over: Boolean = false, alphas: CacheDrawScope.() -> List<Pair<Float, Float>>): Modifier {
    val tokens = LocalHermesGlassTokens.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    var window by remember { mutableStateOf(Size.Zero) }
    return this
        .onGloballyPositioned {
            origin = it.positionInRoot()
            window = it.findRootCoordinates().size.toSize()
        }
        .drawWithCache {
            val stops = alphas()
            val mask = android.graphics.LinearGradient(
                0f, 0f, 0f, size.height.coerceAtLeast(1f),
                IntArray(stops.size) { Color.Black.copy(alpha = stops[it].second.coerceIn(0f, 1f)).toArgb() },
                FloatArray(stops.size) { stops[it].first },
                android.graphics.Shader.TileMode.CLAMP,
            )
            val canvas = tokens.canvasShader(if (window.isEmpty()) size else window, origin)
            // One paint that is both: the canvas, let through by the mask. No layer to go wrong.
            val veil = ShaderBrush(android.graphics.ComposeShader(canvas, mask, android.graphics.PorterDuff.Mode.DST_IN))
            onDrawWithContent {
                if (over) drawContent()
                drawRect(veil)
                if (!over) drawContent()
            }
        }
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
    val blue = Color(0xFF3B7DED)
    val orange = Color(0xFFE08433)
    val pink = Color(0xFFDB5C86)
    val amber = Color(0xFFC98F1E)
    val slate = Color(0xFF66728A)
    val teal = Color(0xFF1B9396)
    val green = Color(0xFF2F965C)
    val violet = Color(0xFF7F6AE0)
    val red = Color(0xFFDE5B52)
}
