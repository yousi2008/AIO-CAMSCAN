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