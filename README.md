# Apache RTR 310 Tail Lights

A personal project adding two 17-LED strips under the rear tail cowl of my Apache RTR 310, controlled wirelessly from an ESP32 and an Android companion app.

## Overview

Instead of cutting into the bike's wiring harness, the bike setup connects over the instrument cluster Bluetooth link so brake light, turn indicator, and hazard states update the rear strips alongside custom color patterns from the phone app.

## What Is in This Repo

- `android/`: Kotlin and Jetpack Compose Android app (`Signals`, `Studio`, `Presets`, `Test Bench`, and wireless firmware updates)
- `firmware/RTR310_TailLights/`: ESP32 sketch and lighting / Bluetooth handlers (also includes optional bench test helpers)
- `docs/WIRING_AND_SETUP.md`: Pinout, power notes, and setup steps
- `docs/media/`: Real bike tail photos, bench harness wiring photo, and app screens

## Photos

![Installed bike tail lights](docs/media/rtr310-bike-installed-rainbow.webp)

![Bench harness and ESP32 wiring](docs/media/rtr310-hardware-harness.webp)

![Signals and Studio app screens](docs/media/rtr310-app-studio-rainbow.webp)

## Related

- Portfolio & video demo: https://adwaitkokate.github.io/#rtr310
