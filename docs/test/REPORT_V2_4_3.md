# 舰桥（Jianqiao）Android v2.4.3 后台常驻保活加固发布与真机验收报告

- **关联 Issue**：[Issue #68](https://github.com/AI-BBM/jianqiao/issues/68)（覆盖 [Issue #65](https://github.com/AI-BBM/jianqiao/issues/65) / [PR #66](https://github.com/AI-BBM/jianqiao/pull/66)）
- **验收与发布基线提交**：`7be8fd8c3cad80b53036965e9b3f88cba74b2803`（`main`）
- **测试用例库**：[`docs/test/TEST_CASES.md`](./TEST_CASES.md)（共 63 条可追溯用例，含本次新增 `TC-CFG-02`、`TC-SSE-03` 及更新 `TC-REG-01`）
- **正式 Release 页面**：[https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.3](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.3)（`Latest`）
- **执行日期**：2026-12-05（UTC `2026-12-04T18:57~19:08Z`）
- **验收结论**：**全面通过（36/36 Android 单测全绿、`build.ps1` 与三端 CI 全绿、官方正式签名 Release `v2.4.3` 全部 6 项产物验签一致，Xiaomi Redmi K50 真机无损升级、通知渠道 `webchat_service_v2` `IMPORTANCE_LOW (2)`、`PushKeepAliveJobService` 周期调度、小米自启动/省电保活引导、退后台进程存活及聊天回归零崩溃实测全绿，可放行同步国内 OSS 与 `/api/client/version?platform=android` 更新清单）**

---

## 一、`v2.4.3` 后台保活加固代码级与安全红线审计（基线 `7be8fd8`）

1. **权限声明与架构合规（`AndroidManifest.xml`、`BootReceiver.java`、`android/app/build.gradle.kts`）**：
   - `AndroidManifest.xml` 新增 `<uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" />` 与 `<uses-permission android:name="android.permission.WAKE_LOCK" />`，注册 `PushKeepAliveJobService`（`android:permission="android.permission.BIND_JOB_SERVICE"`）；
   - `BootReceiver.java` 移除旧 `android.webkit.CookieManager` 遗留引用，改用 `ApiClient.hasAnySession(context)` 触发 `PushKeepAliveJobService.schedule(context)` 与 `ChatPushService.startOrReconnect(context, false)`；
   - `android/app/build.gradle.kts` 升级 `versionCode = 13`、`versionName = "2.4.3"`（`applicationId = "cn.aibbm.webchat"`、`minSdk = 26`、`targetSdk = 34`）。
2. **前台服务权重、网络瞬间重连与系统弹窗过滤（`ChatPushService.java`、`PushKeepAliveJobService.java`）**：
   - 新建独立前台常驻通知渠道 `webchat_service_v2`（`NotificationManager.IMPORTANCE_LOW`，API 31+ 设置 `FOREGROUND_SERVICE_IMMEDIATE`），规避 Android 8+ 既有通道 `webchat_service`（`IMPORTANCE_MIN`）无法升级导致 MIUI/HyperOS 后台降权杀停的问题；
   - `registerNetworkCallback()` 注册 `ConnectivityManager.NetworkCallback`（通过 `seenInitialNetwork` 跳过初次回调），断网或切网恢复瞬间设置 `immediateReconnect = true` 并调用 `interruptConnection()`；`onDestroy()` 正确反注册；
   - 新增 15 分钟周期 `PushKeepAliveJobService`（`JOB_ID=2043`、`setPersisted(true)`、`NETWORK_TYPE_ANY`）与 `onTaskRemoved` 兜底，并兼容捕获 Android 12+ `ForegroundServiceStartNotAllowedException` 后台限制异常；
   - `handleEventJSON()` 调用 `KeepAliveHelper.isSystemNoticeEvent(senderRole, msgType)` 静默忽略 `system` 通知弹窗；`postMessageNotification()` 在构建系统消息瞬间申请 `3000ms` 超时 `PARTIAL_WAKE_LOCK` 并于 `finally` 块立即释放；登出及会话失效时在 `MainActivity` 取消 `PushKeepAliveJobService`。
3. **纯 Kotlin 厂商保活引导与状态刷新（`KeepAliveHelper.kt`、`ConfigView.java`、`MainActivity.java`、`KeepAliveHelperTest.kt`）**：
   - `KeepAliveHelper.kt` 统一封装 `isIgnoringBatteryOptimizations`、`buildBatteryWhitelistIntent`、`buildVendorAutoStartIntents`（适配 Xiaomi/Redmi/POCO、Huawei/Honor、OPPO/OnePlus/realme、vivo/iQOO 及通用 `ACTION_APPLICATION_DETAILS_SETTINGS` 兜底）、`nextReconnectBackoffMs`（`2s -> 30s`）与 `buildLockTaskGuideText`；
   - `ConfigView.java`「后台保活与电池优化」实时渲染绿色「已放行」/橙色「建议设置」并在 `MainActivity.onResume` 刷新，点击弹出三步向导（「1. 一键忽略电池优化」「2. 去开启自启动 / 无限制省电」「3. 查看多任务加锁提示」），逐项 `resolveActivity` 安全校验且支持兜底跳转。

---

## 二、自动化回归、本地构建与安全红线核查（基线 `7be8fd8`）

| 检查项目 | 执行方式 / 覆盖范围 | 实测结果 |
| :--- | :--- | :--- |
| GitHub Actions `main` CI | Workflow `CI`（Run ID [`47402838776`](https://github.com/AI-BBM/jianqiao/actions/runs/47402838776)，SHA `7be8fd8c3cad80b53036965e9b3f88cba74b2803`） | `completed / success`（`Web Frontend`、`Android Client`、`Windows Desktop` 三 Job 全绿） |
| 密钥文件跟踪检查 | `git ls-files "*.jks" "*.keystore" "*.pfx" "*.p12" "*.pem" "*.key"` | `KEY_FILES=0`（PASS） |
| 零 `WebView` 架构检查 | 扫描 `android/app/src/main` 全量 `*.java`、`*.kt` | `WEBVIEW_HITS=0`（PASS） |
| 阿里云/OSS 密钥硬编码红线 | 扫描 `android/app/src/main`、`desktop/src`、`web/src` | `ALIYUN_OSS_HITS=0`（PASS） |
| Android Gradle 单测与 Debug 构建 | `cd android && .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` | `BUILD SUCCESSFUL in 31s`（41 tasks）；JUnit XML **36/36 PASS**（`ChatAutoScrollPolicyTest` 5、`ChatMentionHelperTest` 7、`CoreModelsAndContractTest` 4、`KeepAliveHelperTest` 6、`LoginOnboardingPolicyTest` 5、`MarkdownPreviewFormatterTest` 5、`SystemNoticeHelperTest` 4） |
| Android 本地 Release 签名流程 | `.\android\build.ps1 -AllowDebugKeystore` | 4 步全过（`:app:assembleRelease` 40 tasks `26s`、`zipalign`、`apksigner` v2/v3、`v2.4.3 code 13`） |

---

## 三、GitHub Release `v2.4.3` 发布与全量 6 项产物本地验签

- **触发与状态**：基于 `main`（`7be8fd8c3cad80b53036965e9b3f88cba74b2803`）通过 `workflow_dispatch` 触发 `.github/workflows/release.yml`（Run ID [`47403595827`](https://github.com/AI-BBM/jianqiao/actions/runs/47403595827)），耗时 `4m27s`，状态 `completed / success`，正式发布为 `Latest`（`Jianqiao v2.4.3`）。

| 产物文件名 | 实测字节大小 | 实测文件 SHA-256 | 下载链接与专项核验 |
| :--- | :--- | :--- | :--- |
| `jianqiao-android.apk` | `886486 bytes` | `e1027668232f522e07b3f4e2aada7dfd5b60e388654033c5a252a0068e099fb7` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.3/jianqiao-android.apk)；`apksigner` **v2 & v3 PASS**（Signer #1 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`，证书 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`）；`aapt2` 确认 `cn.aibbm.webchat`、`versionCode='13'`、`versionName='2.4.3'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'`，已声明 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 与 `WAKE_LOCK` |
| `android-version.json` | `872 bytes` | `757f6872ab4a2bde7fa0b55f2461fd2aaa607608d2cfbeb15c80df7666f78d50` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.3/android-version.json)；UTF-8 中文正常，`"version_code": 13`、`"version_name": "2.4.3"`、`"min_supported_code": 1`、`sha256` 与 APK 一致 |
| `jianqiao-desktop.exe` | `121521360 bytes` | `7f55cab8c3f5e31310d6848054f2c960cc366445fd480aaf0a574a25e3787fd4` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.3/jianqiao-desktop.exe)；PE VersionInfo `FileVersion=2.4.3`、`ProductVersion=2.4.3`、`OriginalFilename=jianqiao-desktop.exe` |
| `webchat-desktop.exe` | `121521360 bytes` | `7f55cab8c3f5e31310d6848054f2c960cc366445fd480aaf0a574a25e3787fd4` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.3/webchat-desktop.exe)；与 `jianqiao-desktop.exe` 哈希及 PE 元信息完全一致 |
| `desktop-version.json` | `853 bytes` | `1f3eb5890a418a8f0546576fa5a6628b3ae605d2ff4d3a35d040092cbeceab81` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.3/desktop-version.json)；`"version": "2.4.3"`、`sha256` 与 EXE 一致 |
| `SHA256SUMS.txt` | `260 bytes` | `5ec0eb06390de474d14ae4a9936492cb827f0a57a02f38df2431001366ff954a` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.3/SHA256SUMS.txt)；3 行二进制 SHA-256 与实测完全一致 |

---

## 四、USB 真机实测验收（Xiaomi Redmi K50 `WKT4FIBULVQONFOJ` / Android 14）

- **测试设备与无损升级**：`WKT4FIBULVQONFOJ`（Xiaomi Redmi K50 / `22011211C` / Android 14）。升级前 `v2.4.2`（`versionCode=12`）；执行 `adb -s WKT4FIBULVQONFOJ install -r jianqiao-android.apk` 返回 **`Success`**，平滑升级至 **`versionCode=13` / `versionName=2.4.3`**（`lastUpdateTime=2026-12-05 03:05:44`，`firstInstallTime=2026-12-04 21:10:07` 保留，冷启动 `TotalTime=220ms`）。
- **操作红线遵守**：全程未退出登录、未 `pm clear`、未卸载重装、未向任何房间发送任何消息、未破坏手机原有网络环境。

| 验证项目 | 实测命令 / 真机交互 | 实测结果与实证输出 |
| :--- | :--- | :--- |
| 登录态与版本保留（`TC-REG-01`） | 升级后冷启动检查账号卡片与版本号 | **PASS**：管理员账号 `客服 · 小旭`（`官方管理员`）及 `41` 条全部对话列表完整保留；「配置」页显示 `当前版本 2.4.3` / `v2.4.3` |
| 前台保活通知渠道与权重（`TC-SSE-03`） | `dumpsys activity services cn.aibbm.webchat` & `dumpsys notification --noredact` | **PASS**：`ChatPushService` 运行态为 `isForeground=true foregroundId=1001`；使用新通道 `channel=webchat_service_v2`，`NotificationRecord` 与 `NotificationChannel` 均为 **`mImportance=2`（`IMPORTANCE_LOW`）**（对比历史通道 `webchat_service` `mOriginalImp=1` 已被彻底隔离替代） |
| `PushKeepAliveJobService` 周期调度（`TC-SSE-03`） | `dumpsys jobscheduler` 检索 `cn.aibbm.webchat` | **PASS**：已成功注册 **`JOB #u0a181/2043: cn.aibbm.webchat/.PushKeepAliveJobService`**，`PERIODIC: interval=+15m0s0ms flex=+15m0s0ms`，`PERSISTED`，状态 `[RUN_ANY_IN_BACKGROUND allowed] RUNNABLE ACTIVE`，并记录首轮 `START-P`/`STOP-P` 正常调度 |
| 「配置」页保活状态与小米三步引导（`TC-CFG-02`） | 打开「后台保活与电池优化」状态卡片并逐项触发三步弹窗 | **PASS**：列表副标题更新为「一键忽略电池优化、小米等厂商自启动与加锁引导」，状态显示橙色「建议设置」；点击弹出三步向导：<br>• 项 1 跳转小米系统「耗电详情 -> 省电策略（`com.miui.securitycenter/.PowerDetailActivity`）」；<br>• 项 2 直达 MIUI「自启动管理（`AutoStartManagementActivity`）」并列出「舰桥」开关；<br>• 项 3 弹出「多任务加锁与保活指引」（小米 / Redmi 4 步建议）；三项返回均回落 `MainActivity` 且 0 崩溃 |
| 退后台保活存活回归（`TC-SSE-03`） | 记录主进程 `pidof cn.aibbm.webchat` -> `KEYCODE_HOME` 退后台静置 `15s` -> 复查服务与热启动 | **PASS**：退后台前后主进程始终为 **同一 PID `15705`**，`ChatPushService` 连续运行未重建（`createTime=-1m45s382ms -> -2m0s688ms`，`restartTime=-2m0s688ms`），热切回前台 `TotalTime=49ms` |
| 核心聊天页回归与零崩溃（`TC-CHAT-12~14`, `TC-REG-01`） | 进入「舰桥」对话流核查气泡/头像/系统通知/自动贴底，结束后核查 `logcat` | **PASS**：`小旭 [官方]` 琥珀橙圆角头像、居中灰底系统通知卡片（`#68`/`PR #69`/`#67`）、绿色气泡与底部 `发消息...` + `+` 输入栏渲染正常且自动贴底；`CrashBufferLines=0 FatalHits=0` |

---

## 五、线上 OSS 与更新清单同步信息（`v2.4.3`）

- **Android 下载产物**：`jianqiao-android.apk`（`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.3/jianqiao-android.apk`）
- **精确字节大小**：`886486 bytes`
- **APK SHA-256**：`e1027668232f522e07b3f4e2aada7dfd5b60e388654033c5a252a0068e099fb7`
- **对应版本字段**：`version_code: 13`，`version_name: "2.4.3"`，`min_supported_code: 1`
- **`android-version.json` SHA-256**：`757f6872ab4a2bde7fa0b55f2461fd2aaa607608d2cfbeb15c80df7666f78d50`
