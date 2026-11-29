package com.example.sipa.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "lecturas_pendientes")
data class LecturaPendiente(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val houseId: String, // <-- NUEVO: ID de la casa
    val sensor: String,
    val valor: Int,
    val timestamp: Long = System.currentTimeMillis(),
    val dispositivo: String = "SIPA-R4",
    val usuario: String? = null,
    val intentos: Int = 0
)