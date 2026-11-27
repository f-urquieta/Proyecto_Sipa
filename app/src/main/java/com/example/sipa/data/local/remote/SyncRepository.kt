package com.example.sipa.data.remote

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
        private const val COLECCION = "lecturas"          // ← CAMBIAR si usas otra
        private const val MAX_INTENTOS = 5
        private const val TAG = "SyncRepository"
    }

    /** Guarda una lectura localmente (SIEMPRE, aunque no haya internet). */
    suspend fun guardarLectura(sensor: String, valor: Int) {
        val lectura = LecturaPendiente(
            sensor = sensor,
            valor = valor,
            usuario = auth.currentUser?.uid
        )
        dao.insertar(lectura)
        Log.d(TAG, "Lectura guardada localmente: $sensor=$valor (id=${lectura.id})")
    }

    /** Número de lecturas pendientes de sincronizar (para mostrar en UI). */
    fun pendientesFlow(): Flow<Int> = dao.contarPendientesFlow()

    /**
     * Intenta sincronizar todo lo pendiente con Firestore.
     * Devuelve cuántas se sincronizaron con éxito.
     */
    suspend fun sincronizar(): Int {
        val pendientes = dao.obtenerPendientes(limite = 50)
        if (pendientes.isEmpty()) return 0

        val uid = auth.currentUser?.uid
        if (uid == null) {
            Log.w(TAG, "Sin usuario autenticado; no se sincroniza")
            return 0
        }

        var enviadas = 0
        for (lectura in pendientes) {
            try {
                // Usar el id de Room como ID de documento = idempotencia
                val data = mapOf(
                    "sensor"      to lectura.sensor,
                    "valor"       to lectura.valor,
                    "timestamp"   to lectura.timestamp,
                    "dispositivo" to lectura.dispositivo,
                    "usuario"     to uid
                )
                firestore.collection(COLECCION)
                    .document(lectura.id.toString())
                    .set(data)
                    .await()

                // Solo si Firestore confirma, borramos local
                dao.borrar(lectura.id)
                enviadas++
            } catch (e: Exception) {
                Log.w(TAG, "Fallo al enviar id=${lectura.id}: ${e.message}")
                dao.incrementarIntento(lectura.id)
                // Si ya falló muchas veces, detenemos este batch (probablemente sin red)
                if (lectura.intentos + 1 >= MAX_INTENTOS) break
            }
        }
        Log.d(TAG, "Sincronizadas $enviadas de ${pendientes.size}")
        return enviadas
    }
}