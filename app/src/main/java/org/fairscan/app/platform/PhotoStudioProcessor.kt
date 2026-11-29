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
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Lightweight, offline-first image tools used by Photo Studio. */
object PhotoStudioProcessor {
    enum class Filter(val label: String) { ORIGINAL("Original"), MAGIC("Magic"), VIVID("Vivid"), DOCUMENT("Document"), BW("B&W") }
    data class CanvasPreset(val label: String, val ratio: Float?)

    fun applyFilter(source: Bitmap, filter: Filter): Bitmap {
        if (filter == Filter.ORIGINAL) return source.copy(Bitmap.Config.ARGB_8888, true)
        val matrix = when (filter) {
            Filter.MAGIC -> ColorMatrix(floatArrayOf(1.10f, 0f, 0f, 0f, -8f, 0f, 1.10f, 0f, 0f, -8f, 0f, 0f, 1.10f, 0f, -8f, 0f, 0f, 0f, 1f, 0f))
            Filter.VIVID -> ColorMatrix().apply { setSaturation(1.45f) }
            Filter.DOCUMENT -> ColorMatrix(floatArrayOf(1.35f, 0f, 0f, 0f, -34f, 0f, 1.35f, 0f, 0f, -34f, 0f, 0f, 1.35f, 0f, -34f, 0f, 0f, 0f, 1f, 0f))
            Filter.BW -> ColorMatrix().apply { setSaturation(0f) }
            else -> ColorMatrix()
        }
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        Canvas(output).drawBitmap(source, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(matrix); isAntiAlias = true })
        if (filter == Filter.BW) {
            val pixels = IntArray(output.width * output.height)
            output.getPixels(pixels, 0, output.width, 0, 0, output.width, output.height)
            for (i in pixels.indices) {
                val gray = (Color.red(pixels[i]) * .299f + Color.green(pixels[i]) * .587f + Color.blue(pixels[i]) * .114f).toInt()
                val value = if (gray > 170) 255 else 0
                pixels[i] = Color.argb(Color.alpha(pixels[i]), value, value, value)
            }
            output.setPixels(pixels, 0, output.width, 0, 0, output.width, output.height)
        }
        return output
    }

    /** Multi-seed flood fill with soft edge alpha. It follows the connected background rather than deleting all similar pixels globally. */
    fun removeBackground(source: Bitmap, tolerance: Int): Bitmap {
        val output = source.copy(Bitmap.Config.ARGB_8888, true)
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

    /** Paint a circular remove/restore stroke. Coordinates and radius are in bitmap pixels. */
    fun applyBrush(current: Bitmap, restoreSource: Bitmap?, x: Float, y: Float, radius: Float, restore: Boolean): Bitmap {
        val output = current.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
        val left = (x - radius).coerceAtLeast(0f)
        val top = (y - radius).coerceAtLeast(0f)
        val right = (x + radius).coerceAtMost(current.width.toFloat())
        val bottom = (y + radius).coerceAtMost(current.height.toFloat())
        if (restore && restoreSource != null && restoreSource.width == current.width && restoreSource.height == current.height) {
            canvas.save()
            val path = android.graphics.Path().apply { addCircle(x, y, radius, android.graphics.Path.Direction.CW) }
            canvas.clipPath(path)
            canvas.drawBitmap(restoreSource, 0f, 0f, paint)
            canvas.restore()
        } else {
            paint.color = Color.TRANSPARENT
            paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
            canvas.drawCircle(x, y, radius, paint)
        }
        return output
    }

    fun fitToCanvas(source: Bitmap, ratio: Float?, transparent: Boolean): Bitmap {
        if (ratio == null) return source.copy(Bitmap.Config.ARGB_8888, true)
        val sourceRatio = source.width.toFloat() / source.height
        val canvasWidth: Int
        val canvasHeight: Int
        if (sourceRatio >= ratio) { canvasWidth = source.width; canvasHeight = max(1, (source.width / ratio).toInt()) }
        else { canvasHeight = source.height; canvasWidth = max(1, (source.height * ratio).toInt()) }
        val output = Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        if (!transparent) canvas.drawColor(Color.WHITE)
        val scale = min(canvasWidth.toFloat() / source.width, canvasHeight.toFloat() / source.height)
        val w = source.width * scale
        val h = source.height * scale
        val left = (canvasWidth - w) / 2f
        val top = (canvasHeight - h) / 2f
        canvas.drawBitmap(source, null, RectF(left, top, left + w, top + h), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return output
    }
}
