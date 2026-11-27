package com.example.sipa.data.local


import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "lecturas_pendientes")
data class LecturaPendiente(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sensor: String,
    val valor: Int,
    val timestamp: Long = System.currentTimeMillis(),
    val dispositivo: String = "SIPA-R4",
    val usuario: String? = null,     // uid de FirebaseAuth
    val intentos: Int = 0
)