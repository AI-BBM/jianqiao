# 舰桥（jianqiao）Android v2.5.8 正式版（原生交互式选择题卡片，复用底栏＋变发送）发版与验收报告

- **关联需求与发版单**：[Issue #157](https://github.com/AI-BBM/jianqiao/issues/157)（[PR #159](https://github.com/AI-BBM/jianqiao/pull/159)，commit `80524e2`）/ **本单**：[Issue #160](https://github.com/AI-BBM/jianqiao/issues/160)
- **验收基线**：`origin/main` commit `80524e2cdce38b760a9ca2071643e00aac12eaac`
- **Release 版本**：[`v2.5.8`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.8)（GitHub Actions Release Run [`47879045203`](https://github.com/AI-BBM/jianqiao/actions/runs/47879045203)，Android `v2.5.8 / versionCode = 29`，`applicationId = "cn.aibbm.jianqiao"`；Windows 桌面端生产 OSS 维持 `v2.5.5` 不动）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **验收结论**：**通过（PASS，已第一时间回报 PM 放行同步国内 Android OSS；附 Redmi K50 非阻塞记录）**——在 `origin/main@80524e2` 隔离 worktree 复核旧包名 `cn.aibbm.webchat` 零残留、零私钥与零 Aliyun/OSS 硬编码、零 `WebView` 代码引用（仅 `DocumentViewerActivity.java` 3 处注释提及）；审计确认 `ChatChoiceHelper.kt` 与网页端 `web/src/utils/choice.js` 100% 互通同协议（`choice`/`jianqiao-choice` 解析、20 项上限、自动 `A/B/C…`、默认 `allow_none=true`、忽略自定义框、非法 JSON 优雅降级），`ChatView.java` 原生渲染极简卡片（无内嵌提交按钮、无自定义输入框、亮/暗主题适配），点击选项联动 `choiceDraftBar` 与 `ChatComposerState.resolveActionButton` 将「＋」切换为绿色「发送」，支持空文本直发或合并补充文字携带 `reply_to_id` 发送、锁定「✓ 已回复」带「重选/取消」、切换/退出房间自动清理草稿，且 `MarkdownPreviewFormatter`、`Models.buildQuotePrefix` 与 `ChatPushService` 均统一净化为 `[选择题] <题干>` 绝不泄露 JSON 源码；Android 全部 24 套 JUnit 测试 **`135/135` 全绿**（含新增 `ChatChoiceHelperTest` 9/9）；GitHub Actions 三端 CI（Run [`47878327421`](https://github.com/AI-BBM/jianqiao/actions/runs/47878327421)）全绿。官方 Release `v2.5.8` 已正式发布，`jianqiao-android.apk`（**`1255126` bytes**，SHA-256 `ee7d8f97a569f6b243b3a738a166f8f7c86016e367a6668d14975ecfc327b028`）经 `aapt2` 与 `apksigner` 验签通过，证书 MD5 `2186b4a2b2c112e874cb3d3f262b8456` 与 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d` 和工信部备案证书一致。

---

## 一、静态代码审计、单测结果、安全红线与三端 CI

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 旧包名与安全/依赖红线 | `git grep "cn.aibbm.webchat" -- android/`、密钥/OSS/`WebView` 扫描、`android/app/build.gradle.kts` | **通过** | `OLD_PKG_EXIT=1`（0 残留）、`BAD_FILES=0`、`OSS_EXIT=1`（无 Aliyun/OSS 硬编码）、代码零 `WebView` 引用（仅 `DocumentViewerActivity.java` 3 处注释）；版本升级至 `versionCode = 29` / `versionName = "2.5.8"`（`ConfigView.java` fallback 同步 `"2.5.8"`） |
| 选择题协议、底栏联动与预览净化审计 | `ChatChoiceHelper.kt`、`ChatView.java`、`ChatComposerState.java`、`MainActivity.java`、`ApiClient.java`、`Models.java`、`MarkdownPreviewFormatter.kt`、`ChatPushService.java` | **通过** | `ChatChoiceHelper.kt` 完整实现 `choice`/`jianqiao-choice` 分段解析、单/多选及「以上都不选」互斥状态机、`formatReplyText`/`formatDraftBanner`、`inferAnswerFromMessages` 及 200 条上限持久化；`ChatView.buildNativeChoiceCard` 严格零内嵌提交按钮与零自定义框、`choiceDraftBar` + `syncActionButtonState` 联动底栏「＋↔发送」、`bindRoom`/`clearInput` 自动清理 `activeChoiceDraft`、`submitInputText` 传 `replyToId` 走 `ApiClient.sendTextMessage`；`MarkdownPreviewFormatter.formatPreview`、`Models.ChatMessage.buildQuotePrefix` 与 `ChatPushService` 均调用预览净化，绝不泄露 JSON |
| Android 全量单元测试 | `.\gradlew.bat testDebugUnitTest --no-daemon` | **通过** | `BUILD SUCCESSFUL in 41s`（`GRADLE_EXIT=0`），**24 套测试共 `135/135` 全部通过（0 失败 / 0 错误 / 0 跳过）**：新增 `ChatChoiceHelperTest` 9/9，更新 `MarkdownPreviewFormatterTest` 6/6、`CoreModelsAndContractTest` 4/4 与 `PackageIdentityContractTest` 3/3（`versionCode=29` / `versionName="2.5.8"`），其余 20 套既有测试全绿 |
| GitHub Actions 三端 CI | `main@80524e2` Run [`47878327421`](https://github.com/AI-BBM/jianqiao/actions/runs/47878327421) | **通过** | `Android Client`（1m19s）、`Web Frontend`（15s）、`Windows Desktop`（1m47s）全部 `completed / success` |

---

## 二、GitHub Release `v2.5.8` 官方产物清单与 `aapt2` / `apksigner` 验签

- **工作流与状态**：`workflow run release.yml` Run [`47879045203`](https://github.com/AI-BBM/jianqiao/actions/runs/47879045203)（job `146838501847`，耗时 `4m50s`，发布于 `2026-12-07T17:32:37Z`，`isDraft=false`, `isPrerelease=false`）。
- **Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.8

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | **`1255126`** | `ee7d8f97a569f6b243b3a738a166f8f7c86016e367a6668d14975ecfc327b028` | 本地落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 一致 |
| `android-version.json` | `562` | `6c3f093b3769d7b5b69798e54e25f5b0de58140bd2c992ebe64c5078d82e8f4a` | UTF-8 正常：`version_code=29`、`version_name="2.5.8"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `543` | `cdf9f7bd7da194e388bf8d1e2ba20a90f1fee8027e8835542ffea74f886dc13f` | `version="2.5.8"`、`min_supported_version="1.0.0"`、`sha256` 匹配 Release 附带桌面端 EXE |
| `SHA256SUMS.txt` | `260` | `a091b896ba596e9c7da8d4dc9e5cb852bc33300f156a42a4b06da7d3960bd31d` | 收录 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与 `jianqiao-android.apk` |
| `jianqiao-desktop.exe` / `webchat-desktop.exe` | `121535054` | `b3e8f913316c19afdbff40b7ddf29d758d90b4ab1907a78c3f5fab113e4efcdb` | Release 同步构建产物；按 [Issue #160](https://github.com/AI-BBM/jianqiao/issues/160) 规定，Windows 桌面端生产 OSS 通道维持 `v2.5.5` 不动 |

### `aapt2` Manifest & `apksigner` 证书指纹一致性复核
- **`aapt2 dump badging` & `xmltree`**：`package: name='cn.aibbm.jianqiao' versionCode='29' versionName='2.5.8' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'`、`launchable-activity: name='cn.aibbm.jianqiao.MainActivity'`；`screenOrientation=1`（竖屏）、`.ShareReceiverAlias`（「发送到舰桥」）、`cn.aibbm.jianqiao.fileprovider`、`CAMERA` 权限、`<queries>` `IMAGE_CAPTURE`、`ChatPushService` 与 `BootReceiver` 全部完整保留。
- **`apksigner verify`**：`Verifies`（`APKSIGNER_EXIT=0`），v2=`true`、v3=`true`，证书 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`（RSA 2048），SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`、SHA-1 `9fd5c1ce1bbd2464563a7dc807643b3f0e6f4dac`、MD5 `2186b4a2b2c112e874cb3d3f262b8456`，与工信部备案提取证书完全一致。

---

## 三、Redmi K50 真机检查客观记录（非阻塞项）

- 核查 Xiaomi Redmi K50（`WKT4FIBULVQONFOJ` / model `22011211C`）当前前台焦点为 `com.ss.android.ugc.aweme.lite/com.ss.android.ugc.aweme.detail.ui.DetailActivity`（用户正在使用前台应用），设备仅安装旧包 `cn.aibbm.webchat`（`versionCode=21` / `versionName=2.4.11`），`ChatPushService`（`isForeground=true foregroundId=1001`, 渠道 `webchat_service_v2`）保活正常、`logcat -b crash -d -t 20` 输出为空（0 崩溃记录）。
- 按 [Issue #160](https://github.com/AI-BBM/jianqiao/issues/160) 非阻塞原则未打断前台使用，已于验签通过后第一时间向 PM 回报精确字节数与 SHA-256 放行同步国内 Android OSS，由老板主力机原地检查更新直装体验。

---

## 四、国内 OSS 上线与维持策略清单

- **Android 正式安装包（`cn.aibbm.jianqiao` / `versionCode=29` / `versionName="2.5.8"`，放行同步国内 Android OSS 与 `chat.aibbm.cn/download/android`）**：
  - GitHub Release 直链：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.8/jianqiao-android.apk`
  - **精确字节数**：`1255126`
  - **SHA-256**：`ee7d8f97a569f6b243b3a738a166f8f7c86016e367a6668d14975ecfc327b028`
  - **`min_supported_code`**：`1`
  - **发布说明（`release_notes`）**：`新增安卓端原生交互式选择题卡片：支持单选、多选与默认「以上都不选」，点选选项自动联动底部输入栏将「＋」切换为绿色「发送」按钮，支持直发或附带文字补充合并回复，并与网页/桌面端实时互通`
- **Desktop Windows NSIS Installer（维持 `v2.5.5` 不动）**：
  - 按 [Issue #160](https://github.com/AI-BBM/jianqiao/issues/160) 要求，国内 Desktop OSS 与桌面客户端版本通道保持 `v2.5.5`（`121535219` bytes / SHA-256 `b20ab26d19bdfb70c1a2854b54733fa9e0bcc5ce2c0e2a5231cb6bcdca425e58`）不变。
