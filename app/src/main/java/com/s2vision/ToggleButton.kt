package com.s2vision

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView

class ToggleButton(
    ctx: Context,
    private val onToggleAim: () -> Unit,
    private val onToggleEsp: () -> Unit
) {
    val view: TextView = TextView(ctx).apply {
        textSize = 12f
        setTextColor(Color.WHITE)
        setPadding(28, 18, 28, 18)
        background = GradientDrawable().apply {
            cornerRadius = 40f
            setColor(0xCC000000.toInt())
        }
    }

    private lateinit var lp: WindowManager.LayoutParams
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var downTime = 0L
    private var moved = false

    fun attach(wm: WindowManager) {
        lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 300
        }

        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = lp.x
                    startY = lp.y
                    downTime = SystemClock.uptimeMillis()
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (dx * dx + dy * dy > 100f) moved = true
                    lp.x = startX + dx.toInt()
                    lp.y = startY + dy.toInt()
                    wm.updateViewLayout(v, lp)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dt = SystemClock.uptimeMillis() - downTime
                    if (!moved) {
                        if (dt > 500) onToggleEsp() else onToggleAim()
                        refresh()
                    }
                    true
                }
                else -> false
            }
        }

        wm.addView(view, lp)
        refresh()
    }

    fun refresh() {
        view.text = "A:${if (Config.aimOn) "ON" else "off"}  E:${if (Config.espOn) "ON" else "off"}"
        (view.background as? GradientDrawable)?.setColor(
            if (Config.aimOn || Config.espOn) 0xCC1B5E20.toInt() else 0xCC000000.toInt()
        )
    }

    fun detach(wm: WindowManager) {
        wm.removeView(view)
    }
}
