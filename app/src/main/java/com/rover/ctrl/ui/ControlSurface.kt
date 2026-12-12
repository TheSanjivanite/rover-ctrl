package com.rover.ctrl.ui

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.util.SparseArray
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import com.rover.ctrl.controller.Direction
import java.util.EnumMap
import kotlin.math.abs
import kotlin.math.min

/**
 * One view draws all controls and tracks every finger by pointer ID, so any number of
 * buttons can be held at once and each finger only ever releases the button it pressed.
 */
class ControlSurface @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    interface Listener {
        fun onPress(d: Direction): Boolean   // true if the press was accepted
        fun onRelease(d: Direction)
        fun onStop()
        fun onTest()
    }

    var listener: Listener? = null
    var haptics = true

    private val blue = 0xFF36A8FF.toInt(); private val violet = 0xFF8765FF.toInt(); private val red = 0xFFFF4141.toInt()
    private var held: Set<Direction> = emptySet()
    private var active = false
    private var testOn = false
    private var stopFinger = -1

    private val bound = SparseArray<Direction>()                 // pointerId -> direction it pressed
    private val rects = EnumMap<Direction, RectF>(Direction::class.java)
    private val stopRect = RectF(); private val testRect = RectF()
    private val anim = FloatArray(Direction.values().size)
    private var stopAnim = 0f; private var testAnim = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); letterSpacing = 0.15f
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density

    /** Called by the activity whenever controller state changes. */
    fun render(held: Set<Direction>, active: Boolean, testOn: Boolean) {
        this.held = held; this.active = active; this.testOn = testOn
        for (i in bound.size() - 1 downTo 0) if (bound.valueAt(i) !in held) bound.removeAt(i)  // e.g. STOP pressed
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val s = min(h * 0.43f, w * 0.17f); val gap = s * 0.1f
        val cy = h / 2f; val lx = w * 0.06f; val re = w * 0.94f
        rects[Direction.FORWARD] = RectF(lx, cy - gap / 2 - s, lx + s, cy - gap / 2)
        rects[Direction.BACKWARD] = RectF(lx, cy + gap / 2, lx + s, cy + gap / 2 + s)
        rects[Direction.RIGHT] = RectF(re - s, cy - s / 2, re, cy + s / 2)
        rects[Direction.LEFT] = RectF(re - 2 * s - gap, cy - s / 2, re - s - gap, cy + s / 2)
        val cx = w / 2f; val sw = s * 1.2f
        stopRect.set(cx - sw / 2, cy - gap / 2 - s * 0.55f, cx + sw / 2, cy - gap / 2)
        testRect.set(cx - sw / 2, cy + gap / 2, cx + sw / 2, cy + gap / 2 + s * 0.38f)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex; down(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) move(e.getPointerId(i), e.getX(i), e.getY(i))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_CANCEL -> cancelAll()
        }
        return true
    }

    private fun tap() { if (haptics) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }

    private fun down(id: Int, x: Float, y: Float) {
        if (stopRect.contains(x, y)) { stopFinger = id; tap(); listener?.onStop(); invalidate(); return }
        if (!active) return
        if (testRect.contains(x, y)) { tap(); listener?.onTest(); return }
        for ((d, r) in rects) if (r.contains(x, y)) {
            if (listener?.onPress(d) == true) { bound.put(id, d); tap() }
            return
        }
    }

    private fun move(id: Int, x: Float, y: Float) {
        val d = bound.get(id) ?: return
        if (!rects[d]!!.contains(x, y)) { bound.remove(id); listener?.onRelease(d) }  // finger slid off
    }

    private fun up(id: Int) {
        if (id == stopFinger) { stopFinger = -1; invalidate() }
        val d = bound.get(id) ?: return
        bound.remove(id); listener?.onRelease(d)
    }

    private fun cancelAll() {
        stopFinger = -1
        for (i in 0 until bound.size()) listener?.onRelease(bound.valueAt(i))
        bound.clear(); invalidate()
    }

    override fun onDetachedFromWindow() { cancelAll(); super.onDetachedFromWindow() }

    // ---------- drawing ----------
    private fun ease(cur: Float, target: Float, moving: BooleanArray): Float {
        val n = cur + (target - cur) * 0.35f
        if (abs(target - n) > 0.01f) moving[0] = true
        return if (abs(target - n) <= 0.01f) target else n
    }

    override fun onDraw(c: Canvas) {
        val moving = BooleanArray(1)
        if (!active) c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), 90)
        for (d in Direction.values()) {
            anim[d.ordinal] = ease(anim[d.ordinal], if (d in held) 1f else 0f, moving)
            val a = anim[d.ordinal]
            val r = card(c, rects[d]!!, a, blue, 0xFF10263F.toInt(), 0xFF1F5A94.toInt())
            val v = when (d) { Direction.FORWARD -> 0f to -1f; Direction.BACKWARD -> 0f to 1f; Direction.LEFT -> -1f to 0f; else -> 1f to 0f }
            drawArrow(c, r.centerX(), r.centerY() - r.height() * 0.1f, v.first, v.second, r.width() * 0.17f, blue)
            label(c, d.label, r.centerX(), r.bottom - r.height() * 0.17f, r.height() * 0.09f, blue)
        }
        testAnim = ease(testAnim, if (testOn) 1f else 0f, moving)
        val t = card(c, testRect, testAnim, violet, 0xFF1A1633.toInt(), 0xFF4A3A9A.toInt())
        label(c, if (testOn) "T TEST • ON" else "T TEST", t.centerX(), t.centerY() + t.height() * 0.12f, t.height() * 0.3f, violet)
        if (!active) c.restore()

        stopAnim = ease(stopAnim, if (stopFinger >= 0) 1f else 0f, moving)
        val s = card(c, stopRect, stopAnim, red, 0xFF2A0F16.toInt(), 0xFF6A1C28.toInt())
        label(c, "STOP", s.centerX(), s.centerY() + s.height() * 0.13f, s.height() * 0.34f, red)
        if (moving[0]) postInvalidateOnAnimation()
    }

    private fun card(c: Canvas, r: RectF, a: Float, accent: Int, idle: Int, act: Int): RectF {
        val sc = 1f - 0.05f * a; val w = r.width() * sc; val h = r.height() * sc
        val rr = RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2)
        val rad = min(w, h) * 0.16f
        for (k in 3 downTo 1) {   // restrained glow = stacked translucent strokes
            line.color = accent; line.alpha = ((18 + 55 * a) / k).toInt(); line.strokeWidth = dp(2.5f) * k
            c.drawRoundRect(rr, rad, rad, line)
        }
        fill.color = ColorUtils.blendARGB(idle, act, a); c.drawRoundRect(rr, rad, rad, fill)
        line.color = accent; line.alpha = 255; line.strokeWidth = dp(1.5f); c.drawRoundRect(rr, rad, rad, line)
        return rr
    }

    private fun drawArrow(c: Canvas, cx: Float, cy: Float, vx: Float, vy: Float, len: Float, color: Int) {
        arrow.color = color; arrow.strokeWidth = dp(3f)
        val tx = cx + vx * len; val ty = cy + vy * len
        c.drawLine(cx - vx * len, cy - vy * len, tx, ty, arrow)
        val hd = len * 0.8f; val px = -vy; val py = vx
        c.drawLine(tx, ty, tx - vx * hd + px * hd, ty - vy * hd + py * hd, arrow)
        c.drawLine(tx, ty, tx - vx * hd - px * hd, ty - vy * hd - py * hd, arrow)
    }

    private fun label(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int) {
        txt.color = color; txt.textSize = size; c.drawText(s, x, y, txt)
    }
}
