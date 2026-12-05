# 舰桥（Jianqiao）官方网站与四端下载上手指南页面验收报告

- **关联需求与验收单**：[Issue #87](https://github.com/AI-BBM/jianqiao/issues/87)（[PR #88](https://github.com/AI-BBM/jianqiao/pull/88)，commit `cc961f7`） / [Issue #89](https://github.com/AI-BBM/jianqiao/issues/89)
- **验收基线提交**：`origin/main` `cc961f7`（`cc961f7ff8c6bf8cb9c9b54845b3d649ab08d8ff`）
- **测试用例库**：[`docs/test/TEST_CASES.md`](./TEST_CASES.md)（共 71 条可追溯用例，本次新增 `TC-WEB-07` 与 `TC-WEB-08`）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **验收结论**：**通过（PASS，准予运维将 `main@cc961f7` 构建的 `web/dist/` 覆盖部署上线至 `https://chat.aibbm.cn/`）**
  - `web/` Vitest `37/37` 单测、`vite build` 生产产物校验与 `desktop/` `17/17` Electron 兼容单测全部通过，`main@cc961f7` 三端 CI Run [`47508631649`](https://github.com/AI-BBM/jianqiao/actions/runs/47508631649) 全绿；
  - 公开官网源码、`web/dist/` 及浏览器实渲文本均通过**对外保密红线审查**（0 泄露内部协作总线、后台架构、大模型或供应商名称，0 私钥/参考压缩包入仓）；
  - 使用 Playwright 实浏览器对接生产 `web/dist/` 与现网 `https://chat.aibbm.cn/api` 完成 `1280×800`、`390×844` 与 `430×590` 三视口实测：官网自然纵滚、深浅主题、标语逐段点亮、动态版本拉取（`Android v2.4.6` / `Windows v2.4.1`）与接口失败回退、纯前端离线 `<svg>` 二维码零外链、5 Tab 上手指南（含 iPhone 跳转）、8 条 FAQ、`/home` 别名、从官网跳 `/app` 及 `/app` / `/r/:token` / 已登录工作台全功能零回归、零样式污染，全程 0 意外 Console/Page 报错。

---

## 一、自动化测试、构建产物与安全保密红线核查

| 检查项目 | 执行命令 / 范围 | 实测结果 |
| :--- | :--- | :--- |
| GitHub Actions `main` CI | Workflow `CI`（Run [`47508631649`](https://github.com/AI-BBM/jianqiao/actions/runs/47508631649)，SHA `cc961f7ff8c6bf8cb9c9b54845b3d649ab08d8ff`） | `completed / success`（`Web Frontend`、`Android Client`、`Windows Desktop` 全绿） |
| `web/` Vitest 全量单测 | `cd web && npm ci && npm test`（Vitest `v3.2.7`） | **8 files / 37 passed**（`723ms`：`navigation` 5、`onboarding` 5、`systemNotice` 3、`mentions` 3、`rooms` 8、`markdown` 4、`router` 2、`landing` 7） |
| `web/` 生产构建 | `cd web && npm run build`（Vite `v6.4.6`） | `built in 1.16s`（133 modules；静态资源全部位于 `/assets/...`，无 `/static/` 冲突） |
| `desktop/` Electron 兼容单测 | `cd desktop && npm ci && npm test` | **17/17 PASS**（`199.9301 ms`） |
| 公开官网保密红线与密钥扫描 | `git ls-files` + `web/index.html`、`OfficialLandingPage.vue`、`landing.js`、`landing.css`、`qrcode.js` 及全量 `web/dist/` | `SECRET_ARCHIVE_FILES=0`、`PUBLIC_SRC_HITS=0`、`DIST_HITS=0`（零内部总线、架构或大模型名称泄露，零密钥/压缩包入仓） |

### 待运维覆盖部署的 `web/dist/` 精确产物清单（基线 `cc961f7`）

| 产物相对路径 | 实测字节数 | 实测 SHA-256（小写） | 说明 |
| :--- | ---: | :--- | :--- |
| `index.html` | `2441` | `b5248f949517248acf1974bcc5ad9eb02312841e140cf3453d21763925dff747` | 按路径预置 `data-page="landing\|app"` 与三态主题，引用 `/assets/index-B8OoL5vE.js` 与 `/assets/index-B2cmWRXr.css` |
| `icon.svg` | `571` | `dd0d2ad9ff6b4da37d848281862585d302259299b42758852dcbab06ebe55390` | 站点图标（`/icon.svg`） |
| `assets/index-B2cmWRXr.css` | `66176` | `bcf01e4fd45a63126a9e7d9460ed45482046242cdb7ec2971464baecfc5099b7` | 含独立作用域官网样式 `landing.css` 与工作台原版样式 |
| `assets/index-B8OoL5vE.js` | `341403` | `78a8bb2f65cc7b6d6b0f1ca9363fbe8334aad3544151b446510365ac75cd950a` | 含官网 `OfficialLandingPage`、离线 `qrcode.js` 与 `ChatShellApp` |

---

## 二、Playwright 实浏览器多视口验收实证（`web/dist/` + 代理现网 `/api`）

### 2.1 桌面端宽屏（`1280×800`，访问 `/` 与 `/home`）
- **基础布局与自然滚动**：`html[data-page="landing"]`，`title="舰桥 · 专注项目协作与交付的多端实时工作台"`，`scrollWidth=1265, clientWidth=1265`（零横向溢出），`scrollHeight=5444, clientHeight=800`（自然纵向滚动正常），悬浮毛玻璃顶栏含品牌、4 个锚点（`核心特性 / 下载客户端 / 上手指南 / 常见问题`）、深浅主题切换按钮与「打开网页版」，0 Console/Page 报错。
- **深浅主题切换与标语逐段点亮**：切换深色模式 `data-theme="dark"`（`rgb(0, 0, 0)` 背景 / `rgb(245, 245, 245)` 文字）对比清晰；Hero 含动态版本胶囊、主副标题、CTA 与高保真纯 HTML/CSS 工作台预览卡（3 置顶/未读会话 + 进度图卡 + 横滑表格卡）；滚动经过价值标语区时 8 段文字由 `6/8` 逐段点亮至 `8/8`（`.lp-tagline-seg.is-lit`）。
- **四端动态版本下载与离线二维码**：实测 `GET /api/client/version => 200`，页面实时呈现 **`Android v2.4.6`** 与 **`Windows v2.4.1`**；`下载安卓 APK` 指向 `/download/android`，`下载 Windows 安装包 (EXE)` 指向 `/download/desktop`，`立即打开网页版` 指向 `/app`；安卓卡片纯前端生成离线 `<svg>` 二维码（`outerHTML.length=3277`），网络请求列表确认 **0 个外部域名 / 第三方二维码 API 请求**；展开两侧 SHA-256 面板完整显示 `baf08950d3c4ee25c63fb1670e59fb61cc2272721e3e91bd3a83edb51cb7ff42`（Android）与 `efa18a18f04df1425a0748b2adf5415398ce99c6323f599ad41e33c777c08170`（Windows）及「复制」按钮。
- **异常降级与交互完备性**：通过 `page.route` 模拟 `/api/client/version` 返回 `HTTP 500` 时，页面展示 `.lp-fallback-note`（`当前展示默认版本说明，点击下载按钮仍会自动获取服务端最新安装包。`）并回退展示 `v2.4.6` / `v2.4.1` 不白屏；点击 iPhone 卡片「查看添加步骤」准确跳转并选中 `guide-tab-iphone`（`iPhone 主屏幕`），5 个上手指南 Tab（各 3 步）切换正常，8 条 FAQ 手风琴全部展开/收起正常；`/home` 别名路由同样渲染官网；页面渲染 `innerText` 保密扫描 `confLeak=null`。

### 2.2 移动端竖屏（`390×844`，访问 `/`）
- 首屏及滚动至 `#download` 全程 `scrollWidth=390, clientWidth=390`（`overflow=false`）；
- 点击右上角汉堡菜单按钮打开全高抽屉 `#mobileNavDrawer.is-open`（`aria-expanded="true"`，4 项导航链接清晰），点击抽屉内「下载客户端」锚点后抽屉自动关闭（`drawerClosed=true`）并平滑滑至下载区；
- 下载卡片（最大右边界 `366px`）与离线二维码（右边界 `170px`）均无遮挡或截断，0 Console/Page 报错。

---

## 三、原 `/app`、`/r/:token` 与 Electron `430×590` 零回归验收

- **官网跳 `/app` 与 Electron `430×590` 路由验证**：
  - 在 `/` 点击顶栏「打开网页版」平滑进入 `/app`，`document.documentElement.dataset.page` 切换为 `"app"`，标题切换为 `"舰桥"`，无 `.lp-root` 样式残留，`.app-entry-wrap` / `.app-entry-card` 居中显示，`scrollW=430, clientW=430, scrollH=590, clientH=590`；
  - 依次直访 `/app/`、`/r/testroom123`（展示「已识别当前专属项目链接，登录后自动加入」）与 `/unknown-route-check`（自动重定向 `/app`），全部无死循环、无横向溢出；
  - 切换「扫码登录」成功加载 `#qrImg`（`naturalWidth=280`, `complete=true`）；输入未绑定测试号 `19999999999` 点击「获取验证码」触发 `POST /api/users/sms/send => 403`，正常弹出「绑定专属项目链接」弹窗并可点「取消」关闭（触发 403 前 0 Console/Page 报错）。
- **Mock 已登录态工作台（`ChatShellApp.vue`）抽检**：
  - 在 `1280×800` 下拦截认证与房间接口进入 `#chatApp.chat-app.chat-shell` + `#msgList`，`data-page="app"`、`.sidebar-desktop-foot` 正常、无旧版「全部 / 常用 / 不常用」Tab（`legacyTabsPresent=false`）、悬停点击「项目 Alpha」图钉立即移至置顶第 1 位并显示 `.sidebar-pin-tag` 与「已置顶会话」提示；
  - 切至 `390×844` 点击返回列表，底栏 `.mobile-tabbar` 正常展示 `["2消息", "配置"]`，`scrollW=390, clientW=390`，0 Console/Page 报错。
