// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 Lewewe (HyperRear, https://github.com/Lewewe/HyperRear)
package com.os4.rear

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator

/**
 * A new notification while the card is up, in place of the rear launcher's full-screen panel: a
 * pill that grows leftwards out of the card's top right corner with a light bounce (fading in and
 * sharpening from a blur, as the camera rings do), holds, then shrinks back into the corner.
 *
 * Its backdrop is [back], a child view of the card wearing the panel clock pill's MIUI blur
 * (SmartAssistantPanel's `time_parent`); the icon and text are drawn over it by [drawContent].
 */
class NotificationPill(private val host: View) {
    private val dens = host.resources.displayMetrics.density
    private val node = RenderNode("notification")
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; typeface = Typeface.create(Typeface.DEFAULT, 600, false)
    }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(170, 255, 255, 255) }

    val back = View(host.context).apply {
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, v.height / 2f)
        }
        clipToOutline = true
        visibility = View.INVISIBLE
        if (!clockPillLook(this)) setBackgroundColor(Color.argb(150, 18, 18, 18))
    }

    private var title = ""
    private var text = ""
    private var icon: Bitmap? = null
    /** 0 in the corner .. 1 open; the enter runs it linearly and [open] / [shown] ease it. */
    private var t = 0f
    private var entering = true
    private var anim: ValueAnimator? = null
    private val hide = Runnable { animate(false) }
    private val bounce = OvershootInterpolator(BOUNCE)
    private val ease = DecelerateInterpolator(1.5f)
    private val open get() = if (entering) bounce.getInterpolation(t) else 1f - ease.getInterpolation(1f - t)
    private val shown get() = if (entering) ease.getInterpolation((t * 1.4f).coerceAtMost(1f)) else open

    private var screenW = 0f
    private var screenH = 0f
    private var left = 0f
    private var right = 0f
    /** Where it is drawn, for a tap to dismiss it. */
    val bounds = RectF()

    fun show(title: String, text: String, icon: Bitmap?) {
        this.title = title
        this.text = text
        this.icon = icon
        host.removeCallbacks(hide)
        if (!entering || t < 1f) animate(true) else place()
        host.postDelayed(hide, HOLD_MS)
    }

    fun dismiss() {
        host.removeCallbacks(hide)
        if (t > 0f) animate(false)
    }

    fun detach() {
        host.removeCallbacks(hide)
        anim?.cancel()
        t = 0f
        place()
    }

    private fun animate(enter: Boolean) {
        // A bounce only from where it stands: an exit cut short opens again without one.
        if (enter && !entering) t = ease.getInterpolation(t)
        entering = enter
        anim?.cancel()
        anim = ValueAnimator.ofFloat(t, if (enter) 1f else 0f).apply {
            duration = ((if (enter) 1f - t else t) * (if (enter) IN_MS else OUT_MS)).toLong()
            interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedValue as Float; place() }
            start()
        }
    }

    /** [w] x [h] is the whole rear screen; [left] and [right] the player's edges on it. */
    fun setFrame(w: Float, h: Float, left: Float, right: Float) {
        screenW = w; screenH = h; this.left = left; this.right = right
        place()
    }

    private fun place() {
        val s = shown
        if (s <= 0f || screenH <= 0f) {
            bounds.setEmpty()
            back.visibility = View.INVISIBLE
            host.invalidate()
            return
        }
        val ph = screenH * HEIGHT
        val top = screenH * TOP
        val gap = ph * 0.22f
        titlePaint.textSize = screenH * 0.042f
        textPaint.textSize = screenH * 0.042f
        // Its full width: the icon and the line of text, no wider than the player.
        val want = titlePaint.measureText(title) + (if (text.isEmpty()) 0f else gap + textPaint.measureText(text))
        val full = ph + gap + minOf(want, right - left - ph - gap)
        val pw = (ph + (full - ph) * open).coerceAtLeast(ph * s)
        bounds.set(right - pw, top, right, top + ph)
        back.layout(bounds.left.toInt(), bounds.top.toInt(), bounds.right.toInt(), bounds.bottom.toInt())
        back.invalidateOutline()
        back.alpha = s
        val blur = LensRing.BLUR_DP * dens * (1f - s)
        back.setRenderEffect(if (blur > 0.5f) RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.DECAL) else null)
        back.visibility = View.VISIBLE
        host.invalidate()
    }

    /** The icon and the text, over [back]. */
    fun drawContent(c: Canvas) {
        val s = shown
        if (s <= 0f || bounds.isEmpty || !c.isHardwareAccelerated) return
        val ph = bounds.height()
        val top = bounds.top
        val pad = ph * 0.18f
        val iconD = ph - 2f * pad
        val gap = ph * 0.22f
        val blur = LensRing.BLUR_DP * dens * (1f - s)
        node.setPosition(0, 0, screenW.toInt(), screenH.toInt())
        node.setRenderEffect(if (blur > 0.5f) RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.DECAL) else null)
        node.alpha = s
        val rc = node.beginRecording()
        try {
            rc.save()
            rc.clipRect(bounds)
            val ix = bounds.left + pad
            icon?.let { drawIcon(rc, it, ix, top + pad, iconD) }
            // The text comes in as the pill opens, left-aligned after the icon.
            val tx = ix + iconD + gap
            val room = bounds.right - pad - tx
            if (room > 0f) {
                val base = top + ph / 2f - (titlePaint.descent() + titlePaint.ascent()) / 2f
                val a = ((open.coerceAtMost(1f) - 0.4f) / 0.6f).coerceIn(0f, 1f)
                titlePaint.alpha = (255 * a).toInt()
                textPaint.alpha = (170 * a).toInt()
                val tt = TextUtils.ellipsize(title, titlePaint, room, TextUtils.TruncateAt.END).toString()
                rc.drawText(tt, tx, base, titlePaint)
                val after = titlePaint.measureText(tt) + gap
                if (text.isNotEmpty() && room - after > ph) rc.drawText(
                    TextUtils.ellipsize(text, textPaint, room - after, TextUtils.TruncateAt.END).toString(),
                    tx + after, base, textPaint)
            }
            rc.restore()
        } finally { node.endRecording() }
        c.drawRenderNode(node)
    }

    private fun drawIcon(c: Canvas, b: Bitmap, x: Float, y: Float, d: Float) {
        val s = d / minOf(b.width, b.height)
        iconPaint.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setScale(s, s)
                postTranslate(x - (b.width * s - d) / 2f, y - (b.height * s - d) / 2f)
            })
        }
        c.drawCircle(x + d / 2f, y + d / 2f, d / 2f, iconPaint)
        iconPaint.shader = null
    }

    companion object {
        /** Its top and height, of the screen's height: in the strip above the cover. */
        private const val TOP = 0.05f
        private const val HEIGHT = 0.12f
        private const val IN_MS = 620L
        private const val OUT_MS = 420L
        private const val HOLD_MS = 4_000L
        private const val BOUNCE = 0.7f

        /**
         * The panel clock pill's blur, as SmartAssistantPanel gives `time_parent` (G3.d's MIUI
         * view blur helpers and its resources). The helper's names per subscreencenter build:
         * 17 Pro G3.d with G, 17 Pro Max K3.d with F. A plain dark pill stands in otherwise.
         */
        fun clockPillLook(v: View): Boolean = runCatching {
            val int = Int::class.javaPrimitiveType
            val cl = v.context.classLoader
            // Every method is looked up before any is called, so a wrong class does nothing.
            val (mode, rounded, colors, radius) = listOf("G3.d" to "G", "K3.d" to "F").firstNotNullOf { (c, g) ->
                runCatching {
                    val d = cl.loadClass(c)
                    listOf(d.getMethod(g, View::class.java, int), d.getMethod("r", View::class.java, int),
                        d.getMethod("p", View::class.java, IntArray::class.java, IntArray::class.java),
                        d.getMethod("s", View::class.java, int))
                }.getOrNull()
            }
            val res = v.resources
            val pkg = v.context.packageName
            fun id(name: String, type: String) = res.getIdentifier(name, type, pkg).also { check(it != 0) { name } }
            mode.invoke(null, v, 1)
            rounded.invoke(null, v, 1)
            colors.invoke(null, v, res.getIntArray(id("assistant_time_panel_blur_color", "array")),
                res.getIntArray(id("assistant_time_panel_blur_mode", "array")))
            radius.invoke(null, v, res.getDimensionPixelSize(id("assistant_time_blur_radius", "dimen")))
        }.isSuccess
    }
}
