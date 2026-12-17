# SonyLink Pro

**Open-source, ultra-fast wireless camera controller, offline AI voice trigger, and raw PTP/IP file transfer app for Sony Alpha & ZV cameras.**

[![Download Latest APK](https://img.shields.io/badge/Download-Latest%20APK%20(v17.0.0)-FF6D00?style=for-the-badge&logo=android&logoColor=white)](https://github.com/makaradhwaj420-cyber/Sonylinkpro/releases/latest)

---

## Why SonyLink Pro?

- **Blazing-Fast Raw Transfer (64 KB Direct Disk Streaming):** Streams original-quality **JPG, RAW (`.ARW`), and 4K/MP4 videos** straight from your camera's Wi-Fi PTP/IP socket (`15740`) to Android storage—skipping heavy HTTP/XML overhead and 2MP compression. Tested up to **10–25x faster** than stock companion apps.
- **100% Offline AI Voice Control ("Hey Sony"):** Built-in **Vosk** on-device speech recognition works completely offline while your phone is connected to camera Wi-Fi:
  - *"Hey Sony, click a photo"*
  - *"Hey Sony, start video recording"*
  - *"Hey Sony, stop recording"*
- **Live View + Full Exposure & Mode Control:** Real-time wireless Live View monitor with **Shooting Mode switcher (`iAuto`, `P`, `A`, `S`, `M`, `Movie`, `S&Q`)**, **ISO**, **Shutter Speed**, **Aperture**, and **White Balance** controls.
- **Auto-Switch Wireless File Manager:** Tapping **Files** automatically switches the camera into Wireless Contents Transfer mode, scans `DCIM` / `PRIVATE` / `M4ROOT`, lets you filter by **JPG / RAW / Videos**, and batch-downloads in original quality.

---

## Tested & Compatible Cameras

- **Verified on:** Sony **ZV-E10 (Mark I)**
- **Expected to work on similar Sony PTP/IP Wi-Fi bodies:** Sony **a6100, a6400, a6600, a7 III, a7 IV, a7C, ZV-1, RX100 VII** *(via Smartphone Connect / Ctrl w/ Smartphone over 2.4 GHz Wi-Fi Direct)*.

---

## Quick Setup Guide

1. **Download & Install:** Grab `SonyLinkPro-v17.0.0.apk` from the [**Latest Release**](https://github.com/makaradhwaj420-cyber/Sonylinkpro/releases/latest) and allow *Install unknown apps* on Android.
2. **Camera Wi-Fi:** On your Sony camera, enable **Smartphone Connect / Ctrl w/ Smartphone** and connect your phone to the camera's Wi-Fi (`192.168.122.1`).
3. **Connect & Shoot:** Open **SonyLink Pro**, tap **Direct PTP Connect**, grant **Nearby Wi-Fi / Location / Microphone / Photos & Videos** permissions, and start shooting!

---

## Built With

- Kotlin & Jetpack Compose (Android 8.0+ / API 26+)
- Custom Sony SDIO / PTP/IP TCP Client (`192.168.122.1:15740`)
- [Vosk Offline Speech Recognition](https://alphacephei.com/vosk/) (`vosk-android:0.3.75`)
