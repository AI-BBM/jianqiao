# 舰桥（jianqiao）Android v2.5.2 正式版（微信/外部 App 文件一键发送到舰桥指定聊天室）发版与验收报告

- **关联需求与发版单**：[Issue #122](https://github.com/AI-BBM/jianqiao/issues/122)（[PR #123](https://github.com/AI-BBM/jianqiao/pull/123)，commit `fae62ad`）/ **本单**：[Issue #124](https://github.com/AI-BBM/jianqiao/issues/124)
- **验收基线**：`origin/main` commit `fae62adf13a944154603a5944569cce9f27ef48a`
- **Release 版本**：[`v2.5.2`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.2)（GitHub Actions Release Run [`47635727940`](https://github.com/AI-BBM/jianqiao/actions/runs/47635727940)，Android `v2.5.2 / versionCode = 24`，`applicationId = "cn.aibbm.jianqiao"`）
- **验收执行**：项目测试团队（QA）
- **验收结论**：**通过（PASS，可同步国内 OSS 上线；附 Redmi K50 非阻塞记录）**——在 `origin/main@fae62ad` 上复核旧包名 `cn.aibbm.webchat` 零残留、零私钥/零 `WebView`/零 Aliyun OSS 硬编码；Android 全部 18 套 JUnit 测试 **90/90 全绿**（含新增 `IncomingShareHelperTest` 4/4）；GitHub Actions 三端 CI（Run [`47635509754`](https://github.com/AI-BBM/jianqiao/actions/runs/47635509754)）全绿。官方 Release `v2.5.2` 已正式签发，`jianqiao-android.apk`（**`1181398` bytes**，SHA-256 `6857177d6cacdf60ffc43cb47e7408616826bdc546a053b56aae3175effd5ee8`）经 `aapt2` 与 `apksigner` 验签通过：`.ShareReceiverAlias`（「发送到舰桥」）准确注册 `ACTION_SEND`、`ACTION_SEND_MULTIPLE` 与 `content://` `ACTION_VIEW`，`MainActivity` 深链与 `cn.aibbm.jianqiao.fileprovider` 零冲突保留，v2/v3 签名证书 MD5 `2186b4a2b2c112e874cb3d3f262b8456` 与 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d` 和工信部备案提取证书 **100% 字节级一致**（`CER_EXACT_MATCH=True`）。验签数据已第一时间交由 PM 放行协调红中同步国内 OSS 与更新通道。

---

## 一、源码审计、单测结果、安全红线与三端 CI

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 旧包名与安全红线复核 | `git grep "cn.aibbm.webchat" -- android/`、密钥 / `OSS` / `WebView` 扫描 | **通过** | `OLD_PKG_HITS=0`、`KEYSTORE_IN_REPO=0`、`OSS_HITS=0`、源码零 `WebView` 引用（仅 `MimeTypeMap`/`CookieManager` 工具类及注释提及） |
| 外部系统分享模块审计 | `AndroidManifest.xml`、`IncomingShareHelper.kt`、`ShareTargetDialog.java`、`MainActivity.java`、`build.gradle.kts` | **通过** | `versionCode = 24`、`versionName = "2.5.2"`；`.ShareReceiverAlias`（`label="发送到舰桥"`, `exported=true`）接收外部分享与 `content://` 用其他应用打开；`IncomingShareHelper` 去重与 `MAX_SHARE_FILES=9` 上限控制、拷贝至 `incoming_share/` 私有沙箱目录、过滤 `https://` 与 `ACTION_MAIN`；`ShareTargetDialog` 置顶排序、搜索选群与防误触确认弹窗、发后及 24h 清理缓存 |
| Android 全量单元测试 | `.\gradlew.bat testDebugUnitTest --no-daemon` | **通过** | `BUILD SUCCESSFUL in 36s`，**18 套测试共 `90/90` 全部通过（0 失败 / 0 错误 / 0 跳过）**（含新增 `IncomingShareHelperTest` 4/4，以及 `AttachmentShareHelperTest` 7、`ChatAutoScrollPolicyTest` 5、`ChatBubbleLayoutHelperTest` 3、`ChatMentionHelperTest` 7、`CoreModelsAndContractTest` 4、`ImageZoomDecodeHelperTest` 4、`KeepAliveHelperTest` 6、`LoginOnboardingPolicyTest` 5、`MarkdownPreviewFormatterTest` 5、`MarkdownTableParserTest` 6、`PackageIdentityContractTest` 3、`QrCameraLayoutHelperTest` 4、`QrDecoderTest` 4、`RoomListSortHelperTest` 6、`RoomMembersHelperTest` 7、`SystemNoticeHelperTest` 4、`VideoPlaybackHelperTest` 6） |
| GitHub Actions 三端 CI | `main@fae62ad` Run [`47635509754`](https://github.com/AI-BBM/jianqiao/actions/runs/47635509754) | **通过** | `Windows Desktop (Electron test & build)`、`Web Frontend (Vue 3 test & Vite build)`、`Android Client (Gradle Kotlin test & debug APK)` 全部 `completed / success` |

---

## 二、GitHub Release `v2.5.2` 官方产物清单与 `aapt2` / `apksigner` 验签

- **工作流与状态**：`workflow run release.yml` Run [`47635727940`](https://github.com/AI-BBM/jianqiao/actions/runs/47635727940)（`headSha = fae62adf13a944154603a5944569cce9f27ef48a`），作业耗时 `4m13s`（整体 `4m36s`），发布于 `2026-12-06T10:00:19Z`（`isDraft=false`, `isPrerelease=false`）。
- **Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.2

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | **`1181398`** | `6857177d6cacdf60ffc43cb47e7408616826bdc546a053b56aae3175effd5ee8` | 本地落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 及 GitHub Release 元数据完全一致 |
| `android-version.json` | `629` | `912d094a542a2b1a50921ad1982cd453e36daee561fcd2175c67a0b10a0b5bfa` | `version_code=24`、`version_name="2.5.2"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `610` | `c1baa082795263fcc06293989ee65ec878cc05cbde22211f6e8c1b037897dc11` | `version="2.5.2"`、`min_supported_version="1.0.0"`、`sha256` 匹配桌面 EXE |
| `SHA256SUMS.txt` | `260` | `f63f55a54edd6e5eca70ee8f35e83fe9438ea266d60ece8dcd62ef758af3b029` | 收录 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与 `jianqiao-android.apk` |
| `jianqiao-desktop.exe` / `webchat-desktop.exe` | `121521334` | `6d703bff5c3009eab21d7eae87d2c19d77ee56762dac5af747919c85467dbba9` | 由 GitHub Release 资产 API、`SHA256SUMS.txt` 与 `desktop-version.json` 交叉核验一致 |

### `aapt2` Manifest & `apksigner` 证书指纹一致性复核
- **`aapt2 dump badging`**：`package: name='cn.aibbm.jianqiao' versionCode='24' versionName='2.5.2' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'`、`launchable-activity: name='cn.aibbm.jianqiao.MainActivity'`。
- **`aapt2 dump xmltree AndroidManifest.xml`**：
  - `cn.aibbm.jianqiao.ShareReceiverAlias`（`label="发送到舰桥"`、`enabled=true`、`exported=true`）完整注册：
    - `android.intent.action.SEND`（`mimeType="*/*"` 与 `mimeType="text/plain"`）
    - `android.intent.action.SEND_MULTIPLE`（`mimeType="*/*"`）
    - `android.intent.action.VIEW`（`scheme="content"`, `mimeType="*/*"`）
  - `MainActivity` 完整保留 `https://chat.aibbm.cn/r/` 与 `https://chat.aibbm.cn/app` 深链，`MainActivity`、`DocumentViewerActivity`、`QrScanActivity` 均锁定 `screenOrientation=1`（竖屏），`AttachmentContentProvider` authority 仍为 `cn.aibbm.jianqiao.fileprovider`。
- **`apksigner verify --verbose --print-certs`**：v2 / v3 签名校验通过，证书 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`（RSA 2048），SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`、SHA-1 `9fd5c1ce1bbd2464563a7dc807643b3f0e6f4dac`、MD5 `2186b4a2b2c112e874cb3d3f262b8456`，与 `v2.5.0` 提取工信部备案证书对比 **`CER_EXACT_MATCH = True`**。

---

## 三、Redmi K50 真机检查客观记录（非阻塞项）

- 核查 Xiaomi Redmi K50（`WKT4FIBULVQONFOJ`）当前前台仍为 `com.ss.android.ugc.aweme.lite/com.ss.android.ugc.aweme.splash.SplashActivity`，`pm list packages cn.aibbm` 仅显示旧包 `cn.aibbm.webchat`（`versionCode=21`, `versionName=2.4.11`）且 `ChatPushService`（`isForeground=true foregroundId=1001`）正常保活、`CrashBufferLines=0`。
- 按 [Issue #124](https://github.com/AI-BBM/jianqiao/issues/124) 非阻塞原则未打断前台任务，已将 `v2.5.2` 精确校验信息回报 PM 放行同步国内 OSS 与更新通道，交由主用设备通过「检查版本更新」或直链原地无损升级后实测微信「用其他应用打开 / 分享 → 发送到舰桥」。

---

## 四、国内 OSS 与版本通道上线清单

- **Android 正式安装包（`cn.aibbm.jianqiao` / `versionCode=24` / `versionName="2.5.2"`）**：
  - GitHub Release 直链：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.2/jianqiao-android.apk`
  - **精确字节数**：`1181398`
  - **SHA-256**：`6857177d6cacdf60ffc43cb47e7408616826bdc546a053b56aae3175effd5ee8`
  - **`min_supported_code`**：`1`
  - **发布说明（`release_notes`）**：`新增「发送到舰桥」外部系统分享接收能力：支持从微信、相册、文件管理等 App 点「用其他应用打开 / 分享 → 发送到舰桥」一键发送单/多文件或文本到指定聊天室（支持搜索选群与防误触确认），配合服务端全格式放开实现微信⇄舰桥双向任意文件互传`
- **Desktop Windows NSIS Installer（`2.5.2`）**：
  - GitHub Release 直链：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.2/jianqiao-desktop.exe`
  - **精确字节数**：`121521334`
  - **SHA-256**：`6d703bff5c3009eab21d7eae87d2c19d77ee56762dac5af747919c85467dbba9`
