# Cloudflare IP Scanner

[![Release](https://img.shields.io/github/v/release/DarkPoesidon/CloudflareIPScanner?style=flat-square&label=Release&logo=github)](https://github.com/DarkPoesidon/CloudflareIPScanner/releases/latest)
[![License](https://img.shields.io/github/license/DarkPoesidon/CloudflareIPScanner?style=flat-square&label=License)](https://github.com/DarkPoesidon/CloudflareIPScanner/blob/main/LICENSE)

Cloudflare IP Scanner is a polished Android scanner for finding clean Cloudflare CDN IPs. It measures reachability, latency, packet loss, and optional direct-IP download speed, then lets you sort, select, and copy only the IP addresses you need.

## Android App

- Modern hamburger navigation with Scan and Settings sections.
- Dark and light mode from the side menu.
- Persistent settings and scan results after reopening the app.
- Live scan progress and result updates.
- Stop/start recovery without restarting the app.
- CIDR and custom IP input with invalid-line reporting.
- Sort results by speed, latency, or loss.
- Select individual IPs, select all, clear selection, copy selected, or copy all.
- Copy output contains only IP addresses.
- Smooth large-result rendering through recycled result rows.

## Download

Get the latest APKs from:

[https://github.com/DarkPoesidon/CloudflareIPScanner/releases/latest](https://github.com/DarkPoesidon/CloudflareIPScanner/releases/latest)

Available APK variants:

- `app-universal-debug.apk`
- `app-arm64-v8a-debug.apk`
- `app-armeabi-v7a-debug.apk`
- `app-x86_64-debug.apk`
- `app-x86-debug.apk`

For most users, install the universal APK. Advanced users can choose the APK that matches their device CPU architecture.

## Build Android

Requirements:

- Android SDK
- JDK 17

Build:

```bash
./gradlew assembleDebug
```

Outputs are generated in:

```text
app/build/outputs/apk/debug/
```

## CLI Source

The repository also keeps the Go scanner code used by the project. Build it with:

```bash
go build -o CloudflareIPScanner .
```

## Speed Test Notes

Direct-IP download testing depends on the selected IP being a valid Cloudflare CDN edge for the configured download host. Resolver IPs such as `1.1.1.1` and `1.0.0.1` are not valid CDN download targets and may correctly show `speed failed`.

For best results, test real Cloudflare CDN ranges or use a download URL hosted behind your own Cloudflare-enabled domain.

## Repository

Official repository:

[https://github.com/DarkPoesidon/CloudflareIPScanner](https://github.com/DarkPoesidon/CloudflareIPScanner)

## Credit

Made with love by WhisperInHeavn.
