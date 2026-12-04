# 舰桥（Jianqiao）v2.4.0 回归测试、产物验签与冒烟验收报告（Pre-release 阻断归档）

- **关联 Issue**：[Issue #47](https://github.com/AI-BBM/jianqiao/issues/47)（覆盖 [Issue #44](https://github.com/AI-BBM/jianqiao/issues/44) / [PR #46](https://github.com/AI-BBM/jianqiao/pull/46)）
- **发布基线提交**：`289ad3b13d9cb7fd57e05c3835aad7241b94ed15`（`main`）
- **测试用例库**：[`docs/test/TEST_CASES.md`](./TEST_CASES.md)（共 51 条可追溯用例，含本次新增 Electron 独立桌面端用例 `TC-DESK-11` ~ `TC-DESK-17`）
- **GitHub Release 页面**：[https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.0](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.0)（已由 PM 降级标为 **Pre-release**，未面向生产放行）
- **执行日期**：2026-12-04
- **验收结论**：**未通过生产放行门禁（Steps 1-2 全绿；Step 3 官方便携版实机冒烟拦截 P0 启动崩溃与 P1 双开卡死，已降级为 Pre-release 并并入 `v2.4.1` [Issue #49](https://github.com/AI-BBM/jianqiao/issues/49) 修复后复测）**

---

## 一、Electron 独立桌面客户端代码与安全策略审计（`main` `289ad3b`）

1. **渲染进程隔离与最小受控桥接（`desktop/src/main.js`、`desktop/src/preload.js`）**：
   - `BrowserWindow` `webPreferences`（`main.js` L225-233）已开启 `contextIsolation: true`、`nodeIntegration: false`、`sandbox: true`、`webSecurity: true`，关闭 `spellcheck: false`。
   - `preload.js`（L13-24）仅通过 `contextBridge.exposeInMainWorld('jianqiaoDesktop', Object.freeze({ getVersion, notifyIncoming, notifyClick, retryConnect }))` 暴露 4 个受控函数，未暴露 `ipcRenderer` 或任何 Node.js API。
   - 主进程 IPC 发送方校验 `isTrustedMainSender`（`main.js` L465-474）严格校验 `event.sender === mainWindow.webContents`，仅允许同源 `https://chat.aibbm.cn` 触发通知闪烁/置前；`jianqiao:retry-connect` 额外限定 `allowOffline: true` 且经 `navPolicy.isExactLocalFileUrl(senderUrl, offlinePagePath)` 精确匹配内置 `offline.html`。
   - 权限策略 `setupPermissions`（`main.js` L341-353）仅对同源页放行 `notifications`、`media`、`clipboard-read`、`clipboard-sanitized-write`。
2. **导航限制、外链路由与危险协议拦截（`desktop/src/navigation-policy.js`、`main.js` L294-317）**：
   - `evaluateNavigation` 仅允许 `https://chat.aibbm.cn` 同源及 `about:blank` 在窗口内加载；`will-navigate` 额外放行精确路径匹配的内置 `src/offline.html`（支持携带 query 参数）。
   - 第三方 `http(s)`（含非 HTTPS 同域或子域）通过 `isSafeExternalUrl` 校验后交由 `shell.openExternal` 调起系统浏览器并拒绝窗内打开；`file:`、`javascript:`、`vbscript:`、`data:`、`cmd:`、`ms-msdt:`、`ftp:` 及畸形 URL 一律拦截。
3. **生命周期、托盘驻留、几何记忆、离线兜底与自动更新**：
   - 单实例互斥 `app.requestSingleInstanceLock()` + `second-instance` 事件唤起 `showAndFocusMainWindow()`，`AppUserModelId` 为 `cn.aibbm.jianqiao.desktop`（`config.js`）。
   - `tray.js` 提供中文菜单（「打开舰桥」「检查更新 (v2.4.0)」「开机自启动」「退出舰桥」），关闭窗口默认隐藏至托盘（`shouldHideInsteadOfQuit`），`config.js` 通过 `.tmp` 原子重命名落盘；`window-state.js` 250ms 防抖保存几何尺寸（最小 `420×560`、默认 `1180×780`），副屏拔除/JSON 损坏安全居中回落。
   - `updater.js` 限制仅 `https:` 或本机 `127.0.0.1`/`localhost` 更新地址、严格校验 64 位 `sha256`、强制 `MAX_DESKTOP_DOWNLOAD_BYTES = 256 * 1024 * 1024` 上限、`.old` 原子替换回滚与启动 3s 清理残留。

---

## 二、自动化回归与静态安全核查（基线 `289ad3b`）

| 检查项目 | 执行方式 / 覆盖范围 | 实测结果 |
| :--- | :--- | :--- |
| GitHub Actions `main` CI | Workflow `CI`（Run ID [`47382648958`](https://github.com/AI-BBM/jianqiao/actions/runs/47382648958)，SHA `289ad3b13d9cb7fd57e05c3835aad7241b94ed15`） | `completed / success`（`Android Client` `57s` & `Windows Desktop` `2m57s` 双 Job 全绿） |
| 密钥文件跟踪检查 | `git ls-files "*.jks" "*.keystore" "*.pfx" "*.p12" "*.pem" "*.key"` | `KEY_FILES=0`（PASS） |
| 零 `WebView` 架构检查 | 扫描 `android/app/src/main` 全量 `*.java`、`*.kt` | `WebView` 命中 `0`（仅 `CookieManager`、`MimeTypeMap` 工具类引用，PASS） |
| 阿里云短信密钥红线 | 扫描 `android/app/src/main` 与 `desktop/src` | `ALIYUN_HITS=0`（PASS） |
| Windows 桌面端单测 | `cd desktop && npm test`（Node `v22.23.2`） | **13/13 PASS**（`189.417 ms`：`config-and-tray` 3、`navigation-policy` 4、`updater` 3、`window-state` 3） |
| Android Gradle 单元测试 | `cd android && .\gradlew.bat testDebugUnitTest --rerun-tasks --no-daemon` | `BUILD SUCCESSFUL in 21s`（23 tasks executed）；**14/14 PASS**（`ChatAutoScrollPolicyTest` 5/5、`CoreModelsAndContractTest` 4/4、`MarkdownPreviewFormatterTest` 5/5） |

---

## 三、GitHub Release `v2.4.0`（Pre-release）构建与全量 6 项产物本地核验

- **触发与状态**：通过 `workflow_dispatch` 触发 `.github/workflows/release.yml`（Run ID [`47383293579`](https://github.com/AI-BBM/jianqiao/actions/runs/47383293579)，基线 `289ad3b`），耗时 `8m47s`，状态 `completed / success`。因后续实机冒烟发现 P0/P1 阻断缺陷，PM 已将该 Release 标记为 **`isPrerelease: true`**。

| 产物文件名 | 实测字节大小 | 实测文件 SHA-256 | 专项核验结论 |
| :--- | :--- | :--- | :--- |
| `jianqiao-desktop.exe` | `110564569 bytes` | `7d1637df395b4a9f6d1af38ce9bc3aed8609b57b23f09e15f7d80103b73a0c0b` | PE VersionInfo：`ProductName=舰桥 (Jianqiao Desktop)`、`FileDescription=Jianqiao Desktop Client`、`FileVersion=2.4.0`、`ProductVersion=2.4.0`、`CompanyName=AI-BBM`、`LegalCopyright=Copyright (c) 2026 AI-BBM Contributors`、`LegalTrademarks=AI-BBM`；`OriginalFilename` 为空（待 `v2.4.1` 补齐） |
| `webchat-desktop.exe` | `110564569 bytes` | `7d1637df395b4a9f6d1af38ce9bc3aed8609b57b23f09e15f7d80103b73a0c0b` | 与 `jianqiao-desktop.exe` 哈希完全一致 |
| `desktop-version.json` | `524 bytes` | `25ea7e8ed9ea98d33ba4c74c93e32f0f3a6b996ad7a1ba480a651e87d82e6176` | `"version": "2.4.0"`、`"min_supported_version": "1.0.0"`、`sha256` 与 EXE 一致 |
| `jianqiao-android.apk` | `853718 bytes` | `6ecfdedded72f393f77c6d85acf415525f9547fb12b7a125fbc66e852c653b2b` | `apksigner` **v2 & v3 PASS**（Signer #1 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`，证书 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`）；`aapt2` 确认 `cn.aibbm.webchat`、`versionCode='10'`、`versionName='2.3.1'`（与 `v2.3.1` 功能一致） |
| `android-version.json` | `543 bytes` | `2cf5bd681d404ff7598525f95965a2120aeae1194f810e5e826dcd8b80ac24` | `"version_code": 10`、`"version_name": "2.3.1"`、`"min_supported_code": 1`、`sha256` 与 APK 一致 |
| `SHA256SUMS.txt` | `260 bytes` | `7cdd5607aa0e7ef621b04ae84c75403e4dc54aabbf84e8065a3d198beb8e0c0d` | 3 行二进制 SHA-256 与上表实测完全一致 |

---

## 四、正式版 `jianqiao-desktop.exe`（`v2.4.0`）启动冒烟测试与阻断缺陷记录

1. **CLI `--version` 验证**：
   - 对便携封装 `jianqiao-desktop.exe --version` 执行退出码为 `0`（NSIS GUI 外壳不透传子进程 stdout）；直接对解压后内核 `jianqiao-desktop.exe --version` 执行，返回退出码 `0` 且 stdout 输出 `2.4.0`。
2. **【P0 阻断缺陷】Windows 默认 `%TEMP%` 含 AppContainer SID 时启动即崩溃（`0x80000003`）**：
   - **复现结果**：在宿主机默认 `%TEMP%`（`C:\Users\hxx\AppData\Local\Temp`）直接启动官方 `jianqiao-desktop.exe`，触发 Windows `APPCRASH`（异常代码 `0x80000003` / 偏移 `0x00000000075f547e`，弹窗 `jianqiao-desktop has stopped working`）。
   - **根因定位**：`desktop/package.json` 使用 `electron-builder` `portable` 模式（`unpackDirName: "jianqiao-desktop"`），每次启动解压至 `%TEMP%\jianqiao-desktop`。当用户 `%LOCALAPPDATA%\Temp` 继承存在 Windows UWP/AppContainer 包 SID（`S-1-15-2-...`）且缺少 `*S-1-15-2-1`（`ALL APPLICATION PACKAGES`）时，Electron 45（Chromium 沙箱）在启动时触发致命断言（退出码 `-2147483645`）：
     `[FATAL:electron\shell\browser\win\install_dir_access.cc:52] Sandboxed processes cannot read <unpackDir>: its ACL has an entry for an AppContainer package SID but none for ALL APPLICATION PACKAGES, so Windows denies the sandbox token access. Grant it with: icacls "<unpackDir>" /grant *S-1-15-2-1:(OI)(CI)(RX)`
   - **对照验证**：将 `TEMP`/`TMP` 指向无 `S-1-15-2-*` SID 的清洁目录时，5 个 Electron 进程（主进程、`gpu-process`、`network.mojom.NetworkService`、开启 `--enable-sandbox` 的 `renderer` 及外层封装）全部正常拉起，渲染可见主窗口 `Class=[Chrome_WidgetWin_1] Title=[舰桥]` 及系统托盘 `Class=[Electron_NotifyIconHostWindow]`。
3. **【P1 阻断缺陷】便携封装外壳第二实例双开挂起**：
   - 在清洁 ACL 目录首实例运行并占用 `%TEMP%\jianqiao-desktop` 期间，再次执行官方便携外壳 `jianqiao-desktop.exe`，外层进程持续驻留不退出（`HasExited=False` 超 15s），未透传至 `app.requestSingleInstanceLock()`；直接运行已解压内核 `jianqiao-desktop.exe` 则可命中单实例锁并以 `ExitCode=0` 立即退出。
4. **【P2 细节缺陷】PE `VersionInfo.OriginalFilename` 为空**：
   - 外壳与内核二进制的 `OriginalFilename` 均为空字符串（未填入 `jianqiao-desktop.exe`）。

---

## 五、现网探测与处置闭环

- **现网接口保护状态**：已核验 `https://chat.aibbm.cn/api/client/version?platform=desktop` 当前仍指向 `2.3.0`（`sha256`: `350e2edf73a6692f77da0716422ac9851d1eeb896ef969fb1145ec49e394b2f5`），`platform=android` 指向 `2.3.1`（`version_code: 10`），存量用户自动更新未受影响。
- **PM 处置与后续跟踪**：PM（`jianqiao-gemini-3`）已将 GitHub Release `v2.4.0` 降级标记为 **Pre-release**，并将上述 3 项缺陷（切换标准 NSIS 安装器 + 安装目录授予 `*S-1-15-2-1:(OI)(CI)(RX)`、根治双开外壳卡死、补齐 `OriginalFilename`）合并至 **`v2.4.1` [Issue #49](https://github.com/AI-BBM/jianqiao/issues/49)**，修复合入后将基于 `v2.4.1` 全量复测验收。
