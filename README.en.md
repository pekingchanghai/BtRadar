# Bluetooth Radar · BtRadar

[![Android CI](https://github.com/pekingchanghai/BtRadar/actions/workflows/android.yml/badge.svg)](https://github.com/pekingchanghai/BtRadar/actions/workflows/android.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-37E0C8.svg)](LICENSE)

A tiny Android utility that helps you find connected / paired Bluetooth devices — earbuds, bands, trackers — by **live signal strength (RSSI)**, with a pitch-shifting "hot & cold" beep and vibration.

- **Free, no ads, no network permission, no tracking, open source (MIT)**
- **Version:** v1.1.6 (versionCode 8) · ~1.6 MB · Android 8.0+ (minSdk 26)
- **Download:** <https://github.com/pekingchanghai/BtRadar/releases/latest>
- **Source:** Kotlin + Jetpack Compose, in [`BtRadar/`](BtRadar)
- **简体中文:** see [README.md](README.md)

## Screenshots

| Device list | Radar (live signal) | About | Tip the developer |
| --- | --- | --- | --- |
| ![Device list](screenshots/en_01_device_list.png) | ![Radar](screenshots/en_03_radar_signal.png) | ![About](screenshots/en_05_about.png) | ![Donate](screenshots/en_06_donate_wechat.png) |

> Screenshots are rendered from the real Compose UI via Robolectric; the device names and signal curve in the screenshots are simulated test data.

## How to use

1. Pair / connect the target device in system **Settings → Bluetooth**.
2. Open BtRadar. **Connected** and **Paired** devices are listed in two sections; tap the target to open the radar page.
3. Walk around slowly and watch the dBm reading — closer to 0 means closer. Turn on **Sound** to hear the beep get faster and higher as you get closer. **Vibrate** follows the same beat, and **Peak** remembers the strongest reading you have reached.

## How it works (and why some earbuds can't be ranged)

Android has no public API that returns the RSSI of an arbitrary connected device, so BtRadar tries three sources and uses whichever gives a reading first:

1. **BLE advertising** — scans at low latency and matches by address or advertised name (the BLE address of dual-mode earbuds may differ from their Classic MAC).
2. **BLE GATT polling** — connects over LE (`connectGatt`) and calls `readRemoteRssi()` every 0.5 s; retries 3 times before giving up.
3. **Classic discovery** — `startDiscovery()` fallback for Classic devices that are not connected (e.g. in pairing mode).

Connected-device detection uses `BluetoothAdapter.getProfileProxy` (A2DP, Headset, HID, A2DP Sink, Headset Client, LE Audio) because `BluetoothManager.getConnectedDevices` only works for GATT profiles.

**Known limit:** a Classic-only (single-mode) earbud that, once connected, neither advertises BLE nor accepts an LE connection exposes no RSSI to third-party apps. The built-in **Diagnostic log** (About → Diagnostic log) records all three attempts, GATT status codes and scan results so the reason can be verified instead of guessed.

## Build

Requirements: JDK 21, Android SDK (platform `android-37.2`, build-tools 37.0.0). `compileSdk 37`, `minSdk 26`, AGP 9.5, Kotlin 2.5, Gradle 9.6.1 wrapper.

```bash
cd BtRadar
./gradlew testDebugUnitTest assembleDebug
```

Screenshot tests render the Compose UI headlessly with Robolectric (zh-CN, zh-TW, en-US) into `app/build/screenshots/`. Release builds use `keystore.properties` + `keystore/btradar-release.jks` when present, otherwise fall back to the debug key.

## Privacy

No `INTERNET` permission, no third-party SDKs, no analytics. Bluetooth names/addresses and preferences stay on the device. See the [privacy policy](https://btradar-download.app.workbuddy.host/privacy.html).

## Support

If BtRadar helped you find something important, you can tip the developer inside the app (WeChat Pay / Alipay) — completely voluntary, it unlocks nothing. Sharing the app with a friend helps just as much.

## License

[MIT](LICENSE)
