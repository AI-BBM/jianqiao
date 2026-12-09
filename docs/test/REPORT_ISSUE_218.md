# 舰桥（jianqiao）Web/桌面端断网冷启动离线浏览与同源 Service Worker 验收报告

- **关联需求与验收单**：[Issue #218](https://github.com/AI-BBM/jianqiao/issues/218)（[PR #219](https://github.com/AI-BBM/jianqiao/pull/219)，commit `150b3cd15eed8350d2b7ca8f3854eb64aaac2e0b`）/ **本单**：[Issue #220](https://github.com/AI-BBM/jianqiao/issues/220)
- **统一验收基线**：`origin/main` commit `150b3cd15eed8350d2b7ca8f3854eb64aaac2e0b`
- **发布与运维说明**：本次为**纯 Web + 同源 Service Worker 热更新**（**无需新建 Release Tag**；Windows 桌面端维持现网 `v2.5.14`、Android 严格维持现网 `v2.5.12 / versionCode = 32` 不变）；上线时须协同运维将 Nginx `location = /sw.js` 切换为静态服务 `web-dist/sw.js`（保持 `Content-Type: application/javascript; charset=utf-8`、`Cache-Control: no-cache` 与 `Service-Worker-Allowed: /`）。
- **验收执行**：QA（全链路验收与发版清单核对）
- **验收结论**：**通过（PASS，已第一时间回报 PM 并附 `main@150b3cd15eed8350d2b7ca8f3854eb64aaac2e0b` 与含 `sw.js` 的 `web/dist/` 9 文件精确字节数及 SHA-256 清单放行上线）**——在 `origin/main@150b3cd15eed8350d2b7ca8f3854eb64aaac2e0b` 隔离 worktree 完成源码静态审计与安全红线复核：逐行核对 `web/public/sw.js` 100% 完整保留现网 `/sw.js` Web Push（含 iOS Safari 16.4+ 合规通知、`icon/badge: '/icon-192.png'`、`tag/renotify`、`data`）与 `notificationclick`（`OPEN_ROOM` postMessage、`client.navigate`、`clients.openWindow`），同时新增 `jianqiao-app-shell-v1`（`/app`/`/r/*`/`/` 走 Network-First 离线回退，`/assets/*` 与静态图标走 Cache-First + `WARM_SHELL` 主动暖缓存，非 GET/跨域含 OSS `PUT`/`/api/*`/`/health`/`/download/*`/`/sw.js`/`?_v=`/`no-store` 严格旁路不拦截）；`web/src/utils/offline.js`、`client.js`、`main.js`、`ChatShellApp.vue` 与 `ChatWorkspace.vue` 实现 `networkError`（`status === 0`）与 `401` 精准区分、脱敏快照 `jianqiao_offline_auth_v1`（退出登录或 `401` 立刻彻底清退）、断网冷启动秒开 IndexedDB 历史会话、离线切房、禁用发送/上传与 `#offlineBanner`（含「立即重连」）以及联网自动 `after_id` 增量同步。Web Vitest **25 文件 `139/139`** 全绿、Desktop **`38/38`** 全绿、GitHub Actions 三端 CI（Run [`48250080525`](https://github.com/AI-BBM/jianqiao/actions/runs/48250080525) & PR #219 Run [`48249644834`](https://github.com/AI-BBM/jianqiao/actions/runs/48249644834)）全绿；Playwright 基于生产 `web/dist/` 完成 `1280×800` 与 `390×844` 真浏览器 SW 离线全生命周期实测，全部通过。

---

## 一、源码审计、单测、安全红线与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 源码与 `sw.js` 合规审计 | `web/public/sw.js`、`web/src/{utils/offline.js,api/client.js,main.js,components/ChatShellApp.vue,components/ChatWorkspace.vue,styles/legacy.css}`、`web/test/offline.test.js` | **通过** | 1) **Web Push 100% 保留**：`sw.js` 完整保留 `install`/`activate`、`push`（含 iOS Safari 16.4+ 必须展示通知注释与 `showNotification`）与 `notificationclick`；<br>2) **严格旁路**：`request.method !== 'GET'`、非同源、`/sw.js`、`/health`、`/api/`、`/download/`、`?_v=`（`webUpdate.js`）与 `no-store` 严格 `return` 不拦截；<br>3) **安全清退与版本隔离**：`jianqiao_offline_auth_v1` 不保存手机号/密码/Token/Cookie；`handleLogout`、`handleSessionExpired` 与联网 `!networkError` 未登录状态均调用 `clearOfflineAuthSnapshot()`；`desktop/package.json`（`"2.5.14"`）与 `android/app/build.gradle.kts`（`2.5.12 / versionCode=32`）未改动 |
| 安全与保密红线扫描 | `web/src/`、`web/public/`、`web/dist/` 关键词扫描 | **通过** | 零海外 CDN 外链、零密钥/凭证硬编码、零内部协作总线或大模型名称泄漏 |
| Web 单元测试与生产构建 | `cd web && npm ci && npm test && npm run build` | **通过** | Vitest **25 文件 `139/139`** 全绿（`1.83s`，含新增 `test/offline.test.js` 5 项）；`vite v6.4.6` 耗时 `1.35s` 输出 `web/dist/` 共 9 个生产文件（含 `sw.js`，详表见第二节） |
| Desktop 单元测试回归 | `cd desktop && npm test` | **通过** | `node --test test/*.test.js` **`38/38`** 全绿（`0` 失败 / `0` 跳过，`276.3521ms`） |
| GitHub Actions 三端 CI | `main@150b3cd` CI Run [`48250080525`](https://github.com/AI-BBM/jianqiao/actions/runs/48250080525) & PR #219 Run [`48249644834`](https://github.com/AI-BBM/jianqiao/actions/runs/48249644834) | **通过** | `Web Frontend`、`Windows Desktop`、`Android Client` 全部 `completed / success` |

---

## 二、`web/dist/` 生产构建全文件清单（9 文件，含 `sw.js`）

- **构建基线**：`origin/main` `150b3cd15eed8350d2b7ca8f3854eb64aaac2e0b`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-CaDAXWaY.js` | `457501` | `a6e28496ae1ef1d5713f444c7b950d8cea461029b8ff6e69957e0c09058d79ee` |
| `assets/index-CndZIA8k.css` | `93912` | `d1876855514466f70c5ae7c64b2facd37a3f611e44260edd593d4f7e6cc8b666` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `95baff55dadd13ac61bac97023ef816eec408507647d6e11a2b06b1732f0effe` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |
| `sw.js` | `7195` | `03eeb5bd20336c438d87a69e9c6692afe00ae07b4168b3d1cef314cf6651d5e5` |

---

## 三、Playwright 真实浏览器 Service Worker 离线全生命周期仿真记录（基于生产 `web/dist/`）

在 `http://127.0.0.1` 同源安全上下文托管生产 `web/dist/`（`/sw.js` 返回 `Cache-Control: no-cache` & `Service-Worker-Allowed: /`），实测 **`1280×800`（浅色管理员态）**、**`390×844`（深色普通用户态）** 与 **显式退出登录清退** 全生命周期，全部未预期控制台/页面/HTTP/外链错误严格为 **`0`**：

| 验证场景 | 实测视口与角色 | 实测结果详情 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. 同源 SW 注册激活、暖缓存与脱敏快照 | `1280×800` 管理员浅色、`390×844` 客户深色 | 首次有网登录后 `navigator.serviceWorker.controller` 激活成功，`jianqiao-app-shell-v1` 实测写入 `/app` 与 `/assets/index-*.js`；`jianqiao_offline_auth_v1` 不含 `phone`/`password`/`session_token`/`cookie`/`rooms` | **通过** |
| 2. 彻底断网（`offline: true`）冷启动浏览历史与切房 | `1280×800` 管理员浅色、`390×844` 客户深色 | `offline: true` 下执行全新 `page.reload()`，零白屏、零跳转登录页，直接渲染 `#chatApp` 与 IndexedDB 缓存房间和历史记录；离线点击切换房间 B 流畅查看且零报错 Toast；顶部渲染 `#offlineBanner` / `#offlineMobileBanner`，双视口零横/外层滚动条溢出；发送按钮禁用、触发提交弹友好离线提示且保留草稿 | **通过** |
| 3. 恢复网络自动重连、`after_id` 同步与旁路回归 | `1280×800` 管理员浅色、`390×844` 客户深色 | 服务端新增 `#1005` 消息后切换 `offline: false`，自动重验登录态、隐藏 `#offlineBanner`、重连 SSE 并经 `after_id` 同步落盘 `#1005`；验证复网后发送文字、OSS `PUT` 直传（#213）与 `/app?_v=` 版本探针（#210）均严格旁路 `/sw.js` 正常生效 | **通过** |
| 4. `401` 失效与主动退出登录清空快照防免密越权 | `1280×800`、`390×844`、`1280×800` 退登专项 | 服务端失效（`401`）后联网重验，或用户在设置页点击「切换账号 / 退出登录」，均立即清零 `jianqiao_offline_auth_v1` 并回到登录页 `#cPhone`；随后再次 `offline: true` 冷启动重载，严格停留在登录页，彻底杜绝退出后断网免密浏览 | **通过** |
