# 舰桥（jianqiao）Web 端热更与 Windows 桌面端 v2.5.20 全链路验收及发版报告

- **关联需求与交付**：
  - 开发 Issue：[#240](https://github.com/AI-BBM/jianqiao/issues/240) / PR：[#241](https://github.com/AI-BBM/jianqiao/pull/241)（`feat(video): add web floating player and desktop v2.5.20 native video window`）
  - QA 验收与发版单：[#242](https://github.com/AI-BBM/jianqiao/issues/242)
- **统一验收基线**：`origin/main` commit `afe0ba23930371761fbe813dba757a045dcde025`
- **验收环境隔离**：独立 QA worktree（`D:\AI-BBM\jianqiao\jianqiao-qa-issue242`），分支 `qa/issue-242-video-window`
- **Release 版本与上线范围红线**：
  - **全新 Release Tag**：[`v2.5.20`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.20)（GitHub Actions Release Run [`48307469863`](https://github.com/AI-BBM/jianqiao/actions/runs/48307469863)，严格不复用并覆盖历史 `v2.5.15` ~ `v2.5.19`）
  - **本次放行范围**：**Web 端热更（`web/dist/` 共 9 个文件，含 `sw.js`）+ Windows 桌面端 `v2.5.20`（`jianqiao-desktop.exe`）**
  - **Android 通道红线**：**生产 Android 客户端严格维持既有 `v2.5.16`（`versionCode = 36` / Release `v2.5.19`）不动**，切勿将生产 Android APK 替换为 Release `v2.5.20` 附带的 `.apk`。
- **验收结论**：**通过（PASS）**——已完成全量代码审计、安全合规扫描、三端本地单测构建、GitHub Actions 三端 CI 与 Release 流水线核验、Web 生产包 6 套 Playwright 多视口实机仿真，以及 Release `v2.5.20` `jianqiao-desktop.exe` 独立下载与 PE/签名/SHA-256 验签，建议正式放行 Web 热更与 Windows `v2.5.20` 上线。

---

## 一、CI 与发布流水线核验

| 检查项 | 流水线 / Run ID | 状态与实测详情 |
| :--- | :--- | :--- |
| PR #241 CI 检查 | [Run 48306823286](https://github.com/AI-BBM/jianqiao/actions/runs/48306823286) | `completed / success`（1m32s） |
| `main@afe0ba2` 三端 CI（Web / Desktop / Android） | [Run 48307161341](https://github.com/AI-BBM/jianqiao/actions/runs/48307161341) | 3 个 Job 全部 `completed / success`（1m27s：`Windows Desktop` 1m22s ID `148314471818`、`Web Frontend` 14s ID `148314472248`、`Android Client` 1m8s ID `148314472299`） |
| 官方 Release `v2.5.20` 构建与发布 | [Run 48307469863](https://github.com/AI-BBM/jianqiao/actions/runs/48307469863) | `completed / success`（4m50s；Job `Build, Sign, and Publish Release (Windows & Android)` 4m44s ID `148315575310`） |

---

## 二、代码审计与安全红线复核

1. **Windows Electron 桌面端（`desktop/`，`v2.5.20`）**：
   - `desktop/src/video-player-window.js`：
     - `buildVideoPlayerUrl` 先校验 `normalizeHttpOrigin(getAllowedOrigin())`，再通过 `mediaCacheMod.isValidCacheId`（`SAFE_CACHE_ID_RE = /^[A-Za-z0-9][A-Za-z0-9._-]{0,255}$/`）严格校验 `roomToken` 与 `attachmentId`，`sanitizeVideoFileName` 过滤控制字符并截断至 `120` 字符，强制构建同源 `${origin}/app?video_window=1&room=...&att=...&name=...`，绝不接受渲染进程传入任意 URL。
     - `createVideoPlayerWindowManager` 创建独立顶层 `BrowserWindow`（不设 `parent`、不设 `modal`，支持拖出主窗口与跨显示器移动；默认 `960×640`、最小 `480×340` 并按 `computeVideoWindowBounds` 钳制在主窗所在屏幕 `workArea`；`resizable` / `minimizable` / `maximizable` / `fullscreenable` 全开、`autoHideMenuBar: true`、`backgroundColor: '#0b0e14'`）。
     - 启用严格沙箱隔离：`contextIsolation: true`、`nodeIntegration: false`、`sandbox: true`、`webSecurity: true`；`setWindowOpenHandler` 对安全外链交由 `openExternalSafely` 后一律返回 `{ action: 'deny' }`；`will-navigate` 仅放行 `isAllowedVideoNavigationUrl(url, getAllowedOrigin())`；单窗口复用与切换逻辑完备（同视频恢复聚焦不重载，切换视频平滑重载新地址）。
   - `desktop/src/main.js` & `desktop/src/preload.js` & `desktop/package.json`：
     - `desktop/package.json` 版本号与 `desktop/src/preload.js` 回退版本一致为 `2.5.20`。
     - `jianqiao:open-video-player` 强制 `isTrustedMainSender(event)`；`jianqiao:set-video-always-on-top` 与 `jianqiao:close-video-player` 强制 `isTrustedVideoSender(event)`（校验 `event.sender === videoWindow.webContents` 且发送者 URL 匹配 `isAllowedVideoNavigationUrl`）；`jianqiao:open-or-download-attachment` 校验 `isTrustedAttachmentSender(event)`（允许主窗或受信任独立视频窗直接下载原视频）；`before-quit` 调用 `videoPlayerManager.dispose()` 彻底释放销毁。
2. **Web 独立前端（`web/`）**：
   - `web/src/utils/videoPlayer.js`：`parseStandaloneVideoRoute` 严格校验 `route.name === 'app'`、`video_window === '1'` 且 `isSafeVideoId(roomToken)` / `isSafeVideoId(attachmentId)`（拦截 `..`、`/`、`\`、`\0` 与越界字符）；`computeInitialFloatingRect`、`clampFloatingRect`、`applyFloatingDrag`、`applyFloatingResize`（限宽 `440~1080`、限高 `320~720`、边缘留白 `8px`）保障拖拽缩放边界；`openVideoWithDesktopFallback` 优先调用 `window.jianqiaoDesktop.openVideoPlayer`，并在返回非 `{ ok: true }` 或抛异常时无缝降级 Web 浮窗。
   - `web/src/App.vue`：当 `standaloneVideoParams` 有效时直接渲染 `<VideoPlayerWindow mode="standalone" ... />` 并设置 `data-page="video-player"`，严禁挂载 `<ChatShellApp />`，从源头避免冗余 `/api/*/events` SSE 连接或重复通知。
   - `web/src/components/ChatWorkspace.vue` & `web/src/components/VideoPlayerWindow.vue` & `web/src/styles/legacy.css`：气泡内用 `.msg-video-card`（静音 `preload="metadata"` 封面 `<video>`、居中播放按钮、时长角标与文件名，解码异常退回精致底板）替换原内联 `<video controls>`；`floating` 模式支持非阻断（`aria-modal="false"`）边看边聊、标题栏拖拽与双击最大化/还原、8 向边框/角点缩放、倍速（`0.75x`~`2x`）、浏览器全屏、下载原视频、键盘快捷键（`Space` / 方向键 / `Esc`）与 `message_deleted` 自动关闭；`≤768px` 自动切换全屏紧凑模式 `.is-compact`（`aria-modal="true"`）；`standalone` 模式提供 `#videoPinBtn` 置顶联动与独立关闭。
3. **Android 零改动与敏感信息扫描**：
   - `git diff origin/main~1..origin/main -- android/` 为空（零改动），`android/app/build.gradle.kts` 维持 `versionCode = 36`、`versionName = "2.5.16"`。
   - 针对 `web/src/`、`desktop/src/` 与生产构建 `web/dist/` 执行敏感凭证、海外 CDN 与内部协作总线关键字扫描，均零命中（`SRC_SEC_EXIT=1`、`DIST_SEC_EXIT=1`）。

---

## 三、三端本地单元测试与生产构建实测

| 端别 | 执行命令 | 实测结果 |
| :--- | :--- | :--- |
| **Web（Vitest + Vite `v6.4.6`）** | `cd web && npm test && npm run build` | **28 个测试文件 `173/173` 全部通过**（耗时 `2.00s`，含新增 `test/video-player.test.js` 7 条）；`vite build` 耗时 `1.41s`（153 模块）产出 `web/dist/` 共 9 个文件（含 `sw.js`） |
| **Desktop（Node Test Runner & Electron）** | `cd desktop && npm test`、`npx --no-install electron . --version` | **`43/43` 全部通过**（`fail=0 / skipped=0`，`281.0897ms`，含新增 `test/video-player-window.test.js` 5 条）；`electron . --version` 输出 `2.5.20` |
| **Android（Gradle + JUnit + Debug APK）** | `$env:ANDROID_HOME="C:\Users\hxx\AppData\Local\Android\Sdk"; cd android && .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` | `BUILD SUCCESSFUL in 8s`；JUnit XML 统计 **`suites=25 tests=150 fail=0 err=0 skip=0`** |

---

## 四、Web 生产包（`web/dist/`）Playwright 多视口全回归验证

基于本次构建的 `D:\AI-BBM\jianqiao\jianqiao-qa-issue242\web\dist` 托管本地 HTTP 与 Range 视频流服务，运行 6 套端到端 Playwright 验证脚本，全部通过（`ALL_PW_EXIT=0`）：

1. **`verify_issue242_full.py`（Issue #240 / #242 专项全验证，`EXIT=0`）**：
   - `PASS pc floating player (drag/resize/maximize/rate/download/Esc/message_deleted close, 0 errors)`：`1280×800` 下验证气泡渲染 `.msg-video-card`（零内联 `<video controls>`）及 `00:02` 时长角标；点开非阻断 `#videoPlayerWindow.is-floating`（`aria-modal="false"`），开启状态下可在 `#msgInput` 正常输入；实测标题栏拖拽移动、`is-se` 角点缩放、`#videoMaximizeBtn` 最大化与还原、`1.5x` 倍速、`#videoDownloadBtn`（`?download=1`）、`Esc` 关闭及推送 `event: message_deleted` 自动关闭浮窗；视口零溢出，0 错误。
   - `PASS desktop bridge openVideoPlayer + {ok:false}/throw fallback (0 errors)`：注入 `window.jianqiaoDesktop.openVideoPlayer` 验证调用 `{ roomToken: "room_1", attachmentId: "att_vid1", fileName: "product-demo.webm" }` 且不弹 Web 浮窗；模拟返回 `{ ok: false }` 及抛出异常时均自动降级开启 `#videoPlayerWindow.is-floating`，0 错误。
   - `PASS standalone /app?video_window=1 zero-SSE, alwaysOnTop, invalid param guard (0 errors)`：`960×640` 访问 `/app?video_window=1&room=room_1&att=att_vid1&name=product-demo.webm` 确认挂载 `#videoPlayerWindow.is-standalone`（`data-page="video-player"`）、零 `#chatApp`/`.sidebar` 且 **0 条 `/api/*/events` SSE 请求**；验证 `#videoPinBtn` 切换「已置顶」、`2x` 倍速与 `#videoCloseBtn` 调 `closeVideoPlayerWindow`；访问 `room=..%2Fevil`、`att=bad/path` 与缺参 URL 均安全拒载，0 错误。
   - `PASS mobile compact 390x844 dark fullscreen player + landing / (0 errors)`：`390×844` 深色模式下验证官网 `/`、聊天室及点击视频卡片弹出全屏 `.is-compact`（`aria-modal="true"`、无最大化/缩放手柄），双视口零横向/外层溢出，0 错误。
2. **既有核心特性全回归（全部 `EXIT=0`）**：
   - `verify_issue238_full.py`（#236 成员端类型徽章、OSS 预签名 PUT 零附带与客户隔离）：`ALL_PLAYWRIGHT_ISSUE238_CHECKS_PASSED`（0 errors）。
   - `verify_issue234_full.py`（#232 管理员隐身模式 `admin_only` 与单条删除 + IndexedDB 抹除）：`ALL_PLAYWRIGHT_ISSUE234_CHECKS_PASSED`（0 errors）。
   - `verify_issue230_full.py`（#228 系统消息静默、零未读/推送与方案 C）：`ALL_PLAYWRIGHT_ISSUE230_CHECKS_PASSED`（0 errors）。
   - `verify_issue226_full.py`（#224 方案 C 项目助手已读与多题选择题卡片）：`ALL_PLAYWRIGHT_ISSUE226_CHECKS_PASSED`（0 errors）。
   - `verify_issue226_regression.py`（全链路基础回归：登录、搜索、引用、语音、大文件直传/413、离线冷启动、热刷新等）：`ALL_REGRESSION_CHECKS_PASSED`。

---

## 五、生产发布产物精确交付清单与 Windows 安装包独立验签

### 1. Web 热更构建清单（`web/dist/` 全部 9 个文件，含 `sw.js`）

| 相对路径 | 精确字节数 (Bytes) | 64 位 SHA-256 摘要（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-DLJ3JNlS.js` | `492075` | `5960f8188809e07ee220df01eab518a2d47df31b3550f628c680cf2eff0d4d3e` |
| `assets/index-DNXvUa5w.css` | `104053` | `880d79d00635c511ba7868c17e78f98a8d586af3417f1891a867b4af021c1e29` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `d55765de13843fee674c56474ee31c050c78b3682e3e51b27d6d4bd0389388f6` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |
| `sw.js` | `7195` | `03eeb5bd20336c438d87a69e9c6692afe00ae07b4168b3d1cef314cf6651d5e5` |

### 2. Windows 桌面端正式安装包核验（Release `v2.5.20`）

- **GitHub Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.20
- **官方下载地址**：https://github.com/AI-BBM/jianqiao/releases/download/v2.5.20/jianqiao-desktop.exe

| 产物文件名 | 精确字节数 (Bytes) | 64 位 SHA-256 摘要（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-desktop.exe` | **`122530864`** | `def219705db92bc6dc2761cd7c51fbdead2f9706a04eaf41ed3b72597fc233d7` | 完整下载落盘实测，与 `desktop-version.json`、`SHA256SUMS.txt` 及 Release API 摘要 100% 一致 |
| `webchat-desktop.exe` | `122530864` | `def219705db92bc6dc2761cd7c51fbdead2f9706a04eaf41ed3b72597fc233d7` | Release 兼容别名（Release API `size` / `digest` 与 `SHA256SUMS.txt` 一致） |
| `desktop-version.json` | `372` | `a7214322232d03836475732b89f50d2bb5288179d3e0f9ecf40052a04e1e0993` | `version: "2.5.20"`、`min_supported_version: "1.0.0"`、`download_url` 指向 `v2.5.20/jianqiao-desktop.exe`、`release_notes: "Jianqiao (舰桥) Windows Desktop v2.5.20 & Web draggable/resizable floating video player release."` |
| `SHA256SUMS.txt` | `260` | `b5fdb12fd5c719a2b9fc8fd0bafa89cef8ecc3220584675ba4059140d5a9084d` | 完整校验和清单与各资产实测一致 |

#### PE `VersionInfo` 与 Authenticode 签名实测
- **`FileVersion`**：`2.5.20`
- **`ProductVersion`**：`2.5.20`
- **`ProductName`**：`舰桥 (Jianqiao Desktop)`
- **`FileDescription`**：`Jianqiao Desktop Client`
- **`OriginalFilename`**：`jianqiao-desktop.exe`
- **`CompanyName`**：`AI-BBM`
- **`LegalCopyright`**：`Copyright (c) 2026 AI-BBM Contributors`
- **`Language`**：`英语(美国)`
- **`Authenticode Status`**：`NotSigned`（符合 Release 说明：`Unsigned open-source release`，SignPath 代码签名流水线已预接 `.github/workflows/release.yml`，待后续配置机构凭据后自动启用）
- **Android 通道提醒**：Release `v2.5.20` 同时附带流水线共跑的 `jianqiao-android.apk`（`1672974` bytes / `SHA-256: d87faf19065f25bb8ac5759e5273f3c358a7054390fe18ae429f410cb74cced9`），但**生产 Android 端严格保持既定 `v2.5.16`（`versionCode=36` / Release `v2.5.19`）不动，本次严禁覆盖替换**。

---

## 六、上线放行结论

**PASS（建议正式发布 Web 端热更与 Windows 桌面端 `v2.5.20`，Android 生产维持 `v2.5.16 / versionCode=36` 不动）**。全部代码审计、安全合规、三端单测构建、Playwright 多视口全回归及 `v2.5.20` 安装包 PE/SHA-256 独立验签均已通过，无任何阻塞缺陷。
