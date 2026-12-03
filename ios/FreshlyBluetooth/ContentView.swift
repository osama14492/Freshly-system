import SwiftUI
import CoreBluetooth

struct ContentView: View {
    @StateObject private var ble = CashierBluetooth()
    @State private var orderJSON = """
    {
      "version": 1,
      "id": "BT-CHANGE-THIS-ID",
      "customer": "Guest",
      "date": "YYYY-MM-DD",
      "currency": "EGP",
      "roomNumber": "",
      "notes": "",
      "total": 0,
      "cart": []
    }
    """
    var body: some View {
        NavigationStack {
            VStack(spacing: 14) {
                Text("FRESHLY").font(.largeTitle.bold())
                Text(ble.status).font(.footnote).multilineTextAlignment(.center)
                TextEditor(text: $orderJSON)
                    .font(.system(.caption, design: .monospaced))
                    .frame(minHeight: 260)
                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(.gray.opacity(0.4)))
                Button("البحث عن كاشير FRESHLY") { ble.scan() }
                    .buttonStyle(.borderedProminent)
                    .disabled(ble.isBusy)
                Button("إرسال الطلب") { ble.send(orderJSON) }
                    .buttonStyle(.borderedProminent)
                    .disabled(!ble.isConnected || ble.isBusy)
                if ble.isBusy { ProgressView() }
                Text("احتفظ بالطلب حتى يظهر تأكيد الاستلام من الكاشير.").font(.caption).foregroundStyle(.secondary)
                Spacer()
            }.padding()
            .navigationTitle("طلب بدون إنترنت")
        }
    }
}

final class CashierBluetooth: NSObject, ObservableObject, CBCentralManagerDelegate, CBPeripheralDelegate {
    private let serviceID = CBUUID(string: "B2C8F100-7D4A-4E71-9F3A-8D0F6A100001")
    private let orderID = CBUUID(string: "B2C8F100-7D4A-4E71-9F3A-8D0F6A100002")
    private let ackID = CBUUID(string: "B2C8F100-7D4A-4E71-9F3A-8D0F6A100003")
    private var central: CBCentralManager!
    private var cashier: CBPeripheral?
    private var orderCharacteristic: CBCharacteristic?
    private var ackCharacteristic: CBCharacteristic?
    private var bytes = [UInt8]()
    private var chunks = [Data]()
    private var chunkIndex = 0
    private var waitingForAck = false

    @Published var status = "شغّل Bluetooth واقترب من جهاز الكاشير."
    @Published var isConnected = false
    @Published var isBusy = false

    override init() {
        super.init()
        central = CBCentralManager(delegate: self, queue: .main)
    }
    func scan() {
        guard central.state == .poweredOn else { status = "فعّل Bluetooth أولاً."; return }
        status = "جارٍ البحث عن كاشير FRESHLY..."
        central.scanForPeripherals(withServices: [serviceID], options: [CBCentralManagerScanOptionAllowDuplicatesKey: false])
    }
    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        if central.state != .poweredOn { status = "Bluetooth غير متاح أو مغلق." }
        else { status = "Bluetooth جاهز. اضغط البحث عن الكاشير." }
    }
    func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral, advertisementData: [String : Any], rssi RSSI: NSNumber) {
        self.cashier = peripheral
        central.stopScan()
        peripheral.delegate = self
        status = "تم العثور على الكاشير، جارٍ الاتصال..."
        central.connect(peripheral)
    }
    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        isConnected = true
        status = "متصل بالكاشير. يمكنك إرسال الطلب."
        peripheral.discoverServices([serviceID])
    }
    func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        isConnected = false; status = "فشل الاتصال. حاول الاقتراب من الكاشير."
    }
    func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        isConnected = false; orderCharacteristic = nil; ackCharacteristic = nil
        status = "انقطع الاتصال. أعد الاتصال وأرسل نفس رقم الطلب."
    }
    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        guard let service = peripheral.services?.first(where: { $0.uuid == serviceID }) else { status = "خدمة الكاشير غير موجودة."; return }
        peripheral.discoverCharacteristics([orderID, ackID], for: service)
    }
    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        for characteristic in service.characteristics ?? [] {
            if characteristic.uuid == orderID { orderCharacteristic = characteristic }
            if characteristic.uuid == ackID { ackCharacteristic = characteristic; peripheral.setNotifyValue(true, for: characteristic) }
        }
        if orderCharacteristic != nil && ackCharacteristic != nil { status = "جاهز للإرسال." }
    }
    func send(_ json: String) {
        guard let peripheral = cashier, let characteristic = orderCharacteristic else { status = "اتصل بالكاشير أولاً."; return }
        guard let data = json.data(using: .utf8), let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let id = object["id"] as? String, !id.isEmpty, let cart = object["cart"] as? [Any], !cart.isEmpty else {
            status = "بيانات الطلب غير صحيحة أو السلة فارغة."; return
        }
        var framed = data
        framed.append(0x0A)
        let maxBytes = max(20, peripheral.maximumWriteValueLength(for: .withResponse))
        chunks = stride(from: 0, to: framed.count, by: maxBytes).map { start in
            framed.subdata(in: start..<min(start + maxBytes, framed.count))
        }
        chunkIndex = 0
        waitingForAck = true
        isBusy = true
        status = "جارٍ إرسال الطلب..."
        writeNextChunk(peripheral, characteristic)
    }
    private func writeNextChunk(_ peripheral: CBPeripheral, _ characteristic: CBCharacteristic) {
        guard chunkIndex < chunks.count else { status = "تم إرسال البيانات، في انتظار تأكيد الكاشير..."; return }
        peripheral.writeValue(chunks[chunkIndex], for: characteristic, type: .withResponse)
    }
    func peripheral(_ peripheral: CBPeripheral, didWriteValueFor characteristic: CBCharacteristic, error: Error?) {
        guard characteristic.uuid == orderID else { return }
        if let error = error { isBusy = false; status = "تعذر الإرسال: \(error.localizedDescription)"; return }
        chunkIndex += 1
        writeNextChunk(peripheral, characteristic)
    }
    func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard characteristic.uuid == ackID, let data = characteristic.value,
              let ack = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return }
        let accepted = ack["accepted"] as? Bool ?? false
        isBusy = false; waitingForAck = false
        if accepted { status = "تم استلام الطلب بنجاح. رقم الطلب: \(ack["id"] ?? "")" }
        else { status = "الكاشير لم يقبل الطلب. أعد المحاولة بنفس رقم الطلب." }
    }
}
