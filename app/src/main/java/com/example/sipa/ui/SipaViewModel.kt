package com.example.sipa.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.sipa.ble.BleRepository
import com.example.sipa.ble.BleState
import com.example.sipa.data.remote.SyncRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SipaViewModel(
    private val ble: BleRepository,
    private val sync: SyncRepository
) : ViewModel() {

    val bleState: StateFlow<BleState> = ble.state

    private val _ldr = MutableStateFlow<Int?>(null)
    val ldr: StateFlow<Int?> = _ldr.asStateFlow()

    private val _leds = MutableStateFlow(List(3) { false })
    val leds: StateFlow<List<Boolean>> = _leds.asStateFlow()

    private val _ultimoMensaje = MutableStateFlow<String?>(null)
    val ultimoMensaje: StateFlow<String?> = _ultimoMensaje.asStateFlow()

    /** Cuántas lecturas están pendientes de subir a Firestore. */
    val pendientes: StateFlow<Int> = sync.pendientesFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    init {
        viewModelScope.launch {
            ble.incoming.collect { msg ->
                _ultimoMensaje.value = msg
                when {
                    msg.startsWith("LDR:") -> {
                        val v = msg.removePrefix("LDR:").toIntOrNull()
                        if (v != null) {
                            _ldr.value = v
                            // 1) guardar SIEMPRE en local
                            sync.guardarLectura("LDR", v)
                            // 2) intentar subir a Firestore
                            viewModelScope.launch { sync.sincronizar() }
                        }
                    }
                    msg.startsWith("ACK:LED:ALL:") -> {
                        val on = msg.endsWith(":1")
                        _leds.value = List(_leds.value.size) { on }
                    }
                    msg.startsWith("ACK:LED:") -> {
                        val p = msg.split(":")
                        val idx = p.getOrNull(2)?.toIntOrNull()
                        val on  = p.getOrNull(3) == "1"
                        if (idx != null && idx in 1.._leds.value.size) {
                            _leds.value = _leds.value.toMutableList()
                                .also { it[idx - 1] = on }
                        }
                    }
                }
            }
        }
    }

    fun conectar()    = ble.startScanAndConnect()
    fun desconectar() = ble.disconnect()
    fun ping()        = ble.sendCommand("PING")
    fun leerLdr()     = ble.sendCommand("READ:LDR")

    fun alternarLed(i: Int) {
        val nuevo = !_leds.value[i]
        _leds.value = _leds.value.toMutableList().also { it[i] = nuevo }
        ble.sendCommand("LED:${i + 1}:${if (nuevo) 1 else 0}")
    }

    fun todosLosLeds(on: Boolean) =
        ble.sendCommand("LED:ALL:${if (on) 1 else 0}")

    /** Fuerza un intento de sincronización (útil desde un botón "Sincronizar" o al volver a la app). */
    fun sincronizarAhora() = viewModelScope.launch { sync.sincronizar() }

    override fun onCleared() {
        ble.disconnect()
        super.onCleared()
    }

    companion object {
        fun factory(context: Context) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val app = context.applicationContext
                return SipaViewModel(
                    BleRepository(app),
                    SyncRepository(app)
                ) as T
            }
        }
    }
}