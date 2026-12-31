package com.davidix07tv.lume.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.davidix07tv.lume.ui.theme.LumeTheme

class LumeActivity : ComponentActivity() {
    private var permissionGranted by mutableStateOf(false)

    private val requestCamera = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        permissionGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        setContent {
            LumeTheme {
                val vm: LumeViewModel = viewModel()
                LaunchedEffect(permissionGranted) {
                    if (permissionGranted) vm.onPermissionGranted()
                }
                LumeApp(
                    viewModel = vm,
                    permissionGranted = permissionGranted,
                    onRequestPermission = { requestCamera.launch(Manifest.permission.CAMERA) }
                )
            }
        }
    }
}
