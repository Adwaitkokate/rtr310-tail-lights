# TVS Apache RTR 310 — Smart NeoPixel Tail Light System

Complete hardware wiring, dual-telemetry protocol design (RTR 310 Cluster BLE + Adafruit CAN Pal OBD CAN), and build guide for the **NodeMCU ESP32** firmware and **Android** companion app.

---

## 1. Hardware Bill of Materials

- **Controller**: NodeMCU ESP32 (`ESP-WROOM-32` / NodeMCU-32S)
- **LED Strips**: 2 × **17 WS2812B (NeoPixel)** 5 V addressable RGB LEDs (34 LEDs total — 17 LH + 17 RH under tail cowl)
- **CAN Transceiver (Optional / OBD Mode)**: **Adafruit CAN Pal** (`TJA1051T/3`, 3.3 V logic compatible with onboard 5 V charge pump)
- **Power Supply**: Automotive **12 V → 5 V DC-DC Buck Converter (≥ 3 A)**
- **Protection Components**:
  - 2 × **330 Ω** resistors (in series on LH & RH LED data lines near strip `DIN`)
  - 1 × **470 µF–1000 µF (≥ 10 V)** electrolytic capacitor across 5 V & GND at the LED power feed
  - Optional: **74AHCT125** 3.3 V → 5 V level shifter if using long data wires to the tail strips
  - In-line **3 A–5 A fuse** on the 12 V input from the bike

---

## 2. NodeMCU ESP32 Pinout & Wiring

The chosen GPIOs avoid ESP32 boot-strapping pins (`0, 2, 5, 12, 15`), SPI flash pins (`6–11`), USB serial (`1, 3`), and input-only pins (`34–39`) for outputs.

| Function | NodeMCU ESP32 Pin | Connects To | Notes |
| :--- | :--- | :--- | :--- |
| **LH Strip Data** | `GPIO 18` | Left 17-LED Strip `DIN` | Hardware RMT Ch 0 (via 330 Ω resistor) |
| **RH Strip Data** | `GPIO 19` | Right 17-LED Strip `DIN` | Hardware RMT Ch 1 (via 330 Ω resistor) |
| **CAN TX** | `GPIO 21` | Adafruit CAN Pal `TX` | Native ESP32 TWAI TX |
| **CAN RX** | `GPIO 22` | Adafruit CAN Pal `RX` | Native ESP32 TWAI RX |
| **CAN Silent** | `GPIO 23` | Adafruit CAN Pal `SLNT` | Driven `HIGH` for Listen-Only safety on the bike bus (`LOW` only for bench TX testing) |
| **CAN Pal Power** | `3V3` / `GND` | CAN Pal `Vcc` / `GND` | CAN Pal uses 3.3 V logic & internal 5 V charge pump |
| **Bike CAN Bus** | *(CAN Pal Terminal)* | OBD `CANH` / `CANL` (+ `GND`) | **CRITICAL: Set the CAN Pal 120 Ω termination switch to `OFF`** when connected to the bike |
| **5 V Power** | `VIN` (`5V`) + `GND` | 12 V → 5 V Buck Output | Share common ground between Buck, ESP32, CAN Pal, and both LED strips |

### Critical Bike Safety Warnings
1. **120 Ω Termination Switch OFF**: The RTR 310's CAN bus is already terminated between the ECU and instrument cluster. Leaving the CAN Pal's 120 Ω switch ON introduces a third resistor (~40 Ω total bus impedance) and can trigger ECU/ABS communication errors. Keep it **OFF** on the bike.
2. **Silent / Listen-Only Mode**: The firmware defaults to **CAN Silent (`SLNT = HIGH` + `TWAI_MODE_LISTEN_ONLY`)**, meaning the ESP32 physically cannot transmit or disturb motorcycle CAN traffic.
3. **Switched vs. Constant 12 V**: Wire the buck converter input to a **switched 12 V ignition line** (e.g., tail/number-plate light supply or switched accessory fuse) to avoid parasitic battery drain while parked. If wired to constant battery 12 V, enable the firmware's voltage/idle auto-sleep settings.

---

## 3. Dual Signal Input Modes

### Mode A: Wireless BLE Cluster (`TVSBT...`)
- **GATT Service**: `5456534D-5647-5341-5342-454E544F5251` (`TVSMVGSASBENTORQ`)
- **Write Char (`SR`)**: `00005352-0000-1000-8000-00805f9b34fb`
- **Notify Char (`ST`)**: `00005354-0000-1000-8000-00805f9b34fb`
- **Wire Protocol**: 20-byte big-endian frames (`0x5A` inbound / `0x5B` outbound, `0xFF` end). Bytes `2..18` are XORed with `0xEA`.
- **Keepalive**: ESP32 writes `0x5B 0x4A` every `2000 ms` (stream stops ~9 s if keepalives stop; ignition off is detected by telemetry silence).
- **Default Known RTR 310 Offsets**:
  - **Indicators / Hazard**: Frame `0x11`, byte `12` → `0x00` Off, `0x01` Right, `0x02` Left, `0x03` Hazard.
  - **Side Stand**: Frame `0x11`, byte `3` bit `0x40`.
  - **Brake & Kill Switch**: Share frame `0x11`, byte `3` (exact brake bitmask can be discovered live in 30 seconds using the app's **Signal Learner** tab and saved directly to ESP32 flash).
  - **Speed / RPM / Battery**: Frame `0x10` byte `2` (km/h), `0x10` bytes `17..18` (RPM), `0x18` byte `11` (`V * 10`).

### Mode B: Wired OBD CAN Bus (Adafruit CAN Pal)
- Uses ESP32's native **TWAI** controller pinned to **Core 1** with a 128-frame ISR queue.
- Configurable baud rate (`500 kbps` default, `250 kbps`, `1000 kbps`).
- Arbitration IDs, byte offsets, and bitmasks for Brake, Left/Right Indicators, Hazard, Speed, and RPM are **fully configurable from the Android app** via the **Signal Learner** page and stored in ESP32 NVS flash (`Preferences`).

---

## 4. ESP32 Architecture (Zero Dropped CAN Frames, No WebSockets)
- **Core 0**: `NimBLE-Arduino` stack (~45 KB RAM). Runs BLE Peripheral for the Android app, and optionally Dual-Role BLE Central for the RTR 310 cluster when BLE Cluster mode is active. Wi-Fi remains **100% OFF**.
- **Core 1**:
  - `TaskCanRx` (Priority 5): Blocking `twai_receive()` directly off hardware ISR queue.
  - `TaskLedEngine` (Priority 3, 60 FPS): Signal priority arbitration + procedural RGB engine driving two separate hardware RMT channels (`17` LH + `17` RH, ~0.5 ms non-blocking transfer).
- **BLE OTA**: Firmware updates stream directly from the Android app over the custom BLE GATT OTA characteristic (`0x0005`) using ESP32's `Update` library with dual-OTA partitioning.

---

## 5. Flashing the Firmware

### Using Arduino IDE
1. Install **ESP32 by Espressif Systems** (tested on `3.3.8`).
2. Install libraries: **`NimBLE-Arduino`** (`2.x`) and **`FastLED`** (`3.x`).
3. Open `firmware/RTR310_TailLights/RTR310_TailLights.ino`.
4. Select Board: **NodeMCU-32S** (uses `1.2MB APP x2 OTA`, which fits our ~743 KB binary cleanly) or **ESP32 Dev Module** with **Partition Scheme**: **`Minimal SPIFFS (1.9MB APP with OTA/128KB SPIFFS)`**.

### Using Android App (After Initial USB Flash)
Once flashed once over USB, future firmware `.bin` updates can be pushed wirelessly from the Android app's **Info → BLE Firmware Update (OTA)** screen.
