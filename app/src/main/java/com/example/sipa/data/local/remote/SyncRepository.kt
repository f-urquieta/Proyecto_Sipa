package com.example.sipa.data.local.remote

import android.content.Context
import android.util.Log
import com.example.sipa.data.local.LecturaPendiente
import com.example.sipa.data.local.SipaDatabase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.tasks.await

class SyncRepository(context: Context) {

    private val db = SipaDatabase.obtener(context)
    private val dao = db.lecturasDao()
    private val firestore = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    companion object {
        private const val MAX_INTENTOS = 5
        private const val TAG = "SyncRepository"
    }

    // AHORA REQUIERE EL houseId
    suspend fun guardarLectura(houseId: String, sensor: String, valor: Int) {
        val lectura = LecturaPendiente(
            houseId = houseId,
            sensor = sensor,
            valor = valor,
            usuario = auth.currentUser?.uid
        )
        dao.insertar(lectura)
        Log.d(TAG, "Lectura guardada local: $sensor=$valor para casa $houseId")
    }

    fun pendientesFlow(): Flow<Int> = dao.contarPendientesFlow()

    suspend fun sincronizar(): Int {
        val pendientes = dao.obtenerPendientes(limite = 50)
        if (pendientes.isEmpty()) return 0

        val uid = auth.currentUser?.uid ?: return 0

        var enviadas = 0
        for (lectura in pendientes) {
            try {
                val data = mapOf(
                    "sensor"      to lectura.sensor,
                    "valor"       to lectura.valor,
                    "timestamp"   to lectura.timestamp,
                    "dispositivo" to lectura.dispositivo,
                    "usuario"     to uid
                )

                // NUEVA RUTA: houses/{houseId}/history/{id}
                firestore.collection("houses")
                    .document(lectura.houseId)
                    .collection("history")
                    .document(lectura.id.toString())
                    .set(data)
                    .await()

                dao.borrar(lectura.id)
                enviadas++
            } catch (e: Exception) {
                Log.w(TAG, "Fallo al enviar id=${lectura.id}: ${e.message}")
                dao.incrementarIntento(lectura.id)
                if (lectura.intentos + 1 >= MAX_INTENTOS) break
            }
        }
        return enviadas
    }
}