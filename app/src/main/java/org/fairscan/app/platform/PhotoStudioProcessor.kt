/*
 * Copyright 2025-2026 The FairScan authors
 *
 * This program is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your option)
 * any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */
package org.fairscan.app.platform

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.min

/** Lightweight, offline background removal tools used by Photo Studio. */
object PhotoStudioProcessor {

    /** Mutable ARGB copy that supports transparency (JPEG-decoded bitmaps report no alpha). */
    fun editableCopy(source: Bitmap): Bitmap =
        source.copy(Bitmap.Config.ARGB_8888, true).also { it.setHasAlpha(true) }

    /** Multi-seed flood fill with soft edge alpha. It follows the connected background rather than deleting all similar pixels globally. */
    fun removeBackground(source: Bitmap, tolerance: Int): Bitmap {
        val output = editableCopy(source)
        val width = output.width
        val height = output.height
        val pixels = IntArray(width * height)
        output.getPixels(pixels, 0, width, 0, 0, width, height)
        val visited = BooleanArray(pixels.size)
        val queue = IntArray(pixels.size)
        var head = 0
        var tail = 0
        fun add(index: Int) { if (!visited[index]) { visited[index] = true; queue[tail++] = index } }
        for (x in 0 until width) { add(x); add((height - 1) * width + x) }
        for (y in 0 until height) { add(y * width); add(y * width + width - 1) }
        val seeds = intArrayOf(pixels[0], pixels[width - 1], pixels[(height - 1) * width], pixels[width * height - 1])
        fun distance(a: Int, b: Int): Int = maxOf(abs(Color.red(a) - Color.red(b)), abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b)))
        fun nearestDistance(color: Int): Int = seeds.minOf { distance(color, it) }
        val hard = tolerance.coerceIn(5, 120)
        val soft = (hard * .45f).toInt().coerceAtLeast(8)
        while (head < tail) {
            val index = queue[head++]
            val d = nearestDistance(pixels[index])
            if (d > hard + soft) continue
            val alpha = when { d <= hard -> 0; else -> ((d - hard) * 255 / soft).coerceIn(0, 255) }
            pixels[index] = Color.argb(min(Color.alpha(pixels[index]), alpha), Color.red(pixels[index]), Color.green(pixels[index]), Color.blue(pixels[index]))
            val x = index % width
            val y = index / width
            if (x > 0) add(index - 1)
            if (x + 1 < width) add(index + 1)
            if (y > 0) add(index - width)
            if (y + 1 < height) add(index + width)
        }
        output.setPixels(pixels, 0, width, 0, 0, width, height)
        return output
    }

    /**
     * Paints a remove/restore stroke from (fromX, fromY) to (toX, toY) directly into [target]
     * (no bitmap copy, so it stays fast while dragging). Coordinates and radius are in bitmap pixels.
     * Drawing a line between successive points keeps the stroke continuous even on fast swipes.
     */
    fun paintStroke(
        target: Bitmap,
        restoreSource: Bitmap?,
        fromX: Float, fromY: Float,
        toX: Float, toY: Float,
        radius: Float,
        restore: Boolean,
    ) {
        val canvas = Canvas(target)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = radius * 2f
        }
        if (restore && restoreSource != null &&
            restoreSource.width == target.width && restoreSource.height == target.height) {
            paint.shader = BitmapShader(restoreSource, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
        } else {
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        if (fromX == toX && fromY == toY) {
            paint.style = Paint.Style.FILL
            canvas.drawCircle(toX, toY, radius, paint)
        } else {
            paint.style = Paint.Style.STROKE
            canvas.drawLine(fromX, fromY, toX, toY, paint)
        }
    }
}
