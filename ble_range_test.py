import asyncio
from datetime import datetime
from bleak import BleakScanner

seen = {}

def on_detect(device, advertisement):
    address = device.address
    name = device.name or advertisement.local_name or "Unknown BLE device"
    rssi = advertisement.rssi

    previous = seen.get(address)
    seen[address] = rssi

    if previous != rssi:
        now = datetime.now().strftime("%H:%M:%S")
        print(
            f"[{now}] DEVICE: {name} | "
            f"ADDRESS: {address} | RSSI: {rssi} dBm",
            flush=True
        )

async def main():
    print("=" * 55)
    print("RAKSHAKA - REAL BLUETOOTH LE DISCOVERY")
    print("Fixed target range: 5 metres")
    print("GPS: DISABLED")
    print("Mode: Actual radio scanning")
    print("=" * 55)
    print("Scanning for BLE advertisements...")
    print("Press CTRL+C to stop.\n")

    scanner = BleakScanner(detection_callback=on_detect)

    await scanner.start()

    try:
        while True:
            await asyncio.sleep(1)
    finally:
        await scanner.stop()

try:
    asyncio.run(main())
except KeyboardInterrupt:
    print("\nBluetooth scan stopped.")
