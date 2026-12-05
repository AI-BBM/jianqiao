# 舰桥（jianqiao）Android v2.4.5 标准置顶确认弹窗发版与实机验收报告

- **关联需求与发版单**：[Issue #79](https://github.com/AI-BBM/jianqiao/issues/79)（[PR #80](https://github.com/AI-BBM/jianqiao/pull/80)，commit `e202369`） / [Issue #81](https://github.com/AI-BBM/jianqiao/issues/81)
- **验收基线**：`origin/main` commit `e202369`（`e20236988f2636cd628cf8b9c1fe6bd6b5c77835`）
- **Release 版本**：[`v2.4.5`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.5)（GitHub Actions Release Run [`47471346770`](https://github.com/AI-BBM/jianqiao/actions/runs/47471346770)，`v2.4.5 / versionCode = 15`）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **实机环境**：Xiaomi Redmi K50（`22011211C` / `WKT4FIBULVQONFOJ` / Android 14），非破坏性原地覆盖升级（保留已登录身份 `客服 · 小旭` 与 `v2.4.3` 保活态）
- **验收结论**：**通过（PASS）**——安卓 `42/42` 单元测试与本地/CI Release 构建全绿；GitHub Release `v2.4.5` 全部 6 项官方产物字节数、SHA-256 与官方签名证书验签通过；小米真机无损升级 `v2.4.4 (14) → v2.4.5 (15)` 成功，实机 UI XML 与截屏实证「置顶聊天 / 取消置顶」标准双按钮确认弹窗、加粗微信绿 `#07C160` 确认按钮、点击「取消」保持原状、点击「确认置顶」立即排至第 0 行及点击「确认取消」完整复原列表，保活服务延续正常，全程 **0 Crash / 0 FATAL**。

---

## 一、源码静态审计、单元测试与安全红线复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| PR [#80](https://github.com/AI-BBM/jianqiao/pull/80) Diff 审计 | `RoomListSortHelper.kt`、`RoomListSortHelperTest.kt`、`MainActivity.java`、`ConfigView.java`、`build.gradle.kts` | **通过** | `versionCode = 15`、`versionName = "2.4.5"`；`ConfigView` 兜底版本号同步更新为 `"2.4.5"`；`RoomListSortHelper.buildPinConfirmDialogSpec` 纯 Kotlin 构建置顶/取消置顶确认弹窗文案（含空名称回退 `"该会话"`）；`MainActivity.showRoomPinDialog` 移除旧单项列表弹窗，改为标准双按钮 `AlertDialog` 并对 `BUTTON_POSITIVE` 应用 `theme.accentGreen`（`#07C160`）加粗、对 `BUTTON_NEGATIVE` 应用 `theme.textSecondary` |
| Android 安全红线检查 | `android/app/src/main/java/cn/aibbm/webchat/*.{java,kt}` & `android/` 密钥文件 | **通过** | `BAD_FILES=0`、`STRICT_WEBVIEW_HITS=0`、`ALIYUN_OSS_HITS=0`（零 `WebView` 依赖、无签名密钥与阿里云直连代码） |
| Android 全部单元测试 | `.\gradlew.bat testDebugUnitTest --no-daemon` | **通过** | 8 套 JUnit 测试套件共 **`42/42`** 用例全绿（0 失败 / 0 错误 / 0 跳过）：`RoomListSortHelperTest` (6，含新增 `buildPinConfirmDialogSpec_formatsPinUnpinAndFallbackName`)、`ChatAutoScrollPolicyTest` (5)、`ChatMentionHelperTest` (7)、`CoreModelsAndContractTest` (4)、`KeepAliveHelperTest` (6)、`LoginOnboardingPolicyTest` (5)、`MarkdownPreviewFormatterTest` (5)、`SystemNoticeHelperTest` (4) |
| 本地签名构建自检 | `.\android\build.ps1 -AllowDebugKeystore` | **通过** | 4/4 步骤全绿（`:app:assembleRelease` 40 tasks `26s`、`zipalign`、`apksigner` v2/v3，`v2.4.5 code 15`） |
| GitHub Actions CI | `main@e202369` CI Run [`47471042405`](https://github.com/AI-BBM/jianqiao/actions/runs/47471042405) | **通过** | 状态 `completed / success` |

---

## 二、GitHub Release `v2.4.5` 官方正式签名产物与本地验签清单

- **工作流与状态**：`workflow run release.yml` Run [`47471346770`](https://github.com/AI-BBM/jianqiao/actions/runs/47471346770)（`headSha = e20236988f2636cd628cf8b9c1fe6bd6b5c77835`），耗时 `4m41s`，状态 `completed / success`，Release 已正式发布（`isDraft=false`, `isPrerelease=false`, `publishedAt=2026-12-05T03:10:54Z`）。

| 产物文件名 | 本地实测字节数 | 本地实测 SHA-256（小写） | `SHA256SUMS.txt` / 清单校验 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | `890582` | `e38a8e1abbc85e22c555d171b4a164f197281e7e0a1d82e5bd879eead90b4e76` | 与 `SHA256SUMS.txt` 及 `android-version.json` 一致 |
| `android-version.json` | `685` | `712784882093a9fe7a11dc56d5fbabf2dfd5de0ef4eb93d5d7cd1e6e5d4e134e` | `version_code=15`、`version_name="2.4.5"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `666` | `c7a6f59f7d8c84ffe32403fe30b7a70f4b91c5d51ba302df8d62b42eb93eba0b` | `version="2.4.5"`、`min_supported_version="1.0.0"`、`download_url` 与 `sha256` 匹配 EXE |
| `SHA256SUMS.txt` | `260` | `382e2f72428d410932e5ffc88a99ad5eea1bc4a244678cd5af63c46f493c2479` | 收录 3 个二进制产物（`jianqiao-desktop.exe`、`webchat-desktop.exe`、`jianqiao-android.apk`），全量逐字节匹配 |
| `jianqiao-desktop.exe` | `121521353` | `52e8007d33f1b8557a8f78462c58110195324302b74d1e32e77faa201d858078` | `FileVersion=2.4.5`、`ProductVersion=2.4.5`、`OriginalFilename=jianqiao-desktop.exe`、`CompanyName=AI-BBM` |
| `webchat-desktop.exe` | `121521353` | `52e8007d33f1b8557a8f78462c58110195324302b74d1e32e77faa201d858078` | 同左（兼容历史别名安装包） |

### Android 官方 APK 证书与清单验证详情
- **`aapt2 dump badging`**：`package: name='cn.aibbm.webchat' versionCode='15' versionName='2.4.5' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`，`sdkVersion:'26'`，`targetSdkVersion:'34'`，`application-label:'舰桥'`。
- **`apksigner verify --verbose --print-certs`**：
  - `Verified using v2 scheme (APK Signature Scheme v2): true`
  - `Verified using v3 scheme (APK Signature Scheme v3): true`
  - `Signer #1 certificate DN: CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`
  - `Signer #1 certificate SHA-256 digest: e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`（RSA 2048-bit 官方正式签名证书，与历史正式版完全一致）

---

## 三、USB 真机实测验收记录（Redmi K50 / `WKT4FIBULVQONFOJ`）

> Strict Redline 遵守声明：全程未退出登录、未执行 `pm clear`、未卸载重装、未向任意业务会话发送测试消息、未取消任何已有置顶；仅选取当前未置顶普通会话 `浙工大`（第 8 行）完成临时置顶与取消置顶确认弹窗实测并即时复原。

| 验证项 | 实操步骤与观测证据 | 结果 |
| :--- | :--- | :--- |
| 1. 非破坏性覆盖升级与基础状态 | 升级前：`versionCode=14 (2.4.4)`，`firstInstallTime=2026-12-04 21:10:07`。执行 `adb -s WKT4FIBULVQONFOJ install -r jianqiao-android.apk` 返回 `Success (INSTALL_EXIT=0)`。升级后：`versionCode=15 (2.4.5)`、`lastUpdateTime=2026-12-05 11:16:42`，`firstInstallTime` 不变；免重登保留 `客服 · 小旭`（`官方管理员`）；「配置」页实测显示 `当前版本 2.4.5`、`v2.4.5`、`系统通知权限: 已开启`、`后台保活与电池优化: 建议设置`、`实时消息通道: 实时在线`；初始列表 10 个会话顺序完整保留 | **通过** |
| 2. 未置顶会话长按「置顶聊天」确认弹窗 | 长按未置顶普通会话 `浙工大`（第 8 行）：`uiautomator dump` 与截屏实证标准双按钮 `AlertDialog`——标题 `android:id/alertTitle`=`置顶聊天`（`[133,1050][947,1121]`）、正文 `android:id/message`=`确定将「浙工大」置顶到会话列表顶部吗？`（`[70,1142][1010,1198]`）、底部左键 `android:id/button2`=`取消`（`[600,1279][768,1421]`）、底部右键 `android:id/button1`=`确认置顶`（`[768,1279][978,1421]`，加粗微信绿高对比易辨识） | **通过** |
| 3. 点击「确认置顶」立即排至第 0 行 | 点击 `确认置顶`（`(873, 1350)`）后，UI XML 与截屏实证 `浙工大` 立即跃升至列表第 0 行，展示柔和灰置顶底色与绿色 `置顶` 徽章（`[965,258][1043,300]`） | **通过** |
| 4. 已置顶会话长按「取消置顶」确认弹窗与「取消」按钮验证 | 长按第 0 行的 `浙工大` 弹出标准双按钮 `AlertDialog`——标题 `取消置顶`、正文 `确定取消「浙工大」的置顶吗？`、底部 `取消` 与加粗微信绿 `确认取消`（`[768,1279][978,1421]`）；先点击 `取消`（`(684, 1350)`）后核验 `AFTER_CANCEL_BTN_TOP=浙工大,置顶`，弹窗关闭且状态未误改 | **通过** |
| 5. 点击「确认取消」无损复原与保活/零崩溃 | 再次长按 `浙工大` 并点击 `确认取消`（`(873, 1350)`）：复测 `PINNED_BADGE_AFTER_RESTORE=0`，会话列表与初始 XML 结构（`43914` 字节）100% 一致恢复；`dumpsys` 核实 `ChatPushService` 前台常驻（`isForeground=true foregroundId=1001 channel=webchat_service_v2 mImportance=2`）与 `PushKeepAliveJobService`（`#u0a181/2043` 15 分钟周期）正常；`logcat -b crash` 确认 **`CrashBufferLines=0 FatalHits=0`** | **通过** |

---

## 四、现网配置刷新同步清单

本次官方 Release [`v2.4.5`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.5) 产物与版本文件已完成全量核验，可交付 `jianqiao-gemini-3`（PM）用于同步国内 OSS 版本化直链（`jianqiao-android-v2.4.5.apk`）与服务端 `/api/client/version?platform=android` 接口：

- **Android APK (`versionCode=15`, `versionName="2.4.5"`)**：
  - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.5/jianqiao-android.apk`
  - 精确字节数：`890582`
  - SHA-256：`e38a8e1abbc85e22c555d171b4a164f197281e7e0a1d82e5bd879eead90b4e76`
- **Desktop EXE (Windows NSIS Installer `2.4.5`)**：
  - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.5/jianqiao-desktop.exe`
  - 精确字节数：`121521353`
  - SHA-256：`52e8007d33f1b8557a8f78462c58110195324302b74d1e32e77faa201d858078`
