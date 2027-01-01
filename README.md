<div align="center">
  <img src="docs/images/logo.svg" width="104" height="104" alt="Authix logo" />
  <h1>Authix</h1>
  <p>Cross-platform TOTP authenticator built with Compose Multiplatform and Miuix</p>
  <p>
    <strong>English</strong> · <a href="README_ZH.md">简体中文</a>
  </p>
  <p>
    <img src="https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin 2.5.0" />
    <img src="https://img.shields.io/badge/Compose-1.13.0-4285F4?logo=jetpackcompose&logoColor=white" alt="Compose 1.13.0" />
    <a href="LICENSE"><img src="https://img.shields.io/github/license/YuKongA/Authix" alt="Apache-2.0 License" /></a>
  </p>
</div>

<p align="center">
  <img src="docs/images/banner.webp" width="100%" alt="Authix desktop and mobile interface" />
</p>

Encrypted local vault with no network permissions, telemetry, or cloud account.

## Features

- **RFC 6238 TOTP**: `SHA-1` / `SHA-256` / `SHA-512`, 6- or 8-digit codes, custom periods.
- **Daily use**: Tap to copy (30s clipboard auto-clear), next-code preview, groups, search, drag-to-reorder.
- **Account icons**: Smooth-corner monogram badges and multi-pack Aegis `.zip` icon packs with priority fallback.
- **Vault & lock**: AES-256-GCM + PBKDF2-HMAC-SHA256 (`600,000` iterations), atomic writes, Android biometric/credential unlock, app password, or automatic mode with auto-lock delay.
- **Backup & migration**: Encrypted `.authix` backups, JSON/CSV/TXT import & export with conflict preview, Google Authenticator (`otpauth-migration://`), CameraX / image QR scan, and QR export.
- **Miuix UI**: Adaptive desktop layout, light/dark/system themes, glass blur, squircle corners, English & Simplified Chinese.

## Platforms

| Platform | Packaging | Unlock | QR Input | Screen Protection |
| --- | --- | --- | --- | --- |
| **Android** (`minSdk 30`) | Signed APK (CI / Releases) | Biometric, password, auto | CameraX, image | `FLAG_SECURE` |
| **Linux** (`x64`/`arm64`), **Windows** (`x64`) | Nucleus + GraalVM Native Image | Password, auto | Image | OS-dependent |
| **iOS**, **macOS** (`arm64`) | Local Xcode / Kotlin Native | Password, auto | URI / file | — |

> iOS and macOS hosts are built locally on macOS and excluded from GitHub Actions.

## Structure

```text
Authix/
├── core/          # Crypto, TOTP, vault, backups, icon packs, QR encoder
├── app/
│   ├── shared/    # Shared UI, state, and platform adapters
│   ├── android/   # Android host (BiometricPrompt, CameraX, FLAG_SECURE)
│   ├── desktop/   # Linux & Windows host (Nucleus, FileKit, Native Image)
│   ├── macos/     # macOS AppKit host
│   └── ios/       # iOS Xcode host
└── build-logic/   # Gradle convention plugins
```

## Build

Requires **JDK 21** and Android SDK (`compileSdk 37` for Android).

```bash
./gradlew spotlessCheck
./gradlew :core:desktopTest :core:linuxX64Test :app:shared:desktopTest :app:shared:testAndroidHostTest
./gradlew :app:android:assembleDebug             # or :app:android:assembleRelease
./gradlew :app:desktop:run                       # JVM desktop
./gradlew :app:desktop:createGraalvmNativeDistributable
```

For signed Android builds, set `KEYSTORE_PATH`, `KEYSTORE_PASS`, `KEY_ALIAS`, and `KEY_PASSWORD` in `local.properties` or environment variables.

## Acknowledgements

- [Miuix](https://github.com/compose-miuix-ui/miuix)
- [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform)
- [Nucleus](https://github.com/NucleusFramework/Nucleus)
- [cryptography-kotlin](https://github.com/whyoleg/cryptography-kotlin)
- [FileKit](https://github.com/vinceglb/FileKit)
- [ZXing](https://github.com/zxing/zxing)
- [AndroidSVG](https://github.com/BigBadaboom/androidsvg)

## License

[Apache License 2.0](LICENSE)
