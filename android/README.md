# FRESHLY Offline Bluetooth apps

The Android build creates two separate APKs:

- `freshly-cashier-debug.apk` — install only on the cashier's Samsung Galaxy A25 5G. It contains the existing cashier web interface in a local WebView and advertises the Bluetooth order service.
- `freshly-customer-debug.apk` — install on Android customer phones. It contains the offline menu catalog and product photos, five menu languages, quantity controls, room/notes fields, and Bluetooth order sending.

## Use

1. Install the cashier APK on the cashier phone and open it.
2. Tap **وضع الكاشير — استقبال الطلبات** and allow Bluetooth permissions.
3. Keep the cashier app open and Bluetooth enabled.
4. Customers install the separate customer APK before the trip. During the trip, open it, select products, tap **البحث عن الكاشير**, connect, and send the order.
5. The customer cart clears only after the cashier confirms receipt with the app-level Bluetooth acknowledgement.
6. The cashier keeps orders locally; when internet returns, the existing Firebase pending-orders queue receives the unsynced Bluetooth orders.

No router, mobile data, or internet connection is needed for the Bluetooth order transfer itself. Both apps should remain in the foreground while connecting and sending. The five-device limit is configured on the cashier, but simultaneous five-phone operation still requires real-device acceptance testing.

## iPhone

The native iPhone customer-app source is under `ios/`. The simulator build is only a compile check; installing on an actual iPhone requires an Apple-signed device build and provisioning profile.
