# 舰桥（jianqiao）Android v2.4.9 消息气泡宽度扩展发版与实机验收报告

- **关联需求与发版单**：[Issue #103](https://github.com/AI-BBM/jianqiao/issues/103)（[PR #104](https://github.com/AI-BBM/jianqiao/pull/104)，commit `d335cb2`） / [Issue #105](https://github.com/AI-BBM/jianqiao/issues/105)
- **验收基线**：`origin/main` commit `d335cb2`（`d335cb26fd94a8361c5346a8ae686dd1146a1e43`）
- **Release 版本**：[`v2.4.9`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.9)（GitHub Actions Release Run [`47550583443`](https://github.com/AI-BBM/jianqiao/actions/runs/47550583443)，`v2.4.9 / versionCode = 19`）
- **验收执行**：项目测试团队（QA）
- **实机环境**：Xiaomi Redmi K50（`22011211C` / `WKT4FIBULVQONFOJ` / Android 14 / `1080×2400 @ 420dpi` / 系统自动旋转开启 `accelerometer_rotation=1`），非破坏性原地覆盖升级（保留已登录身份 `客服 · 小旭`、未读红点与后台保活态）
- **验收结论**：**通过（PASS）**——安卓 **`61/61`** 单元测试（12 套 JUnit 套件，含新增 `ChatBubbleLayoutHelperTest` 3/3）与本地/CI 构建全绿；GitHub Release `v2.4.9` 官方 Android APK（`927446` 字节）及版本清单 SHA-256 与官方正式签名证书（v2+v3）验签一致；小米真机无损升级 `v2.4.8 (18) → v2.4.9 (19)` 成功，在严守不退出登录、不 `pm clear`、不发消息、不改置顶、不点开带未读红点业务房间红线的前提下，于多间 0 未读真实会话实证：外层消息行水平内边距收紧为 `10dp`（`26px`），对方（项目助手）长消息气泡与内嵌 Markdown 宽表格气泡右边界直接贴近屏幕右侧 `10dp` 边缘（`[142, ...][1054, ...]`，宽度 `912px`，距右缘仅 `26px`，内嵌表卡宽 `848px`），短文本保持 `WRAP_CONTENT` 紧凑包裹（如己方单行气泡 `259px` / `376px` / `454px`），己方普通多行气泡 `leftMargin = 16dp`（`68px`）右对齐清晰美观，文件卡片标题放宽至 `210dp`（实测 `551px`），全屏看表横竖屏切换、居中系统通知与后台保活零回归，全程 **0 Crash / 0 FATAL**。

---

## 一、源码静态审计、单元测试与安全红线复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| PR [#104](https://github.com/AI-BBM/jianqiao/pull/104) Diff 审计 | `build.gradle.kts`、`ConfigView.java`、`ChatBubbleLayoutHelper.kt`、`ChatBubbleLayoutHelperTest.kt`、`ChatView.java` | **通过** | `versionCode = 19`、`versionName = "2.4.9"`、`ConfigView` 兜底 `"2.4.9"`；新增纯 Kotlin 策略 `ChatBubbleLayoutHelper`（`ROW_HORIZONTAL_PADDING_DP = 10`、`SELF_NORMAL_LEFT_MARGIN_DP = 16`、`FILE_CARD_TITLE_MAX_WIDTH_DP = 210`）：对方消息（`!mine`）普通/全宽气泡与文件卡 `rightMarginDp = 0`，己方全宽消息 `leftMarginDp = 0`、普通文本与文件卡 `leftMarginDp = 16`；`ChatView.java` 统一接入 `ChatBubbleLayoutHelper` 常量与策略方法 |
| Android 安全红线检查 | `android/app/src/main/java/cn/aibbm/webchat/*.{java,kt}` & `android/` 密钥文件 | **通过** | `BAD_FILES=0`、`ALIYUN_OSS_HITS=0`、非注释代码 `android.webkit.WebView` / `\bWebView\b` 命中数为 **`0`**（零签名密钥入仓、零 `WebView` 依赖、零阿里云直连代码） |
| Android 全部单元测试 | `.\gradlew.bat testDebugUnitTest --no-daemon --quiet` | **通过** | 12 套 JUnit 测试套件共 **`61/61`** 用例全绿（0 失败 / 0 错误 / 0 跳过）：`ChatBubbleLayoutHelperTest` (3，覆盖对方普通/全宽气泡 `rightMarginDp == 0`、己方全宽 `0` / 普通 `16dp`、文件卡边距与 `10dp` 行边距/`210dp` 文件名宽度)、`ChatAutoScrollPolicyTest` (5)、`ChatMentionHelperTest` (7)、`CoreModelsAndContractTest` (4)、`ImageZoomDecodeHelperTest` (4)、`KeepAliveHelperTest` (6)、`LoginOnboardingPolicyTest` (5)、`MarkdownPreviewFormatterTest` (5)、`MarkdownTableParserTest` (6)、`RoomListSortHelperTest` (6)、`SystemNoticeHelperTest` (4)、`VideoPlaybackHelperTest` (6) |
| 本地签名构建自检 | `.\android\build.ps1 -AllowDebugKeystore` | **通过** | 4/4 步骤全绿（`:app:assembleRelease`、`zipalign`、`apksigner` v2/v3，`v2.4.9 code 19`） |
| GitHub Actions CI | `main@d335cb2` CI Run [`47550238009`](https://github.com/AI-BBM/jianqiao/actions/runs/47550238009) | **通过** | 耗时 `1m37s`，三端（Windows Desktop / Web Frontend / Android Client）均为 `completed / success` |

---

## 二、GitHub Release `v2.4.9` 官方正式签名产物与本地验签清单

- **工作流与状态**：`workflow run release.yml` Run [`47550583443`](https://github.com/AI-BBM/jianqiao/actions/runs/47550583443)（`headSha = d335cb26fd94a8361c5346a8ae686dd1146a1e43`），耗时 `4m24s`，状态 `completed / success`，Release 已正式发布（`isDraft=false`, `isPrerelease=false`, `publishedAt=2026-12-05T17:59:13Z`）。

| 产物文件名 | 实测字节数 | SHA-256（小写） | 校验方式与详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | `927446` | `778afbf79d6dacbc9f6bff649ab348b2bfb6b76af8e40367b40cb274948fb172` | 本地落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 及 GitHub Release 元数据完全一致 |
| `android-version.json` | `535` | `ca5652d74ee7d5bdf1ef2b671a2b7b20bc84e6b224a71461f8be319edea9a256` | 本地实测：`version_code=19`、`version_name="2.4.9"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `516` | `cb6612db1ecf8c08c9994b9d553c040ec581f316ad39c5940e63364b44ceb4b9` | 本地实测：`version="2.4.9"`、`min_supported_version="1.0.0"`、`sha256` 为 `8ac784fab3d9d9c6d82119e83b4f3339fc5c76716debd126ca07db4096e480f9` |
| `SHA256SUMS.txt` | `260` | `743145c4f0a5b67bc01ad2024cb2d9c1c318ca28a2aaffc6cfbc5c086e96d957` | 本地实测收录 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与 `jianqiao-android.apk` |
| `jianqiao-desktop.exe` / `webchat-desktop.exe` | `121521398` | `8ac784fab3d9d9c6d82119e83b4f3339fc5c76716debd126ca07db4096e480f9` | 由 GitHub Release 资产 API、`SHA256SUMS.txt` 与 `desktop-version.json` 交叉核验一致（本单聚焦 Android `v2.4.9`，Windows 安装包未在本地完整拉取） |

### Android 官方 APK 证书与清单验证详情
- **`aapt2 dump badging`**：`package: name='cn.aibbm.webchat' versionCode='19' versionName='2.4.9' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`，`sdkVersion:'26'`，`targetSdkVersion:'34'`。
- **`apksigner verify --verbose --print-certs`**：
  - `Verified using v2 scheme (APK Signature Scheme v2): true`
  - `Verified using v3 scheme (APK Signature Scheme v3): true`
  - `Signer #1 certificate DN: CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`
  - `Signer #1 certificate SHA-256 digest: e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`（RSA 2048-bit 官方正式签名证书，与历史正式版完全一致）

---

## 三、USB 真机实测验收记录（Redmi K50 / `WKT4FIBULVQONFOJ`）

> Strict Redline 遵守声明：全程未退出登录、未执行 `pm clear`、未卸载重装、未向任何会话发送消息、未修改置顶；进入任意房间前均先由 UI XML 核验头像区域无未读红点，实测期间带未读红点房间（`山人炒货`、`舰桥`、`CAD 制图`）全程严格避开未点开，完整保留全部未读红点与既有会话状态（期间还直接观测到老板在其他端阅读/收发引发的实时 SSE 推送与已读同步）。

| 验证项 | 实操步骤与观测证据 | 结果 |
| :--- | :--- | :--- |
| 1. 无损升级、竖屏锁定与保活回归 | 执行 `adb -s WKT4FIBULVQONFOJ install -r jianqiao-android.apk` 返回 `Success (INSTALL_EXIT=0)`。升级后 `versionCode=19 (2.4.9)`、`lastUpdateTime=2026-12-06 02:01:15`，`firstInstallTime=2026-12-04 21:10:07` 不变；免重登保留 `客服 · 小旭`（`官方管理员`）；「配置」页实测显示 `当前版本 2.4.9` / `v2.4.9`、`系统通知权限: 已开启`、`实时消息通道: 实时在线`；`ChatPushService`（`webchat_service_v2` / `isForeground=true` / `foregroundId=1001`）与 `PushKeepAliveJobService`（`#u0a181/2043` / `15m` 周期）常驻延续；在系统自动旋转开启（`accelerometer_rotation=1`）下，`MainActivity` 严格锁定 `SCREEN_ORIENTATION_PORTRAIT`（`1080×2400`、`mRotation=ROTATION_0`） | **通过** |
| 2. 对方长消息气泡扩展至右侧 `10dp` 边缘 | 在 0 未读「期货量化实战」「AI短视频项目群」「外贸 AI 海外事业部联营项目库」「agent-teams 企微群」「刘老师百校支撑群」「杭州市观澜中学智能体优化」通过 `uiautomator dump` 与截屏核实：外层消息行左头像 `AI` 起始于 `left=26px`（`10dp @ 420dpi = 26.25px`），`contentCol` 右界到达 `1054px`（距 `1080px` 屏幕右缘仅 `26px` = `10dp`）；所有对方（`项目助手`）长消息气泡外框为 **`[142, ...][1054, ...]`（宽度 `912px`，内部 `TextView` `[174, ...][1022, ...]`）**，彻底消除旧版叠加 `28dp` 外边距导致的约 `106px` 右侧大空白 | **通过** |
| 3. 短消息 `WRAP_CONTENT` 紧凑包裹与己方右对齐 | 实测 `ChatView.java` 在 `!fullWidth` 路径继续采用 `WRAP_CONTENT`；在 0 未读「AI短视频项目群」「外贸 AI 海外事业部联营项目库」核查真机单行短消息：`赶紧发布呀` 气泡 **`[679,562][938,664]`（宽 `259px`）**、`汇报一下今日战果` **`[562,255][938,357]`（宽 `376px`）**、`赶紧做，做完了发群里` **`[484,2039][938,2141]`（宽 `454px`）**、`你看着办呗，我不懂。` **`[484,1831][938,1933]`（宽 `454px`）**，均按文本自然宽度紧凑包裹且贴齐己方右侧列缘 `938px`（右侧头像 `小旭` `[959, ...][1054, ...]`）；多行己方气泡（如 `[68,721][938,1143]`）左侧起于 `68px`（`26px + 16dp(42px)`），对齐美观均衡（抽检房间内对方气泡均达多行宽度自然撑至 `1054px`，对方短消息 `WRAP_CONTENT` 紧凑包裹与 `rightMarginDp = 0` 由 `ChatView.java` 同源分支及 `ChatBubbleLayoutHelperTest` 锁定） | **通过** |
| 4. 宽表格扩展、文件卡放宽及既有能力回归 | 在 0 未读「外贸 AI 海外事业部联营项目库」实测内嵌 `3列 · 6行` 等 Markdown 宽表格气泡右界同样延至 **`1054px`**（内嵌表卡 `LinearLayout / HorizontalScrollView` 宽 **`[174, ...][1022, ...]` = `848px`**），点击「全屏查看」切至 `2400×1080`（`ROTATION_90`）、点击悬浮 `← 返回` 自动锁回 `1080×2400`（`ROTATION_0`）；在 0 未读「AI短视频项目群」实测 `single_tuduo_cad_mcp_tianzheng_v14.mp4` 文件卡为 **`[142,414][888,571]`**，文件名 `fnTv` 最大宽度 **`[305,445][856,495]`（`551px` = `210dp`）**；居中可折叠系统通知（`[68,938][1012,1180]`）正常；全程 `logcat -b crash` 确认 **`CrashBufferLines=0 FatalHits=0`** | **通过** |

---

## 四、现网配置刷新同步清单

本次官方 Release [`v2.4.9`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.9) Android 产物与版本文件已完成全量核验，可交付项目产品经理（PM）用于同步国内 OSS 版本化直链（`jianqiao-android-v2.4.9.apk`）与服务端 `/api/client/version?platform=android` 接口：

- **Android APK (`versionCode=19`, `versionName="2.4.9"`)**：
  - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.9/jianqiao-android.apk`
  - 精确字节数：`927446`
  - SHA-256：`778afbf79d6dacbc9f6bff649ab348b2bfb6b76af8e40367b40cb274948fb172`
- **Desktop EXE (Windows NSIS Installer `2.4.9`)**：
  - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.9/jianqiao-desktop.exe`
  - Release 资产字节数：`121521398`
  - SHA-256：`8ac784fab3d9d9c6d82119e83b4f3339fc5c76716debd126ca07db4096e480f9`
