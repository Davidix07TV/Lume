package com.davidix07tv.lume.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.davidix07tv.lume.BuildConfig
import com.davidix07tv.lume.core.CapturePreset
import com.davidix07tv.lume.ui.theme.LumeAmber
import com.davidix07tv.lume.ui.theme.LumeMuted
import com.davidix07tv.lume.ui.theme.LumeSurface
import com.davidix07tv.lume.ui.theme.LumeText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LumeSheets(viewModel: LumeViewModel) {
    val sheet by viewModel.sheet.collectAsStateWithLifecycle()
    if (sheet == LumeSheet.NONE) return
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = viewModel::closeSheet,
        sheetState = state,
        containerColor = LumeSurface
    ) {
        when (sheet) {
            LumeSheet.PRESET -> PresetSheet(viewModel)
            LumeSheet.SETTINGS -> SettingsSheet(viewModel)
            LumeSheet.GALLERY -> GallerySheet(viewModel)
            LumeSheet.DETAILS -> DetailsSheet(viewModel)
            LumeSheet.NONE -> Unit
        }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetSheet(viewModel: LumeViewModel) {
    Column {
        Text("Preset di miglioramento", color = LumeText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CapturePreset.entries.forEach { item ->
                PillButton(
                    text = item.label,
                    onClick = {
                        viewModel.setPreset(item)
                        viewModel.closeSheet()
                    },
                    filled = item == viewModel.preset
                )
            }
        }
    }
}

@Composable
private fun SettingsSheet(viewModel: LumeViewModel) {
    val ui by viewModel.cameraUi.collectAsStateWithLifecycle()
    Column {
        Text("Impostazioni", color = LumeText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(8.dp))
        SettingRow("Zoom automatico sul soggetto", enabled = ui.autoZoom, onToggle = viewModel::setAutoZoom)
        Text(
            "Tocca ✦ per cercare la cornice migliore, oppure trascina sul mirino per disegnare la tua.",
            color = LumeMuted, fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        SettingRow("Griglia a terzi", enabled = ui.showGrid, onToggle = viewModel::setGrid)
        SettingRow("Livella orizzonte", enabled = ui.showLevel, onToggle = viewModel::setLevel)
        SettingRow("Vibrazione quando pronto", enabled = ui.haptic, onToggle = viewModel::setHaptic)
        Spacer(Modifier.height(6.dp))
        SectionLabel("PRESET ATTIVO")
        FlowRowPresetChooser(viewModel)
        Spacer(Modifier.height(6.dp))
        SectionLabel("MOTORI")
        Text(
            "Analisi: ${BuildConfig.SCENE_ANALYZER_ID} · Miglioramento: ${BuildConfig.IMAGE_ENHANCER_ID}",
            color = LumeMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Lume ${BuildConfig.VERSION_NAME} · on-device · AGPL-3.0",
            color = LumeMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowPresetChooser(viewModel: LumeViewModel) {
    androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CapturePreset.entries.forEach { item ->
            PillButton(item.label, onClick = { viewModel.setPreset(item) }, filled = item == viewModel.preset)
        }
    }
}

@Composable
private fun GallerySheet(viewModel: LumeViewModel) {
    val gallery by viewModel.gallery.collectAsStateWithLifecycle()
    Column {
        Text("Galleria Lume", color = LumeText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(8.dp))
        if (gallery.isEmpty()) {
            Text("Nessuna foto salvata in Lume", color = LumeMuted, fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.height(320.dp).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(gallery, key = { it.id }) { meta ->
                    val bytes = remember(meta.id) { viewModel.loadThumb(meta.id) }
                    val bitmap = remember(bytes) {
                        bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    }
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF222834))
                            .clickable { viewModel.openPhoto(meta.id) }
                    ) {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "Foto ${meta.id}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                        }
                        Text(
                            "${meta.score}", color = LumeAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                                .background(Color(0xAA000000), RoundedCornerShape(4.dp))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailsSheet(viewModel: LumeViewModel) {
    val photo by viewModel.selectedPhoto.collectAsStateWithLifecycle()
    val meta = photo?.meta ?: return
    Column {
        Text("Dettagli scatto", color = LumeText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(8.dp))
        SettingRow("Spot Score", "${meta.score}/100")
        SettingRow("Preset", CapturePreset.fromId(meta.presetId).label)
        SettingRow("Suggerimento", meta.hint.ifBlank { "—" })
        SettingRow("Ottica", meta.lens)
        SettingRow("Zoom", "%.2f×".format(meta.zoom))
        SettingRow("Analisi", meta.analyzerVersion)
        SettingRow("Origine", "Fotocamera reale")
    }
}

@Composable
private fun SettingRow(title: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = LumeMuted, fontSize = 14.sp)
        Text(value, color = LumeText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
