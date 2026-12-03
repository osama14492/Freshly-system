# FRESHLY Bluetooth Offline Orders — Protocol

Status: Android BLE cashier/customer transport and an iOS customer transport source are present in this branch; real-device and multi-client acceptance testing remains outstanding.

## Roles

- Cashier: Android host, advertises a BLE GATT service and accepts order writes.
- Customers: Android or iOS app, acts as BLE central/client and sends orders.
- Maximum intended party size: five customer devices. This is a target, not a verified simultaneous-connection guarantee; Android hardware/OS limits and sea-trial testing must be checked.
- Keep both apps open in the foreground while sending/receiving. Mobile operating systems restrict background BLE activity.

## GATT identifiers

Use these fixed 128-bit UUIDs in both native apps:

- Service: `b2c8f100-7d4a-4e71-9f3a-8d0f6a100001`
- Order write characteristic: `b2c8f100-7d4a-4e71-9f3a-8d0f6a100002` (Write with response)
- Acknowledgement notify characteristic: `b2c8f100-7d4a-4e71-9f3a-8d0f6a100003` (Notify)

Use UTF-8 JSON terminated by a newline. Customers send sequential acknowledged GATT writes (20-byte safe payload chunks); the cashier reassembles each connected device's bytes until the newline and only then passes the complete JSON to the cashier page. Never treat a partial write as an order.

## Order payload

```json
{
  "version": 1,
  "id": "BT-<unique-device-id>-<unique-order-id>",
  "customer": "Guest",
  "date": "YYYY-MM-DD",
  "currency": "EGP",
  "roomNumber": "optional",
  "notes": "",
  "total": 0,
  "cart": [
    {
      "id": "menu-item-id",
      "name": "Item name",
      "quantity": 1,
      "price": 0,
      "currency": "EGP",
      "options": []
    }
  ]
}
```

The customer app must build its offline menu from a versioned menu package prepared before departure. Preserve item IDs, names, images, prices, currencies, and options from the existing FRESHLY menu. Do not silently substitute prices if the local menu package is missing or stale; show its menu version and require cashier confirmation.

## Acknowledgement

Notify JSON only after the cashier accepts the complete order:

```json
{"version":1,"id":"<same-order-id>","accepted":true,"duplicate":false}
```

If the cashier already has that ID in sales or held orders, acknowledge it as accepted with `duplicate:true` and do not insert it again. On validation/storage failure return `accepted:false` with a short error code. The customer app must retain the order until it receives a positive acknowledgement; retry with the same ID.

## Cashier WebView bridge

The cashier page exposes:

```js
window.receiveBluetoothOrder(jsonStringOrObject)
```

It returns `{ok, id, duplicate}` on acceptance or `{ok:false, error}` on rejection. The native Android host must call this only after complete-frame validation. The method stores accepted orders in the existing held-order localStorage data and refreshes the pending-order views. Existing Firebase paths/configuration are untouched; Bluetooth orders remain local until a separate, deliberate sync implementation is added.

## Safety and acceptance criteria

1. Validate version, ID, currency, total, cart length, quantities, and item fields on the native side before calling the WebView bridge.
2. Use stable order IDs, checksums for chunked transfers, write-with-response, and application acknowledgements.
3. Do not delete the customer's queued order until a positive cashier acknowledgement arrives.
4. Do not claim delivery based only on BLE connection or GATT write success.
5. Test Android cashier with Android and iPhone customers, repeated sends, disconnects mid-transfer, five clients, and cashier app restart before field use.
