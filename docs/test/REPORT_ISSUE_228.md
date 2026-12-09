# Issue #230（#228 / PR #229 系统消息彻底静默）全链路测试验收与发布报告

- **关联需求与研发单**：
  - [Issue #228](https://github.com/AI-BBM/jianqiao/issues/228) / [PR #229](https://github.com/AI-BBM/jianqiao/pull/229)：`fix(web,android): silence system notices across unread counts and alerts (v2.5.14)`（Merge Commit `d9b060c2584c1bbfa2f4ed66139a51790c82ed95`）
- **发布与验收单**：[Issue #230](https://github.com/AI-BBM/jianqiao/issues/230)
- **统一验收基线**：`origin/main@d9b060c2584c1bbfa2f4ed66139a51790c82ed95`
- **发布范围与版本边界**：
  - **Web 端热更**（`web/dist/` 含 `sw.js` 共 9 个生产文件）
  - **Android 原生端 `v2.5.14`（`versionCode = 34`）**（通过全新 GitHub Release Tag **`v2.5.17`** 构建签发，严禁复用并覆盖历史 `v2.5.14` Tag）
  - **Windows 桌面端生产严格维持既有 `v2.5.14` 不切换**（已通过自动热刷新机制在现有桌面壳内即时生效本次 Web 端改动，切勿使用 Release `v2.5.17` 附带的桌面安装包覆盖线上 `v2.5.14`）
- **验收结论**：**通过（PASS）** — 已放行 Web 端与 Android `v2.5.14` 生产上线

---

## 一、源码审计、三端自动化单测与安全合规审查

### 1. CI 与分支隔离基线
- 在隔离 QA Worktree（分支 `qa/issue-230-silent-system-notices`）基于最新 `origin/main@d9b060c2584c1bbfa2f4ed66139a51790c82ed95` 开展全量验证；
- GitHub Actions 三端 CI（Run [`48257403894`](https://github.com/AI-BBM/jianqiao/actions/runs/48257403894)）3/3 任务全部 `completed / success`。

### 2. 核心静默逻辑双端复核
- **Web 端（`web/src/utils/rooms.js`、`scroll.js`、`ChatShellApp.vue`、`ChatWorkspace.vue`）**：
  - `applyMessageToRoomList` 使用 `isSystemNotice(msg)` 判定 `msg_type="system"` 与 `sender_role="system"`：非当前房严格保持原 `unread_count`（`0 -> 0`、`N -> N` 绝不递增）；当已有真实未读消息（`!isViewingActive && curUnread > 0`）时，保持 `last_preview`、`last_sender_name`、`last_sender_role`、`last_message_at`、`updated_at` 不被系统消息覆盖；
  - `maybeNotifyIncoming` 首行即判断 `if (isSystemNotice(msg)) return;`，从源头拦截提示音与 `dispatchIncomingNotification`（桌面端 `window.jianqiaoDesktop.notifyIncoming` 0 次触发、标准浏览器 `Notification` 0 弹窗）；
  - `ChatWorkspace.vue` 与 `scroll.js` 对上翻非贴底状态下追加单条系统消息传 `silent: true`，确保 `#scrollBottomBtn` 不附加 `.has-unread` 或误弹 `↓ N 条新消息`。
- **Android 原生端（`RoomListSortHelper.kt`、`MainActivity.java`、`KeepAliveHelper.kt`、`ChatPushService.java`、`android/app/build.gradle.kts`）**：
  - 版本号升级至 `versionCode = 34`、`versionName = "2.5.14"`（包名 `cn.aibbm.jianqiao`），桌面端 `desktop/package.json` 仍为 `"2.5.14"`；
  - `RoomListSortHelper.shouldIncrementUnreadForMessage` 与 `MainActivity.java` 严格隔离系统通知未读递增，`applyMessageUpdate` 在 `unreadCount > 0` 时保留真实未读摘要，`ChatPushService.java` 借助 `KeepAliveHelper.isSystemNoticeEvent` 静默跳过通知栏弹窗。
- **安全与合规扫描**：
  - 对 `web/src`、`web/public`、`android/app/src`、`desktop/src` 及生产打包产物 `web/dist` 执行秘钥、敏感词及第三方海外 CDN 扫描，**全部 `0` 命中**。

### 3. 本地三端测试与构建结果
| 验证项 | 命令 | 结果 |
| :--- | :--- | :--- |
| Web 全量单测与构建 | `cd web && npm ci && npm test && npm run build` | Vitest **25 文件 `149/149` 通过**（含 `rooms.test.js` 9 项、`scroll.test.js` 7 项、`systemNotice.test.js` 3 项）；Vite `6.4.6` 产出 `web/dist/` 共 9 文件 |
| Desktop 桌面端回归单测 | `cd desktop && npm ci && npm test` | **38/38 通过**（0 失败 / 0 跳过） |
| Android 单元测试与构建 | `cd android && .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` | Gradle **25 套件 `146/146` 通过**（含 `RoomListSortHelperTest` 7/7、`KeepAliveHelperTest` 6/6、`SystemNoticeHelperTest` 4/4、`NotificationSyncHelperTest` 4/4、`PackageIdentityContractTest` 3/3），`assembleDebug` 成功 |

---

## 二、Playwright 生产包（`web/dist/`）全场景仿真与回归验收

在 headless Chromium 托管当前基于 `d9b060c` 构建的 `web/dist/` 静态产物执行三组完整自动化验证：

1. **Issue #230 系统消息彻底静默（1280×800 桌面桥接浅色 & 390×844 移动浏览器深色）**：
   - 桌面桥接模式（注入 `window.jianqiaoDesktop` 监测钩子）：停留在房间 A 时，向非当前房 B（未读 `0`）推 `msg_type="system"`、向非当前房 C（未读 `2`、客户未读预览）推 `sender_role="system"`——实测房间 B 红点保持不存在、房间 C 红点保持 **`2`** 且原客户预览不被覆盖、`jianqiaoDesktop.notifyIncoming` 调用 **`0`** 次、网页标题无未读前缀；
   - 房间 A 向上滚动脱离底部后推系统消息：`.system-notice-row .sys-notice-card` 正常入列可见，`#scrollBottomBtn` 未挂载 `.has-unread` 且不含「新消息」文案；切入房间 B 确认居中灰字系统消息卡片完整渲染；
   - 移动深色浏览器模式（授权模拟 `window.Notification`）：系统消息下 `#tabMessagesBadge` 严守 `2`、`Notification` 构造 **`0`** 次，系统消息不渲染任何 `.msg-read-badge`；
   - 普通消息零回归：向后台房推普通客户消息后，桌面模式红点从 `0->1` 并触发 `notifyIncoming({ roomToken: 'room_b', unreadCount: 3 })`、上翻房触发 `#scrollBottomBtn.has-unread`，移动模式触发 Web `Notification` 且 `#tabMessagesBadge` 变为 `3`；官网 `/` 正常渲染，全程 **`0` Console/Page/HTTP/外部请求错误、零溢出**。
2. **全量既往核心功能回归（同版 `web/dist/`）**：
   - `verify_issue226_full.py` 通过（`1280×800` 浅色 & `390×844` 深色方案 C 助手已读回执 + 普通客户严格 0 渲染 + 多题选择题卡片互不覆盖与合并提交 + 官网 `/`）；
   - `verify_issue226_regression.py` 通过（同源 `sw.js` 注册激活 + `#218` 断网冷启动离线浏览与联网增量补齐 + `#213`/`#206` OSS 预签名直传与即时上传气泡 + `#210` `#webUpdateBanner` 热更拦截）。

---

## 三、生产交付资产验证清单（Release + `web/dist/`）

### 1. Web 端生产 `web/dist/` 全部 9 文件精确清单（含 `sw.js`）
| 相对路径 | 字节数 (Bytes) | SHA-256（小写十六进制） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-BHIDL7HL.js` | `467610` | `f24d0f71f36f2ed129732b8548baaf0d62f139356ed14b4ab82d97f950efcafd` |
| `assets/index-CRY7nzAz.css` | `93912` | `618fd4e1cf4d724049ea812fa940830b6c62e11a2342f736860516d6d8a7a2ff` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `d3e501f68fa4043c5de97e5283b326cf9a0a24367205b2fe55154a82799c43fe` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |
| `sw.js` | `7195` | `03eeb5bd20336c438d87a69e9c6692afe00ae07b4168b3d1cef314cf6651d5e5` |

### 2. Android `v2.5.14`（`versionCode = 34`）官方 Release `v2.5.17` 独立验签清单
- **GitHub Actions Release Run**：[`48257711424`](https://github.com/AI-BBM/jianqiao/actions/runs/48257711424)（基于 `main@d9b060c2584c1bbfa2f4ed66139a51790c82ed95` 触发 `.github/workflows/release.yml`，全新 Tag `v2.5.17`）
- **官方下载 URL**：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.17/jianqiao-android.apk`
- **APK 精确字节数**：`1664782` bytes
- **APK 完整 SHA-256**：`4bdfa4ab7aacd30fe9a65f1e73de04d7dea51979950dbbfcc7da872d114bc626`（与 Release 中的 `android-version.json` 及 `SHA256SUMS.txt` 100% 一致）
- **`android-version.json` 核验**：`version_code: 34`、`version_name: "2.5.14"`
- **`aapt2 dump badging` 核验**：`package: name='cn.aibbm.jianqiao' versionCode='34' versionName='2.5.14'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'`
- **`apksigner verify` 正式签名核验**：`Verifies`（`v2: true`、`v3: true`），`Signer #1 certificate DN: CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`，证书 SHA-256 指纹 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`

> **上线提醒**：本次仅上线 Web 端 `web/dist/`（9 文件）与 Android `v2.5.14`（来自 Release `v2.5.17` `jianqiao-android.apk`）；Windows 桌面端生产严格保留既有 `v2.5.14` 不动。
