package com.davidix07tv.lume.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.camera.view.PreviewView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.davidix07tv.lume.core.GuidancePhase
import com.davidix07tv.lume.core.NormRect
import com.davidix07tv.lume.ui.theme.LumeAmber
import com.davidix07tv.lume.ui.theme.LumeBackground
import com.davidix07tv.lume.ui.theme.LumeFilmYellow
import com.davidix07tv.lume.ui.theme.LumeMuted
import com.davidix07tv.lume.ui.theme.LumeText

@Composable
fun CameraScreen(
    viewModel: LumeViewModel,
    permissionGranted: Boolean,
    onRequestPermission: () -> Unit
) {
    val ui by viewModel.cameraUi.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var gestureSize by remember { mutableStateOf(IntSize.Zero) }
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragCurrent by remember { mutableStateOf<Offset?>(null) }
    val drawingFrame: NormRect? =
        if (dragStart != null && dragCurrent != null && gestureSize.width > 0 && gestureSize.height > 0) {
            normRectFromDrag(
                dragStart!!, dragCurrent!!,
                gestureSize.width.toFloat(), gestureSize.height.toFloat()
            )
        } else {
            null
        }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LumeBackground)
    ) {
        if (permissionGranted) {
            AndroidView(
                modifier = Modifier.matchParentSize(),
                factory = { ctx -> PreviewView(ctx) },
                update = { view -> viewModel.attachCamera(view, lifecycleOwner) }
            )
        } else {
            PermissionPanel(onRequestPermission)
        }

        // Tap-to-focus e pinch-to-zoom sul mirino reale.
        Box(
            modifier = Modifier
                .matchParentSize()
                .onSizeChanged { gestureSize = it }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        viewModel.focusAt(
                            offset.x / size.width.toFloat(),
                            offset.y / size.height.toFloat()
                        )
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, pinch, _ ->
                        if (pinch != 1f) viewModel.zoomBy((pinch - 1f) * 2f)
                    }
                }
                .pointerInput(Unit) {
                    // Trascina per disegnare la tua cornice (stile Framed).
                    detectDragGestures(
                        onDragStart = { offset ->
                            dragStart = offset
                            dragCurrent = offset
                        },
                        onDrag = { change, _ ->
                            dragCurrent = change.position
                            change.consume()
                        },
                        onDragEnd = {
                            val a = dragStart
                            val b = dragCurrent
                            if (a != null && b != null && size.width > 0 && size.height > 0) {
                                viewModel.setCustomFrame(
                                    normRectFromDrag(
                                        a, b,
                                        size.width.toFloat(), size.height.toFloat()
                                    )
                                )
                            }
                            dragStart = null
                            dragCurrent = null
                        },
                        onDragCancel = {
                            dragStart = null
                            dragCurrent = null
                        }
                    )
                }
        )

        ViewfinderOverlays(
            guidance = ui.guidance,
            showGrid = ui.showGrid,
            showLevel = ui.showLevel,
            scanFrame = ui.scanFrame,
            customFrame = ui.customFrame,
            drawingFrame = drawingFrame,
            onClearCustomFrame = viewModel::clearCustomFrame
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.width(62.dp))
            if (ui.zoom > 1.02f) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xCC10141C))
                        .border(1.dp, LumeAmber.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "%.1f×".format(ui.zoom),
                        color = LumeAmber,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "1×",
                        color = LumeMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.clickable { viewModel.setZoom(1f) }
                    )
                }
            } else {
                Text(
                    "LUME",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularControl(
                    LumeIcon.SETTINGS, "Impostazioni",
                    onClick = { viewModel.openSheet(LumeSheet.SETTINGS) },
                    sizeDp = 42
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (permissionGranted) {
                ZoomPills(
                    currentZoom = ui.zoom,
                    suggestedZoom = ui.guidance.suggestedZoom,
                    onSelect = viewModel::setZoom
                )
                Spacer(Modifier.height(12.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularControl(
                    LumeIcon.GALLERY, "Galleria",
                    onClick = { viewModel.openSheet(LumeSheet.GALLERY) },
                    sizeDp = 46
                )
                ScanButton(onClick = viewModel::scan)
                ShutterButton(
                    ready = ui.guidance.phase == GuidancePhase.READY,
                    capturing = ui.capturing,
                    onClick = viewModel::capture
                )
                CircularControl(
                    icon = LumeIcon.FLIP,
                    contentDescription = "Ruota fotocamera",
                    onClick = viewModel::flipCamera,
                    sizeDp = 46
                )
                CircularControl(
                    LumeIcon.GRID, "Griglia a terzi",
                    onClick = { viewModel.setGrid(!ui.showGrid) },
                    active = ui.showGrid, sizeDp = 46
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularControl(
                    LumeIcon.TORCH, "Torcia",
                    onClick = viewModel::toggleTorch,
                    active = ui.torch, sizeDp = 40
                )
                CircularControl(
                    LumeIcon.LEVEL, "Livella",
                    onClick = { viewModel.setLevel(!ui.showLevel) },
                    active = ui.showLevel, sizeDp = 40
                )
                if (ui.autoZooming) {
                    Text(
                        "Zoom automatico…",
                        color = LumeFilmYellow, fontSize = 12.sp, fontWeight = FontWeight.Medium
                    )
                } else if (ui.scanCount > 0) {
                    Text(
                        "✦ ${ui.scanCount}",
                        color = LumeMuted, fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ShutterButton(ready: Boolean, capturing: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(76.dp)
            .clip(CircleShape)
            .border(3.dp, if (ready) LumeFilmYellow else Color.White, CircleShape)
            .padding(5.dp)
            .clip(CircleShape)
            .background(if (capturing) LumeMuted else if (ready) LumeFilmYellow else Color.White)
            .clickable(enabled = !capturing, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (ready) {
            LumeIcon(LumeIcon.CHECK, Modifier.size(28.dp), LumeBackground)
        }
    }
}

/** Pulsante ✦ giallo: avvia la scansione che trova la cornice migliore. */
@Composable
private fun ScanButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(LumeFilmYellow)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        LumeIcon(LumeIcon.SCAN, Modifier.size(30.dp), Color(0xFF171106))
    }
}

/** Pill di zoom 1×/2×/3×/4×: la pill suggerita dall'analisi resta evidenziata. */
@Composable
private fun ZoomPills(currentZoom: Float, suggestedZoom: Float, onSelect: (Float) -> Unit) {
    val pills = listOf(1f, 2f, 3f, 4f)
    val suggestedPill = pills.minByOrNull { kotlin.math.abs(it - suggestedZoom) }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xB310141C))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        pills.forEach { z ->
            val isCurrent = kotlin.math.abs(z - currentZoom) < 0.26f
            val isSuggested = z == suggestedPill && suggestedZoom > 1.15f && !isCurrent
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isCurrent) LumeFilmYellow else Color.Transparent)
                    .then(
                        if (isSuggested) {
                            Modifier.border(1.5.dp, LumeFilmYellow, RoundedCornerShape(999.dp))
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelect(z) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${z.toInt()}×",
                    color = when {
                        isCurrent -> Color(0xFF171106)
                        isSuggested -> LumeFilmYellow
                        else -> Color.White.copy(alpha = 0.85f)
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

private fun normRectFromDrag(a: Offset, b: Offset, w: Float, h: Float): NormRect {
    val x0 = (minOf(a.x, b.x) / w).coerceIn(0f, 1f)
    val x1 = (maxOf(a.x, b.x) / w).coerceIn(0f, 1f)
    val y0 = (minOf(a.y, b.y) / h).coerceIn(0f, 1f)
    val y1 = (maxOf(a.y, b.y) / h).coerceIn(0f, 1f)
    return NormRect(x0, y0, x1 - x0, y1 - y0)
}

@Composable
private fun PermissionPanel(onRequestPermission: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        LumeIcon(LumeIcon.SHUTTER, Modifier.size(72.dp), LumeAmber)
        Spacer(Modifier.height(22.dp))
        Text(
            "Lume ha bisogno della fotocamera",
            color = LumeText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Le immagini restano sul tuo dispositivo. Nessun upload, nessun tracciamento, nessun permesso Internet.",
            color = LumeMuted, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 20.sp
        )
        Spacer(Modifier.height(28.dp))
        PillButton("Consenti fotocamera", onRequestPermission, filled = true)
    }
}
