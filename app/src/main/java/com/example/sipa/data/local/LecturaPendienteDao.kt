package com.example.sipa.data.local


import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LecturaPendienteDao {

    @Insert
    suspend fun insertar(lectura: LecturaPendiente): Long

    @Query("SELECT * FROM lecturas_pendientes ORDER BY timestamp ASC LIMIT :limite")
    suspend fun obtenerPendientes(limite: Int = 50): List<LecturaPendiente>

    @Query("DELETE FROM lecturas_pendientes WHERE id = :id")
    suspend fun borrar(id: Long)

    @Query("UPDATE lecturas_pendientes SET intentos = intentos + 1 WHERE id = :id")
    suspend fun incrementarIntento(id: Long)

    @Query("SELECT COUNT(*) FROM lecturas_pendientes")
    fun contarPendientesFlow(): Flow<Int>

    @Query("SELECT COUNT(*) FROM lecturas_pendientes")
    suspend fun contarPendientes(): Int
}