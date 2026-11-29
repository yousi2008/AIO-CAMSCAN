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
package org.fairscan.app.ui.screens.studio

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.fairscan.app.R
import org.fairscan.app.platform.PhotoStudioProcessor
import kotlin.math.min

private enum class BrushMode { REMOVE, RESTORE }

/**
 * Photo Studio: background removal only (auto remove + remove/restore brush).
 * Color filters (Magic, Vivid, Document...) live in the regular filter menu of the document screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoStudioScreen(
    source: Bitmap?,
    onBack: () -> Unit,
    onSave: (Bitmap) -> Unit,
    onApplyToPage: (Bitmap) -> Unit,
) {
    BackHandler { onBack() }
    val initial = remember(source) { source?.let { PhotoStudioProcessor.editableCopy(it) } }
    // `current` is edited in place while brushing; `revision` forces the preview to redraw.
    var current by remember(source) { mutableStateOf(initial?.let { PhotoStudioProcessor.editableCopy(it) }) }
    var revision by remember(source) { mutableIntStateOf(0) }
    var restoreSource by remember(source) { mutableStateOf(initial?.let { PhotoStudioProcessor.editableCopy(it) }) }
    var undoStack by remember(source) { mutableStateOf(emptyList<Bitmap>()) }
    var redoStack by remember(source) { mutableStateOf(emptyList<Bitmap>()) }
    var tolerance by remember { mutableIntStateOf(34) }
    var brushSize by remember { mutableIntStateOf(42) }
    var brushMode by remember { mutableStateOf(BrushMode.REMOVE) }
    var showOriginal by remember { mutableStateOf(false) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }

    fun commit(next: Bitmap) {
        // The replaced bitmap is never edited again, so it can be stored without copying.
        current?.let { undoStack = undoStack + it }
        redoStack = emptyList()
        current = next
        revision++
    }
    fun undo() {
        val previous = undoStack.lastOrNull() ?: return
        current?.let { redoStack = redoStack + it }
        undoStack = undoStack.dropLast(1)
        current = previous
        revision++
    }
    fun redo() {
        val next = redoStack.lastOrNull() ?: return
        current?.let { undoStack = undoStack + it }
        redoStack = redoStack.dropLast(1)
        current = next
        revision++
    }
    fun pointInBitmap(offset: Offset, bitmap: Bitmap): PointF {
        val scale = min(previewSize.width.toFloat() / bitmap.width, previewSize.height.toFloat() / bitmap.height).coerceAtLeast(.0001f)
        val left = (previewSize.width - bitmap.width * scale) / 2f
        val top = (previewSize.height - bitmap.height * scale) / 2f
        return PointF(
            ((offset.x - left) / scale).coerceIn(0f, bitmap.width.toFloat()),
            ((offset.y - top) / scale).coerceIn(0f, bitmap.height.toFloat()),
        )
    }
    fun brushRadius(bitmap: Bitmap): Float =
        brushSize * bitmap.width / previewSize.width.coerceAtLeast(1).toFloat()
    fun strokeSegment(bitmap: Bitmap, from: PointF, to: PointF) {
        PhotoStudioProcessor.paintStroke(
            target = bitmap,
            restoreSource = restoreSource,
            fromX = from.x, fromY = from.y,
            toX = to.x, toY = to.y,
            radius = brushRadius(bitmap),
            restore = brushMode == BrushMode.RESTORE,
        )
        revision++
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.photo_studio)) },
                navigationIcon = { IconButton(onClick = onBack) { Text("‹", style = MaterialTheme.typography.headlineLarge) } },
                actions = {
                    IconButton(onClick = { undo() }, enabled = undoStack.isNotEmpty()) { Icon(Icons.Default.Undo, "Undo") }
                    IconButton(onClick = { redo() }, enabled = redoStack.isNotEmpty()) { Icon(Icons.Default.Redo, "Redo") }
                    IconButton(onClick = { current?.let(onSave) }, enabled = current != null) { Icon(Icons.Default.Save, "Save") }
                }
            )
        },
        bottomBar = {
            Surface(shadowElevation = 8.dp) {
                Column(Modifier.navigationBarsPadding().fillMaxWidth().padding(16.dp)) {
                    Button(
                        onClick = { current?.let(onApplyToPage) },
                        enabled = current != null,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Default.Check, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.photo_studio_apply_to_page))
                    }
                    TextButton(
                        onClick = { current?.let(onSave) },
                        enabled = current != null,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.photo_studio_save)) }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            Box(
                Modifier.fillMaxWidth().weight(1f).padding(vertical = 12.dp)
                    .background(Color(0xFFE8EAF0), RoundedCornerShape(20.dp))
                    .onSizeChanged { previewSize = it }
                    // Keyed on Unit on purpose: the state it reads is always current, and keying on
                    // the edited bitmap would restart the gesture after the first point of a stroke.
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val bitmap = current
                            if (bitmap == null || showOriginal || previewSize.width == 0) return@awaitEachGesture
                            val snapshot = PhotoStudioProcessor.editableCopy(bitmap)
                            var last = pointInBitmap(down.position, bitmap)
                            strokeSegment(bitmap, last, last)
                            down.consume()
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val point = pointInBitmap(change.position, bitmap)
                                strokeSegment(bitmap, last, point)
                                last = point
                                change.consume()
                            }
                            undoStack = undoStack + snapshot
                            redoStack = emptyList()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val preview = if (showOriginal) source else current
                val imageBitmap = remember(preview, revision) { preview?.asImageBitmap() }
                if (imageBitmap != null) Image(imageBitmap, "Preview", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                else Text("Import a photo to start")
                IconButton(onClick = { showOriginal = !showOriginal }, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = .9f), RoundedCornerShape(50))) {
                    Icon(if (showOriginal) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Before / after")
                }
            }
            Text(stringResource(R.string.photo_studio_background), style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                FilterChip(selected = false, onClick = { current?.let { restoreSource = PhotoStudioProcessor.editableCopy(it); commit(PhotoStudioProcessor.removeBackground(it, tolerance)) } }, label = { Text("Auto remove") }, leadingIcon = { Icon(Icons.Default.ContentCut, null) })
                Text("Edge", Modifier.padding(start = 12.dp))
                Slider(value = tolerance.toFloat(), onValueChange = { tolerance = it.toInt() }, valueRange = 10f..90f, modifier = Modifier.weight(1f).padding(start = 8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = brushMode == BrushMode.REMOVE, onClick = { brushMode = BrushMode.REMOVE }, label = { Text("Brush remove") }, leadingIcon = { Icon(Icons.Default.Brush, null) })
                FilterChip(selected = brushMode == BrushMode.RESTORE, onClick = { brushMode = BrushMode.RESTORE }, label = { Text("Brush restore") }, leadingIcon = { Icon(Icons.Default.Restore, null) })
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Size")
                Slider(value = brushSize.toFloat(), onValueChange = { brushSize = it.toInt() }, valueRange = 12f..120f, modifier = Modifier.weight(1f).padding(start = 12.dp))
                TextButton(onClick = {
                    initial?.let {
                        current = PhotoStudioProcessor.editableCopy(it)
                        restoreSource = PhotoStudioProcessor.editableCopy(it)
                        undoStack = emptyList(); redoStack = emptyList(); revision++
                    }
                }) { Text("Reset") }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
