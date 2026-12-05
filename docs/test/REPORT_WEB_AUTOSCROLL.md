# 舰桥（jianqiao）独立 Vue 3 网页端新消息贴底自动吸附滚动修复验收报告

- **关联需求与验收单**：[Issue #95](https://github.com/AI-BBM/jianqiao/issues/95)（[PR #96](https://github.com/AI-BBM/jianqiao/pull/96)，commit `9834766`） / [Issue #97](https://github.com/AI-BBM/jianqiao/issues/97)
- **验收基线**：`origin/main` commit `9834766`（`9834766146d93cc391ea315d5b2d2e45cd0131ae`）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **验收范围**：`web/` 单元测试与 Vite 生产构建产物（`web/dist/`）、`desktop/` 兼容单元测试、GitHub Actions 三端 CI，以及基于生产 `web/dist/` 的 Playwright 真实 Chromium 双视口（`1280×800` 与 `390×844`）贴底自动吸附全场景实测（本次不触发新 GitHub Release，验完放行运维覆盖部署 `web/dist/` 至 `https://chat.aibbm.cn`）。
- **验收结论**：**通过（PASS）**——`web/` **`44/44`** Vitest 单测（9 套文件，含新增 `scroll.test.js` 7 项）与 `vite build` 全绿、`desktop/` **`17/17`** 兼容单测全绿、`main@9834766` 三端 CI 全绿、安全红线零命中；Playwright 双视口（`1280×800` 桌面宽屏 + `390×844` 移动竖屏）全场景实测通过：进房首刷、连续 SSE 来信、输入框增高/展开 `+` 面板/引用回复条/视口缩放/异步图片加载均保持精确贴底（`gap = 0px`）不误解绑；主动上翻历史后收 2 条新消息阅读偏移 `scrollTop` 丝毫不漂移并显示 **`↓ 2 条新消息`**；发己方消息强滚回底、点 `↓ N 条新消息` 平滑回底恢复吸附、顶部加载更早历史按新增高度差精准补偿保位、`/` 官网与 `/app` 登录页零回归，全程 **0 Console Error / 0 Page Error**。

---

## 一、源码静态审计、单元测试、CI 与安全红线复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| PR [#96](https://github.com/AI-BBM/jianqiao/pull/96) Diff 审计 | `web/src/utils/scroll.js`、`ChatWorkspace.vue`、`ChatShellApp.vue`、`legacy.css`、`web/test/scroll.test.js` | **通过** | `scroll.js` 新增 `detectGeometryChange` 与 `createScrollController` 状态机（`NEAR_BOTTOM_TOLERANCE_PX = 80`、`JUMP_SHOW_THRESHOLD_PX = 200`）；`ChatWorkspace.vue` 接入 `ResizeObserver`（监听 `listRef` 与 `contentWrapRef`）、`load` 事件捕获（`IMG/VIDEO/IFRAME`）、`window`/`visualViewport` `resize`、前台 `focus`/`visibilitychange` 重锁、双 rAF + `wheel`/`touchstart` 意图取消程序性滚动守卫，以及 `scrollBottomBtn`（`↓ N 条新消息` / `↓ 回到底部`）；`legacy.css` 强制 `#msgList` `scroll-behavior: auto` 避免瞬时贴底动画漂移 |
| 安全红线检查 | `git ls-files` & `web/src/**` & `desktop/src/**` | **通过** | `BAD_FILES=0`、`ALIYUN_OSS_HITS=0`（无密钥/证书/压缩包入仓，无阿里云直连硬编码） |
| Web 全部单元测试 | `cd web && npm ci && npm test` | **通过** | `9` 个测试文件共 **`44/44`** 用例全绿（`846ms`）：`scroll.test.js` (7)、`onboarding.test.js` (5)、`navigation.test.js` (5)、`mentions.test.js` (3)、`systemNotice.test.js` (3)、`rooms.test.js` (8)、`markdown.test.js` (4)、`router.test.js` (2)、`landing.test.js` (7) |
| Web 生产构建 | `cd web && npm run build` | **通过** | `vite v6.4.6` 耗时 `1.17s`，133 模块打包输出 `dist/`（共 4 个生产文件，全量摘要见第二节） |
| Desktop 兼容单元测试 | `cd desktop && npm ci && npm test` | **通过** | `node --test test/*.test.js` 共 **`17/17`** 用例全绿（`fail 0 / skipped 0`，`198.854ms`） |
| GitHub Actions CI | `main@9834766` CI Run [`47522576358`](https://github.com/AI-BBM/jianqiao/actions/runs/47522576358) | **通过** | 三端作业（`Web Frontend` / `Android Client` / `Windows Desktop`）均 `completed / success` |

---

## 二、`web/dist/` 生产构建产物校验清单（供运维覆盖部署核对）

- **构建基线**：`origin/main` `9834766146d93cc391ea315d5b2d2e45cd0131ae`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `assets/index-B7f1q3-g.css` | `66366` | `98db705365a8746f406c6e8b9d5cd4863be95a2aa6ecd9c9953b92e31b2b8322` |
| `assets/index-Dv1Ms9HY.js` | `347913` | `0a1b8e3dad5ae5ac96fd3fe833ba70b04d63561633bd916edc117c70f99682e1` |
| `icon.svg` | `571` | `dd0d2ad9ff6b4da37d848281862585d302259299b42758852dcbab06ebe55390` |
| `index.html` | `2441` | `999904458c81990963503280544a54c647e4e9dfc154902c7d77def6b458c5a2` |

---

## 三、Playwright 真实浏览器双视口全场景实测记录（`web/dist/`）

在本地 `127.0.0.1:4179` 托管生产 `web/dist/` 并配合真实 SSE 流与延迟 PNG 附件接口，分别对桌面宽屏 **`1280×800`** 与移动竖屏 **`390×844`** 执行完整状态机闭环实测，全程 **`consoleErrors = 0`**、**`pageErrors = 0`**：

| 验证场景 | 桌面端 `1280×800` 实测数值 | 移动端 `390×844` 实测数值 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. 进房首刷自动落底（25 条历史长消息） | `scrollTop=2581`, `clientHeight=668`, `scrollHeight=3249`, **`gap=0`**, `btnVisible=false` | `scrollTop=3685`, `clientHeight=738`, `scrollHeight=4423`, **`gap=0`**, `btnVisible=false` | **通过** |
| 2. 贴底态连续接收 3 条 SSE 新消息 | `msgCount=28`, `scrollTop=3036`, `scrollHeight=3704`, **`gap=0`**, `btnVisible=false` | `msgCount=28`, `scrollTop=4281`, `scrollHeight=5019`, **`gap=0`**, `btnVisible=false` | **通过** |
| 3a. 贴底态输入框 5 行增高（压缩列表高度） | `clientHeight: 668→583`, `scrollTop=3121`, **`gap=0`** | `clientHeight: 738→653`, `scrollTop=4366`, **`gap=0`** | **通过** |
| 3b. 贴底态展开 `+` 附件面板 | `clientHeight: 668→550`, `scrollTop=3154`, **`gap=0`** | `clientHeight: 738→620`, `scrollTop=4399`, **`gap=0`** | **通过** |
| 3c. 贴底态点击「引用回复」展示 `#replyBanner` | `clientHeight: 668→629`, `scrollTop=3075`, **`gap=0`** | `clientHeight: 738→699`, `scrollTop=4320`, **`gap=0`** | **通过** |
| 3d. 贴底态浏览器视口高度缩减 `180px` 并恢复 | 缩减 `clientHeight=490, gap=0` → 恢复 `clientHeight=670, gap=0` | 缩减 `clientHeight=560, gap=0` → 恢复 `clientHeight=740, gap=0` | **通过** |
| 3e. 贴底态接收延迟加载图片（`320×420` PNG） | `scrollHeight: 3704→4089`, `scrollTop=3419`, **`gap=0`** | `scrollHeight: 5019→5404`, `scrollTop=4664`, **`gap=0`** | **通过** |
| 3f. 几何变化结束后继续接收 SSE 新消息 | `msgCount=30`, `scrollTop=3523`, `scrollHeight=4193`, **`gap=0`**, `btnVisible=false` | `msgCount=30`, `scrollTop=4792`, `scrollHeight=5532`, **`gap=0`**, `btnVisible=false` | **通过** |
| 4. 上翻 `650px` 后接收 2 条他人 SSE 新消息 | `scrollTop` 保持 `2873 → 2873` 不动（`gap: 650→859`），显示 **`↓ 2 条新消息`**（`hasUnread=true`） | `scrollTop` 保持 `4142 → 4142` 不动（`gap: 650→859`），显示 **`↓ 2 条新消息`**（`hasUnread=true`） | **通过** |
| 5. 上翻未读态下发送己方消息强制滚底 | `msgCount=33`, `scrollTop=3836`, `scrollHeight=4506`, **`gap=0`**, 胶囊清零隐藏 | `msgCount=33`, `scrollTop=5104`, `scrollHeight=5844`, **`gap=0`**, 胶囊清零隐藏 | **通过** |
| 6a. 再上翻收 1 条新消息后点击 `↓ 1 条新消息` 回底并续吸 | `↓ 1 条新消息` → 点击回底 `gap=0` → 再来 SSE 消息 `msgCount=35, scrollTop=4044, gap=0` | `↓ 1 条新消息` → 点击回底 `gap=0` → 再来 SSE 消息 `msgCount=35, scrollTop=5337, gap=0` | **通过** |
| 6b. 滑至顶部点击「加载更早消息」（翻页保位不跳底） | `scrollTop: 0→1912`, `scrollHeight: 4714→6626`（增量 `+1912px` 完全匹配），`gap=4044` 保持不变 | `scrollTop: 0→2616`, `scrollHeight: 6077→8693`（增量 `+2616px` 完全匹配），`gap=5337` 保持不变 | **通过** |
| 7. 官网 `/` 与 `/app` 登录页零回归抽检 | `/`：`dataPage="landing"`, `.lp-hero` 与 `#download` 正常；`/app`：`dataPage="app"`, `.app-entry-card`、`#cPhone`、`#tabQr` 正常，**`0` Console / Page 报错** | — | **通过** |

---

## 四、上线放行说明

- `web/` 静态生产构建（`dist/`，Commit `9834766`）已通过全套 Vitest 单测、三端 CI 及 Playwright 双视口贴底吸附全场景实测验收，可立即交由运维将 `web/dist/` 覆盖部署至 `https://chat.aibbm.cn`（可对照第二节 `dist/` 字节数与 SHA-256 清单核验）。
