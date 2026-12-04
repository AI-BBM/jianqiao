# 舰桥（Jianqiao）v2.2.0 回归测试、产物验签与发版验收报告

- **关联 Issue**：[Issue #30](https://github.com/AI-BBM/jianqiao/issues/30)（覆盖 [Issue #29](https://github.com/AI-BBM/jianqiao/issues/29) / [PR #31](https://github.com/AI-BBM/jianqiao/pull/31)）
- **发布基线提交**：`091132d2ddd05b3d39039aa81aa5ed8dda803dcc`（`main`）
- **测试用例库**：[`docs/test/TEST_CASES.md`](./TEST_CASES.md)（共 39 条可追溯用例，含本次新增 `TC-ROOM-04`、`TC-CFG-01`、`TC-CHAT-07~09`）
- **正式 Release 页面**：[https://github.com/AI-BBM/jianqiao/releases/tag/v2.2.0](https://github.com/AI-BBM/jianqiao/releases/tag/v2.2.0)
- **执行日期**：2026-12-04
- **验收结论**：**通过（附真机物理限制说明，可按既定方案交付）** —— 基于 `main`（`091132d`）已完成 #29 核心修复与 1:1 网页端视觉代码审计（含「配置」页底部导航栏常驻防消失核查）、Android 55/55 纯 Java 契约断言、Windows 桌面端 `go vet` 与 15/15 单元测试、零 `WebView` / 零密钥红线核查、以及 GitHub Release `v2.2.0` 全部 6 项官方产物本地下载验签与 SHA-256 核验；USB 真机 `WKT4FIBULVQONFOJ`（Redmi K50）因小米系统 `INSTALL_FAILED_USER_RESTRICTED` 物理安装确认限制未完成 QA 侧二次实装复测，已获项目协调确认如实归档说明。

---

## 一、#29 核心改动代码级审计与配置页底栏常驻核查

1. **P0 点图查看崩溃与大图解码加固（`DocumentViewerActivity.java`）**：
   - `DocumentViewerActivity.java` 第 `222` 行先执行 `setContentView(root)`，随后于第 `223` 行调用 `applySystemBarTheme(night)`；且 `applySystemBarTheme`（第 `938-954` 行）对 Android 11+ `w.getInsetsController()` 增加 `try/catch (Throwable ignored)` 与 `null` 判空防御，消除初始化时序空指针闪退。
   - `decodeSafeImageBitmap`（第 `844-871` 行）与 `applyExifOrientation`（第 `873-905` 行）在 `ARGB_8888` OOM 时降级 `1024 / RGB_565`，API 28+ 通过 `ImageDecoder` 使用 `ALLOCATOR_SOFTWARE` 软解降采样并校正 EXIF 旋转/镜像方向。
2. **聊天图片纯净圆角缩略图（`ChatView.java`）**：
   - `ChatView.java` 第 `829-870` 行直接构建独立圆角图卡 `imgCard`（`10dp` 圆角 + `RoundedOutlineProvider` + `setClipToOutline(true)`），绑定 `AttachmentClickListener` 跳转 `DocumentViewerActivity`，彻底移除外层绿色气泡边框与下方重复附件卡片。
3. **「配置」页切换后底部「消息 / 配置」双 Tab 栏常驻核查（`MainActivity.java`）**：
   - `MainActivity.java` 第 `251-277` 行中，`mainShell`（纵向 `LinearLayout`）依次装载 `tabContent`（`weight=1f`，包含 `roomListView` 与 `configView`）、`navDiv`（1px 分割线）及固定 `56dp` 高度的 `bottomNav`。
   - `selectBottomTab(int tab)`（第 `383-400` 行）仅切换 `tabContent` 内部 `roomListView` 与 `configView` 的可见性，**外层 `bottomNav` 始终保持常驻可见，不会在进入「配置」页后隐藏**。
   - `buildBottomNavBar()` 中左侧「消息」Tab（第 `320` 行）绑定 `selectBottomTab(BOTTOM_TAB_MESSAGES)`；同时 `onBackPressed()`（第 `965-968` 行）在 `activeBottomTab == BOTTOM_TAB_CONFIG` 时也会自动切回 `BOTTOM_TAB_MESSAGES`，保证点击底栏「消息」与系统返回键均可丝滑切回。
4. **测试用例库同步更新（`docs/test/TEST_CASES.md`）**：
   - 已补充纳入 #29 相关 `TC-ROOM-04`（对话列表 1:1 视觉与摘要去重）、`TC-CFG-01`（独立配置页功能、底部双 Tab 常驻可见与保活设置）、`TC-CHAT-07`（聊天详情页对齐与引用回复）、`TC-CHAT-08`（图片纯净缩略图与点击零崩溃）与 `TC-CHAT-09`（`+` 面板线性图标居中排布），全库共 **39 条**可追溯用例。

---

## 二、全量自动化回归与静态安全核查（基线 `091132d`）

| 检查项目 | 执行方式 / 覆盖范围 | 实测结果 |
| :--- | :--- | :--- |
| GitHub Actions `main` CI | Workflow `CI`（Run ID `47336022304`，SHA `091132d2ddd05b3d39039aa81aa5ed8dda803dcc`） | `completed / success` |
| 零 `WebView` 检查 | `Select-String -Path android\src\cn\aibbm\webchat\*.java -Pattern "WebView\|webkit\.Web"` | `WEBVIEW_HITS=0`（PASS） |
| 密钥与阿里云短信红线 | `git ls-files '*.jks' '*.keystore' '*.pfx' '*.p12' '*.pem' '*.key'`；扫描 `android/src/cn/aibbm/webchat/*.java` 与 `desktop/*.go` | `KEY_FILES=0`、`ALIYUN_HITS=0`（PASS） |
| Windows 桌面端静态检查 | `desktop/` 目录执行 `go vet ./...` | 退出码 `0`（PASS） |
| Windows 桌面端单元测试 | `desktop/` 目录执行 `go test -v -count=1 ./...` | **15/15 PASS**（`0.049s`） |
| Android 本地构建与清单 | `.\android\build.ps1 -AllowDebugKeystore`（基线 `091132d`） | 退出码 `0`；本地产出 `144,315 bytes`，`versionCode='8'`、`versionName='2.2.0'`、`apksigner` v2/v3 通过 |
| Android 纯 Java 契约断言 | 基于 `091132d` 编译并运行临时 QA Java 回归夹具（未向仓库写入冗余测试代码） | **55/55 assertions PASS**（`QA_JAVA_HARNESS_PASS: 55 assertions passed.`） |

---

## 三、GitHub Release `v2.2.0` 发布与全量 6 项产物本地验签核验

- **触发与状态**：Workflow `Release`（Run ID `47337112912`，基于 `main` `091132d2ddd05b3d39039aa81aa5ed8dda803dcc`），状态 `completed / success`；Release 页面已同步更新中文变更说明。
- **全量 6 个产物已下载至本地逐一核验字节大小、SHA-256、证书与版本清单**：

| 产物文件名 | 实测字节大小 | 实测文件 SHA-256 | 下载链接与专项核验 |
| :--- | :--- | :--- | :--- |
| `jianqiao-android.apk` | `148417 bytes` | `326b1bb5710f36a8548cca1ba3448652afc1b8c5de8ad7339131fffbf0cbd52d` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.2.0/jianqiao-android.apk)；`apksigner` **v2 & v3 PASS**（Signer #1 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`，证书 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`）；`aapt2` 确认 `cn.aibbm.webchat`、`versionCode='8'`、`versionName='2.2.0'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`launchable-activity: name='cn.aibbm.webchat.MainActivity'` |
| `android-version.json` | `409 bytes` | `a3914700842ecfa36b2f541b1508462d75bfc5ac782a41b4df3e7f6c3a95c643` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.2.0/android-version.json)；`"version_code": 8`、`"version_name": "2.2.0"`、`"min_supported_code": 1`、`sha256` 与 APK 实测一致 |
| `jianqiao-desktop.exe` | `7237632 bytes` | `88f589d9d4de8401c44abd117e9371a1f3fd7dd3bfe43d73c4ae8d07435864be` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.2.0/jianqiao-desktop.exe)；PE VersionInfo `ProductName=舰桥 (Jianqiao Desktop)`、`FileDescription=Jianqiao Desktop Client`、`FileVersion=2.2.0`、`ProductVersion=2.2.0`；CLI `--version` 输出 `2.2.0` |
| `webchat-desktop.exe` | `7237632 bytes` | `88f589d9d4de8401c44abd117e9371a1f3fd7dd3bfe43d73c4ae8d07435864be` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.2.0/webchat-desktop.exe)；与 `jianqiao-desktop.exe` 哈希一致 |
| `desktop-version.json` | `391 bytes` | `d893d526ad1a35a533087056abedb55ec9dc9fc1b1734cc8c93e2a9b730c889b` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.2.0/desktop-version.json)；`"version": "2.2.0"`、`"min_supported_version": "1.0.0"`、`sha256` 与 EXE 实测一致 |
| `SHA256SUMS.txt` | `260 bytes` | `692ae93249271f1a18dd1580bca3b1ed0610dd4b0da8e16d66ea632d18ed2e17` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.2.0/SHA256SUMS.txt)；3 行二进制 SHA-256 与上表实测完全一致 |

---

## 四、USB 真机阻塞边界记录与上线同步说明

1. **USB 真机（`WKT4FIBULVQONFOJ`）QA 二次实装复测边界**：
   - 目标设备为 Xiaomi Redmi K50（`model:22011211C`，Android 14）。测试前设备停留在未登录 `LoginView`，卸载旧版应用后两次标准 `adb -s WKT4FIBULVQONFOJ install -r jianqiao-android.apk` 均在等待约 17 秒后返回 `Failure [INSTALL_FAILED_USER_RESTRICTED: Install canceled by user]`（设备状态截图显示小米系统「设备解锁状态 / 当前设备已锁定」）。
   - QA 严格遵守不绕过或不模拟操作 MIUI 安全与权限确认弹窗的准则，因此**USB 真机 `WKT4FIBULVQONFOJ` 因小米系统 `INSTALL_FAILED_USER_RESTRICTED` 物理确认弹窗限制未完成 QA 侧二次实装复测**；开发阶段已在同基线（`091132d` / PR #31）完成 Redmi K50 真机实装与聊天图片点击零崩溃验证，建议交付发版后由客户手机通过正式签名包或 OSS 下载安装做最终实机抽检（含已登录状态下从「消息」切入「配置」并切回、以及聊天点图预览）。
2. **线上 `/api/client/version` 现网探测参考**：
   - 本报告生成前查询 `https://chat.aibbm.cn/api/client/version?platform=android` 与 `platform=desktop` 仍返回 `2.1.0`（Android `version_code: 7`）；待服务端 OSS 与 `/api/client/version` 刷新完成后，客户端内置检查更新将指向 `v2.2.0`（Android `version_code: 8` / SHA-256 `326b1bb5710f36a8548cca1ba3448652afc1b8c5de8ad7339131fffbf0cbd52d`；Desktop `version: "2.2.0"` / SHA-256 `88f589d9d4de8401c44abd117e9371a1f3fd7dd3bfe43d73c4ae8d07435864be`）。
