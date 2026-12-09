# 舰桥（jianqiao）Web/桌面端界面新版本自动感知与空闲无感热刷新验收报告

- **关联需求与验收单**：[Issue #210](https://github.com/AI-BBM/jianqiao/issues/210)（[PR #211](https://github.com/AI-BBM/jianqiao/pull/211)，commit `7d34952420107afbc20f22920ca8dbd39f682747`）/ **本单**：[Issue #212](https://github.com/AI-BBM/jianqiao/issues/212)
- **统一验收基线**：`origin/main` commit `7d34952420107afbc20f22920ca8dbd39f682747`
- **发布范围说明**：本次为**纯 Web 端热更新**（**无需新建 Release Tag**；Windows 桌面端维持现网 `v2.5.14`、Android 严格维持现网 `v2.5.12 / versionCode = 32` 不动；网页端部署上线后在线 Web 与桌面端用户可无感自动平滑升级，告别手动 `Ctrl+Shift+R`）
- **验收执行**：QA（全链路验收与发版清单核对）
- **验收结论**：**通过（PASS，已第一时间回报 PM 并附 `main@7d34952420107afbc20f22920ca8dbd39f682747` 与 `web/dist/` 8 文件精确字节数及 SHA-256 清单放行网页端热更上线）**——在 `origin/main@7d34952420107afbc20f22920ca8dbd39f682747` 隔离 worktree 完成源码静态审计与安全红线复核：新增 `web/src/utils/webUpdate.js`，仅当本地与远端 `/app?_v=<ts>`（`cache: 'no-store'`、`credentials: 'same-origin'`）均含合法带哈希 `/assets/index-*.js`（或 CSS）且不一致时才判定存在新版本，严格排除 Vite Dev `/src/main.js` 与 `502`/`503` 错误 HTML；`ChatShellApp.vue` 与 `ChatWorkspace.vue` 对接 `30s` 节流、`3m` 定时轮询、`focus`/`visibilitychange`/`online`/SSE 重连检测，在草稿/在途上传/弹窗三类忙碌态下绝不强刷并渲染顶部 `#webUpdateBanner`（移动列表态为 `#webUpdateMobileBanner`），空闲态写入 `15s` 一次性 `jianqiao_restore_room_v1` 原房恢复标记与 `60s` `jianqiao_web_reload_guard_v1` 防死循环护栏后无感重载。Web Vitest **24 文件 `131/131`** 全绿、Desktop **`38/38`** 全绿、GitHub Actions 三端 CI（Run [`48239159417`](https://github.com/AI-BBM/jianqiao/actions/runs/48239159417) & PR #211 Run [`48238901242`](https://github.com/AI-BBM/jianqiao/actions/runs/48238901242)）全绿；Playwright 基于生产 `web/dist/` 完成 `1280×800` 与 `390×844` 双视口（浅/深色双主题）全场景实测，全程 **`0` Console Error / `0` Page Error / `0` 外部请求**。

---

## 一、源码审计、单测、安全红线与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 源码与契约静态审计 | `web/src/{utils/webUpdate.js,components/ChatShellApp.vue,components/ChatWorkspace.vue,styles/legacy.css}`、`web/test/web-update.test.js` | **通过** | 1) **严格哈希判定与防误判**：`ENTRY_JS_PATH_RE` / `ENTRY_CSS_PATH_RE` 严格匹配 `/assets/index-*.js|.css`，Dev 模式与 `502` HTML 返回空值不触发更新；<br>2) **忙时拦截与平滑重载**：`isSafeToAutoReload` 检查无草稿（含引用/卡片草稿）、无上传任务、无弹窗/灯箱才自动 `window.location.reload()`；忙碌态显示 `#webUpdateBanner`（支持「稍后」和手动「立即刷新」，有上传时额外 `confirm` 二次确认）；<br>3) **护栏与生命周期**：`60s` `RELOAD_GUARD_COOLDOWN_MS` 防止同一版本重复重载，`15s` `RESTORE_ROOM_TTL_MS` 一次性消费恢复原房；`onBeforeUnmount` 完整清理定时器与监听器；`desktop/package.json`（`"2.5.14"`）与 `android/app/build.gradle.kts`（`2.5.12 / versionCode=32`）未改动 |
| 安全与保密红线扫描 | `web/src/`、`web/dist/` 关键词扫描 | **通过** | 零海外 CDN 外链、零密钥/凭证硬编码、零内部协作总线或大模型名称泄漏 |
| Web 单元测试与生产构建 | `cd web && npm ci && npm test && npm run build` | **通过** | Vitest **24 文件 `131/131`** 全绿（`1.66s`，含新增 `test/web-update.test.js` 7 项）；`vite v6.4.6` 耗时 `1.27s` 输出 `web/dist/` 共 8 个生产文件（详表见第二节） |
| Desktop 单元测试回归 | `cd desktop && npm test` | **通过** | `node --test test/*.test.js` **`38/38`** 全绿（`0` 失败 / `0` 跳过，`267.493ms`） |
| GitHub Actions 三端 CI | `main@7d34952` CI Run [`48239159417`](https://github.com/AI-BBM/jianqiao/actions/runs/48239159417) & PR #211 Run [`48238901242`](https://github.com/AI-BBM/jianqiao/actions/runs/48238901242) | **通过** | `Web Frontend`、`Windows Desktop`、`Android Client` 全部 `completed / success` |

---

## 二、`web/dist/` 生产构建全文件清单（纯 Web 热更交付）

- **构建基线**：`origin/main` `7d34952420107afbc20f22920ca8dbd39f682747`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-AFQGPavY.js` | `446293` | `dc266fe9130584bffb518c951f9e04541d3d902452a82d4a7009bc238ef6f92e` |
| `assets/index-B_AOThbv.css` | `93048` | `df79e6ab7e693645b78fc029a7115146f0ea5eae20b1bd2bc7128c41823ef00f` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `8632fcc7d076bd556efd90f32540267eb6cdb9cf265586000486277fb9f17f3c` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |

---

## 三、Playwright 真实浏览器双视口与双主题实测记录（基于生产 `web/dist/`）

在本地随机端口托管生产 `web/dist/`，完成 **`1280×800`（浅色 & 深色）**、**`390×844`（深色 & 浅色）** 与 **官网 `/`** 全流程实测，全程 **`console_errors: 0`**、**`page_errors: 0`**、**`external_requests: 0`**：

| 验证场景 | 实测视口与主题 | 实测结果详情 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. 同哈希与 502 错误页零误触发 | `1280×800` 浅色、`390×844` 深色 | `/app?_v=...` 返回同哈希 `index.html` 及 HTTP `502 Bad Gateway` HTML 时均不重载（`bootLoadCount === 1`）、不显示 `#webUpdateBanner`、不写入重载护栏 key | **通过** |
| 2. 忙碌态（草稿/在途上传/开启弹窗）拦截强刷与 `#webUpdateBanner` | `1280×800` 浅色、`390×844` 深色 | 存在未发送草稿时检测到新版本绝不强刷且草稿完好，顶部渲染 `#webUpdateBanner`（窄屏列表态 `#webUpdateMobileBanner`），与引导条叠加零截断/零外层滚动条；随后清空草稿但保持在途上传、以及开启 `#readReceiptModal` 期间多次触发检测均绝不强刷、上传与弹窗状态完整保留；点「稍后」正常收起 | **通过** |
| 3. 空闲态自动热刷新 + 15s 原房秒回 + 60s 防死循环护栏 + 手动刷新 | `1280×800` 深色、`390×844` 浅色 | 停留在房间 B（且 URL 为 `/app`）处于空闲态时触发检测，立即自动重载（`bootLoadCount: 1 → 2`）并经 `jianqiao_restore_room_v1` 自动直达房间 B 且消费清除该 key；随后 `60s` 内同一目标版本再次触发检测被 `jianqiao_web_reload_guard_v1` 拦截（绝不无限循环刷新）；切换至房间 A 输入草稿再检测新版并用 `#webUpdateReloadBtn`（「立即刷新」）升级，成功重载回房间 A（`bootLoadCount: 2 → 3`） | **通过** |
| 4. 官网 `/` 与核心功能回归 | `1280×800`、`390×844` | 官网 `/` 正常加载且无横滚；上传进度气泡（#206）、管理员已读回执弹窗（#201）、客户端安装引导条（#198）全部正常运行，双视口双主题零溢出 | **通过** |
