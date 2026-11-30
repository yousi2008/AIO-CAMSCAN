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
import androidx.compose.foundation.gestures.detectDragGestures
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoStudioScreen(
    source: Bitmap?,
    onBack: () -> Unit,
    onSave: (Bitmap) -> Unit,
    onApplyToPage: (Bitmap) -> Unit,
) {
    BackHandler { onBack() }
    val previewSource = remember(source) { source?.let { PhotoStudioProcessor.downscaleForEditing(it) } }
    val initial = remember(previewSource) { previewSource?.let { PhotoStudioProcessor.editableCopy(it) } }
    var current by remember(previewSource) { mutableStateOf(initial?.let { PhotoStudioProcessor.editableCopy(it) }) }
    var revision by remember(previewSource) { mutableIntStateOf(0) }
    var restoreSource by remember(previewSource) { mutableStateOf(initial?.let { PhotoStudioProcessor.editableCopy(it) }) }
    var undoStack by remember(previewSource) { mutableStateOf(emptyList<Bitmap>()) }
    var redoStack by remember(previewSource) { mutableStateOf(emptyList<Bitmap>()) }
    var tolerance by remember { mutableIntStateOf(34) }
    var feather by remember { mutableIntStateOf(8) }
    var brushSize by remember { mutableIntStateOf(42) }
    var brushMode by remember { mutableStateOf(BrushMode.REMOVE) }
    var showOriginal by remember { mutableStateOf(false) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }

    fun fullResolution(bitmap: Bitmap): Bitmap =
        if (source == null) bitmap else PhotoStudioProcessor.upscaleEdited(bitmap, source.width, source.height)

    fun commit(next: Bitmap) {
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
                    IconButton(onClick = { undo() }, enabled = undoStack.isNotEmpty()) { Icon(Icons.Default.Undo, stringResource(R.string.photo_studio_undo)) }
                    IconButton(onClick = { redo() }, enabled = redoStack.isNotEmpty()) { Icon(Icons.Default.Redo, stringResource(R.string.photo_studio_redo)) }
                    IconButton(onClick = { current?.let { onSave(fullResolution(it)) } }, enabled = current != null) { Icon(Icons.Default.Save, stringResource(R.string.photo_studio_save)) }
                }
            )
        },
        bottomBar = {
            Surface(shadowElevation = 8.dp) {
                Column(Modifier.navigationBarsPadding().fillMaxWidth().padding(16.dp)) {
                    Button(
                        onClick = { current?.let { onApplyToPage(fullResolution(it)) } },
                        enabled = current != null,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Default.Check, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.photo_studio_apply_to_page))
                    }
                    TextButton(
                        onClick = { current?.let { onSave(fullResolution(it)) } },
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
                    .pointerInput(Unit) {
                        var activeStrokeBitmap: Bitmap? = null
                        var activeStrokeSnapshot: Bitmap? = null
                        var activeStrokeLastPoint: PointF? = null
                        detectDragGestures(
                            onDragStart = { position ->
                                val bitmap = current
                                if (bitmap != null && !showOriginal && previewSize.width > 0) {
                                    activeStrokeBitmap = bitmap
                                    activeStrokeSnapshot = PhotoStudioProcessor.editableCopy(bitmap)
                                    activeStrokeLastPoint = pointInBitmap(position, bitmap)
                                    strokeSegment(bitmap, activeStrokeLastPoint!!, activeStrokeLastPoint!!)
                                }
                            },
                            onDrag = { change, _ ->
                                val bitmap = activeStrokeBitmap
                                val last = activeStrokeLastPoint
                                if (bitmap != null && last != null) {
                                    val point = pointInBitmap(change.position, bitmap)
                                    strokeSegment(bitmap, last, point)
                                    activeStrokeLastPoint = point
                                    change.consume()
                                }
                            },
                            onDragEnd = {
                                activeStrokeSnapshot?.let { undoStack = undoStack + it }
                                redoStack = emptyList()
                                activeStrokeBitmap = null
                                activeStrokeSnapshot = null
                                activeStrokeLastPoint = null
                            },
                            onDragCancel = {
                                activeStrokeBitmap = null
                                activeStrokeSnapshot = null
                                activeStrokeLastPoint = null
                            },
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                val preview = if (showOriginal) previewSource else current
                val imageBitmap = remember(preview, revision) { preview?.asImageBitmap() }
                if (imageBitmap != null) Image(imageBitmap, stringResource(R.string.photo_studio_preview), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                else Text(stringResource(R.string.photo_studio_empty))
                IconButton(onClick = { showOriginal = !showOriginal }, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = .9f), RoundedCornerShape(50))) {
                    Icon(if (showOriginal) Icons.Default.VisibilityOff else Icons.Default.Visibility, stringResource(R.string.photo_studio_before_after))
                }
            }
            Text(stringResource(R.string.photo_studio_background), style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                FilterChip(selected = false, onClick = {
                    current?.let { restoreSource = PhotoStudioProcessor.editableCopy(it); commit(PhotoStudioProcessor.removeBackgroundGrabCut(it, tolerance, feather)) }
                }, label = { Text(stringResource(R.string.photo_studio_auto_remove)) }, leadingIcon = { Icon(Icons.Default.ContentCut, null) })
                Text(stringResource(R.string.photo_studio_edge), Modifier.padding(start = 12.dp))
                Slider(value = tolerance.toFloat(), onValueChange = { tolerance = it.toInt() }, valueRange = 10f..90f, modifier = Modifier.weight(1f).padding(start = 8.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.photo_studio_feather))
                Slider(value = feather.toFloat(), onValueChange = { feather = it.toInt() }, valueRange = 0f..30f, modifier = Modifier.weight(1f).padding(start = 8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = brushMode == BrushMode.REMOVE, onClick = { brushMode = BrushMode.REMOVE }, label = { Text(stringResource(R.string.photo_studio_brush_remove)) }, leadingIcon = { Icon(Icons.Default.Brush, null) })
                FilterChip(selected = brushMode == BrushMode.RESTORE, onClick = { brushMode = BrushMode.RESTORE }, label = { Text(stringResource(R.string.photo_studio_brush_restore)) }, leadingIcon = { Icon(Icons.Default.Restore, null) })
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.photo_studio_size))
                Slider(value = brushSize.toFloat(), onValueChange = { brushSize = it.toInt() }, valueRange = 12f..120f, modifier = Modifier.weight(1f).padding(start = 12.dp))
                TextButton(onClick = {
                    initial?.let {
                        current = PhotoStudioProcessor.editableCopy(it)
                        restoreSource = PhotoStudioProcessor.editableCopy(it)
                        undoStack = emptyList(); redoStack = emptyList(); revision++
                    }
                }) { Text(stringResource(R.string.photo_studio_reset)) }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
