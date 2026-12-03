package com.freshly.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import java.nio.charset.StandardCharsets
import java.util.UUID
import org.json.JSONObject

class MainActivity : Activity() {
    companion object {
        val SERVICE = UUID.fromString("b2c8f100-7d4a-4e71-9f3a-8d0f6a100001")
        val ORDER = UUID.fromString("b2c8f100-7d4a-4e71-9f3a-8d0f6a100002")
        val ACK = UUID.fromString("b2c8f100-7d4a-4e71-9f3a-8d0f6a100003")
        const val REQ = 71
    }
    private var web: WebView? = null
    private var gattServer: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var ackCharacteristic: BluetoothGattCharacteristic? = null
    private val partial = HashMap<String, StringBuilder>()
    private val connectedClients = linkedSetOf<String>()
    private val maxCustomers = 5

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val status = TextView(this).apply { text = "FRESHLY — كاشير Bluetooth"; textSize = 20f; setPadding(18,18,18,12) }
        val start = Button(this).apply { text = "وضع الكاشير — استقبال الطلبات" }
        val customer = Button(this).apply { text = "وضع العميل — إنشاء وإرسال طلب" }
        root.addView(status); root.addView(start); root.addView(customer)
        customer.setOnClickListener { startActivity(android.content.Intent(this, CustomerActivity::class.java)) }
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            addJavascriptInterface(CashierBridge(), "FreshlyNative")
            loadUrl("file:///android_asset/index.html")
        }
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        start.setOnClickListener { ensurePermissions { startGatt(); status.text = "الكاشير جاهز لاستقبال الطلبات" } }
    }

    private fun ensurePermissions(done: () -> Unit) {
        val needed = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) done() else requestPermissions(missing.toTypedArray(), REQ)
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == REQ && results.isNotEmpty() && results.all { it == PackageManager.PERMISSION_GRANTED }) startGatt()
    }

    @SuppressLint("MissingPermission")
    private fun startGatt() {
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = manager.adapter ?: return
        if (!adapter.isEnabled) { startActivity(android.content.Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)); return }
        gattServer = manager.openGattServer(this, gattCallback) ?: return
        val service = BluetoothGattService(SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        val order = BluetoothGattCharacteristic(ORDER, BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE, BluetoothGattCharacteristic.PERMISSION_WRITE)
        ackCharacteristic = BluetoothGattCharacteristic(ACK, BluetoothGattCharacteristic.PROPERTY_NOTIFY, BluetoothGattCharacteristic.PERMISSION_READ)
        ackCharacteristic?.addDescriptor(BluetoothGattDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"), BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE))
        service.addCharacteristic(order); service.addCharacteristic(ackCharacteristic)
        gattServer?.addService(service)
        advertiser = adapter.bluetoothLeAdvertiser
    }
    private fun beginAdvertising() {
        val settings = AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY).setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH).setConnectable(true).build()
        val data = AdvertiseData.Builder().setIncludeDeviceName(false).addServiceUuid(android.os.ParcelUuid(SERVICE)).build()
        advertiser?.startAdvertising(settings, data, advertiseCallback)
    }
    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) { runOnUiThread { Toast.makeText(this@MainActivity, "Bluetooth يعمل", Toast.LENGTH_SHORT).show() } }
        override fun onStartFailure(errorCode: Int) { runOnUiThread { Toast.makeText(this@MainActivity, "تعذر تشغيل Bluetooth: $errorCode", Toast.LENGTH_LONG).show() } }
    }
    private val gattCallback = object : BluetoothGattServerCallback() {
        override fun onServiceAdded(status: Int, service: BluetoothGattService) {
            if (status == BluetoothGatt.GATT_SUCCESS && service.uuid == SERVICE) beginAdvertising()
        }
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            synchronized(connectedClients) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    if (connectedClients.size >= maxCustomers) {
                        gattServer?.cancelConnection(device)
                        return
                    }
                    connectedClients.add(device.address)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    connectedClients.remove(device.address)
                    partial.remove(device.address)
                }
            }
        }
        override fun onCharacteristicWriteRequest(device: BluetoothDevice, requestId: Int, characteristic: BluetoothGattCharacteristic, preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray) {
            if (characteristic.uuid != ORDER || offset != 0) {
                if (responseNeeded) gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_INVALID_OFFSET, offset, null)
                return
            }
            if (responseNeeded) gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            val buffer = partial.getOrPut(device.address) { StringBuilder() }
            buffer.append(String(value, StandardCharsets.UTF_8))
            if (buffer.length > 120_000) { partial.remove(device.address); sendAck(device, JSONObject().put("accepted", false).put("error", "too_large")); return }
            val text = buffer.toString()
            if (!text.endsWith("\n")) return
            partial.remove(device.address)
            val json = text.trim()
            runOnUiThread {
                web?.evaluateJavascript("(function(){try{return JSON.stringify(window.receiveBluetoothOrder(" + JSONObject.quote(json) + "));}catch(e){return JSON.stringify({ok:false,error:'bridge_error'});}})();") { result ->
                    val ack = try {
                        val decoded = org.json.JSONTokener(result).nextValue()
                        val obj = JSONObject(decoded.toString())
                        JSONObject().put("version",1).put("id", JSONObject(json).optString("id")).put("accepted",obj.optBoolean("ok")).put("duplicate",obj.optBoolean("duplicate")).put("error",obj.optString("error"))
                    } catch (_: Exception) { JSONObject().put("accepted",false).put("error","cashier_error") }
                    sendAck(device, ack)
                }
            }
        }
        override fun onDescriptorWriteRequest(device: BluetoothDevice, requestId: Int, descriptor: BluetoothGattDescriptor, preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray) {
            descriptor.value = value
            if (responseNeeded) gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, value)
        }
    }
    @SuppressLint("MissingPermission")
    private fun sendAck(device: BluetoothDevice, ack: JSONObject) {
        val c = ackCharacteristic ?: return
        // Keep the application acknowledgement inside the default 20-byte BLE payload.
        c.value = if (ack.optBoolean("accepted")) byteArrayOf('O'.code.toByte(), 'K'.code.toByte()) else byteArrayOf('N'.code.toByte(), 'O'.code.toByte())
        gattServer?.notifyCharacteristicChanged(device, c, false)
    }
    inner class CashierBridge { @JavascriptInterface fun ready(): String = "FRESHLY_NATIVE_BLE_READY" }
    @SuppressLint("MissingPermission")
    override fun onDestroy() {
        advertiser?.stopAdvertising(advertiseCallback)
        gattServer?.close()
        web?.destroy()
        super.onDestroy()
    }
}
