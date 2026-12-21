# Mirage 幻影

An Xposed / LSPosed module that makes apps (or the whole phone) see a different device: model, build fingerprint, IMEI, SIM carrier for each slot, cell towers, Wi-Fi / Bluetooth MACs, GPS, time zone and language. English and 中文 UI.

Package: `app.mirage.zh` · LSPosed modern API (libxposed 101) · Android 10+

## What's new in 2.0
- **English + Chinese** UI with a one-tap switch (Auto / English / 中文).
- **System-wide mode**: one switch makes every app, Settings, `*#06#`, the radio info menu and the status bar show the fake values. Works by rewriting what the telephony and system services hand out, so apps outside the scope are covered too. Turn it off and reboot to go back.
- **Fake cell towers** that match the chosen carrier (MCC/MNC, TAC, cell ID, PCI, channel), with neighbours spread around the serving cell.
- **SIM 1 and SIM 2** each get their own country and carrier picker (103 countries, several carriers for the big markets). IMSI now always starts with the carrier's full MCC+MNC, ICCID uses the country's own prefix (89 + calling code) with a valid check digit, numbers are E.164.
- **Newest phones**: Pixel 8 to Pixel 11 series, Galaxy S25 / S25 Ultra / S25 Edge / S24 Ultra / A56 / A36, Xiaomi 15 / 15 Ultra, OnePlus 13, with real public fingerprints. 208 models in total.
- **iPhone profiles** (cosmetic): Apple brand and model everywhere Android exposes it, device name "iPhone", Apple-style serials, IMEIs on Apple-style TACs, and a real iOS Safari User-Agent for WebViews and `http.agent`. Apps that look deeper can still tell it is Android.
- Board / hardware / display / bootloader are generated to match the model instead of being left empty.
- Device name (Settings / Bluetooth) and browser User-Agent follow the fake model.

## Setup
1. Uninstall the old DeviceSpoof (different signature and package).
2. Install Mirage, enable it in LSPosed.
3. Per-app use: tick the apps to spoof in the LSPosed scope.
   System-wide use: also tick **System Framework**, **Phone services (com.android.phone)**, **Settings** and **System UI**, then turn on *System-wide mode* in Mirage.
4. Pick a model and carriers, tap **Save & apply**, then reboot (system-wide) or force-stop the target app.

## Limits
- Your carrier and the mobile network always see the real IMEI and SIM. Nothing is written to the modem.
- Apps that read the modem directly, native files (`/proc`, `/sys`) or use hardware attestation can still see real values.
- Location in per-app mode covers `android.location`; system-wide mode also covers Google Play services' fused location.

## Build
GitHub Actions builds, unit-tests, signs, runs the app on API 30 and 34 emulators and publishes a release for each new version. Artifacts live one day; old ones are deleted after each run.

Repository secrets: `KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

## Credits
Based on [DeviceSpoof](https://github.com/yarbtu/DeviceSpoof) by yarbtu. Model fingerprints from TheFreeman193/PIFS, Google's Pixel build list and public firmware dumps. Map: Leaflet + OpenStreetMap.
