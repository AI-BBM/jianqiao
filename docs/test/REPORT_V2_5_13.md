# 舰桥（jianqiao）Web 端与 Windows 桌面端 v2.5.13 联合发版及验收报告

- **关联需求与发版单**：[Issue #178](https://github.com/AI-BBM/jianqiao/issues/178)（[PR #179](https://github.com/AI-BBM/jianqiao/pull/179)，commit `3e97b9262acca4e96b9b826a53ed04b23b8c066c`）/ **本单**：[Issue #180](https://github.com/AI-BBM/jianqiao/issues/180)
- **统一验收基线**：`origin/main` commit `3e97b9262acca4e96b9b826a53ed04b23b8c066c`
- **Release 版本**：[`v2.5.13`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.13)（GitHub Actions Release Run [`48066167701`](https://github.com/AI-BBM/jianqiao/actions/runs/48066167701)，Windows 桌面端升级至 `v2.5.13`；Android 通道严格维持现网 `v2.5.11 / version_code = 31` 不动）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **验收结论**：**通过（PASS，已第一时间回报 PM 放行红中同步上线 `https://chat.aibbm.cn` 网页端与国内 Windows 桌面端 OSS，Android 严格保持 `v2.5.11` 不动）**——在 `origin/main@3e97b9262acca4e96b9b826a53ed04b23b8c066c` 隔离 worktree 完成源码静态审计与安全红线复核：Windows 桌面端 `desktop/src/main.js` 的 `installNotificationBridge()` 彻底移除 `new NativeNotification(...)` 并以兼容桩 `DesktopFlashNotification` 双保险屏蔽 Windows 右下角系统 Toast 弹窗；`desktop/src/tray.js` 新增基于 16×16 真透明 RGBA PNG（`TRANSPARENT_16X16_PNG`）的微信 PC 同款系统托盘闪动控制（`FLASH_INTERVAL_MS = 450`、`startFlashing` 幂等防重入与动态 tooltip、`stopFlashing` 复原、`dispose` 退出清理）；`main.js` & `preload.js` 升级至 `2.5.13` 并打通受信任 IPC `jianqiao:notify-incoming`（失焦/最小化/托盘隐藏时开启托盘闪动，窗口可见时同步 `flashFrame(true)`）与 `jianqiao:clear-incoming`（聚焦、点击/双击托盘唤起、未读归零及 `before-quit`/`will-quit` 自动止闪清理）；Web 端新增 `web/src/utils/notifications.js`，在桌面端环境下免 `Notification.permission` 限制直接调用 `notifyIncoming({ roomToken, unreadCount })` 且绝不构造 `Notification`，普通浏览器网页端保持原系统推送弹窗零回归，`SettingsView.vue` 在桌面端展示「图标闪动」与对应说明。Desktop **`35/35`**（`electron --version` 返回 `2.5.13`）与 Web Vitest **17 文件 `97/97`** 全绿，三端 CI（Run [`48065225662`](https://github.com/AI-BBM/jianqiao/actions/runs/48065225662)）全绿；Playwright 基于生产 `web/dist/` 在 `1280×800` 与 `390×844` 双视口（桌面模拟壳 + 普通浏览器）全场景实测全过；官方 Release `v2.5.13` Windows 安装包 `jianqiao-desktop.exe`（**`122526150` bytes**）校验 SHA-256、PE `VersionInfo`（`2.5.13`）与 `SHA256SUMS.txt` / `desktop-version.json` 100% 一致。

---

## 一、源码审计、单测、安全红线与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 桌面端与网页端源码静态审计 | `desktop/src/{tray.js,main.js,preload.js}`、`web/src/{utils/notifications.js,components/ChatShellApp.vue,components/SettingsView.vue}` | **通过** | 1) `main.js` 零 `new NativeNotification(` 调用，`DesktopFlashNotification` 双保险拦截转调 `notifyIncoming`；`tray.js` 使用 `TRANSPARENT_16X16_PNG`（16×16 RGBA）与 `450ms` 间隔、`flashTimer !== null` 幂等保护、`click`/`double-click` 与 `dispose()` 自动复原清理；`jianqiao:notify-incoming` 与 `jianqiao:clear-incoming` 均严格校验 `isTrustedMainSender`；<br>2) `notifications.js` 在 `window.jianqiaoDesktop` 下跳过 `Notification` 构造直调 `notifyIncoming`，`ChatShellApp.vue` 在 `focus` 与 `unreadSummary.total === 0` 时调用 `clearIncomingAlert()`，`SettingsView.vue` 在桌面端显示「图标闪动」且点击仅提示不弹浏览器权限窗 |
| 安全与保密红线扫描 | `git grep -n "cn\.aibbm\.webchat"` + `git grep -niE`（`desktop/src/`、`web/src/`、`web/dist/`） | **通过** | `OLD_PKG_EXIT=1`（旧包名零残留）；`SEC_GREP_EXIT=1` / `DIST_SEC_CLEAN=1`（零海外 CDN、零密钥/OSS 硬编码、零内部协作总线或模型名称泄漏）；`android/app/build.gradle.kts` 保持 `versionCode=31` / `versionName="2.5.11"` 未改动 |
| Desktop 单元测试与二进制冒烟 | `cd desktop && npm ci && npm test` & `.\desktop\node_modules\.bin\electron.cmd .\desktop --version` | **通过** | `node --test test/*.test.js` **`35/35`** 全绿（`fail 0 / skipped 0`，`255.2561ms`，含 `config-and-tray.test.js` 托盘闪动/防 Toast 静态契约测试及 `window-mode.test.js` / `media-cache.test.js` `2.5.13` 校验）；Electron CLI `--version` 输出 `2.5.13`（`ELECTRON_VER_EXIT=0`） |
| Web 单元测试与生产构建 | `cd web && npm ci && npm test && npm run build` | **通过** | Vitest **17 文件 `97/97`** 全绿（`1.30s`，含新增 `test/notifications.test.js` 4 项）；`vite v6.4.6` 耗时 `1.18s` 输出 `web/dist/` 共 8 个生产文件（详表见第二节） |
| GitHub Actions 三端 CI | `main@3e97b92` CI Run [`48065225662`](https://github.com/AI-BBM/jianqiao/actions/runs/48065225662)（PR #179 Run [`48064887056`](https://github.com/AI-BBM/jianqiao/actions/runs/48064887056)） | **通过** | `Web Frontend`、`Windows Desktop`、`Android Client` 全部 `completed / success` |

---

## 二、`web/dist/` 生产构建全文件清单（部署 `https://chat.aibbm.cn`）

- **构建基线**：`origin/main` `3e97b9262acca4e96b9b826a53ed04b23b8c066c`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-BA7fAfzs.css` | `82421` | `9cc1b6f0e78fa92f80ed5d989c5668adf2afd6c76b99a22b2fe0572b4b817995` |
| `assets/index-DCcxyh-b.js` | `409653` | `adccb681f27f9ed0a4c94421a955f64eda317465f28a57b4c470426448ae5369` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `fa517b98d7551811a89434ecd7d8305e589baee01a847a33b0adb0b762ee3b5e` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |

---

## 三、Playwright 真实浏览器双视口实测记录（基于生产 `web/dist/`）

在本地随机端口托管生产 `web/dist/`，分别在 **模拟桌面端环境**（注入 `window.jianqiaoDesktop`，`getVersion() === '2.5.13'`）与 **普通浏览器环境**（无 `window.jianqiaoDesktop`）下于 **`1280×800`** 与 **`390×844`** 双视口实测全场景（4 套场景全部 **`console_errors: 0`**、**`page_errors: 0`**、**`external_requests: 0`**、**`dark_overflow: false`**）：

| 验证场景 | 桌面端 `1280×800` 实测结果 | 移动端 `390×844` 实测结果 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. 桌面壳新消息零 OS Toast + `notifyIncoming` / `clearIncomingAlert` 联动 | `Notification.permission` 为 `'default'` 与 `'granted'` 时通过后台 SSE 推送至房间 C，均 **`desktop_notifications_constructed = 0`**、精准调用 **`notifyIncoming({ roomToken: "room_c", unreadCount })`**（`2` 次）；窗口 `focus` 与进入房间 C 清零未读均触发 `clearIncomingAlert()` | 与桌面端一致：未授权与已授权态均 `0` 次构造 `Notification`，精准调用 `notifyIncoming`（`2` 次）与聚焦/未读归零 `clearIncomingAlert()` | **通过** |
| 2. 桌面壳设置页「图标闪动」文案与零权限弹窗 | `#settingsNotifyStatus` 显示「`图标闪动`」，`#settingsNotifySub` 显示「`新消息通过任务栏与托盘图标闪动提醒（不弹右下角窗口）`」，`#settingsPcDownloadRow` 副标题更新为「`托盘常驻、图标闪动提醒与自动升级`」；点击 `#settingsNotifyRow` 仅弹 Toast 且 `Notification.requestPermission` 调用数为 `0` | 与桌面端一致：文案全部精确匹配，点击不弹浏览器权限申请窗 | **通过** |
| 3. 普通浏览器端通知零回归（无 `window.jianqiaoDesktop`） | `Notification.permission === 'granted'` 下后台 SSE 推送正常构造 **`web_notifications_constructed = 1`**；设置页保持「`已开启` / `系统弹窗消息通知已开启`」 | 同左：`web_notifications_constructed = 1`，设置页保持「`已开启` / `系统弹窗消息通知已开启`」 | **通过** |
| 4. `v2.5.12` 缓存与 `v2.5.10` 核心功能全回归 | IndexedDB `after_id` 增量同步、上滑本地优先零 `before_id` 远端请求、图片缓存回退、文件零预拉取与按需下载「已缓存」、登录窄窗 `setWindowMode`、全局 `Ctrl+V`、ChoiceCard、`JianqiaoEmoji` 加载、管理员复制 URL、`/logo.png` 与暗色主题零溢出全部通过 | 上述全量回归项（含移动端多房间进退与暗色无溢出）全部通过，零报错 | **通过** |

> **附带非阻塞测试记录**：在空本地缓存首次登录停留在房间 A 时，若未点开过的房间 B 先收到一条后台 SSE 新消息，`ChatShellApp` 调用 `chatCache.appendMessage` 会使房间 B 提前具备 `maxServerId > 0` 与 `hasMoreHistory: false`，后续首次打开房间 B 会走 `after_id` 增量同步而跳过首次 `limit=30` 历史拉取；已反馈 PM 作为后续版本评估优化项，不阻塞本次 `v2.5.13` 发版。

---

## 四、官方 Release `v2.5.13` Windows 产物验签与通道说明

- **工作流与状态**：`workflow run release.yml` Run [`48066167701`](https://github.com/AI-BBM/jianqiao/actions/runs/48066167701)（job `147476658038`，耗时 `3m55s`，发布于 `2026-12-08T13:08:11Z`，`isDraft=false`, `isPrerelease=false`）。
- **Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.13

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-desktop.exe` | **`122526150`** | `a02540b2d025e55d92f220f1a1b090ccf748662c91737b78325838463d2cbcf5` | 本地完整落盘实测，与 `SHA256SUMS.txt`、`desktop-version.json` 100% 一致 |
| `webchat-desktop.exe` | `122526150` | `a02540b2d025e55d92f220f1a1b090ccf748662c91737b78325838463d2cbcf5` | GitHub Release 兼容别名（Release API `size` 与 `digest` 与 `jianqiao-desktop.exe` 一致） |
| `desktop-version.json` | `466` | `f3ed06b393a5ae18d7284a77c55814cdcf93f0bb99b87a42bcb377b9c2d579ec` | `version="2.5.13"`、`min_supported_version="1.0.0"`、`download_url` 指向 `v2.5.13` |
| `SHA256SUMS.txt` | `260` | `1f4fc335ff9439a1506377ba33e314ecc19b4392f4bd7d57ac7fef42406d9da7` | 收录发布二进制精确摘要 |
| `android-version.json` / `jianqiao-android.apk` | `485` / `1648398` | `61a23bf8...` / `6c0b7c5e22c0fbe00e8101f5256cab87ddbd06520cd0d84912daad2102d7306b` | Release 沿用 `v2.5.11`（`version_code=31`）；**按红线本次不升级国内 Android OSS 与线上版本通道** |

### Windows 安装包 PE `VersionInfo` 实测
- `ProductName`: `舰桥 (Jianqiao Desktop)`
- `FileDescription`: `Jianqiao Desktop Client`
- `FileVersion`: `2.5.13`
- `ProductVersion`: `2.5.13`
- `CompanyName`: `AI-BBM`
- `LegalCopyright`: `Copyright (c) 2026 AI-BBM Contributors`
- `OriginalFilename`: `jianqiao-desktop.exe`

---

## 五、放行上线汇总（Web + Windows `v2.5.13`，Android 维持 `v2.5.11`）

- **Web 网页端**：部署第二节清单对应 `web/dist/`（Commit `3e97b9262acca4e96b9b826a53ed04b23b8c066c`）至 `https://chat.aibbm.cn`。
- **Windows 桌面端 OSS 与更新通道**：升级至 `jianqiao-desktop.exe`（`122526150` bytes / SHA-256 `a02540b2d025e55d92f220f1a1b090ccf748662c91737b78325838463d2cbcf5`，`version="2.5.13"` / `min_supported_version="1.0.0"`）。
- **Windows `release_notes`**：`Windows 桌面端新消息取消右下角系统 Toast 弹窗，改为微信同款系统托盘图标闪动 + 任务栏高亮闪烁提醒，聚焦或点击托盘唤起窗口后自动停止闪动`
- **Android 通道红线**：**本次严禁升级 Android**，国内 Android OSS 与 `/api/client/version` 中 Android 严格维持 `v2.5.11`（`version_code=31` / SHA-256 `6c0b7c5e22c0fbe00e8101f5256cab87ddbd06520cd0d84912daad2102d7306b`）不变。
