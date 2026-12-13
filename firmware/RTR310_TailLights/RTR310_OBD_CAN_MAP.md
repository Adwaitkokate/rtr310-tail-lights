# TVS Apache RTR 310 — Verified OBD-II CAN Bus Map

Captured live via ESP32 TWAI + Adafruit CAN-PAL (SN65HVD230) in Listen-Only mode (`GPIO 21` TX, `GPIO 22` RX, `GPIO 23` SLNT HIGH) at **`500 kbps`** across 8 sessions (~23,000+ raw frames total, `0` missed/dropped frames).

## 1. Confirmed Actionable Signals (OBD-II 6-Pin Red Connector)

| Signal | CAN ID (11-bit) | Rate | Byte | Mask | Active Match | Inactive Value | Scope / Notes |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Combined Brake Light (Front + Rear)** | **`0x120`** | ~90–100 Hz | `B1` | `0x30` (or `0x10`) | **`0x10`** (`0x1n`) | `0x20` (`0x2n`) | Flips `100%` reliably when **either** Front Brake lever OR Rear Brake pedal is pressed. Low nibble `0..E` is Bosch alive counter; `B0` is CRC8. |
| **Front Brake Sensor / Switch (ABS)** | **`0x170`** | 100 Hz | `B2` | `0x03` | **`0x01`** (`0x3D`) | `0x02` (`0x3E`) | Flips `100%` reliably on **Front Brake lever only**; stays `0x3E` when only Rear Brake pedal is pressed. |

### Saved Firmware Rule Definitions (`SignalRule`)
- `SIG_CAN_FRONT_BRAKE`: `{ enabled=1, byteIdx=2, mask=0x03, matchVal=0x01, invert=0, frameId=0x170 }`
- `SIG_CAN_REAR_BRAKE`: `{ enabled=1, byteIdx=1, mask=0x30, matchVal=0x10, invert=0, frameId=0x120 }`

---

## 2. Signals Proven NOT Broadcast on Passive OBD-II CAN
Exhaustive captures comparing **Idle**, **Left Indicator ON**, **Right Indicator ON**, **Hazards ON**, **Pass Switch (High Beam) ON**, and a **10.5-second continuous live switch-click capture** (`10,848` frames, `0` drops) proved:
- **Zero dedicated bits or one-shot CAN IDs exist** on the OBD port for **Left Indicator**, **Right Indicator**, **Hazard**, or **Headlight High Beam / Pass**.
- **`0x551` Byte `B4`** (`10 Hz`) mirrors **12V battery voltage sag** under electrical load while the engine is off:
  - Resting voltage dropped from `0xF9` to `0xF5` over 25 minutes key-ON.
  - One blinker side OR Pass switch pulled `B4` down by `-4` (`0xF9 -> 0xF5`, or `0xF5 -> 0xF1`).
  - All 4 hazards pulled `B4` down by `-8` (`0xF9 -> 0xF1`).
  - Therefore `0x551 B4` cannot reliably separate Left from Right (or indicators from Pass switch / charging voltage).

---

## 3. Complete Active CAN ID Inventory (`24` Standard 11-bit IDs at `500 kbps`)
- **~100 Hz:** `0x120` (Master Brake in `B1`), `0x150`, `0x160`, `0x170` (ABS Front Brake in `B2`), `0x174` (IMU), `0x178` (IMU), `0x17C` (IMU)
- **~90 Hz:** `0x125`
- **50 Hz:** `0x140`, `0x151` (`B2..B6` elapsed clock/range drift)
- **20 Hz:** `0x353`, `0x450`, `0x451`
- **10 Hz:** `0x165` (ADC/sensor `B3` jitter), `0x175`, `0x350` (`B0`/`B3` battery/time drift), `0x351`, `0x352`, `0x354` (all zero), `0x550` (`B0` +1/sec uptime counter), `0x551` (`B1`/`B4` electrical voltage), `0x570` (all zero)
- **1 Hz:** `0x455` (counter), `0x5D1` (all zero cluster/diag)
