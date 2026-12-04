# 舰桥（Jianqiao）v2.4.1 双端回归测试、产物验签与实机验收报告

- **关联 Issue**：[Issue #55](https://github.com/AI-BBM/jianqiao/issues/55)（覆盖 [Issue #48](https://github.com/AI-BBM/jianqiao/issues/48) / [PR #50](https://github.com/AI-BBM/jianqiao/pull/50)、[Issue #49](https://github.com/AI-BBM/jianqiao/issues/49) / [PR #53](https://github.com/AI-BBM/jianqiao/pull/53)、[Issue #52](https://github.com/AI-BBM/jianqiao/issues/52) / [PR #54](https://github.com/AI-BBM/jianqiao/pull/54)）
- **发布基线提交**：`68bc88221c228ca9bbde03457c59879e0dcc5ee9`（`main`）
- **测试用例库**：[`docs/test/TEST_CASES.md`](./TEST_CASES.md)（共 56 条可追溯用例，含本次新增 `TC-CHAT-12~14`、`TC-DESK-18~19` 及更新 `TC-DESK-17`、`TC-REG-01`）
- **正式 Release 页面**：[https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.1](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.1)（`Latest`）
- **执行日期**：2026-12-04
- **验收结论**：**全面通过（双端自动化回归全绿、官方 Release `v2.4.1` 6 项产物本地验签一致、Windows 宿主机默认 `%TEMP%` NSIS 实机安装/零崩溃/430×590 紧凑登录窗/双开 143ms 秒退与静默卸载全绿、USB 真机 `WKT4FIBULVQONFOJ` 无损原地升级 `v2.4.1` 双侧头像/`@` 选人/3 行折叠系统通知与零崩溃实测全绿）**

---

## 一、`v2.4.1` 双端核心改动代码级与安全审计（基线 `68bc882`）

1. **Windows Electron 桌面端（#49 / PR #53）**：
   - **NSIS 一键安装器与沙箱 ACL 授权（`desktop/package.json`、`desktop/build/installer.nsh`、`desktop/build.ps1`、`desktop/scripts/patch-pe-metadata.js`）**：放弃 `portable` 临时目录自解压壳，改为 `electron-builder` NSIS 单用户一键安装器（`oneClick: true`、`perMachine: false`、`deleteAppDataOnUninstall: false`）；`installer.nsh` 在 `!macro customInstall` 执行 `icacls "$INSTDIR" /grant *S-1-15-2-1:(OI)(CI)(RX) /T /C /Q`，并在 `build.ps1` 调用 `patch-pe-metadata.js` 及 `VIAddVersionKey` 补齐安装包与主程序 `OriginalFilename=jianqiao-desktop.exe`。
   - **微信 PC 风格紧凑登录窗与平滑扩窗（`desktop/src/window-mode.js`、`desktop/src/desktop-styles.js`、`desktop/src/main.js`）**：启动先保持 `show: false`，结合 URL 启发式与 DOM 安全探测（`.app-entry-card` vs `.chat-shell/...`）区分 `login`（`430×590` 居中紧凑窗）与 `main`（默认 `1180×780` / 恢复 `window-state.json`）；`shouldPersistWindowState` 确保进入或调整 `login` 窗口绝不覆盖 `window-state.json` 中的主窗尺寸；`shouldInjectDesktopLoginCss` 严格限定仅对同源 `https://chat.aibbm.cn` 注入隐藏 `#iosGuideCard`、`.ios-guide-card`、`#otherClientsRow` 与铺平边缘 CSS。
   - **安全隔离与自动更新（`main.js`、`preload.js`、`updater.js`）**：保持 `contextIsolation: true`、`nodeIntegration: false`、`sandbox: true`、`webSecurity: true`；`updater.js` 在 `256 MB` 上限与 SHA-256 校验通过后执行 `prepareInstallerFile` 与 `launchInstallerUpdate(..., { silent: true, relaunch: true })`（`/S --force-run`），并在下次启动 3 秒后调用 `cleanupOldInstallers` 清理安装包残留。
2. **Android 原生客户端（#48 / PR #50 & #52 / PR #54，`versionCode=11` / `versionName=2.4.1`）**：
   - **双侧头像与 `@` 提及（`ChatAvatarHelper.kt`、`ChatMentionHelper.kt`、`ChatView.java`、`MarkdownRenderer.kt`、`RoomListView.java`）**：区分 `AI`（翠绿 `0xFF059669`）、`OFFICIAL`（琥珀橙 `0xFFD97706`）、`MEMBER`（7 色确定性哈希）渲染气泡双侧头像；`findActiveMentionQuery` 支持 `@` / `＠` 并拦截邮箱/URL/空白/超 24 字符；`buildMentionCandidates` 按 `botName` -> `小旭` -> 倒序成员排序并排除 `system`；`MarkdownRenderer.applyMentionHighlightSpans` 绘制高对比度圆角胶囊并避开代码/链接 Span；`RoomListView` 对未读提及渲染 `[有人@我] `。
   - **居中 3 行可折叠系统通知（`SystemNoticeHelper.kt`、`Models.java`、`ChatView.java`、`MarkdownRenderer.kt`）**：`Models.ChatMessage.isSystemNotice()` 兼容 `sender_role == "system" || msg_type == "system"`，渲染居中无头像无引用灰色小字卡片；3 行内直出，超 3 行或末尾截断显示 `展开全文 ▾` / `收起 ▴`。

---

## 二、自动化回归与静态安全核查（基线 `68bc882`）

| 检查项目 | 执行方式 / 覆盖范围 | 实测结果 |
| :--- | :--- | :--- |
| GitHub Actions `main` CI | Workflow `CI`（Run ID [`47391649076`](https://github.com/AI-BBM/jianqiao/actions/runs/47391649076)，SHA `68bc88221c228ca9bbde03457c59879e0dcc5ee9`） | `completed / success`（`Windows Desktop` & `Android Client` 双 Job 全绿） |
| 密钥文件跟踪检查 | `git ls-files "*.jks" "*.keystore" "*.pfx" "*.p12" "*.pem" "*.key"` | `KEY_FILES=0`（PASS） |
| 零 `WebView` 架构检查 | 扫描 `android/app/src/main` 全量 `*.java`、`*.kt` | `WEBVIEW_HITS=0`（PASS） |
| 阿里云短信密钥红线 | 扫描 `android/app/src/main` 与 `desktop/src` | `ALIYUN_HITS=0`（PASS） |
| Windows 桌面端单测 | `cd desktop && npm ci && npm test`（Node `v22.23.2`） | **17/17 PASS**（`219.2214 ms`） |
| Android Gradle 单测与构建 | `cd android && .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` | `BUILD SUCCESSFUL in 32s`（41 tasks）；**25/25 PASS**（`ChatAutoScrollPolicyTest` 5/5、`ChatMentionHelperTest` 7/7、`CoreModelsAndContractTest` 4/4、`MarkdownPreviewFormatterTest` 5/5、`SystemNoticeHelperTest` 4/4） |

---

## 三、GitHub Release `v2.4.1` 发布与全量 6 项产物本地验签

- **触发与状态**：通过 `workflow_dispatch` 触发 `.github/workflows/release.yml`（Run ID [`47392221951`](https://github.com/AI-BBM/jianqiao/actions/runs/47392221951)，基线 `68bc88221c228ca9bbde03457c59879e0dcc5ee9`），耗时 `3m35s`，状态 `completed / success`，已设为 `Latest` 并更新完整中文 Release Notes。

| 产物文件名 | 实测字节大小 | 实测文件 SHA-256 | 下载链接与专项核验 |
| :--- | :--- | :--- | :--- |
| `jianqiao-desktop.exe` | `121521329 bytes` | `efa18a18f04df1425a0748b2adf5415398ce99c6323f599ad41e33c777c08170` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.1/jianqiao-desktop.exe)；PE VersionInfo：`ProductName=舰桥 (Jianqiao Desktop)`、`FileDescription=Jianqiao Desktop Client`、`FileVersion=2.4.1`、`ProductVersion=2.4.1`、`CompanyName=AI-BBM`、`LegalCopyright=Copyright (c) 2026 AI-BBM Contributors`、`LegalTrademarks=AI-BBM`、`OriginalFilename=jianqiao-desktop.exe` |
| `webchat-desktop.exe` | `121521329 bytes` | `efa18a18f04df1425a0748b2adf5415398ce99c6323f599ad41e33c777c08170` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.1/webchat-desktop.exe)；与 `jianqiao-desktop.exe` 哈希完全一致 |
| `desktop-version.json` | `647 bytes` | `4e9dcb7ce1c8cf8848b50aef67a2dc456f883a3644a5887adaeedeffd911746e` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.1/desktop-version.json)；`"version": "2.4.1"`、`"min_supported_version": "1.0.0"`、`sha256` 与 EXE 一致 |
| `jianqiao-android.apk` | `874198 bytes` | `600d72961f2d7e85313fb474b4688c6c064573869025526e32468387a062b8a3` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.1/jianqiao-android.apk)；`apksigner` **v2 & v3 PASS**（Signer #1 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`，证书 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`）；`aapt2` 确认 `cn.aibbm.webchat`、`versionCode='11'`、`versionName='2.4.1'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`AttachmentContentProvider` authority=`cn.aibbm.webchat.fileprovider` |
| `android-version.json` | `666 bytes` | `269bb675a1bd37cefb440c97dca40b5962a80e403ef12170ebc18eeed715f537` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.1/android-version.json)；`"version_code": 11`、`"version_name": "2.4.1"`、`"min_supported_code": 1`、`sha256` 与 APK 一致 |
| `SHA256SUMS.txt` | `260 bytes` | `cf93c15efd5bd356ca5c99eee794a9d70894402242305df399b8328c83bc3c17` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.1/SHA256SUMS.txt)；3 行二进制 SHA-256 与上表实测完全一致 |

---

## 四、Windows 宿主机默认 `%TEMP%` NSIS 实机复测（`TC-DESK-17~19`）

在保留宿主机真实默认 `%TEMP%` 与 `%LOCALAPPDATA%`（含 8 组 `S-1-15-2-...` Windows AppContainer 包 SID 继承，**严禁任何 `TEMP` 绕过**）条件下直接测试官方下载版 `jianqiao-desktop.exe`：

| 验证项目 | 实测命令 / 操作 | 实测结果 |
| :--- | :--- | :--- |
| NSIS 一键静默安装（`TC-DESK-18`） | `jianqiao-desktop.exe /S` | **PASS**：返回 `ExitCode=0`，自动安装至 `C:\Users\hxx\AppData\Local\Programs\jianqiao-desktop` |
| 沙箱 ACL 与 PE 元信息（`TC-DESK-18`） | `icacls $instDir` & 检查安装主程序 `VersionInfo` | **PASS**：存在 `APPLICATION PACKAGE AUTHORITY\ALL APPLICATION PACKAGES:(OI)(CI)(RX)`；安装后主程序 `ProductName=舰桥 (Jianqiao Desktop)`、`FileVersion=2.4.1`、`ProductVersion=2.4.1`、`OriginalFilename=jianqiao-desktop.exe` |
| 默认 `%TEMP%` 冷启动与 `--version`（`TC-DESK-17/18`） | 执行 `--version` 并直接启动安装主程序 | **PASS**：`--version` 返回 `ExitCode=0` 输出 `2.4.1`；主进程、`gpu-process`、`network.mojom.NetworkService`、沙箱 `renderer` 4 个进程稳定运行，Windows `Application` 事件日志 **`CrashEventsDuringTest=0`**（`v2.4.0` `0x80000003` 彻底根治） |
| 紧凑登录窗与主窗几何保护（`TC-DESK-19`） | Win32 `EnumWindows` + `GetWindowRect` 测量并核对 `window-state.json` | **PASS**：未登录主窗口 `Class=[Chrome_WidgetWin_1] Title=[舰桥]` 居中显示，尺寸 **`430×590`**（`Rect=(1065,225)`）且托盘 `Electron_NotifyIconHostWindow` 就绪；`%APPDATA%\jianqiao-desktop\window-state.json` 原有 `1180×780` 完整保留未被覆盖 |
| 二次启动单实例秒退（`TC-DESK-18`） | 首实例运行期间再次启动 `jianqiao-desktop.exe` | **PASS**：**`ExitCode=0`，耗时 `143 ms`**（无外壳锁挂起） |
| 静默卸载与宿主清理（`TC-DESK-18`） | 停止测试进程后执行 `Uninstall jianqiao-desktop.exe /S` | **PASS**：`Uninstaller ExitCode=0`，`InstDirExistsAfterUninstall=False`，桌面与开始菜单快捷方式均清除（`False` / `False`） |

---

## 五、USB 真机非破坏性原地升级与实机验收（`WKT4FIBULVQONFOJ`）

- **测试设备与无损升级过程**：`WKT4FIBULVQONFOJ`（Xiaomi Redmi K50 / `22011211C` / Android 14）。升级前包版本 `v2.3.1`（`versionCode=10`）；执行 `adb -s WKT4FIBULVQONFOJ install -r jianqiao-android.apk` 返回 **`Success`**，平滑升级至 `v2.4.1`（`versionCode=11`，`lastUpdateTime=2026-12-05 02:03:09`），`firstInstallTime=2026-12-04 21:10:07` 不变，管理员账号 `客服 · 小旭` 登录态完整保留。
- **操作红线遵守**：全程严守不退出登录、不清数据、不卸载原包、不向任何其他业务群发消息；`舰桥` 房间内 `@` 选人测试在验证补全后立即清空输入框未发送。

| 验收模块 / 用例 | 实机操作与观察焦点 | 实测结果与视觉审查结论 |
| :--- | :--- | :--- |
| 首页列表与「配置」页版本（`TC-CFG-01`, `TC-REG-01`） | 检查列表 `全部(41)/常用(8)/不常用(33)`、系统通知摘要及「配置」页 | **PASS**：列表实时展示 `系统通知: 🆕 @hhhuaang 新建了 [#56](...`；「配置」页清晰展示 `客服 · 小旭`、`官方管理员`、`当前版本 2.4.1` / `v2.4.1` |
| 聊天气泡双侧头像与 `@` 胶囊（`TC-CHAT-12`, `TC-CHAT-13`） | 浏览「舰桥」对话流双方气泡头像与 `@` 高亮渲染 | **PASS**：左侧翠绿 `AI` 圆角头像与右侧琥珀橙 `小旭` 圆角头像整齐对齐；气泡内 `@hhhuaang` 渲染为高对比度圆角蓝色胶囊，与普通 `#47`/`PR #51` 蓝链视觉区分清晰 |
| 输入 `@` 成员浮层与选人补全（`TC-CHAT-13`） | 在「舰桥」输入框键入 `@`，点击候选 `小旭` 后清空（不发送） | **PASS**：弹出「选择要 @ 的成员」浮层，依次显示 `项目助手 [AI]` 与 `小旭 [官方]`（排除 `系统通知`）；点选 `小旭` 后输入框准确补全为 `@小旭 ` 并自动收起浮层 |
| 居中 3 行可折叠系统通知（`TC-CHAT-14`） | 实测「舰桥」新收到的 `sender_role="system"` 通知（`#56` / `PR #57`） | **PASS**：居中灰色浅底胶囊（`[100,1968][980,2124]`，无头像、无引用回复），超过 3 行默认折叠展示 `展开全文 ▾`；点击后完整展开第 4 行并变为 `收起 ▴`，再点即平滑收起 |
| 系统稳定性与零崩溃（`TC-REG-01`） | 全程操作后检查 `adb logcat -d -b crash` 及 `FATAL` 过滤 | **PASS**：`CrashBufferLines=0`、`FatalHits=0` |

### 非阻塞微调建议（供后续参考）
- `agent-teams 企微群` 列表预览中若服务端将含 Markdown 链接的系统通知截断在 `(` 内（如 `[#IL0I5E](https://gitee.com/yaoj`），`MarkdownPreviewFormatter` 会保留未闭合原始括号文本，后续可按需对截断 URL 片段做末尾收口剥离优化。

---

## 六、现网 `/api/client/version` 衔接信息

- 截至本报告归档时，`https://chat.aibbm.cn/api/client/version?platform=desktop` 指向 `2.3.0`，`platform=android` 指向 `2.3.1`（`version_code: 10`）。
- 双端正式 Release `v2.4.1` 产物哈希与大小已交付 PM，可立即同步国内 OSS 并刷新版本接口放量：
  - **Windows 桌面端**：`jianqiao-desktop.exe`（`121521329 bytes`，SHA-256 `efa18a18f04df1425a0748b2adf5415398ce99c6323f599ad41e33c777c08170`，`version: "2.4.1"`）
  - **Android 端**：`jianqiao-android.apk`（`874198 bytes`，SHA-256 `600d72961f2d7e85313fb474b4688c6c064573869025526e32468387a062b8a3`，`version_code: 11`，`version_name: "2.4.1"`）
