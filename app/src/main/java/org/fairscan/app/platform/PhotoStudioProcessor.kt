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
import android.graphics.Paint
import android.graphics.BitmapShader
import android.graphics.Shader
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.min

/** Local-only image editing primitives used by Photo Studio. */
object PhotoStudioProcessor {
    private const val MAX_PREVIEW_DIMENSION = 1600

    fun editableCopy(source: Bitmap): Bitmap = source.copy(Bitmap.Config.ARGB_8888, true).also { it.setHasAlpha(true) }

    fun downscaleForEditing(source: Bitmap): Bitmap {
        val scale = min(1f, MAX_PREVIEW_DIMENSION.toFloat() / max(source.width, source.height))
        if (scale >= 1f) return editableCopy(source)
        return Bitmap.createScaledBitmap(source, (source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1), true)
    }

    fun upscaleEdited(edited: Bitmap, width: Int, height: Int): Bitmap {
        if (edited.width == width && edited.height == height) return editableCopy(edited)
        return Bitmap.createScaledBitmap(edited, width, height, true).copy(Bitmap.Config.ARGB_8888, true)
    }

    /** GrabCut with a border background and a soft alpha edge. */
    fun removeBackgroundGrabCut(source: Bitmap, tolerance: Int, feather: Int): Bitmap {
        val rgba = Mat(); val bgr = Mat(); val mask = Mat(); val bgModel = Mat(); val fgModel = Mat(); val alpha = Mat()
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        try {
            Utils.bitmapToMat(source, rgba)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            val inset = max(2, min(source.width, source.height) / (18 + tolerance / 30))
            mask.create(source.height, source.width, CvType.CV_8UC1)
            mask.setTo(Scalar(Imgproc.GC_BGD))
            val rect = Rect(inset, inset, (source.width - inset * 2).coerceAtLeast(2), (source.height - inset * 2).coerceAtLeast(2))
            Imgproc.grabCut(bgr, mask, rect, bgModel, fgModel, 5, Imgproc.GC_INIT_WITH_RECT)
            val binary = Mat(mask.size(), CvType.CV_8UC1)
            for (y in 0 until mask.rows()) for (x in 0 until mask.cols()) {
                val value = mask.get(y, x)[0].toInt()
                binary.put(y, x, if (value == Imgproc.GC_FGD || value == Imgproc.GC_PR_FGD) 255.0 else 0.0)
            }
            if (feather > 0) {
                val k = (feather * 2 + 1).coerceAtLeast(3)
                Imgproc.GaussianBlur(binary, alpha, Size(k.toDouble(), k.toDouble()), feather.toDouble())
            } else binary.copyTo(alpha)
            Utils.matToBitmap(rgba, result)
            val pixels = IntArray(source.width * source.height)
            result.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
            for (y in 0 until source.height) for (x in 0 until source.width) {
                val i = y * source.width + x
                pixels[i] = (pixels[i] and 0x00ffffff) or (alpha.get(y, x)[0].toInt().coerceIn(0, 255) shl 24)
            }
            result.setPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
            binary.release()
            return result
        } finally {
            rgba.release(); bgr.release(); mask.release(); bgModel.release(); fgModel.release(); alpha.release()
        }
    }

    /** Edits alpha on remove strokes and restores original pixels on restore strokes. */
    fun paintStroke(target: Bitmap, restoreSource: Bitmap?, fromX: Float, fromY: Float, toX: Float, toY: Float, radius: Float, restore: Boolean) {
        val canvas = Canvas(target)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = radius * 2f }
        if (restore && restoreSource != null && restoreSource.width == target.width && restoreSource.height == target.height) {
            paint.shader = BitmapShader(restoreSource, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
        } else paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        if (fromX == toX && fromY == toY) { paint.style = Paint.Style.FILL; canvas.drawCircle(toX, toY, radius, paint) }
        else { paint.style = Paint.Style.STROKE; canvas.drawLine(fromX, fromY, toX, toY, paint) }
    }

    // Compatibility entry point for callers from older builds.
    fun removeBackground(source: Bitmap, tolerance: Int): Bitmap = removeBackgroundGrabCut(source, tolerance, 6)
}
