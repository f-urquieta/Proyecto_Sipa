package com.example.sipa.ui.screens

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import androidx.lifecycle.ViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

class LightViewModel : ViewModel() {
    private var bluetoothGatt: BluetoothGatt? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected

    private val _isLightOn = MutableStateFlow(false)
    val isLightOn: StateFlow<Boolean> = _isLightOn

    private val _lightLevel = MutableStateFlow("Desconectado")
    val lightLevel: StateFlow<String> = _lightLevel

    private val _isAutoMode = MutableStateFlow(true)
    val isAutoMode: StateFlow<Boolean> = _isAutoMode

    var currentEditingLightId: String? = null

    private val SERVICE_UUID = UUID.fromString("19B10000-E8F2-537E-4F6C-D104768A1214")
    private val CHAR_STATE_UUID = UUID.fromString("19B10001-E8F2-537E-4F6C-D104768A1214")
    private val CHAR_COMMAND_UUID = UUID.fromString("19B10002-E8F2-537E-4F6C-D104768A1214")
    private val CHAR_MODE_UUID = UUID.fromString("19B10003-E8F2-537E-4F6C-D104768A1214")
    private val CLIENT_CHARACTERISTIC_CONFIG = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

    @SuppressLint("MissingPermission")
    fun connectToDevice(context: Context, device: BluetoothDevice) {
        disconnect()
        _lightLevel.value = "Conectando..."

        bluetoothGatt = device.connectGatt(context, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gatt.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    _isConnected.value = false
                    _lightLevel.value = "Desconectado"
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    val service = gatt.getService(SERVICE_UUID)

                    val stateChar = service?.getCharacteristic(CHAR_STATE_UUID)
                    if (stateChar != null) {
                        gatt.setCharacteristicNotification(stateChar, true)
                        val descriptor = stateChar.getDescriptor(CLIENT_CHARACTERISTIC_CONFIG)
                        descriptor?.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        gatt.writeDescriptor(descriptor)
                    }

                    val modeChar = service?.getCharacteristic(CHAR_MODE_UUID)
                    if (modeChar != null) {
                        gatt.setCharacteristicNotification(modeChar, true)
                        val descriptor = modeChar.getDescriptor(CLIENT_CHARACTERISTIC_CONFIG)
                        descriptor?.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        gatt.writeDescriptor(descriptor)
                    }

                    _isConnected.value = true
                    _lightLevel.value = "Conectado al hardware"
                }
            }

            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                val value = characteristic.value ?: return
                if (value.isEmpty()) return

                when (characteristic.uuid) {
                    CHAR_STATE_UUID -> {
                        val isOn = value[0].toInt() == 1
                        _isLightOn.value = isOn
                        _lightLevel.value = if (isOn) "Luz Encendida" else "Luz Apagada"
                        updateFirebaseState(isOn)
                    }
                    CHAR_MODE_UUID -> {
                        _isAutoMode.value = value[0].toInt() == 1
                    }
                }
            }
        })
    }

    @SuppressLint("MissingPermission")
    fun sendCommand(command: String) {
        val gatt = bluetoothGatt ?: return
        val service = gatt.getService(SERVICE_UUID) ?: return
        val commandChar = service.getCharacteristic(CHAR_COMMAND_UUID) ?: return

        val value = when (command) {
            "ON" -> byteArrayOf(1)
            "OFF" -> byteArrayOf(0)
            "AUTO" -> byteArrayOf(2)
            else -> return
        }
        commandChar.value = value
        gatt.writeCharacteristic(commandChar)
    }

    private fun updateFirebaseState(isOn: Boolean) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val db = FirebaseFirestore.getInstance()
        val lightIdToUpdate = currentEditingLightId ?: return

        db.collection("users").document(uid).get().addOnSuccessListener { userDoc ->
            val houseId = userDoc.getString("houseId") ?: return@addOnSuccessListener
            db.collection("houses").document(houseId)
                .collection("lights").document(lightIdToUpdate)
                .update("isOn", isOn)
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        bluetoothGatt?.disconnect()
        bluetoothGatt?.close()
        bluetoothGatt = null
        _isConnected.value = false
        _lightLevel.value = "Desconectado"
    }

    override fun onCleared() {
        disconnect()
        super.onCleared()
    }
}