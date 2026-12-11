// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 Lewewe (HyperRear, https://github.com/Lewewe/HyperRear)
package com.os4.rear

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import kotlin.math.max

/**
 * The rear music card: a backdrop (the artwork blurred, saturated and dimmed,
 * crossfaded on a new track) under [RearPlayer], which draws right of the camera island.
 */
class RearCardView(
    context: Context,
    /** Tells the panel this touch is the card's, so a double tap on a control does not sleep the screen. */
    private val interceptDoubleClick: () -> Unit = {},
    /** Read each time the card is shown: HyperRear's volume ring setting. */
    private val volumeRing: () -> Boolean = { true },
    /** Read each time the card is shown: HyperRear's progress ring setting. */
    private val progressRing: () -> Boolean = { true },
    /** Read each time the card is shown: HyperRear's rest delay in seconds, 0 for never. */
    private val restSeconds: () -> Int = { RearSettings.REST_DEFAULT },
    /** Read each frame: HyperRear's pure black rest setting. */
    private val restOled: () -> Boolean = { false },
    /** Read each frame: the lyrics' size in % of its default. */
    private val lyricsSize: () -> Int = { RearSettings.LYRICS_SIZE_DEFAULT },
) : android.widget.FrameLayout(context) {
    private val dens = resources.displayMetrics.density
    private val player = RearPlayer(context, dens) { invalidate() }
    private val onMedia: () -> Unit = { player.sync(); backdrop(); invalidate() }
    private val volume = VolumeRing(this)
    private val progress = LensRing(dens)
    private val notification = NotificationPill(this)

    init {
        setWillNotDraw(false)
        addView(notification.back, LayoutParams(0, 0))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        val h = height.toFloat()
        notification.setFrame(width.toFloat(), h, cameraLeft() + h * RearPlayer.MARGIN, width - h * RearPlayer.MARGIN)
    }

    /** The pill's icon and text go over its backdrop, the one child view. */
    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        notification.drawContent(c)
    }

    private val visible = android.graphics.Rect()

    /** On the rear screen now: shown, not faded out with its panel, and not paged away. */
    fun onScreen(): Boolean {
        if (!isAttachedToWindow || !isShown || !getGlobalVisibleRect(visible) || visible.isEmpty) return false
        var v: View? = this
        var alpha = 1f
        while (v != null) { alpha *= v.alpha; v = v.parent as? View }
        return alpha > 0.01f
    }

    /** A new notification as a pill on this card; false when the card is not on screen to show it. */
    fun showNotification(title: String, text: String, icon: android.graphics.Bitmap?): Boolean {
        if (!isAttachedToWindow || !isShown) return false
        wake()
        notification.show(title, text, icon)
        return true
    }
    private val onHmc: () -> Unit = { backdrop(); invalidate() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        shownCard = java.lang.ref.WeakReference(this)
        RearMedia.addListener(onMedia)
        if (volumeRing()) volume.attach()
        player.progressRing = progressRing()
        restAfterMs = restSeconds().let { if (it <= 0) Long.MAX_VALUE else it * 1000L }
        wake()
        HmcBackdrop.addListener(onHmc)
        Spectrum.start(context)
        post { takeClock() }
        player.snap()
        backdrop()
    }

    override fun onDetachedFromWindow() {
        notification.detach()
        if (shownCard.get() === this) shownCard.clear()
        RearMedia.removeListener(onMedia)
        volume.detach()
        HmcBackdrop.removeListener(onHmc)
        Spectrum.stop()
        giveClockBack()
        removeCallbacks(tick)
        removeCallbacks(beat)
        beatPending = false
        if (resting) rest(false)
        super.onDetachedFromWindow()
    }

    // ------------------------------------------------------------------ rest

    /**
     * This long without a touch, the card asks for the rear panel's slowest refresh and redraws
     * only on that beat, as HyperImmersive's StandBy does; a touch or a notification brings the
     * full rate back. The rear launcher turns the screen off by itself, so there is no dimming.
     */
    private var restAfterMs = Long.MAX_VALUE
    private var awakeUntil = 0L
    private var resting = false
    private var beatPending = false
    private val beat = Runnable { beatPending = false; super@RearCardView.invalidate() }

    /** The slowest of the panel's rates (24 Hz on the 17 Pro's rear screen; its one mode is 120). */
    private val restRate: Float by lazy {
        runCatching {
            val mode = display!!.mode
            (mode.alternativeRefreshRates.toList() + mode.refreshRate).filter { it >= 1f }.min()
        }.getOrDefault(30f)
    }

    /** The dim a touch found, and when: it lifts from there instead of all at once. */
    private var shownDim = 0f
    private var liftFrom = 0f
    private var liftAt = 0L

    private fun wake() {
        liftFrom = shownDim
        liftAt = android.os.SystemClock.uptimeMillis()
        awakeUntil = android.os.SystemClock.uptimeMillis().let { if (restAfterMs == Long.MAX_VALUE) Long.MAX_VALUE else it + restAfterMs }
        if (resting) rest(false)
        invalidate()
    }

    private fun rest(on: Boolean) {
        resting = on
        val rate = if (on) restRate else View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
        requestedFrameRate = rate
        notification.back.requestedFrameRate = rate
        // The view's vote alone did not reach SurfaceFlinger on the rear screen: the window asks too.
        activityWindow()?.let { win ->
            win.attributes = win.attributes.apply { preferredRefreshRate = if (on) restRate else 0f }
        }
    }

    private fun activityWindow(): android.view.Window? {
        var c: Context? = context
        while (c != null && c !is android.app.Activity) c = (c as? android.content.ContextWrapper)?.baseContext
        return (c as? android.app.Activity)?.window
    }

    /**
     * While resting, every redraw asked for waits for the next beat, a second away: the lyrics and
     * visualizer stop moving, and only the clock, the bar and the current line still update.
     */
    override fun invalidate() {
        if (!resting) return super.invalidate()
        if (beatPending) return
        beatPending = true
        postDelayed(beat, REST_BEAT_MS)
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) wake()
        return super.dispatchTouchEvent(e)
    }

    // ------------------------------------------------------------------ backdrop

    private val ownLook = RenderEffect.createColorFilterEffect(
        ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.35f) }),
        RenderEffect.createBlurEffect(BLUR_DP * dens, BLUR_DP * dens, Shader.TileMode.CLAMP))
    /** HMC-E's backdrop is already a blur of colour: only softened. */
    private val hmcLook = RenderEffect.createBlurEffect(6f * dens, 6f * dens, Shader.TileMode.CLAMP)
    private var fromHmc = false
    private val node = RenderNode("backdrop").apply { setRenderEffect(ownLook) }
    private val artPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val m = Matrix()
    private var current: Bitmap? = null
    private var outgoing: Bitmap? = null
    private var currentKey = ""
    private var mix = 1f
    private var fade: ValueAnimator? = null

    /**
     * HMC-E's lock screen backdrop when it has sent one, the cover blurred here otherwise. Same
     * song, the picture is swapped in place; a new one comes in over the old (no dip).
     */
    private fun backdrop() {
        val hmc = HmcBackdrop.bitmap
        val useHmc = hmc != null
        if (useHmc != fromHmc) {
            fromHmc = useHmc
            node.setRenderEffect(if (useHmc) hmcLook else ownLook)
            currentKey = ""
        }
        val next = (if (useHmc) hmc else RearMedia.art) ?: return
        val key = if (useHmc) HmcBackdrop.key else RearMedia.key
        if (current != null && key == currentKey) { current = next; return }
        currentKey = key
        outgoing = current
        current = next
        if (outgoing == null) { mix = 1f; return }
        fade?.cancel()
        mix = 0f
        // HMC-E's track fade (WallpaperProbe sTrackFadeMs, cubic ease-out): turns with the cover.
        fade = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = RearPlayer.TRACK_FADE_MS
            interpolator = android.view.animation.DecelerateInterpolator(1.5f)
            addUpdateListener { mix = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { if (fade === a) { outgoing = null; invalidate() } }
            })
            start()
        }
    }

    private fun drawArt(c: Canvas, b: Bitmap, alpha: Float, w: Float, h: Float) {
        if (alpha <= 0f) return
        val s = max(w / b.width, h / b.height)
        m.reset()
        m.postScale(s, s)
        m.postTranslate((w - b.width * s) / 2f, (h - b.height * s) / 2f)
        artPaint.alpha = (255 * alpha).toInt()
        c.drawBitmap(b, m, artPaint)
    }

    // ------------------------------------------------------------------ the panel's clock

    /**
     * The rear panel's own clock is a pill at the top right (SmartAssistantPanel's `time_parent`,
     * a MIUI blur backdrop with the `time` TimeView in it). While this card is up it is clipped
     * away and the time is drawn at the top of the player's right column instead, without the pill, in its size and face. shortcut: the clock is the panel's, so it stays hidden if another card shows while
     * this one is still attached; give it back per page if that turns out to happen.
     */
    private var clockBox: View? = null
    private var clockClip: android.graphics.Rect? = null
    private val minute = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, 60_000L - System.currentTimeMillis() % 60_000L)
        }
    }

    private fun takeClock() {
        if (!isAttachedToWindow || clockBox != null) return
        fun find(name: String): View? {
            val id = resources.getIdentifier(name, "id", context.packageName)
            return if (id != 0) rootView.findViewById(id) else null
        }
        val box = find("time_parent") ?: return
        (find("time") as? android.widget.TextView)?.let { player.clockLook(it.paint) }
        clockBox = box
        clockClip = box.clipBounds
        box.clipBounds = android.graphics.Rect()
        minute.run()
    }

    /** The pill's fade, so the time in the player's column comes and goes as the panel's would. */
    private fun clockAlpha(): Float {
        val box = clockBox ?: return 0f
        return box.alpha * ((box.parent as? View)?.alpha ?: 1f)
    }

    private fun giveClockBack() {
        removeCallbacks(minute)
        val box = clockBox ?: return
        box.clipBounds = clockClip
        clockBox = null
        clockClip = null
    }

    // ------------------------------------------------------------------ draw

    /** The camera island's width on the left: the display's cutout, or q200's 296 of 904. */
    private fun cameraLeft(): Float {
        val inset = rootWindowInsets?.displayCutout?.safeInsetLeft ?: 0
        return if (inset > 0) inset.toFloat() else width * 296f / 904f
    }

    private val tick = Runnable { invalidate() }

    override fun onDraw(c: Canvas) {
        // As HyperImmersive's StandBy: past the delay the backdrop fades down, then the card rests.
        val now = android.os.SystemClock.uptimeMillis()
        val down = if (awakeUntil == Long.MAX_VALUE) 0f
            else ((now - awakeUntil) / REST_FADE_MS.toFloat()).coerceIn(0f, 1f)
        if (!resting && down >= 1f) rest(true)
        val lift = liftFrom * (1f - ((now - liftAt) / LIFT_MS.toFloat()).coerceIn(0f, 1f))
        val dimT = maxOf(down, lift)
        shownDim = dimT
        val w = width.toFloat()
        val h = height.toFloat()
        c.drawColor(Color.BLACK)
        val cur = current
        if (cur != null && c.isHardwareAccelerated) {
            node.setPosition(0, 0, width, height)
            val rc = node.beginRecording()
            try {
                outgoing?.let { drawArt(rc, it, 1f, w, h) }
                drawArt(rc, cur, mix, w, h)
            } finally { node.endRecording() }
            c.drawRenderNode(node)
            c.drawColor(Color.argb(DIM_ALPHA, 0, 0, 0))
        }
        if (dimT > 0f) c.drawColor(Color.argb((255 * (if (restOled()) 1f else REST_DIM) * dimT).toInt(), 0, 0, 0))
        if (dimT > 0f && (dimT < 1f || lift > 0f)) invalidate()
        val left = cameraLeft()
        c.save()
        c.translate(left, 0f)
        player.clockAlpha = clockAlpha()
        // Every frame: the remote prefs are in memory, so a change on HMC-E's slider shows live.
        player.lyricsSize = lyricsSize() / 100f
        player.idle = resting
        player.draw(c, w - left, h, w)
        c.restore()
        volume.draw(c, w, h)
        // true = the lower lens (the progress ring sits round the bottom camera).
        progress.draw(c, w, h, true, player.ringShown, player.progressNow())
        // The bar and its times move on their own while playing.
        removeCallbacks(tick)
        if (RearMedia.running) postDelayed(tick, TICK_MS)
    }

    // ------------------------------------------------------------------ touch

    private var down = -1
    private var scrubbing = false

    /** Only the bar and buttons take a touch; anywhere else is left to the panel's own gestures. */
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x - cameraLeft()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (notification.bounds.contains(e.x, e.y)) {
                    notification.dismiss(); interceptDoubleClick(); down = -1; scrubbing = false; return true
                }
                down = player.buttonAt(x, e.y)
                if (down >= 0) { player.press(down); interceptDoubleClick(); parent?.requestDisallowInterceptTouchEvent(true); return true }
                scrubbing = player.scrubStart(x, e.y)
                if (scrubbing) { interceptDoubleClick(); parent?.requestDisallowInterceptTouchEvent(true) }
                return scrubbing
            }
            MotionEvent.ACTION_MOVE -> if (scrubbing) player.scrubMove(x)
                else if (down >= 0 && player.buttonAt(x, e.y) != down) { player.release(down, false); down = -1 }
            MotionEvent.ACTION_UP -> {
                if (scrubbing) player.scrubEnd(true) else if (down >= 0) player.release(down, true)
                scrubbing = false; down = -1
            }
            MotionEvent.ACTION_CANCEL -> {
                if (scrubbing) player.scrubEnd(false) else if (down >= 0) player.release(down, false)
                scrubbing = false; down = -1
            }
        }
        return true
    }

    companion object {
        /** The card on the rear screen now, for the notification hook. */
        @Volatile var shownCard = java.lang.ref.WeakReference<RearCardView>(null)
        private const val BLUR_DP = 60f
        private const val DIM_ALPHA = 90
        private const val TICK_MS = 250L
        private const val REST_BEAT_MS = 1000L
        /** HyperImmersive's burn-in dimming: the backdrop down by this, over this long. */
        private const val REST_DIM = 0.8f
        private const val REST_FADE_MS = 1_200L
        /** A touch lifts the dim over this, so the backdrop does not flash up. */
        private const val LIFT_MS = 450L
    }
}
