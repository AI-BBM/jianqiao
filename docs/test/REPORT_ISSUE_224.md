# Issue #226（合并验收 #221 & #224）全链路测试验收与发布报告

- **关联需求与研发单**：
  - [Issue #221](https://github.com/AI-BBM/jianqiao/issues/221) / [PR #222](https://github.com/AI-BBM/jianqiao/pull/222)：`fix(web): 修复同一条消息内多张选择题卡片互相覆盖并支持合并提交`（Merge Commit `4b883eb4241db4bfbdbdb2556ea3a962ff51333e`）
  - [Issue #224](https://github.com/AI-BBM/jianqiao/issues/224) / [PR #225](https://github.com/AI-BBM/jianqiao/pull/225)：`feat(web,android): 新增管理员视角项目助手已读回执（方案 C）并同步修复 Android 多题选择题卡片（v2.5.13）`（Merge Commit `05ad43e35b17dbb4fd487c3d7ef50082cd060b15`）
- **合并发布验收单**：[Issue #226](https://github.com/AI-BBM/jianqiao/issues/226)
- **统一验收基线**：`origin/main@05ad43e35b17dbb4fd487c3d7ef50082cd060b15`
- **发布范围与版本边界**：
  - **Web 端热更**（`web/dist/` 含 `sw.js` 共 9 个生产文件）
  - **Android 原生端 `v2.5.13`（`versionCode = 33`）**（通过全新 GitHub Release Tag **`v2.5.16`** 构建签发，严禁复用并覆盖历史 `v2.5.13` Tag）
  - **Windows 桌面端生产严格维持 `v2.5.14` 不切换**（已通过自动热刷新机制共享本次 Web 端更新，切勿使用 Release `v2.5.16` 中附带的桌面端安装包覆盖线上 `v2.5.14`）
- **验收结论**：**通过（PASS）** — 已放行 Web 端与 Android `v2.5.13` 生产上线

---

## 一、源码审计、三端自动化单测与安全合规审查

### 1. CI 与分支隔离基线
- 在隔离 QA Worktree（分支 `qa/issue-226-plan-c-multi-choice-release`）基于最新 `origin/main@05ad43e35b17dbb4fd487c3d7ef50082cd060b15` 开展全量验证；
- GitHub Actions 三端 CI（Run [`48253098804`](https://github.com/AI-BBM/jianqiao/actions/runs/48253098804)）3/3 任务全部 `completed / success`。

### 2. 核心逻辑与双端对齐复核
- **Web 端（`web/src/utils/readReceipts.js`、`members.js`、`choice.js`、`ChatShellApp.vue`、`ChatWorkspace.vue`、`ReadReceiptModal.vue`）**：
  - 方案 C 已读规则精确区隔：客户消息展示 `助手未读`/`助手已读`；纯内部房管理员消息展示 `助手未读`/`助手已读` 并隐藏 AI 自身消息角标；客户房管理员消息主标签展示客户已读进度并在 `#readReceiptModal` 内并列展示客户已读/未读分组与「项目助手」阅读状态；AI 自身消息展示客户进度；
  - `RoomMembers` 顶层 `assistant` 与 `event: read_receipt`（`role: "ai"`）通过 `mergeAssistantReadCursor` / `applyReadReceiptToRoomMembersData` 严格单调递增，避免在途旧 `/members` 快照造成游标回退；
  - 权限红线严格：仅 `isAdmin === true` 渲染 `.msg-read-badge` 与打开 `#readReceiptModal`，普通客户态完全屏蔽；
  - 多题选择题 `choice.js` 与 `ChatWorkspace.vue` 支持同消息多张 `jianqiao-choice` / `choice` 卡片独立状态、跨卡勾选不覆盖、单次合并引用提交、刷新后精确反推还原及局部单卡「重选」而不影响其他卡片。
- **Android 原生端（`ReadReceiptHelper.kt`、`RoomMembersHelper.kt`、`ReadReceiptDialog.java`、`ChatChoiceHelper.kt`、`ChatView.java`、`MainActivity.java`、`android/app/build.gradle.kts`）**：
  - 版本号升级至 `versionCode = 33`、`versionName = "2.5.13"`（包名 `cn.aibbm.jianqiao`），桌面端 `desktop/package.json` 保持 `"2.5.14"` 未动；
  - Kotlin `ReadReceiptHelper`、`ReadReceiptDialog` 与 Web 端方案 C 判定及单调游标融合逻辑 1:1 对齐，普通客户态 `isAdmin=false` 严禁展示角标或弹窗；
  - `ChatChoiceHelper.ActiveChoiceDraft` 完整修复多卡片互相覆盖问题，支持多卡草稿汇总合并提交、历史回显消歧与旧版单卡向下兼容。
- **安全与合规扫描**：
  - 对 `web/src`、`web/public`、`android/app/src` 及生产打包产物 `web/dist` 执行敏感词、秘钥特征、第三方海外 CDN 外链扫描，**全部 `0` 命中**。

### 3. 本地三端测试与构建结果
| 验证项 | 命令 | 结果 |
| :--- | :--- | :--- |
| Web 全量单测与构建 | `cd web && npm ci && npm test && npm run build` | Vitest **25 文件 `148/148` 通过**（含 `read-receipts.test.js` 8 项、`choice.test.js` 20 项）；Vite `6.4.6` 产出 `web/dist/` 共 9 个生产文件 |
| Desktop 桌面端回归单测 | `cd desktop && npm ci && npm test` | **38/38 通过**（0 失败 / 0 跳过） |
| Android 单元测试与构建 | `cd android && .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` | Gradle **25 套件 `145/145` 通过**（含 `ChatChoiceHelperTest` 11/11、`ReadReceiptHelperTest` 7/7、`RoomMembersHelperTest` 7/7、`NotificationSyncHelperTest` 4/4、`PackageIdentityContractTest` 3/3），`assembleDebug` 成功 |

---

## 二、Playwright 生产包（`web/dist/`）全场景仿真与回归验收

在 headless Chromium 托管本地构建的 `web/dist/` 生产静态产物，分别于 **`1280×800`（浅色主题）** 与 **`390×844`（深色主题）** 双视口及普通客户态下执行全流程自动化验证：

1. **方案 C「项目助手已读」双房双视角实测（1280×800 浅色 & 390×844 深色）**：
   - 纯内部房：管理员消息 `#100` 显示 `助手已读`、`#101` 显示 `助手未读`、AI 自身消息 `#102` 零角标；点击 `#101` 打开 `#readReceiptModal` 校验「项目助手阅读状态 / 暂未阅读」后推送 `read_receipt`（`role: "ai"`, `last_read_msg_id: 101`），弹窗与列表角标无刷新实时同步跳变为 `助手已读`；
   - 有客户房间：客户消息 `#200` 初始 `助手未读`（SSE 推送 `role: "ai"` 后跳变 `助手已读`）；管理员消息 `#201` 主角标 `1/2人已读`，点开 `#readReceiptModal` 同时展示 `已读 (1)`、`未读 (1)` 与「项目助手」；AI 消息 `#202` 初始 `未读`，推送 `role: "customer"` SSE 后实时跳变 `1/2人已读`；
   - 普通客户态严格隔离（`isAdmin=false`）：在纯内部房与客户房均接收 `read_receipt` SSE，DOM 内严格 **0 个 `.msg-read-badge`**、**0 个弹窗**；
   - 双视口及浅/深色主题下全程 **`0` Console Error / `0` Page Error / `0` HTTP 异常 / `0` 外部请求**，且最外层横纵向溢出检查全部为 `0`。
2. **同消息多张选择题卡片（#221）与单卡兼容实测**：
   - 3 张卡片同消息分别勾选单/多选项并撤销第 2 题部分选项，前序已选卡片严格不被覆盖、`.choice-draft-banner` 显示「已选 3 题」；
   - 点击 `#composerActionBtn` 一次仅触发 **1 条**合并 `reply_to_id` POST 提交，3 卡同步锁定 `✓ 已回复`；刷新页面精准回显 3 卡各自选项；单独点击第 2 卡「重选」后第 1/3 卡仍保持已答锁定；
   - 单张 `choice` 旧协议卡片选择、提交与锁定状态 100% 向下兼容。
3. **官网 `/` 与既往核心能力全回归**：
   - 官网 `/`（`.lp-root`）加载无异常；
   - 同源 Service Worker `sw.js` 成功激活并支持 `#218` 断网冷启动直进聊天页（展示 `#offlineBanner`、可切房查看 IndexedDB 历史）及联网自动取消横幅并 `after_id` 增量补齐消息；
   - `#213` + `#206` OSS 预签名直传（`POST /uploads/presign` → `XHR PUT` → `POST /messages`）全链路通过；
   - `#210` 草稿忙碌态触发新版本哈希探测正确弹出 `#webUpdateBanner` 拦截强刷。

---

## 三、生产交付资产验证清单（Release + `web/dist/`）

### 1. Web 端生产 `web/dist/` 全部 9 文件精确清单（含 `sw.js`）
| 相对路径 | 字节数 (Bytes) | SHA-256（小写十六进制） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-CNyR3GLE.js` | `467362` | `7a0f04e330a60edaf0cf13322f186e80aa63f6bff100dabd9c476d2ff82b5f9e` |
| `assets/index-CRY7nzAz.css` | `93912` | `618fd4e1cf4d724049ea812fa940830b6c62e11a2342f736860516d6d8a7a2ff` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `363058f996da62fcfc52a33e61919a79e853e7767394924cdff4edea679ca491` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |
| `sw.js` | `7195` | `03eeb5bd20336c438d87a69e9c6692afe00ae07b4168b3d1cef314cf6651d5e5` |

### 2. Android `v2.5.13`（`versionCode = 33`）官方 Release `v2.5.16` 独立验签清单
- **GitHub Actions Release Run**：[`48253704618`](https://github.com/AI-BBM/jianqiao/actions/runs/48253704618)（基于 `main@05ad43e35b17dbb4fd487c3d7ef50082cd060b15` 触发 `.github/workflows/release.yml`，全新 Tag `v2.5.16`）
- **官方下载 URL**：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.16/jianqiao-android.apk`
- **APK 精确字节数**：`1664782` bytes
- **APK 完整 SHA-256**：`7c0b5efa1959b7c9900585e718febbe5de24bae7e68106a31eb2d3eaf2db1f88`（与 Release 中的 `android-version.json` 及 `SHA256SUMS.txt` 100% 一致）
- **`android-version.json` 核验**：`version_code: 33`、`version_name: "2.5.13"`
- **`aapt2 dump badging` 核验**：`package: name='cn.aibbm.jianqiao' versionCode='33' versionName='2.5.13'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'`
- **`apksigner verify` 正式签名核验**：`Verifies`（`v2: true`、`v3: true`），`Signer #1 certificate DN: CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`，证书 SHA-256 指纹 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`

> **上线提醒**：本次仅上线 Web 端 `web/dist/`（9 文件）与 Android `v2.5.13`（来自 Release `v2.5.16` `jianqiao-android.apk`）；Windows 桌面端生产严格保留 `v2.5.14` 不动。
