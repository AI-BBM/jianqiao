# 舰桥 (Jianqiao)

[![CI](https://github.com/AI-BBM/jianqiao/actions/workflows/ci.yml/badge.svg)](https://github.com/AI-BBM/jianqiao/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-teal.svg)](LICENSE)

**Jianqiao (舰桥)** is a lightweight, open-source client suite (Windows system-tray desktop client + Android native wrapper) for real-time project chat notifications and quick room access.

**舰桥** 是一套轻量、纯开源的跨端客户端集合（Windows 系统托盘客户端 + Android 原生客户端），用于实时接收项目聊天室消息提醒并一键直达会话界面。

---

## Repository Structure / 仓库结构

| Directory | Platform | Description |
| --------- | -------- | ----------- |
| [`desktop/`](desktop/) | Windows (`amd64`) | Pure-Go zero-CGO Windows system-tray client (`jianqiao-desktop.exe`). Connects via Server-Sent Events (SSE), plays synthesized PCM chimes, shows native balloon notifications, opens rooms in Edge/Chrome app mode, and supports SHA-256-verified self-updates. |
| [`android/`](android/) | Android (`minSdk 26` / `targetSdk 34`) | Pure Android SDK Java client (no Gradle bloat). Provides a WebView shell with dark-mode system bar sync, foreground SSE push notification service, attachment downloads via `ContentProvider`, and SHA-256-verified in-app APK updates. |

> **Scope note**: This repository contains **client applications only**. All server endpoints are configured by the user (default server: `https://chat.aibbm.cn`).

---

## Features / 核心特性

### Windows Desktop Client (`desktop/`)
- **Single-binary, zero external runtime**: Pure Go (`golang.org/x/sys` only) with embedded Windows application icon and PE `VersionInfo`.
- **Two operating modes**:
  - **Single Room Mode (`room`)**: Monitor one chatroom via its permanent URL (`https://<server>/r/<token>`) or zero-config filename token (`jianqiao-<24hex>.exe`).
  - **Admin Multi-Room Mode (`admin`)**: Monitor all rooms on a configured server with optional self-message suppression.
- **Local-only setup UI**: Built-in `127.0.0.1` configuration page (no CLI required).
- **Verified self-update**: Checks `/api/client/version?platform=desktop`, enforces HTTPS, validates SHA-256 before atomic binary replacement with automatic rollback on failure.

### Android Client (`android/`)
- **Foreground SSE push service**: Reliable real-time notifications even when the app is backgrounded, plus `BOOT_COMPLETED` auto-resume.
- **Native system integration**: Dark/light status & navigation bar syncing, hardware back-button routing, file chooser, and attachment downloads to `Downloads/舰桥`.
- **Verified in-app update**: Checks `/api/client/version?platform=android`, verifies SHA-256 over HTTPS before launching the Android package installer.

---

## Building from Source / 从源码编译

### Windows Desktop (`desktop/`)

Prerequisites: Go 1.25+ on Windows (`windows/amd64`).

```powershell
# Run standalone unit tests (no backend required)
cd desktop
go vet ./...
go test -v -count=1 ./...

# Build jianqiao-desktop.exe with embedded icon and Windows PE VersionInfo
.\build.ps1 -Version "2.0.0"
```

Artifacts are generated in `desktop/build/`:
- `jianqiao-desktop.exe`
- `desktop-version.json`

### Android (`android/`)

Prerequisites: JDK 17+ and Android SDK (`build-tools;34.0.0`, `platforms;android-34`).

> **Security notice**: Signing keystores (`.jks` / `.keystore`) and keystore passwords are **never** stored in this repository. Provide your own keystore via environment variables or command-line parameters.

```powershell
# Release build with an external keystore
$env:ANDROID_KEYSTORE_PATH = "C:\path\to\your-release.jks"
$env:ANDROID_KEY_ALIAS = "your-alias"
$env:ANDROID_KEYSTORE_PASSWORD = "your-password"
.\android\build.ps1

# Local development build (generates an ephemeral debug keystore inside android/build/)
.\android\build.ps1 -AllowDebugKeystore
```

---

## Usage / 使用方法 (Windows)

1. Download `jianqiao-desktop.exe` from [GitHub Releases](https://github.com/AI-BBM/jianqiao/releases) and verify its checksum against `SHA256SUMS.txt`.
2. Double-click `jianqiao-desktop.exe`. On first run, a local configuration page opens in your browser (`http://127.0.0.1:<port>`).
3. Enter your chatroom URL (or server URL + admin password) and click **保存并立即生效**.
4. Right-click the system tray icon to open the latest chat, toggle notification sound or autostart, test notifications, or check for updates.

Optional CLI flags:

```powershell
.\jianqiao-desktop.exe --version
.\jianqiao-desktop.exe --url https://chat.example.com/r/<token>
```

---

## Code Signing Policy / 代码签名政策

Free code signing provided by [SignPath.io](https://about.signpath.io/), certificate by [SignPath Foundation](https://signpath.org/).

本项目的 Windows 正式发布版免费代码签名由 [SignPath.io](https://about.signpath.io/) 提供，代码签名证书由 [SignPath Foundation](https://signpath.org/) 签发。

### Team Roles / 团队角色与审批分工

To ensure build integrity and prevent unauthorized code from being signed, this project enforces separation of duties through GitHub branch governance and SignPath signing policies:

| Role | Members | Responsibilities |
| ---- | ------- | ---------------- |
| **Committers** | `AI-BBM` organization developers & community pull request contributors | Author code changes and unit tests via pull requests; cannot directly trigger production signing without passing CI. |
| **Reviewers** | `AI-BBM` maintainers (`@hhhuaang` and designated project reviewers) | Review pull requests for functionality, security, and adherence to MIT licensing before merging into `main`. |
| **Approvers** | Project Lead (`@hhhuaang`, `AI-BBM` organization owner) | Create signed release tags (`v*`) from audited `main` commits and approve production signing requests in SignPath. |

- All release binaries are compiled exclusively inside GitHub Actions (`windows-latest`) from tagged commits on this public repository via [`.github/workflows/release.yml`](.github/workflows/release.yml).
- No local developer-built executables are submitted for SignPath production signing.
- Every release publishes `SHA256SUMS.txt` so end users can independently verify binary integrity.

### Privacy Policy / 隐私政策

This program will not transfer any information to other networked systems unless specifically requested by the user or the person installing or operating it.

- **No telemetry or analytics**: Neither the Windows desktop client nor the Android client collects, stores, or transmits telemetry, usage analytics, crash reports, or device identifiers to any third party.
- **User-configured network traffic only**: Network connections are established solely with the chat server explicitly configured by the user (and the HTTPS download URL returned by that server's update manifest when checking for updates).
- **Local storage**: Configuration is stored locally under `%APPDATA%\WebChatDesktop\config.json` (Windows) or standard app-private storage (Android).

本软件不会向除用户明确配置的聊天服务端以外的任何第三方网络系统传输数据，不含任何遥测、统计或广告 SDK。

---

## License / 开源协议

Released under the [MIT License](LICENSE).
