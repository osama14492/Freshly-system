package com.freshly.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.ParcelUuid
import android.view.ViewGroup
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import android.util.Base64
import java.util.UUID
import java.util.Locale

class CustomerActivity : Activity() {
    private val serviceId = UUID.fromString("b2c8f100-7d4a-4e71-9f3a-8d0f6a100001")
    private val orderId = UUID.fromString("b2c8f100-7d4a-4e71-9f3a-8d0f6a100002")
    private val ackId = UUID.fromString("b2c8f100-7d4a-4e71-9f3a-8d0f6a100003")
    private val cccd = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private lateinit var manager: BluetoothManager
    private var gatt: BluetoothGatt? = null
    private var orderCharacteristic: BluetoothGattCharacteristic? = null
    private var ackCharacteristic: BluetoothGattCharacteristic? = null
    private var orderBytes = ByteArray(0)
    private var offset = 0
    private var awaitingAck = false
    private var notificationReady = false
    private val cart = linkedMapOf<String, Pair<JSONObject, Int>>()
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private lateinit var room: EditText
    private lateinit var customer: EditText
    private lateinit var notes: EditText
    private lateinit var sendButton: Button
    private lateinit var scanButton: Button
    private lateinit var totalView: TextView
    private var currency = "EGP"
    private var rate = 50.0
    private var language = "ar"
    private val languageCodes = arrayOf("ar", "en", "de", "fr", "ru")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(14,14,14,14) }
        status = TextView(this).apply { text = ui("title", "FRESHLY — طلب بدون إنترنت"); textSize = 18f }
        root.addView(status)
        val languagePicker = Spinner(this)
        languagePicker.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, arrayOf("العربية", "English", "Deutsch", "Français", "Русский"))
        languagePicker.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                language = languageCodes[position]
                if (::list.isInitialized) renderMenu()
                if (::sendButton.isInitialized) applyUiLabels()
            }
        }
        root.addView(languagePicker)
        customer = EditText(this); root.addView(customer)
        room = EditText(this); root.addView(room)
        notes = EditText(this); root.addView(notes)
        totalView = TextView(this).apply { textSize = 17f; setPadding(4,8,4,8) }; root.addView(totalView)
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list); root.addView(scroll, LinearLayout.LayoutParams(-1,0,1f))
        sendButton = Button(this)
        root.addView(sendButton); sendButton.setOnClickListener { sendOrder() }
        scanButton = Button(this)
        root.addView(scanButton); scanButton.setOnClickListener { requestAndScan() }
        setContentView(root)
        applyUiLabels()
        loadMenu()
        val saved = getSharedPreferences("freshly_customer_ble", MODE_PRIVATE).getString("pending_order", null)
        if (!saved.isNullOrBlank()) {
            orderBytes = try { Base64.decode(saved, Base64.DEFAULT) } catch (_: Exception) { ByteArray(0) }
            if (orderBytes.isNotEmpty()) status.text = "يوجد طلب لم يصل تأكيده بعد؛ اتصل بالكاشير لإعادة الإرسال."
        }
    }
    private fun ui(key: String, arabic: String): String {
        val values = when(language) {
            "en" -> mapOf("title" to "FRESHLY — Offline ordering", "customer" to "Customer name", "room" to "Room number (optional)", "notes" to "Notes / Add-ons", "send" to "Send order to cashier via Bluetooth", "scan" to "Find cashier", "total" to "Total")
            "de" -> mapOf("title" to "FRESHLY — Offline-Bestellung", "customer" to "Kundenname", "room" to "Zimmernummer (optional)", "notes" to "Notizen / Zusätze", "send" to "Bestellung per Bluetooth an Kasse senden", "scan" to "Kasse suchen", "total" to "Gesamt")
            "fr" -> mapOf("title" to "FRESHLY — Commande hors ligne", "customer" to "Nom du client", "room" to "Numéro de chambre (facultatif)", "notes" to "Notes / suppléments", "send" to "Envoyer la commande par Bluetooth", "scan" to "Trouver la caisse", "total" to "Total")
            "ru" -> mapOf("title" to "FRESHLY — Офлайн-заказ", "customer" to "Имя клиента", "room" to "Номер комнаты (необязательно)", "notes" to "Примечания / добавки", "send" to "Отправить заказ по Bluetooth", "scan" to "Найти кассу", "total" to "Итого")
            else -> mapOf("title" to "FRESHLY — طلب بدون إنترنت", "customer" to "اسم العميل", "room" to "رقم الغرفة (اختياري)", "notes" to "ملاحظات / إضافات", "send" to "إرسال الطلب للكاشير عبر Bluetooth", "scan" to "البحث عن الكاشير", "total" to "الإجمالي")
        }
        return values[key] ?: arabic
    }
    private fun applyUiLabels() {
        if (!notificationReady && !awaitingAck) status.text = ui("title", "FRESHLY — طلب بدون إنترنت")
        customer.hint = ui("customer", "اسم العميل")
        room.hint = ui("room", "رقم الغرفة (اختياري)")
        notes.hint = ui("notes", "ملاحظات / إضافات")
        sendButton.text = ui("send", "إرسال الطلب للكاشير عبر Bluetooth")
        scanButton.text = ui("scan", "البحث عن الكاشير")
        updateTotal()
    }
    private fun loadMenu() { renderMenu() }
    private fun localized(obj: JSONObject, field: String): String {
        val suffix = when(language) { "en" -> "En"; "de" -> "De"; "fr" -> "Fr"; "ru" -> "Ru"; else -> "Ar" }
        return obj.optString(field + suffix, obj.optString(field + "Ar"))
    }
    private fun renderMenu() {
        try {
            list.removeAllViews()
            val json = assets.open("menu-package.json").bufferedReader().use { it.readText() }
            val data = JSONObject(json)
            val categories = data.getJSONArray("categories")
            val items = data.getJSONArray("items")
            val names = HashMap<String,String>()
            for (i in 0 until categories.length()) {
                val c = categories.getJSONObject(i); names[c.getString("id")] = localized(c, "name")
            }
            var last = ""
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                if (!item.optBoolean("available", true)) continue
                val category = item.optString("categoryId")
                if (category != last) {
                    list.addView(TextView(this).apply { text = names[category] ?: category; textSize = 18f; setPadding(0,16,0,6) })
                    last = category
                }
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
                val image = ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(64,64)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    try {
                        val fileName = item.optString("imageUrl").substringAfterLast("/")
                        assets.open("freshly-images/" + fileName).use { stream -> setImageBitmap(android.graphics.BitmapFactory.decodeStream(stream)) }
                    } catch (_: Exception) {}
                }
                val itemName = localized(item, "name")
                val title = TextView(this).apply { text = itemName + "  •  " + item.optDouble("priceEgp") + " EGP"; setPadding(8,0,8,0); layoutParams = LinearLayout.LayoutParams(0,-2,1f) }
                val count = TextView(this).apply { text = (cart[item.getString("id")]?.second ?: 0).toString(); setPadding(6,0,6,0) }
                val minus = Button(this).apply {
                    text = "−"
                    setOnClickListener {
                        val id = item.getString("id")
                        val oldQty = cart[id]?.second ?: 0
                        if (oldQty <= 1) cart.remove(id) else cart[id] = Pair(item, oldQty - 1)
                        count.text = (cart[id]?.second ?: 0).toString()
                        status.text = getStringStatus(itemName, cart[id]?.second ?: 0)
                        updateTotal()
                    }
                }
                val add = Button(this).apply {
                    text = "+"
                    setOnClickListener {
                        val id = item.getString("id")
                        val oldQty = cart[id]?.second ?: 0
                        cart[id] = Pair(item, oldQty + 1)
                        count.text = (oldQty + 1).toString()
                        status.text = getStringStatus(itemName, oldQty + 1)
                        updateTotal()
                    }
                }
                row.addView(image); row.addView(title); row.addView(minus); row.addView(count); row.addView(add); list.addView(row)
            }
        } catch (e: Exception) { status.text = "تعذر تحميل قائمة المنتجات المرفقة: ${e.message}" }
    }
    private fun updateTotal() {
        if (!::totalView.isInitialized) return
        val total = cart.values.sumOf { it.first.optDouble("priceEgp") * it.second }
        val amount = if (total % 1.0 == 0.0) total.toInt().toString() else String.format(Locale.US, "%.2f", total)
        totalView.text = "${ui("total", "الإجمالي")}: $amount EGP"
    }
    private fun getStringStatus(name: String, quantity: Int): String = when(language) {
        "en" -> "Added $name — quantity $quantity"
        "de" -> "$name hinzugefügt — Menge $quantity"
        "fr" -> "$name ajouté — quantité $quantity"
        "ru" -> "$name добавлен — количество $quantity"
        else -> "تمت إضافة $name — الكمية $quantity"
    }
    private fun requestAndScan() {
        val needed = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) { requestPermissions(missing.toTypedArray(), 91); return }
        scan()
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 91 && grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            scan()
        } else if (requestCode == 91) {
            status.text = "يجب السماح بصلاحية Bluetooth للبحث عن الكاشير."
        }
    }
    @SuppressLint("MissingPermission")
    private fun scan() {
        val adapter = manager.adapter
        if (adapter == null || !adapter.isEnabled) { status.text = "فعّل Bluetooth أولاً."; return }
        status.text = "جارٍ البحث عن كاشير FRESHLY..."
        adapter.bluetoothLeScanner.startScan(null, android.bluetooth.le.ScanSettings.Builder().setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanner)
    }
    private val scanner = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (result.scanRecord?.serviceUuids?.any { it.uuid == serviceId } == true) {
                manager.adapter.bluetoothLeScanner.stopScan(this)
                status.text = "تم العثور على الكاشير، جارٍ الاتصال..."
                gatt = result.device.connectGatt(this@CustomerActivity, false, callback)
            }
        }
        override fun onScanFailed(errorCode: Int) { runOnUiThread { status.text = "فشل البحث: $errorCode" } }
    }
    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) { g.discoverServices() }
            else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                notificationReady = false
                awaitingAck = false
                offset = 0
                runOnUiThread { status.text = "انقطع الاتصال. سيعاد إرسال الطلب المعلّق عند الاتصال مجدداً." }
            }
        }
        override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
            val service = g.getService(serviceId)
            orderCharacteristic = service?.getCharacteristic(orderId)
            ackCharacteristic = service?.getCharacteristic(ackId)
            notificationReady = false
            if (ackCharacteristic != null) {
                g.setCharacteristicNotification(ackCharacteristic, true)
                val d = ackCharacteristic?.getDescriptor(cccd)
                if (d != null) {
                    d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    g.writeDescriptor(d)
                } else runOnUiThread { status.text = "تعذر تفعيل تأكيد الطلب." }
            } else runOnUiThread { status.text = "خدمة تأكيد الطلب غير متاحة." }
        }
        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, statusCode: Int) {
            if (descriptor.uuid == cccd && statusCode == BluetoothGatt.GATT_SUCCESS) {
                notificationReady = true
                runOnUiThread {
                    status.text = "متصل بالكاشير وجاهز لإرسال الطلب."
                    if (orderBytes.isNotEmpty() && !awaitingAck) {
                        awaitingAck = true
                        offset = 0
                        status.text = "إعادة إرسال الطلب السابق للتحقق من استلامه..."
                        writeNext()
                    }
                }
            }
        }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, statusCode: Int) {
            if (c.uuid != orderId || statusCode != BluetoothGatt.GATT_SUCCESS) return
            offset += c.value?.size ?: 0
            writeNext()
        }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) { handleAck(value) }
        @Deprecated("Deprecated on API 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) { c.value?.let { handleAck(it) } }
    }
    @SuppressLint("MissingPermission")
    private fun sendOrder() {
        val characteristic = orderCharacteristic
        if (awaitingAck) { status.text = "الطلب السابق ينتظر تأكيد الكاشير."; return }
        if (characteristic == null || gatt == null || !notificationReady) { status.text = "اتصل بالكاشير وانتظر اكتمال الاتصال أولاً."; return }
        if (orderBytes.isNotEmpty()) {
            if (!notificationReady) { status.text = "اتصل بالكاشير أولاً."; return }
            awaitingAck = true; offset = 0; writeNext(); return
        }
        if (cart.isEmpty()) { status.text = "السلة فارغة."; return }
        val lines = JSONArray(); var total = 0.0
        cart.values.forEach { (item, qty) ->
            val price = item.optDouble("priceEgp")
            total += price * qty
            lines.put(JSONObject().put("id",item.optString("id")).put("name",localized(item, "name")).put("qty",qty).put("price",price).put("currency","EGP"))
        }
        val id = "BT-" + UUID.randomUUID().toString()
        val order = JSONObject().put("version",1).put("id",id).put("customer",customer.text.toString().ifBlank { "ضيف" }).put("date",java.text.SimpleDateFormat("yyyy-MM-dd",java.util.Locale.US).format(java.util.Date())).put("currency",currency).put("roomNumber",room.text.toString()).put("notes",notes.text.toString()).put("total",total).put("cart",lines)
        orderBytes = (order.toString() + "\n").toByteArray(StandardCharsets.UTF_8)
        getSharedPreferences("freshly_customer_ble", MODE_PRIVATE).edit().putString("pending_order", Base64.encodeToString(orderBytes, Base64.NO_WRAP)).apply()
        offset = 0
        awaitingAck = true
        status.text = "جارٍ إرسال الطلب..."
        writeNext()
    }
    @SuppressLint("MissingPermission")
    private fun writeNext() {
        val g = gatt ?: return
        val c = orderCharacteristic ?: return
        if (offset >= orderBytes.size) { runOnUiThread { status.text = "تم إرسال الطلب، ننتظر تأكيد الكاشير..." }; return }
        val max = 20 // Safe default ATT payload; avoids assuming negotiated MTU.
        val end = minOf(offset + max, orderBytes.size)
        c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        c.value = orderBytes.copyOfRange(offset,end)
        if (!g.writeCharacteristic(c)) runOnUiThread { status.text = "تعذر إرسال جزء من الطلب." }
    }
    private fun handleAck(data: ByteArray) {
        val result = String(data, StandardCharsets.UTF_8).trim()
        runOnUiThread {
            if (result == "OK") {
                awaitingAck = false
                getSharedPreferences("freshly_customer_ble", MODE_PRIVATE).edit().remove("pending_order").apply()
                orderBytes = ByteArray(0)
                status.text = "تم استلام الطلب بنجاح لدى الكاشير."
                cart.clear()
                updateTotal()
            } else if (result == "NO") {
                awaitingAck = false
                getSharedPreferences("freshly_customer_ble", MODE_PRIVATE).edit().remove("pending_order").apply()
                orderBytes = ByteArray(0)
                status.text = "لم يقبل الكاشير الطلب. راجع السلة وأعد الإرسال."
            }
        }
    }
    @SuppressLint("MissingPermission")
    override fun onDestroy() { manager.adapter?.bluetoothLeScanner?.stopScan(scanner); gatt?.close(); super.onDestroy() }
}
