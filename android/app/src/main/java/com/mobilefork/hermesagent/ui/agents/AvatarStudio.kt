package com.mobilefork.hermesagent.ui.agents

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import android.util.LruCache
import com.mobilefork.hermesagent.data.AvatarPreset
import com.mobilefork.hermesagent.voice.VoiceMood
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Where the characters are drawn: one thread with one graphics context for all that are on screen, so they share
 * their bodies, fur and shaders. It watches how long a picture takes this phone and draws finer or lighter for it.
 * On a phone that cannot do this at all, [broken], a still picture stands in.
 */
internal object AvatarStudio {
    private const val TAG = "AvatarStudio"

    /** How fine the picture is: pixels to one unit of the body at most, and layers of fur. */
    private class Detail(val dense: Float, val layers: Int)

    private val details = listOf(Detail(200f, 16), Detail(280f, 22), Detail(380f, 30), Detail(520f, 40))

    @Volatile private var fine = 2
    @Volatile var broken = false
        private set

    private val hand: Handler by lazy { Handler(HandlerThread("avatars", Process.THREAD_PRIORITY_DISPLAY).apply { start() }.looper) }

    // Only touched on the studio's own thread.
    private var display: EGLDisplay? = null
    private var context: EGLContext? = null
    private var config: EGLConfig? = null
    private var desk: EGLSurface? = null
    private var renderer: AvatarRenderer? = null

    /** Only where the surfaces themselves cannot smooth their edges. */
    private var smoother: SmoothSheet? = null
    private var pace = 0f
    private var paced = 0
    private var lowered = false

    /** How large a picture of a view may be drawn when one unit of the body takes [dense] of its pixels: 1 is every pixel. */
    fun share(dense: Float): Float = (details[fine].dense / dense.coerceAtLeast(1f)).coerceAtMost(1f)

    /** A place on screen a character is drawn in. Made and used on the main thread; the drawing is not. */
    class Stage(private val app: Context, private val texture: SurfaceTexture) {
        private val frame = AvatarFrame()
        private val busy = AtomicBoolean(false)
        private var width = 0
        private var height = 0
        private var closed = false
        private var surface: EGLSurface? = null

        /** Draws one picture, [wide] by [high]; [fill] describes it. False when the last one is not done yet. */
        fun show(wide: Int, high: Int, fill: (AvatarFrame) -> Unit): Boolean {
            if (closed || broken || !busy.compareAndSet(false, true)) return false
            fill(frame)
            hand.post {
                runCatching { if (ready(app)) draw(wide, high) }.onFailure(::giveUp)
                busy.set(false)
            }
            return true
        }

        private fun draw(wide: Int, high: Int) {
            if (surface == null || wide != width || high != height) {
                leave()
                texture.setDefaultBufferSize(wide, high)
                surface = EGL14.eglCreateWindowSurface(display, config, texture, intArrayOf(EGL14.EGL_NONE), 0)?.takeIf { it != EGL14.EGL_NO_SURFACE } ?: return
                width = wide
                height = high
            }
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return leave()
            val began = System.nanoTime()
            paint(frame, wide, high, details[fine].layers)
            if (!EGL14.eglSwapBuffers(display, surface)) {
                if (EGL14.eglGetError() == EGL14.EGL_CONTEXT_LOST) forget()
                return leave()
            }
            // Waiting for the chip to finish keeps pictures from queueing up, and tells how long one really takes.
            val done = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
            GLES30.glClientWaitSync(done, GLES30.GL_SYNC_FLUSH_COMMANDS_BIT, 100_000_000L)
            GLES30.glDeleteSync(done)
            keepPace((System.nanoTime() - began) / 1_000_000f)
        }

        private fun leave() {
            if (surface == null) return
            EGL14.eglMakeCurrent(display, desk, desk, context)
            EGL14.eglDestroySurface(display, surface)
            surface = null
        }

        /** Its window is gone; the texture is let go of once nothing is drawn on it any more. */
        fun close() {
            closed = true
            hand.post {
                leave()
                texture.release()
            }
        }
    }

    /** One picture on the surface in use. */
    private fun paint(frame: AvatarFrame, wide: Int, high: Int, layers: Int) {
        smoother?.open(wide, high)
        renderer?.draw(frame, wide, high, layers)
        smoother?.copy(wide, high)
    }

    /** Pictures of characters at rest, for lists. Kept, because lists come and go. */
    private data class Portrait(val character: AvatarPreset, val color: Int)
    private val portraits = LruCache<Portrait, Bitmap>(12)

    fun kept(look: LivingLook): Bitmap? = portraits[Portrait(look.character, look.color.hashCode())]

    /** Draws a character at rest, head and shoulders, [size] pixels to a side; null where that is not possible. */
    suspend fun portrait(app: Context, look: LivingLook, size: Int): Bitmap? = kept(look) ?: suspendCancellableCoroutine { wait ->
        if (broken) return@suspendCancellableCoroutine wait.resume(null)
        hand.post {
            val frame = AvatarFrame()
            look.describe(frame)
            val motion = AvatarMotion(AvatarMesh.buildOf(app, look.character.body))
            repeat(60) { motion.step(1f / 60f, AgentPresence.Idle, mouth = null, mood = VoiceMood.Calm, still = true) }
            frame.pose(motion)
            headShot(look.character.body, size.toFloat(), size.toFloat()).onto(frame, size.toFloat(), size.toFloat())
            val drawn = runCatching { if (ready(app)) print(frame, size) else null }.onFailure(::giveUp).getOrNull()
            drawn?.let { portraits.put(Portrait(look.character, look.color.hashCode()), it) }
            wait.resume(drawn)
        }
    }

    private fun print(frame: AvatarFrame, size: Int): Bitmap? {
        val sheet = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, size, EGL14.EGL_HEIGHT, size, EGL14.EGL_NONE), 0)
        if (sheet == EGL14.EGL_NO_SURFACE) return null
        try {
            if (!EGL14.eglMakeCurrent(display, sheet, sheet, context)) return null
            paint(frame, size, size, details.last().layers)
            val row = size * 4
            val pixels = ByteBuffer.allocateDirect(row * size).order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, size, size, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
            // The chip counts its rows from below.
            val upright = ByteArray(row * size)
            for (y in 0 until size) {
                pixels.position((size - 1 - y) * row)
                pixels.get(upright, y * row, row)
            }
            return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
                copyPixelsFromBuffer(ByteBuffer.wrap(upright))
                setHasMipMap(true)
            }
        } finally {
            EGL14.eglMakeCurrent(display, desk, desk, context)
            EGL14.eglDestroySurface(display, sheet)
        }
    }

    /** Lighter when pictures come too late for a smooth movement; finer once, when there is plenty of time to spare. */
    private fun keepPace(took: Float) {
        pace = if (paced == 0) took else pace + (took - pace) * 0.06f
        paced++
        if (paced > 45 && pace > 14.5f && fine > 0) {
            fine--
            lowered = true
            paced = 0
        } else if (paced > 240 && pace < 5f && fine < details.lastIndex && !lowered) {
            fine++
            paced = 0
        }
    }

    private fun ready(app: Context): Boolean {
        if (renderer != null) return true
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "No display for avatars" }
        val smooth = configOf(smooth = true)
        config = smooth ?: configOf(smooth = false) ?: error("No surface for avatars")
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "No OpenGL ES 3 for avatars" }
        desk = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, desk, desk, context)) { "No context for avatars" }
        smoother = if (smooth == null) SmoothSheet() else null
        renderer = AvatarRenderer(app)
        return true
    }

    private fun configOf(smooth: Boolean): EGLConfig? {
        val wanted = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, 0x40, // OpenGL ES 3
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 16,
            EGL14.EGL_SAMPLE_BUFFERS, if (smooth) 1 else 0, EGL14.EGL_SAMPLES, if (smooth) 4 else 0,
            EGL14.EGL_NONE,
        )
        val found = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        return if (EGL14.eglChooseConfig(display, wanted, 0, found, 0, 1, count, 0) && count[0] > 0) found[0] else null
    }

    /** The chip dropped everything, as it may when the phone sleeps: the next picture starts afresh. */
    private fun forget() {
        renderer = null
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroyContext(display, context)
        context = null
    }

    private fun giveUp(why: Throwable) {
        Log.w(TAG, "Characters stay still on this phone", why)
        broken = true
    }
}

/** A sheet to draw on with four samples to a pixel, copied to the surface in use when the picture is done. */
private class SmoothSheet {
    private val sheet = IntArray(1).also { GLES30.glGenFramebuffers(1, it, 0) }
    private val stores = IntArray(2).also { GLES30.glGenRenderbuffers(2, it, 0) }
    private var width = 0
    private var height = 0

    fun open(wide: Int, high: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sheet[0])
        if (wide <= width && high <= height) return
        // It only grows, so characters of several sizes share it.
        width = maxOf(width, wide)
        height = maxOf(height, high)
        for ((store, format, part) in listOf(
            Triple(stores[0], GLES30.GL_RGBA8, GLES30.GL_COLOR_ATTACHMENT0),
            Triple(stores[1], GLES30.GL_DEPTH_COMPONENT24, GLES30.GL_DEPTH_ATTACHMENT),
        )) {
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, store)
            GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, 4, format, width, height)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, part, GLES30.GL_RENDERBUFFER, store)
        }
    }

    fun copy(wide: Int, high: Int) {
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, 0)
        GLES30.glBlitFramebuffer(0, 0, wide, high, 0, 0, wide, high, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }
}
