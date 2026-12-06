package com.os4.rear

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.media.AudioManager
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.roundToInt

/**
 * The music volume as a ring round the top camera, shown on a volume change: it comes out of the
 * lens (growing from under its edge, fading in and sharpening from a blur), then goes back in.
 */
class VolumeRing(private val view: View) {
    private val audio = view.context.getSystemService(AudioManager::class.java)
    private val ring = LensRing(view.resources.displayMetrics.density)

    private var shown = 0f      // 0 hidden in the lens .. 1 out
    private var target = 0f
    private var frac = Float.NaN
    private var reveal: ValueAnimator? = null
    private var slide: ValueAnimator? = null

    private val hide = Runnable { animateShown(0f, HIDE_MS) }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.getIntExtra(EXTRA_STREAM, -1) == AudioManager.STREAM_MUSIC) changed()
        }
    }

    fun attach() {
        view.context.registerReceiver(receiver, IntentFilter(VOLUME_CHANGED), Context.RECEIVER_EXPORTED)
    }

    fun detach() {
        runCatching { view.context.unregisterReceiver(receiver) }
        view.removeCallbacks(hide)
        reveal?.cancel(); slide?.cancel()
        shown = 0f; target = 0f
    }

    private fun current(): Float {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return if (max <= 0) 0f else audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    private fun changed() {
        val to = current()
        if (frac.isNaN() || shown == 0f) frac = to
        else {
            slide?.cancel()
            slide = ValueAnimator.ofFloat(frac, to).apply {
                duration = SLIDE_MS
                interpolator = DecelerateInterpolator(1.5f)
                addUpdateListener { frac = it.animatedValue as Float; view.invalidate() }
                start()
            }
        }
        if (target != 1f) animateShown(1f, SHOW_MS)
        view.removeCallbacks(hide)
        view.postDelayed(hide, HOLD_MS)
    }

    private fun animateShown(to: Float, ms: Long) {
        target = to
        reveal?.cancel()
        reveal = ValueAnimator.ofFloat(shown, to).apply {
            duration = ms
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener { shown = it.animatedValue as Float; view.invalidate() }
            start()
        }
    }

    /** [w] x [h] is the whole rear screen. */
    fun draw(c: Canvas, w: Float, h: Float) {
        // false = the top lens (the volume ring sits round the top camera).
        if (!frac.isNaN()) ring.draw(c, w, h, false, shown, frac)
    }

    companion object {
        private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        private const val EXTRA_STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        private const val SHOW_MS = 320L
        private const val HIDE_MS = 420L
        private const val HOLD_MS = 1600L
        private const val SLIDE_MS = 180L
    }
}

/**
 * A level as a ring round one of the rear cameras: [shown] brings it out of the lens (growing
 * from under its edge, fading in and sharpening from a blur) and back in.
 */
class LensRing(private val dens: Float) {
    private val node = RenderNode("lensRing")
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(70, 255, 255, 255) }
    private val level = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = Color.WHITE }
    /** Reused blur effect: a fresh one per frame is an allocation per frame. */
    private var blurStep = -2f
    private var blurEffect: RenderEffect? = null

    /** [w] x [h] is the whole rear screen; [bottom] picks the lower lens. */
    fun draw(c: Canvas, w: Float, h: Float, bottom: Boolean, shown: Float, frac: Float) {
        if (shown <= 0f || !c.isHardwareAccelerated) return
        val cx = lensX()
        // The lower lens is the top one mirrored about the middle (the Pro Max's 447 = 596 - 149).
        val cy = if (bottom) bottomY(h) else topY()
        val lens = lensR()
        val stroke = STROKE_DP * dens
        // Out of the lens: from under its edge to a gap beside it.
        val r = lens - stroke + (GAP_DP * dens + stroke * 1.5f) * shown
        track.strokeWidth = stroke
        level.strokeWidth = stroke
        val blur = BLUR_DP * dens * (1f - shown)
        node.setPosition(0, 0, w.toInt(), h.toInt())
        // 每帧都 new 一个 RenderEffect 是白白的分配：动画里 blur 只在 0..10dp 之间缓慢变化，
        // 按 0.25dp 的台阶复用一个就够，肉眼看不出来。
        val step = if (blur <= 0.5f) -1f else (blur * 4f).roundToInt() / 4f
        if (step != blurStep) {
            blurStep = step
            blurEffect = if (step < 0f) null
            else RenderEffect.createBlurEffect(step, step, Shader.TileMode.DECAL)
            node.setRenderEffect(blurEffect)
        }
        node.alpha = shown
        val rc = node.beginRecording()
        try {
            rc.drawCircle(cx, cy, r, track)
            if (frac > 0f) rc.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * frac, false, level)
        } finally { node.endRecording() }
        c.drawRenderNode(node)
    }

    companion object {
        // The lenses are the same hardware on every model, so their position is absolute pixels
        // and not a share of the screen. Each model gets its own baseline; debug.hyperrear.lens_*
        // still overrides them live.
        // 17 Pro (904 x 572): measured off the rear wallpaper picker's preview.
        // 17 Pro Max (976 x 596): MiBackscreen's calibrated profile, found by zzzsw7's fork.
        // 18 Pro (912 x 596): measured off its wallpaper picker's preview, the card 958 x 626 there
        // (scale 0.952): lens edges x 111-360, top lens y 410-659, lower lens y 725-975.
        private val LENS = when (android.os.Build.DEVICE) {
            "popsicle" -> floatArrayOf(148f, 149f, 140.5f)
            "hongkong" -> floatArrayOf(147.1f, 147.1f, 118.5f)
            else -> floatArrayOf(147.8f, 146.5f, 128.7f)
        }
        private val X_PX = LENS[0]
        private val TOP_PX = LENS[1]
        private val R_PX = LENS[2]
        // 下方镜头 = 上方镜头关于屏幕中线镜像（596-149=447，572-146.5=425.5）。
        // 屏幕高度由 draw() 传进来；debug.hyperrear.lens_y2 仍可覆盖成绝对像素。
        private const val BOTTOM_MIRRORED = -1f
        const val BLUR_DP = 10f
        private const val STROKE_DP = 3f
        private const val GAP_DP = 0f

        private var readAt = 0L
        private var x = X_PX
        private var top = TOP_PX
        private var bottomYOverride = BOTTOM_MIRRORED
        private var radius = R_PX

        /** Live tuning, so a panel that sits differently can be dialled in without a rebuild. */
        private fun refresh() {
            val now = android.os.SystemClock.uptimeMillis()
            if (now - readAt < 1000L) return
            readAt = now
            x = prop("debug.hyperrear.lens_x", X_PX)
            top = prop("debug.hyperrear.lens_y1", TOP_PX)
            bottomYOverride = prop("debug.hyperrear.lens_y2", BOTTOM_MIRRORED)
            radius = prop("debug.hyperrear.lens_r", R_PX)
        }

        private fun prop(name: String, fallback: Float): Float = runCatching {
            val props = Class.forName("android.os.SystemProperties")
            val raw = props.getMethod("get", String::class.java, String::class.java)
                .invoke(null, name, "") as? String
            raw?.toFloatOrNull() ?: fallback
        }.getOrDefault(fallback)

        fun lensX(): Float = run { refresh(); x }
        fun topY(): Float = run { refresh(); top }
        fun bottomY(screenH: Float): Float = run { refresh(); if (bottomYOverride > 0f) bottomYOverride else screenH - top }
        fun lensR(): Float = run { refresh(); radius }
    }
}
