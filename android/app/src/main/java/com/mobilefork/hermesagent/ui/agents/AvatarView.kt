package com.mobilefork.hermesagent.ui.agents

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AvatarBody
import com.mobilefork.hermesagent.data.AvatarPreset
import kotlin.math.ceil
import kotlin.math.roundToInt

/** The window a living character is drawn in, clear around it. */
private class AvatarView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {
    private var stage: AvatarStudio.Stage? = null
    private var shownAt = 0L
    private var wide = 0
    private var high = 0
    var onFirst: () -> Unit = {}

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    /** Draws the character as it is now, unless the last picture is hardly on the screen yet. */
    fun show(life: Life, look: LivingLook, shot: AvatarShot, room: FloatArray) {
        val stage = stage ?: return
        if (width == 0 || height == 0) return
        val now = System.nanoTime()
        // Sixty pictures a second are plenty, and half as many for one no larger than a fingertip.
        val small = height < 44 * resources.displayMetrics.density
        if (now - shownAt < (if (small) 28_000_000L else 10_000_000L)) return
        // No finer than this phone draws in time. The size changes in steps, so a picture that grows is not made anew each time.
        val share = AvatarStudio.share(shot.unit)
        fun step(side: Int) = (ceil(side * share / STEP) * STEP).toInt()
        if (wide < step(width) || high < step(height) || wide > step(width) * 1.35f) {
            wide = step(width)
            high = step(height)
        }
        val drawn = stage.show(wide, high) { frame ->
            look.describe(frame)
            room.copyInto(frame.room)
            frame.pose(life.motion)
            shot.onto(frame, width.toFloat(), height.toFloat())
        }
        if (drawn) shownAt = now
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        stage = AvatarStudio.Stage(context.applicationContext, surface)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        stage?.close()
        stage = null
        // The studio lets go of it, once it is done with it.
        return false
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = onFirst()

    private companion object {
        const val STEP = 32f
    }
}

/** What the page around a character throws back at it, in linear light: nearly white, with a breath of the page's own colour. */
@Composable
private fun roomLight(): FloatArray {
    val page = MaterialTheme.colorScheme.background
    val accent = MaterialTheme.colorScheme.primary
    return remember(page, accent) {
        val seen = lerp(page, accent, 0.30f).convert(ColorSpaces.LinearSrgb)
        val most = maxOf(seen.red, seen.green, seen.blue, 1e-3f)
        fun part(c: Float) = 1f + (c / most - 1f) * 0.45f
        floatArrayOf(part(seen.red), part(seen.green), part(seen.blue))
    }
}

/** Draws a living character over all of its place; [shot] is asked for each picture. Until the first one is there, a still one stands in. */
@Composable
internal fun AvatarScene(look: LivingLook, life: Life, modifier: Modifier = Modifier, shot: (Size) -> AvatarShot) {
    var alive by remember { mutableStateOf(false) }
    val worn by rememberUpdatedState(look)
    val asked by rememberUpdatedState(shot)
    val room by rememberUpdatedState(roomLight())
    Box(modifier) {
        if (!alive) StandIn(look, Modifier.fillMaxSize(), shot)
        AndroidView(
            factory = { context -> AvatarView(context).apply { onFirst = { if (!alive) post { alive = true } } } },
            modifier = Modifier.fillMaxSize(),
        ) { view -> life.viewer = { view.show(life, worn, asked(Size(view.width.toFloat(), view.height.toFloat())), room) } }
        DisposableEffect(life) { onDispose { life.viewer = null } }
    }
}

/** Its picture at rest, taken beforehand, in the same place as the living one. */
@Composable
internal fun StandIn(look: LivingLook, modifier: Modifier, shot: (Size) -> AvatarShot) {
    val picture = ImageBitmap.imageResource(look.character.standIn)
    Canvas(modifier) {
        val at = shot(size)
        val side = (STAND_IN_SPAN * at.unit).roundToInt()
        drawImage(
            picture,
            dstOffset = IntOffset((size.width / 2f - side / 2f).roundToInt(), (at.floor - STAND_IN_TOP * at.unit).roundToInt()),
            dstSize = IntSize(side, side),
            filterQuality = FilterQuality.Medium,
        )
    }
}

/** How much of the character's world its still pictures hold, from side to side, and how high above the floor they begin. */
private const val STAND_IN_SPAN = 2.9f
private const val STAND_IN_TOP = 2.62f

private val AvatarPreset.standIn: Int
    get() = when (this) {
        AvatarPreset.Orbi -> R.drawable.avatar_orbi
        AvatarPreset.Nox -> R.drawable.avatar_nox
        AvatarPreset.Volt -> R.drawable.avatar_volt
        AvatarPreset.Puf -> R.drawable.avatar_puf
        AvatarPreset.Miri -> R.drawable.avatar_miri
        AvatarPreset.Smoke -> R.drawable.avatar_smoke
        AvatarPreset.Kit -> R.drawable.avatar_kit
        AvatarPreset.Slate -> R.drawable.avatar_slate
        AvatarPreset.Sage -> R.drawable.avatar_sage
        AvatarPreset.Dusk -> R.drawable.avatar_dusk
        AvatarPreset.Bo -> R.drawable.avatar_bo
        AvatarPreset.Peat -> R.drawable.avatar_peat
        AvatarPreset.Pico -> R.drawable.avatar_pico
        AvatarPreset.Onyx -> R.drawable.avatar_onyx
        AvatarPreset.Tex -> R.drawable.avatar_tex
        AvatarPreset.Dusty -> R.drawable.avatar_dusty
        AvatarPreset.Fulg -> R.drawable.avatar_fulg
        AvatarPreset.Storm -> R.drawable.avatar_storm
        AvatarPreset.Dawn -> R.drawable.avatar_dawn
        AvatarPreset.Luno -> R.drawable.avatar_luno
    }
