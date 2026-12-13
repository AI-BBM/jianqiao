# 舰桥（jianqiao）独立视频窗口冷启动隔离、防主页面劫持与桌面端 v2.5.22 加固 QA 验收报告

- **关联需求与交付**：
  - 开发 Issue：[#248](https://github.com/AI-BBM/jianqiao/issues/248) / PR：[#249](https://github.com/AI-BBM/jianqiao/pull/249)（`fix(video): isolate standalone video window boot, guard navigation, and harden playback (v2.5.22)`）
  - QA 验收单：[#250](https://github.com/AI-BBM/jianqiao/issues/250)（仅验收与测试文档归档，不执行任何生产部署操作）
- **统一验收基线**：`origin/main` 完整 commit `7640a4da64f5218addc598e592df2c93f2edad97`（Tag `v2.5.22^{commit}` 精确一致）
- **验收归档分支**：`qa/issue-250-v2.5.22-video-window`
- **Release 与上线范围核验**：
  - **官方 Release Tag**：[`v2.5.22`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.22)（发布时间 `2026-12-13T06:27:08Z`，GitHub Actions Release Run [`49076380813`](https://github.com/AI-BBM/jianqiao/actions/runs/49076380813)）
  - **线上 Web 热更新核验**：生产站点 `https://chat.aibbm.cn/app` 已同步生效，线上 `index.html`、JS、CSS 产物与本地 `main@7640a4d` 构建包 SHA-256 **100% 一致**（可立即拯救现网 `v2.5.20`/`v2.5.21` 桌面端与浏览器端）
  - **Windows 桌面端 `v2.5.22` 放行范围**：已完成官方 `jianqiao-desktop.exe` 独立下载与四方 SHA-256 / PE 验签；当前线上自更新接口 `/api/client/version?platform=desktop` 尚指向 `2.5.21`，建议红中按本放行结论同步切换桌面端分发至 `v2.5.22`
  - **Android 零改动红线**：`git diff 7640a4d~1..7640a4d -- android/` 为 **0 行**，`android/app/build.gradle.kts` 保持 `versionCode = 36` / `versionName = "2.5.16"`；当前线上 `/api/client/version?platform=android` 保持 `version_code = 36` / `version_name = "2.5.16"` 不动，切勿替换为 Release `v2.5.22` 附带 APK
- **验收结论**：**通过（PASS）**——全部代码与安全红线审计、三端 CI 与 Release 流水线、本地 `web` 175/175 单测与 Vite 构建、本地 `desktop` 44/44 单测与 `electron . --version`、真实 Electron `45.6.1` 六大核心场景 E2E 实机回归、线上 Web 产物 SHA-256 比对及官方 Release `v2.5.22` 四方验签全部通过，零阻塞缺陷，建议正式放行 Windows 桌面端 `v2.5.22` 上线。

---

## 一、CI 与发布流水线核验

| 检查项 | 流水线 / Run ID | 状态与实测详情 |
| :--- | :--- | :--- |
| PR #249 CI 检查（`fix/issue-248-video-player-window`） | [Run 49075782162](https://github.com/AI-BBM/jianqiao/actions/runs/49075782162) | 3 个 Job 全部 `completed / success`（`Web Frontend` ID `150959359077`、`Windows Desktop` ID `150959359008`、`Android Client` ID `150959358819`） |
| `main@7640a4d` 三端 CI（Web / Desktop / Android） | [Run 49075797737](https://github.com/AI-BBM/jianqiao/actions/runs/49075797737) | 3 个 Job 全部 `completed / success`（`Web Frontend` ID `150959412248`、`Windows Desktop` ID `150959412306`、`Android Client` ID `150959412141`） |
| 官方 Release `v2.5.22` 构建与发布 | [Run 49076380813](https://github.com/AI-BBM/jianqiao/actions/runs/49076380813) | `completed / success`（Job `Build, Sign, and Publish Release (Windows & Android)` ID `150961267282`，指向 `main@7640a4da64f5218addc598e592df2c93f2edad97`） |

---

## 二、代码审计与安全红线复核（基线 `main@7640a4d`）

本次变更共涉及 17 个文件（`+527 / -61`，`web/` 8 文件 + `desktop/` 9 文件，`android/` 0 文件），逐项审计结果如下：

1. **Web 端独立视频窗口冷启动隔离（根治主页面误挂载与路由劫持）**：
   - `web/src/main.js`：改为 `router.isReady().finally(() => { app.mount('#app'); })`，彻底消除 Vue Router `START_LOCATION` 首帧空路由误落入 `<ChatShellApp />` 的窗口期；同时通过 `parseStandaloneVideoLocation(window.location)` 识别独立视频窗并跳过 `registerOfflineServiceWorker()`，避免 SW 预热争抢首播带宽。
   - `web/src/utils/videoPlayer.js` & `web/src/App.vue`：新增 `parseStandaloneVideoLocation` 与 `resolveAppShellView`；`room` 与 `att` 参数经 `isSafeVideoId` 严格校验、`name` 经 `sanitizeVideoFileName` 剥离控制字符并截断 120 字符；当 `route.name` 为空时直接按 `location` 解析独立视频视图或停留 `pending`，绝不回退挂载 `ChatShellApp`。
   - `web/index.html`：首屏内联脚本识别 `/app?video_window=1&room=...&att=...`，冷启动即设置 `data-page="video-player"`、暗色背景与净化后的视频标题（`document.title` 仅作纯文本赋值，零 HTML 注入风险）。
   - `web/src/components/ChatShellApp.vue` & `web/src/components/ChatWorkspace.vue`：在 `ChatShellApp` 增加 `isUnmounted` 卸载守卫保护 `bootstrapSession`、`applyPostAuthLanding`、`openRoom`、`handleSessionExpired` 与 `checkWebAppUpdate` 全部异步回调，防止残余异步响应泄漏僵尸 SSE 或执行 `router.push('/r/...')`；`ChatWorkspace` 暴露 `hasOpenVideoPlayer()` 并在空闲检测中拦截视频播放期间的 Web 自动热更重载。
2. **Web 端播放加载态加固与超时容错（`web/src/components/VideoPlayerWindow.vue`）**：
   - 补全 `loadedmetadata` / `loadeddata` / `canplay` / `canplaythrough` / `playing` / `timeupdate` / `waiting` / `stalled` / `error` 事件监听，并在挂载/切源时即时检查 `isVideoElementReady(el)`（`readyState >= 2`）避免错过就绪事件；
   - 新增 `VIDEO_LOAD_TIMEOUT_MS`（`15000ms`）加载超时看门狗与 `classifyVideoMediaError`（覆盖超时与 `MediaError.code` `1~4` 精准中文报错），加载遮罩 `.vpw-overlay.is-loading` 设定 `pointer-events: none` 不阻断原生视频控件交互；
   - 自动播放受策略拦截时优雅停留在可手动播放态而不误报加载错误；桌面端报错态新增一键「本机播放器打开」（安全复用 `openOrDownloadAttachment({ mode: 'preview' })`）。
3. **Desktop 端主进程纵深防御（`desktop/src/video-player-window.js` & `desktop/src/main.js`）**：
   - `did-navigate-in-page` 与 `did-navigate` 监听非白名单 URL 时自动调用 `win.loadURL(currentUrl)` 拉回原视频页，且内置 `inPageGuardCount < 2` 循环熔断保护，杜绝无限重定向死锁；
   - `will-navigate` 改经 `navPolicy.evaluateNavigation(url, getAllowedOrigin())` 判定：仅第三方合规外链（`verdict.action === 'external'`）拉起系统浏览器，同源非视频 URL（如 `/app`、`/r/...`）静默拦截，杜绝外链绕过与误开浏览器；
   - `page-title-updated` 拦截不含 `舰桥视频播放` 的标题篡改（如被改为 `舰桥`）；复用单窗时自动检测 `drifted` 状态并自愈重载；
   - `desktop/src/main.js` 权限白名单补充 `'fullscreen'`，仍严格受 `allowedOrigin` 同源判定保护；`desktop/package.json`、`main.js`、`preload.js`、`video-player-window.js` 默认版本号一致为 `2.5.22`。
4. **安全与红线专项扫描**：
   - 对 17 个变更文件执行密钥、内部协作总线、凭据及新增 DOM XSS 注入点扫描：零凭据/总线泄露，新增代码零 `innerHTML` / `v-html` 注入风险（唯一既有匹配为 `ChatWorkspace.vue:1817` 经 `renderMarkdownSegment` 净化的既有代码行）。

---

## 三、本地自动化测试、构建与 Electron 版本核验

| 验证项 | 执行命令 / 运行环境 | 实测结果 |
| :--- | :--- | :--- |
| **Web 全量 Vitest 单测** | `cd web && npm.cmd test`（Node `v22.14.0` / npm `10.9.2`） | **28 文件 `175/175` 全部通过**（`Duration 2.12s`，含 `test/video-player.test.js` 9 项） |
| **Web 生产构建** | `cd web && npm.cmd run build`（Vite `v6.4.6`） | 构建成功（`1.54s`）：`dist/index.html` (`3350 B`)、`dist/assets/index-Z5ySubkx.js` (`495540 B`)、`dist/assets/index-C3VILOzV.css` (`104155 B`) |
| **Desktop 全量 Node Test 单测** | `cd desktop && npm.cmd test` | **`44/44` 全部通过**（`pass=44 / fail=0 / cancelled=0 / skipped=0`，`3443.93ms`，含真实 Win32 PowerShell 5.1 Subtest #31 与 `video-player-window.test.js` 5 项） |
| **Electron 版本命令行校验** | `cd desktop && npx.cmd --no-install electron . --version` | 实测输出 **`2.5.22`**（`exit=0`） |

---

## 四、真实 Electron `45.6.1` 独立视频窗口端到端实机验证

在本地搭建模拟已登录管理员态 HTTP 服务（完整暴露 `/api/admin/me`、`/api/admin/rooms`、`/api/admin/events` 及可解码视频、404 视频、悬挂超时视频接口），挂载真实 `web/dist/` 构建产物与 `desktop/src/video-player-window.js` 管理器，在真实 **Electron `45.6.1`** 进程中执行 6 大场景自动化回归，结果 **`6/6` 全部通过（`failed: []`，耗时 `34s`）**：

| 场景编号 | 验证目标 | 实机观测证据 | 结论 |
| :--- | :--- | :--- | :---: |
| **A. 冷启动隔离与起播** | 独立视频窗打开 `/app?video_window=1&room=room_huiben&att=vid_01&name=buai_kanshu_de_xiaohuli_karaoke_sample_v2.mp4` | `readyState = 4`、`currentTime = 0.15s`、窗口标题 `buai_kanshu_de_xiaohuli_karaoke_sample_v2.mp4 - 舰桥视频播放`、`totalRequests = 4`、`leakedRequests = 0`（零 `/api/admin/*`、零 `/sw.js`） | PASS |
| **B. 播放控制与切视频复用** | 进度拖动、暂停/继续、`1.5x` 倍速、置顶、下载、全屏权限及切换 `vid_02` | `targetSeek = 0.8 -> afterSeek = 0.8`、`pausedAfterPause = true -> pausedAfterResume = false`、`rateApplied = 1.5`、`pinOnText = "📌 已置顶"`、`dlHref = "/api/rooms/room_huiben/attachments/vid_01?download=1"`、同源 `fullscreen` 权限 `granted = true`、单窗切换 `/api/rooms/room_huiben/attachments/vid_02` 后流畅起播（`switchedCurrentTime = 0.16s`） | PASS |
| **C. 防漂移与防标题劫持** | 渲染层恶意注入 `history.pushState('/r/room_huiben')`、`document.title = '舰桥'` 与同源 `window.location.assign('/app')` | 主进程立即拉回 `.../app?video_window=1&room=room_huiben&att=vid_02&name=second_clip.mp4`；标题保持 `second_clip.mp4 - 舰桥视频播放`；同源跳链静默拦截且 `externalOpenedCount = 0` | PASS |
| **D1. 404/损坏视频容错** | 加载 404 视频附件 | 加载转圈立即解除（`hasLoadingOverlay = false`），展示精准中文报错「暂不支持该视频格式或访问已失效，请重试加载，或点击「下载」使用本机播放器打开。」及三按钮 `["重试加载", "本机播放器打开", "下载原视频"]` | PASS |
| **D2. 15s 加载超时看门狗** | 加载持续悬挂无响应的视频流 | 超时看门狗触发（`elapsedMs = 18942`），加载转圈解除（`hasLoadingOverlay = false`），展示超时中文提示及三按钮 `["重试加载", "本机播放器打开", "下载原视频"]` | PASS |
| **E. 官网与主工作台回归** | 访问 `/` 官网与 `/app` 主工作台 | `/` 正确呈现 `data-page="landing"`（标题 `舰桥 · 专注项目协作与交付的多端实时工作台`）；`/app` 正确恢复管理员会话跳转 `/r/room_huiben`（`data-page="app"`，标题 `舰桥`），零回归 | PASS |

---

## 五、线上生产 Web 与官方 Release `v2.5.22` 产物体检

### 1. 生产 Web（`https://chat.aibbm.cn`）与本地 `main@7640a4d` 构建包 SHA-256 比对

| 产物路径 | 精确字节数 (Bytes) | 本地 `web/dist/` SHA-256 | 线上 `https://chat.aibbm.cn` SHA-256 | 一致性 |
| :--- | ---: | :--- | :--- | :---: |
| `/app` (`index.html`) | `3350` | `214a66ddd6e33e95f1f654d7df5e039c292d7c37f34a9cf6b180f1b29ca8c43c` | `214a66ddd6e33e95f1f654d7df5e039c292d7c37f34a9cf6b180f1b29ca8c43c` | **100% 一致** |
| `/assets/index-Z5ySubkx.js` | `495540` | `6f99d9f2ddd7b34cc44d478baf87e622fb020716b53a388c8baf6aa586bc99d1` | `6f99d9f2ddd7b34cc44d478baf87e622fb020716b53a388c8baf6aa586bc99d1` | **100% 一致** |
| `/assets/index-C3VILOzV.css` | `104155` | `61ba4387e954e2f1c7d0eaa4d289d24b0790b13017dc3b5ca5df6831f2a87915` | `61ba4387e954e2f1c7d0eaa4d289d24b0790b13017dc3b5ca5df6831f2a87915` | **100% 一致** |

### 2. 官方 Release `v2.5.22` 产物独立下载与四方 SHA-256 验签

- **GitHub Release**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.22（`draft=false`, `prerelease=false`, `published_at=2026-12-13T06:27:08Z`, `v2.5.22^{commit}=7640a4da64f5218addc598e592df2c93f2edad97`）

| 产物文件名 | 精确字节数 (Bytes) | 64 位 SHA-256 摘要（小写） | 四方一致性核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-desktop.exe` | **`122531806`** | `013cd55d2d035955a830206015d13fce76cdc68db864e71c73017d29f91da60c` | 独立完整下载落盘实测，与 `desktop-version.json`、`SHA256SUMS.txt`、GitHub Release API `digest` 四方 100% 一致 |
| `webchat-desktop.exe` | `122531806` | `013cd55d2d035955a830206015d13fce76cdc68db864e71c73017d29f91da60c` | Release 兼容别名（API `size` / `digest` 与 `SHA256SUMS.txt` 100% 一致） |
| `desktop-version.json` | `364` | `24963b381cdaa5d5d5d80818e7dd6e0658a95be41aa1420a8409f184caa0b616` | `version: "2.5.22"`、`min_supported_version: "1.0.0"`、`download_url` 指向 `v2.5.22/jianqiao-desktop.exe`、`sha256` 精确匹配 |
| `SHA256SUMS.txt` | `260` | `02328c291ef34008cf2e408d68e47bc77639a289eb8bb22dba23797b51e86c12` | 三项产物摘要与 Release API 实测 100% 一致 |

### 3. PE `VersionInfo` 与 Authenticode 签名实测（`jianqiao-desktop.exe`）

- **`FileVersion` / `ProductVersion`**：`2.5.22` / `2.5.22`
- **`ProductName` / `FileDescription`**：`舰桥 (Jianqiao Desktop)` / `Jianqiao Desktop Client`
- **`OriginalFilename` / `CompanyName`**：`jianqiao-desktop.exe` / `AI-BBM`
- **`LegalCopyright` / `Language`**：`Copyright (c) 2026 AI-BBM Contributors` / `English (United States)`
- **`Authenticode Status`**：`NotSigned`（符合 Release 说明 `Unsigned open-source release`）

### 4. 生产端版本接口现状核对

- `/api/client/version?platform=desktop`：当前返回 `version: "2.5.21"`（待红中按本次 QA 验收结论切换 OSS 分发至 `v2.5.22`）。
- `/api/client/version?platform=android`：当前保持 `version_code: 36`、`version_name: "2.5.16"`（零改动，符合红线）。

---

## 六、放行结论

**PASS（验收通过）**。PR #249（`main@7640a4d`）彻底根治了独立视频窗口冷启动误挂载 `ChatShellApp` 导致变身舰桥主页面及加载卡死问题，Web 热更新已在线上 `https://chat.aibbm.cn` 校验一致生效，官方 Windows 桌面端 `v2.5.22` 安装包四方验签与实机回归全绿，建议红中正式切换桌面端分发至 `v2.5.22`（同时保持生产 Android `v2.5.16 / versionCode=36` 不动）。
