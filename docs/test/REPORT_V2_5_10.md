# 舰桥（jianqiao）Windows 桌面端 v2.5.10 与网页端联动联合发版及验收报告

- **关联需求与发版单**：[Issue #166](https://github.com/AI-BBM/jianqiao/issues/166)（[PR #167](https://github.com/AI-BBM/jianqiao/pull/167)，commit `60082501fc588c0da3784758705dc95f977b81db`）/ **本单**：[Issue #168](https://github.com/AI-BBM/jianqiao/issues/168)
- **统一验收基线**：`origin/main` commit `60082501fc588c0da3784758705dc95f977b81db`
- **Release 版本**：[`v2.5.10`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.10)（GitHub Actions Release Run [`47992193739`](https://github.com/AI-BBM/jianqiao/actions/runs/47992193739)，Windows 桌面端升级至 `v2.5.10`；Android 通道维持现网 `v2.5.9 / version_code = 30` 不动）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **验收结论**：**通过（PASS，已第一时间回报 PM 放行同步上线 `https://chat.aibbm.cn` 网页端与国内 Windows 桌面端 OSS，Android 严格保持 `v2.5.9` 不动）**——在 `origin/main@60082501fc588c0da3784758705dc95f977b81db` 隔离 worktree 完成源码静态审计与安全红线复核：桌面端 `window-mode.js` 根治 `/app`（及 `/`）SPA 加载空窗期误切 `MODE_MAIN` 撑宽根因并稳守居中 `430×590` 登录窄窗，配合 `main.js`（`setResizable(false)` / `setMaximizable(false)` + `MutationObserver` 60ms 防抖）、`desktop-styles.js`（`.app-entry-card` `max-width: 430px !important; margin: 0 auto !important;` 防拉扁）与 Web `ChatShellApp.vue` 实现登录/登出窄宽双保险无缝切换；`screenshot-renderer.js` 与 `screenshot-controller.js` 改用纯 ASCII PNG DataURL 传输、写入系统剪贴板后 `readImage()` 验真 + 40ms×3 次占锁重试与 `setImmediate` 延后销毁遮罩并派发 `jianqiao:screenshot-copied` 自动聚焦输入框，联动 `preload.js`、`clipboard.js` 与 `ChatWorkspace.vue` 实现聊天室离焦全局 `Ctrl+V`（兼容 `items`、`files`、`readClipboardImage()` 与菜单 `onPasteRequested`）无感贴图且零误伤搜索框与纯文本粘贴。Desktop **`27/27`**（`electron --version` 返回 `2.5.10`）与 Web Vitest **15 文件 `83/83`** 全绿，三端 CI（Run [`47991240501`](https://github.com/AI-BBM/jianqiao/actions/runs/47991240501)）全绿；Playwright 基于生产 `web/dist/` 在 `1280×800` 与 `390×844` 双视口全场景实测全过；官方 Release `v2.5.10` Windows 安装包 `jianqiao-desktop.exe`（**`122520158` bytes**）校验 SHA-256、PE `VersionInfo`（`2.5.10`）与 `SHA256SUMS.txt` / `desktop-version.json` 100% 一致。

---

## 一、源码审计、单测、安全红线与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 桌面端与网页端源码静态审计 | `desktop/src/{window-mode,main,preload,desktop-styles,screenshot-controller,screenshot-renderer}.js`、`web/src/{utils/clipboard.js,components/ChatShellApp.vue,components/ChatWorkspace.vue}` | **通过** | 1) `/app`（及 `/`）`hasLoginCard=false && hasChatWorkspace=false` 稳定返回 `MODE_LOGIN`（`430×590`）；`login` 态锁定 `setResizable(false)`/`setMaximizable(false)` 且 `.app-entry-card` 锁定 `430px` 居中；`isTrustedMainSender` 严格校验同源主窗口；`MutationObserver` 60ms 防抖与 `ChatShellApp` `watch([bootstrapping, authenticated])` 形成双保险；<br>2) `renderCroppedPngPayload` 优先纯 ASCII PNG DataURL，`writeImageToClipboardWithRetry` 执行 `readImage()` 验真与 40ms×3 次重试，`setImmediate` 延后销毁遮罩后再发送 `jianqiao:screenshot-copied`；`ChatWorkspace` 在 `!isForeignEditableTarget` 下同时覆盖 `paste`（`items`/`files`）、`Control+v` 与 `onPasteRequested` 兜底且保留 `#msgInput` 纯文本原生粘贴 |
| 安全与保密红线扫描 | `git grep -n "cn\.aibbm\.webchat"` + `git grep -niE`（`desktop/src/`、`web/src/`、`web/dist/`） | **通过** | `OLD_PKG_EXIT=1`（旧包名零残留）；`SEC_GREP_EXIT=1`（零海外 CDN、零密钥/OSS 硬编码、零内部协作总线或模型名称泄漏） |
| Desktop 单元测试与二进制冒烟 | `cd desktop && npm ci && npm test` & `.\node_modules\.bin\electron.cmd . --version` | **通过** | `node --test test/*.test.js` **`27/27`** 全绿（`fail 0 / skipped 0`，`199.0614ms`，含 `window-mode.test.js` 对 `version="2.5.10"`、`jianqiao.ico` 7 档尺寸及 `screenshot.test.js` 剪贴板重试测试）；Electron CLI `--version` 输出 `2.5.10`（`ELECTRON_VER_EXIT=0`） |
| Web 单元测试与生产构建 | `cd web && npm ci && npm test && npm run build` | **通过** | Vitest **15 文件 `83/83`** 全绿（`1.70s`，含新增 `test/clipboard-and-desktop.test.js` 7 项）；`vite v6.4.6` 耗时 `1.20s` 输出 `web/dist/` 共 8 个生产文件（详表见第二节） |
| GitHub Actions 三端 CI | `main@6008250` CI Run [`47991240501`](https://github.com/AI-BBM/jianqiao/actions/runs/47991240501) | **通过** | `Web Frontend`（14s）、`Android Client`（1m45s）、`Windows Desktop`（1m45s）全部 `completed / success` |

---

## 二、`web/dist/` 生产构建全文件清单（部署 `https://chat.aibbm.cn`）

- **构建基线**：`origin/main` `60082501fc588c0da3784758705dc95f977b81db`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-0Ux73NKp.js` | `390754` | `1e98628c03d0d387127d7a537b3c7bf6f648bb75c0f66cae513e006f55e58a87` |
| `assets/index-BzWjiJnf.css` | `82156` | `2a6883784b4b997ab2176250c4ce6dac8503510324b50c1ed59a84fabb15841f` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `6f2057866824ba54cc0514b438b28350ff65aa99af86636f8a8e9852b16ad551` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |

---

## 三、Playwright 真实浏览器双视口实测记录（基于生产 `web/dist/`）

在本地 `127.0.0.1:49958` 托管生产 `web/dist/`，注入模拟 `window.jianqiaoDesktop` 桥接，于桌面宽屏 **`1280×800`** 与移动竖屏 **`390×844`** 实测全场景（`E2E_EXIT=0`），双端均实现 **`externalRequests = []`**、**`unexpectedHttpErrors = []`**、**`unexpectedConsoleErrors = []`**、**`pageErrors = []`**（仅未登录探测产生预期内的 `expectedAuthProbe401Count = 5`）：

| 验证场景 | 桌面端 `1280×800` 实测结果 | 移动端 `390×844` 实测结果 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. 桌面端窗口模式全生命周期同步 | `/app` 加载及未登录 `modesBeforeLogin = ["login", "login"]`；SMS 登录成功切为 `["login", "login", "login", "main"]`；登出回调 `["login", "login", "login", "main", "login"]`；登录页 `/logo.png` `256×256`（`overflow=false`） | 窗口模式切换轨迹与桌面端完全一致（登录前稳守 `login`、登录后切 `main`、登出回 `login`），登录卡片 `/logo.png` `256×256`、`overflow=false` | **通过** |
| 2. `onScreenshotCopied` 自动聚焦与提示 | 焦点在 `#msgList` 时触发回调后 `document.activeElement.id === "msgInput"`，弹出 Toast「`截图已复制到剪贴板，按 Ctrl+V 粘贴发送`」 | 焦点自动切回 `#msgInput` 并弹出同一 Toast 提示 | **通过** |
| 3. 焦点离框全局贴图（4 种路径） | 焦点离开 `#msgInput` 后依次验证：`clipboardData.items`（1）、`clipboardData.files` 空文件名（2，自动命名 `screenshot-20261207-211800.png`）、真实 `Control+v` 触发 `readClipboardImage()`（3）、`onPasteRequested` 触发 `readClipboardImage()`（4），`stepUploadCounts = [1, 2, 3, 4]`（`readClipboardCalls = 2`，均上传 `69` B PNG） | 4 种路径全部上传成功，`stepUploadCounts = [1, 2, 3, 4]`（`readClipboardCalls = 2`，均上传 `69` B PNG） | **通过** |
| 4. 外来编辑框防劫持 & 纯文本零干扰 | 聚焦真实 `#sidebarSearch` 粘贴图片：`defaultPrevented=false`、`uploadCountUnchanged=true`；聚焦 `#msgInput` 粘贴纯文本：`defaultPrevented=false`、`readClipboardCalled=false`、`uploadCountUnchanged=true` | 聚焦外来输入控件（`qaForeignInput`）粘贴图片：`defaultPrevented=false`、`uploadCountUnchanged=true`；`#msgInput` 纯文本粘贴零干扰 | **通过** |
| 5. 既有核心能力全回归 | `/logo.png`（`173908` B）、`/favicon.ico`（`11433` B）、`/apple-touch-icon.png`（`76800` B）全 `200`；官网 `/` 2 处 Logo `256×256`（`overflow=false`）；`choiceAnswered=true`、`jianqiaoEmojiLoaded=true`、`adminCopyUrlMatch=true`、`historyEndTipVisible=true`、`pinnedSseGap=0`、`chatDarkOverflow=false` | 上述全部既有能力、暗色主题（`chatDarkOverflow=false`）与图标加载与桌面端一致全绿通过，零错误 | **通过** |

---

## 四、官方 Release `v2.5.10` Windows 产物验签与通道说明

- **工作流与状态**：`workflow run release.yml` Run [`47992193739`](https://github.com/AI-BBM/jianqiao/actions/runs/47992193739)（job `147226852708`，耗时 `3m33s`，发布于 `2026-12-08T05:14:14Z`，`isDraft=false`, `isPrerelease=false`）。
- **Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.10

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-desktop.exe` | **`122520158`** | `9f8c132d238d42aa2346ab355572755e5306b5c283a381d68d34354427418c0e` | 本地完整落盘实测，与 `SHA256SUMS.txt`、`desktop-version.json` 100% 一致 |
| `webchat-desktop.exe` | `122520158` | `9f8c132d238d42aa2346ab355572755e5306b5c283a381d68d34354427418c0e` | GitHub Release 兼容别名，字节数与摘要与 `jianqiao-desktop.exe` 一致 |
| `desktop-version.json` | `503` | `a5795f659d13e147ebfcdb243fe9af3de4607aebf3a5194806898341a94c14e7` | `version="2.5.10"`、`min_supported_version="1.0.0"`、`download_url` 指向 `v2.5.10` |
| `SHA256SUMS.txt` | `260` | `5ba2871e9f202294bda3028b6a0f43440f12e4e00a92a1ffa29386e9bda142dd` | 收录双端二进制精确摘要 |
| `android-version.json` / `jianqiao-android.apk` | `521` / `1648398` | `b29178e5...` / `eb730b616ebb7dd788f9be37a014b619dd4cb7d17ca971d7ea5f73493b2802e3` | Release 沿用 `v2.5.9`（`version_code=30`）；**按红线本次不升级国内 Android OSS 与线上版本通道** |

### Windows 安装包 PE `VersionInfo` 实测
- `ProductName`: `舰桥 (Jianqiao Desktop)`
- `FileDescription`: `Jianqiao Desktop Client`
- `FileVersion`: `2.5.10`
- `ProductVersion`: `2.5.10`
- `CompanyName`: `AI-BBM`
- `LegalCopyright`: `Copyright (c) 2026 AI-BBM Contributors`
- `OriginalFilename`: `jianqiao-desktop.exe`

---

## 五、放行上线汇总（Web + Windows `v2.5.10`，Android 维持 `v2.5.9`）

- **Web 网页端**：部署第二节清单对应 `web/dist/`（Commit `60082501fc588c0da3784758705dc95f977b81db`）至 `https://chat.aibbm.cn`。
- **Windows 桌面端 OSS 与更新通道**：升级至 `jianqiao-desktop.exe`（`122520158` bytes / SHA-256 `9f8c132d238d42aa2346ab355572755e5306b5c283a381d68d34354427418c0e`，`version="2.5.10"` / `min_supported_version="1.0.0"`）。
- **Windows `release_notes`**：`修复 Windows 桌面端登录页窗口误撑宽屏（恢复微信同款 430×590 居中窄窗，登录后自动展开宽屏），并全面加固 Alt+A 截图写入系统剪贴板与聊天室任意位置 Ctrl+V 无感贴图体验`
- **Android 通道红线**：**本次严禁升级 Android**，国内 Android OSS 与 `/api/client/version` 中 Android 严格维持 `v2.5.9`（`version_code=30` / SHA-256 `eb730b616ebb7dd788f9be37a014b619dd4cb7d17ca971d7ea5f73493b2802e3`）不变。
