# MyShare

MyShare is an Android app for transferring files directly between nearby Android phones over a local Wi-Fi connection. It is designed to avoid cloud uploads and mobile-data use during a transfer.

## Current Android features

- Home, Files, History, and Settings navigation.
- Select multiple files through Android's document picker.
- Discover nearby MyShare devices using Android Network Service Discovery (NSD).
- Optional Wi-Fi Direct peer discovery and connection.
- Receiver approval before a transfer begins.
- Authenticated encrypted transfer sessions using AES-256-GCM.
- Pairing secret exchange through a QR code; the pairing secret is protected at rest with Android Keystore.
- SHA-256 verification before received files are finalized.
- Save received files under `Downloads/MyShare` on supported Android versions.
- Transfer history with sent/received filters, search, details, and deletion.
- Partial receive staging to support retry/resume after an interrupted transfer.
- Foreground services and notifications for receiving and sending.
- Per-transfer cancellation and bounded transfer metadata.

## Requirements

- Android 7.0 (API 24) or newer.
- Wi-Fi enabled on both phones.
- Nearby devices permission on Android 13+, or location permission on older Android versions for Wi-Fi discovery.
- Both devices should be on the same local Wi-Fi network or hotspot for standard discovery. Wi-Fi Direct support depends on the phone's hardware and Android implementation.
- Both phones must use the same MyShare pairing secret.

## Build

The repository's GitHub Actions workflow installs Gradle 8.9 and Java 17, runs local unit tests, builds the debug APK, and uploads it as an Actions artifact.

To build locally with Gradle installed:

```bash
gradle testDebugUnitTest
gradle assembleDebug
```

The debug APK is created at:

```
app/build/outputs/apk/debug/app-debug.apk
```

## Important testing status

A successful GitHub Actions build verifies compilation and the configured unit tests. It does **not** prove that two physical phones can discover one another, establish Wi-Fi Direct, complete an encrypted transfer, save files, or resume after a real network interruption.

Before release, test at least:

1. Small photo and document transfers in both directions.
2. Large video transfers and multi-file batches.
3. Wrong pairing secret and receiver decline.
4. Cancel on sender and Stop Receiving on receiver.
5. Disconnect Wi-Fi during a transfer, reconnect, and retry to verify resume.
6. Low-storage and duplicate-filename behavior.
7. Background operation with the screen locked on both devices.
8. Compatibility across different Android versions and phone manufacturers.

## Current limitations

- This repository currently targets Android; iOS, Windows, and macOS clients are not implemented.
- Wi-Fi Direct availability and behavior vary by manufacturer.
- Physical two-phone interoperability and the full interruption/resume matrix remain to be verified.
- The current pairing QR contains the pairing secret. Only share it with a trusted device and do not post it publicly.

