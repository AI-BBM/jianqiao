# 舰桥（jianqiao）Web 端非强制客户端安装温柔引导条与 7 天免打扰验收报告

- **关联需求与发版单**：[Issue #198](https://github.com/AI-BBM/jianqiao/issues/198)（[PR #199](https://github.com/AI-BBM/jianqiao/pull/199)，commit `96b9476d9af85bf8657f175a1f13f1c3224187f7`）/ **本单**：[Issue #200](https://github.com/AI-BBM/jianqiao/issues/200)
- **统一验收基线**：`origin/main` commit `96b9476d9af85bf8657f175a1f13f1c3224187f7`
- **发布范围说明**：本次为**纯 Web 前端功能更新**（**无需新建 Release Tag**；Windows 桌面端维持现网 `v2.5.14` 不变，Android 严格维持现网 `v2.5.11 / versionCode = 31` 不动；网页端热更上线 `https://chat.aibbm.cn` 后即刻生效）
- **验收执行**：QA（全链路验收与发版放行）
- **验收结论**：**通过（PASS，已第一时间回报 PM 并附 `main@96b9476d9af85bf8657f175a1f13f1c3224187f7` 与 `web/dist/` 8 文件清单放行红中热更上线 `https://chat.aibbm.cn`）**——在 `origin/main@96b9476d9af85bf8657f175a1f13f1c3224187f7` 隔离 worktree 完成源码静态审计与安全红线复核：新增 `web/src/utils/installGuide.js`，精准区分 Windows 普通桌面浏览器（引导安装桌面版 `/download/desktop`）与 Android 手机浏览器（引导安装安卓 App `/download/android`），并在 Electron 桌面端（`window.jianqiaoDesktop` 或 `Electron` UA）、Standalone PWA（`display-mode: standalone` / `navigator.standalone`）、iOS、macOS、Linux 及空 UA 下严格返回 `null`；通过 `localStorage['jianqiao_install_guide_dismissed_until_v1']` 分端持久化 `7` 天（`604800000 ms`）关闭冷却期与异常存储容错；`ChatShellApp.vue`、`ChatWorkspace.vue`（`#top-banner` 插槽）与 `RoomSidebar.vue`（`#mobile-top-banner` 插槽）实现严格非强制顶部温柔引导条（不阻断输入发送、文件上传、切换房间，安全外链 `target="_blank" rel="noopener noreferrer"`），`legacy.css` 适配浅/深色主题与 `<= 768px` 移动端自动换行且零最外层滚动条。Web Vitest **22 文件 `117/117`** 全绿，三端 CI（`main@96b9476` Run [`48225268762`](https://github.com/AI-BBM/jianqiao/actions/runs/48225268762)、PR #199 Run [`48224967282`](https://github.com/AI-BBM/jianqiao/actions/runs/48224967282)）全绿；Playwright 基于生产 `web/dist/` 完成 10 组多端/多视口/严格隐藏/7 天冷却与过期恢复/核心回归实测，全程 **`0` Console Error / `0` Page Error / `0` 外部请求**。

---

## 一、源码审计、单测、安全红线与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 源码与契约静态审计 | `web/src/utils/installGuide.js`、`ChatShellApp.vue`、`ChatWorkspace.vue`、`RoomSidebar.vue`、`legacy.css`、`web/test/install-guide.test.js` | **通过** | 1) `detectClientInstallGuide` 精确识别 Windows PC 浏览器（排除 Windows Phone / IEMobile）与 Android 浏览器，对 `isDesktopClient` / `Electron` UA / Standalone PWA / iOS / macOS / Linux 严格返回 `null`；<br>2) `dismissInstallGuide` / `isInstallGuideDismissed` 分端（`desktop` / `android`）写入 `localStorage` 7 天时间戳并对损坏 JSON / 存储异常安全降级；<br>3) `ChatShellApp.vue` 仅在 `auth.authenticated` 后展示 `#clientInstallGuideBanner` / `#clientInstallGuideMobileBanner` 并附 `rel="noopener noreferrer"`，`legacy.css` 完整适配深色模式与窄屏换行 |
| 安全与保密红线扫描 | `web/src/`、`web/dist/` 关键词扫描与原生版本号核查 | **通过** | 零海外 CDN 外链、零密钥/凭证硬编码、零内部协作总线或大模型名称泄漏；`android/app/build.gradle.kts` 保持 `versionCode = 31` / `versionName = "2.5.11"`，`desktop/package.json` 保持 `"version": "2.5.14"` 未改动 |
| Web 单元测试与生产构建 | `cd web && npm ci && npm test && npm run build` | **通过** | Vitest **22 文件 `117/117`** 全绿（`1.75s`，含新增 `test/install-guide.test.js` 4 项）；`vite v6.4.6` 耗时 `1.49s` 输出 `web/dist/` 共 8 个生产文件（详表见第二节） |
| GitHub Actions 三端 CI | `main@96b9476` CI Run [`48225268762`](https://github.com/AI-BBM/jianqiao/actions/runs/48225268762) & PR #199 Run [`48224967282`](https://github.com/AI-BBM/jianqiao/actions/runs/48224967282) | **通过** | `Web Frontend`、`Windows Desktop`、`Android Client` 全部 `completed / success` |

---

## 二、`web/dist/` 生产构建全文件清单（部署 `https://chat.aibbm.cn`）

- **构建基线**：`origin/main` `96b9476d9af85bf8657f175a1f13f1c3224187f7`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-BYXWQm8o.css` | `86585` | `b02d56d593ee68135a49d9b670011d941d6eeb5646f7568735efb5db30d7edd7` |
| `assets/index-CPHEpziV.js` | `422751` | `c88ab0aa03c19de4581b4feaf083e68bf77deb64a90348331630b8f058baeb62` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `232ba5581631cbf8c85d1b3b8c56dd537b82dc3aaf5c2117ef399cb3dde10063` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |

---

## 三、Playwright 真实浏览器 10 组仿真场景实测记录（基于生产 `web/dist/`）

在本地随机端口托管生产 `web/dist/`，全部 10 组场景均实现 **`console_errors: 0`**、**`page_errors: 0`**、**`external_requests: 0`**：

| 验证场景 | 视口 / 运行特征 | 实测结果详情 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. Windows Chrome 浏览器（`1280×800` & `1920×1080`） | Windows 10 Chrome UA（无 `jianqiaoDesktop`） | 登录后 `#clientInstallGuideBanner` 展示 `桌面版` + `/download/desktop`（`target="_blank" rel="noopener noreferrer"`），`scrollHeight === innerHeight` 零最外层滚动条；200MB 校验、左侧拖动调宽（`304 → 400 → 304`）、发送消息、深浅色切换及官网 `/` 零回归；点「暂不需要」写入 `desktop` 7 天冷却且刷新隐藏，拨回过期时间后刷新恢复 | **通过** |
| 2. Android 手机浏览器（`390×844`） | Android 14 Chrome Mobile UA | 列表页（`#clientInstallGuideMobileBanner`）与聊天页（`#clientInstallGuideBanner`）均展示 `安卓版` + `/download/android`，紧凑换行不遮挡输入框、零横向与外层溢出；深浅色切换无溢出；点「暂不需要」写入 `android` 7 天冷却，刷新聊天页与列表页均隐藏，过期后恢复展示 | **通过** |
| 3. Electron 桌面端严格隐藏（双判据） | 注入 `window.jianqiaoDesktop`（`1280×800`）& `Electron/35.0.0` UA（`1280×800`） | 两组场景 `#clientInstallGuideBanner` 与 `#clientInstallGuideMobileBanner` 计数严格为 **`0`** | **通过** |
| 4. Standalone PWA 严格隐藏（双平台） | Mock `(display-mode: standalone)`（Windows `1280×800` & Android `390×844`） | 两组场景引导条计数严格为 **`0`** | **通过** |
| 5. iOS / macOS / Linux 浏览器严格隐藏 | iOS Safari（`390×844`）、macOS Safari（`1280×800`）、Linux Chrome（`1280×800`）及未登录 `/app` | 四类场景引导条计数全部严格为 **`0`** | **通过** |
