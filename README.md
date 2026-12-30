<div align="center">

<img src="docs/icon.png" alt="Gryphonis Logo" width="110" height="110">

# Gryphonis

**Modern open-source file manager for Android**

*Package: `dev.ronova.gryphonis` • Author: [RonovaMain](https://github.com/RonovaMain)*

[English](README.md) • [Русский](README_RU.md)

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/RonovaMain/Gryphonis"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="60"></a>

<sub>or download the APK from <a href="https://github.com/RonovaMain/Gryphonis/releases/latest">Releases</a></sub>

</div>

---

**Gryphonis** is a fast, feature-rich Android file explorer built with **Kotlin** and **Jetpack Compose**. It combines everyday file management, direct archive browsing without extraction, built-in media players, a storage analyzer, and full-featured FTP/SFTP/WebDAV tools — with zero ads or trackers.

## Screenshots

<p align="center">
  <img src="docs/images/screenshot0.png" width="32%" alt="Music" />
  <img src="docs/images/screenshot1.png" width="32%" alt="Home Screen" />
  <img src="docs/images/screenshot2.png" width="32%" alt="Home Screen Edit" />
</p>

---

## Key Features

### File Management & Navigation
* **Flexible UI:** List and grid view modes, breadcrumb navigation with a one-tap Home button, bookmarks, SD card support, and hidden files toggle.
* **Customizable Quick Access:** Configure the Home screen shortcut grid (pick any custom folders, reorder items, or pin folders directly from the explorer menu).
* **Recents Feed:** Groups newly added files (24h / 3 / 7 / 30 days) by actual modification date, complete with type filters and a *"Show in folder"* action.
* **Smart Trash Bin:** Instantly renames deleted files in place using Android's native `.trashed-<expiry>-<name>` convention without copying data or wasting storage. Supports restoring and permanent deletion.
* **Background Operations & Search:** Detailed progress dialogs (percentage, speed, ETA, cancel), recursive subfolder search, and **SHA-256** checksum calculation.

### Archives & App Bundles
* **Browse Without Extracting:** Supports `ZIP`, `7z`, and `TAR` (`gz`, `bz2`, `xz`). Photos, videos, and audio stream directly from archives without creating temporary files.
* **Split APK Installer:** Install `.apk`, `.apks` (SAI/bundletool), `.xapk`, and `.apkm` packages straight from the explorer — even from inside archives or FTP servers. Automatically selects splits matching your device (ABI, screen density, language) and extracts `OBB` data to `Android/obb`.

### Networking (FTP Server & Client)
* **Built-in FTP Server:** Configure port, credentials, read-only mode, and manage the server directly from the notification shade.
* **FTP Client:** Save connection profiles with passwords encrypted via **Android Keystore**, and perform seamless copy/paste transfers between remote servers and local storage.
* **Direct FTP Streaming:** View photos, read text, listen to music, and seek through videos straight from an FTP server without downloading (with automatic byte-range resume on connection drop).

* **Conflict control:** when a file with the same name exists, choose *Keep both*, *Replace* (folders are merged) or *Skip*, optionally for all remaining items. Works for local copy/move, network transfers and the vault.
* **File picker for other apps:** apps that ask for a file can use Gryphonis, with TV remote support and multiple selection.

### Built-in Media Players & Viewers
* **Video Player (ExoPlayer):** Gesture controls (double-tap to seek ±10s), `0.5×–2×` playback speed, fit/fill scaling, screen rotation, and auto-next playback.
* **Music Player:** Background playback with media notifications and headset controls, queue management, album art extraction (embedded tags or `cover.jpg` / `folder.jpg`), collapsible mini-player, and active track highlighting in folder lists.
* **Text & Image Viewers:** Built-in image viewer with pinch-to-zoom and a plain text viewer with editing and saving capabilities.

### Storage & Personalization
* **Storage Analyzer:** Category breakdown, interactive subfolder drill-down with size calculation, and batch deletion directly from the analyzer.
* **Theming:** Default dark ash and light cream themes, signature **Gryphonis** gradient theme, Material You dynamic colors, and 6 monochrome palettes (*Ocean, Forest, Violet, Rose, Amber, Graphite*).
* **Vault:** an ecosystem of encrypted volumes. A volume is hidden inside the app or lives in any folder of your choice; add existing volumes, create new ones, remove them from the list. Default format follows gocryptfs (per-file encryption, encrypted names, visible structure, gentle on flash) with AES-256-GCM or XChaCha20-Poly1305; the original Gryphonis format (names, dates and structure hidden) is available too. Per-volume password change and fingerprint unlock, own vault settings (auto-lock delay, screenshot block), folders inside volumes, move/copy files in from the browser, extract back, built-in viewers with no traces in history.
* **Share to Gryphonis:** pick “Save to Gryphonis” in any app’s share sheet, browse to a folder and tap “Save here” (text becomes a .txt file; the last folder is remembered).
* **Settings backup:** export themes, tiles, folders, sorting and connections to a JSON file and import them on another device (passwords are never exported).
* **SMB client:** Windows shared folders, Samba and NAS (SMB 2/3) next to FTP, SFTP and WebDAV.
* **Password-protected ZIP:** create AES-256 archives, optionally with hidden file names (the list of files is invisible without the password), browse encrypted archives in the built-in viewer after entering the password, open files from them and extract with a password prompt.
* **First-launch tour:** a short interactive guide on a fresh install (home-screen tiles, themes, theme-following icon, hidden extras). It remembers its progress and never appears for users updating from an older version; replay it any time from *Settings → Help*.
* **Localization:** Translated into **14 languages** (including full RTL layout support for Arabic) with per-app language selection on Android 13+.

---

## Quick Start: Accessing Files from PC via FTP

1. Open **Home → Tools → FTP Server**.
2. Set a port (default `2121`), username, and password, then tap **Start**.
3. Enter the displayed address (e.g., `ftp://192.168.1.50:2121`) into Windows File Explorer's address bar or **FileZilla**.

> **Note:** Plain FTP is not encrypted (FTPS is not supported). For anything beyond a trusted home network, switch the server to **SFTP** (see below).

### Encrypted sharing via SFTP

In the same screen choose **SFTP** instead of FTP (default port `2222`). Login, password, file names and contents are all encrypted (SSH-2, `ecdh-sha2-nistp256`, `aes128/256-ctr`, `hmac-sha2`). Connect with **WinSCP**, **FileZilla** or `sftp -P 2222 user@address`, and on the first connection compare the key fingerprint shown by the client with the one shown in the app. The server is built into the app, without extra libraries, and never lets a client leave the storage root.

---

## 💜 Support the Project

**Gryphonis** is free, open source and has no ads or trackers. I develop it **on my own**. If it has been useful to you, you can support its development.

<p align="center">
  <a href="https://boosty.to/ronovamain/donate"><img src="https://img.shields.io/badge/Boosty-Support-F15F2C?style=for-the-badge&logo=boosty&logoColor=white" alt="Boosty"></a>
</p>

![USDT](https://img.shields.io/badge/USDT-TRC--20-26A17B?style=for-the-badge&logo=tether&logoColor=white)

```
TXGfjW6bZvr1nv4j9Fsz6e6zCyTujV9Ggk
```

![Bitcoin](https://img.shields.io/badge/Bitcoin-BTC-F7931A?style=for-the-badge&logo=bitcoin&logoColor=white)

```
bc1qhyw7psz68hs0w0p87lz46cy7hnr83ww2nlcvp8
```

> [!WARNING]
> Send USDT only over the **TRC-20 (Tron)** network and BTC only over the **Bitcoin** network.

<sub>Hover over an address and press the copy button.</sub>

A ⭐ on the repository helps too. Thank you!

## License

This project is licensed under the **GNU General Public License v3.0** — see the [LICENSE](LICENSE) file for details (version 3 or any later version).

© 2026 Ronova. Third-party components are listed in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
