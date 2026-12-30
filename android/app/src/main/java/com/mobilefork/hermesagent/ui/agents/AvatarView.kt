package com.mobilefork.hermesagent.ui.agents

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.data.AvatarBody
import com.mobilefork.hermesagent.data.AvatarPreset
import kotlin.math.ceil
import kotlin.math.roundToInt

/** What of a character a picture shows: how many pixels one unit of its body takes, and how far down the picture its floor is. */
internal data class AvatarShot(val unit: Float, val floor: Float) {
    fun toward(o: AvatarShot, part: Float) = AvatarShot(unit + (o.unit - unit) * part, floor + (o.floor - floor) * part)

    /** Sets the camera of [frame] for a picture [width] by [height]. */
    fun onto(frame: AvatarFrame, width: Float, height: Float) {
        frame.tall = height / unit
        frame.level = (floor - height / 2f) / unit
        frame.aspect = width / height
    }
}

/** From [top] down to [low], and [wide] to each side, in the measure the bodies are built in; the floor is at 0. */
private class Cut(val top: Float, val low: Float, val wide: Float)

private fun cuts(body: AvatarBody): List<Cut> = when (body) {
    // Head and shoulders; down to the belly with room for its hands; all of it, with room to raise its arms and leap.
    AvatarBody.Puf -> listOf(Cut(2.38f, 0.80f, 0.84f), Cut(2.34f, 0.36f, 1.06f), Cut(2.46f, -0.16f, 1.22f))
    AvatarBody.Volt -> listOf(Cut(2.30f, 0.92f, 0.80f), Cut(2.56f, 0.40f, 1.10f), Cut(2.70f, -0.12f, 1.30f))
}

/** Head and shoulders in a picture this large. */
internal fun headShot(body: AvatarBody, width: Float, height: Float): AvatarShot = shotOf(body, width, height, 0f, 0f, 0f)

/**
 * The camera: it goes from one cut to the next as the stage opens, 0 to 2. [headroom] and [footroom] are what is
 * written over the picture at its top and bottom.
 */
internal fun shotOf(body: AvatarBody, width: Float, height: Float, open: Float, headroom: Float, footroom: Float): AvatarShot {
    val cuts = cuts(body)
    fun of(index: Int): AvatarShot {
        val cut = cuts[index]
        val top = if (index == 0) 0f else headroom
        val room = (height - top - (if (index == 2) footroom else 0f)).coerceAtLeast(1f)
        val unit = minOf(room / (cut.top - cut.low), width / (2f * cut.wide))
        // Standing on the lower edge of its room, or cut by it; in the middle of what is left over on a tall screen.
        val spare = room - unit * (cut.top - cut.low)
        return AvatarShot(unit, top + spare * (if (index == 2) 0.55f else if (index == 1) 1f else 0.5f) + cut.top * unit)
    }
    val from = open.toInt().coerceIn(0, 1)
    return of(from).toward(of(from + 1), (open - from).coerceIn(0f, 1f))
}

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
    fun show(life: Life, look: LivingLook, shot: AvatarShot) {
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

/** Draws a living character over all of its place; [shot] is asked for each picture. Until the first one is there, a still one stands in. */
@Composable
internal fun AvatarScene(look: LivingLook, life: Life, modifier: Modifier = Modifier, shot: (Size) -> AvatarShot) {
    var alive by remember { mutableStateOf(false) }
    val worn by rememberUpdatedState(look)
    val asked by rememberUpdatedState(shot)
    Box(modifier) {
        if (!alive) StandIn(look, Modifier.fillMaxSize(), shot)
        AndroidView(
            factory = { context -> AvatarView(context).apply { onFirst = { if (!alive) post { alive = true } } } },
            modifier = Modifier.fillMaxSize(),
        ) { view -> life.viewer = { view.show(life, worn, asked(Size(view.width.toFloat(), view.height.toFloat()))) } }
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
    }
