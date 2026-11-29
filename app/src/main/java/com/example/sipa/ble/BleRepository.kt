package com.example.sipa.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

sealed class BleState {
    data object Idle : BleState()
    data object Scanning : BleState()
    data object Connecting : BleState()
    data object Connected : BleState()
    data object Reconnecting : BleState()
    data class Error(val msg: String) : BleState()
}

@SuppressLint("MissingPermission")
class BleRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<BleState>(BleState.Idle)
    val state: StateFlow<BleState> = _state

    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val incoming: SharedFlow<String> = _incoming

    private var gatt: BluetoothGatt? = null
    private var autoReconnect = true
    private var attempt = 0

    companion object {
        val SERVICE: UUID = UUID.fromString("19B10000-E8F2-537E-4F6C-D104768A1214")
        val RX: UUID      = UUID.fromString("19B10001-E8F2-537E-4F6C-D104768A1214")
        val TX: UUID      = UUID.fromString("19B10002-E8F2-537E-4F6C-D104768A1214")
        val CCCD: UUID    = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val NAME = "SIPA-R4"
        private const val XOR_KEY = 0xA5
    }

    private val adapter: BluetoothAdapter by lazy {
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }

    // ---------- Escaneo ----------
    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val nombre = result.device.name
            val porUuid = result.scanRecord?.serviceUuids
                ?.any { it.uuid == SERVICE } == true
            if (nombre == NAME || porUuid) {
                adapter.bluetoothLeScanner?.stopScan(this)
                connect(result.device)
            }
        }
        override fun onScanFailed(errorCode: Int) {
            _state.value = BleState.Error("Scan falló: $errorCode")
        }
    }

    fun startScanAndConnect() {
        if (adapter == null) { _state.value = BleState.Error("Sin adaptador BLE"); return }
        if (!adapter.isEnabled) { _state.value = BleState.Error("Bluetooth apagado"); return }
        _state.value = BleState.Scanning
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        adapter.bluetoothLeScanner?.startScan(null, settings, scanCallback)
    }

    // ---------- Conexión ----------
    private fun connect(device: BluetoothDevice) {
        _state.value = BleState.Connecting
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } else {
            @Suppress("DEPRECATION")
            gatt = device.connectGatt(context, false, gattCallback)
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                attempt = 0
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                _state.value = BleState.Reconnecting
                if (autoReconnect) scheduleReconnect(g.device)
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val svc = g.getService(SERVICE)
            val tx = svc?.getCharacteristic(TX)
            if (svc == null || tx == null) {
                _state.value = BleState.Error("Servicio SIPA no encontrado")
                return
            }
            g.setCharacteristicNotification(tx, true)
            tx.getDescriptor(CCCD)?.let { d ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    g.writeDescriptor(d)
                }
            }
            _state.value = BleState.Connected
        }

        // API 33+
        override fun onCharacteristicChanged(
            g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray
        ) {
            decrypt(value)?.let { scope.launch { _incoming.emit(it) } }
        }

        // API < 33
        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            val v = c.value ?: return
            decrypt(v)?.let { scope.launch { _incoming.emit(it) } }
        }
    }

    // ---------- Envío ----------
    fun sendCommand(cmd: String) {
        val g = gatt ?: run { _state.value = BleState.Error("Sin conexión"); return }
        val rx = g.getService(SERVICE)?.getCharacteristic(RX) ?: return
        val payload = encrypt(cmd)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(rx, payload, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        } else {
            @Suppress("DEPRECATION")
            rx.value = payload
            @Suppress("DEPRECATION")
            rx.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            g.writeCharacteristic(rx)
        }
    }

    // ---------- Cifrado ----------
    private fun encrypt(plain: String): ByteArray {
        val src = plain.toByteArray(Charsets.UTF_8)
        val out = ByteArray(src.size + 1)
        var chk = 0
        src.forEachIndexed { i, b ->
            val e = b.toInt() xor XOR_KEY
            out[i] = e.toByte()
            chk = chk xor e
        }
        out[src.size] = chk.toByte()
        return out
    }

    private fun decrypt(data: ByteArray): String? {
        if (data.size < 2) return null
        var chk = 0
        for (i in 0 until data.size - 1) chk = chk xor data[i].toInt()
        if (chk.toByte() != data.last()) return null
        val out = ByteArray(data.size - 1)
        for (i in out.indices) out[i] = (data[i].toInt() xor XOR_KEY).toByte()
        return String(out, Charsets.UTF_8)
    }

    // ---------- Reconexión ----------
    private fun scheduleReconnect(device: BluetoothDevice) {
        if (attempt >= 6) { _state.value = BleState.Error("Reconexión falló"); return }
        val delayMs = minOf(2000L * (1L shl attempt), 30_000L)
        attempt++
        scope.launch {
            delay(delayMs)
            if (autoReconnect) connect(device)
        }
    }

    fun disconnect() {
        autoReconnect = false
        gatt?.disconnect()
        gatt?.close()
        gatt = null
        _state.value = BleState.Idle
    }
}