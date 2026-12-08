# 舰桥（jianqiao）Web 端全宽铺满、消息区加宽与去外层滚动条优化验收报告

- **关联需求与发版单**：[Issue #182](https://github.com/AI-BBM/jianqiao/issues/182)（[PR #183](https://github.com/AI-BBM/jianqiao/pull/183)，commit `cee857536f86b32e6782ef4823244f29147cbea6`）/ **本单**：[Issue #184](https://github.com/AI-BBM/jianqiao/issues/184)
- **统一验收基线**：`origin/main` commit `cee857536f86b32e6782ef4823244f29147cbea6`
- **发布范围说明**：本次为**纯 Web 前端优化更新**（无需新建 Release Tag；Windows 桌面端维持现网 `v2.5.13`，Android 客户端严格维持现网 `v2.5.11` 不动）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **验收结论**：**通过（PASS，已第一时间回报 PM 放行红中拉取 `main@cee8575` 构建上线 `https://chat.aibbm.cn` 最新网页端）**——在 `origin/main@cee857536f86b32e6782ef4823244f29147cbea6` 隔离 worktree 完成代码静态审计与安全红线复核：`web/src/styles/legacy.css` 移除 `@media (min-width: 1180px)` 的 `1280px` 居中卡片边框限制，`.chat-app` 取消留白与圆角阴影铺满全屏，`html.is-chat-shell` / `body.is-chat-shell`（含 `html:has(.chat-app)` 兜底）严格锁定外层 `height: 100%; overflow: hidden; margin: 0;`，`.msg-row` 在桌面端由窄列扩至 `max-width: 92%`（移动端保持 `88%`）并配齐 `.msg-col`（`max-width: calc(100% - 48px)`）、`.msg-bubble`（`max-width: 100%; min-width: 0;`）与 `.chat-messages`（`padding: 16px 24px`）；`web/src/components/ChatShellApp.vue` 通过 `syncChatShellViewportLock(active)` 在已鉴权聊天态挂载 `is-chat-shell`，退出登录或切回官网 `/` 自动卸载清理；`web/src/styles/markdown.css` 对宽表格设置 `width: max-content; max-width: 100%;`、`th { white-space: nowrap; }`、`td { overflow-wrap: break-word; word-break: normal; }` 与 `th code, td code { white-space: nowrap; }`。Web Vitest **18 文件 `101/101`** 全绿，三端 CI（Run [`48072949904`](https://github.com/AI-BBM/jianqiao/actions/runs/48072949904)）全绿；Playwright 基于生产 `web/dist/` 在 **`1920×1080`**、**`1280×800`**、**`390×844`** 与官网首页 **`/`** 全场景实测全过（零 Console/Page Error）。

---

## 一、源码审计、单测、安全红线与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| Web 样式与生命周期静态审计 | `web/src/styles/{legacy.css,markdown.css}`、`web/src/components/ChatShellApp.vue`、`web/test/layout-and-table.test.js` | **通过** | 1) `legacy.css` 去除 `1280px` 居中限定与外边框/圆角，新增 `html.is-chat-shell` / `body.is-chat-shell` 滚动锁，桌面端 `.msg-row` `max-width: 92%`（`.msg-col` `calc(100% - 48px)`、`.msg-bubble` `100%`）；<br>2) `ChatShellApp.vue` 通过 `syncChatShellViewportLock` 监听 `[bootstrapping, () => auth.value.authenticated]`（`!isBoot && Boolean(isAuthed)`）切类并在 `onBeforeUnmount` 中复位 `false`，确保登录窄屏与官网 `/` 正常纵滚；<br>3) `markdown.css` 新增 `.md-body` `min-width: 0`、表格 `width: max-content; max-width: 100%;`、`th { white-space: nowrap; }` 与 `td { overflow-wrap: break-word; word-break: normal; }` |
| 安全与保密红线扫描 | `web/src/` 与 `web/dist/` 关键词扫描 | **通过** | `SEC_GREP_EXIT=1`、`DIST_SEC_CLEAN=1`（零海外 CDN、零密钥/OSS 硬编码、零内部协作总线或模型名称泄漏） |
| Web 单元测试与生产构建 | `cd web && npm ci && npm test && npm run build` | **通过** | Vitest **18 文件 `101/101`** 全绿（`1.52s`，含新增 `test/layout-and-table.test.js` 4 项）；`vite v6.4.6` 耗时 `1.40s` 输出 `web/dist/` 共 8 个生产文件（详表见第二节） |
| GitHub Actions 三端 CI | `main@cee8575` CI Run [`48072949904`](https://github.com/AI-BBM/jianqiao/actions/runs/48072949904)（PR #183 Run [`48072537241`](https://github.com/AI-BBM/jianqiao/actions/runs/48072537241)） | **通过** | `main@cee8575` 耗时 `1m38s` `completed / success`；PR #183 三端 `Web`、`Windows`、`Android` 全部 `SUCCESS` |

---

## 二、`web/dist/` 生产构建全文件清单（部署 `https://chat.aibbm.cn`）

- **构建基线**：`origin/main` `cee857536f86b32e6782ef4823244f29147cbea6`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-CW64Jd4U.js` | `409925` | `6dfc200359ca23a558ceca7571655ed9ea75eccb7c16b0dd373a8fd3b85f0ba8` |
| `assets/index-DA0MevAM.css` | `82805` | `17b3bf50c998110cd87c894e0aca3155db2de8bacd129da74ef17551d7e1d866` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `d9bc9e633d9677fb78df97d62e26770348009ba353faa1d7a6cc2afbfde7cd11` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |

---

## 三、Playwright 真实浏览器三视口与官网 `/` 实测记录（基于生产 `web/dist/`）

在本地静态托管生产 `web/dist/`，于 **`1920×1080`**、**`1280×800`** 与 **`390×844`** 三套视口覆盖登录后聊天态、8 列服务器巡检 Markdown 宽表格、退出登录与官网 `/` 跳转及既有能力回归，全程 **`console_errors: 0`**、**`page_errors: 0`**：

| 验证维度 | `1920×1080`（大屏桌面） | `1280×800`（常规桌面） | `390×844`（移动竖屏） | 结论 |
| :--- | :--- | :--- | :--- | :--- |
| 1. `.chat-app` 全宽满屏（AC-1） | `left=0, top=0, width=1920, height=1080`，无 `1280px` 居中留白/圆角框 | `left=0, top=0, width=1280, height=800`，四边无缝贴满 | `left=0, top=0, width=390, height=844`，无缝贴满 | **通过** |
| 2. 去最外层滚动条 + 官网 `/` 滚屏（AC-2） | 聊天态 `is-chat-shell` 锁死 `overflowY=hidden`，`doc_scroll_height=1080 === innerHeight`；登出切 `login` 后卸除 `is-chat-shell`；访 `/` `data-page="landing"` 且 `landing_scrollable=true` | `doc_scroll_height=800 === innerHeight`；登出与访 `/` 正常释锁且 `landing_scrollable=true` | `doc_scroll_height=844 === innerHeight`；登出与访 `/` 正常释锁且 `landing_scrollable=true` | **通过** |
| 3. 消息区加宽与 8 列表格不断字（AC-3） | `.msg-row` `max-width: 92%`（实际 `698.55px`）；8 列服务器巡检表 `table_scroll_width=623 === table_client_width=623`，`th`/`td` 完整不断字 | `.msg-row` `max-width: 92%`（实际 `698.55px`）；8 列表格 `623 / 623` 完整不断字 | `.msg-row` `max-width: 88%`（实际 `315.03px`）；8 列表格在气泡内横向滚动（`table_scroll_width=623`、`table_client_width=239`），页面零水平溢出 | **通过** |
| 4. 既有功能与控制台回归（AC-4） | `v2.5.13` 桌面托盘闪动通知（`0` 次 `Notification` 构造）、`v2.5.12` 本地缓存、暗色主题、登录窄窗零回归，`console_errors: 0` / `page_errors: 0` | 全回归通过，`console_errors: 0` / `page_errors: 0` | 全回归通过，`console_errors: 0` / `page_errors: 0` | **通过** |

---

## 四、上线执行提示（纯 Web 变更）

- **Web 网页端**：拉取 `origin/main@cee857536f86b32e6782ef4823244f29147cbea6` 构建发布 `web/dist/`（8 个文件与第二节 SHA-256 清单一致）至 `https://chat.aibbm.cn`。
- **客户端版本红线**：本次纯 Web 端样式与布局优化，**不新建 Release Tag**；Windows 桌面端维持 `v2.5.13` 不变，Android 端维持 `v2.5.11` 不变。
