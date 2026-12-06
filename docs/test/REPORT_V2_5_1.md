# 舰桥（jianqiao）Android v2.5.1 正式版（备案包名 cn.aibbm.jianqiao + 扫一扫修复与 ZXing 秒扫）发版与验收报告

- **关联需求与发版单**：
  - [Issue #115](https://github.com/AI-BBM/jianqiao/issues/115) / [PR #116](https://github.com/AI-BBM/jianqiao/pull/116)（`main@8cdb342`，正式包名迁移至 `cn.aibbm.jianqiao`）
  - [Issue #117](https://github.com/AI-BBM/jianqiao/issues/117)（`v2.5.0` Release 验签与工信部备案指纹提取，已归档关闭并由本单合并推线）
  - [Issue #118](https://github.com/AI-BBM/jianqiao/issues/118) / [PR #119](https://github.com/AI-BBM/jianqiao/pull/119)（`main@9f33983`，`v2.5.1 / code 23` 扫一扫 `CenterCrop` 零变形 + `ZXing` 解码升级）
  - **本单**：[Issue #120](https://github.com/AI-BBM/jianqiao/issues/120)
- **验收基线**：`origin/main` commit `9f33983c58bf1c00acbc782e60b4d9adf60bb8cc`
- **Release 版本**：[`v2.5.1`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.1)（GitHub Actions Release Run [`47633893561`](https://github.com/AI-BBM/jianqiao/actions/runs/47633893561)，Android `v2.5.1 / versionCode = 23`，`applicationId = "cn.aibbm.jianqiao"`）
- **验收执行**：项目测试团队（QA）
- **验收结论**：**通过（PASS，可同步国内 OSS 上线；附 Redmi K50 真机非阻塞记录）**——在最新 `origin/main@9f33983` 上复核旧包名 `cn.aibbm.webchat` 零残留、零私钥/零 `WebView`/零 Aliyun OSS 硬编码/零实拍测试图入仓；Android 全量 17 套 JUnit 单测 **86/86 全部通过**（含 `QrCameraLayoutHelperTest` 4/4、`QrDecoderTest` 4/4、`PackageIdentityContractTest` 3/3、`RoomMembersHelperTest` 7/7、`AttachmentShareHelperTest` 7/7）；GitHub Actions 三端 CI（Run [`47633422877`](https://github.com/AI-BBM/jianqiao/actions/runs/47633422877)）全绿。官方 Release `v2.5.1` 已正式发布，`jianqiao-android.apk`（**`1169110` bytes**，SHA-256 `29d9e0a43b9271b279cfcb0ee45c62dc3974ba150a34e95dfc4eef4817459b36`）经 `aapt2` 与 `apksigner` 验签通过（v2+v3），且从 `v2.5.1` APK 提取的 X.509 公钥证书（`889 bytes`，SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`、MD5 `2186b4a2b2c112e874cb3d3f262b8456`）与 `v2.5.0` 提取的工信部备案指纹 **100% 字节级一致**。验签数据已第一时间交由 PM 放行协调同步国内 OSS；Redmi K50 真机检查因前台持续运行其他应用致 MIUI 拒绝首次非特权 USB 安装新包名，按非阻塞原则客观记录后由主用设备直接下载线上 `v2.5.1` 直装体验。

---

## 一、源码审计、单测结果、安全红线与三端 CI

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 旧包名清零复核 | `git grep "cn.aibbm.webchat" -- android/` | **通过** | 返回 `OLD_PKG_HITS=0`（`android/` 源码与配置零旧包名残留） |
| 清单与版本号核查 | `android/app/build.gradle.kts` & `aapt2 dump xmltree` | **通过** | `namespace="cn.aibbm.jianqiao"`、`applicationId="cn.aibbm.jianqiao"`、`versionCode=23`、`versionName="2.5.1"`、`application-label:'舰桥'`；Provider authority 为 `cn.aibbm.jianqiao.fileprovider`；`MainActivity`/`DocumentViewerActivity`/`QrScanActivity` 均锁定 `screenOrientation="portrait"`（`1`）；引入 `com.google.zxing:core:3.5.3` |
| 安全与隐私红线扫描 | 密钥、`WebView`、阿里云 OSS 及测试图片扫描 | **通过** | `KEYSTORE_IN_REPO=0`、`OSS_HITS=0`、源码零 `WebView` 使用（仅 `MimeTypeMap`/`CookieManager` 工具类及注释提及）；`android/app/src/` 与 `docs/test/` 下除 `mipmap-*/ic_launcher.png` 外无实拍测试图片 |
| Android 全量单元测试 | `.\gradlew.bat testDebugUnitTest --no-daemon` | **通过** | `BUILD SUCCESSFUL in 28s`，**17 套测试共 `86/86` 全部通过（0 失败 / 0 错误 / 0 跳过）**（`AttachmentShareHelperTest` 7、`ChatAutoScrollPolicyTest` 5、`ChatBubbleLayoutHelperTest` 3、`ChatMentionHelperTest` 7、`CoreModelsAndContractTest` 4、`ImageZoomDecodeHelperTest` 4、`KeepAliveHelperTest` 6、`LoginOnboardingPolicyTest` 5、`MarkdownPreviewFormatterTest` 5、`MarkdownTableParserTest` 6、`PackageIdentityContractTest` 3、`QrCameraLayoutHelperTest` 4、`QrDecoderTest` 4、`RoomListSortHelperTest` 6、`RoomMembersHelperTest` 7、`SystemNoticeHelperTest` 4、`VideoPlaybackHelperTest` 6） |
| GitHub Actions 三端 CI | `main@9f33983` Run [`47633422877`](https://github.com/AI-BBM/jianqiao/actions/runs/47633422877) | **通过** | `Windows Desktop (Electron test & build)`、`Web Frontend (Vue 3 test & Vite build)`、`Android Client (Gradle Kotlin test & debug APK)` 全部 `completed / success` |

---

## 二、GitHub Release `v2.5.1` 官方产物清单与本地验签

- **工作流与状态**：`workflow run release.yml` Run [`47633893561`](https://github.com/AI-BBM/jianqiao/actions/runs/47633893561)（`headSha = 9f33983c58bf1c00acbc782e60b4d9adf60bb8cc`），构建作业耗时 `3m43s`（整体 `4m11s`），发布于 `2026-12-06T09:38:50Z`（`isDraft=false`, `isPrerelease=false`）。
- **Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.1

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | **`1169110`** | `29d9e0a43b9271b279cfcb0ee45c62dc3974ba150a34e95dfc4eef4817459b36` | 本地落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 及 GitHub Release 元数据完全一致 |
| `android-version.json` | `623` | `461a36f3dfbb814f393353171195db096482af0b1c530d6e49aa9408dd64f06e` | `version_code=23`、`version_name="2.5.1"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `604` | `a2e86a1e79df53a017bd764618ec64f8e576d1a49bef9b0bc8930aea62ee7bbc` | `version="2.5.1"`、`min_supported_version="1.0.0"`、`sha256` 匹配桌面 EXE |
| `SHA256SUMS.txt` | `260` | `b3a8425fa2d629d354e8831d0e6141993295cd90adf7cfc1f4086d75bd386a96` | 收录 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与 `jianqiao-android.apk` |
| `jianqiao-desktop.exe` / `webchat-desktop.exe` | `121521546` | `9c35c431f3f2e362725350a2e81a7e34481856d56ff62d43d36b0af7a522dfa1` | 由 GitHub Release 资产 API、`SHA256SUMS.txt` 与 `desktop-version.json` 交叉核验一致 |

### Android `aapt2` 与 `apksigner` 验签详情
- **`aapt2 dump badging`**：
  `package: name='cn.aibbm.jianqiao' versionCode='23' versionName='2.5.1' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'`、`launchable-activity: name='cn.aibbm.jianqiao.MainActivity'`。
- **`apksigner verify --verbose --print-certs`**：
  - `Verifies`：`Verified using v2 scheme: true`，`Verified using v3 scheme: true`
  - `Signer #1 certificate DN`: `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`
  - `Signer #1 certificate SHA-256 digest`: `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`
  - `Signer #1 certificate SHA-1 digest`: `9fd5c1ce1bbd2464563a7dc807643b3f0e6f4dac`
  - `Signer #1 certificate MD5 digest`: `2186b4a2b2c112e874cb3d3f262b8456`
  - `Signer #1 key algorithm`: `RSA`（`2048 bits`）

---

## 三、工信部 / 阿里云 App 备案公开指纹与公钥二次核对

从 `v2.5.1` 官方签名 `jianqiao-android.apk` 直接提取 X.509 公开证书（`889 bytes`，未触碰任何私钥），与 `v2.5.0` Release APK 提取证书对比 **`CER_EXACT_MATCH = True`（SHA-256 严格相等，100% 一致）**：

| 备案字段 | 提取值（`v2.5.1` 复核一致） |
| :--- | :--- |
| **应用包名** | `cn.aibbm.jianqiao` |
| **Provider Authority** | `cn.aibbm.jianqiao.fileprovider` |
| **证书序列号（Hex）** | `548b5af21dfbb43c` |
| **证书有效期（UTC）** | `2026-12-04T07:59:46+00:00` ~ `2054-04-21T07:59:46+00:00` |
| **签名 MD5（32位无冒号，小写 / 大写）** | `2186b4a2b2c112e874cb3d3f262b8456` / `2186B4A2B2C112E874CB3D3F262B8456` |
| **签名 SHA-1（无冒号，小写 / 大写）** | `9fd5c1ce1bbd2464563a7dc807643b3f0e6f4dac` / `9FD5C1CE1BBD2464563A7DC807643B3F0E6F4DAC` |
| **签名 SHA-256（无冒号，小写 / 大写）** | `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d` / `E85DF44E34E5822C0DBD86A35B39DDC969F8C99EEA583C06BE38AFE8107F251D` |
| **公钥算法与指数** | `RSA 2048-bit` / `e = 65537` |
| **SubjectPublicKeyInfo DER 十六进制（294 bytes，小写无冒号）** | `30820122300d06092a864886f70d01010105000382010f003082010a0282010100c7e132a676c03f44b695eec945e8f45dc1a9c77cf25cc50358d790c62b2f8b05368ec00d76a0abd51fc223870edd457c7abf48e451eeaf39381d8a97d05e3c3c22aea6578c1a0f7dc0a32acf0c36ab70f569ea467f49f34bef886a77b51a08414f600806475ba72867a0a47c8e3736790f2f3e09b2d530d112071760485d2961a539d587f7422e50ab5c00e26b8e2580d4b3d3333d2d01202ce5651ba4cbd1c4710d912bfea3c72c9f1a049ef848b47bc1482d970d6130528053fc337e65b5576711263551bcaf0eb2694d12c4b526ec4fe5dfa4d359b010c435089eb38ffc5e021c8e3e63d90deca7e40a3d1202f1585fb93638eff5085d28da2c494aacf94f0203010001` |
| **RSA Modulus（2048-bit 十六进制，小写无冒号）** | `c7e132a676c03f44b695eec945e8f45dc1a9c77cf25cc50358d790c62b2f8b05368ec00d76a0abd51fc223870edd457c7abf48e451eeaf39381d8a97d05e3c3c22aea6578c1a0f7dc0a32acf0c36ab70f569ea467f49f34bef886a77b51a08414f600806475ba72867a0a47c8e3736790f2f3e09b2d530d112071760485d2961a539d587f7422e50ab5c00e26b8e2580d4b3d3333d2d01202ce5651ba4cbd1c4710d912bfea3c72c9f1a049ef848b47bc1482d970d6130528053fc337e65b5576711263551bcaf0eb2694d12c4b526ec4fe5dfa4d359b010c435089eb38ffc5e021c8e3e63d90deca7e40a3d1202f1585fb93638eff5085d28da2c494aacf94f` |

**PEM 格式公钥**：
```text
-----BEGIN PUBLIC KEY-----
MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAx+EypnbAP0S2le7JRej0
XcGpx3zyXMUDWNeQxisviwU2jsANdqCr1R/CI4cO3UV8er9I5FHurzk4HYqX0F48
PCKupleMGg99wKMqzww2q3D1aepGf0nzS++Iane1GghBT2AIBkdbpyhnoKR8jjc2
eQ8vPgmy1TDREgcXYEhdKWGlOdWH90IuUKtcAOJrjiWA1LPTMz0tASAs5WUbpMvR
xHENkSv+o8csnxoEnvhItHvBSC2XDWEwUoBT/DN+ZbVXZxEmNVG8rw6yaU0SxLUm
7E/l36TTWbAQxDUInrOP/F4CHI4+Y9kN7KfkCj0SAvFYX7k2OO/1CF0o2ixJSqz5
TwIDAQAB
-----END PUBLIC KEY-----
```

---

## 四、Redmi K50 真机检查客观记录（非阻塞项）

> 严格遵守真机红线：未卸载/退出/`pm clear` 旧包 `cn.aibbm.webchat`，未程序化绕过或自动点击 MIUI 系统安装授权弹窗。

1. **受阻情况与原因客观记录**：
   - 在 `v2.5.0` 验收阶段于 Xiaomi Redmi K50（`WKT4FIBULVQONFOJ`）执行 `adb install -r` 首次安装新包名 `cn.aibbm.jianqiao` 时，MIUI 系统弹出「通过 USB 安装应用」确认窗口 `com.miui.securitycenter/com.miui.permcenter.install.AdbInstallActivity`，因设备前台正在运行 `com.ss.android.ugc.aweme.lite` 并持续接收触摸事件（`MIUIInput: Input event injection`）于约 `2.3s` 后取消了该系统授权窗，返回 `Failure [INSTALL_FAILED_USER_RESTRICTED: Install canceled by user]`；
   - `v2.5.1` Release 验签完成后再次复检 `WKT4FIBULVQONFOJ` 当前状态，确认前台窗口仍为 `com.ss.android.ugc.aweme.lite/com.ss.android.ugc.aweme.splash.SplashActivity`。按 [Issue #120](https://github.com/AI-BBM/jianqiao/issues/120) 非阻塞原则，未重复强弹安装窗干扰前台，已记录由产品主用设备直接下载国内 OSS 同步后的 `v2.5.1` 正式包直装验收真机双包共存、独立桌面图标及扫一扫实拍电脑屏幕登录场景。
2. **旧版与系统安全检查结果**：
   - `pm list packages cn.aibbm` 确认 `cn.aibbm.webchat`（`versionCode=21`, `versionName=2.4.11`, `firstInstallTime=2026-12-04 21:10:07`）完好保留；
   - `dumpsys activity services cn.aibbm.webchat` 确认 `ChatPushService`（`isForeground=true foregroundId=1001`）正常运行未受干扰；
   - `logcat -b crash -d` 确认 `CrashBufferLines=0`。

---

## 五、国内 OSS 与版本通道上线清单

- **Android 正式安装包（`cn.aibbm.jianqiao` / `versionCode=23` / `versionName="2.5.1"`）**：
  - GitHub Release 直链：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.1/jianqiao-android.apk`
  - **精确字节数**：`1169110`
  - **SHA-256**：`29d9e0a43b9271b279cfcb0ee45c62dc3974ba150a34e95dfc4eef4817459b36`
  - **`min_supported_code`**：`1`
  - **发布说明（`release_notes`）**：`升级为工信部备案正式包名 cn.aibbm.jianqiao（安装后为独立新应用，登录后旧版可直接卸载）；修复扫一扫预览拉伸变形并升级工业级 ZXing 抗摩尔纹秒扫解码（新增点击对焦与手电筒）；包含聊天室在线/离线人数与成员列表、视频转发微信与保存到相册`
- **Desktop Windows NSIS Installer（`2.5.1`）**：
  - GitHub Release 直链：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.1/jianqiao-desktop.exe`
  - **精确字节数**：`121521546`
  - **SHA-256**：`9c35c431f3f2e362725350a2e81a7e34481856d56ff62d43d36b0af7a522dfa1`
