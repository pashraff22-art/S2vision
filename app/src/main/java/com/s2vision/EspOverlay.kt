package com.s2vision

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

class EspView(ctx: Context) : View(ctx) {
    var targets: List<Target> = emptyList()

    private val boxPaint = Paint().apply {
        color = Color.RED
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    private val linePaint = Paint().apply {
        color = Color.YELLOW
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val nearest = targets.minByOrNull {
            val dx = it.center.x - cx
            val dy = it.center.y - cy
            dx * dx + dy * dy
        }
        for (t in targets) {
            canvas.drawRect(t.box, boxPaint)
            if (t === nearest) {
                canvas.drawLine(t.center.x, t.center.y, cx, cy, linePaint)
            }
        }
    }
}
