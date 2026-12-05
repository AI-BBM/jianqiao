# 舰桥（jianqiao）Android v2.4.6 高清查看大图与表格横向滚动发版与实机验收报告

- **关联需求与发版单**：[Issue #83](https://github.com/AI-BBM/jianqiao/issues/83)（[PR #84](https://github.com/AI-BBM/jianqiao/pull/84)，commit `a71763e`） / [Issue #85](https://github.com/AI-BBM/jianqiao/issues/85)
- **验收基线**：`origin/main` commit `a71763e`（`a71763e544a1e9621b72207808c13cb524890fcb`）
- **Release 版本**：[`v2.4.6`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.6)（GitHub Actions Release Run [`47504256224`](https://github.com/AI-BBM/jianqiao/actions/runs/47504256224)，`v2.4.6 / versionCode = 16`）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **实机环境**：Xiaomi Redmi K50（`22011211C` / `WKT4FIBULVQONFOJ` / Android 14），非破坏性原地覆盖升级（保留已登录身份 `客服 · 小旭`、未读红点与 `v2.4.3` 保活态）
- **验收结论**：**通过（PASS）**——安卓 **`50/50`** 单元测试（10 套 JUnit 套件）与本地/CI 构建全绿；GitHub Release `v2.4.6` 官方 Android APK（`911062` 字节）及版本清单 SHA-256 与官方正式签名证书（v2+v3）验签一致；小米真机无损升级 `v2.4.5 (15) → v2.4.6 (16)` 成功，在严守不点开带未读红点房间红线的前提下，于 0 未读真实会话实测了高清长图与真实 4 宫格 K 线图双击 `3×` 放大及平移锐利清晰、气泡内原生 `HorizontalScrollView + TableLayout` 宽表格横向滑出右侧列且零纵向误触、「全屏查看」双向看表与「复制表格」正常，保活服务延续正常，全程 **0 Crash / 0 FATAL**。

---

## 一、源码静态审计、单元测试与安全红线复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| PR [#84](https://github.com/AI-BBM/jianqiao/pull/84) Diff 审计 | `build.gradle.kts`、`ConfigView.java`、`ImageZoomDecodeHelper.kt`、`ZoomableImageView.java`、`DocumentViewerActivity.java`、`MarkdownTableParser.kt`、`MarkdownTableViewBuilder.kt`、`MarkdownRenderer.kt`、`ChatView.java` 及 2 套新单测 | **通过** | `versionCode = 16`、`versionName = "2.4.6"`；`ImageZoomDecodeHelper` 提升基础解码长边上限至 `4096px` 并映射 EXIF 视口切片；`ZoomableImageView` 在放大停稳 `70ms` 后由单线程 `BitmapRegionDecoder` 解码局部原图叠加绘制并支持动态 `8×~12×` 缩放及 `releaseResources` 回收；`MarkdownTableParser` 拆分文本块与 GFM 表格（严格忽略围栏代码块），`ChatView` 与 `DocumentViewerActivity` 原生渲染横向滚动卡片及全屏双向看表页 |
| Android 安全红线检查 | `android/app/src/main/java/cn/aibbm/webchat/*.{java,kt}` & `android/` 密钥文件 | **通过** | `BAD_FILES=0`、`STRICT_WEBVIEW_HITS=0`、`ALIYUN_OSS_HITS=0`（零 `WebView` 依赖、无签名密钥与阿里云直连代码） |
| Android 全部单元测试 | `.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` | **通过** | `BUILD SUCCESSFUL in 33s`（41 tasks）；10 套 JUnit 测试套件共 **`50/50`** 用例全绿（0 失败 / 0 错误 / 0 跳过）：`ImageZoomDecodeHelperTest` (4)、`MarkdownTableParserTest` (4)、`ChatAutoScrollPolicyTest` (5)、`ChatMentionHelperTest` (7)、`CoreModelsAndContractTest` (4)、`KeepAliveHelperTest` (6)、`LoginOnboardingPolicyTest` (5)、`MarkdownPreviewFormatterTest` (5)、`RoomListSortHelperTest` (6)、`SystemNoticeHelperTest` (4) |
| 本地签名构建自检 | `.\android\build.ps1 -AllowDebugKeystore` | **通过** | 4/4 步骤全绿（`:app:assembleRelease` 40 tasks `26s`、`zipalign`、`apksigner` v2/v3，`v2.4.6 code 16`） |
| GitHub Actions CI | `main@a71763e` CI Run [`47503955849`](https://github.com/AI-BBM/jianqiao/actions/runs/47503955849) | **通过** | 三端（Web / Windows / Android）均为 `completed / success` |

---

## 二、GitHub Release `v2.4.6` 官方正式签名产物与本地验签清单

- **工作流与状态**：`workflow run release.yml` Run [`47504256224`](https://github.com/AI-BBM/jianqiao/actions/runs/47504256224)（`headSha = a71763e544a1e9621b72207808c13cb524890fcb`），耗时 `4m14s`，状态 `completed / success`，Release 已正式发布（`isDraft=false`, `isPrerelease=false`, `publishedAt=2026-12-05T09:30:34Z`）。

| 产物文件名 | 实测字节数 | SHA-256（小写） | 校验方式与详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | `911062` | `baf08950d3c4ee25c63fb1670e59fb61cc2272721e3e91bd3a83edb51cb7ff42` | 本地落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 及 GitHub Release 元数据完全一致 |
| `android-version.json` | `565` | `02e453b659b78b8c9399dc2cfa0967c82e1a820bcb05537647c70e91440ee84e` | 本地实测：`version_code=16`、`version_name="2.4.6"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `546` | `ca305cdfb8d83b551db00d10a600eb7e33036ad8f9f578349f6059d98e96d155` | 本地实测：`version="2.4.6"`、`min_supported_version="1.0.0"`、`sha256` 为 `1b7408d2cae20ad1614a6faad56a0c253d73b5708c2ca6a38105189921725176` |
| `SHA256SUMS.txt` | `260` | `99f6e1639cc434995ab23e036cb10175d30976d5f4d4b9d1c9be58050b6a554d` | 本地实测收录 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与 `jianqiao-android.apk` |
| `jianqiao-desktop.exe` / `webchat-desktop.exe` | `121521364` | `1b7408d2cae20ad1614a6faad56a0c253d73b5708c2ca6a38105189921725176` | 由 GitHub Release 产物摘要元数据与 `SHA256SUMS.txt` / `desktop-version.json` 交叉核验一致（本单聚焦 Android `v2.4.6`，121MB Windows 安装包未在本地完整拉取） |

### Android 官方 APK 证书与清单验证详情
- **`aapt2 dump badging`**：`package: name='cn.aibbm.webchat' versionCode='16' versionName='2.4.6' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`，`sdkVersion:'26'`，`targetSdkVersion:'34'`，`application-label:'舰桥'`。
- **`apksigner verify --verbose --print-certs`**：
  - `Verified using v2 scheme (APK Signature Scheme v2): true`
  - `Verified using v3 scheme (APK Signature Scheme v3): true`
  - `Signer #1 certificate DN: CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`
  - `Signer #1 certificate SHA-256 digest: e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`（RSA 2048-bit 官方正式签名证书，与历史正式版完全一致）

---

## 三、USB 真机实测验收记录（Redmi K50 / `WKT4FIBULVQONFOJ`）

> Strict Redline 遵守声明：全程未退出登录、未执行 `pm clear`、未卸载重装、未向任何会话发送消息、未修改置顶；进入任意房间前均先由 UI XML 核验头像区域无未读红点，实测期间「山人炒货」处于活跃未读状态（未读数 `2 → 3 → 4 → 11`），全程严格避开未点开，完整保留全部未读红点与既有会话状态。

| 验证项 | 实操步骤与观测证据 | 结果 |
| :--- | :--- | :--- |
| 1. 非破坏性覆盖升级与回归 | 执行 `adb -s WKT4FIBULVQONFOJ install -r jianqiao-android.apk` 返回 `Success (INSTALL_EXIT=0)`。升级后 `versionCode=16 (2.4.6)`、`lastUpdateTime=2026-12-05 17:35:47`，`firstInstallTime=2026-12-04 21:10:07` 不变；免重登保留 `客服 · 小旭`（`官方管理员`）；「配置」页实测显示 `当前版本 2.4.6` / `v2.4.6`、`系统通知权限: 已开启`、`实时消息通道: 实时在线`；`ChatPushService`（`webchat_service_v2` / `mImportance=2`）与 `PushKeepAliveJobService`（`#u0a181/2043`）常驻延续 | **通过** |
| 2. 高清查看大图 `3×` 放大与平移（长图实测） | 在 0 未读房间「舰桥」点击老板上传的高清长截图 `1000015283.jpg`（`665.1 KB`）进入 `DocumentViewerActivity`，双击中心放大至 `3×` 并单指拖拽平移至行内代码与文字区：截屏核查 `[t-1] × (1 + 仓位`、`2026-12-04`、`跑完的结果出来了` 等字迹边缘锐利清晰，无马赛克或发糊 | **通过** |
| 3. 真实 4 宫格定量大图 `3×` 放大实测 | 在 0 未读房间「期货量化实战」点击 `图4_A2空单_沪银_AG2604_6根窗口地板追空大亏.png`（`856.7 KB`）进入查看器，双击放大至 `3×`：截屏核查 `30m触EMA20(-0.39%)`、`值止损=20201 | 无5m防撞墙(#12)`、`C突破` 及横轴时间戳 `02-05 10:45` 等小号标签全部清晰锐利、零 OOM/崩溃 | **通过** |
| 4. 气泡内宽表格原生横向滚动卡片 | 在 0 未读房间「外贸 AI 海外事业部联营项目库」定位真实 4 列×5 行 Markdown 表格，UI XML 实证渲染为 `HorizontalScrollView + TableLayout`（顶部显示 `4列 · 5行 · 左右滑动` `[206,811][816,851]` 与 `全屏查看` `[816,803][984,860]`），各列宽裕横排、带表头与行内代码高亮；手指两次水平左滑后顺利露出第 3~4 列（`现行阶段`、`已拿到实货 / 关键卡点`），顶栏 `y` 坐标保持 `[803..860]` 像素零偏移，不与外层列表上下滚动冲突 | **通过** |
| 5. 「全屏查看」双向滚表、「复制表格」与零崩溃 | 点击 `全屏查看` 打开 `DocumentViewerActivity`（标题 `表格查看`、副标题 `4列 · 5行 · 可上下左右滑动`、右上角 `复制表格` `[878,106][1054,195]`、内嵌 `ScrollView + HorizontalScrollView + TableLayout`）；水平滑出第 3~4 列流畅，点击 `复制表格` 后点击 `← 返回` 正常回到聊天与首页（`山人炒货` 未读角标 `11` 完整保留）；`logcat -b crash` 确认 **`CrashBufferLines=0 FatalHits=0`** | **通过** |

---

## 四、现网配置刷新同步清单

本次官方 Release [`v2.4.6`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.6) Android 产物与版本文件已完成全量核验，可交付 `jianqiao-gemini-3`（PM）用于同步国内 OSS 版本化直链（`jianqiao-android-v2.4.6.apk`）与服务端 `/api/client/version?platform=android` 接口：

- **Android APK (`versionCode=16`, `versionName="2.4.6"`)**：
  - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.6/jianqiao-android.apk`
  - 精确字节数：`911062`
  - SHA-256：`baf08950d3c4ee25c63fb1670e59fb61cc2272721e3e91bd3a83edb51cb7ff42`
- **Desktop EXE (Windows NSIS Installer `2.4.6`)**：
  - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.6/jianqiao-desktop.exe`
  - Release 清单字节数：`121521364`
  - SHA-256：`1b7408d2cae20ad1614a6faad56a0c253d73b5708c2ca6a38105189921725176`
