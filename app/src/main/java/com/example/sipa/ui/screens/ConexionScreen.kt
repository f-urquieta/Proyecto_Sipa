package com.example.sipa.ui.screens


import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sipa.ble.BleState
import com.example.sipa.ui.PedirPermisosBle
import com.example.sipa.ui.SipaViewModel
import com.example.sipa.ui.SipaViewModel.Companion.factory

@Composable
fun ConexionScreen(
    houseId: String,
    vm: SipaViewModel = viewModel(
        factory = SipaViewModel.factory(LocalContext.current.applicationContext, houseId))

) {
    val estado by vm.bleState.collectAsStateWithLifecycle()
    val ldr    by vm.ldr.collectAsStateWithLifecycle()
    val leds   by vm.leds.collectAsStateWithLifecycle()
    val pendientes by vm.pendientes.collectAsStateWithLifecycle()

    Text(
        if (pendientes == 0) "✓ Todo sincronizado"
        else "⚠ $pendientes lecturas pendientes de sincronizar",
        style = MaterialTheme.typography.bodyMedium
    )

    OutlinedButton(onClick = { vm.sincronizarAhora() }) {
        Text("Sincronizar ahora")
    }

    var permisosOk by remember { mutableStateOf(false) }
    if (!permisosOk) {
        PedirPermisosBle { permisosOk = true }
        return
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Estado: ${estado::class.simpleName}", style = MaterialTheme.typography.titleMedium)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.conectar() }, enabled = estado !is BleState.Connected) {
                Text("Conectar")
            }
            OutlinedButton(onClick = { vm.desconectar() }, enabled = estado is BleState.Connected) {
                Text("Desconectar")
            }
        }

        if (estado !is BleState.Connected) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFCDD2)), // Rojo suave
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "⚠️ Dispositivo desconectado. Los comandos están deshabilitados. La app intentará reconectarse automáticamente.",
                    color = Color(0xFFB71C1C),
                    modifier = Modifier.padding(12.dp),
                    fontSize = 12.sp
                )
            }
        }

        Text("Estado: ${estado::class.simpleName}", style = MaterialTheme.typography.titleMedium)

        Button(onClick = { vm.leerLdr() }, enabled = estado is BleState.Connected) {
            Text("Leer LDR")
        }
        Text("LDR: ${ldr ?: "—"}", style = MaterialTheme.typography.headlineMedium)

        Divider()

        leds.forEachIndexed { i, on ->
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("LED ${i + 1}")
                Switch(
                    checked = on,
                    onCheckedChange = { vm.alternarLed(i) },
                    enabled = estado is BleState.Connected
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.todosLosLeds(true) }, enabled = estado is BleState.Connected) {
                Text("Todos ON")
            }
            OutlinedButton(onClick = { vm.todosLosLeds(false) }, enabled = estado is BleState.Connected) {
                Text("Todos OFF")
            }
        }
    }
}