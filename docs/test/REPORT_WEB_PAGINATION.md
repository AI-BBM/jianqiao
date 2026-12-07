# 舰桥（jianqiao）独立 Vue 3 网页端聊天室消息分页加载优化（首屏最新 30 条 + 上滚自动分批加载）验收报告

- **关联需求与验收单**：[Issue #134](https://github.com/AI-BBM/jianqiao/issues/134)（[PR #135](https://github.com/AI-BBM/jianqiao/pull/135)，commit `acb0348`） / **本单**：[Issue #136](https://github.com/AI-BBM/jianqiao/issues/136)
- **验收基线**：`origin/main` commit `acb0348`（`acb0348facc9c7f80613c1e7c37809360bb6a7fa`）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **验收范围**：`web/` 源码与安全红线审计、全量 Vitest 单测与 Vite 生产构建产物（`web/dist/`）、`desktop/` 兼容单测、GitHub Actions 三端 CI，以及基于生产 `web/dist/` 的 Playwright 真实 Chromium 双视口（`1280×800` 与 `390×844`）全场景分页与防级联实测（本次不触发新 GitHub Release，验完第一时间回报 PM 协调红中覆盖部署 `web/dist/` 至 `https://chat.aibbm.cn`）。
- **验收结论**：**通过（PASS，已第一时间回报 PM 放行协调红中部署上线 `chat.aibbm.cn`）**——`web/` **`55/55`** Vitest 单测（11 套文件，含新增 `pagination.test.js` 5 项与既有 `scroll.test.js` 7 项）与 `vite build` 全绿、`desktop/` **`17/17`** 兼容单测全绿、`main@acb0348` 三端 CI（Run [`47754164225`](https://github.com/AI-BBM/jianqiao/actions/runs/47754164225)）全绿、安全红线零命中；Playwright 双视口（`1280×800` 桌面宽屏 + `390×844` 移动竖屏）全场景实测通过：进房首屏严格仅发出 **1 次** `limit=30` 请求且贴底（`gap=0`）静置零级联；上滚进入顶部阈值（`<=120px`）自动触发 `before_id` 翻页并展示 `#historyLoadingTip`，头插后阅读锚点精确补偿（桌面 `scrollTop=3355 / gap=2748`、移动 `scrollTop=4764 / gap=4087`）零跳屏且不连拉下一页；30 整数倍边界（60 条）收到空页 `[]` 后平滑展示「已显示全部历史消息」且不再发重复请求；快速切房竞态零串房（`hasSlowLeak=false`）、接口 500 失败保留 `#loadMoreBtn` 可重试成功；Issue #95 贴底自动吸附与 `↓ 2 条新消息`、官网 `/` 与登录页 `/app` 全部零回归，全程 **`0` 异常 Console Error / `0` Page Error**。

---

## 一、源码静态审计、单元测试、CI 与安全红线复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| PR [#135](https://github.com/AI-BBM/jianqiao/pull/135) Diff 审计 | `web/src/api/client.js`、`scroll.js`、`ChatShellApp.vue`、`ChatWorkspace.vue`、`legacy.css`、`web/test/pagination.test.js` | **通过** | `client.js` 导出 `ROOM_MESSAGE_PAGE_SIZE = 30` 并兼容服务端 `has_more` 布尔优先 + 长度兜底；`scroll.js` 新增 `TOP_LOAD_THRESHOLD_PX = 120`、`shouldTriggerLoadMoreOnScroll`（屏蔽 `initialLoading`/`!roomScrollReady`/`isProgrammaticScroll`/`isPrependingHistory`/未溢出列表/非上滚）、`computePrependedScrollTop` 与 `mergeOlderMessagesPage`；`ChatShellApp.vue` 引入 `roomLoadSeq` + `activeRoomToken` 双重防串房保护与 `initialLoading`；`ChatWorkspace.vue` 在 `performScrollToBottom` 完成后开放 `roomScrollReady` 并通过 `prependReleaseRaf` 复位 `hasUserScrolled = false` 杜绝级联连拉 |
| 安全红线检查 | `git ls-files` & `web/src/**` & `desktop/src/**` | **通过** | `BAD_FILES=0`（无密钥/证书/压缩包入仓），零阿里云/OSS 硬编码；仅 3 处既有受控 `v-html`（`markdown-it` `html: false`、纯前端 SVG 二维码与安全系统通知） |
| Web 全部单元测试 | `cd web && npm ci && npm test` | **通过** | `11` 个测试文件共 **`55/55`** 用例全绿（`867ms`）：`pagination.test.js` (5)、`scroll.test.js` (7)、`onboarding.test.js` (5)、`navigation.test.js` (5)、`members.test.js` (6)、`mentions.test.js` (3)、`systemNotice.test.js` (3)、`rooms.test.js` (8)、`markdown.test.js` (4)、`router.test.js` (2)、`landing.test.js` (7) |
| Web 生产构建 | `cd web && npm run build` | **通过** | `vite v6.4.6` 耗时 `1.14s`，136 模块打包输出 `dist/`（共 4 个生产文件，全量摘要见第二节） |
| Desktop 兼容单元测试 | `cd desktop && npm ci && npm test` | **通过** | `node --test test/*.test.js` 共 **`17/17`** 用例全绿（`fail 0 / skipped 0`，`193.5327ms`） |
| GitHub Actions CI | `main@acb0348` CI Run [`47754164225`](https://github.com/AI-BBM/jianqiao/actions/runs/47754164225) | **通过** | 三端作业（`Web Frontend` / `Android Client` / `Windows Desktop`）均 `completed / success` |

---

## 二、`web/dist/` 生产构建产物校验清单（供运维覆盖部署核对）

- **构建基线**：`origin/main` `acb0348facc9c7f80613c1e7c37809360bb6a7fa`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `assets/index-B07xwNsn.css` | `74753` | `4bf42bb59a62c6023bf90873edf7e1d64973bb953d7a14f9dacebc8fbf51b366` |
| `assets/index-CUTtZknA.js` | `369331` | `9d928298c1e927cf62eaa10de1eda827ae5fcfeab619e2075afc1e71a3f5cb18` |
| `icon.svg` | `571` | `dd0d2ad9ff6b4da37d848281862585d302259299b42758852dcbab06ebe55390` |
| `index.html` | `2441` | `a2b4d3fc48a99278f4a32cc773f6e953bbb914cb692df3f8ed09f72b96058d67` |

---

## 三、Playwright 真实浏览器双视口全场景实测记录（`web/dist/`）

在本地 `127.0.0.1:55135` 托管生产 `web/dist/` 并配合支持 `before_id` / `limit` / `has_more`（含 30 整数倍空页边界、250~350ms 延迟与可控 500 错误及真实 SSE 流）的本地后端，分别对桌面宽屏 **`1280×800`** 与移动竖屏 **`390×844`** 执行完整端到端实测，全程 **`unexpected_console_errors = 0`**、**`page_errors = 0`**（仅模拟 HTTP 500 失败重试用例产生预期内的 `expected_500_logs = 1`）：

| 验证场景 | 桌面端 `1280×800` 实测数值 | 移动端 `390×844` 实测数值 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. 进房首屏仅拉最新 30 条 + 零级联（`room_90`） | 仅 1 次 `/messages?limit=30`，`msgCount=30`，`scrollTop=2748`, `clientHeight=668`, `scrollHeight=3416`, **`gap=0`**，静置 750ms 无多余请求 | 仅 1 次 `/messages?limit=30`，`msgCount=30`，`scrollTop=4087`, `clientHeight=738`, `scrollHeight=4825`, **`gap=0`**，静置 750ms 无多余请求 | **通过** |
| 2. 上滚近顶（`<=120px`）自动加载 + 锚点不跳 + 零级联 | 自动触发 1 次 `before_id=61&limit=30`，观测到 `#historyLoadingTip`，`msgCount=60`，`scrollTop=3355`, `scrollHeight=6771`, **`gap=2748` 精确守恒**，静置 600ms 零级联 | 自动触发 1 次 `before_id=61&limit=30`，观测到 `#historyLoadingTip`，`msgCount=60`，`scrollTop=4764`, `scrollHeight=9589`, **`gap=4087` 精确守恒**，静置 600ms 零级联 | **通过** |
| 3. 30 整数倍边界（`room_exact60`，60 条）空页收口 | `30` (`scrollTop=2514, gap=0`) → `before_id=31` (`60`, `scrollTop=2799, gap=2834`) → `before_id=1` 返回 `[]` 收口 `#historyEndTip`（「**已显示全部历史消息**」），`#loadMoreBtn` 隐藏且再滑 0 请求 | `30` (`scrollTop=3148, gap=0`) → `before_id=31` (`60`, `scrollTop=3184, gap=3788`) → `before_id=1` 返回 `[]` 收口 `#historyEndTip`（「**已显示全部历史消息**」），`#loadMoreBtn` 隐藏且再滑 0 请求 | **通过** |
| 4a. 快速切房竞态隔离（`room_slow` 350ms → `room_90`） | 当前房间 `分页压测90条群`，**`hasSlowLeak=false`** | 当前房间 `分页压测90条群`，**`hasSlowLeak=false`** | **通过** |
| 4b. `before_id` 接口 500 失败保留按钮 + 点击重试 | 弹出 toast「模拟历史加载临时失败」，`#loadMoreBtn` 保留，点击后拉取成功 **`msgCount=60`** | 弹出 toast「模拟历史加载临时失败」，`#loadMoreBtn` 保留，点击后拉取成功 **`msgCount=60`** | **通过** |
| 5. Issue #95 贴底自动吸附与 `↓ N 条新消息` 零回归 | 贴底收 SSE `msgCount=31, gap=0`；上翻收 2 SSE `scrollTop=2302→2302` 显示 **`↓ 2 条新消息`**；发己方消息 `msgCount=34, gap=0`；点胶囊回底 `gap=0` | 贴底收 SSE `msgCount=31, gap=0`；上翻收 2 SSE `scrollTop=3641→3641` 显示 **`↓ 2 条新消息`**；发己方消息 `msgCount=34, gap=0`；点胶囊回底 `gap=0` | **通过** |
| 6. 官网 `/` 与登录页 `/app` 零回归抽检 | `/`：`dataPage="landing"`, `.lp-hero` 与 `#download` 正常；`/app`：`dataPage="app"`, `.app-entry-card`、`#cPhone`、`#tabQr` 正常，**`0` Console / Page 报错** | — | **通过** |

---

## 四、上线放行说明

- `web/` 静态生产构建（`dist/`，Commit `acb0348facc9c7f80613c1e7c37809360bb6a7fa`）已通过全套 Vitest 单测、三端 CI 及 Playwright 双视口全场景实测验收，已于第一时间回报 PM 交由红中将 `web/dist/` 覆盖部署至 `https://chat.aibbm.cn`（可对照第二节 `dist/` 字节数与 SHA-256 清单核验）。
