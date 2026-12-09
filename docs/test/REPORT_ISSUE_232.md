# Issue #234（#232 / PR #233 管理员隐身模式与单条消息删除）全链路测试验收与发布报告

- **关联需求与研发单**：
  - [Issue #232](https://github.com/AI-BBM/jianqiao/issues/232) / [PR #233](https://github.com/AI-BBM/jianqiao/pull/233)：`feat(web,android): 新增管理员隐身模式（仅内部可见）与单条消息删除（Android v2.5.15）`（Merge Commit `2838c1ba49daf66ee21db0b04c7b05c38389e8fb`）
- **发布与验收单**：[Issue #234](https://github.com/AI-BBM/jianqiao/issues/234)
- **统一验收基线**：`origin/main@2838c1ba49daf66ee21db0b04c7b05c38389e8fb`
- **发布范围与版本边界**：
  - **Web 端热更**（`web/dist/` 含 `sw.js` 共 9 个生产文件）
  - **Android 原生端 `v2.5.15`（`versionCode = 35`）**（通过全新 GitHub Release Tag **`v2.5.18`** 构建签发，严禁复用并覆盖历史 `v2.5.15` Tag）
  - **Windows 桌面端生产严格维持既有 `v2.5.14` 不切换**（已通过自动热刷新机制在现有桌面壳内即时生效本次 Web 端改动，切勿使用 Release `v2.5.18` 附带的桌面安装包覆盖线上 `v2.5.14`）
- **验收结论**：**通过（PASS）** — 已放行 Web 端与 Android `v2.5.15` 生产上线

---

## 一、源码审计、三端自动化单测与安全合规审查

### 1. CI 与分支隔离基线
- 在隔离 QA Worktree（分支 `qa/issue-234-stealth-delete-release`）基于最新 `origin/main@2838c1ba49daf66ee21db0b04c7b05c38389e8fb` 开展全量验证；
- GitHub Actions 三端 CI（Run [`48261201811`](https://github.com/AI-BBM/jianqiao/actions/runs/48261201811)）3/3 任务全部 `completed / success`。

### 2. 核心逻辑与安全隔离双端复核
- **Web 端（`web/src/api/client.js`、`sse.js`、`utils/localCache.js`、`utils/readReceipts.js`、`ChatShellApp.vue`、`ChatWorkspace.vue`）**：
  - 严格权限隔离：`#stealthModeBtn` 开关、`.mini-link.danger`「删除」按钮与 `shouldAttachAdminOnlyVisibility` 均绑定 `isAdmin === true`，普通客户态完全不渲染入口且绝不发送 `visibility="admin_only"`；
  - 隐身开关切房时自动复位 `stealthMode = false`；未开隐身直接引用隐身消息时，由 `isQuotingStealthMessage` 自动使 `effectiveVisibility === 'admin_only'` 并呈现 `.reply-stealth-hint`；
  - `sendTextMessage` JSON、OSS 预签名 `commitPresignedUploadMessage` 与降级 `uploadAttachmentMultipart` `FormData` 均一致支持透传 `visibility: "admin_only"`；
  - `readReceipts.js` 中对 `isAdminOnlyMessage` 严禁统计外部客户未读：管理员隐身消息仅看 `助手未读`/`助手已读`，AI 隐身回复不展示客户已读；
  - `sse.js` 监听 `event: message_deleted` 驱动 `applyMessageDeleted`，同步移除当前房列表、清理引用该消息的 `#replyBanner` 及打开中的回执弹窗，并调用 `chatCache.deleteMessage` 从 IndexedDB 原子清除。
- **Android 原生端（`Models.java`、`LocalCacheDb.java`、`ApiClient.java`、`ForegroundSseClient.java`、`ChatPushService.java`、`ReadReceiptHelper.kt`、`ChatView.java`、`MainActivity.java`、`android/app/build.gradle.kts`）**：
  - 版本号升级至 `versionCode = 35`、`versionName = "2.5.15"`（包名 `cn.aibbm.jianqiao`），桌面端 `desktop/package.json` 仍维持 `"2.5.14"`；
  - `LocalCacheDb` 升级至 `DB_VERSION = 2`（无损增量迁移 `visibility` 列及原子 `deleteMessage`），`ForegroundSseClient` 与 `MainActivity.onMessageDeletedEvent` 实时同步清除缓存与内存，`ChatPushService` 静默忽略 `message_deleted`，`ReadReceiptHelper` 与 Web 端完全对齐。
- **安全与合规扫描**：
  - 对 `web/src`、`web/public`、`android/app/src`、`desktop/src` 及生产打包产物 `web/dist` 执行秘钥、敏感词及第三方海外 CDN 扫描，**全部 `0` 命中**。

### 3. 本地三端测试与构建结果
| 验证项 | 命令 | 结果 |
| :--- | :--- | :--- |
| Web 全量单测与构建 | `cd web && npm ci && npm test && npm run build` | Vitest **26 文件 `156/156` 通过**（含新增 `stealth-and-delete.test.js` 7 项）；Vite `6.4.6` 产出 `web/dist/` 共 9 文件 |
| Desktop 桌面端回归单测 | `cd desktop && npm ci && npm test` | **38/38 通过**（0 失败 / 0 跳过） |
| Android 单元测试与构建 | `cd android && .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` | Gradle **25 套件 `147/147` 通过**（含 `ReadReceiptHelperTest` 8/8、`RoomListSortHelperTest` 7/7、`NotificationSyncHelperTest` 4/4、`PackageIdentityContractTest` 3/3），`assembleDebug` 成功 |

---

## 二、Playwright 生产包（`web/dist/`）全场景仿真与回归验收

在 headless Chromium 托管基于 `2838c1b` 构建的 `web/dist/` 静态产物执行四组完整自动化验证：

1. **Issue #234 隐身模式、单条删消息与严格隔离（1280×800 浅色 & 390×844 深色 & 普通客户态）**：
   - 管理员态验证 `#stealthModeBtn` 默认关闭；点击开启后呈 `🔒 隐身中` 与暖色 `#stealthModeBanner`；发文字、OSS 预签名直传及切换 `direct_upload: false` 降级 `multipart` 上传均精确携带 `visibility: "admin_only"`，气泡展示虚线 `.bubble-stealth` 与 `🔒 仅内部可见`；
   - 管理员隐身消息在含客户房间仅显 `助手未读` 并随 `role: "ai"` SSE 跳变 `助手已读`，AI 隐身回复 `#502` 无客户已读角标；切房自动复位隐身关闭；返回后引用 `#502` 显示内部可见提示并自动携带 `visibility: "admin_only"`；
   - 引用 `#504` 后推送 `event: message_deleted`：消息立即移除、引用草稿 `#replyBanner` 自动清除、IndexedDB 同步抹除；点击「删除」触发 `确定永久删除` 二次确认弹窗，确认后 `DELETE` API 落库且刷新不再复现；
   - 普通客户态严格隔离：`0` 个 `#stealthModeBtn`、`0` 个 `.mini-link.danger`、发消息不携带 `admin_only`，接收 `message_deleted` SSE 即时清除 DOM 与 IndexedDB，官网 `/` 正常加载；全流程 **`0` Console/Page/HTTP/非预期外链错误、零溢出**。
2. **全量既往核心功能回归（同版 `web/dist/`）**：
   - `verify_issue230_full.py` 通过（`#228` 系统消息彻底静默：零红点、不覆盖真实未读预览、桌面 `notifyIncoming` 与浏览器 `Notification` 0 次触发、上翻不误弹 `↓ 新消息` 与普通消息零回归）；
   - `verify_issue226_full.py` 通过（`#224` 方案 C 助手已读回执 + `#221` 多题选择题卡片互不覆盖与合并提交 + 客户零泄漏）；
   - `verify_issue226_regression.py` 通过（`#218` 同源 `sw.js` 离线冷启动与联网增量同步 + `#213`/`#206` OSS 预签名直传与即时上传气泡 + `#210` `#webUpdateBanner` 热更拦截）。

---

## 三、生产交付资产验证清单（Release + `web/dist/`）

### 1. Web 端生产 `web/dist/` 全部 9 文件精确清单（含 `sw.js`）
| 相对路径 | 字节数 (Bytes) | SHA-256（小写十六进制） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-CEblML7A.js` | `473024` | `1372daf76451ffc3babfcc74d21bbdfb0136f78af922098551a2962c4ff571cc` |
| `assets/index-CQ5S4k9t.css` | `96220` | `d343f942556846de7f52594528d898d2049c8340e46046a32ccdb52208eb4004` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `d0b59a9e10cac5dc1974e5203c052476e317cfa6c6d1003133ee5380fb11ffa5` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |
| `sw.js` | `7195` | `03eeb5bd20336c438d87a69e9c6692afe00ae07b4168b3d1cef314cf6651d5e5` |

### 2. Android `v2.5.15`（`versionCode = 35`）官方 Release `v2.5.18` 独立验签清单
- **GitHub Actions Release Run**：[`48261575318`](https://github.com/AI-BBM/jianqiao/actions/runs/48261575318)（基于 `main@2838c1ba49daf66ee21db0b04c7b05c38389e8fb` 触发 `.github/workflows/release.yml`，全新 Tag `v2.5.18`）
- **官方下载 URL**：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.18/jianqiao-android.apk`
- **APK 精确字节数**：`1672974` bytes
- **APK 完整 SHA-256**：`fcee1514f09697ffb26b852ec666f4837972938473185908bbef3762d6a1aa19`（与 Release 中的 `android-version.json` 及 `SHA256SUMS.txt` 100% 一致）
- **`android-version.json` 核验**：`version_code: 35`、`version_name: "2.5.15"`
- **`aapt2 dump badging` 核验**：`package: name='cn.aibbm.jianqiao' versionCode='35' versionName='2.5.15'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'`
- **`apksigner verify` 正式签名核验**：`Verifies`（`v2: true`、`v3: true`），`Signer #1 certificate DN: CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`，证书 SHA-256 指纹 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`

> **上线提醒**：本次仅上线 Web 端 `web/dist/`（9 文件）与 Android `v2.5.15`（来自 Release `v2.5.18` `jianqiao-android.apk`）；Windows 桌面端生产严格保留既有 `v2.5.14` 不动。
