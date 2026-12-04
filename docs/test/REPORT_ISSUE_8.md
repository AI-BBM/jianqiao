# Issue #8 阶段性验收测试报告：Android 纯原生客户端重构（#4 / PR #7）

- **关联 Issue**：[Issue #8](https://github.com/AI-BBM/jianqiao/issues/8)、[Issue #4](https://github.com/AI-BBM/jianqiao/issues/4)、[PR #7](https://github.com/AI-BBM/jianqiao/pull/7)
- **验收目标基线**：`ed52701842586cf488c48469ecddb9247ee63e79`（PR #7 合入节点）
- **最新 `main` 回归验证基线**：`dc2f287338278463c26446a9289c58db9034dd9e`（已同步合入 PR #9/#3、PR #10/#5、PR #11/#6、PR #15/#12、PR #16/#13）
- **测试用例库**：[`docs/test/TEST_CASES.md`](./TEST_CASES.md)
- **执行日期**：2026-12-04
- **测试结论**：**阶段性验收通过（在最新 `main` `dc2f287` 上静态代码与安全红线审查、Android APK 本地构建、Desktop 12/12 单元测试与打包、GitHub Actions CI 及现网非破坏性契约核验全绿；真机有鉴权端到端交互手测及 #12/#13/#14 整包回归待 Issue #14 合入后统一发版验收阶段执行）**

---

## 一、测试用例建设范围（`docs/test/TEST_CASES.md`）

已建立统一验收测试用例库 [`docs/test/TEST_CASES.md`](./TEST_CASES.md)，共 29 条可追溯用例：
- **Issue #4（已合入）**：原生登录与鉴权（`TC-AUTH-01` ~ `TC-AUTH-03`）、常用/不常用双区会话列表与未读红点/`99+` 计数（`TC-ROOM-01` ~ `TC-ROOM-03`）、SSE 多端同步（`TC-SSE-01` ~ `TC-SSE-02`）、原生聊天与附件下载（`TC-CHAT-01` ~ `TC-CHAT-04`）、约束与既有组件回归（`TC-REG-01`）。
- **协同特性与规划用例**：
  - [Issue #3](https://github.com/AI-BBM/jianqiao/issues/3)（已合入）：应用内原生文档与媒体浏览器（`TC-DOC-01` ~ `TC-DOC-05`）。
  - [Issue #5](https://github.com/AI-BBM/jianqiao/issues/5)（已合入）：Android 客户手机短信验证码登录升级（`TC-AUTH-02`、`TC-AUTH-04`）。
  - [Issue #6](https://github.com/AI-BBM/jianqiao/issues/6)（已合入）：Windows 桌面端客户手机验证码登录模式（`TC-DESK-01` ~ `TC-DESK-04`）。
  - [Issue #12](https://github.com/AI-BBM/jianqiao/issues/12)（已合入）：Android 微信风格极简聊天输入栏与 `+` 宫格面板（`TC-CHAT-05` ~ `TC-CHAT-06`）。
  - [Issue #13](https://github.com/AI-BBM/jianqiao/issues/13)（已合入）：Android 原生「扫一扫」与扫码授权登录（`TC-QR-01` ~ `TC-QR-03`）。
  - [Issue #14](https://github.com/AI-BBM/jianqiao/issues/14)（待合入）：Windows 桌面端扫码登录模式（`TC-DESK-05` ~ `TC-DESK-06`）。

---

## 二、静态代码审查与契约一致性核验（基线 `dc2f287`）

| 检查项 | 核验依据（文件与符号） | 结果 |
| :--- | :--- | :--- |
| 零 `WebView` 实现 | `Select-String -Path android/src/cn/aibbm/webchat/*.java -Pattern "WebView\|webkit\.Web"` 返回 0 处匹配；UI 全量由 `LoginView`、`RoomListView`、`ChatView`、`MainActivity`、`DocumentViewerActivity`、`QrScanActivity` 等原生组件构建 | **通过** |
| 密钥与短信安全红线 | `git ls-files '*.jks' '*.keystore' '*.pfx' '*.p12' '*.pem' '*.key'` 返回 0 个文件；`android/src/cn/aibbm/webchat/*.java` 与 `desktop/*.go` 无阿里云短信密钥或直连阿里云 API 调用 | **通过** |
| 原生鉴权头与持久化 | `ApiClient` 定义 `HEADER_ADMIN_SESSION`（`X-Admin-Session`）、`HEADER_USER_SESSION`（`X-User-Session`），`syncCookiesFromConnection` / `persistSessionToken` 写入 `SharedPreferences` + `CookieManager`，`applyAuthHeaders` 统一注入 HTTP / `multipart/form-data` / `FileDownloader` / `ForegroundSseClient` / `ChatPushService`，`MainActivity.onCreate` 调用 `ApiClient.restoreCookiesFromPrefs(this)` | **通过** |
| 会话分区与红点/`99+` | `Models.parseRoomJson` 解析 `last_read_msg_id`、`unread_count`、`is_frequent`、`last_sender_name`/`role`/`id`；`Models.partitionRooms` 过滤 `archived` 并按 `isFrequentEffective(localPinned)` 分区；`RoomListView` 对**常用**与**不常用**双区均展示未读小红点、`N条未读` 及 `Models.formatUnreadBadge`（`> 99` 显示 `99+`）；长按可切换本地常用置顶 | **通过** |
| 单调已读清零与 SSE 同步 | `ApiClient.markRoomRead` 调用 `POST /api/admin/rooms/read` 或 `/api/users/rooms/read`；`Models.RoomInfo.applyReadMonotonic` 防止低 ID 回退；`ForegroundSseClient` 订阅 `/api/admin/events` / `/api/users/events` 并分发 `event: message` 与 `event: read` 至 `MainActivity.onMessageEvent` / `onReadEvent` | **通过** |
| 原生聊天与既有组件 | `ApiClient` + `ChatView` 支持 `GET /api/rooms/{token}`、分页加载（`limit=50` / `before_id`）、文本（管理员带 `as_staff: true`）及 `multipart/form-data` 文件发送；保留 `ChatPushService`、`BootReceiver`、`AppUpdater`、`AttachmentContentProvider`、`FileDownloader` 及 `/r/`、`/app` 深链入口 | **通过** |

---

## 三、本地构建与自动化回归测试结果（基线 `dc2f287`）

| 验证项目 | 执行命令 / CI 流水线 | 实测结果 |
| :--- | :--- | :--- |
| GitHub Actions CI（`dc2f287`） | Workflow `CI`（Run ID `47319618424`） | `completed / success` |
| 本地 Android APK 构建 | `.\android\build.ps1 -AllowDebugKeystore`（SDK `34.0.0` / `android-34`） | 退出码 `0`；产出 `jianqiao-android.apk`（127,931 bytes，v1.3.0 / code 5，SHA-256 `f44e58ace4fcb6477f6e8765dcfdee985a880c3e44b81388097908599c81d144`），`apksigner` v2/v3 验签通过 |
| APK 清单与深链校验 | `aapt2 dump badging` 与 `android/AndroidManifest.xml` 核查 | `package: name='cn.aibbm.webchat' versionCode='5' versionName='1.3.0'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`launchable-activity: name='cn.aibbm.webchat.MainActivity'`（含 `/r/`、`/app` 深链、`DocumentViewerActivity`、`QrScanActivity` 及 `CAMERA` 权限） |
| Android 单元测试说明 | 检查 `android/` 目录 | 仓库当前未保留独立 `NativeClientContractTest` 文件；Android 端以 `android/build.ps1` 全链路编译打包、CI `aapt2`+`javac` 检查及静态审查覆盖 |
| Windows 桌面端静态检查 | `desktop/` 下执行 `go vet ./...` | 退出码 `0` |
| Windows 桌面端单元测试 | `desktop/` 下执行 `go test -v -count=1 ./...` | **12/12 PASS**（`0.033s`） |
| Windows 桌面端打包构建 | `.\desktop\build.ps1 -Version "1.3.0"` | 退出码 `0`；产出 `jianqiao-desktop.exe`（7,415,808 bytes，SHA-256 `d7455512a38ae27e73ec9fe7501c68e51a4b367f09f7e054244ddbfbf5edcd99`），`--version` 输出 `1.3.0` |

---

## 四、现网 `https://chat.aibbm.cn` 非破坏性契约核验

在测试过程中仅发起只读或非法参数校验请求（未触发真实短信发送，未探测未授权业务数据）：

| 接口与请求 | 实测响应 | 核验结论 |
| :--- | :--- | :--- |
| `GET /api/client/version?platform=android` | HTTP 200：`{"version_code":5,"version_name":"1.3.0",...,"min_supported_code":1}` | 与 `AndroidManifest.xml`（`versionCode=5`, `versionName=1.3.0`）完全一致 |
| `GET /api/admin/me`（未登录） | HTTP 200：`{"authenticated":false}` | 匹配 `ApiClient.fetchAuthState` 的 `authenticated` 布尔校验 |
| `GET /api/users/me`（未登录） | HTTP 200：`{"authenticated":false}` | 匹配 `ApiClient.fetchAuthState` 的 `authenticated` 布尔校验 |
| `GET /api/admin/rooms?include_archived=0`（未登录） | HTTP 401：`{"error":"请先登录管理后台","ok":false}` | 鉴权拦截符合预期 |
| `POST /api/admin/rooms/read`（未登录） | HTTP 401：`{"error":"请先登录管理后台","ok":false}` | 鉴权拦截符合预期 |
| `POST /api/users/identify`（无验证码直登请求） | HTTP 400：`{"code":"SMS_CODE_REQUIRED","error":"请输入短信验证码","ok":false}` | 确认服务端 `#IL0G3Q` 已封堵旧免密直登，与已合入 Issue #5 的短信登录改造匹配 |
| `POST /api/users/sms/send`（非法手机号 `123`） | HTTP 400：`{"code":"INVALID_PHONE","error":"手机号格式不正确，请输入 11 位中国大陆手机号","ok":false}` | 符合 #5 / #6 契约 |
| `POST /api/users/sms/login`（非法手机号 `123`） | HTTP 400：`{"code":"INVALID_PHONE","error":"手机号格式不正确，请输入 11 位中国大陆手机号","ok":false}` | 符合 #5 / #6 契约 |
| `POST /api/auth/qr/scan`（未登录） | HTTP 401：`{"code":"UNAUTHORIZED","error":"请先在手机端登录舰桥账号","ok":false}` | 符合 `#IL0GD9` / #13 扫码鉴权契约 |
| `POST /api/auth/qr/confirm`（未登录） | HTTP 401：`{"code":"UNAUTHORIZED","error":"请先在手机端登录舰桥账号","ok":false}` | 符合 `#IL0GD9` / #13 授权确认契约 |
| `GET /api/auth/qr/status?qr_id=nonexistent&poll_secret=bad` | HTTP 404：`{"code":"QR_NOT_FOUND","error":"二维码不存在","ok":false}` | 符合 `#IL0GD9` / #14 轮询错误处理契约 |

---

## 五、测试边界说明与后续观察（非阻塞）

1. **实机交互测试边界**：本阶段未持有现网管理员密码且不主动发送真实客户短信验证码，亦未向本地测试手机覆盖安装或跑真实账号会话；有鉴权场景的 `GET /api/admin/rooms` 真实数据渲染、双端 SSE 实时消息/已读同步及 #12/#13/#14 真机手测，将在 Issue #14 合入后的统一发版验收阶段执行。
2. **已跟踪改进与遗留观察**：
   - Issue #4 基线（`ed52701`）期间记录的「客户免密登录升级为短信验证码」与「`ApiClient.adminLogin` 读取 JSON `session_token`」两项，已在后续合入的 **Issue #5（PR #10 / `d05f6c0`）** 中完成落地（现已使用 `/api/users/sms/send`、`/api/users/sms/login` 与 `Models.extractSessionToken`）。
   - **`BootReceiver` 会话检测（非阻塞观察）**：`BootReceiver.onReceive` 目前仅读取 `CookieManager.getInstance().getCookie(AppState.BASE_URL)` 判定是否启动 `ChatPushService`，建议后续可顺手改为调用 `ApiClient.hasAnySession(context)` 以同时覆盖仅保存在 `SharedPreferences` 中的会话令牌。
