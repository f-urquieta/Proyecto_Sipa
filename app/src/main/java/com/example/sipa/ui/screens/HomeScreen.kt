package com.example.sipa.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.sipa.ui.theme.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

data class Luz(
    val id: String = "",
    val nombre: String = "",
    val habitacion: String = "",
    val encendida: Boolean = false,
    val intensidad: Int = 0,
    val horaApagado: String = ""
)

@Composable
fun HomeScreen(
    navController: NavController,
    lightViewModel: LightViewModel // ViewModel compartido
) {
    val db = FirebaseFirestore.getInstance()
    val auth = FirebaseAuth.getInstance()

    val isHardwareConnected by lightViewModel.isConnected.collectAsState()
    val isHardwareLightOn by lightViewModel.isLightOn.collectAsState()

    var houseId by remember { mutableStateOf<String?>(null) }
    var cargandoHouseId by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val uid = auth.currentUser?.uid
        if (uid != null) {
            db.collection("users").document(uid).get()
                .addOnSuccessListener { document ->
                    if (document.exists()) {
                        houseId = document.getString("houseId")
                    }
                    cargandoHouseId = false
                }
                .addOnFailureListener {
                    cargandoHouseId = false
                }
        } else {
            cargandoHouseId = false
        }
    }

    var luces by remember { mutableStateOf<List<Luz>>(emptyList()) }
    var cargandoLuces by remember { mutableStateOf(true) }

    LaunchedEffect(houseId) {
        if (houseId != null) {
            db.collection("houses").document(houseId!!)
                .collection("lights")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        cargandoLuces = false
                        return@addSnapshotListener
                    }
                    if (snapshot != null) {
                        luces = snapshot.documents.map { doc ->
                            Luz(
                                id = doc.id,
                                nombre = doc.getString("name") ?: "",
                                habitacion = doc.getString("room") ?: "",
                                encendida = doc.getBoolean("isOn") ?: false,
                                intensidad = when (val valor = doc.get("brightness")) {
                                    is Long -> valor.toInt()
                                    is Int -> valor
                                    is String -> valor.toIntOrNull() ?: 0
                                    else -> 0
                                },
                                horaApagado = doc.getString("scheduleOff") ?: ""
                            )
                        }
                        cargandoLuces = false
                    }
                }
        }
    }

    // 🔥 FUNCIÓN MODIFICADA: Envía comando al hardware y actualiza Firebase
    fun toggleLuz(luz: Luz) {
        val currentHouseId = houseId ?: return
        val nuevoEstado = !luz.encendida
        val houseRef = db.collection("houses").document(currentHouseId)
        val lightRef = houseRef.collection("lights").document(luz.id)

        // 🔥 Si el hardware está conectado, enviamos el comando físico
        if (isHardwareConnected && luz.id == lightViewModel.currentEditingLightId) {
            if (nuevoEstado) {
                lightViewModel.sendCommand("ON") // Enciende el LED físico
            } else {
                lightViewModel.sendCommand("OFF") // Apaga el LED físico
            }
        }

        // Actualizamos Firebase (para que la tarjeta cambie de color visualmente)
        db.runBatch { batch ->
            batch.update(lightRef, mapOf(
                "isOn" to nuevoEstado,
                "lastUpdated" to FieldValue.serverTimestamp(),
                "updatedBy" to auth.currentUser?.uid
            ))

            val historyRef = houseRef.collection("history").document()
            batch.set(historyRef, mapOf(
                "lightId" to luz.id,
                "lightName" to luz.nombre,
                "action" to if (nuevoEstado) "encendido" else "apagado",
                "oldValue" to if (luz.encendida) "Encendida" else "Apagada",
                "newValue" to if (nuevoEstado) "Encendida" else "Apagada",
                "timestamp" to FieldValue.serverTimestamp(),
                "performedBy" to auth.currentUser?.uid
            ))
        }
    }

    fun updateIntensidad(luz: Luz, nuevaIntensidad: Int) {
        val currentHouseId = houseId ?: return
        if (nuevaIntensidad == luz.intensidad) return

        val houseRef = db.collection("houses").document(currentHouseId)
        val lightRef = houseRef.collection("lights").document(luz.id)

        db.runBatch { batch ->
            batch.update(lightRef, mapOf(
                "brightness" to nuevaIntensidad,
                "lastUpdated" to FieldValue.serverTimestamp(),
                "updatedBy" to auth.currentUser?.uid
            ))

            val historyRef = houseRef.collection("history").document()
            batch.set(historyRef, mapOf(
                "lightId" to luz.id,
                "lightName" to luz.nombre,
                "action" to "intensidad_cambiada",
                "oldValue" to "${luz.intensidad}%",
                "newValue" to "${nuevaIntensidad}%",
                "timestamp" to FieldValue.serverTimestamp(),
                "performedBy" to auth.currentUser?.uid
            ))
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SipaBackground)
                .padding(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Mi casa", fontWeight = FontWeight.Bold, color = SipaTextDark)
                    Text("Madrid · Europe/Madrid · UTC+02:00", color = SipaTextLight, fontSize = 12.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            if (houseId != null) {
                                navController.navigate("conexion_arduino/$houseId")
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bluetooth,
                            contentDescription = "Conectar Arduino",
                            tint = if (isHardwareConnected) SipaGold else SipaTextLight
                        )
                    }

                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Ajustes",
                        tint = SipaTextDark,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            val encendidas = luces.count { it.encendida }
            Text("Buenas noches", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = SipaTextDark)
            Text("$encendidas luces encendidas", color = SipaGold, fontWeight = FontWeight.Bold)
            Text("${luces.size - encendidas} luces apagadas", color = SipaTextLight, fontSize = 12.sp)

            Spacer(modifier = Modifier.height(16.dp))

            if (cargandoHouseId || cargandoLuces) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = SipaGold)
                }
            } else if (houseId == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No se encontró una casa asociada a tu cuenta.", color = SipaTextLight)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    items(luces) { luz ->
                        LightCard(
                            luz = luz,
                            onToggle = { toggleLuz(luz) },
                            onIntensidadChange = { nueva -> updateIntensidad(luz, nueva) },
                            onClick = { navController.navigate("edit_schedule/${luz.id}") }
                        )
                    }
                }
            }

            // Bottom Navigation
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Home, contentDescription = "Mi casa", tint = SipaGold)
                    Text("Mi casa", fontSize = 12.sp, color = SipaGold)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { navController.navigate("history") }
                ) {
                    Icon(Icons.Default.DateRange, contentDescription = "Historial", tint = SipaTextLight)
                    Text("Historial", fontSize = 12.sp, color = SipaTextLight)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { navController.navigate("settings") }
                ) {
                    Icon(Icons.Default.Settings, contentDescription = "Ajustes", tint = SipaTextLight)
                    Text("Ajustes", fontSize = 12.sp, color = SipaTextLight)
                }
            }
        }

        FloatingActionButton(
            onClick = { navController.navigate("add_lights") },
            containerColor = SipaGold,
            contentColor = SipaWhite,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 80.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "Añadir luces")
        }
    }
}

@Composable
fun LightCard(
    luz: Luz,
    onToggle: () -> Unit,
    onIntensidadChange: (Int) -> Unit,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.clickable { onClick() },
        colors = CardDefaults.cardColors(
            containerColor = if (luz.encendida) SipaGoldLight else SipaWhite
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Lightbulb,
                    contentDescription = null,
                    tint = if (luz.encendida) SipaGold else SipaTextLight
                )
                Switch(
                    checked = luz.encendida,
                    onCheckedChange = { onToggle() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = SipaGold,
                        checkedTrackColor = SipaGoldLight
                    )
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(luz.nombre, fontWeight = FontWeight.Bold, color = SipaTextDark, fontSize = 14.sp)
            Text(luz.habitacion, color = SipaTextLight, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                if (luz.encendida) "${luz.intensidad} %" else "Apagada",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = if (luz.encendida) SipaTextDark else SipaTextLight
            )
            LinearProgressIndicator(
                progress = { if (luz.encendida) luz.intensidad / 100f else 0f },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                color = SipaGold,
                trackColor = SipaWhite
            )

            if (luz.encendida) {
                Slider(
                    value = luz.intensidad.toFloat(),
                    onValueChange = { onIntensidadChange(it.toInt()) },
                    valueRange = 0f..100f,
                    steps = 19,
                    modifier = Modifier.height(32.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = SipaGold,
                        activeTrackColor = SipaGold,
                        inactiveTrackColor = SipaWhite
                    )
                )
            }

            Text(luz.horaApagado, fontSize = 12.sp, color = SipaTextLight)
        }
    }
}