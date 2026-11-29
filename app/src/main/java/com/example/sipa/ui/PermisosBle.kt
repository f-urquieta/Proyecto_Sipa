package com.example.sipa.ui


import android.Manifest
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun PedirPermisosBle(onConcedidos: () -> Unit) {
    val permisos = if (Build.VERSION.SDK_INT >= 31) {
        listOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT
        )
    } else {
        listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    val state = rememberMultiplePermissionsState(permisos) { resultado ->
        if (resultado.values.all { it }) onConcedidos()
    }
    LaunchedEffect(Unit) {
        if (!state.allPermissionsGranted) state.launchMultiplePermissionRequest()
        else onConcedidos()
    }
}