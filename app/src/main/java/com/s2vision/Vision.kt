package com.s2vision

import android.graphics.PointF
import android.graphics.RectF

data class Target(val box: RectF, val center: PointF)

object Vision {
    private const val CELL = 20
    private const val RED_THRESHOLD = 4
    private const val MIN_CLUSTER = 2

    fun analyze(bytes: ByteArray, w: Int, h: Int): List<Target> {
        val cols = (w + CELL - 1) / CELL
        val rows = (h + CELL - 1) / CELL
        val size = cols * rows
        val count = IntArray(size)
        val minX = IntArray(size) { Int.MAX_VALUE }
        val minY = IntArray(size) { Int.MAX_VALUE }
        val maxX = IntArray(size) { -1 }
        val maxY = IntArray(size) { -1 }

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val i = (y * w + x) * 4
                if (i + 2 < bytes.size) {
                    val r = bytes[i].toInt() and 0xFF
                    val g = bytes[i + 1].toInt() and 0xFF
                    val b = bytes[i + 2].toInt() and 0xFF
                    if (isRed(r, g, b)) {
                        val cx = x / CELL
                        val cy = y / CELL
                        val idx = cy * cols + cx
                        count[idx]++
                        if (x < minX[idx]) minX[idx] = x
                        if (y < minY[idx]) minY[idx] = y
                        if (x > maxX[idx]) maxX[idx] = x
                        if (y > maxY[idx]) maxY[idx] = y
                    }
                }
                x += 2
            }
            y += 2
        }

        val visited = BooleanArray(size)
        val out = ArrayList<Target>()
        val queue = IntArray(size)

        for (i in 0 until size) {
            if (visited[i] || count[i] < RED_THRESHOLD) continue
            var qh = 0
            var qt = 0
            queue[qt++] = i
            visited[i] = true
            var cMinX = Int.MAX_VALUE
            var cMinY = Int.MAX_VALUE
            var cMaxX = -1
            var cMaxY = -1
            var cells = 0

            while (qh < qt) {
                val cur = queue[qh++]
                cells++
                if (minX[cur] < cMinX) cMinX = minX[cur]
                if (minY[cur] < cMinY) cMinY = minY[cur]
                if (maxX[cur] > cMaxX) cMaxX = maxX[cur]
                if (maxY[cur] > cMaxY) cMaxY = maxY[cur]

                val cx = cur % cols
                val cy = cur / cols
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = cx + dx
                        val ny = cy + dy
                        if (nx < 0 || ny < 0 || nx >= cols || ny >= rows) continue
                        val ni = ny * cols + nx
                        if (!visited[ni] && count[ni] >= RED_THRESHOLD) {
                            visited[ni] = true
                            queue[qt++] = ni
                        }
                    }
                }
            }

            if (cells < MIN_CLUSTER) continue

            val box = RectF(cMinX.toFloat(), cMinY.toFloat(), cMaxX.toFloat(), cMaxY.toFloat())
            val center = PointF((cMinX + cMaxX) / 2f, (cMinY + cMaxY) / 2f)
            out.add(Target(box, center))
        }
        return out
    }

    private fun isRed(r: Int, g: Int, b: Int): Boolean {
        return r > 110 && r > g * 1.2f && r > b * 1.2f
    }
}
