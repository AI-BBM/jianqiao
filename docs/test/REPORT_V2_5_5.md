# 舰桥（jianqiao）Windows 桌面端 v2.5.5 正式版（全局 Alt+A 微信同款截图与标注）发版与验收报告

- **关联需求与发版单**：[Issue #138](https://github.com/AI-BBM/jianqiao/issues/138)（[PR #139](https://github.com/AI-BBM/jianqiao/pull/139)，commit `9f49f96`）/ **本单**：[Issue #140](https://github.com/AI-BBM/jianqiao/issues/140)
- **验收基线**：`origin/main` commit `9f49f964dfe668222a3aeaac359ac4b99c5ce53a`
- **Release 版本**：[`v2.5.5`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.5)（GitHub Actions Release Run [`47759190359`](https://github.com/AI-BBM/jianqiao/actions/runs/47759190359)，Windows Desktop `v2.5.5`；Android 维持 `v2.5.4` 通道不变）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **验收结论**：**通过（PASS，已第一时间回报 PM 放行同步国内 Windows OSS 与桌面更新通道；宿主采用非阻塞隔离复测方案 A）**——在 `origin/main@9f49f96` 隔离 worktree 复核安全红线（`BAD_FILES=0`，零 Aliyun/OSS 硬编码）、叠加窗体沙箱隔离（`contextIsolation: true / nodeIntegration: false / sandbox: true / webSecurity: true`、严密 CSP、渲染层零 `fetch/innerHTML`）、仅写剪贴板不静默发信与 `will-quit` 反注册清理；`desktop/` 全部 **27/27** 单元测试全绿（含新增 `screenshot.test.js` 9 项与更新后 `config-and-tray.test.js` 3 项）；GitHub Actions 三端 CI（Run [`47758807512`](https://github.com/AI-BBM/jianqiao/actions/runs/47758807512)）全绿。官方 Release `v2.5.5` 已正式签发，`jianqiao-desktop.exe` 与 `webchat-desktop.exe`（精确 **`121535219` bytes**，SHA-256 `b20ab26d19bdfb70c1a2854b54733fa9e0bcc5ce2c0e2a5231cb6bcdca425e58`）及 `desktop-version.json` / `SHA256SUMS.txt` 与 PE `VersionInfo`（`FileVersion=2.5.5`、`ProductVersion=2.5.5`、`OriginalFilename=jianqiao-desktop.exe`）全部校验一致；在 PM 确认方案 A 下不中断宿主机活跃 `v2.4.1` 客户端，完成官方安装包解包校验、`icacls` ACL、独立 `--user-data-dir` `--version=2.5.5` 与 4 进程冷启动零崩溃实测。

---

## 一、静态代码审计、单测结果、安全红线与三端 CI

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 安全红线与沙箱边界审计 | `screenshot-controller.js`、`screenshot-preload.js`、`screenshot.html`、`screenshot-renderer.js`、`main.js`、`tray.js`、`config.js`、`preload.js` | **通过** | `BAD_FILES=0`、零 Aliyun/OSS 硬编码；叠加窗体严格启用 `contextIsolation: true / nodeIntegration: false / sandbox: true / webSecurity: true`、`setWindowOpenHandler` 拒绝弹窗、`will-navigate` 拦截、严密 CSP `default-src 'self'`；`screenshot-preload.js` 仅冻结暴露 `jianqiaoScreenshot` 白名单；`screenshot-renderer.js` 零 `fetch/XMLHttpRequest/WebSocket/innerHTML/eval` |
| 截图交互与生命周期审计 | `screenshot-controller.js`、`main.js`、`tray.js` | **通过** | `desktopCapturer.getSources` 在创建遮罩前先抓取全屏；`isCapturing \|\| overlayEntries.size > 0` 防重入；`onOverlayConfirm` 仅调用 `clipboard.writeImage(img)` 绝不静默发送聊天；`onOverlaySave` 先 `closeAllOverlays()` 再弹原生保存对话框；`registerScreenshotShortcut` 冲突降级并更新托盘「截图 (`Alt+A` 已被占用)」；`will-quit` 执行 `globalShortcut.unregisterAll()` 与 `screenshotController.dispose()` |
| Windows Desktop 全量单测 | `cd desktop && npm ci && npm test` | **通过** | `node --test test/*.test.js` 共 **27/27 全部通过**（`fail 0 / skipped 0`，`386.5134ms`），覆盖 `screenshot.test.js`（快捷键规范、四象限框选、8 点缩放翻转、平移、HiDPI 物理裁剪、工具栏/浮标防越界、命名、`display_id` 匹配与控制器安全/剪贴板生命周期）、`config-and-tray.test.js`、`navigation-policy.test.js`、`updater.test.js`、`window-mode.test.js` 与 `window-state.test.js` |
| GitHub Actions 三端 CI | `main@9f49f96` Run [`47758807512`](https://github.com/AI-BBM/jianqiao/actions/runs/47758807512) | **通过** | `Windows Desktop (Electron test & build)`、`Android Client (Gradle Kotlin test & debug APK)`、`Web Frontend (Vue 3 test & Vite build)` 全部 `completed / success` |

---

## 二、GitHub Release `v2.5.5` 官方产物清单与 PE VersionInfo 验签

- **工作流与状态**：`workflow run release.yml` Run [`47759190359`](https://github.com/AI-BBM/jianqiao/actions/runs/47759190359)（`headSha = 9f49f964dfe668222a3aeaac359ac4b99c5ce53a`），作业耗时 `3m46s`，发布于 `2026-12-07T05:53:43Z`（`isDraft=false`, `isPrerelease=false`）。
- **Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.5

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-desktop.exe` | **`121535219`** | `b20ab26d19bdfb70c1a2854b54733fa9e0bcc5ce2c0e2a5231cb6bcdca425e58` | 本地落盘实测，与 `SHA256SUMS.txt`、`desktop-version.json` 及 GitHub Release 元数据完全一致 |
| `webchat-desktop.exe` | **`121535219`** | `b20ab26d19bdfb70c1a2854b54733fa9e0bcc5ce2c0e2a5231cb6bcdca425e58` | 与 `jianqiao-desktop.exe` 字节级完全一致 |
| `desktop-version.json` | `543` | `fa6979f6c33876829c71685111d03e45feda48f69610584a6ceea6f8629441fb` | `version="2.5.5"`、`min_supported_version="1.0.0"`、`download_url` 指向 `v2.5.5` 且 `sha256` 匹配 EXE |
| `SHA256SUMS.txt` | `260` | `18ac5b40088ddcd1094961763e9e4a52e0014aa5ad7f90bae848f5fc549521ea` | 收录 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与保持 `v2.5.4` 不变的 `jianqiao-android.apk`（`4e7b888c22448288ebfb005a9bcda858f3a8461a4aba29e1c6df2035b456ea58`） |

### 安装包与解包后主程序 PE `VersionInfo` 复核
- **NSIS 安装包（`jianqiao-desktop.exe`）** & **解包内部主程序（`$PLUGINSDIR\app-64.7z -> jianqiao-desktop.exe`）**：
  - `ProductName`：`舰桥 (Jianqiao Desktop)`
  - `FileDescription`：`Jianqiao Desktop Client`
  - `FileVersion`：`2.5.5`
  - `ProductVersion`：`2.5.5`
  - `CompanyName`：`AI-BBM`
  - `LegalCopyright`：`Copyright (c) 2026 AI-BBM Contributors`
  - `OriginalFilename`：`jianqiao-desktop.exe`

---

## 三、Windows 宿主机非阻塞隔离复测（默认 `%TEMP%` + ACL + 零崩溃验证）

- **宿主机现场保护说明**：核查宿主机 `C:\Users\hxx\AppData\Local\Programs\jianqiao-desktop` 当前正运行着自 `2026/12/4 10:38:39` 起的正式桌面托盘实例（`v2.4.1`，`5` 个活跃进程含 `PID 2096/25264`）。经向 PM 请示确认采用**方案 A（非阻塞隔离复测）**：不中断或卸载在用 `v2.4.1` 客户端（后续通过 OSS 生效后原地检查更新无损升级）。

| 检查项 | 执行操作 | 实测结果 |
| :--- | :--- | :--- |
| 官方安装包解包与 `app.asar` 完整性 | 通过 `7z.exe` 提取官方 `jianqiao-desktop.exe` 内 `$PLUGINSDIR\app-64.7z` 并赋予 `*S-1-15-2-1:(OI)(CI)(RX)` | **通过**：内部 `jianqiao-desktop.exe` PE `VersionInfo` 为 `2.5.5` / `OriginalFilename=jianqiao-desktop.exe`；`resources\app.asar` 完整包含 `screenshot-controller.js`、`screenshot-preload.js`、`screenshot-renderer.js`、`screenshot-utils.js`、`screenshot.html`、`main.js`、`tray.js`、`config.js`、`preload.js` |
| 宿主机已有安装目录沙箱 ACL | `icacls C:\Users\hxx\AppData\Local\Programs\jianqiao-desktop` | **通过**：已具备 `APPLICATION PACKAGE AUTHORITY\ALL APPLICATION PACKAGES:(OI)(CI)(RX)` 及 7 组 `S-1-15-2-*` 继承权限 |
| CLI `--version` 验证 | `jianqiao-desktop.exe --version` | **通过**：`ExitCode=0`，标准输出 `2.5.5` |
| 默认 `%TEMP%` 隔离冷启动四进程与零崩溃 | 在默认 `%TEMP%=C:\Users\hxx\AppData\Local\Temp` 下以 `--user-data-dir=...` 冷启动观察 6 秒并核对事件日志 | **通过**：4 个进程稳定存活——主进程（`PID 62956`）、`gpu-process`（`PID 5964`）、`network.mojom.NetworkService`（`PID 56076`）、沙箱 `renderer`（`PID 36512`，携带 `--enable-sandbox --jianqiao-version=2.5.5 --app-user-model-id=cn.aibbm.jianqiao.desktop`）；Windows `Application` 事件日志 **`CRASH_EVENTS_DURING_TEST=0`**；测试完毕清理临时进程后 `REMAINING_TEST_PROCS=0`，在用 `v2.4.1`（`LIVE_V241_PROCS=5`）完好不受影响 |

---

## 四、国内 Windows OSS 与桌面更新通道上线清单

- **Windows Desktop NSIS Installer（`2.5.5`）**：
  - GitHub Release 直链：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.5/jianqiao-desktop.exe`
  - **精确字节数**：`121535219`
  - **SHA-256**：`b20ab26d19bdfb70c1a2854b54733fa9e0bcc5ce2c0e2a5231cb6bcdca425e58`
  - **`min_supported_version`**：`1.0.0`
  - **发布说明（`release_notes`）**：`新增 Windows 桌面端全局 Alt+A 微信同款截图与标注功能：支持多屏与高分屏清晰框选、8 点微调与放大镜、矩形/箭头/画笔/马赛克/文字/撤销、保存 PNG 与写入剪贴板一键粘贴，托盘菜单同步新增快捷截图入口`
- **兼容性说明**：本次仅更新 Windows 桌面端至 `v2.5.5`；Android 维持 `v2.5.4`（`versionCode=26`）通道不变。
