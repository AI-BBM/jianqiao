# 舰桥（jianqiao）Web 端与 Android v2.5.12 管理员专属消息级「已读 / 未读」回执与名单明细验收报告

- **关联需求与发版单**：[Issue #201](https://github.com/AI-BBM/jianqiao/issues/201)（[PR #203](https://github.com/AI-BBM/jianqiao/pull/203)，commit `4f687e703516bc2e3ef33513230c67fff60bb591`）/ **本单**：[Issue #204](https://github.com/AI-BBM/jianqiao/issues/204)
- **统一验收基线**：`origin/main` commit `4f687e703516bc2e3ef33513230c67fff60bb591`
- **发布范围与 Release Tag 说明**：
  - **上线范围**：**Web 端热更（`https://chat.aibbm.cn`）+ Android 原生端 `v2.5.12`（`versionCode = 32`）**；
  - **Windows 桌面端红线**：**生产环境严格维持现网 `v2.5.14` 不动**（桌面端直接加载最新 Web 端即可无感生效，不让桌面用户重下安装包）；
  - **Release Tag 防覆盖说明**：为避开历史已发布的 `v2.5.12`~`v2.5.14` Tag，本次通过 `.github/workflows/release.yml`（`workflow_dispatch`）使用全新 Tag **[`v2.5.15`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.15)**（Run [`48227142432`](https://github.com/AI-BBM/jianqiao/actions/runs/48227142432)）构建并正式签名 Android `jianqiao-android.apk`（内部元数据严格为 `versionName = "2.5.12"`、`versionCode = 32`），仅提取该正式签名 Android APK 与最新 `web/dist/` 交付上线。
- **验收执行**：QA（全链路验收与发版验签放行）
- **验收结论**：**通过（PASS，已第一时间回报 PM 并附 `main@4f687e703516bc2e3ef33513230c67fff60bb591`、`web/dist/` 8 文件清单与 Release `v2.5.15` 正式签名 Android `v2.5.12` APK 验签清单放行上线，Windows 桌面端严格维持 `v2.5.14` 不动）**——在 `origin/main@4f687e703516bc2e3ef33513230c67fff60bb591` 隔离 worktree 完成源码审计、安全红线扫描、三端单测构建（Web Vitest **23 文件 `122/122`**、Desktop **`38/38`**、Android Gradle **25 套件 `141/141`** + `assembleDebug`）、三端 CI（Run [`48226813738`](https://github.com/AI-BBM/jianqiao/actions/runs/48226813738)）复核、Playwright 生产 `web/dist/` 5 组多视口权限隔离与实时跳变实测（`0` Console Error / `0` Page Error / `0` 外部请求），以及官方 Release `v2.5.15` 中正式签名 Android `v2.5.12` APK（`1660686` bytes、`aapt2`/`apksigner` 验签通过）核验。

---

## 一、源码审计、单测、安全红线与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| Web 与 Android 源码静态审计 | `web/src/{utils/readReceipts.js,utils/members.js,api/sse.js,components/ChatShellApp.vue,components/ChatWorkspace.vue,components/ReadReceiptModal.vue,styles/legacy.css}`、`android/.../{ReadReceiptHelper.kt,ReadReceiptDialog.java,Models.java,RoomMembersHelper.kt,ForegroundSseClient.java,NotificationSyncHelper.kt,ChatPushService.java,ChatView.java,MainActivity.java,build.gradle.kts}` | **通过** | 1) **严格权限隔离**：Web 与 Android 均严格校验 `isAdmin === true` 才渲染官方/AI 已落库消息的已读/未读角标与名单弹窗，普通客户态零渲染、零入口、零暴露；<br>2) **单调防回退**：`applyReadReceiptToMembers` 仅单调推进游标，`mergeRoomMembersReadCursors` 防止在途旧 `/members` 快照覆盖更新的 SSE 游标；<br>3) **通知隔离**：Android `NotificationSyncHelper` 与 `ChatPushService` 严格过滤 `read_receipt` / `member_id` 事件，绝不误清管理员房间未读或误消通知；<br>4) **版本核对**：`android/app/build.gradle.kts` 为 `versionCode = 32` / `versionName = "2.5.12"`，`desktop/package.json` 保持 `"2.5.14"` |
| 安全与保密红线扫描 | `web/src/`、`web/dist/`、`android/app/src/` 全量关键词扫描 | **通过** | 零海外 CDN 外链、零密钥/凭证硬编码、零内部协作总线或大模型名称泄漏 |
| Web 单元测试与生产构建 | `cd web && npm ci && npm test && npm run build` | **通过** | Vitest **23 文件 `122/122`** 全绿（`1.74s`，含新增 `test/read-receipts.test.js` 5 项）；`vite v6.4.6` 耗时 `1.35s` 输出 `web/dist/` 共 8 个生产文件（详表见第二节） |
| Desktop 单元测试回归 | `cd desktop && npm ci && npm test` | **通过** | `node --test test/*.test.js` **`38/38`** 全绿（`0` 失败 / `0` 跳过，`272.1537ms`） |
| Android Gradle 单测与构建 | `cd android && .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` | **通过** | **25 套件 `141/141`** 全绿（`fail 0 / error 0 / skip 0`，含 `ReadReceiptHelperTest` 5 项、`NotificationSyncHelperTest` 4 项、`PackageIdentityContractTest` 3 项）且 `assembleDebug` 构建成功 |
| GitHub Actions 三端 CI | `main@4f687e7` CI Run [`48226813738`](https://github.com/AI-BBM/jianqiao/actions/runs/48226813738) | **通过** | `Web Frontend`、`Windows Desktop`、`Android Client` 全部 `completed / success` |

---

## 二、`web/dist/` 生产构建全文件清单（部署 `https://chat.aibbm.cn`）

- **构建基线**：`origin/main` `4f687e703516bc2e3ef33513230c67fff60bb591`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-CGO-tXj_.js` | `430942` | `ae3cd2cdeaa88f967e4c810b5f861b4b49c8a20f229c1af3c0f98577ccd31fe` |
| `assets/index-ChAk9iiP.css` | `89290` | `00c1f9712dcae15cce375cef50a946dc5dc0281d0fd444efa04bd5a23931809e` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `2a3f9a1d9efe766f1134122c110ae86e02ddc5e03b47f751889091c4a8b5b2b4` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |

---

## 三、Playwright 真实浏览器多视口权限隔离与实时回执实测（基于生产 `web/dist/`）

在本地随机端口托管生产 `web/dist/`，实测 **管理员态**（`1920×1080` / `1280×800` / `390×844`）与 **普通客户态**（`1280×800` / `390×844`）共 5 组全流程场景，全程 **`console_errors: 0`**、**`page_errors: 0`**、**`external_requests: 0`**：

| 验证场景 | 实测视口 | 实测结果详情 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. 管理员单客户房与消息过滤 | `1920×1080`、`1280×800`、`390×844` | 官方消息 `#100` 展示 `已读`（`.is-all`）、AI 消息 `#101` 展示 `未读`（`.is-unread`）；客户消息 `#102` 与系统通知 `#103` 严格无角标；推送 `event: read_receipt`（`last_read_msg_id=101`）后 `#101` 无需刷新跳变为 `已读` | **通过** |
| 2. 管理员多客户房、开启弹窗实时跳变与防回退 | `1920×1080`、`1280×800`、`390×844` | `#200` 展示 `全部已读`、`#201` 展示 `1/2人已读`（`.is-partial`）、`#202` 展示 `未读`；点击 `#201` 打开 `#readReceiptModal` 展示 `已读 (1)`（王总）与 `未读 (1)`（李经理 `暂未阅读`）；弹窗保持开启期间推送 `read_receipt`（李经理 `201`），弹窗即时更新为 `已读 (2)` / `未读 (0)` / `所有客户均已阅读` 且列表角标同步变更为 `全部已读`；随后拉取返回旧游标（`200`）的 `/members` 快照，角标严格保持 `全部已读` 不回退 | **通过** |
| 3. 纯内部无客户房隐藏与深浅色/窄屏样式 | `1920×1080`、`1280×800`、`390×844` | 无客户成员房间 `#300` `.msg-read-badge` 数量为 **`0`**；深/浅色模式切换与 `390×844` 窄屏下角标与弹窗均零截断、零横向/外层滚动条溢出 | **通过** |
| 4. 普通客户态严格权限隔离 | `1280×800`、`390×844` | 以 `isAdmin=false` 进入多客户房并主动推送 `event: read_receipt`，页面严格 **`0` 个 `.msg-read-badge`**、**`0` 个 `#readReceiptModal`** | **通过** |
| 5. 历史核心功能全量回归 | `1920×1080`、`1280×800`、`390×844` | 客户端引导条（#198）展示与关闭、左侧分栏拖动调宽（`304 → 400 → 304`）、200MB 上传预检（`256MB` 零请求拦截）、上翻加载与官网 `/` 均零回归 | **通过** |

---

## 四、官方 Release [`v2.5.15`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.15) 中 Android `v2.5.12` APK 验签记录

- **触发工作流**：`.github/workflows/release.yml` Run [`48227142432`](https://github.com/AI-BBM/jianqiao/actions/runs/48227142432)（`workflow_dispatch`, `version=2.5.15`, `publishedAt=2026-12-09T04:19:04Z`, `isDraft=false`, `isPrerelease=false`）
- **Release 页面说明**：`Android APK: Signed with the repository release keystore (ANDROID_KEYSTORE_BASE64).`

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | **`1660686`** | `e6017fc4316ec880bdd8587b887f5281e9195c581b5396e82f0137464c53b12e` | 本地落盘 SHA-256 与 `android-version.json`、`SHA256SUMS.txt`、Release API 100% 一致；下载 URL：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.15/jianqiao-android.apk` |
| `android-version.json` | `383` | `8a2a10b8e13d2ad295b375f2e80e63cd98df56ae25a012fa29cd0f01357c5d91` | `version_code=32`、`version_name="2.5.12"`、`min_supported_code=1`、`download_url` 指向 `v2.5.15/jianqiao-android.apk` |
| `SHA256SUMS.txt` | `260` | `dc01b7e653b6afbf336edbd6e14baeff75911fef7bb2357cfbddf88348443045` | 收录发布资产精确 SHA-256 |

### `aapt2` 与 `apksigner` 本地实测验签
- **包名与版本**：`package: name='cn.aibbm.jianqiao' versionCode='32' versionName='2.5.12' platformBuildVersionName='14' platformBuildVersionCode='34'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'`
- **正式发布签名验证**：`Verifies`（APK Signature Scheme `v2=true`, `v3=true`）
  - `Signer #1 certificate DN`: `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`
  - `Signer #1 certificate SHA-256 digest`: `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`

---

## 五、放行上线汇总（Web + Android `v2.5.12`，Windows 维持 `v2.5.14`）

- **Web 网页端**：部署第二节清单对应 `web/dist/`（Commit `4f687e703516bc2e3ef33513230c67fff60bb591`）至 `https://chat.aibbm.cn`。
- **Android 客户端 OSS 与更新通道**：升级至 `jianqiao-android.apk`（`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.15/jianqiao-android.apk`，精确字节数 **`1660686`** / SHA-256 **`e6017fc4316ec880bdd8587b887f5281e9195c581b5396e82f0137464c53b12e`**，`version_name="2.5.12"`、`version_code=32`）。
- **Windows 桌面端红线**：**生产环境严格维持现网 `v2.5.14` 不动，不切换为 `v2.5.15` exe**。
