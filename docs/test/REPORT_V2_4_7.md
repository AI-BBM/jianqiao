# 舰桥（jianqiao）Android v2.4.7 全屏横屏看表与全应用竖屏锁定发版与实机验收报告

- **关联需求与发版单**：[Issue #91](https://github.com/AI-BBM/jianqiao/issues/91)（[PR #92](https://github.com/AI-BBM/jianqiao/pull/92)，commit `1eeb735`） / [Issue #93](https://github.com/AI-BBM/jianqiao/issues/93)
- **验收基线**：`origin/main` commit `1eeb735`（`1eeb7353420434ef68cdbc9ce1039f783df5f50e`）
- **Release 版本**：[`v2.4.7`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.7)（GitHub Actions Release Run [`47510985244`](https://github.com/AI-BBM/jianqiao/actions/runs/47510985244)，`v2.4.7 / versionCode = 17`）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **实机环境**：Xiaomi Redmi K50（`22011211C` / `WKT4FIBULVQONFOJ` / Android 14 / 系统自动旋转开启 `accelerometer_rotation=1`），非破坏性原地覆盖升级（保留已登录身份 `客服 · 小旭`、未读红点与 `v2.4.3` 保活态）
- **验收结论**：**通过（PASS）**——安卓 **`52/52`** 单元测试（10 套 JUnit 套件）与本地/CI 构建全绿；GitHub Release `v2.4.7` 官方 Android APK（`915158` 字节）及版本清单 SHA-256 与官方正式签名证书（v2+v3）验签一致；小米真机无损升级 `v2.4.6 (16) → v2.4.7 (17)` 成功，在系统自动旋转开启与严守不点开带未读红点房间红线的前提下，确认 `MainActivity` 严格锁定 `SCREEN_ORIENTATION_PORTRAIT` 竖屏，于 0 未读真实会话实测 3 列×6 行及 4 列×5 行表格点击「全屏查看」后自动切换横屏（`2400×1080` / `SCREEN_ORIENTATION_SENSOR_LANDSCAPE`）、顶部标题栏与「复制表格」彻底移除（`HAS_OLD_HEADER_TITLE=False`、`HAS_COPY_BTN=False`）、左上角安全区悬浮极简 `← 返回` 按钮（`[110,26][296,115]`）不遮挡第 1 行第 1 列（`y=137` 起）、横纵双向滚表流畅且退出即自动回竖屏（`1080×2400`），普通看图保持竖屏与原顶栏零回归，保活服务延续正常，全程 **0 Crash / 0 FATAL**。

---

## 一、源码静态审计、单元测试与安全红线复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| PR [#92](https://github.com/AI-BBM/jianqiao/pull/92) Diff 审计 | `build.gradle.kts`、`AndroidManifest.xml`、`ConfigView.java`、`DocumentViewerActivity.java`、`MarkdownTableParser.kt`、`MarkdownTableViewBuilder.kt`、`MarkdownTableParserTest.kt` | **通过** | `versionCode = 17`、`versionName = "2.4.7"`；`MainActivity`、`DocumentViewerActivity`（默认态）与 `QrScanActivity` 在 Manifest 全量锁定 `android:screenOrientation="portrait"`；`MarkdownTableParser.resolveFullscreenConfig` 按是否传入非空 `EXTRA_TABLE_MARKDOWN` 切换全屏策略；表格全屏模式在 `onCreate` 动态设 `SCREEN_ORIENTATION_SENSOR_LANDSCAPE`、`applyImmersiveTableWindow` 隐藏状态栏并适配 `displayCutout` + `navigationBars` 安全区，隐藏 `headerBar`/`headerDivider`、移除「复制表格」、叠加 `buildFloatingBackButton`（`← 返回`）与 `applyFullscreenTableInsets`（`contentTopClearanceDp=52`）；普通预览保持 `SCREEN_ORIENTATION_PORTRAIT` 与原有顶栏 |
| Android 安全红线检查 | `android/app/src/main/java/cn/aibbm/webchat/*.{java,kt}` & `android/` 密钥文件 | **通过** | `BAD_FILES=0`、`STRICT_WEBVIEW_HITS=0`、`ALIYUN_OSS_HITS=0`（零 `WebView` 依赖、无签名密钥与阿里云直连代码） |
| Android 全部单元测试 | `.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` | **通过** | `BUILD SUCCESSFUL in 30s`（41 tasks）；10 套 JUnit 测试套件共 **`52/52`** 用例全绿（0 失败 / 0 错误 / 0 跳过）：`MarkdownTableParserTest` (6，含新增 `resolveFullscreenConfig_*` 2 项策略单测)、`ChatAutoScrollPolicyTest` (5)、`ChatMentionHelperTest` (7)、`CoreModelsAndContractTest` (4)、`ImageZoomDecodeHelperTest` (4)、`KeepAliveHelperTest` (6)、`LoginOnboardingPolicyTest` (5)、`MarkdownPreviewFormatterTest` (5)、`RoomListSortHelperTest` (6)、`SystemNoticeHelperTest` (4) |
| 本地签名构建自检 | `.\android\build.ps1 -AllowDebugKeystore` | **通过** | 4/4 步骤全绿（`:app:assembleRelease` 40 tasks `24s`、`zipalign`、`apksigner` v2/v3，`v2.4.7 code 17`） |
| GitHub Actions CI | `main@1eeb735` CI Run [`47510702992`](https://github.com/AI-BBM/jianqiao/actions/runs/47510702992) | **通过** | 三端（Web / Windows / Android）均为 `completed / success` |

---

## 二、GitHub Release `v2.4.7` 官方正式签名产物与本地验签清单

- **工作流与状态**：`workflow run release.yml` Run [`47510985244`](https://github.com/AI-BBM/jianqiao/actions/runs/47510985244)（`headSha = 1eeb7353420434ef68cdbc9ce1039f783df5f50e`），耗时 `4m9s`，状态 `completed / success`，Release 已正式发布（`isDraft=false`, `isPrerelease=false`, `publishedAt=2026-12-05T10:49:28Z`）。

| 产物文件名 | 实测字节数 | SHA-256（小写） | 校验方式与详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | `915158` | `dd67010f61b8aed14026f7c5e545ffdb06cc125cc2b641f1ec194e257d06ea0e` | 本地落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 及 GitHub Release 元数据完全一致 |
| `android-version.json` | `599` | `5744b5fdb8520981239a185b81e59aeaf4d0034dfd3983e559a88d405d1dab64` | 本地实测：`version_code=17`、`version_name="2.4.7"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `580` | `d5bca2ea4dd129cca8bc61845323828c5d8fa6da5f562eef85b72d5cb76c480c` | 本地实测：`version="2.4.7"`、`min_supported_version="1.0.0"`、`sha256` 为 `87e9215192efb1870647224f4b2c8f43ae70f1e40bd6260144109d2df315d636` |
| `SHA256SUMS.txt` | `260` | `c32d1c3dc4f8606cd0c5681a56c417a8a923d9c04c82d822dc5b7980a42316e2` | 本地实测收录 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与 `jianqiao-android.apk` |
| `jianqiao-desktop.exe` / `webchat-desktop.exe` | `121521386` | `87e9215192efb1870647224f4b2c8f43ae70f1e40bd6260144109d2df315d636` | 由 GitHub Release 产物摘要元数据与 `SHA256SUMS.txt` / `desktop-version.json` 交叉核验一致（本单聚焦 Android `v2.4.7`，121MB Windows 安装包未在本地完整拉取） |

### Android 官方 APK 证书与清单验证详情
- **`aapt2 dump badging`**：`package: name='cn.aibbm.webchat' versionCode='17' versionName='2.4.7' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`，`sdkVersion:'26'`，`targetSdkVersion:'34'`，`application-label:'舰桥'`。
- **`apksigner verify --verbose --print-certs`**：
  - `Verified using v2 scheme (APK Signature Scheme v2): true`
  - `Verified using v3 scheme (APK Signature Scheme v3): true`
  - `Signer #1 certificate DN: CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`
  - `Signer #1 certificate SHA-256 digest: e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`（RSA 2048-bit 官方正式签名证书，与历史正式版完全一致）

---

## 三、USB 真机实测验收记录（Redmi K50 / `WKT4FIBULVQONFOJ`）

> Strict Redline 遵守声明：全程未退出登录、未执行 `pm clear`、未卸载重装、未向任何会话发送消息、未修改置顶；进入任意房间前均先由 UI XML 核验头像区域无未读红点，实测期间「山人炒货」处于活跃未读状态（未读数随实时 SSE `2 → 5 → 7` 动态递增），全程严格避开未点开，完整保留全部未读红点与既有会话状态。

| 验证项 | 实操步骤与观测证据 | 结果 |
| :--- | :--- | :--- |
| 1. 无损升级、竖屏锁定与保活回归 | 执行 `adb -s WKT4FIBULVQONFOJ install -r jianqiao-android.apk` 返回 `Success (INSTALL_EXIT=0)`。升级后 `versionCode=17 (2.4.7)`、`lastUpdateTime=2026-12-05 18:51:42`，`firstInstallTime=2026-12-04 21:10:07` 不变；免重登保留 `客服 · 小旭`（`官方管理员`）；「配置」页实测显示 `当前版本 2.4.7` / `v2.4.7`、`系统通知权限: 已开启`、`实时消息通道: 实时在线`；`ChatPushService`（`webchat_service_v2` / `isForeground=true` / `foregroundId=1001`）与 `PushKeepAliveJobService`（`#u0a181/2043` / `15m` 周期）常驻延续；在系统自动旋转开启（`accelerometer_rotation=1`）下，`dumpsys activity activities` 与 `dumpsys window displays` 实证 `MainActivity` 严格处于 `SCREEN_ORIENTATION_PORTRAIT`（`1080×2400`，`mRotation=ROTATION_0`） | **通过** |
| 2. 全屏看表自动横屏 + 去顶栏去复制 + 悬浮返回不遮挡 | 在 0 未读房间「外贸 AI 海外事业部联营项目库」点击 `3列 · 6行` 卡片右上角「全屏查看」后：`dumpsys window displays` 实测屏幕自动切换为 **横屏** `cur=2400x1080`、`app=2322x1038`、`mRotation=ROTATION_90`；`dumpsys activity activities` 实测 `DocumentViewerActivity` 为 `SCREEN_ORIENTATION_SENSOR_LANDSCAPE`；UI XML 与截屏实证 **顶部标题栏已彻底消失**（`HAS_OLD_HEADER_TITLE=False`）、**不存在「复制表格」按钮**（`HAS_COPY_BTN=False`）、左上角安全区仅保留极简半透明悬浮 `← 返回`（`[110,26][296,115]`、`contentDescription="返回"`），表头第 1 行第 1 列 `维度` 位于 `[110,137][743,235]`（`top=137 > bottom=115`），清晰完整无任何遮挡 | **通过** |
| 3. 横屏双向滚表与退出自动回竖屏 | 在 3 列×6 行全屏横屏表执行纵向滑动，顺利滚出 `退信 / 受限`、`明日 Batch 3 优质储备`、`自然搜索（GEO）独立站` 等后续行，悬浮 `← 返回` 始终稳固在 `[110,26][296,115]`；再进入上方 `4列 · 5行` 宽表全屏横屏模式并执行水平左滑，第 4 列 `已拿到实货 / 关键卡点` 从 `[2340,137][2400,235]` 平滑滑入 `[1580,137][2368,235]` 全幅展示；点击悬浮 `← 返回` 后立即返回聊天页并 **自动恢复竖屏**（`cur=1080x2400`、`mRotation=ROTATION_0`、`MainActivity` `SCREEN_ORIENTATION_PORTRAIT`） | **通过** |
| 4. 普通看图模式竖屏锁定与零崩溃 | 在 0 未读房间「舰桥」点击图片 `1000015283.jpg`（`665.1 KB · 本地缓存`）进入 `DocumentViewerActivity`：`dumpsys window displays` 实测保持 **竖屏**（`1080×2400`、`mRotation=ROTATION_0`、`SCREEN_ORIENTATION_PORTRAIT`），原有顶栏（`← 返回` `[26,106][180,195]`、`1000015283.jpg`、`其他应用打开` `[816,106][1054,195]`）完整保留，双击 `3×` 高清放大文字锐利清晰；返回首页确认「山人炒货」未读数 `7` 完整保留；全程核查 `logcat -b crash` 确认 **`CrashBufferLines=0 FatalHits=0`** | **通过** |

---

## 四、现网配置刷新同步清单

本次官方 Release [`v2.4.7`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.7) Android 产物与版本文件已完成全量核验，可交付 `jianqiao-gemini-3`（PM）用于同步国内 OSS 版本化直链（`jianqiao-android-v2.4.7.apk`）与服务端 `/api/client/version?platform=android` 接口：

- **Android APK (`versionCode=17`, `versionName="2.4.7"`)**：
  - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.7/jianqiao-android.apk`
  - 精确字节数：`915158`
  - SHA-256：`dd67010f61b8aed14026f7c5e545ffdb06cc125cc2b641f1ec194e257d06ea0e`
- **Desktop EXE (Windows NSIS Installer `2.4.7`)**：
  - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.7/jianqiao-desktop.exe`
  - Release 清单字节数：`121521386`
  - SHA-256：`87e9215192efb1870647224f4b2c8f43ae70f1e40bd6260144109d2df315d636`
