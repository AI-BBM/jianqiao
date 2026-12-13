# 舰桥（jianqiao）Android 端全附件客户端直传 OSS 与 302 跳转下载加固（v2.5.17）QA 验收报告

- **关联需求与交付**：
  - 开发 Issue：[#252](https://github.com/AI-BBM/jianqiao/issues/252) / PR：[#253](https://github.com/AI-BBM/jianqiao/pull/253)（`feat(android): switch attachment uploads to direct OSS PUT and harden 302 redirects (v2.5.17)`）
  - QA 验收单：[#254](https://github.com/AI-BBM/jianqiao/issues/254)（仅验收与测试文档归档，不执行任何生产部署、Tag/Release 触发或生产配置修改操作）
- **统一验收基线**：`origin/main` 完整 commit `71fa1b8a25fc47c97eeaab7bc2cf9a0889e1cba1`
- **验收归档分支**：`qa/issue-254-v2.5.17-oss-direct-upload`
- **变更范围核查**：仅改动 `android/app/` 下 6 个文件（`+1990 / -61`）；`git diff 71fa1b8~1..71fa1b8 -- web/ desktop/` 为 **0 行**（Web 端与 Windows 桌面端零非预期改动）
- **后续发版范围与 Tag 提醒（供 PM 对接红中参考）**：
  - 本次 Android 客户端目标版本为 **`v2.5.17`（`versionCode = 37`）**；当前生产接口 `/api/client/version?platform=android` 尚指向既有 `version_code = 36` / `version_name = "2.5.16"`（SHA-256 `d87faf19065f25bb8ac5759e5273f3c358a7054390fe18ae429f410cb74cced9`）。
  - 因仓库历史已存在 `v2.5.17` ~ `v2.5.22` Git Tag（最新 Tag 为 `v2.5.22`），后续由红中统筹触发正式签名 Android Release 流水线时请使用全新递增 Tag（如 `v2.5.23`），切勿覆盖历史 Tag，且同步更新 `/api/client/version?platform=android` 时仅放行 Android APK（不误覆盖 Windows 桌面端配置）。
- **验收结论**：**通过（PASS）**——代码审计、安全红线核查、现网 `/health` 与 OSS 302 协议兼容性复核、本地 Gradle 全量单测（**26 套件 `159/159`** 全绿，含 `OssTransferHelperTest` 9/9 与 `PackageIdentityContractTest` 3/3）、Debug APK 构建与 `aapt2` 元数据核验、GitHub Actions 三端 CI（Run `49083016174` & `49082954776`）全部通过，零阻塞缺陷，建议交由 PM 对接红中安排 Android `v2.5.17`（`versionCode = 37`）正式签名发版与上线。

---

## 一、GitHub Actions CI 流水线核验

| 检查项 | 流水线 / Run ID | Commit / 分支 | 状态与实测详情 |
| :--- | :--- | :--- | :--- |
| PR #253 分支 CI 检查 | [Run 49082954776](https://github.com/AI-BBM/jianqiao/actions/runs/49082954776) | `feat/android-oss-direct-upload-252@97bc126` | 3 个 Job 全部 `completed / success`（`Web Frontend` ID `150981887219`、`Android Client` ID `150981887379`、`Windows Desktop` ID `150981887410`） |
| `main@71fa1b8a` 三端 CI（Web / Desktop / Android） | [Run 49083016174](https://github.com/AI-BBM/jianqiao/actions/runs/49083016174) | `main@71fa1b8a25fc47c97eeaab7bc2cf9a0889e1cba1` | 3 个 Job 全部 `completed / success`（`Windows Desktop` ID `150982067935`、`Web Frontend` ID `150982068179`、`Android Client` ID `150982068185`） |

---

## 二、代码审计与安全红线复核（基线 `main@71fa1b8a`）

本次变更共涉及 6 个文件：`android/app/build.gradle.kts`、`ApiClient.java`、`FileDownloader.java`、`OssTransferHelper.kt`、`OssTransferHelperTest.kt`、`PackageIdentityContractTest.kt`，逐项审计结果如下：

1. **全入口附件客户端直传 OSS（`OssTransferHelper.kt`、`ApiClient.java`）**：
   - 全量检索 Android 客户端上传调用点，确认相册多选、相机拍摄、视频选择、文件选择（`MainActivity.java:2091` `dispatchAttachmentSend`）及系统外部「发送到舰桥」分享（`MainActivity.java:2515` `sendPendingShareToRoom`）均统一汇聚至 `ApiClient.sendFileMessage`；`File` 与 `byte[]` 两套公开重载全部切换为三步直传：
     1. **申请预签名**：`POST /api/rooms/{roomToken}/uploads/presign`，JSON 请求体 `{file_name, content_type, size_bytes}` 与 `web/src/api/client.js` 协议字段 100% 一致，携带舰桥认证头并调用 `syncCookiesFromConnection`；
     2. **直传 OSS `PUT`**：经 `isSafePresignedUploadUrl` 二次校验后执行 `PUT upload_url`，显式 `setInstanceFollowRedirects(false)`、`setFixedLengthStreamingMode(contentLength)`，`File` 路径采用 16KB 缓冲流式读取（大视频/200MB 文件零 OOM 风险），`UPLOAD_READ_TIMEOUT_MS = 10 * 60 * 1000`（10 分钟，与 Web 端 `UPLOAD_TIMEOUT_MS` 对齐）；仅应用经 `sanitizePresignedPutHeaders` 清洗后的预签名非敏感响应头，**严格不调用 `applyAuthHeaders`**，绝不向 OSS 泄露任何舰桥 Cookie / Bearer / Session 凭证或 `X-Jianqiao-Client`；
     3. **提交附件消息**：`POST /api/rooms/{roomToken}/messages`，JSON 请求体 `{content: "", as_staff, upload_id}`，仅当 `asStaff && visibility == "admin_only"` 时携带 `visibility: "admin_only"`（完整保留隐身模式语义），同步 Cookie 并复用 `parseSentMessage`。
   - **状态码分流与降级策略**：
     - `404` / `501` -> `PresignDecision.FALLBACK_MULTIPART`：平滑回退既有 `sendFileMultipartInternal` / `sendBytesMultipartInternal`（同时采用 `setFixedLengthStreamingMode` 保护大文件回退场景）；
     - `401` -> `PresignDecision.AUTH_EXPIRED`：直接抛出 `ApiClient.AuthExpiredException`，绝不回退；
     - `413` -> `PresignDecision.ERROR`：调用 `formatTooLargeErrorMessage`（优先保留服务端中文报错，否则输出 `单文件最大支持 200 MB，当前文件（... MB）超出限制，请压缩或拆分后重试`），直接抛出 `IOException`，绝不盲目回退 `multipart`；
     - 缺失 `upload_id`、非 `PUT` 方法或非法 `upload_url` -> `PresignDecision.ERROR`，拒绝上传且不回退。
   - **本地大小上限核查**：逐一审计 `MainActivity.java`、`MediaPickerHelper.kt`、`IncomingShareHelper.kt`、`LocalCacheDb.java`（`stageOutboxAttachment` 流式落盘），确认不存在与 200MB 直传冲突的硬编码小文件上限；`OssTransferHelper.DEFAULT_MAX_UPLOAD_MB = 200` 与生产一致。

2. **SSRF、协议安全与跨站 302 下载加固（`OssTransferHelper.kt`、`ApiClient.java`、`FileDownloader.java`）**：
   - **`isSafePresignedUploadUrl` 纵深防护**：生产路径统一传入 `allowLoopbackHttpForTest = false`（仅包内 `*ForTest` 测试入口开放本机回环 HTTP）；严格仅放行公网 `https://` 主机，拦截 `http://`/`file://`/`ftp://`/`javascript:`、含 `user:pass@` 的 URL、单标签主机名、`localhost`/`.localhost`/`.local`/`.internal`/`.home.arpa`、混淆 IPv4（单整数 `2130706433`、十六进制 `0x7f000001`、前导零八进制 `0177.0.0.1`）、全量私网/保留 IPv4 段（`0/8`、`10/8`、`100.64/10`、`127/8`、`169.254/16`、`172.16/12`、`192.0.0/24`、`192.0.2/24`、`192.168/16`、`198.18/15`、`198.51.100/24`、`203.0.113/24`、`>=224/4`）以及非公网 IPv6（`::`、`::1`、`fc00::/7`、`fe80::/10`、`fec0::/10`、`ff00::/8`、`2001:db8::/32` 与 IPv4-mapped `::ffff:a.b.c.d`）。
   - **302 跳转下载统一加固**：`FileDownloader.downloadToCache`（服务于 `DocumentViewerActivity` 图片/视频/PDF/DOCX/XLSX 预览）、`FileDownloader.downloadAndOpen` 及 `ApiClient.fetchBytes`（服务于 `ChatView.loadThumbnailAsync`）全部统一改用 `ApiClient.openGetWithSafeRedirects(...)`：
     - `setInstanceFollowRedirects(false)`，显式跟随 `301/302/303/307/308`，上限 `MAX_REDIRECTS = 5` 跳（超限抛出「下载重定向次数过多」）；
     - `resolveRedirectTarget` 严格禁止 HTTPS→HTTP 协议降级、userinfo 注入与跨站私网/SSRF 跳转；
     - `filterHeadersForTarget` 基于 `AppState.BASE_URL` 对比 `isSameOrigin`（协议+主机+规范端口），一旦跨站跳转至阿里云 OSS 域名，强制剥离 `Authorization`、`Proxy-Authorization`、`Cookie`、`Set-Cookie`、`X-Admin-Session`、`X-User-Session`、`X-Webchat-*`、`X-Jianqiao-Client` 全部敏感头（彻底杜绝跨站凭证泄露及部分 Android ROM 透传 `Authorization` 触发 OSS `400 InvalidArgument`）；即使初始 URL 直接指向 OSS 域名，第 0 跳也会自动剥离鉴权头；
     - `FileDownloader` 从最终 200 连接读取 `Content-Disposition`（完整支持 `filename*=UTF-8''...` 与 `filename="..."`）与 `Content-Type`，文件名与 MIME 识别零回归。

3. **版本契约与安全红线扫描**：
   - `android/app/build.gradle.kts` 更新为 `versionCode = 37`、`versionName = "2.5.17"`，`PackageIdentityContractTest.kt` 同步断言 `VERSION_CODE == 37`、`VERSION_NAME` 匹配 `"2.5.17"` / `"2.5.17-debug"`；
   - 对变更源码执行关键字扫描：`WebView`、`cn.aibbm.webchat`、`AccessKeySecret`、`agent-teams`、`webridge`、`cancelAll` 均为 **0 命中**。

---

## 三、现网协议与 OSS 302 兼容性复核

| 核验项 | 现网只读实测结果 | 与 Android `v2.5.17` 契约比对 |
| :--- | :--- | :---: |
| `GET https://chat.aibbm.cn/health` | `ok: true`, `direct_upload: true`, `max_upload_mb: 200`, `storage_mode: "oss"`, `version: "webchat-1.0.0"` | **100% 兼容**（与 `DEFAULT_MAX_UPLOAD_MB = 200` 及直传协议完全对齐） |
| 服务端附件 302 跳转公网 OSS 预签名直链（`#IL2EQ4` / `#IL2ESA`） | 公网 `https://zhihuicaochang.oss-cn-hangzhou.aliyuncs.com/...`，仅携带 `response-content-disposition` + 原生 `Content-Type` | **100% 兼容**（通过 `isSafePresignedUploadUrl` 校验、跨站剥离鉴权头、`FileDownloader.pickFileName` 完整解析 `filename*=UTF-8''` 与 `Content-Type`） |
| `GET https://chat.aibbm.cn/api/client/version?platform=android` | `version_code: 36`, `version_name: "2.5.16"`, `download_url: ".../jianqiao-android-v2.5.16.apk"` | 符合预期（尚未发版切换，待红中统筹发布 `v2.5.17`） |

---

## 四、本地全量单测与 Debug APK 构建复跑实测

运行环境：JDK `17.0.21.1+2`（`D:\tools\jdk\jdk-17.0.21.1+2`）、Android SDK `34`（`D:\tools\android-sdk`）、工作区 `main@71fa1b8a25fc47c97eeaab7bc2cf9a0889e1cba1`。

| 验证项 | 执行命令 | 实测结果 |
| :--- | :--- | :--- |
| **Android 全量 JUnit 单测（强制重跑）** | `.\gradlew.bat testDebugUnitTest --rerun-tasks --console=plain` | `BUILD SUCCESSFUL in 1m 3s`；JUnit XML 统计 **`suites=26 tests=159 fail=0 err=0 skip=0`** |
| **`OssTransferHelperTest` 专项单测** | `TEST-cn.aibbm.jianqiao.OssTransferHelperTest.xml` | **`9/9` 通过**（`0.084s`）：涵盖公网 HTTPS 白名单、SSRF/私网/IPv6/混淆 IP 拦截、presign/commit JSON 契约、2xx/404/501/401/413/非 PUT 响应解析、PUT 鉴权头清洗、301/302/303/307/308 跨站策略、本地 HTTP 服务 `File`/`byte[]` 端到端直传零鉴权泄露、404/501 回退与 401/413 不回退、302 跨站剥离与 >5 跳循环拦截 |
| **`PackageIdentityContractTest` 版本契约** | `TEST-cn.aibbm.jianqiao.PackageIdentityContractTest.xml` | **`3/3` 通过**（`0.003s`），校验 `cn.aibbm.jianqiao` 包名、`versionCode = 37`、`versionName = "2.5.17"` |
| **Debug APK 构建与 `aapt2` 核验** | `.\gradlew.bat assembleDebug --console=plain` & `aapt2 dump badging` | `BUILD SUCCESSFUL`；产出 `android/app/build/outputs/apk/debug/app-debug.apk`，精确大小 **`2,068,337` bytes**，SHA-256 `475f342a5d464e8b1aa7fa408aca0c6b5b7e81f347b4fd7f49cf8a9adf73feda`；`aapt2` 核对 `package: name='cn.aibbm.jianqiao.debug' versionCode='37' versionName='2.5.17-debug'`、`sdkVersion:'26'`、`targetSdkVersion:'34'` |

---

## 五、放行结论

**PASS（验收通过）**。PR #253（`origin/main@71fa1b8a`）完整且高质量地实现了 Android 端全部附件客户端预签名直传 OSS（`presign -> PUT -> commit`）与 302 跳转下载跨站鉴权头剥离加固，安全红线、协议兼容性、本地 26 套件 159 项全量单测、Debug APK 构建与三端 CI（Run `49083016174`）均 100% 达标，且未引入任何 Web 端或桌面端非预期改动。可交由 PM 对接红中推进 Android `v2.5.17`（`versionCode = 37`）正式签名构建与上线分发。
