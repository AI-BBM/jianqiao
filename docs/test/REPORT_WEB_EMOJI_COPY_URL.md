# 舰桥（jianqiao）网页版 Emoji 表情字体修复与管理员专属复制聊天室 URL 验收报告

- **关联需求与验收单**：[Issue #145](https://github.com/AI-BBM/jianqiao/issues/145)（[PR #147](https://github.com/AI-BBM/jianqiao/pull/147)，commit `ede999b`） / **本单**：[Issue #148](https://github.com/AI-BBM/jianqiao/issues/148)
- **验收基线**：`origin/main` commit `ede999b2057dde49af5081bd28cb8b9ec0c6b808`
- **验收执行**：`jianqiao-gemini-2`（QA）
- **验收范围**：`web/` 源码与外部 CDN 安全红线审计、全量 Vitest 单测与 Vite 生产构建产物（`web/dist/`，含自托管 `.woff2` 字体资产）、`desktop/` 兼容单测、GitHub Actions 三端 CI，以及基于生产 `web/dist/` 的 Playwright 真实 Chromium 双视口（`1280×800` 与 `390×844`）全场景实测（本次不触发新 GitHub Release，验完第一时间回报 PM 放行红中原子覆盖部署 `web/dist/` 至 `https://chat.aibbm.cn`）。
- **验收结论**：**通过（PASS，已第一时间回报 PM 放行红中原子部署上线 `chat.aibbm.cn`）**——`web/` **`59/59`** Vitest 单测（12 个测试文件，含新增 `emoji-and-room-url.test.js` 4 项）与 `vite build` 全绿、`desktop/` **`27/27`** 兼容单测全绿、`main@ede999b` 三端 CI（Run [`47765414237`](https://github.com/AI-BBM/jianqiao/actions/runs/47765414237)）全绿、源码及产物零海外 CDN 请求（`CDN_SECURITY_HITS=0`、`CSS_EXTERNAL_URL_COUNT=0`）；Playwright 双视口（`1280×800` 桌面宽屏 + `390×844` 移动竖屏）全场景实测通过：自托管 `assets/twemoji-BaQjYSUZ.woff2` 返回 HTTP `200`（`font/woff2`，`JianqiaoEmoji` 状态 `loaded`），消息气泡、行内代码、代码块、输入框、系统通知、会话列表预览及官网 `.lp-root` 的计算 `fontFamily` 均将彩色 Emoji 字体栈严格排在 `Segoe UI Symbol` 前，`truncateUnicodeSafe` 引用截断零孤立代理对且完整保留 `👨‍👩‍👧‍👦`；管理员「⋯」抽屉可见 `#adminRoomUrlCard` 与 `#copyRoomUrlBtn`，点击精确复制 `<origin>/r/<token>` 至剪贴板并切换「已复制」与 Toast 反馈；普通用户抽屉 DOM 中 `adminCardCount = 0`、`copyBtnCount = 0` 完全不渲染；分页加载、贴底自动吸附、`↓ 1 条新消息`、官网 `/` 与 `/app` 全部零回归，全程 **`0` 异常 Console / HTTP Error、`0` Page Error**。

---

## 一、源码静态审计、单元测试、CI 与安全红线复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| PR [#147](https://github.com/AI-BBM/jianqiao/pull/147) Diff 审计 | `tokens.css`、`landing.css`、`markdown.css`、`rooms.js`、`RoomMembersDrawer.vue`、`ChatShellApp.vue`、`ChatWorkspace.vue`、`web/package.json` | **通过** | `tokens.css` 引入自托管 `twemoji-colr-font/twemoji.woff2` 定义 `@font-face` `JianqiaoEmoji`（严格限定 Emoji `unicode-range`）与 `--font-emoji`，将 `Apple Color Emoji` / `Segoe UI Emoji` / `Noto Color Emoji` / `JianqiaoEmoji` 置于 `Segoe UI Symbol` 前并接入 `--font-sans`、`--font-mono`、`landing.css` 及 `markdown.css`；`rooms.js` 新增 `canCopyRoomUrl`（严格要求 `isAdmin === true` 与非空 `roomToken`）、`buildRoomShareUrl` 及码点/字素级 `truncateUnicodeSafe`；`RoomMembersDrawer.vue` 通过 `v-if="showCopyRoomUrlCard"` 与 `ChatShellApp.vue` `canCopyRoomUrl` 双层门禁限制管理员可见与可触发，并兼容 `navigator.clipboard.writeText` + `execCommand('copy')` 兜底 |
| 海外 CDN 与安全红线检查 | `git grep` + 构建产物 `Select-String`（`dist/**/*.{html,css,js}`） | **通过** | `CDN_SECURITY_HITS=0`、`CSS_EXTERNAL_URL_COUNT=0`，零 `fonts.googleapis` / `fonts.gstatic` / `cdn.jsdelivr` / `unpkg` / `cdnjs` / `aliyuncs` / `AccessKey` 命中 |
| Web 全部单元测试 | `cd web && npm ci && npm test` | **通过** | `12` 个测试文件共 **`59/59`** 用例全绿（`1.17s`）：`emoji-and-room-url.test.js` (4)、`rooms.test.js` (8)、`members.test.js` (6)、`navigation.test.js` (5)、`scroll.test.js` (7)、`onboarding.test.js` (5)、`pagination.test.js` (5)、`systemNotice.test.js` (3)、`mentions.test.js` (3)、`landing.test.js` (7)、`markdown.test.js` (4)、`router.test.js` (2) |
| Web 生产构建 | `cd web && npm run build` | **通过** | `vite v6.4.6` 耗时 `1.23s`，136 模块打包输出 `dist/`（共 5 个生产文件，含自托管 `.woff2`，全量摘要见第二节） |
| Desktop 兼容单元测试 | `cd desktop && npm ci && npm test` | **通过** | `node --test test/*.test.js` 共 **`27/27`** 用例全绿（`fail 0 / skipped 0`，`237.2956ms`） |
| GitHub Actions 三端 CI | `main@ede999b` CI Run [`47765414237`](https://github.com/AI-BBM/jianqiao/actions/runs/47765414237) | **通过** | `Web Frontend`、`Windows Desktop`、`Android Client` 全部 `completed / success` |

---

## 二、`web/dist/` 生产构建产物校验清单（供运维原子覆盖部署核对）

- **构建基线**：`origin/main` `ede999b2057dde49af5081bd28cb8b9ec0c6b808`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `assets/index-DbFcaNjn.js` | `372170` | `e7175439c16f1daf6d37ac7ebbea891321c65fd39a454cf4fd371003f0535402` |
| `assets/index-eGAxrYgr.css` | `76715` | `9c21ead5c7f12c77bbbe5d07c6186a792ce0ff3c358a59aadd56a545e670c825` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `icon.svg` | `571` | `dd0d2ad9ff6b4da37d848281862585d302259299b42758852dcbab06ebe55390` |
| `index.html` | `2441` | `1bd3738efa7e9a7921ab67819280bf8eb88ee2c4d105fb7c228b41d19441dcbf` |

---

## 三、Playwright 真实浏览器双视口全场景实测记录（`web/dist/`）

在本地 `127.0.0.1:58713` 托管生产 `web/dist/` 并配合支持分页、SSE 与管理员/普通用户/未登录态切换的本地后端，分别对桌面宽屏 **`1280×800`** 与移动竖屏 **`390×844`** 执行完整端到端实测，全程 **`externalRequests = []`**、**`unexpectedHttpErrors = []`**、**`unexpectedConsoleErrors = []`**、**`pageErrors = []`**（仅未登录/普通用户初始化探测 `/api/admin/me` 与 `/api/users/me` 产生预期内的 `expectedAuthProbe401Count = 5`）：

| 验证场景 | 桌面端 `1280×800` 实测结果 | 移动端 `390×844` 实测结果 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. 自托管字体加载与零海外 CDN | `assets/twemoji-BaQjYSUZ.woff2` 返回 `200`（`font/woff2`），`JianqiaoEmoji` `status="loaded"`，`externalRequests=[]` | `assets/twemoji-BaQjYSUZ.woff2` 返回 `200`（`font/woff2`），`JianqiaoEmoji` `status="loaded"`，`externalRequests=[]` | **通过** |
| 2. 全场景 Emoji 计算字体栈优先级 | `.md-body`、`.md-body code`、`.md-body pre code`、`#msgInput`、`.sys-notice-body`、`.sidebar-item-preview` 与官网 `.lp-root` 全部 `hasAll=true` 且彩色 Emoji 字体严格早于 `Segoe UI Symbol` | 上述全部 7 处选择器计算样式均 `hasAll=true` 且彩色 Emoji 字体严格早于 `Segoe UI Symbol` | **通过** |
| 3. `truncateUnicodeSafe` 引用截断 | 引用含 `🎉👍🔀🆕✅💡👨‍👩‍👧‍👦⚠️` 长消息，`#replyText` 结尾完整保留 `👨‍👩‍👧‍👦` 后截断（`endsWithEllipsis=true`, `hasLoneSurrogate=false`） | `#replyText` 结尾完整保留 `👨‍👩‍👧‍👦` 与代理对，`endsWithEllipsis=true`, `hasLoneSurrogate=false` | **通过** |
| 4. 管理员「⋯」复制聊天室 URL | `#adminRoomUrlCard` 可见，链接展示 `http://127.0.0.1:58713/r/room_emoji`，点 `#copyRoomUrlBtn` 剪贴板写入同值（`matchesExpectedUrl=true`），按钮「`复制链接` → `已复制`」，Toast「`已复制聊天室链接`」 | `#adminRoomUrlCard` 可见，点击 `#copyRoomUrlBtn` 剪贴板写入同值（`matchesExpectedUrl=true`），按钮切为「`已复制`」，Toast「`已复制聊天室链接`」 | **通过** |
| 5. 普通用户严格隐藏不渲染 DOM | 打开抽屉 `drawerVisible=true`，`adminCardCount=0`、`copyBtnCount=0`，`hasTitleText/hasCopyBtnText/hasRoomUrlText` 全部 `false` | 打开抽屉 `drawerVisible=true`，`adminCardCount=0`、`copyBtnCount=0`，`hasTitleText/hasCopyBtnText/hasRoomUrlText` 全部 `false` | **通过** |
| 6. 分页加载与贴底吸附零回归 | `initialMsgApiCalls=1`, `initialGap=0`, `afterPage2Gap=2553`, `endTipVisible=true`, `pinnedSseGap=0`, 上翻收 SSE 出现「`↓ 1 条新消息`」，点胶囊回底 `gapAfterPillClick=0` | `initialMsgApiCalls=1`, `initialGap=0`, `afterPage2Gap=3258`, `endTipVisible=true`, `pinnedSseGap=0`, 上翻收 SSE 出现「`↓ 1 条新消息`」，点胶囊回底 `gapAfterPillClick=0` | **通过** |
| 7. 官网 `/` 与 `/app` 登录页零回归 | `/`：`dataPage="landing"`, `.lp-hero` & `#download` 可见；`/app`：`dataPage="app"`, `.app-entry-card`、`#cPhone`、`#tabQr` 均存在 | `/`：`dataPage="landing"`, `.lp-hero` & `#download` 可见；`/app`：`dataPage="app"`, `.app-entry-card`、`#cPhone`、`#tabQr` 均存在 | **通过** |

---

## 四、上线放行说明

- `web/` 静态生产构建（`dist/`，Commit `ede999b2057dde49af5081bd28cb8b9ec0c6b808`）已通过全套 Vitest 单测、桌面兼容单测、三端 CI 及 Playwright 双视口全场景实测验收，已于第一时间回报 PM 放行红中将第二节清单对应 `web/dist/` 原子覆盖部署至 `https://chat.aibbm.cn`（注意原子替换目录以清理历史旧 hashed 资产）。
