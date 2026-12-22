package com.mobilefork.hermesagent.ui.brain

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/** The app's theme as it was before a Brain page put its own over it. */
internal class AppLook(val colors: ColorScheme, val typography: Typography, val shapes: Shapes, val density: Density)

internal val LocalAppLook = staticCompositionLocalOf<AppLook?> { null }

/**
 * Draws a piece the whole app shares (a page's title, the message box) inside a Brain page exactly as it
 * looks elsewhere. Those pages have their own type scale, which made the same piece come out smaller there.
 */
@Composable
internal fun WithAppLook(content: @Composable () -> Unit) {
    val look = LocalAppLook.current ?: return content()
    MaterialTheme(colorScheme = look.colors, typography = look.typography, shapes = look.shapes) {
        CompositionLocalProvider(LocalDensity provides look.density) { com.mobilefork.hermesagent.ui.theme.HermesTouch(content) }
    }
}
