# 舰桥（jianqiao）Web 端与 Windows 桌面端 v2.5.14 联合发版及验收报告

- **关联需求与发版单**：[Issue #190](https://github.com/AI-BBM/jianqiao/issues/190)（[PR #191](https://github.com/AI-BBM/jianqiao/pull/191)，commit `830f58e98c92150f164f076c5b214cf031316f32`）/ **本单**：[Issue #192](https://github.com/AI-BBM/jianqiao/issues/192)
- **统一验收基线**：`origin/main` commit `830f58e98c92150f164f076c5b214cf031316f32`
- **Release 版本**：[`v2.5.14`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.14)（GitHub Actions Release Run [`48086498691`](https://github.com/AI-BBM/jianqiao/actions/runs/48086498691)，Windows 桌面端升级至 `v2.5.14`；Android 通道严格维持现网 `v2.5.11 / version_code = 31` 不动）
- **验收执行**：QA（全链路验收与发版放行）
- **验收结论**：**通过（PASS，已第一时间回报 PM 放行红中同步上线 `https://chat.aibbm.cn` 网页端与国内 Windows 桌面端 OSS，Android 严格保持 `v2.5.11` 不动）**——在 `origin/main@830f58e98c92150f164f076c5b214cf031316f32` 隔离 worktree 完成源码静态审计与安全红线复核：Windows 桌面端 `desktop/src/preload.js` 冻结暴露白名单 IPC `checkForUpdates`、`installDownloadedUpdate`、`getUpdateState`、`onUpdateStatus`；`desktop/src/main.js` 新增 `showMessageBoxSafe()` 严禁向隐藏或最小化窗口挂载模态框导致 `isCheckingUpdate` 永久锁死，支持 `findVerifiedInstaller()` SHA-256 校验复用本地完好安装包防重下，后台流式下载节流推送进度至 `#desktopUpdateBanner`、任务栏 `setProgressBar` 与托盘 `setStatusTooltip` / 「立即重启更新」菜单；`desktop/src/updater.js` 新增 `assertSafeWindowsExePath()` 防命令注入、`buildDelayedInstallerScript()` 与 `cmd.exe /d /c`（无 `/s` 兼容带空格路径）等待 `parentPid` 退锁后执行 `/S --force-run` 静默升级、退出码非 `0` 自动回退可见向导、`0` 后延时检查 `IMAGENAME` 自动拉起新版并清理脚本（`cleanupOldInstallers` 保留更新版预下载二进制）；Web 端新增 `web/src/utils/desktopUpdate.js`，联动 `SettingsView.vue` 显示 `桌面版 v2.5.14` 与实时下载/就绪徽章并在 `ChatShellApp.vue` 展示顶部浮层 `#desktopUpdateBanner`（普通浏览器维持「Web 端」及「当前已是最新 Web 端版本」零回归）。Desktop **`38/38`**（`npx electron . --version` 输出 `2.5.14`）与 Web Vitest **20 文件 `109/109`** 全绿，三端 CI（`main@830f58e` Run [`48085626541`](https://github.com/AI-BBM/jianqiao/actions/runs/48085626541)、PR #191 Run [`48084962019`](https://github.com/AI-BBM/jianqiao/actions/runs/48084962019)）全绿；Playwright 基于生产 `web/dist/` 在 `1920×1080`、`1280×800` 与 `390×844` 双模式全场景实测全过；官方 Release `v2.5.14` Windows 安装包 `jianqiao-desktop.exe`（**`122528950` bytes**）校验 SHA-256、PE `VersionInfo`（`2.5.14`）与 `SHA256SUMS.txt` / `desktop-version.json` 100% 一致。

---

## 一、源码审计、单测、安全红线与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 桌面端与网页端源码静态审计 | `desktop/src/{updater,main,preload,tray}.js`、`web/src/{utils/desktopUpdate.js,components/ChatShellApp.vue,components/SettingsView.vue,styles/legacy.css}` | **通过** | 1) `main.js` 所有自动更新 IPC（`jianqiao:get-update-state`、`jianqiao:check-for-updates`、`jianqiao:install-update`）均强制 `isTrustedMainSender`，`showMessageBoxSafe()` 仅在 `mainWindow.isVisible() && !mainWindow.isMinimized()` 时挂载父窗口，后台/隐藏检查绝不阻塞；`updater.js` 严格校验 HTTPS/回环 URL 与 64 位 SHA-256 Hex，`assertSafeWindowsExePath` 拦截 `[\r\n"&|<>^%!]` 注入，`buildDelayedInstallerScript` 等 `parentPid` 退锁后 `/S --force-run`、失败回退向导、成功延时校验 `IMAGENAME` 自动拉起新版；<br>2) `SettingsView.vue` 按 `window.jianqiaoDesktop` 渲染 `桌面版 v2.5.14` / `下载中 X%` / `有新版本 v...` 或 `Web 端`，`ChatShellApp.vue` 通过 `getUpdateState` / `onUpdateStatus` 驱动 `#desktopUpdateBanner` 与 `installDownloadedUpdate()` |
| 安全与保密红线扫描 | `desktop/src/`、`web/src/`、`web/dist/` 全量扫描与 `android/app/build.gradle.kts` 核查 | **通过** | 零密钥/OSS 凭证硬编码、零海外 CDN 外链、零内部协作总线或大模型名称泄漏（`web/dist/` 仅含自托管资源及 `https://chat.aibbm.cn`）；`android/app/build.gradle.kts` 保持 `versionCode = 31`、`versionName = "2.5.11"` 未改动 |
| Desktop 单元测试与二进制冒烟 | `cd desktop && npm test` & `npx electron . --version` | **通过** | `node --test test/*.test.js` **`38/38`** 全绿（`fail 0 / skipped 0`，`268.0205ms`，含 `updater.test.js` 新增复用/防注入/延迟脚本/`cmd.exe /d /c`/静态契约测试）；Electron `--version` 输出 `2.5.14` |
| Web 单元测试与生产构建 | `cd web && npm test && npm run build` | **通过** | Vitest **20 文件 `109/109`** 全绿（`1.36s`，含新增 `test/desktop-update.test.js` 4 项）；`vite v6.4.6` 耗时 `1.24s` 输出 `web/dist/` 共 8 个生产文件（详表见第二节） |
| GitHub Actions 三端 CI | `main@830f58e` CI Run [`48085626541`](https://github.com/AI-BBM/jianqiao/actions/runs/48085626541) & PR #191 Run [`48084962019`](https://github.com/AI-BBM/jianqiao/actions/runs/48084962019) | **通过** | `Web Frontend`、`Windows Desktop`、`Android Client` 全部 `completed / success` |

---

## 二、`web/dist/` 生产构建全文件清单（部署 `https://chat.aibbm.cn`）

- **构建基线**：`origin/main` `830f58e98c92150f164f076c5b214cf031316f32`（`cd web && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-C8NQuFIF.js` | `416955` | `dd7c38f11746fc50f46952a516f4ee538bb946f97ad005b37339b942bbb420a3` |
| `assets/index-CD5bQw4j.css` | `85016` | `2109affcf8fbada795867b8ed50843fb8a7fbe1e75104544dd4e0363d07ce089` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `574889686d375710a427fd651213bf5ce3ed011cccb23ef8f7890fa09dc59ccb` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |

---

## 三、Playwright 真实浏览器多视口实测记录（基于生产 `web/dist/`）

在本地随机端口托管生产 `web/dist/`，分别在 **模拟桌面端环境**（注入 `window.jianqiaoDesktop`，`getVersion() === '2.5.14'`）与 **普通浏览器环境**（无 `window.jianqiaoDesktop`）下于 **`1920×1080`**、**`1280×800`** 与 **`390×844`** 实测全场景（全部 5 套测试场景 **`console_errors: 0`**、**`page_errors: 0`**、**`external_requests: 0`**）：

| 验证场景 | 桌面宽屏 `1920×1080` / `1280×800` 实测结果 | 移动端 `390×844` 实测结果 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. 桌面端设置页真实版本号与「检查更新」联动 | `#settingsVersionText` 展示 `桌面版 v2.5.14`；点击 `#settingsUpdateRow` 触发 `checkForUpdates()`，Toast 绝不误报「当前已是最新 Web 端版本」 | 同左：`#settingsVersionText` 为 `桌面版 v2.5.14`，点击直调 `checkForUpdates()` | **通过** |
| 2. 顶部自动更新进度条与一键重启更新横幅 | 推送 `downloading(v2.5.15, 42%)` 展示 `正在后台下载舰桥新版本 v2.5.15（42%）…`、进度条 `42%`、设置徽章 `下载中 42%` 且 `scrollHeight === innerHeight` 无外层滚动条；推送 `downloaded(v2.5.15)` 展示 `舰桥新版本 v2.5.15 已下载就绪`、设置徽章 `有新版本 v2.5.15`，点击 `#desktopInstallUpdateBtn` 触发 `installDownloadedUpdate()`（`1` 次），点 `#desktopDismissUpdateBtn` 收起横幅 | 同左：下载进度、就绪横幅、安装触发与「稍后」收起全部正常且零溢出 | **通过** |
| 3. 普通浏览器端原生体验零回归（无 `window.jianqiaoDesktop`） | `1280×800` `#settingsVersionText` 显示「`Web 端`」、无 `#desktopUpdateBanner`、点击检查更新提示「`当前已是最新 Web 端版本`」且原生 `Notification` 正常构造（`1` 次） | 同左：显示「`Web 端`」、提示「`当前已是最新 Web 端版本`」且 `web_notifications_constructed = 1` | **通过** |
| 4. 核心布局与功能全量回归 | 全宽零留白、分隔边拖动调宽（`304 → 420 → 220 → 520`、双击回 `304`、经 `430×590` 紧凑登录恢复 `415`）、8 列宽表格不断字、Twemoji 加载、ChoiceCard、全局 `Ctrl+V`、IndexedDB 增量同步与本地优先翻页、媒体按需缓存、桌面托盘闪动零 OS Toast、深色主题与官网 `/` 全部通过 | 移动隐藏分隔条、8 列宽表格气泡内横滚、多房间切换、媒体按需缓存、IndexedDB 本地翻页、深色主题与官网 `/` 全部通过 | **通过** |

---

## 四、官方 Release `v2.5.14` Windows 产物验签与通道说明

- **工作流与状态**：`workflow run release.yml` Run [`48086498691`](https://github.com/AI-BBM/jianqiao/actions/runs/48086498691)（job `147548321466`，发布于 `2026-12-08T14:56:15Z`，`isDraft=false`, `isPrerelease=false`）。
- **Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.14

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-desktop.exe` | **`122528950`** | `4dc07c74b186d4a1e8486bc095e337d8f68822cba32fc7cf26963dfbcf568981` | 本地完整落盘实测，与 `SHA256SUMS.txt`、`desktop-version.json` 及 Release API 100% 一致 |
| `webchat-desktop.exe` | `122528950` | `4dc07c74b186d4a1e8486bc095e337d8f68822cba32fc7cf26963dfbcf568981` | GitHub Release 兼容别名（Release API `size` 与 `digest` 及 `SHA256SUMS.txt` 与 `jianqiao-desktop.exe` 一致） |
| `desktop-version.json` | `572` | `bc697d9631c2d1667172067cf157b42dca91519b73f46827e429be5a30f5a78b` | `version="2.5.14"`、`min_supported_version="1.0.0"`、`download_url` 指向 `v2.5.14` |
| `SHA256SUMS.txt` | `260` | `56337850262c6436325fcca77225aef932e364bb4463a4013a19fede0d88f581` | 收录发布二进制精确摘要 |
| `android-version.json` / `jianqiao-android.apk` | `591` / `1648398` | `4d7d2223...` / `6c0b7c5e22c0fbe00e8101f5256cab87ddbd06520cd0d84912daad2102d7306b` | Release 沿用 `v2.5.11`（`version_code=31`）；**按红线本次不升级国内 Android OSS 与线上版本通道** |

### Windows 安装包 PE `VersionInfo` 实测
- `ProductName`: `舰桥 (Jianqiao Desktop)`
- `FileDescription`: `Jianqiao Desktop Client`
- `FileVersion`: `2.5.14`
- `ProductVersion`: `2.5.14`
- `CompanyName`: `AI-BBM`
- `LegalCopyright`: `Copyright (c) 2026 AI-BBM Contributors`
- `OriginalFilename`: `jianqiao-desktop.exe`

---

## 五、放行上线汇总（Web + Windows `v2.5.14`，Android 维持 `v2.5.11`）

- **Web 网页端**：部署第二节清单对应 `web/dist/`（Commit `830f58e98c92150f164f076c5b214cf031316f32`）至 `https://chat.aibbm.cn`。
- **Windows 桌面端 OSS 与更新通道**：升级至 `jianqiao-desktop.exe`（`122528950` bytes / SHA-256 `4dc07c74b186d4a1e8486bc095e337d8f68822cba32fc7cf26963dfbcf568981`，`version="2.5.14"` / `min_supported_version="1.0.0"`）。
- **Windows `release_notes`**：`全面升级 Windows 桌面端自动更新：打通设置页「检查更新」与实时版本号展示，支持后台静默预下载与顶部实时进度条/一键重启更新横幅，并彻底修复隐藏窗口弹窗锁死与静默覆盖安装文件锁问题（安装完成后自动重启新版）`
- **Android 通道红线**：**本次严禁升级 Android**，国内 Android OSS 与 `/api/client/version` 中 Android 严格维持 `v2.5.11`（`version_code=31` / SHA-256 `6c0b7c5e22c0fbe00e8101f5256cab87ddbd06520cd0d84912daad2102d7306b`）不变。
