# 舰桥（Jianqiao）独立 Vue 3 网页端与 v2.4.2 三端验收报告

- **关联 Issue**：[Issue #61](https://github.com/AI-BBM/jianqiao/issues/61)（覆盖 [Issue #56](https://github.com/AI-BBM/jianqiao/issues/56) / [PR #57](https://github.com/AI-BBM/jianqiao/pull/57)、[Issue #59](https://github.com/AI-BBM/jianqiao/issues/59) / [PR #60](https://github.com/AI-BBM/jianqiao/pull/60) 与 QA 拦截热修 [Issue #62](https://github.com/AI-BBM/jianqiao/issues/62) / [PR #63](https://github.com/AI-BBM/jianqiao/pull/63)）
- **最终验收基线提交**：`e2c696663f1c8eee217583ea9e5c6992194e3f86`（`main`，在初测基线 `0583b7a31095ed32cfac020a6a57fa0c771d300d` 基础上合入 PR #63 路由死循环修复）
- **测试用例库**：[`docs/test/TEST_CASES.md`](./TEST_CASES.md)（共 61 条可追溯用例，含本次新增 `TC-AUTH-07`、`TC-WEB-01~04` 及更新 `TC-REG-01`）
- **正式 Release 页面**：[https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.2](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.2)（`Latest`，由基线 `0583b7a` 发布；Android 与 Windows 桌面端二进制均不内嵌 `web/dist/`）
- **执行日期**：2026-12-05（UTC `2026-12-04T18:24~18:40Z`）
- **验收结论**：**全面通过（可放行运维执行 `web-dist/` 宝塔 Nginx 切流与 Android `v2.4.2` OSS / 版本接口刷新）**
  - 初测阶段 Playwright 实机拦截 `web/src/router.js` 第 11 行 `{ path: '/app/', redirect: '/app' }` 导致的 Vue Router 4 无限重定向白屏 P0 缺陷（[Issue #62](https://github.com/AI-BBM/jianqiao/issues/62)），及时阻止了未修复前 `web/dist/` 上线导致全网 Web 与 Electron 桌面端白屏的严重事故；
  - 开发通过 [PR #63](https://github.com/AI-BBM/jianqiao/pull/63)（`e2c6966`）修复后，三端 CI 与本地单测构建全部绿灯，`web/` Playwright 对 `/app`、`/app/`、`/app?view=workspace`、`/unknown-route`、`/r/testroom123`、`430×590` 桌面紧凑视口、扫码二维码、以及对接现网 `#IL0I5E` 后端的 `403 missing_invite` 绑定链接弹窗全部实测通过；
  - 官方正式签名 Release `v2.4.2` 全量 6 项产物本地验签一致，USB 真机 `WKT4FIBULVQONFOJ` 无损原地升级至 `v2.4.2`（`versionCode=12`）运行流畅且零崩溃。

---

## 一、P0 路由拦截与代码级 / 安全红线审计

### 1.1 初测拦截与热修闭环（Issue #62 / PR #63）
1. **缺陷拦截（`0583b7a`）**：
   - 使用 Playwright 访问本地 Vite 预览服务 `http://127.0.0.1:5175/app` 与 `/app/` 时页面完全空白，Console 报错 `RangeError: Maximum call stack size exceeded`（`createHref` -> `resolve` -> `pushWithRedirect` 无限递归）。
   - 根因定位为 `web/src/router.js` 同时定义了 `{ path: '/app', name: 'app' }` 与 `{ path: '/app/', redirect: '/app' }`，在 Vue Router 4 默认 `strict: false` 下形成自我重定向闭环；且由于 Electron 桌面端默认入口为 `DEFAULT_APP_PATH = '/app'`（`desktop/src/config.js`），以及 `App.vue` 登录后多处调用 `router.replace('/app')` / `router.push('/app?view=workspace')`，若未拦截切流将波及全网 Web 与桌面端用户。
2. **修复复验（`e2c6966` / PR #63）**：
   - `web/src/router.js` 移除 `{ path: '/app/', redirect: '/app' }` 并导出 `appRoutes` 与 `createAppRouter`，`web/test/router.test.js` 新增 `createMemoryHistory` 真实路由回归用例覆盖 `/`、`/app`、`/app/`、`/app?view=workspace`、`/r/testroom123` 及未知路径回落 `/app`。

### 1.2 三端代码级与安全红线审计（基线 `e2c6966`）
1. **独立 Vue 3 网页端（`web/`）**：
   - **XSS 防护（`web/src/utils/markdown.js`）**：`createSafeMarkdownEngine` 显式配置 `html: false`，所有原始 `<script>`/`<img onerror>` 等标签纯文本转义；`validateLink` 严格限制协议仅允许 `https:`、`mailto:`、`tel:` 或 `/` 相对路径，并剥离控制字符与换行；外链统一附加 `rel="noopener noreferrer"`；`@成员` 高亮胶囊在代码块与链接外渲染并对名称执行 `escapeHtml`。
   - **极简登录与弹窗引导（`LoginScreen.vue`、`InviteUrlModal.vue`、`NicknameModal.vue`、`onboarding.js`）**：首屏仅保留「手机号登录 / 扫码登录」双 Tab、`#cPhone` 与 `#cCode`，无常驻昵称框与房间 URL 框；仅在服务端返回 `missing_invite` / `invalid_invite` 时弹窗收集专属链接并透传重试；`need_nickname` 首次弹窗调用 `POST /api/users/nickname`。
   - **单/多项目自适应与 Electron 兼容（`App.vue`、`ChatWorkspace.vue`、`LoginScreen.vue`、`vite.config.js`）**：桌面宽屏单项目用户自动隐藏左侧栏（`showSidebar=false`），同时工作区顶栏完整保留身份标识、通知授权、刷新、深浅主题与退出登录按钮（`showStandaloneControls=true`）；保留 `.app-entry-wrap` / `.app-entry-card` / `.chat-shell` / `#chatMessages` 选择器以兼容 Electron `desktop/src/main.js` 模式探测与 `desktop-styles.js` 注入；`vite.config.js` 配置 `base: '/'` 与 `assetsDir: 'assets'`，不冲突后端 `/static/` 路径。
2. **Android 原生客户端 `v2.4.2`（`versionCode=12`，`android/`）**：
   - `LoginOnboardingPolicy.kt` 与 `LoginOnboardingPolicyTest.kt` 收敛登录首屏逻辑：未绑定号按 `missing_invite`/`invalid_invite` 触发绑定房间链接弹窗，首次登录按 `need_nickname` 弹窗补填昵称，普通用户仅 1 个房间时直进聊天页；`android/app/build.gradle.kts` 设置 `versionCode = 12`、`versionName = "2.4.2"`，`minSdk = 26`、`targetSdk = 34`。

---

## 二、三端自动化回归与静态安全核查（基线 `e2c6966`）

| 检查项目 | 执行命令 / 工作流 | 实测结果 |
| :--- | :--- | :--- |
| GitHub Actions `main` CI（初测 `0583b7a`） | Run ID [`47396988685`](https://github.com/AI-BBM/jianqiao/actions/runs/47396988685) | `completed / success`（`Web Frontend`、`Android Client`、`Windows Desktop` 三 Job 全绿） |
| GitHub Actions `main` CI（终验 `e2c6966`） | Run ID [`47399138192`](https://github.com/AI-BBM/jianqiao/actions/runs/47399138192) | `completed / success`（`Web Frontend`、`Windows Desktop`、`Android Client` 三 Job 全绿） |
| 密钥文件跟踪检查 | `git ls-files "*.jks" "*.keystore" "*.pfx" "*.p12" "*.pem" "*.key"` | `KEY_FILES=0`（PASS） |
| 零 `WebView` 架构检查 | 扫描 `android/app/src/main` 全量 `*.java`、`*.kt` | `WEBVIEW_HITS=0`（PASS） |
| 阿里云短信密钥红线 | 扫描 `android/app/src/main`、`desktop/src`、`web/src` | `ALIYUN_HITS=0`（PASS） |
| `web/` Vitest 单测 | `cd web && npm ci && npm test`（Vitest `v3.2.7`） | **6 files / 20 passed**（`810ms`：`systemNotice` 3、`mentions` 3、`onboarding` 5、`rooms` 3、`markdown` 4、`router` 2） |
| `web/` 生产构建 | `cd web && npm run build`（Vite `v6.4.6`） | `built in 1.03s`（`127 modules`；生成 `dist/index.html`、`dist/icon.svg`、`dist/assets/index-Dtx7wV3O.js`、`dist/assets/index-HXa_t8pY.css`） |
| `desktop/` 桌面端单测 | `cd desktop && npm test` | **17/17 PASS**（`205.1175 ms`） |
| `android/` Gradle 单测与构建 | `cd android && .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` | **BUILD SUCCESSFUL**；JUnit XML 核验 **30/30 PASS**（`ChatAutoScrollPolicyTest` 5、`ChatMentionHelperTest` 7、`CoreModelsAndContractTest` 4、`LoginOnboardingPolicyTest` 5、`MarkdownPreviewFormatterTest` 5、`SystemNoticeHelperTest` 4） |

---

## 三、独立 Vue 3 网页端 `web/` Playwright 实机复验（基线 `e2c6966`）

在隔离浏览器上下文（`isolatedContext: qa-verify`）连接本地 Vite 服务（`http://127.0.0.1:5175`，`/api` 代理至已上线 `#IL0I5E` 的 `https://chat.aibbm.cn`），测完即关闭测试页签与 Vite 服务，零发送任何测试群消息：

| 验收项目 | 实测路径 / 操作 | 实测结果 |
| :--- | :--- | :--- |
| 默认路由 `/app`（`TC-WEB-01/02`） | 访问 `/app` 并检查 DOM、选择器与 Console | **PASS**：极简登录页渲染完整（仅 `#cPhone`、`#cCode` 与「手机号登录 / 扫码登录」双 Tab），无常驻昵称/URL 框，无 `#iosGuideCard`/`#otherClientsRow`，存在 `.app-entry-wrap`/`.app-entry-card`，**0 Console 报错** |
| 尾斜杠与带参路由（`TC-WEB-01`） | 依次访问 `/app/`、`/app?view=workspace`、`/unknown-route` | **PASS**：`/app/` 与 `/app?view=workspace` 均稳定渲染登录页；`/unknown-route` 自动重定向至 `/app`，均 **0 Console 报错**（`#62` P0 已彻底根治） |
| 邀请链接路由（`TC-WEB-01/02`） | 访问 `/r/testroom123` | **PASS**：正常加载并展示「已识别当前专属项目链接，登录后自动加入」，**0 Console 报错** |
| 桌面紧凑登录窗视口（`TC-WEB-01`） | 设置视口 `430×590` 检查 `/app` 排版 | **PASS**：`scrollW=430`、`clientW=430`、`scrollH=590`、`clientH=590`，`.app-entry-card` 居中铺满无横向溢出 |
| 扫码登录二维码与轮询（`TC-WEB-02`） | 点击「扫码登录」Tab | **PASS**：触发 `POST /api/auth/qr/create => [200] OK` 及 `GET /api/auth/qr/status => [200] OK`，清晰渲染 `#qrImg`（`舰桥扫码登录二维码`）与「有效期剩余 119 秒」倒计时，**0 Console 报错** |
| 现网 `403 missing_invite` 弹窗（`TC-WEB-02`） | 切回手机号登录，输入未登记测试手机号 `19999999999` 点击「获取验证码」，随后点「取消」 | **PASS**：`POST /api/users/sms/send => [403] Forbidden`（不发短信），前端立即弹出 `dialog "绑定专属项目链接"`（提示输入 `https://chat.aibbm.cn/r/xxxx` 后自动获取验证码）；点击「取消」正常关闭弹窗 |

---

## 四、GitHub Release `v2.4.2` 发布与全量 6 项产物本地验签

- **触发与状态**：基于 `main`（`0583b7a`）触发 `.github/workflows/release.yml`（Run ID [`47397633467`](https://github.com/AI-BBM/jianqiao/actions/runs/47397633467)），耗时 `4m52s`，状态 `completed / success`，发布为 `Latest`（`Jianqiao v2.4.2`）；注：`v2.4.2` Release 二进制仅包含 Android APK 与 Windows Electron EXEs，独立 `web/dist/` 由 Nginx 独立托管不受 PR #63 影响。

| 产物文件名 | 实测字节大小 | 实测文件 SHA-256 | 下载链接与专项核验 |
| :--- | :--- | :--- | :--- |
| `jianqiao-android.apk` | `882390 bytes` | `00f5a31eb3854f189974a27c34ac48ad5ecba25d4b17dd3cc888f3e4ab8675be` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.2/jianqiao-android.apk)；`apksigner` **v2 & v3 PASS**（Signer #1 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`，证书 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`）；`aapt2` 确认 `cn.aibbm.webchat`、`versionCode='12'`、`versionName='2.4.2'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'` |
| `android-version.json` | `667 bytes` | `48ca87bafa0d99f1ef68ce2f52e105bcf1a6640514e1c1bd4a07e44376163beb` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.2/android-version.json)；UTF-8 中文正常，`"version_code": 12`、`"version_name": "2.4.2"`、`sha256` 与 APK 一致 |
| `jianqiao-desktop.exe` | `121521477 bytes` | `e4cb4fbe09dec4cd28f8a9c45c02444d956148630ffef48d1c11d1ec52b00842` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.2/jianqiao-desktop.exe)；PE VersionInfo：`ProductName=舰桥 (Jianqiao Desktop)`、`FileVersion=2.4.2`、`ProductVersion=2.4.2`、`OriginalFilename=jianqiao-desktop.exe`、`CompanyName=AI-BBM` |
| `webchat-desktop.exe` | `121521477 bytes` | `e4cb4fbe09dec4cd28f8a9c45c02444d956148630ffef48d1c11d1ec52b00842` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.2/webchat-desktop.exe)；与 `jianqiao-desktop.exe` 哈希完全一致 |
| `desktop-version.json` | `648 bytes` | `72fcb7fb4a73f6b00e6857c835506e564eb39e07004c2fe99c09c511c350196a` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.2/desktop-version.json)；UTF-8 中文正常，`"version": "2.4.2"`、`"min_supported_version": "1.0.0"`、`sha256` 与 EXE 一致 |
| `SHA256SUMS.txt` | `260 bytes` | `68fd9a9830663987623cfa9730937390ad3566d03c7fbd0b7e7c9b1f91094679` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.4.2/SHA256SUMS.txt)；3 行二进制 SHA-256 与实测完全一致 |

---

## 五、USB 真机非破坏性原地升级验收（`WKT4FIBULVQONFOJ`）

- **测试设备与升级过程**：`WKT4FIBULVQONFOJ`（Xiaomi Redmi K50 / `22011211C` / Android 14）。升级前 `v2.4.1`（`versionCode=11`）；使用官方正式签名 `jianqiao-android.apk` 执行 `adb -s WKT4FIBULVQONFOJ install -r jianqiao-android.apk` 返回 **`Success`**，平滑升级至 **`versionCode=12` / `versionName=2.4.2`**（`lastUpdateTime=2026-12-05 02:31:59`，`firstInstallTime=2026-12-04 21:10:07` 保留，冷启动 `TotalTime=217ms`）。
- **操作红线遵守**：全程严守不退出登录、不清数据（`pm clear`）、不卸载原包、不向任何其他业务群发送消息；「舰桥」输入框验证 `@` 浮层后立即退格清空恢复 `发消息...`，未触发任何消息发送。

| 验收项目 | 实机操作与观察 | 实测结果 |
| :--- | :--- | :--- |
| 会话列表与登录态保留（`TC-ROOM-04`, `TC-REG-01`） | 启动升级后 App 检查列表分区与管理员会话 | **PASS**：完整保留 `客服 · 小旭` 登录态，实时渲染 `全部(41) / 常用(8) / 不常用(33)`、多色圆角头像、未读角标与最新 `系统通知` 预览 |
| 「配置」页版本号与长连接（`TC-CFG-01`, `TC-REG-01`） | 切至「配置」Tab 截图核验 | **PASS**：展示 `客服 · 小旭` / `官方管理员`、`当前会话已通过安全认证`、`实时消息通道 -> 实时在线`、`检查版本更新 -> 当前版本 2.4.2` / `v2.4.2` |
| 「舰桥」聊天流与 `@` 选人浮层（`TC-CHAT-12~14`） | 进入「舰桥」浏览气泡/系统通知并输入 `@` 触发成员选择后清空 | **PASS**：AI 翠绿圆角头像、居中灰底 3 行折叠系统通知（含 `#61` 评论卡片 `展开全文 ▾`）显示规范；键入 `@` 动态切换绿色 `发送` 键并弹出「选择要 @ 的成员」（`AI 项目助手`、`官方 小旭`，排除 `system`），清空恢复 `发消息...` 后退出列表 |
| 稳定性与零崩溃（`TC-REG-01`） | 全程结束后检查 `adb logcat -d -b crash` 与 `FATAL EXCEPTION` | **PASS**：`CrashBufferLines=0`、`FatalHits=0` |

---

## 六、待运维切流清单与现网版本衔接

1. **独立网页端 `web/dist/` 生产构建就绪清单（基线 `e2c6966`，可立即执行宝塔 Nginx `/www/wwwroot/chat.aibbm.cn/web-dist/` 切流）**：

| 构建相对路径 | 字节大小 | SHA-256 | 说明 |
| :--- | :--- | :--- | :--- |
| `dist/index.html` | `1277 bytes` | `590bbf59684b60796dd9d2952209131dd406ffeb612c211f0fd996fd9941d2ec` | SPA 入口页，引用 `/assets/...`，无 `/static/` 冲突 |
| `dist/icon.svg` | `571 bytes` | `dd0d2ad9ff6b4da37d848281862585d302259299b42758852dcbab06ebe55390` | 应用矢量图标（`/icon.svg`） |
| `dist/assets/index-Dtx7wV3O.js` | `264444 bytes` | `d0b79ce2270609b00320b6d5ba91bae41676d1114d69de9c749f5e889d79b46d` | Vue 3 + Vue Router SPA 主脚本（已含 #63 修复） |
| `dist/assets/index-HXa_t8pY.css` | `26175 bytes` | `ef54071434779c13d40bac56c34f920f071b6028b1eb06e0ed92a989c64739a0` | 全局与组件样式表 |

2. **现网 `/api/client/version` 刷新参考值（截至本报告归档时现网仍指向 `2.4.1`）**：
   - **Android `v2.4.2`**：`jianqiao-android.apk`，`882390 bytes`，`version_code: 12`，`version_name: "2.4.2"`，SHA-256 `00f5a31eb3854f189974a27c34ac48ad5ecba25d4b17dd3cc888f3e4ab8675be`
   - **Windows 桌面端 `v2.4.2`**：`jianqiao-desktop.exe`，`121521477 bytes`，`version: "2.4.2"`，SHA-256 `e4cb4fbe09dec4cd28f8a9c45c02444d956148630ffef48d1c11d1ec52b00842`（与 `v2.4.1` 功能一致，可按运营策略同步或维持 `2.4.1`）
