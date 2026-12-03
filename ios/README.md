# FRESHLY iPhone customer app

This is the native iOS BLE customer-app source. It scans for the FRESHLY cashier GATT service, connects, sends newline-terminated UTF-8 JSON in acknowledged BLE chunks, and waits for the cashier's application-level acknowledgement.

## Generate the Xcode project
On a Mac with Xcode and XcodeGen installed:
`cd ios && xcodegen generate`, then open `FreshlyBluetooth.xcodeproj` and build/sign for iPhone.

The current screen is a transport/integration shell with a JSON order editor. It is **not yet the final customer menu**. The production menu must be packaged from the approved FRESHLY catalog with its exact product IDs, translations, prices, options, and images; those source menu assets are not present in this repository snapshot.

Keep the customer app foreground while connecting and sending. iOS background BLE behavior is OS-managed and is not a guarantee of delivery.
