# 舰桥（jianqiao）Web 端与 Windows 桌面端 v2.5.12 联合发版及验收报告

- **关联需求与发版单**：[Issue #174](https://github.com/AI-BBM/jianqiao/issues/174)（[PR #175](https://github.com/AI-BBM/jianqiao/pull/175)，commit `8d77d3993f6f347a734519408f8b10f82c1b3894`）/ **本单**：[Issue #176](https://github.com/AI-BBM/jianqiao/issues/176)
- **统一验收基线**：`origin/main` commit `8d77d3993f6f347a734519408f8b10f82c1b3894`
- **Release 版本**：[`v2.5.12`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.12)（GitHub Actions Release Run [`48018135735`](https://github.com/AI-BBM/jianqiao/actions/runs/48018135735)，Windows 桌面端升级至 `v2.5.12`；Android 通道严格维持现网 `v2.5.11 / version_code = 31` 不动）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **验收结论**：**通过（PASS，已第一时间回报 PM 放行红中同步上线 `https://chat.aibbm.cn` 网页端与国内 Windows 桌面端 OSS，Android 严格保持 `v2.5.11` 不动）**——在 `origin/main@8d77d3993f6f347a734519408f8b10f82c1b3894` 隔离 worktree 完成源码静态审计与安全红线复核：Web 与桌面端共用的 `web/src/utils/localCache.js` 实现基于账号隔离键（`admin:<staffName>` / `user:<userId|phoneMasked>`）的双层本地缓存（L1 内存热缓存 + L2 IndexedDB `jianqiao_chat_cache_v1`，单房间 500 条裁剪、无 IndexedDB 优雅降级）；`client.js` `fetchSessionState()` 并发请求 `/api/admin/me` 与 `/api/users/me` 消除额外串行 RTT；`ChatShellApp.vue` 确认已登录后水合本地会话与历史消息、0ms 秒显无清屏转圈、解耦 `fetchRoomDetail`、后台按 `after_id` 增量同步（超 3 页回退全量覆盖并保留并发新 SSE 消息）、上滑优先读本地再按 `before_id` 补齐、SSE 后台写穿与登出/`401` 清理 L1 内存；`markdown.js` 与 `choice.js` 均接入 500 条有界 LRU 缓存；Windows 桌面端 `desktop/src/media-cache.js`、`main.js` 与 `preload.js` 升级至 `2.5.12`，注册特权协议 `jianqiao-cache://image/{roomToken}/{attachmentId}`（严格防路径穿越、仅 HTTP 200 且 `Content-Type: image/*` 写入 500 MB LRU `media-cache/images/`），并暴露白名单 IPC `getCachedFileStatus`（纯本地查盘零预拉取）与 `openOrDownloadAttachment`（仅用户点击预览/下载才原子写入 1024 MB LRU `media-cache/files/` 并支持二次零网络复用），联动 `ChatWorkspace.vue` 与 `ImageLightbox.vue` 保留 `@error` 回退保护与轻量「已缓存」角标。Desktop **`33/33`**（`electron --version` 返回 `2.5.12`）与 Web Vitest **16 文件 `93/93`** 全绿，三端 CI（Run [`48015201629`](https://github.com/AI-BBM/jianqiao/actions/runs/48015201629)）全绿；Playwright 基于生产 `web/dist/` 在 `1280×800` 与 `390×844` 双视口全场景实测全过；官方 Release `v2.5.12` Windows 安装包 `jianqiao-desktop.exe`（**`122525134` bytes**）校验 SHA-256、PE `VersionInfo`（`2.5.12`）与 `SHA256SUMS.txt` / `desktop-version.json` 100% 一致。

---

## 一、源码审计、单测、安全红线与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| Web 与桌面端源码静态审计 | `web/src/{utils/localCache.js,api/client.js,components/ChatShellApp.vue,components/ChatWorkspace.vue,components/ImageLightbox.vue,utils/markdown.js,utils/choice.js}`、`desktop/src/{media-cache.js,main.js,preload.js}` | **通过** | 1) `resolveAccountKey` 按 `admin:`/`user:` 隔离，`bootstrapSession` 严守未确认登录前不渲染主工作区（保持 `v2.5.10` 登录窄窗），`openRoom` L1/L2 秒显且不阻断于 `fetchRoomDetail`，`handleLoadMore` 按 `planOlderHistoryLoad` 优先读本地，`handleSessionExpired`/`handleLogout` 调用 `clearMemoryCache()`；<br>2) `protocol.registerSchemesAsPrivileged` 位于 `app.whenReady()` 之前，`setupMediaCacheProtocol` 校验 `parseCacheImageUrl` 与 `request.referrer` 同源，`getOrFetchImage` 仅 HTTP 200 + `image/*` 写盘；`getCachedFileStatus` 纯本地查盘，`openOrDownloadAttachment` 严格校验 `isTrustedMainSender` 与合法键名、未点击绝不预拉取 |
| 安全与保密红线扫描 | `git grep -n "cn\.aibbm\.webchat"` + `git grep -niE`（`desktop/src/`、`web/src/`、`web/dist/`） | **通过** | `OLD_PKG_EXIT=1`（旧包名零残留）；`SEC_GREP_EXIT=1` / `DIST_SEC_CLEAN=1`（零海外 CDN、零密钥/OSS 硬编码、零内部协作总线或模型名称泄漏）；`android/app/build.gradle.kts` 保持 `versionCode=31` / `versionName="2.5.11"` 未改动 |
| Desktop 单元测试与二进制冒烟 | `cd desktop && npm ci && npm test` & `.\desktop\node_modules\.bin\electron.cmd .\desktop --version` | **通过** | `node --test test/*.test.js` **`33/33`** 全绿（`fail 0 / skipped 0`，`210.3134ms`，含新增 `test/media-cache.test.js` 6 项及 `window-mode.test.js` `version="2.5.12"` 契约校验）；Electron CLI `--version` 输出 `2.5.12`（`ELECTRON_VER_EXIT=0`） |
| Web 单元测试与生产构建 | `cd web && npm ci && npm test && npm run build` | **通过** | Vitest **16 文件 `93/93`** 全绿（`1.56s`，含新增 `test/local-cache.test.js` 10 项）；`vite v6.4.6` 耗时 `1.57s` 输出 `web/dist/` 共 8 个生产文件（详表见第二节） |
| GitHub Actions 三端 CI | `main@8d77d39` CI Run [`48015201629`](https://github.com/AI-BBM/jianqiao/actions/runs/48015201629)（PR #175 Run [`48014875451`](https://github.com/AI-BBM/jianqiao/actions/runs/48014875451)） | **通过** | `Web Frontend`、`Windows Desktop`、`Android Client` 全部 `completed / success` |

---

## 二、`web/dist/` 生产构建全文件清单（部署 `https://chat.aibbm.cn`）

- **构建基线**：`origin/main` `8d77d3993f6f347a734519408f8b10f82c1b3894`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-DPBW2FKT.css` | `82421` | `86f507e047bb53ab9e55ccfa0458760f58fd298d58a288468d3bc4558bcb7eaf` |
| `assets/index-XsVoRwhJ.js` | `408168` | `b459d071eef52a7413884b216886d30c74500f238e3fa2a5f0b4761633d8008a` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `c3aae76e26866913b7018631ff00481d46d09d6e2b7499945f29ee8d5243b9e4` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |

---

## 三、Playwright 真实浏览器双视口实测记录（基于生产 `web/dist/`）

在本地随机端口托管生产 `web/dist/`，注入模拟 `window.jianqiaoDesktop`（`getVersion() === '2.5.12'`、`mediaCacheEnabled: true`）桥接，于桌面宽屏 **`1280×800`** 与移动竖屏 **`390×844`** 实测全场景，双端均实现 **`external_requests: 0`**、**`console_errors: 0`**（已过滤预期未登录 401 探测与非 Electron 环境下测试 `@error` 回退的 `jianqiao-cache://` `ERR_UNKNOWN_URL_SCHEME`）、**`page_errors: 0`** 与 **`dark_overflow: false`**：

| 验证场景 | 桌面端 `1280×800` 实测结果 | 移动端 `390×844` 实测结果 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. 并行鉴权、登录窄窗同步与冷启动/切房秒开 | `/api/admin/me` 与 `/api/users/me` 并发发出（间隔 `< 0.2s`）；`modes_before_login = ["login", "login"]`，登录后切为 `["login", "login", "login", "login", "main"]`，登出回 `"login"`；切回房间 A 无 `#initialLoadingState` 转圈且后台发出 `after_id` 增量合并 `#1004`/`#1005` | 窗口模式切换轨迹与并行鉴权同左；切回房间 A 零清屏转圈并即时合并增量 `#1004`/`#1005` | **通过** |
| 2. IndexedDB 冷重启持久化与账号隔离 | `page.reload()` 后 L2 `jianqiao_chat_cache_v1` 秒显历史并仅发出 `after_id=1005` 拉取 `#1006`；库中 `roomAccounts = ["admin:小旭"]`、`idb_msg_count = 68` | `page.reload()` 后 L2 水合并仅发出 `after_id=1005` 增量同步 `#1006`；`roomAccounts = ["admin:小旭"]`、`idb_msg_count = 68` | **通过** |
| 3. 上滑翻历史优先读本地与锚点保位 | 重载后展示 30 条，点击 `#loadMoreBtn` 直接从 IndexedDB 头插 30 条（增至 60 条），`before_id` 远端请求数为 **`0`**，`scrollTop` 保持 `3120` 不跳底；继续点击仅剩不足 1 页时才发 1 次 `before_id` 至 `#historyEndTip` | 点击 `#loadMoreBtn` 从 IndexedDB 零网络加载至 60 条，`before_id` 远端请求数为 **`0`**，`scrollTop` 保持 `3119` 不跳屏；再点 1 次发远端 `before_id` 收口至 `#historyEndTip` | **通过** |
| 4. 桌面端分级媒体缓存（图片自动缓存 / 文件按需下载） | 房间 B 图片触发 `getCachedImageUrl('room_b', 'img_att_1') -> jianqiao-cache://image/...` 并在 `@error` 后回退 `/api/rooms/room_b/attachments/img_att_1` 成功渲染（`naturalWidth > 0`），灯箱正常打开；渲染文件卡片 `doc_att_1` 仅调本地 `getCachedFileStatus`（**`0` 次文件网络请求**、无「已缓存」角标）；点击「下载」/「预览」调用 `openOrDownloadAttachment` 并显示 `.file-cached-badge`（「已缓存」），重载切换回来仍保持「已缓存」且零下载请求 | 同左：`jianqiao-cache://image/` 绑定与 `@error` 回退及灯箱正常；`doc_att_1` 展现阶段零网络拉取，点击「下载」/「预览」才写缓存并展示「已缓存」角标，重载后零网络复现 | **通过** |
| 5. 核心能力与暗色/布局全回归 | 官网 `/` 与 `/app` `/logo.png`（`256×256`）`200 OK`；`JianqiaoEmoji` 加载成功且优先级在 `Segoe UI Symbol` 之前；选择题提交、离焦全局 `Ctrl+V` / `onPasteRequested` 贴图、外来 `#sidebarSearch` 与 `#msgInput` 纯文本粘贴防劫持、管理员 `#copyRoomUrlBtn` 复制 `/r/room_a`、暗色主题无溢出全过 | 上述全部回归项、外来输入（`qaForeignInput`）防劫持与暗色模式无溢出均与桌面端一致全绿通过 | **通过** |

---

## 四、官方 Release `v2.5.12` Windows 产物验签与通道说明

- **工作流与状态**：`workflow run release.yml` Run [`48018135735`](https://github.com/AI-BBM/jianqiao/actions/runs/48018135735)（job `147312168267`，耗时 `4m21s`，发布于 `2026-12-08T08:21:32Z`，`isDraft=false`, `isPrerelease=false`）。
- **Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.12

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-desktop.exe` | **`122525134`** | `754fb1c35dd996c354e6e92c383502861c3608ed60699b98cb0349931e293aab` | 本地完整落盘实测，与 `SHA256SUMS.txt`、`desktop-version.json` 100% 一致 |
| `webchat-desktop.exe` | `122525134` | `754fb1c35dd996c354e6e92c383502861c3608ed60699b98cb0349931e293aab` | GitHub Release 兼容别名（Release API `size` 与 `digest` 与 `jianqiao-desktop.exe` 一致） |
| `desktop-version.json` | `548` | `1ef5f55e80c13304f7165bebb37e17ec106e80642661db79ccf244dcb7285c35` | `version="2.5.12"`、`min_supported_version="1.0.0"`、`download_url` 指向 `v2.5.12` |
| `SHA256SUMS.txt` | `260` | `52c38d3922b551f543e99f08d1594eb0a27463025db0fc0d107b2147dded62dd` | 收录发布二进制精确摘要 |
| `android-version.json` / `jianqiao-android.apk` | `567` / `1648398` | `e63fecb6...` / `6c0b7c5e22c0fbe00e8101f5256cab87ddbd06520cd0d84912daad2102d7306b` | Release 沿用 `v2.5.11`（`version_code=31`）；**按红线本次不升级国内 Android OSS 与线上版本通道** |

### Windows 安装包 PE `VersionInfo` 实测
- `ProductName`: `舰桥 (Jianqiao Desktop)`
- `FileDescription`: `Jianqiao Desktop Client`
- `FileVersion`: `2.5.12`
- `ProductVersion`: `2.5.12`
- `CompanyName`: `AI-BBM`
- `LegalCopyright`: `Copyright (c) 2026 AI-BBM Contributors`
- `OriginalFilename`: `jianqiao-desktop.exe`

---

## 五、放行上线汇总（Web + Windows `v2.5.12`，Android 维持 `v2.5.11`）

- **Web 网页端**：部署第二节清单对应 `web/dist/`（Commit `8d77d3993f6f347a734519408f8b10f82c1b3894`）至 `https://chat.aibbm.cn`。
- **Windows 桌面端 OSS 与更新通道**：升级至 `jianqiao-desktop.exe`（`122525134` bytes / SHA-256 `754fb1c35dd996c354e6e92c383502861c3608ed60699b98cb0349931e293aab`，`version="2.5.12"` / `min_supported_version="1.0.0"`）。
- **Windows `release_notes`**：`新增聊天记录与会话列表本地持久化缓存及增量同步（冷启动与切换会话秒开零转圈），并上线 Windows 桌面端分级本地磁盘缓存（聊天图片全部自动缓存秒开，普通文件仅点击下载/预览后按需缓存不占空间）`
- **Android 通道红线**：**本次严禁升级 Android**，国内 Android OSS 与 `/api/client/version` 中 Android 严格维持 `v2.5.11`（`version_code=31` / SHA-256 `6c0b7c5e22c0fbe00e8101f5256cab87ddbd06520cd0d84912daad2102d7306b`）不变。
