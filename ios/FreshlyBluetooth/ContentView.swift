import SwiftUI
import UIKit
import CoreBluetooth

struct MenuCategory: Decodable, Identifiable {
    let id: String
    let nameAr: String
    let nameEn: String
    let nameFr: String
    let nameDe: String
    let nameRu: String
}
struct MenuItem: Decodable, Identifiable {
    let id: String
    let categoryId: String
    let priceEgp: Double
    let nameAr: String
    let nameEn: String
    let nameFr: String
    let nameDe: String
    let nameRu: String
    let available: Bool
    let imageUrl: String
}
struct MenuPackage: Decodable {
    let categories: [MenuCategory]
    let items: [MenuItem]
}
struct CartLine: Codable {
    let id: String
    let name: String
    let quantity: Int
    let price: Double
    let currency: String
}

struct ContentView: View {
    @StateObject private var ble = CashierBluetooth()
    @State private var package: MenuPackage? = nil
    @State private var quantities: [String: Int] = [:]
    @State private var selectedCategory = "all"
    @State private var customer = ""
    @State private var room = ""
    @State private var notes = ""
    @State private var language = "ar"
    private var total: Double {
        guard let items = package?.items else { return 0 }
        return items.reduce(0) { sum, item in sum + item.priceEgp * Double(quantities[item.id] ?? 0) }
    }
    private var selectedItems: [MenuItem] {
        (package?.items ?? []).filter { (quantities[$0.id] ?? 0) > 0 }
    }
    var body: some View {
        NavigationStack {
            VStack(spacing: 8) {
                HStack {
                    Text("FRESHLY").font(.title2.bold())
                    Spacer()
                    Picker(ui("Language", "اللغة"), selection: $language) {
                        Text("عربي").tag("ar"); Text("EN").tag("en"); Text("FR").tag("fr"); Text("DE").tag("de"); Text("RU").tag("ru")
                    }.pickerStyle(.menu)
                }
                Text(ble.status).font(.caption).multilineTextAlignment(.center)
                HStack {
                    Button(ui("Find cashier", "البحث عن الكاشير")) { ble.scan() }.buttonStyle(.borderedProminent)
                    Text(ui("Offline", "بدون إنترنت")).font(.caption).foregroundStyle(.secondary)
                }
                if let p = package {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack {
                            categoryButton("all", ui("All", "الكل"))
                            ForEach(p.categories) { c in categoryButton(c.id, categoryName(c)) }
                        }
                    }
                    List {
                        ForEach(p.items.filter { $0.available && (selectedCategory == "all" || $0.categoryId == selectedCategory) }) { item in
                            HStack {
                                if let imageName = item.imageUrl.split(separator: "/").last.map(String.init),
                                   let imagePath = Bundle.main.path(forResource: imageName, ofType: nil) ?? Bundle.main.path(forResource: imageName, ofType: nil, inDirectory: "Resources"),
                                   let uiImage = UIImage(contentsOfFile: imagePath) {
                                    Image(uiImage: uiImage).resizable().scaledToFill().frame(width: 62, height: 62).clipped().cornerRadius(8)
                                } else {
                                    Image(systemName: "cup.and.saucer").frame(width: 62, height: 62)
                                }
                                VStack(alignment: .leading) {
                                    Text(itemName(item)).font(.subheadline.bold())
                                    Text("\(Int(item.priceEgp)) EGP").font(.caption).foregroundStyle(.secondary)
                                }
                                Spacer()
                                Button("−") { change(item, -1) }.buttonStyle(.bordered)
                                Text("\(quantities[item.id] ?? 0)").monospacedDigit()
                                Button("+") { change(item, 1) }.buttonStyle(.borderedProminent)
                            }
                        }
                    }
                    VStack(spacing: 6) {
                        TextField(ui("Customer name (optional)", "اسم العميل (اختياري)"), text: $customer).textFieldStyle(.roundedBorder)
                        TextField(ui("Room number (optional)", "رقم الغرفة (اختياري)"), text: $room).textFieldStyle(.roundedBorder)
                        TextField(ui("Notes / Add-ons", "ملاحظات / إضافات"), text: $notes).textFieldStyle(.roundedBorder)
                        HStack {
                            Text("\(ui("Total", "الإجمالي")): \(Int(total)) EGP").bold()
                            Spacer()
                            Button(ui("Send order", "إرسال الطلب")) { sendOrder() }
                                .buttonStyle(.borderedProminent)
                                .disabled(selectedItems.isEmpty || !ble.isConnected || ble.isBusy)
                        }
                    }.padding(.horizontal, 8)
                } else {
                    ProgressView(ui("Loading offline menu...", "تحميل المنيو المرفق..."))
                }
            }
            .padding(8)
            .navigationTitle(ui("FRESHLY Order", "طلب FRESHLY"))
            .onAppear(perform: loadPackage)
        }
    }
    @ViewBuilder private func categoryButton(_ id: String, _ title: String) -> some View {
        Button(title) { selectedCategory = id }.buttonStyle(.bordered).tint(selectedCategory == id ? .blue : .gray)
    }
    private func loadPackage() {
        guard let url = Bundle.main.url(forResource: "menu-package", withExtension: "json") ?? Bundle.main.url(forResource: "menu-package", withExtension: "json", subdirectory: "Resources"),
              let data = try? Data(contentsOf: url),
              let decoded = try? JSONDecoder().decode(MenuPackage.self, from: data) else {
            ble.status = "ملف المنيو غير موجود داخل التطبيق."; return
        }
        package = decoded
    }
    private func categoryName(_ c: MenuCategory) -> String {
        switch language { case "en": return c.nameEn; case "fr": return c.nameFr; case "de": return c.nameDe; case "ru": return c.nameRu; default: return c.nameAr }
    }
    private func ui(_ english: String, _ arabic: String) -> String {
        switch language {
        case "en": return english
        case "de":
            let values = ["Language":"Sprache","Find cashier":"Kasse suchen","Offline":"Offline","All":"Alle","Total":"Gesamt","Customer name (optional)":"Kundenname (optional)","Room number (optional)":"Zimmernummer (optional)","Notes / Add-ons":"Notizen / Zusätze","Send order":"Bestellung senden","Loading offline menu...":"Offline-Menü wird geladen...","FRESHLY Order":"FRESHLY Bestellung"]
            return values[english] ?? arabic
        case "fr":
            let values = ["Language":"Langue","Find cashier":"Trouver la caisse","Offline":"Hors ligne","All":"Tout","Total":"Total","Customer name (optional)":"Nom du client (facultatif)","Room number (optional)":"Numéro de chambre (facultatif)","Notes / Add-ons":"Notes / suppléments","Send order":"Envoyer la commande","Loading offline menu...":"Chargement du menu hors ligne...","FRESHLY Order":"Commande FRESHLY"]
            return values[english] ?? arabic
        case "ru":
            let values = ["Language":"Язык","Find cashier":"Найти кассу","Offline":"Офлайн","All":"Все","Total":"Итого","Customer name (optional)":"Имя клиента (необязательно)","Room number (optional)":"Номер комнаты (необязательно)","Notes / Add-ons":"Примечания / добавки","Send order":"Отправить заказ","Loading offline menu...":"Загрузка офлайн-меню...","FRESHLY Order":"Заказ FRESHLY"]
            return values[english] ?? arabic
        default: return arabic
        }
    }
    private func itemName(_ item: MenuItem) -> String {
        switch language { case "en": return item.nameEn; case "fr": return item.nameFr; case "de": return item.nameDe; case "ru": return item.nameRu; default: return item.nameAr }
    }
    private func change(_ item: MenuItem, _ delta: Int) {
        quantities[item.id] = max(0, min(99, (quantities[item.id] ?? 0) + delta))
    }
    private func sendOrder() {
        let lines = selectedItems.map { item in
            CartLine(id: item.id, name: itemName(item), quantity: quantities[item.id] ?? 0, price: item.priceEgp, currency: "EGP")
        }
        let id = "BT-" + UUID().uuidString
        let payload: [String: Any] = [
            "version": 1, "id": id, "customer": customer.isEmpty ? "ضيف" : customer,
            "date": ISO8601DateFormatter().string(from: Date()).prefix(10).description,
            "currency": "EGP", "roomNumber": room, "notes": notes,
            "total": total,
            "cart": lines.map { ["id":$0.id,"name":$0.name,"qty":$0.quantity,"price":$0.price,"currency":$0.currency] }
        ]
        guard let data = try? JSONSerialization.data(withJSONObject: payload),
              let json = String(data: data, encoding: .utf8) else { return }
        ble.send(json) {
            quantities.removeAll()
            customer = ""; room = ""; notes = ""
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
    private var chunks = [Data]()
    private var chunkIndex = 0
    private var completion: (() -> Void)?
    private var pendingOrderData: Data? = UserDefaults.standard.data(forKey: "freshly_pending_ble_order")
    @Published var status = "فعّل Bluetooth ثم ابحث عن الكاشير."
    @Published var isConnected = false
    private var notificationReady = false
    @Published var isBusy = false

    override init() { super.init(); central = CBCentralManager(delegate: self, queue: .main) }
    func scan() {
        guard central.state == .poweredOn else { status = "Bluetooth غير متاح."; return }
        status = "جارٍ البحث عن كاشير FRESHLY..."
        central.scanForPeripherals(withServices: [serviceID], options: nil)
    }
    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        if central.state != .poweredOn { status = "فعّل Bluetooth أولاً." }
    }
    func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral, advertisementData: [String : Any], rssi RSSI: NSNumber) {
        cashier = peripheral; central.stopScan(); peripheral.delegate = self
        status = "تم العثور على الكاشير، جارٍ الاتصال..."; central.connect(peripheral)
    }
    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        isConnected = false; notificationReady = false; status = "تم الاتصال، جارٍ تفعيل تأكيد الطلب..."; peripheral.discoverServices([serviceID])
    }
    func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        isConnected = false; status = "فشل الاتصال بالكاشير."
    }
    func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        isConnected = false; notificationReady = false; isBusy = false
        orderCharacteristic = nil; ackCharacteristic = nil
        chunks.removeAll(); chunkIndex = 0
        status = "انقطع الاتصال. سيعاد إرسال الطلب المعلّق عند الاتصال مجدداً."
    }
    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        guard let service = peripheral.services?.first(where: { $0.uuid == serviceID }) else { status = "خدمة الكاشير غير موجودة."; return }
        peripheral.discoverCharacteristics([orderID, ackID], for: service)
    }
    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        for c in service.characteristics ?? [] {
            if c.uuid == orderID { orderCharacteristic = c }
            if c.uuid == ackID { ackCharacteristic = c; peripheral.setNotifyValue(true, for: c) }
        }
        status = "تم العثور على خصائص الكاشير، جارٍ تفعيل التأكيد..."
    }
    func peripheral(_ peripheral: CBPeripheral, didUpdateNotificationStateFor characteristic: CBCharacteristic, error: Error?) {
        guard characteristic.uuid == ackID, error == nil, characteristic.isNotifying else {
            status = "تعذر تفعيل تأكيد الطلب على Bluetooth."; isConnected = false; return
        }
        notificationReady = true
        isConnected = true
        status = "متصل بالكاشير وجاهز لإرسال الطلب."
        if let pending = pendingOrderData, let order = orderCharacteristic {
            status = "إعادة إرسال الطلب السابق للتحقق من استلامه..."
            startTransfer(pending, peripheral, order)
        }
    }
    func send(_ json: String, completion: @escaping () -> Void) {
        guard isConnected && notificationReady, let peripheral = cashier, let characteristic = orderCharacteristic else {
            status = "اتصل بالكاشير أولاً."; return
        }
        let data: Data
        if let pending = pendingOrderData {
            data = pending
        } else {
            guard let fresh = json.data(using: .utf8) else { return }
            data = fresh
            pendingOrderData = fresh
            UserDefaults.standard.set(fresh, forKey: "freshly_pending_ble_order")
        }
        self.completion = completion
        startTransfer(data, peripheral, characteristic)
    }
    private func startTransfer(_ data: Data, _ peripheral: CBPeripheral, _ characteristic: CBCharacteristic) {
        var framed = data
        if framed.last != 0x0A { framed.append(0x0A) }
        let size = max(20, peripheral.maximumWriteValueLength(for: .withResponse))
        chunks = stride(from: 0, to: framed.count, by: size).map { framed.subdata(in: $0..<min($0 + size, framed.count)) }
        chunkIndex = 0; isBusy = true
        writeNext(peripheral, characteristic)
    }
    private func writeNext(_ peripheral: CBPeripheral, _ characteristic: CBCharacteristic) {
        guard chunkIndex < chunks.count else { status = "أُرسل الطلب، في انتظار تأكيد الكاشير..."; return }
        peripheral.writeValue(chunks[chunkIndex], for: characteristic, type: .withResponse)
    }
    func peripheral(_ peripheral: CBPeripheral, didWriteValueFor characteristic: CBCharacteristic, error: Error?) {
        guard characteristic.uuid == orderID else { return }
        if error != nil { isBusy = false; status = "فشل إرسال الطلب؛ أعد المحاولة."; return }
        chunkIndex += 1; writeNext(peripheral, characteristic)
    }
    func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard characteristic.uuid == ackID, let data = characteristic.value,
              let result = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines) else { return }
        isBusy = false
        if result == "OK" {
            status = "تم استلام الطلب بنجاح لدى الكاشير."
            UserDefaults.standard.removeObject(forKey: "freshly_pending_ble_order")
            pendingOrderData = nil
            completion?(); completion = nil
        } else if result == "NO" {
            status = "لم يقبل الكاشير الطلب. راجع السلة وأعد الإرسال."
            UserDefaults.standard.removeObject(forKey: "freshly_pending_ble_order")
            pendingOrderData = nil
            completion = nil
        }
    }}
