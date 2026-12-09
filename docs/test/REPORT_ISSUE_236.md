# Issue #236（PR #237 / 验收单 #238）全链路 QA 验收与发版报告

- **关联需求与交付**：
  - 开发 Issue：[#236](https://github.com/AI-BBM/jianqiao/issues/236) / PR：[#237](https://github.com/AI-BBM/jianqiao/pull/237)
  - QA 验收与发版单：[#238](https://github.com/AI-BBM/jianqiao/issues/238)
- **合入基线提交**：`origin/main@423f4afe335ebc03e3d23fdb0e6c58db78a19402`
- **验收环境隔离**：独立 QA worktree（`D:\AI-BBM\jianqiao\jianqiao-qa-issue238`），分支 `qa/issue-238-client-type-badges`
- **发布范围声明**：本次放行 **Web 热更（`web/dist/` 共 9 个文件，含 `sw.js`）+ Android `v2.5.16`（`versionCode = 36`）**。因仓库历史已占用 `v2.5.16` Tag，按 Tag 防覆盖纪律触发全新 **`v2.5.19`** Release 工作流构建正式签名 Android APK；**Windows 桌面端生产严格维持既有 `v2.5.14`（`desktop/package.json` 版本 `"2.5.14"`）不动**。

---

## 一、CI 与发布流水线核验

| 检查项 | 流水线 / Run ID | 状态与结论 |
| --- | --- | --- |
| `main` 三端 CI（Web / Desktop / Android） | [Run 48287634336](https://github.com/AI-BBM/jianqiao/actions/runs/48287634336) | 3 个 Job 全部 `completed / success` |
| 官方签名 Release 构建与发布（Tag `v2.5.19`） | [Run 48287948405](https://github.com/AI-BBM/jianqiao/actions/runs/48287948405) | `completed / success`（2m59s），产物已独立下载验签 |

---

## 二、代码审计与安全合规扫描

1. **Web 端（`web/`）**：
   - `web/src/utils/members.js`：`CLIENT_TYPE_HEADER = 'X-Jianqiao-Client'`、`CLIENT_TYPE_ORDER = ['desktop', 'android', 'web_pc', 'web_mobile']`、`CLIENT_TYPE_LABELS`（`PC EXE` / `安卓端` / `PC 网页` / `手机网页`）；`detectClientType()` 精确判定 `desktop` / `web_mobile` / `web_pc`；`appendClientTypeQuery()` 注入 `?client=`；`getMemberClientTypeBadges()` 在线优先读取 `online_client_types`（缺失回退 `last_client_type`）、离线读取 `last_client_type`，且对 `isAdmin=false` 与 `isAiMember(member)` 严格返回空数组。
   - `web/src/api/client.js` & `web/src/api/sse.js`：`requestJson` 与 `uploadAttachmentMultipart` 统一附带 `X-Jianqiao-Client`；`putFileToPresignedUrl` 仅使用预签名 `headers`，严格不附带 `X-Jianqiao-Client`（避免第三方存储 CORS 预检失败）；`startGlobal` 与 `startRoomFallback` 为 EventSource URL 统一附加 `?client=`。
   - `web/src/components/RoomMembersDrawer.vue`：内层面板 `#roomMembersDrawer.rmd-panel` 仅当 `isAdmin=true` 时在 `.rmd-member-sub-row` 渲染 `.rmd-client-pill.is-online` / `.rmd-client-pill.is-offline`，项目助手分组始终零渲染端类型胶囊。
2. **Android 端（`android/`）**：
   - `RoomMembersHelper.kt`：定义 `CLIENT_TYPE_HEADER = "X-Jianqiao-Client"`、`CLIENT_TYPE_ANDROID = "android"`、`CLIENT_TYPE_ORDER`、`CLIENT_TYPE_LABELS`、`resolveMemberClientTypeLabels(member, isAdmin)`（`isAdmin` + 非 AI 门控）及 `appendClientTypeQuery`。
   - `ApiClient.java` / `ForegroundSseClient.java` / `ChatPushService.java`：认证 REST 请求附加 `X-Jianqiao-Client: android`，SSE 连接透传 `?client=android`。
   - `RoomMembersDialog.java`：接收 `boolean isAdmin`，项目助手与普通客户视角严格传空集合，`FlowRowLayout` 流式折行展示端类型胶囊。
3. **源码与产物安全扫描**：
   - 针对工作区源码与生产 `web/dist/` 执行敏感凭证及第三方泄露字符串扫描，退出码均证实零命中（`SRC_SEC_EXIT=1`、`DIST_SEC_EXIT=1`）。

---

## 三、三端本地单元测试与生产构建实测

| 端别 | 执行命令 | 实测结果 |
| --- | --- | --- |
| **Web（Vitest + Vite `v6.4.6`）** | `cd web && npm ci && npm test && npm run build` | **27 个测试文件 `166/166` 全部通过**（耗时 2.15s，含 `test/client-types.test.js` 10 条、`test/members.test.js` 6 条）；生产构建产出 `web/dist/` 共 9 个文件 |
| **Desktop（Node Test Runner）** | `cd desktop && npm ci && npm test` | **`38/38` 全部通过**（412.3766ms）；确认 `desktop/package.json` 版本号保持 `"2.5.14"` |
| **Android（Gradle + JUnit + Debug APK）** | `$env:ANDROID_HOME="C:\Users\hxx\AppData\Local\Android\Sdk"; cd android && .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` | `BUILD SUCCESSFUL in 47s`；JUnit XML 统计 **`suites=25 tests=150 fail=0 err=0 skip=0`**（含 `RoomMembersHelperTest` 10 条、`ReadReceiptHelperTest` 8 条、`RoomListSortHelperTest` 7 条、`NotificationSyncHelperTest` 4 条、`PackageIdentityContractTest` 3 条） |

---

## 四、Web 生产包（`web/dist/`）Playwright 全场景回归验证

以实际构建的 `D:\AI-BBM\jianqiao\jianqiao-qa-issue238\web\dist` 启动本地静态服务并运行 5 套端到端 Playwright 验证脚本，总结果 **`ALL_PW238_EXIT=0`**：

1. **`verify_issue238_full.py`（Issue #236 专项全验证，EXIT=0）**：
   - `PASS admin client badges (web_pc, 1280x800 light, oss_put_clean=True, 0 errors)`：验证 PC 网页端 REST/`multipart` 携带 `X-Jianqiao-Client: web_pc`、SSE 携带 `?client=web_pc`、OSS 预签名 `PUT` 严格零附带 `X-Jianqiao-Client`，管理员在 `#roomMembersDrawer` 准确看到在线多端与最后离线端胶囊，项目助手零胶囊。
   - `PASS admin client badges (web_mobile, 390x844 dark, oss_put_clean=False, 0 errors)`：验证 `390×844` 深色手机浏览器模式携带 `X-Jianqiao-Client: web_mobile` 与 `?client=web_mobile`，窄屏抽屉无横向溢出、胶囊无裁切。
   - `PASS admin client badges (desktop, 1280x800 light, oss_put_clean=False, 0 errors)`：验证桌面端桥接环境携带 `X-Jianqiao-Client: desktop` 与 `?client=desktop`。
   - `PASS customer strict 0 client pills + landing / (1280x800, 0 errors)`：验证普通客户态 `#roomMembersDrawer` 严格 `0` 个端类型胶囊，落地页 `/` 正常无错。
2. **历史核心特性全回归（全部 EXIT=0）**：
   - `verify_issue234_full.py`（隐身模式 `admin_only` 与单条删除 + `message_deleted` IndexedDB 抹除）：双视口双主题与客户隔离全部通过（0 errors）。
   - `verify_issue230_full.py`（系统消息静默、零未读/推送与方案 C）：全部通过（0 errors）。
   - `verify_issue226_full.py`（方案 C「项目助手已读」回执与同消息多题选择题卡片）：全部通过（0 errors）。
   - `verify_issue226_regression.py`（登录、房间消息、搜索、引用、语音、大文件直传/413、离线冷启动断网模拟、热更新横幅等全功能回归）：`ALL_REGRESSION_CHECKS_PASSED`（EXIT=0）。

---

## 五、生产发布产物精确交付清单与 APK 验签记录

### 1. Web 热更构建清单（`web/dist/` 全部 9 个文件，含 `sw.js`）

| 相对路径 | 精确字节数 (Bytes) | 64 位 SHA-256 摘要 |
| --- | ---: | --- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-2KDTApnr.css` | `96775` | `bad39de2e60dc136056e3f99074873e4f3d26a0a6ca7d4d57e1b5358496e5d15` |
| `assets/index-BlqGtJ6w.js` | `475131` | `63b6d25e4c01728083fa7e4de13df9037eb2546164ade48f8de09afa53a6df5b` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `0d5c029165c56236f1264592ab1ad3a36bc7b9d85384d4c28d8de1fe3979b7c3` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |
| `sw.js` | `7195` | `03eeb5bd20336c438d87a69e9c6692afe00ae07b4168b3d1cef314cf6651d5e5` |

### 2. Android 正式签名安装包核验（Release `v2.5.19`）

- **GitHub Release**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.19
- **APK 下载地址**：https://github.com/AI-BBM/jianqiao/releases/download/v2.5.19/jianqiao-android.apk
- **`android-version.json` 核验**：`version_code: 36`、`version_name: "2.5.16"`、`min_supported_code: 1`
- **精确字节数**：`1672974` bytes
- **64 位 SHA-256**：`d87faf19065f25bb8ac5759e5273f3c358a7054390fe18ae429f410cb74cced9`（与 Release 页面摘要、`android-version.json` 及 `SHA256SUMS.txt` 三方一致）
- **`aapt2 dump badging`**：`package: name='cn.aibbm.jianqiao' versionCode='36' versionName='2.5.16'`, `sdkVersion:'26'`, `targetSdkVersion:'34'`, `application-label:'舰桥'`
- **`apksigner verify`**：`Verifies`（退出码 `0`，APK Signature Scheme v2 = `true`、v3 = `true`；Signer #1 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`，证书 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`）
- **Windows 桌面端版本提醒**：Release `v2.5.19` 附带的 `.exe` 仅为流水线共跑产物；**生产环境 Windows 桌面端继续严格保持既有 `v2.5.14` 安装包不变**。

---

## 六、验收结论

**PASS（建议正式上线 Web 热更 + Android `v2.5.16` / `versionCode=36`，Windows 桌面端维持 `v2.5.14`）**。全部单元/构建/Playwright 回归/签名与安全核验均已完成且无阻塞缺陷。
