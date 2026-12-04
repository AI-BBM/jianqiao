# 舰桥（Jianqiao）v2.3.1 回归测试、产物验签与发版验收报告

- **关联 Issue**：[Issue #43](https://github.com/AI-BBM/jianqiao/issues/43)（覆盖 [Issue #41](https://github.com/AI-BBM/jianqiao/issues/41) / [PR #42](https://github.com/AI-BBM/jianqiao/pull/42)）
- **发布基线提交**：`6c4ac9a8bb62c27264cb7fac467557c694d6f7a0`（`main`）
- **测试用例库**：[`docs/test/TEST_CASES.md`](./TEST_CASES.md)（共 44 条可追溯用例，含本次新增 `TC-CHAT-11` 及更新 `TC-ROOM-05`）
- **正式 Release 页面**：[https://github.com/AI-BBM/jianqiao/releases/tag/v2.3.1](https://github.com/AI-BBM/jianqiao/releases/tag/v2.3.1)
- **执行日期**：2026-12-04
- **验收结论**：**全面通过（含双端自动化回归、官方签名 Release `v2.3.1` 全量 6 项产物本地验签、以及已登录 USB 真机原地覆盖升级与自动滚底/贴底/防抢滚实测）**

---

## 一、#41 核心改动代码级审计（`v2.3.1` / `versionCode=10`）

1. **纯 Kotlin 自动滚动策略（`ChatAutoScrollPolicy.kt`）**：
   - `isNearBottom(...)`：不再仅判断 `lastVisiblePosition == totalItemCount - 1`，而是精确比对最后一个子视图像素底边 `lastChildBottomPx <= listHeightPx - listPaddingBottomPx + tolerancePx`（实测 `ChatView.java` 中容差 `28dp`），确保超长 Markwon 气泡顶部可见而底部尚在视口外时不误判为已在底部。
   - `shouldAutoScrollOnIncoming(wasAtBottom, isFromSelfSend)` & `resolveEffectiveAtBottom(...)`：己方发送（文本/附件，包含 SSE 更新竞态分支）始终强制滚底；收到他人消息仅当处于底部/近底时追底，且支持连续高速消息脉冲期间依据 `autoScrollInFlight` 保持贴底状态不误失焦。
   - `shouldSyncPinnedOnScroll(...)` & `shouldAutoScrollOnViewportChange(...)`：在 Android `layoutChildren()` -> `onScroll()` 先于 `OnLayoutChangeListener` 触发的场景中阻止视口缩放期误改 `pinnedToBottom`，使软键盘弹出或 `+` 面板展开时稳定触发重贴真实底部；`shouldAutoScrollOnLayoutGrow` 确保异步图片解码撑高后保持贴底。
   - `computeRemainingBottomDeltaPx` & `computeScrollStepPx`：绕过 AOSP `AbsListView.trackMotionScroll` 单步不超过视口高度的截断限制，分步收敛至真实像素底部。
2. **`ChatView.java` & `MainActivity.java` 接线审计**：
   - `ChatView.setMessages(..., scrollToBottom)`、`appendOrUpdateMessage(msg, forceScrollToBottom)`、`scheduleScrollToTrueBottom()` / `scrollLastChildToExactBottom()`、`loadThumbnailAsync` 回调及 `prependMessages`（重置 `pinnedToBottom = false` 并恢复原读位置）完整衔接。
   - `MainActivity.sendText` / `uploadAttachmentUri` 均传 `forceScrollToBottom = true`，`onMessageEvent` 传入 `false`。
3. **单行摘要行内标题与截断星号清理（`MarkdownPreviewFormatter.kt`）**：
   - 新增 `INLINE_HEADING_REGEX`（`(?<=[\s：:，,。；;！!？?])#{1,6}\s+`）、`UNCLOSED_DOUBLE_ASTERISK_REGEX`（`\*{2,}`）与 `TRAILING_ORPHAN_ASTERISK_REGEX`（`\*+(?=\s*(?:\.{3}|…)?\s*$)`），洁净清洗服务端折行压缩产生的行内 `### ` 与截断孤立 `*`，同时保留 `#41`、`C#`、`2 * 3 = 6` 与 `snake_case`。
4. **版本号核查**：`android/app/build.gradle.kts` 已确认 `applicationId = "cn.aibbm.webchat"`、`versionCode = 10`、`versionName = "2.3.1"`。

---

## 二、全量自动化回归与静态安全核查（基线 `6c4ac9a`）

| 检查项目 | 执行方式 / 覆盖范围 | 实测结果 |
| :--- | :--- | :--- |
| GitHub Actions `main` CI | Workflow `CI`（Run ID `47376371145`，SHA `6c4ac9a8bb62c27264cb7fac467557c694d6f7a0`） | `completed / success`（Android Gradle Kotlin & Windows Desktop Go 双 Job 全绿） |
| 密钥文件跟踪检查 | `git ls-files "*.jks" "*.keystore" "*.pfx" "*.p12" "*.pem" "*.key"` | `KEY_FILES=0`（PASS） |
| 零 `WebView` 架构检查 | 扫描 `android/app/src/main` 全量 `*.java`、`*.kt` | `WEBVIEW_HITS=0`（PASS） |
| 阿里云短信密钥红线 | 扫描 `android/app/src/main`（`*.java,*.kt`）与 `desktop/*.go` | `ALIYUN_HITS=0`（PASS） |
| Windows 桌面端静态检查与单测 | `desktop/` 执行 `go vet ./...` 与 `go test -v -count=1 ./...` | `go vet` 退出码 `0`；**19/19 PASS**（`0.052s`） |
| Android Gradle 单测与构建 | `android/` 执行 `.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` | `BUILD SUCCESSFUL in 25s`；Kotlin JUnit **14/14 PASS**（`ChatAutoScrollPolicyTest` 5/5 + `CoreModelsAndContractTest` 4/4 + `MarkdownPreviewFormatterTest` 5/5） |

---

## 三、GitHub Release `v2.3.1` 发布与全量 6 项产物本地验签核验

- **触发与状态**：通过 `workflow_dispatch` 触发 `.github/workflows/release.yml`（Run ID [`47376920419`](https://github.com/AI-BBM/jianqiao/actions/runs/47376920419)，基于 `main` `6c4ac9a8bb62c27264cb7fac467557c694d6f7a0`），耗时 `2m33s`，状态 `completed / success`；Release 页面已同步更新中文发版说明。
- **全量 6 个产物已下载至本地逐一核验字节大小、SHA-256、签名证书与版本清单**：

| 产物文件名 | 实测字节大小 | 实测文件 SHA-256 | 下载链接与专项核验 |
| :--- | :--- | :--- | :--- |
| `jianqiao-android.apk` | `853718 bytes` | `6ecfdedded72f393f77c6d85acf415525f9547fb12b7a125fbc66e852c653b2b` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.3.1/jianqiao-android.apk)；`apksigner` **v2 & v3 PASS**（Signer #1 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`，证书 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`）；`aapt2` 确认 `cn.aibbm.webchat`、`versionCode='10'`、`versionName='2.3.1'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`launchable-activity: name='cn.aibbm.webchat.MainActivity'`、`AttachmentContentProvider` authority=`cn.aibbm.webchat.fileprovider` |
| `android-version.json` | `568 bytes` | `20685a44b4644934603a49972c792fcdf3d7b5b72c90830ff5c79ad04b2defcd` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.3.1/android-version.json)；`"version_code": 10`、`"version_name": "2.3.1"`、`"min_supported_code": 1`、`sha256` 与 APK 实测一致 |
| `jianqiao-desktop.exe` | `7261696 bytes` | `482fe58af79d339267db367c1d29f395f33b4c7eb1fc40cefec3a2a32845d60e` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.3.1/jianqiao-desktop.exe)；PE VersionInfo `ProductName=舰桥 (Jianqiao Desktop)`、`FileDescription=Jianqiao Desktop Client`、`FileVersion=2.3.1`、`ProductVersion=2.3.1`、`CompanyName=AI-BBM`、`OriginalFilename=jianqiao-desktop.exe`；CLI `--version` 输出 `2.3.1`（功能与 `v2.3.0` 一致） |
| `webchat-desktop.exe` | `7261696 bytes` | `482fe58af79d339267db367c1d29f395f33b4c7eb1fc40cefec3a2a32845d60e` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.3.1/webchat-desktop.exe)；与 `jianqiao-desktop.exe` 哈希完全一致 |
| `desktop-version.json` | `549 bytes` | `129662e6f2ffed89ef5b8f1cd9e4412d2329fb8d779d490f2f695158adf0235c` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.3.1/desktop-version.json)；`"version": "2.3.1"`、`"min_supported_version": "1.0.0"`、`sha256` 与 EXE 实测一致 |
| `SHA256SUMS.txt` | `260 bytes` | `129b5c8d03fa1345fa32278e3cc13990f41fa7d38049feaaed9379b473e91bb1` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.3.1/SHA256SUMS.txt)；3 行二进制 SHA-256 与上表实测完全一致 |

---

## 四、USB 真机非破坏性原地升级与自动滚底实测（WKT4FIBULVQONFOJ）

- **测试设备与升级过程**：`WKT4FIBULVQONFOJ`（Xiaomi Redmi K50 / `22011211C` / Android 14）。升级前包状态为 `v2.3.0`（`versionCode=9`，`lastUpdateTime=2026-12-04 23:31:43`）；执行原地覆盖安装 `adb -s WKT4FIBULVQONFOJ install -r jianqiao-android.apk` 返回 **`Success`**，包状态平滑升至 `v2.3.1`（`versionCode=10`，`lastUpdateTime=2026-12-05 00:36:21`），`firstInstallTime=2026-12-04 21:10:07` 不变，管理员账号 `客服 · 小旭` 登录态完整保留。
- **操作红线遵守**：全程严守绝不点击「退出登录」、绝不清数据（`pm clear`）、绝不卸载原包、绝不向任何业务群发消息；仅进入「舰桥」房间执行非破坏性滚动与面板/软键盘展开收起检查。

| 验收模块 / 用例 | 实机操作与验证焦点 | 实测结果与视觉审查结论 |
| :--- | :--- | :--- |
| 会话列表行内 `### ` 与截断清理（`TC-ROOM-05`） | 核查首页 41 个会话行及实时 SSE 更新 | **PASS**：原 `外贸 AI 海外事业部联营项目库` 行内 `### 1.` 已洁净清洗为 `向小旭汇报本次三项执行结果： 1. 特仕达（...`；`浙工大`（`暂无消息`）继续隐藏时间戳；实测期间 `CAD 制图` 实时收到新消息并刷新为 `00:39` |
| 聊天初始进入超屏长消息直达真实底部（`TC-CHAT-11`） | 点击进入「舰桥」，检查末条超出一屏高的 `00:33` Markwon 长消息落点 | **PASS**：与 `v2.3.0` 仅停在长消息顶部截然不同，`v2.3.1` 进房即精准收敛在 `ListView [0,210][1080,2210]` 真实像素底部，末段正文与下方 `引用回复`（`[37,2136][183,2194]`）完整露在输入栏上方 |
| 贴底态展开 `+` 面板与弹出软键盘保底（`TC-CHAT-11`） | 贴底态先点 `+` 展开（`ListView` 缩至 `[0,210][1080,1841]`），再点输入栏拉起系统软键盘（`ListView` 缩至 `[0,210][1080,1263]`） | **PASS**：两步视口缩小过程中列表均自动重贴真实底部，`引用回复` 分别紧贴 `[37,1767][183,1825]` 与 `[37,1189][183,1247]` 位于输入栏正上方，末条内容零遮挡 |
| 上翻浏览历史不抢滚回底部（`TC-CHAT-11`） | 收起键盘后上滑两屏至 `12-05 00:32` 历史消息静置观察 2 秒 | **PASS**：页面稳定停留在上翻历史阅读位置，不被拉回底部 |
| 「配置」页版本核验与零崩溃（`TC-CFG-01`, `TC-REG-01`） | 切入「配置」检查版本与点击「检查版本更新」，并查 `adb logcat -d -b crash` | **PASS**：`客服 · 小旭` 登录态、`97.7 KB` 缓存、`v2.3.1`（`当前版本 2.3.1`）及 Toast「舰桥当前已是最新版本 (v2.3.1)」展示正常；`adb logcat -d -b crash` 与 `FATAL` 过滤全程 **`FATAL_HITS=0`** |

### 现网 `/api/client/version` 探测状态
- 截至本报告归档时，`https://chat.aibbm.cn/api/client/version?platform=android` 与 `platform=desktop` 当前指向 `2.3.0`（Android `version_code: 9` / Desktop `version: "2.3.0"`）；待 PM 协调运维将 GitHub Release `v2.3.1` 双端产物同步至 OSS 并刷新版本接口后，端内检查更新即可即时升级至 `v2.3.1`（Android `version_code: 10` / SHA-256 `6ecfdedded72f393f77c6d85acf415525f9547fb12b7a125fbc66e852c653b2b`）。
