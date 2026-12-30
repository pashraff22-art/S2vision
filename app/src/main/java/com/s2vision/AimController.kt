package com.s2vision

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.hypot
import kotlin.random.Random

class AimController(private val svc: AccessibilityService) {

    private val main = Handler(Looper.getMainLooper())

    private var w = 0
    private var h = 0
    private var cx = 0f
    private var cy = 0f

    private var hasTarget = false
    private var tx = 0f
    private var ty = 0f
    private var lastSeen = 0L

    private var active = false
    private var fingerX = 0f
    private var fingerY = 0f
    private var lastStroke: GestureDescription.StrokeDescription? = null
    private var cooldownUntil = 0L
    private var holdStart = 0L

    private var started = false

    private val ticker = object : Runnable {
        override fun run() {
            step(SystemClock.uptimeMillis())
            main.postDelayed(this, Config.tickMs)
        }
    }

    fun wasStarted() = started
    fun markStarted() { started = true }

    fun screen(w: Int, h: Int) {
        this.w = w
        this.h = h
        this.cx = w / 2f
        this.cy = h / 2f
    }

    fun start() {
        main.removeCallbacks(ticker)
        main.post(ticker)
    }

    fun stop() {
        main.removeCallbacks(ticker)
        release()
    }

    fun update(px: Float, py: Float) {
        tx = px
        ty = py + Config.aimOffsetY
        lastSeen = SystemClock.uptimeMillis()
        hasTarget = true
    }

    fun targetLost(now: Long) {
        if (now - lastSeen > 120) hasTarget = false
    }

    private fun step(now: Long) {
        if (!Config.aimOn) {
            release()
            return
        }
        if (w == 0) return
        targetLost(now)
        if (!hasTarget) {
            release()
            return
        }
        if (now < cooldownUntil) return

        val ex = tx - cx
        val ey = ty - cy
        val dist = hypot(ex, ey)

        if (!active) {
            if (Config.instantSnap && dist > 40f) {
                instantSnap(ex, ey)
                return
            }
            beginGesture()
        }

        if (dist < 2.5f) {
            if (holdStart == 0L) holdStart = now
            hold(now)
            return
        } else {
            holdStart = 0L
        }

        val k = (dist / Config.snapDist).coerceIn(0f, 1f)
        var dx = ex * k
        var dy = ey * k

        val len = hypot(dx, dy)
        val step = len.coerceIn(Config.minStepPerTick, Config.maxStepPerTick)
        if (len > 0.001f) {
            dx = dx / len * step
            dy = dy / len * step
        }

        if (Config.humanJitter) {
            val amp = (1f - k) * 1.6f + 0.4f
            dx += Random.nextFloat() * amp - amp / 2f
            dy += Random.nextFloat() * amp - amp / 2f
        }

        val nx = fingerX + dx
        val ny = fingerY + dy

        if (nx < w * Config.swipeLeft || nx > w * Config.swipeRight ||
            ny < h * Config.swipeTop || ny > h * Config.swipeBottom) {
            reanchor()
            return
        }

        continueTo(nx, ny)
    }

    private fun beginGesture() {
        fingerX = w * Config.swipeAnchorX
        fingerY = h * Config.swipeAnchorY
        active = true
        holdStart = 0L

        val p = Path().apply {
            moveTo(fingerX, fingerY)
            lineTo(fingerX + 0.5f, fingerY + 0.5f)
        }
        val stroke = GestureDescription.StrokeDescription(p, 0, Config.strokeMs, true)
        lastStroke = stroke
        svc.dispatchGesture(build(stroke), null, main)
    }

    private fun continueTo(nx: Float, ny: Float) {
        val prev = lastStroke ?: return
        val p = Path().apply {
            moveTo(fingerX, fingerY)
            lineTo(nx, ny)
        }
        val stroke = prev.continueStroke(p, 0, Config.strokeMs, true)
        lastStroke = stroke
        fingerX = nx
        fingerY = ny
        svc.dispatchGesture(build(stroke), null, main)
    }

    private fun hold(now: Long) {
        if (now - holdStart < Config.holdMs) {
            val jx = fingerX + (Random.nextFloat() * 1.2f - 0.6f)
            val jy = fingerY + (Random.nextFloat() * 1.2f - 0.6f)
            continueTo(jx, jy)
        } else {
            release()
        }
    }

    private fun instantSnap(ex: Float, ey: Float) {
        active = true
        fingerX = w * Config.swipeAnchorX
        fingerY = h * Config.swipeAnchorY
        val dx = ex.coerceIn(-600f, 600f)
        val dy = ey.coerceIn(-600f, 600f)
        val p = Path().apply {
            moveTo(fingerX, fingerY)
            lineTo(fingerX + dx, fingerY + dy)
        }
        val stroke = GestureDescription.StrokeDescription(p, 0, Config.strokeMs, false)
        lastStroke = null
        svc.dispatchGesture(build(stroke), null, main)
        fingerX += dx
        fingerY += dy
        active = false
        cooldownUntil = SystemClock.uptimeMillis() + Config.releaseCooldownMs
        holdStart = 0L
    }

    private fun release() {
        if (!active) return
        val prev = lastStroke
        active = false
        lastStroke = null
        holdStart = 0L
        cooldownUntil = SystemClock.uptimeMillis() + Config.releaseCooldownMs
        if (prev == null) return

        val p = Path().apply {
            moveTo(fingerX, fingerY)
            lineTo(fingerX, fingerY)
        }
        val stroke = prev.continueStroke(p, 0, Config.strokeMs, false)
        svc.dispatchGesture(build(stroke), null, main)
    }

        private fun reanchor() {
        release()
        main.postDelayed({
            if (hasTarget && Config.aimOn) beginGesture()
        }, Config.releaseCooldownMs)
    }

    private fun build(s: GestureDescription.StrokeDescription): GestureDescription =
        GestureDescription.Builder().addStroke(s).build()
}
