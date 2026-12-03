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
      "qty": 1,
      "price": 0,
      "currency": "EGP",
      "options": []
    }
  ]
}
```

The customer app must build its offline menu from a versioned menu package prepared before departure. Preserve item IDs, names, images, prices, currencies, and options from the existing FRESHLY menu. Do not silently substitute prices if the local menu package is missing or stale; show its menu version and require cashier confirmation.

## Acknowledgement

The cashier sends a compact two-byte notification to fit the default BLE payload:

- `OK` — accepted, including a duplicate order ID already present in the cashier.
- `NO` — rejected; the customer keeps the cart and can correct and resend.

Customer apps save an unacknowledged order locally. If Bluetooth disconnects or the app restarts before the positive acknowledgement, they reconnect and resend the same stable order ID. The cashier deduplicates it before inserting.

## Cashier WebView bridge

The cashier page exposes:

```js
window.receiveBluetoothOrder(jsonStringOrObject)
```

It returns `{ok, id, duplicate}` on acceptance or `{ok:false, error}` on rejection. The native Android host must call this only after complete-frame validation. The method stores accepted orders in the existing held-order localStorage data and refreshes the pending-order views. When internet returns, the cashier syncs unsynced Bluetooth orders to the existing Firebase `pendingOrders` path using a transaction and stable IDs; the existing Firebase configuration and other business data are left intact.

## Safety and acceptance criteria

1. The cashier page validates version, ID, currency, total, cart length, quantities, item fields, and that the total matches the line items before accepting an order.
2. Use stable order IDs, sequential write-with-response chunks, newline framing, per-device reassembly, and application acknowledgements.
3. Do not delete the customer's queued order until a positive cashier acknowledgement arrives.
4. Do not claim delivery based only on BLE connection or GATT write success.
5. Test Android cashier with Android and iPhone customers, repeated sends, disconnects mid-transfer, five clients, and cashier app restart before field use.
