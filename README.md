# J2ME-Deck

A modern, console-deck J2ME (`.jar`) emulator fork for Android (Android 4.0 – 16+), built on top of **JL-Mod** and **J2ME-Loader**.

[![Release](https://img.shields.io/github/v/release/Wumbo-11/J2ME-Deck?style=for-the-badge&color=5C8AFF)](https://github.com/Wumbo-11/J2ME-Deck/releases/latest)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg?style=for-the-badge)](LICENSE)
[![Ko-fi](https://img.shields.io/badge/Support_on-Ko--fi-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white)](https://ko-fi.com/wumbodumbo)

---

## Features

- **Dynamic Console-Deck Controller**
  - **Portrait:** Game screen pinned cleanly at the top; solid matte console deck at the bottom with an 8-way D-Pad, **A** (`Fire/OK`), **B** (`Back`), **Select**, and **Start**.
  - **Landscape:** Centered full-height game screen with semi-transparent controls on the left and right margins.
  - **Zero-Lag Multi-Touch:** Raw `MotionEvent` tracking with smooth thumb-sliding across the D-Pad and pre-allocated vector rendering (no GC stutters).
- **True Edge-to-Edge Immersive Mode**
  - Automatically hides the status bar, navigation bar, and top toolbar during gameplay, extending cleanly into display cutouts/notches on pure `#000000` OLED black.
- **Quick Utility Pill Bar**
  - `☰` Emulator Menu · `📷` Screenshot · `#` Pop-up `0-9 * #` Numpad (tap outside to dismiss) · `☀/🌙` Instant Dark/Light Theme · `⛶` Screen Fit / Wide Stretch toggle.
- **Built-in Offline HD Shaders (OpenGL ES 2.0+)**
  - **Sharp Pixel HD:** Crisp sub-pixel nearest scaling without blur.
  - **xBR-Lite HD:** Lightweight 1-pass diagonal edge smoothing for 2D pixel art.
- **Modern Material Launcher**
  - Clean light/dark theme palette with a one-tap Moon/Sun theme toggle in the top bar.

---

## Download

Grab the latest APK directly from [**GitHub Releases**](https://github.com/Wumbo-11/J2ME-Deck/releases/latest):
- **`JL-Mod_0.87.1-arm64-v8a.apk`** — Recommended for modern 64-bit Android phones (smaller size).
- **`JL-Mod_0.87.1-universal.apk`** — Works on all Android devices (`armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`).

> **Note:** J2ME-Deck is an emulator only and does **not** include any copyrighted game `.jar` files.

---

## Support

If you enjoy **J2ME-Deck** and want to support future updates, you can leave a voluntary tip on Ko-fi:

[![ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/wumbodumbo)

---

## Credits & License

- Upstream J2ME engine & shader pipeline: [**woesss/JL-Mod**](https://github.com/woesss/JL-Mod) & [**nikita36078/J2ME-Loader**](https://github.com/nikita36078/J2ME-Loader).
- Licensed under the [**Apache License 2.0**](LICENSE).
