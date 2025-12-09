package com.example.pressuresensor

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

class MainActivity : AppCompatActivity() {
    private lateinit var statusText: TextView
    private lateinit var scanButton: Button
    private lateinit var pressureText: TextView
    private lateinit var devicesText: TextView
    private lateinit var recordButton: Button
    private lateinit var viewRunsButton: Button
    
    private var bluetoothAdapter: BluetoothAdapter? = null
    private var bluetoothLeScanner: BluetoothLeScanner? = null
    private var bluetoothGatt: BluetoothGatt? = null
    private var isScanning = false
    
    private val foundDevices = mutableSetOf<String>()
    
    private lateinit var database: PressureDatabase
    private var isRecording = false
    private var currentRunId: Long? = null
    private var runStartTime: Long = 0
    private val dataBuffer = mutableListOf<Pair<Long, Float>>()
    private val BUFFER_SIZE = 100
    
    private val PERMISSION_REQUEST_CODE = 1
    
    private val SERVICE_UUID = UUID.fromString("12345678-1234-5678-1234-56789abcdef0")
    private val NOTIFY_CHARACTERISTIC_UUID = UUID.fromString("12345678-1234-5678-1234-56789abcdef1")
    private val WRITE_CHARACTERISTIC_UUID = UUID.fromString("12345678-1234-5678-1234-56789abcdef2")
    private val CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        
        statusText = findViewById(R.id.statusText)
        scanButton = findViewById(R.id.scanButton)
        pressureText = findViewById(R.id.pressureText)
        devicesText = findViewById(R.id.devicesText)
        recordButton = findViewById(R.id.recordButton)
        viewRunsButton = findViewById(R.id.viewRunsButton)
        
        database = PressureDatabase(this)
        
        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = bluetoothManager.adapter
        bluetoothLeScanner = bluetoothAdapter?.bluetoothLeScanner
        
        if (bluetoothAdapter == null) {
            statusText.text = "Bluetooth not supported"
            return
        }
        
        if (!bluetoothAdapter!!.isEnabled) {
            statusText.text = "Please enable Bluetooth"
            return
        }
        
        if (!hasPermissions()) {
            requestPermissions()
        }
        
        scanButton.setOnClickListener {
            if (isScanning) {
                stopScan()
            } else {
                foundDevices.clear()
                devicesText.text = "Scanning...\n"
                startScan()
            }
        }
        
        recordButton.setOnClickListener {
            if (isRecording) {
                stopRecording()
            } else {
                startRecording()
            }
        }
        
        viewRunsButton.setOnClickListener {
            val intent = Intent(this, RunsListActivity::class.java)
            startActivity(intent)
        }
        
        recordButton.isEnabled = false
    }
    
    private fun startRecording() {
        runStartTime = System.currentTimeMillis()
        currentRunId = database.insertRun(runStartTime, "Run ${System.currentTimeMillis()}")
        isRecording = true
        recordButton.text = "Stop Recording"
        recordButton.setBackgroundColor(getColor(android.R.color.holo_red_light))
        Toast.makeText(this, "Recording started", Toast.LENGTH_SHORT).show()
    }
    
    private fun stopRecording() {
        isRecording = false
        
        if (dataBuffer.isNotEmpty() && currentRunId != null) {
            database.insertDataPointsBatch(currentRunId!!, dataBuffer.toList())
            dataBuffer.clear()
        }
        
        if (currentRunId != null) {
            database.updateRunEndTime(currentRunId!!, System.currentTimeMillis())
            val count = database.getDataPointCount(currentRunId!!)
            Toast.makeText(this, "Recording stopped. Saved $count data points", Toast.LENGTH_LONG).show()
        }
        
        recordButton.text = "Start Recording"
        recordButton.setBackgroundColor(getColor(android.R.color.holo_green_light))
        currentRunId = null
    }
    
    private fun recordDataPoint(pressure: Float) {
        if (!isRecording || currentRunId == null) return
        
        val timestamp = System.currentTimeMillis() - runStartTime
        dataBuffer.add(Pair(timestamp, pressure))
        
        if (dataBuffer.size >= BUFFER_SIZE) {
            database.insertDataPointsBatch(currentRunId!!, dataBuffer.toList())
            dataBuffer.clear()
        }
    }
    
    private fun hasPermissions(): Boolean {
        val permissions = mutableListOf<String>()
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.addAll(listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.ACCESS_FINE_LOCATION
            ))
        } else {
            permissions.addAll(listOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_FINE_LOCATION
            ))
        }
        
        // Add storage permission
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        
        return permissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }
    
    private fun requestPermissions() {
        val permissions = mutableListOf<String>()
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.addAll(listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.ACCESS_FINE_LOCATION
            ))
        } else {
            permissions.addAll(listOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_FINE_LOCATION
            ))
        }
        
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        
        ActivityCompat.requestPermissions(this, permissions.toTypedArray(), PERMISSION_REQUEST_CODE)
    }
    
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                statusText.text = "Permissions granted! Ready to scan."
            } else {
                statusText.text = "Permissions denied. Cannot scan."
            }
        }
    }
    
    private fun startScan() {
        if (!hasPermissions()) {
            requestPermissions()
            return
        }
        
        try {
            statusText.text = "Scanning for FSR_Sensor..."
            scanButton.text = "Stop Scan"
            isScanning = true
            bluetoothLeScanner?.startScan(scanCallback)
        } catch (e: SecurityException) {
            Toast.makeText(this, "Permission denied: ${e.message}", Toast.LENGTH_SHORT).show()
            statusText.text = "Permission error"
        }
    }
    
    private fun stopScan() {
        try {
            bluetoothLeScanner?.stopScan(scanCallback)
            isScanning = false
            scanButton.text = "Scan for Device"
            if (foundDevices.isEmpty()) {
                statusText.text = "No devices found"
            } else {
                statusText.text = "Scan stopped. Found ${foundDevices.size} device(s)"
            }
        } catch (e: SecurityException) {
            statusText.text = "Error stopping scan"
        }
    }
    
    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            try {
                val device = result.device
                val deviceName = device.name ?: "Unknown Device"
                val deviceAddress = device.address
                val deviceInfo = "$deviceName ($deviceAddress)"
                
                if (foundDevices.add(deviceInfo)) {
                    runOnUiThread {
                        devicesText.append("• $deviceInfo\n")
                        statusText.text = "Found ${foundDevices.size} device(s)..."
                    }
                }
                
                if (deviceName == "FSR_Sensor") {
                    stopScan()
                    connectToDevice(device)
                }
            } catch (e: SecurityException) {
                runOnUiThread {
                    statusText.text = "Permission error during scan"
                }
            }
        }
        
        override fun onScanFailed(errorCode: Int) {
            runOnUiThread {
                statusText.text = "Scan failed: $errorCode"
                isScanning = false
                scanButton.text = "Scan for Device"
            }
        }
    }
    
    private fun connectToDevice(device: BluetoothDevice) {
        try {
            statusText.text = "Connecting to FSR_Sensor..."
            bluetoothGatt = device.connectGatt(this, false, gattCallback)
        } catch (e: SecurityException) {
            Toast.makeText(this, "Permission denied", Toast.LENGTH_SHORT).show()
        }
    }
    
    private fun parsePressureData(data: ByteArray): Float {
        return when (data.size) {
            4 -> {
                val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
                buffer.float
            }
            2 -> {
                val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
                buffer.short.toFloat()
            }
            1 -> {
                data[0].toFloat()
            }
            else -> {
                data[0].toFloat()
            }
        }
    }
    
    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothGatt.STATE_CONNECTED) {
                runOnUiThread {
                    statusText.text = "Connected! Discovering services..."
                }
                try {
                    gatt.discoverServices()
                } catch (e: SecurityException) {
                    runOnUiThread {
                        statusText.text = "Permission error"
                    }
                }
            } else if (newState == BluetoothGatt.STATE_DISCONNECTED) {
                runOnUiThread {
                    statusText.text = "Disconnected from FSR_Sensor"
                    pressureText.text = "--"
                    scanButton.text = "Scan for Device"
                    recordButton.isEnabled = false
                    if (isRecording) {
                        stopRecording()
                    }
                }
            }
        }
        
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                try {
                    val service = gatt.getService(SERVICE_UUID)
                    if (service != null) {
                        val notifyCharacteristic = service.getCharacteristic(NOTIFY_CHARACTERISTIC_UUID)
                        if (notifyCharacteristic != null) {
                            gatt.setCharacteristicNotification(notifyCharacteristic, true)
                            
                            val descriptor = notifyCharacteristic.getDescriptor(CCCD_UUID)
                            if (descriptor != null) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                                } else {
                                    @Suppress("DEPRECATION")
                                    descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                                    @Suppress("DEPRECATION")
                                    gatt.writeDescriptor(descriptor)
                                }
                                
                                runOnUiThread {
                                    statusText.text = "Connected! Receiving data..."
                                    devicesText.text = "Ready to record"
                                    recordButton.isEnabled = true
                                }
                            } else {
                                runOnUiThread {
                                    statusText.text = "Error: CCCD descriptor not found"
                                }
                            }
                        } else {
                            runOnUiThread {
                                statusText.text = "Error: Notify characteristic not found"
                            }
                        }
                    } else {
                        runOnUiThread {
                            statusText.text = "Error: Service not found"
                        }
                    }
                } catch (e: SecurityException) {
                    runOnUiThread {
                        statusText.text = "Permission error reading services"
                    }
                }
            }
        }
        
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == NOTIFY_CHARACTERISTIC_UUID) {
                val pressureValue = parsePressureData(value)
                
                recordDataPoint(pressureValue)
                
                runOnUiThread {
                    pressureText.text = String.format("%.2f", pressureValue)
                    if (isRecording) {
                        devicesText.text = "Recording... ${dataBuffer.size + (database.getDataPointCount(currentRunId ?: 0))} points"
                    }
                }
            }
        }
        
        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                runOnUiThread {
                    statusText.text = "Notifications enabled!"
                }
            } else {
                runOnUiThread {
                    statusText.text = "Failed to enable notifications"
                }
            }
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        if (isRecording) {
            stopRecording()
        }
        try {
            bluetoothGatt?.close()
        } catch (e: SecurityException) {
            // Handle permission error
        }
        database.close()
    }
}
