package com.davidix07tv.lume.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.davidix07tv.lume.ui.theme.LumeText
import kotlinx.coroutines.delay

@Composable
fun LumeApp(
    viewModel: LumeViewModel,
    permissionGranted: Boolean,
    onRequestPermission: () -> Unit
) {
    val selected by viewModel.selectedPhoto.collectAsStateWithLifecycle()
    val toast by viewModel.toast.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize()) {
        if (selected != null) {
            PreviewScreen(viewModel)
        } else {
            CameraScreen(viewModel, permissionGranted, onRequestPermission)
        }
        LumeSheets(viewModel)

        if (toast != null) {
            val message = toast
            LaunchedEffect(message) {
                delay(2200L)
                viewModel.clearToast()
            }
            Text(
                text = message.orEmpty(),
                color = LumeText,
                fontSize = 13.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 72.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xEE1F2531))
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            )
        }
    }
}
