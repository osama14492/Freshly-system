# FRESHLY iPhone customer app

Native SwiftUI + CoreBluetooth customer ordering app for offline boat/sea use.

- Includes the packaged FRESHLY catalog, five languages, and product photos downloaded into the app bundle at build time.
- Scans for the FRESHLY cashier BLE service, connects, subscribes to cashier acknowledgements, and sends each order as sequential acknowledged BLE writes.
- Keeps the cart unless the cashier sends the application-level `OK` acknowledgement.
- The customer app is separate from the cashier app.

## Build on Mac

1. Install Xcode and XcodeGen.
2. Run `cd ios && xcodegen generate`.
3. Open `FreshlyBluetooth.xcodeproj`.
4. Select a development team and sign the app for a real iPhone.
5. Build and install on iPhone.

GitHub Actions also builds an **unsigned iOS Simulator app** for compile verification. That artifact is not an installable iPhone IPA. A signed device build requires an Apple Developer signing team/profile.

Keep the app in the foreground while connecting and sending orders. Background BLE delivery is not guaranteed by iOS.
