# 舰桥（jianqiao）Web 端左侧会话列表拖动调宽与右侧自适应占满验收报告

- **关联需求与发版单**：[Issue #185](https://github.com/AI-BBM/jianqiao/issues/185)（[PR #187](https://github.com/AI-BBM/jianqiao/pull/187)，commit `bd07e6fad0b37b6428738e9b5e222608f9baacb3`）/ **本单**：[Issue #188](https://github.com/AI-BBM/jianqiao/issues/188)
- **统一验收基线**：`origin/main` commit `bd07e6fad0b37b6428738e9b5e222608f9baacb3`
- **发布范围说明**：本次为**纯 Web 前端功能与布局优化更新**（无需新建 Release Tag；Windows 桌面端维持现网 `v2.5.13` 不变，Android 严格维持现网 `v2.5.11` 不动；本 `web/dist/` 累积包含 `v2.5.13` 桌面无 Toast 闪动联动 + `#182` 全宽零留白/零外层滚动条/宽表格排版 + `#185` 左侧拖动调宽）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **验收结论**：**通过（PASS，已第一时间回报 PM 并附 `main@bd07e6f` 与 8 文件 `web/dist/` 清单放行上线最新网页端 `https://chat.aibbm.cn`）**——在 `origin/main@bd07e6fad0b37b6428738e9b5e222608f9baacb3` 隔离 worktree 完成代码静态审计与安全红线复核：`web/src/utils/sidebarWidth.js` 导出 `SIDEBAR_WIDTH_STORAGE_KEY = 'jianqiao_sidebar_width_v1'`、默认 `SIDEBAR_DEFAULT_WIDTH = 304`、`SIDEBAR_MIN_WIDTH = 220`、`SIDEBAR_MAX_WIDTH = 520` 与 `CHAT_MAIN_MIN_WIDTH = 420`，通过 `resolveSidebarMaxWidth` / `clampSidebarWidth` / `loadSavedSidebarWidth` / `saveSidebarWidth` 实现边界保护与存储异常安全兜底；`web/src/components/ChatShellApp.vue` 在桌面多房视图挂载 `#sidebarResizeHandle`（8px 居中零占位热区、`role="separator"`、`aria-orientation="vertical"`、`--sidebar-width` 样式变量、Pointer Events 拖拽、双击与 `Home` 重置 `304px`、`ArrowLeft`/`ArrowRight` 步进 `12px`/`Shift+32px` 键盘微调、拖拽态 `is-resizing-sidebar` 防选字及窗口销毁/不可见时自动解绑），并在 `430×590` 紧凑登录窗口切回桌面主窗时完好保留 `preferredSidebarWidth`；`web/src/styles/legacy.css` 通过 `.chat-sidebar { width: var(--sidebar-width, 304px); }`、`.sidebar-resize-handle`（`col-resize` 光标与悬停/拖拽高亮）以及移动端与单房桌面态隐藏样式实现右侧自适应占满剩余空间。Web Vitest **19 文件 `105/105`** 全绿，三端 CI（Run [`48075675157`](https://github.com/AI-BBM/jianqiao/actions/runs/48075675157)）全绿；Playwright 基于生产 `web/dist/` 在 **`1920×1080`**、**`1280×800`**、**`390×844`** 与官网首页 **`/`** 全场景实测全过（零 Console/Page Error）。

---

## 一、源码审计、单测、安全红线与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 源码与契约静态审计 | `web/src/utils/sidebarWidth.js`、`web/src/components/ChatShellApp.vue`、`web/src/styles/legacy.css`、`web/test/sidebar-width.test.js` | **通过** | 1) `sidebarWidth.js` 明确 `220px~520px` 限幅与 `Math.floor(vp - 420)` 右栏最小 `420px` 保护，空值/`NaN`/`QuotaExceededError`/`SecurityError` 全兜底；<br>2) `ChatShellApp.vue` 通过 `preferredSidebarWidth` + `viewportWidth` 动态计算 `sidebarWidth`，经 `#sidebarResizeHandle` 支持 Pointer Events 拖拽、双击与 `Home` 恢复 `304px`、方向键微调，退出/不可见自动清理事件监听，登录窄屏切换不覆写持久化宽度；<br>3) `legacy.css` 设定 `8px` 负边距零占位分隔条、`col-resize` 与强调色提示线，单房桌面（`.is-single-room-desktop`）与移动端（`@media (max-width: 768px)`）严格隐藏 |
| 安全与保密红线扫描 | `web/src/` 与 `web/dist/` 关键词扫描 | **通过** | `SEC_GREP_EXIT=1`、`DIST_SEC_HITS: []`（零海外 CDN、零密钥/OSS 硬编码、零内部协作总线或模型名称泄漏） |
| Web 单元测试与生产构建 | `cd web && npm ci && npm test && npm run build` | **通过** | Vitest **19 文件 `105/105`** 全绿（`1.65s`，含新增 `test/sidebar-width.test.js` 4 项）；`vite v6.4.6` 耗时 `1.21s` 输出 `web/dist/` 共 8 个生产文件（详表见第二节） |
| GitHub Actions 三端 CI | `main@bd07e6f` CI Run [`48075675157`](https://github.com/AI-BBM/jianqiao/actions/runs/48075675157)（PR #187 Run [`48075223904`](https://github.com/AI-BBM/jianqiao/actions/runs/48075223904)） | **通过** | `main@bd07e6f` 耗时 `1m44s` `completed / success`；PR #187 三端 `Web Frontend`、`Windows Desktop`、`Android Client` 全部 `SUCCESS` |

---

## 二、`web/dist/` 生产构建全文件清单（部署 `https://chat.aibbm.cn`）

- **构建基线**：`origin/main` `bd07e6fad0b37b6428738e9b5e222608f9baacb3`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-BA_Z3RYt.js` | `412480` | `3ce2f8a0c089f13c82ebdac8335c96b0ea5f8fe831a86ea02a4bf111a1581412` |
| `assets/index-D1Xcgxl1.css` | `83589` | `79732833319b15c79a3f69963c0f83fff19fe78f107d463a5774616eb0a7b347` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `d16f6e5e170d63a4293b78768128f3937ab0d7fa28b6ec4770231af98745764f` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |

---

## 三、Playwright 真实浏览器三视口与官网 `/` 实测记录（基于生产 `web/dist/`）

在本地静态托管生产 `web/dist/`，于 **`1920×1080`**、**`1280×800`** 与 **`390×844`** 三套视口覆盖 `#sidebarResizeHandle` 拖拽调宽、右侧自适应占满、上下界 clamp、持久化重载、视口缩窄保护、双击/键盘重置、登录窄窗展开还原、移动端隐藏、8 列宽表格及官网 `/` 纵滚等全场景，全程 **`console_errors: 0`**、**`page_errors: 0`**：

| 验证场景 | `1920×1080`（全屏宽屏） | `1280×800`（标准桌面） | `390×844`（移动竖屏） | 结论 |
| :--- | :--- | :--- | :--- | :--- |
| 1. 分隔条呈现与初始布局 | `#sidebarResizeHandle` 可见、`cursor: col-resize`，初始左栏 **`304px`**，右栏 `.chat-main` 占 **`1616px`**（右贴 `1920`）、零外层滚动条 | `#sidebarResizeHandle` 可见、`cursor: col-resize`，初始左栏 **`304px`**，右栏占 **`976px`**（右贴 `1280`）、零外层滚动条 | `#sidebarResizeHandle` 不渲染且不可见（`count: 0`, `visible: false`）；三视图贴满 `390×844` | **通过** |
| 2. 真实鼠标拖拽与边界 clamp | 按住拖动实时触发 `is-resizing-sidebar` / `.is-dragging`：`420px`（右栏 `1500`）与 `240px`（右栏 `1680`）；拖超下界精准限幅 **`220px`**、拖超上界精准限幅 **`520px`** | 同左：`420px`（右栏 `860`）、`240px`（右栏 `1040`）、下界 **`220px`**、上界 **`520px`**，始终零留白零溢出 | N/A（移动端无分隔条） | **通过** |
| 3. `localStorage` 持久化与窄视口保护 | 拖至 **`440px`** 后刷新冷重载精确恢复 **`440px`**；缩至 `800×700` 自动 clamp 至 **`380px`**（右栏保留 `420px`），拉回 `1920×1080` 恢复 **`440px`** | 拖至 **`440px`** 刷新恢复 **`440px`**；缩至 `800×700` clamp 至 **`380px`**，拉回 `1280×800` 恢复 **`440px`** | N/A | **通过** |
| 4. 双击/键盘重置与 `430×590` 登录窄窗保留 | 双击复位 **`304px`**，`ArrowRight` 增至 **`316px`**、`Home` 复位 **`304px`**；预设 `415px` 经 `430×590` 登录再展宽后无损恢复 **`415px`** | 双击复位 **`304px`**，`ArrowRight` **`316px`**、`Home` **`304px`**；经 `430×590` 登录展开无损恢复 **`415px`** | N/A | **通过** |
| 5. #182/`v2.5.13`/官网 `/` 全回归 | 8 列表格 `623 / 623` 不断字、`docScrollHeight=1080`；SSE 触发桌面闪动 `0` 次 `Notification` 构造；深色主题零溢出；登出与访 `/` `landing_scrollable=true`，`0` 报错 | 8 列表格 `623 / 623` 不断字、`docScrollHeight=800`；桌面闪动 `0` `Notification`；深色零溢出；登出与 `/` 正常，`0` 报错 | 8 列表格气泡内横滚（`623 / 239`）、`docScrollWidth=390`、`docScrollHeight=844`；桌面闪动/深色/登出/官网 `/` 全绿，`0` 报错 | **通过** |

---

## 四、上线执行提示（纯 Web 变更）

- **Web 网页端**：拉取 `origin/main@bd07e6fad0b37b6428738e9b5e222608f9baacb3` 构建发布 `web/dist/`（8 个文件与第二节 SHA-256 清单一致）至 `https://chat.aibbm.cn`。
- **客户端版本红线**：本次纯 Web 前端布局优化，**不新建 Release Tag**；Windows 桌面端维持现网 `v2.5.13` 不变，Android 端维持现网 `v2.5.11` 不变。
