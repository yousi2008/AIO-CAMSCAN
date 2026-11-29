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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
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
fun PhotoStudioScreen(source: Bitmap?, onBack: () -> Unit, onSave: (Bitmap) -> Unit) {
    BackHandler { onBack() }
    val initial = remember(source) { source?.copy(Bitmap.Config.ARGB_8888, true) }
    var current by remember(source) { mutableStateOf(initial) }
    var restoreSource by remember(source) { mutableStateOf<Bitmap?>(initial?.copy(Bitmap.Config.ARGB_8888, true)) }
    var undoStack by remember(source) { mutableStateOf(emptyList<Bitmap>()) }
    var redoStack by remember(source) { mutableStateOf(emptyList<Bitmap>()) }
    var filter by remember { mutableStateOf(PhotoStudioProcessor.Filter.ORIGINAL) }
    var tolerance by remember { mutableIntStateOf(34) }
    var brushSize by remember { mutableIntStateOf(42) }
    var brushMode by remember { mutableStateOf(BrushMode.REMOVE) }
    var showOriginal by remember { mutableStateOf(false) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    var strokeStart by remember { mutableStateOf<Bitmap?>(null) }

    fun commit(next: Bitmap) {
        current?.let { undoStack = undoStack + it.copy(Bitmap.Config.ARGB_8888, true) }
        redoStack = emptyList()
        current = next
    }
    fun undo() {
        val previous = undoStack.lastOrNull() ?: return
        current?.let { redoStack = redoStack + it.copy(Bitmap.Config.ARGB_8888, true) }
        undoStack = undoStack.dropLast(1)
        current = previous
    }
    fun redo() {
        val next = redoStack.lastOrNull() ?: return
        current?.let { undoStack = undoStack + it.copy(Bitmap.Config.ARGB_8888, true) }
        redoStack = redoStack.dropLast(1)
        current = next
    }
    fun pointInBitmap(offset: Offset, bitmap: Bitmap): PointF {
        val scale = min(previewSize.width.toFloat() / bitmap.width, previewSize.height.toFloat() / bitmap.height).coerceAtLeast(.0001f)
        val left = (previewSize.width - bitmap.width * scale) / 2f
        val top = (previewSize.height - bitmap.height * scale) / 2f
        return PointF(((offset.x - left) / scale).coerceIn(0f, bitmap.width.toFloat()), ((offset.y - top) / scale).coerceIn(0f, bitmap.height.toFloat()))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.photo_studio)) },
                navigationIcon = { IconButton(onClick = onBack) { Text("‹", style = MaterialTheme.typography.headlineLarge) } },
                actions = {
                    IconButton(onClick = ::undo, enabled = undoStack.isNotEmpty()) { Icon(Icons.Default.Undo, "Undo") }
                    IconButton(onClick = ::redo, enabled = redoStack.isNotEmpty()) { Icon(Icons.Default.Redo, "Redo") }
                    IconButton(onClick = { current?.let(onSave) }, enabled = current != null) { Icon(Icons.Default.Save, "Save") }
                }
            )
        },
        bottomBar = {
            Surface(shadowElevation = 8.dp) {
                Button(onClick = { current?.let(onSave) }, enabled = current != null, modifier = Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Default.Check, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.photo_studio_save))
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            Box(
                Modifier.fillMaxWidth().weight(1f).padding(vertical = 12.dp)
                    .background(Color(0xFFE8EAF0), RoundedCornerShape(20.dp))
                    .onSizeChanged { previewSize = it }
                    .pointerInput(current, brushMode, brushSize, previewSize) {
                        detectDragGestures(
                            onDragStart = { strokeStart = current?.copy(Bitmap.Config.ARGB_8888, true) },
                            onDragEnd = {
                                strokeStart?.let { start -> undoStack = undoStack + start; redoStack = emptyList() }
                                strokeStart = null
                            },
                            onDragCancel = { strokeStart?.let { current = it }; strokeStart = null },
                            onDrag = { change, _ ->
                                change.consume()
                                val bitmap = current ?: return@detectDragGestures
                                val point = pointInBitmap(change.position, bitmap)
                                current = PhotoStudioProcessor.applyBrush(bitmap, restoreSource, point.x, point.y, brushSize * bitmap.width / previewSize.width.coerceAtLeast(1).toFloat(), brushMode == BrushMode.RESTORE)
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                val preview = if (showOriginal) source else current
                if (preview != null) Image(preview.asImageBitmap(), "Preview", Modifier.fillMaxSize().padding(12.dp), contentScale = ContentScale.Fit)
                else Text("Import a photo to start")
                IconButton(onClick = { showOriginal = !showOriginal }, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = .9f), RoundedCornerShape(50))) {
                    Icon(if (showOriginal) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Before / after")
                }
            }
            Text("Magic filters", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PhotoStudioProcessor.Filter.entries.forEach { item ->
                    FilterChip(selected = filter == item, onClick = { filter = item; current?.let { commit(PhotoStudioProcessor.applyFilter(it, item)) } }, label = { Text(item.label) }, leadingIcon = if (filter == item) ({ Icon(Icons.Default.AutoFixHigh, null) }) else null)
                }
            }
            Text(stringResource(R.string.photo_studio_background), style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                FilterChip(selected = false, onClick = { current?.let { restoreSource = it.copy(Bitmap.Config.ARGB_8888, true); commit(PhotoStudioProcessor.removeBackground(it, tolerance)) } }, label = { Text("Auto remove") }, leadingIcon = { Icon(Icons.Default.ContentCut, null) })
                Text("Edge", Modifier.padding(start = 10.dp))
                Slider(value = tolerance.toFloat(), onValueChange = { tolerance = it.toInt() }, valueRange = 10f..90f, modifier = Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = brushMode == BrushMode.REMOVE, onClick = { brushMode = BrushMode.REMOVE }, label = { Text("Brush remove") }, leadingIcon = { Icon(Icons.Default.Brush, null) })
                FilterChip(selected = brushMode == BrushMode.RESTORE, onClick = { brushMode = BrushMode.RESTORE }, label = { Text("Brush restore") }, leadingIcon = { Icon(Icons.Default.Restore, null) })
                Text("Size", Modifier.align(Alignment.CenterVertically))
                Slider(value = brushSize.toFloat(), onValueChange = { brushSize = it.toInt() }, valueRange = 12f..120f, modifier = Modifier.width(140.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Undoable brush strokes", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { initial?.let { current = it.copy(Bitmap.Config.ARGB_8888, true); undoStack = emptyList(); redoStack = emptyList(); restoreSource = initial.copy(Bitmap.Config.ARGB_8888, true) } }) { Text("Reset") }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
