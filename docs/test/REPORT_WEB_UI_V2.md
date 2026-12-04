# 舰桥（Jianqiao）独立 Vue 3 网页端原版视觉还原与微信式会话置顶验收报告

- **关联 Issue**：[Issue #73](https://github.com/AI-BBM/jianqiao/issues/73)（覆盖 [Issue #67](https://github.com/AI-BBM/jianqiao/issues/67) / [PR #69](https://github.com/AI-BBM/jianqiao/pull/69) 与 [Issue #71](https://github.com/AI-BBM/jianqiao/issues/71) / [PR #72](https://github.com/AI-BBM/jianqiao/pull/72)）
- **最终验收基线提交**：`b899e31394a1ba96807d2596590b86f402fd8507`（`main`）
- **测试用例库**：[`docs/test/TEST_CASES.md`](./TEST_CASES.md)（共 65 条可追溯用例，含本次新增 `TC-WEB-05~06` 及同步更新 `TC-WEB-01/03/04`）
- **执行日期**：2026-12-05（UTC `2026-12-04T19:20~19:26Z`）
- **验收结论**：**全面通过（准予运维将 `main@b899e31` 构建的 `web/dist/` 重新切流上线至 `https://chat.aibbm.cn`）**
  - 三端自动化回归、30/30 Vitest 单测、17/17 Desktop 兼容单测、Vite 生产构建产物与安全红线核查全部 PASS；
  - 对接实际生产的 `web/dist/`（`vite preview`）与代理现网接口的 `vite` 服务完成 `430×590`、`390×844`、`1280×800` 三视口 Playwright 实测：登录路由零报错、1:1 原版视觉骨架还原完整、移除「常用/不常用」Tab、多会话置顶 `[C, B, A]` 持久化、新消息普通区最顶上浮与右键/悬停/移动端长按操作全绿通过且 0 Console/Page 报错。

---

## 一、`web/` 自动化测试、生产构建与安全红线核查（基线 `b899e31`）

| 检查项目 | 执行命令 / 工作流 | 实测结果 |
| :--- | :--- | :--- |
| GitHub Actions `main` CI | Workflow `CI`（Run ID [`47406989645`](https://github.com/AI-BBM/jianqiao/actions/runs/47406989645)，SHA `b899e31394a1ba96807d2596590b86f402fd8507`） | `completed / success`（`Web Frontend`、`Android Client`、`Windows Desktop` 三 Job 全绿） |
| 密钥 / 参考压缩包跟踪检查 | `git ls-files "*.zip" "*.tar*" "*.7z" "*.rar" "*.jks" "*.keystore" "*.pfx" "*.p12" "*.pem" "*.key"` | `BAD_FILES=0`（无原版参考 `.zip` 或私钥入仓） |
| 零 `WebView` 架构检查 | 扫描 `android/app/src/main` 全量 `*.java`、`*.kt` | `STRICT_WEBVIEW_HITS=0`（PASS） |
| 阿里云/OSS 密钥硬编码红线 | 扫描 `android/app/src/main`、`desktop/src`、`web/src` | `ALIYUN_OSS_HITS=0`（PASS） |
| `web/` Vitest 单测 | `cd web && npm ci && npm test`（Vitest `v3.2.7`） | **7 files / 30 passed**（`758ms`：`navigation` 5、`mentions` 3、`systemNotice` 3、`onboarding` 5、`rooms` 8、`markdown` 4、`router` 2） |
| `web/` 生产构建 | `cd web && npm run build`（Vite `v6.4.6`） | `built in 1.06s`（`128 modules`；`/assets/...` 前缀，无 `/static/` 冲突） |
| `desktop/` Electron 兼容单测 | `cd desktop && npm ci && npm test` | **17/17 PASS**（`211.3283 ms`） |

### 待切流 `web/dist/` 精确产物清单（基线 `b899e31`）

| 构建相对路径 | 实测字节大小 | 实测 SHA-256 | 说明 |
| :--- | :--- | :--- | :--- |
| `dist/index.html` | `1277 bytes` | `d360b15fec594fd00cd39c8c420ab89b6c2b7c0247112da936c4618fa14cb439` | 引用 `/assets/index-r79tGxBQ.js` 与 `/assets/index-B73BS5E3.css` |
| `dist/icon.svg` | `571 bytes` | `dd0d2ad9ff6b4da37d848281862585d302259299b42758852dcbab06ebe55390` | 应用 SVG 图标（`/icon.svg`） |
| `dist/assets/index-r79tGxBQ.js` | `292234 bytes` | `ca3b9e8761cbc2bcfa3094fed40d79a5d061c821ff7bd7e05fd828b430c3fe65` | 含 #69 原版视觉还原与 #72 微信式置顶排序 |
| `dist/assets/index-B73BS5E3.css` | `42037 bytes` | `dfb9ec5b91c9851597533053799609af55f4910336cf6f98958d53ec912310b2` | 还原版样式表（浅/深/跟随系统三态支持） |

---

## 二、Playwright 多视口 1:1 视觉与登录路由验收（`vite` + `vite preview`）

### 2.1 登录首屏与 Electron 兼容（`430×590` & `1280×800`，代理 `https://chat.aibbm.cn`）
- **多路径路由复验**：`430×590` 视口依次访问 `/app`、`/app/`、`/app?view=workspace`、`/r/testroom123` 与 `/unknown-route-check`（自动重定向 `/app`），全部正常渲染极简登录卡片（`hasEntryWrap=true`、`hasEntryCard=true`，仅 `["cPhone","cCode"]` 输入框），`scrollW=430, clientW=430, scrollH=590, clientH=590` 无横向溢出，`/r/testroom123` 显示「已识别当前专属项目链接，登录后自动加入」，**0 Console/Page 报错**。
- **扫码与现网 403 弹窗**：点击「扫码登录」成功加载 `#qrImg`（`/api/auth/qr/image?qr_id=...`）与「有效期剩余 120 秒」，0 报错；输入未登记测试号 `19999999999` 点击「获取验证码」触发 `POST /api/users/sms/send => 403`（`SMS_ACCESS_DENIED` / `missing_invite`），立即弹出 `dialog "绑定专属项目链接"` 且点「取消」关闭（不触发短信发送）。

### 2.2 `vite preview`（`web/dist/`）多视口视觉骨架 1:1 还原
- **移动端竖屏（`390×844`，Mock 4 会话已登录态）**：
  - **列表页（`data-view="list"`）**：`#homeTitle` 居中显示「舰桥」，右侧 `#toggleSearchBtn` 与 `#joinRoomBtn`；**确认不存在「全部 / 常用 / 不常用」分类 Tab**（`hasLegacyTabs=false`）；底部 `.mobile-tabbar` 固定展示 `["3消息", "配置"]`；`scrollW=390, clientW=390`。
  - **配置页（`data-view="settings"`）**：经底栏「配置」进入后 `.mobile-tabbar` 常驻保留且 `#settingsBackBtn` 隐藏（`backBtnHidden=true`），完整展示 **4 组微信风卡片**（`["账号与身份", "消息与通知", "外观主题", "客户端与版本"]`）；切换 `深色 -> 浅色 -> 跟随系统` 立即生效（`dataset.theme` 同步切换 `"dark"` / `"light"`）；经聊天右上角 `⋯`（`#openChatSettingsBtn`）进入时显示 `#settingsBackBtn`（`backBtnVisible=true`），点击即返回 `data-view="chat"`。
  - **聊天详情页与动态输入栏**：顶栏含 `#backToListBtn`（`#backUnreadBadge="1"`）、房间名与 `⋯`；消息流渲染多色头像 `["AI","小旭","测试"]` 及可折叠 3 行居中灰色系统通知（含 `展开全文`）；空态 `#composerActionBtn` 为 `plus` 模式（点击展开 `#attachPanel`「图片 / 视频 / 文件」3 格面板），输入字符即切为绿色 `发送`（`data-mode="send"`），输入 `@` 弹出 `#mentionMenu`（`["项目助手", "小旭"]`）。
- **桌面端宽屏（`1280×800`）**：
  - **多项目双栏**：`#chatApp.chat-app.chat-shell`（非单项目态）、左栏宽 `304px` + `.sidebar-desktop-foot` 可见、右栏 `#msgList` 宽 `959px`、`.mobile-tabbar` 隐藏（`display: none`）。
  - **单项目普通用户**：`#chatApp` 自动添加 `is-single-room-desktop`（`sidebarDisplay="none"`, `sidebarWidth=0`, `#msgList` 占满 `1263px`），点击右上角 `⋯`（`#openChatSettingsBtn`）可进入 `data-view="settings"`。

---

## 三、微信式多会话置顶与新消息上浮实机实证（Playwright on `web/dist/`）

以 5 个按时间倒序的会话 `["会话A", "会话B", "会话C", "会话D", "会话E"]` 在 `web/dist/` 实测全绿（全程 0 Console/Page 报错）：

| 测试步骤 | 实测触发方式 | 实测 DOM 会话顺序与断言 |
| :--- | :--- | :--- |
| 1. 依次置顶 `A → B → C` | `A`/`C` 点悬停图钉 `.sidebar-item-pin`；`B` 右键 `.room-context-menu`（`置顶聊天 / 移出会话列表`） | **`["会话C[PIN]", "会话B[PIN]", "会话A[PIN]", "会话D", "会话E"]`**（后置顶排在早置顶上面，3 枚 `.sidebar-pin-tag` 全部可见；置顶底色 `rgb(243, 243, 243)` 区分于普通区 `rgb(255, 255, 255)`） |
| 2. 刷新页面持久化验证 | `page.reload()` 后读取 DOM 与 `localStorage` | 顺序仍为 **`["会话C[PIN]", "会话B[PIN]", "会话A[PIN]", "会话D", "会话E"]`**；存储值 `'{"version":2,"order":["tokC","tokB","tokA"]}'` |
| 3. 取消置顶 `B` & 再置顶 `B` | 右键「取消置顶」`B`，再悬停「置顶聊天」`B` | 取消 `B` 后变为 **`["会话C[PIN]", "会话A[PIN]", "会话B", "会话D", "会话E"]`**；再置顶 `B` 后变为 **`["会话B[PIN]", "会话C[PIN]", "会话A[PIN]", "会话D", "会话E"]`** |
| 4. 普通区最旧会话 `E` 收到新消息 | 经模拟 SSE `event: message` 推送 `tokE` 新消息（`03:20`） | **`["会话B[PIN]", "会话C[PIN]", "会话A[PIN]", "会话E", "会话D"]`**（`会话E` 立即上浮至普通区第 1 名，严格保持在置顶区 `[B, C, A]` 下方） |
| 5. 搜索过滤一致性 | 搜索框 `#sidebarSearch` 输入 `"会话"` | 保持 **`["会话B[PIN]", "会话C[PIN]", "会话A[PIN]", "会话E", "会话D"]`** |
| 6. 移动端 `390×844` 长按置顶 `D` | 点 `#backToListBtn` 回列表后对 `会话D` 触发 `touchstart`（长按）打开 `.room-action-sheet` 点「置顶聊天」 | 底部操作单显示 `["置顶聊天", "移出会话列表", "取消"]`；点击后变 **`["会话D[PIN]", "会话B[PIN]", "会话C[PIN]", "会话A[PIN]", "会话E"]`** |
