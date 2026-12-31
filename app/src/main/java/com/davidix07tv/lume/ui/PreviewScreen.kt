package com.davidix07tv.lume.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.davidix07tv.lume.core.CapturePreset
import com.davidix07tv.lume.data.DecodedImage
import com.davidix07tv.lume.ui.theme.LumeAmber
import com.davidix07tv.lume.ui.theme.LumeBackground
import com.davidix07tv.lume.ui.theme.LumeMuted
import com.davidix07tv.lume.ui.theme.LumeText

@Composable
fun PreviewScreen(viewModel: LumeViewModel) {
    val selected by viewModel.selectedPhoto.collectAsStateWithLifecycle()
    val photo = selected ?: return
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LumeBackground)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            CircularControl(LumeIcon.CLOSE, "Chiudi anteprima", onClick = viewModel::closePhoto, sizeDp = 42)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("ANTEPRIMA", color = LumeMuted, fontSize = 11.sp, letterSpacing = 2.sp)
                Text(
                    "Spot Score ${photo.meta.score}",
                    color = LumeAmber, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                )
            }
            CircularControl(
                LumeIcon.COMPARE, "Confronta prima e dopo",
                onClick = { viewModel.setCompare(!photo.showCompare) },
                active = photo.showCompare, sizeDp = 42
            )
        }
        Spacer(Modifier.height(12.dp))

        // Stampa: cornice chiara attorno alla foto 4:5.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFFEDEAE2))
                .padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            ComparisonImage(
                original = photo.original,
                enhanced = photo.enhanced,
                showCompare = photo.showCompare,
                split = photo.compareSplit,
                onSplit = viewModel::setCompareSplit,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(3.dp))
            )
        }

        if (photo.showCompare) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Prima", color = LumeMuted, fontSize = 12.sp)
                Text("Dopo", color = LumeAmber, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CapturePreset.entries.forEach { preset ->
                val active = photo.meta.presetId == preset.id
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) LumeAmber else Color(0xFF1F2531))
                        .clickable { viewModel.setPreset(preset) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        preset.label,
                        color = if (active) LumeBackground else LumeText,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularControl(LumeIcon.DELETE, "Elimina", onClick = viewModel::deleteSelectedPhoto, sizeDp = 46)
            CircularControl(LumeIcon.SETTINGS, "Dettagli", onClick = { viewModel.openSheet(LumeSheet.DETAILS) }, sizeDp = 46)
            PillButton("Salva in galleria", onClick = viewModel::saveSelectedPhoto, filled = true)
            CircularControl(LumeIcon.SHARE, "Condividi", onClick = { viewModel.shareSelectedPhoto(context) }, sizeDp = 46)
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun ComparisonImage(
    original: DecodedImage,
    enhanced: DecodedImage,
    showCompare: Boolean,
    split: Float,
    onSplit: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val before = remember(original) { original.toBitmap() }
    val after = remember(enhanced) { enhanced.toBitmap() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.8f)
            .pointerInput(showCompare) {
                if (!showCompare) return@pointerInput
                detectHorizontalDragGestures { change, _ ->
                    onSplit(change.position.x / size.width.toFloat())
                }
            }
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            drawImage(after, dstOffset = androidx.compose.ui.unit.IntOffset.Zero, dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), h.toInt()))
            if (showCompare) {
                clipRect(left = 0f, top = 0f, right = w * split, bottom = h) {
                    drawImage(before, dstOffset = androidx.compose.ui.unit.IntOffset.Zero, dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), h.toInt()))
                }
                val x = w * split
                drawLine(
                    color = Color.White,
                    start = androidx.compose.ui.geometry.Offset(x, 0f),
                    end = androidx.compose.ui.geometry.Offset(x, h),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }
        if (showCompare) {
            Text(
                "PRIMA", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                    .background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 3.dp)
            )
            Text(
                "DOPO", color = LumeAmber, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)
                    .background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
    }
}

private fun DecodedImage.toBitmap(): androidx.compose.ui.graphics.ImageBitmap {
    val bmp = Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888)
    return bmp.asImageBitmap()
}
