# 舰桥（jianqiao）Android v2.4.10 视频转发微信与保存到相册发版及实机验收报告

- **关联需求与发版单**：[Issue #107](https://github.com/AI-BBM/jianqiao/issues/107)（[PR #108](https://github.com/AI-BBM/jianqiao/pull/108)，commit `1f23073`） / [Issue #109](https://github.com/AI-BBM/jianqiao/issues/109)
- **验收基线**：`origin/main` commit `1f23073`（`1f2307326ae7357103973cc21d3752348c791a8a`）
- **Release 版本**：[`v2.4.10`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.10)（GitHub Actions Release Run [`47626367901`](https://github.com/AI-BBM/jianqiao/actions/runs/47626367901)，`v2.4.10 / versionCode = 20`）
- **验收执行**：项目测试团队（QA）
- **实机环境**：Xiaomi Redmi K50（`22011211C` / `WKT4FIBULVQONFOJ` / Android 14 / `1080×2400 @ 420dpi` / 系统自动旋转开启 `accelerometer_rotation=1`），非破坏性原地覆盖升级（保留已登录身份 `客服 · 小旭`、未读红点与后台保活态）
- **验收结论**：**通过（PASS）**——安卓 **`68/68`** 单元测试（13 套 JUnit 套件，含新增 `AttachmentShareHelperTest` 7/7）与 CI 全绿；GitHub Release `v2.4.10` 官方 Android APK（`935638` 字节）及版本清单 SHA-256 与官方正式签名证书（v2+v3）验签一致；小米真机无损升级 `v2.4.9 (19) → v2.4.10 (20)` 成功，在严守不退出登录、不 `pm clear`、不发消息、不改置顶、不点开带未读红点业务房间红线的前提下（实测期间「舰桥」等房带未读红点，故按红线严格避开，于 0 未读「AI短视频项目群」「山人炒货」实测）：视频/图片/PDF 预览顶栏清晰呈现「分享」与「⋯」按钮，点击「分享」可自动暂停播放中的 `.mp4` 视频并携带 `ACTION_SEND` + 精确 MIME + `EXTRA_STREAM` + `ClipData` + `FLAG_GRANT_READ_URI_PERMISSION` 调起 MIUI 系统分享面板（`MiuiChooserActivity`）；「⋯ → 保存到相册」成功写入 `/sdcard/Movies/舰桥/single_tuduo_tianzheng_proof_v143.mp4` 与 `/sdcard/Pictures/舰桥/cover_3_4.png` 并入库 `MediaStore`；PDF 预览正确隐藏「保存到相册」；「⋯ → 其他应用打开」`ACTION_VIEW` 播放器列表及既有登录态、气泡宽度、保活、竖屏锁定全部零回归，全程 **0 Crash / 0 FATAL**。（注：该 USB 测试机当前未安装微信 `com.tencent.mm`，故本机分享面板列出已安装的抖音极速版/短信/蓝牙/小米云盘等 `ACTION_SEND` 目标，微信所需的标准 `ACTION_SEND` 协议、精确 MIME、`ClipData` 与 `UriPermission` 授权已在真机与单测层面完整验证。）

---

## 一、源码静态审计、单元测试与安全红线复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| PR [#108](https://github.com/AI-BBM/jianqiao/pull/108) Diff 审计 | `build.gradle.kts`、`ConfigView.java`、`AttachmentShareHelper.kt`、`AttachmentShareHelperTest.kt`、`AttachmentContentProvider.java`、`FileDownloader.java`、`DocumentViewerActivity.java` | **通过** | `versionCode = 20`、`versionName = "2.4.10"`、`ConfigView` 兜底 `"2.4.10"`；`AttachmentShareHelper.kt` 统一实现精确 MIME 解析（如 `.mp4` → `video/mp4`）、`ACTION_SEND` + `EXTRA_STREAM` + `ClipData` + `FLAG_GRANT_READ_URI_PERMISSION`、缓存前缀剥离与扩展名保留、`MediaStore` 异步写入 `Movies/舰桥` 与 `Pictures/舰桥`（`IS_PENDING=1 -> 0`）；`DocumentViewerActivity.java` 顶栏重构为「分享」+「⋯」菜单并实现视频分享前 `pauseVideoPlaybackIfNeeded()` 自动暂停 |
| Android 安全红线检查 | `android/` 密钥文件与 `android/app/src/main/java` | **通过** | 零 `*.jks / *.keystore / *.p12 / *.pfx` 密钥入仓、零 `aliyuncs` / `oss-cn-` 硬编码；非注释代码零 `WebView` 依赖（仅 `AppState.java` 使用 `MimeTypeMap`、`ApiClient.java` 使用 `CookieManager`） |
| Android 全部单元测试 | `.\gradlew.bat testDebugUnitTest --no-daemon` | **通过** | 13 套 JUnit 测试套件共 **`68/68`** 用例全绿（0 失败 / 0 错误 / 0 跳过）：`AttachmentShareHelperTest` (**7**，覆盖 MIME 精确解析、媒体分类与菜单显隐、`Movies/舰桥` & `Pictures/舰桥` 保存计划、通配 MIME 归一化、`ACTION_SEND` + `ClipData` + 读权限与上下文标志、缓存前缀剥离与安全命名、零拷贝判定)、`ChatAutoScrollPolicyTest` (5)、`ChatBubbleLayoutHelperTest` (3)、`ChatMentionHelperTest` (7)、`CoreModelsAndContractTest` (4)、`ImageZoomDecodeHelperTest` (4)、`KeepAliveHelperTest` (6)、`LoginOnboardingPolicyTest` (5)、`MarkdownPreviewFormatterTest` (5)、`MarkdownTableParserTest` (6)、`RoomListSortHelperTest` (6)、`SystemNoticeHelperTest` (4)、`VideoPlaybackHelperTest` (6) |
| GitHub Actions 三端 CI | `main@1f23073` CI Run [`47625928034`](https://github.com/AI-BBM/jianqiao/actions/runs/47625928034) | **通过** | 耗时 `1m43s`，三端（`Android Client` `1m13s` / `Windows Desktop` `1m40s` / `Web Frontend` `12s`）均为 `completed / success` |

---

## 二、GitHub Release `v2.4.10` 官方正式签名产物与本地验签清单

- **工作流与状态**：`workflow run release.yml` Run [`47626367901`](https://github.com/AI-BBM/jianqiao/actions/runs/47626367901)（`headSha = 1f2307326ae7357103973cc21d3752348c791a8a`），耗时 `2m55s`，状态 `completed / success`，Release 已正式发布（`isDraft=false`, `isPrerelease=false`, `publishedAt=2026-12-06T08:11:56Z`）。

| 产物文件名 | 实测字节数 | SHA-256（小写） | 校验方式与详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | `935638` | `ccb7428a1ffbd439ffc90e55f3f39941eaf21635db47e44d6f14ae5d17c5f29f` | 本地落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 及 GitHub Release 元数据完全一致 |
| `android-version.json` | `558` | `8e5f9923d36f592ef14d384d3b6fdfdbe0c6c488d20c00b03602aa9e4e2d4e0f` | 本地实测：`version_code=20`、`version_name="2.4.10"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `539` | `87131211dc4d8227ea6a7c7b263353db449301312b549da56a291c67904e8511` | 本地实测：`version="2.4.10"`、`min_supported_version="1.0.0"`、`sha256` 为 `40910271425ed40e8dc3c074f1b92dfb402efdede484d0d10f1254c3f69007ba` |
| `SHA256SUMS.txt` | `260` | `26a62f77a55df07d20c28925a95cf9de50c39b40a7df0dda6eeeca9a52c88f38` | 本地实测收录 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与 `jianqiao-android.apk` |
| `jianqiao-desktop.exe` / `webchat-desktop.exe` | `121521302` | `40910271425ed40e8dc3c074f1b92dfb402efdede484d0d10f1254c3f69007ba` | 由 GitHub Release 资产 API、`SHA256SUMS.txt` 与 `desktop-version.json` 交叉核验一致（本单聚焦 Android `v2.4.10`，Windows 安装包未在本地完整拉取） |

### Android 官方 APK 证书与清单验证详情
- **`aapt2 dump badging`**：`package: name='cn.aibbm.webchat' versionCode='20' versionName='2.4.10' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`，`sdkVersion:'26'`，`targetSdkVersion:'34'`。
- **`apksigner verify --verbose --print-certs`**：
  - `Verified using v2 scheme (APK Signature Scheme v2): true`
  - `Verified using v3 scheme (APK Signature Scheme v3): true`
  - `Signer #1 certificate DN: CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`
  - `Signer #1 certificate SHA-256 digest: e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`（RSA 2048-bit 官方正式签名证书，与历史正式版完全一致）

---

## 三、USB 真机实测验收记录（Redmi K50 / `WKT4FIBULVQONFOJ`）

> Strict Redline 遵守声明：全程未退出登录、未执行 `pm clear`、未卸载重装、未向任何会话或外部应用实际发送消息、未修改置顶；进入任意房间前均先由 UI XML 与截屏核验头像区域无未读红点——实测期间「舰桥」（未读 `1`→`2`）、「图舵」（`4`→`1`）、「agent-teams 企微群」（`2`）、「CAD 制图」（`3`）等带未读红点房间全程严格避开未点开，改用 **0 未读** 的「AI短视频项目群」与「山人炒货」完成视频、图片与 PDF 全链路实测，完整保留全部未读红点与既有会话状态。
> 测试机环境客观说明：经 `pm list packages -3`（User 0 与 User 10）及 `cmd package query-activities -a android.intent.action.SEND -t video/mp4` 核实，当前 Redmi K50 测试机未安装微信（`com.tencent.mm`），故系统分享面板展示当前设备已安装的 `ACTION_SEND` 接收目标（如抖音极速版、短信、蓝牙、小米云盘等），微信所需的标准 `ACTION_SEND` + 精确 MIME + `ClipData` + 读权限协议已在实机 `MiuiChooserActivity` Intent 栈与单测中完整验证。

| 验证项 | 实操步骤与观测证据 | 结果 |
| :--- | :--- | :--- |
| 1. 无损升级、登录态与基础回归 | 执行 `adb -s WKT4FIBULVQONFOJ install -r jianqiao-android.apk` 返回 `Success (INSTALL_EXIT=0)`。升级后 `versionCode=20 (2.4.10)`、`lastUpdateTime=2026-12-06 16:12:35`，`firstInstallTime=2026-12-04 21:10:07` 不变；免重登保留 `客服 · 小旭`（`官方管理员`）；「配置」页实测显示 `当前版本 2.4.10` / `v2.4.10`、`系统通知权限: 已开启`、`实时消息通道: 实时在线`；`ChatPushService`（`webchat_service_v2` / `isForeground=true` / `foregroundId=1001`）与 `PushKeepAliveJobService`（`#u0a181/2043` / `15m` 周期）常驻延续；聊天气泡右贴 `1054px` 与 `MainActivity` 竖屏锁定（`1080×2400`、`mRotation=ROTATION_0`）零回归 | **通过** |
| 2. 视频预览顶栏、「分享」自动暂停与系统分享面板 | 在 0 未读「AI短视频项目群」点开 `single_tuduo_tianzheng_proof_v143.mp4`（`7.2 MB`）：1）顶部操作栏清晰展示 `← 返回`、`single_tuduo_t...roof_v143.mp4`（宽 `593px` 无挤压）、绿色 **「分享」**（`[815,106][943,195]`）与 **「⋯」**（`[959,106][1054,195]`）；2）点击「重播」播放后点击「分享」，成功拉起 `android/com.android.internal.app.MiuiChooserActivity`（标题 `分享：single_tuduo_tianzheng_proof_v143.mp4`），`dumpsys activity` 实证 `flg=0x800001`、`clip={text/uri-list hasLabel(37) {U(content)}}`、`readUriPermissions={UriPermission{... content://cn.aibbm.webchat.fileprovider/cache_5f4235abe3cf_single_tuduo_tianzheng_proof_v143.mp4 [user 0]}}`，面板正常列出 `发布到抖音极速版 / 抖音极速版：分享给朋友 / 短信 / 蓝牙 / 小米云盘 / 小米互传` 等目标；3）点击「取消」返回播放器，实证视频已自动暂停在 `00:01 / 01:00`（按钮呈 **「播放」** 而非「暂停」） | **通过** |
| 3. 视频「⋯ → 保存到相册」与「其他应用打开」 | 点击视频顶栏「⋯」弹出包含「保存到相册」「保存到下载」「其他应用打开」的三项菜单：1）点击「保存到相册」弹出提示，实查 `/sdcard/Movies/舰桥/single_tuduo_tianzheng_proof_v143.mp4`（`7519259` 字节）落盘成功，`MediaStore`（`content://media/external/video/media`）查得 `_id=1000016912, _display_name=single_tuduo_tianzheng_proof_v143.mp4, relative_path=Movies/舰桥/, mime_type=video/mp4, _size=7519259`；2）点击「⋯ → 其他应用打开」正常调起 `ACTION_VIEW` 选择器（标题 `打开文件：single_tuduo_tianzheng_proof_v143.mp4`），列出 `媒体查看器 / 全能播放器(小米浏览器) / 小米视频` 等播放器，同时导出 `/sdcard/Download/舰桥/single_tuduo_tianzheng_proof_v143.mp4`（`7519259` 字节）零回归 | **通过** |
| 4. 图片分享/保存相册、非媒体菜单差异与零崩溃 | 在 0 未读「AI短视频项目群」点开 3:4 封面图片 `cover_3_4.png`（`484.5 KB`）：点击「分享」成功拉起 `MiuiChooserActivity`（`分享：cover_3_4.png`、`clip={text/uri-list hasLabel(13) {U(content)}}`、`readUriPermissions` 含 `cache_5722265e9a8b_cover_3_4.png`）后取消；点击「⋯ → 保存到相册」实查 `/sdcard/Pictures/舰桥/cover_3_4.png`（`496166` 字节）与 `MediaStore`（`_id=1000016925, relative_path=Pictures/舰桥/, mime_type=image/png`）落盘成功；在 0 未读「山人炒货」点开 `松松王牌四号_180m威科夫珍藏版_V2.3.0_底层策略全解与实盘操作宝典.pdf`（`2.2 MB`），点击「⋯」实证仅显示「保存到下载」「其他应用打开」（正确隐藏「保存到相册」）；实测结束清理临时截图后核查 `logcat -b crash`，确认 **`CrashBufferLines=0 FatalHits=0`** | **通过** |

---

## 四、现网配置刷新同步清单

本次官方 Release [`v2.4.10`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.10) Android 产物与版本文件已完成全量核验，可交付项目产品经理（PM）用于同步国内 OSS 版本化直链（`jianqiao-android-v2.4.10.apk`）与服务端 `/api/client/version?platform=android` 接口：

- **Android APK (`versionCode=20`, `versionName="2.4.10"`)**：
  - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.10/jianqiao-android.apk`
  - 精确字节数：`935638`
  - SHA-256：`ccb7428a1ffbd439ffc90e55f3f39941eaf21635db47e44d6f14ae5d17c5f29f`
- **Desktop EXE (Windows NSIS Installer `2.4.10`)**：
  - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.10/jianqiao-desktop.exe`
  - Release 资产字节数：`121521302`
  - SHA-256：`40910271425ed40e8dc3c074f1b92dfb402efdede484d0d10f1254c3f69007ba`
