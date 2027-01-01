<div align="center">
  <img src="docs/images/logo.svg" width="104" height="104" alt="Authix logo" />
  <h1>Authix</h1>
  <p>基于 Compose Multiplatform 与 Miuix 的跨平台 TOTP 身份验证器</p>
  <p>
    <a href="README.md">English</a> · <strong>简体中文</strong>
  </p>
  <p>
    <img src="https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin 2.5.0" />
    <img src="https://img.shields.io/badge/Compose-1.13.0-4285F4?logo=jetpackcompose&logoColor=white" alt="Compose 1.13.0" />
    <a href="LICENSE"><img src="https://img.shields.io/github/license/YuKongA/Authix" alt="Apache-2.0 License" /></a>
  </p>
</div>

<p align="center">
  <img src="docs/images/banner.webp" width="100%" alt="Authix 桌面端与移动端界面展示" />
</p>

本地加密存储，无网络权限、无遥测、不依赖云账号。

## 特性

- **RFC 6238 TOTP**：`SHA-1` / `SHA-256` / `SHA-512`，6 或 8 位验证码，自定义刷新周期。
- **日常体验**：点击复制（30 秒后自动清空剪贴板）、下组验证码预览、分组、搜索与拖拽排序。
- **账户图标**：平滑圆角首字母徽章，支持导入多个 Aegis `.zip` 图标包并按优先级回退。
- **保险库与锁定**：AES-256-GCM + PBKDF2-HMAC-SHA256（`600,000` 次迭代）、原子写入，支持 Android 生物识别 / 锁屏凭据、应用密码与自动模式，可配置自动锁定延时。
- **备份与迁移**：加密 `.authix` 备份、JSON/CSV/TXT 导入导出与冲突预览、Google Authenticator（`otpauth-migration://`）、CameraX / 图片扫码与二维码导出。
- **Miuix 界面**：桌面端自适应布局、浅色 / 深色 / 跟随系统、实时毛玻璃、平滑圆角与中英双语。

## 平台支持

| 平台 | 打包分发 | 解锁方式 | 二维码输入 | 防截屏 |
| --- | --- | --- | --- | --- |
| **Android**（`minSdk 30`） | 签名 APK（CI / Releases） | 生物识别、密码、自动 | CameraX、图片 | `FLAG_SECURE` |
| **Linux**（`x64`/`arm64`）、**Windows**（`x64`） | Nucleus + GraalVM Native Image | 密码、自动 | 图片 | 依赖系统 |
| **iOS**、**macOS**（`arm64`） | 本地 Xcode / Kotlin Native | 密码、自动 | 链接 / 文件 | — |

> iOS 与 macOS 宿主供 macOS 本地构建，未纳入 GitHub Actions。

## 结构

```text
Authix/
├── core/          # 加密、TOTP、保险库、备份、图标包、二维码编码
├── app/
│   ├── shared/    # 共享界面、状态与平台适配
│   ├── android/   # Android 宿主（BiometricPrompt、CameraX、FLAG_SECURE）
│   ├── desktop/   # Linux / Windows 宿主（Nucleus、FileKit、Native Image）
│   ├── macos/     # macOS AppKit 宿主
│   └── ios/       # iOS Xcode 宿主
└── build-logic/   # Gradle 约定插件
```

## 构建

需要 **JDK 21** 与 Android SDK（Android 目标需 `compileSdk 37`）。

```bash
./gradlew spotlessCheck
./gradlew :core:desktopTest :core:linuxX64Test :app:shared:desktopTest :app:shared:testAndroidHostTest
./gradlew :app:android:assembleDebug             # 或 :app:android:assembleRelease
./gradlew :app:desktop:run                       # JVM 桌面端
./gradlew :app:desktop:createGraalvmNativeDistributable
```

本地签名构建 Android 包需在 `local.properties` 或环境变量中配置 `KEYSTORE_PATH`、`KEYSTORE_PASS`、`KEY_ALIAS` 与 `KEY_PASSWORD`。

## 致谢

- [Miuix](https://github.com/compose-miuix-ui/miuix)
- [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform)
- [Nucleus](https://github.com/NucleusFramework/Nucleus)
- [cryptography-kotlin](https://github.com/whyoleg/cryptography-kotlin)
- [FileKit](https://github.com/vinceglb/FileKit)
- [ZXing](https://github.com/zxing/zxing)
- [AndroidSVG](https://github.com/BigBadaboom/androidsvg)

## 许可证

[Apache License 2.0](LICENSE)
