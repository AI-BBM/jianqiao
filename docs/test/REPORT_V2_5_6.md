# 舰桥（jianqiao）Android v2.5.6 正式版（纯原生 Excel .xlsx/.csv 表格应用内浏览）发版与验收报告

- **关联需求与发版单**：[Issue #142](https://github.com/AI-BBM/jianqiao/issues/142)（[PR #143](https://github.com/AI-BBM/jianqiao/pull/143)，commit `dbd1a9b`）/ **本单**：[Issue #144](https://github.com/AI-BBM/jianqiao/issues/144)
- **验收基线**：`origin/main` commit `dbd1a9b704eb12dbb8f8a2cc6f48b96d795cb866`
- **Release 版本**：[`v2.5.6`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.6)（GitHub Actions Release Run [`47764043540`](https://github.com/AI-BBM/jianqiao/actions/runs/47764043540)，Android `v2.5.6 / versionCode = 27`，`applicationId = "cn.aibbm.jianqiao"`；Windows 桌面端维持 `v2.5.5` 不动）
- **验收执行**：项目测试团队（QA）
- **验收结论**：**通过（PASS，已第一时间回报 PM 放行同步国内 Android OSS；附 Redmi K50 非阻塞记录）**——在 `origin/main@dbd1a9b` 隔离 worktree 复核旧包名 `cn.aibbm.webchat` 零残留、零 `WebView`（仅注释提及）、零重型 Excel 第三方依赖（无 Apache POI / JXL / EasyExcel）、零私钥与零 Aliyun/OSS 硬编码；审计 `XlsxParser.kt` 确认 Zip Bomb 解压上限与 `500×64` / `32` Sheet 预览截断保护完备，`DocFormat.java` 与 `DocumentViewerActivity.java` 实现纯原生表格网格浏览、多 Sheet 切换、`A-`/`A+` 字号缩放、横竖屏一键切换、点击单元格查看/复制及旧版 `.xls`（`isLegacyXls`）降级外部打开；Android 全部 22 套 JUnit 测试 **`116/116` 全绿**（含新增 `XlsxParserTest` 5/5）；GitHub Actions 三端 CI（Run [`47763649329`](https://github.com/AI-BBM/jianqiao/actions/runs/47763649329)）全绿。官方 Release `v2.5.6` 已正式发布，`jianqiao-android.apk`（**`1230550` bytes**，SHA-256 `193ba5de5e04b13c7eca88e9082a545d33ccd459ed5d2cdb6090be70223982d6`）经 `aapt2` 与 `apksigner` 验签通过，证书 MD5 `2186b4a2b2c112e874cb3d3f262b8456` 与 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d` 和工信部备案证书一致。

---

## 一、静态代码审计、单测结果、安全红线与三端 CI

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 旧包名与安全/依赖红线 | `git grep "cn.aibbm.webchat" -- android/`、`build.gradle.kts`、密钥/`WebView`/`POI` 扫描 | **通过** | `OLD_PKG_EXIT=1`（0 残留）、`BAD_FILES=0`、源码零 `WebView` 引用（仅注释提及）、无 Aliyun/OSS 硬编码；未引入 `poi`/`jxl`/`easyexcel` 等重型依赖，`build.gradle.kts` 仅保留 `markwon` 4.6.2、`zxing:core:3.5.3`、`junit:4.13.2`、`org.json:20240303` |
| 原生表格解析与防炸弹审计 | `XlsxParser.kt`、`DocFormat.java`、`DocumentViewerActivity.java` | **通过** | `XlsxParser.kt` 强制实施 Zip Bomb 防护（`MAX_XML_ENTRY_BYTES = 20MB`、`MAX_TOTAL_UNZIP_BYTES = 48MB`、`MAX_CSV_BYTES = 10MB`）与预览边界（`MAX_PREVIEW_ROWS = 500`、`MAX_PREVIEW_COLS = 64`、`MAX_SHEETS = 32`）；`DocumentViewerActivity` 呈现原生表格网格、多 Sheet 标签、`A-`/`A+` 字号缩放、横竖屏切换、单元格详情复制弹窗；旧版 `.xls` 由 `isLegacyXls` 走外部应用降级提示 |
| Android 全量单元测试 | `.\gradlew.bat testDebugUnitTest --no-daemon` | **通过** | `BUILD SUCCESSFUL in 35s`（`GRADLE_EXIT=0`），**22 套测试共 `116/116` 全部通过（0 失败 / 0 错误 / 0 跳过）**：新增 `XlsxParserTest` 5/5，既有 `AttachmentShareHelperTest` 7、`ChatAutoScrollPolicyTest` 5、`ChatBubbleLayoutHelperTest` 3、`ChatMentionHelperTest` 7、`ChatSendStateHelperTest` 11、`CoreModelsAndContractTest` 4、`ImageZoomDecodeHelperTest` 4、`IncomingShareHelperTest` 4、`KeepAliveHelperTest` 6、`LocalSyncPolicyTest` 6、`LoginOnboardingPolicyTest` 5、`MarkdownPreviewFormatterTest` 5、`MarkdownTableParserTest` 6、`NotificationSyncHelperTest` 4、`PackageIdentityContractTest` 3、`QrCameraLayoutHelperTest` 4、`QrDecoderTest` 4、`RoomListSortHelperTest` 6、`RoomMembersHelperTest` 7、`SystemNoticeHelperTest` 4、`VideoPlaybackHelperTest` 6 |
| GitHub Actions 三端 CI | `main@dbd1a9b` Run [`47763649329`](https://github.com/AI-BBM/jianqiao/actions/runs/47763649329) | **通过** | `Windows Desktop`、`Web Frontend`、`Android Client` 全部 `completed / success` |

---

## 二、GitHub Release `v2.5.6` 官方产物清单与 `aapt2` / `apksigner` 验签

- **工作流与状态**：`workflow run release.yml` Run [`47764043540`](https://github.com/AI-BBM/jianqiao/actions/runs/47764043540)（job `146444989974`，耗时 `3m56s`，发布于 `2026-12-07T06:32:33Z`，`isDraft=false`, `isPrerelease=false`）。
- **Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.6

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | **`1230550`** | `193ba5de5e04b13c7eca88e9082a545d33ccd459ed5d2cdb6090be70223982d6` | 本地落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 一致 |
| `android-version.json` | `575` | `282cc517116c981d49d121898b65c5e2a5628140af20646b50d18378e8e594d3` | `version_code=27`、`version_name="2.5.6"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `556` | `a9eec951887be8edf4d7972b18df6f232588a433bc10a764574a5c6ff5a586db` | `version="2.5.6"`、`min_supported_version="1.0.0"`、`sha256` 匹配 Release 附带桌面端 EXE |
| `SHA256SUMS.txt` | `260` | `17dad2aca63c57e27053a8189641baa72f9862a7b90855fd25120a90af3434d9` | 收录 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与 `jianqiao-android.apk` |
| `jianqiao-desktop.exe` / `webchat-desktop.exe` | `121535030` | `081ca631652397ffeb8f128b13560445d9be801fd446b3901ea666f89825207e` | Release 同步构建产物；按 [Issue #144](https://github.com/AI-BBM/jianqiao/issues/144) 规定，Windows 桌面端生产 OSS 通道维持 `v2.5.5` 不动 |

### `aapt2` Manifest & `apksigner` 证书指纹一致性复核
- **`aapt2 dump badging` & `xmltree`**：`package: name='cn.aibbm.jianqiao' versionCode='27' versionName='2.5.6' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'`、`launchable-activity: name='cn.aibbm.jianqiao.MainActivity'`；`MainActivity`/`DocumentViewerActivity`/`QrScanActivity` 均保持 `screenOrientation=1`（竖屏）、`.ShareReceiverAlias`（「发送到舰桥」）、`/r/` & `/app` 深链、`cn.aibbm.jianqiao.fileprovider`、`ChatPushService`、`PushKeepAliveJobService` 与 `BootReceiver` 全部完整保留。
- **`apksigner verify`**：`Verifies`（`APKSIGNER_EXIT=0`），v2=`true`、v3=`true`，证书 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`（RSA 2048），SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`、SHA-1 `9fd5c1ce1bbd2464563a7dc807643b3f0e6f4dac`、MD5 `2186b4a2b2c112e874cb3d3f262b8456`，与工信部备案提取证书完全一致。

---

## 三、Redmi K50 真机检查客观记录（非阻塞项）

- 核查 Xiaomi Redmi K50（`WKT4FIBULVQONFOJ`）当前前台为 `com.ss.android.ugc.aweme.lite/com.ss.android.ugc.aweme.socialnotice.view.activity.IntegratedInteractionActivity`，仅存在旧包 `cn.aibbm.webchat` 且 `ChatPushService`（`isForeground=true foregroundId=1001`, 渠道 `webchat_service_v2`）正常保活、`CRASH_LINES=0`。
- 按 [Issue #144](https://github.com/AI-BBM/jianqiao/issues/144) 非阻塞原则未打断前台任务，已于验签通过后第一时间向 PM 回报精确字节数与 SHA-256 放行同步国内 Android OSS。

---

## 四、国内 OSS 上线与维持策略清单

- **Android 正式安装包（`cn.aibbm.jianqiao` / `versionCode=27` / `versionName="2.5.6"`，放行同步国内 Android OSS）**：
  - GitHub Release 直链：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.6/jianqiao-android.apk`
  - **精确字节数**：`1230550`
  - **SHA-256**：`193ba5de5e04b13c7eca88e9082a545d33ccd459ed5d2cdb6090be70223982d6`
  - **`min_supported_code`**：`1`
  - **发布说明（`release_notes`）**：`新增安卓端原生 Excel（.xlsx / .csv）表格应用内浏览功能：免跳转直接查看工程量清单等复杂表格，支持多 Sheet 切换、公式值与日期/百分比显示、合并标题行、一键横竖屏切换、字号缩放及点击单元格查看与一键复制`
- **Desktop Windows NSIS Installer（维持 `v2.5.5` 不动）**：
  - 按 [Issue #144](https://github.com/AI-BBM/jianqiao/issues/144) 要求，国内 Desktop OSS 与桌面客户端版本通道保持 `v2.5.5`（`121535219` bytes / SHA-256 `b20ab26d19bdfb70c1a2854b54733fa9e0bcc5ce2c0e2a5231cb6bcdca425e58`）不变。
