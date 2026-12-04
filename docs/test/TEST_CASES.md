# 剑桥项目（jianqiao）客户端验收测试用例库

> 单一事实来源：`docs/test/TEST_CASES.md`
> 适用范围：
> - Android 原生客户端重构（[Issue #4](https://github.com/AI-BBM/jianqiao/issues/4)）、应用内原生文档与媒体浏览器（[Issue #3](https://github.com/AI-BBM/jianqiao/issues/3)）、客户短信验证码登录升级（[Issue #5](https://github.com/AI-BBM/jianqiao/issues/5)）
> - Windows 桌面托盘客户端客户手机验证码登录模式（[Issue #6](https://github.com/AI-BBM/jianqiao/issues/6)）
> 约束基线：
> - Android：Pure Android SDK Java（`minSdk 26 / targetSdk 34`），零 `WebView`、零第三方 JAR/Gradle 依赖，须通过 `android/build.ps1` 与 CI（`aapt2` + `javac`）编译（若引入单元测试则同步执行）。
> - Desktop：Go 原生托盘客户端（`desktop/`），须通过 `go test ./...` 与 `desktop/build.ps1` 打包构建。
> - 安全基线：开源客户端源码严禁包含任何阿里云短信密钥或直连阿里云短信 API，所有验证码发送与校验一律走服务端 `https://chat.aibbm.cn`。

---

## 一、用例总览与需求追踪矩阵

| 用例编号 | 模块 | 关联 Issue | 核心验收点 | 优先级 |
| :--- | :--- | :--- | :--- | :--- |
| TC-AUTH-01 | Android 原生登录与鉴权 | #4 / #5 | 管理员密码登录、`session_token`（`X-Admin-Session`）、校验与登出 | P0 |
| TC-AUTH-02 | Android 客户短信登录 | #4 / #5 | 客户手机号+短信验证码登录（`/api/users/sms/login`）、`X-User-Session`、401 退回与登出 | P0 |
| TC-AUTH-03 | Cookie 与请求头鉴权持久化 | #4 / #5 | `X-Admin-Session` / `X-User-Session` + Cookie 冷启动免重登及 `ChatPushService` 共享鉴权态 | P0 |
| TC-AUTH-04 | Android 短信发送与风控 | #5 | `/api/users/sms/send` 倒计时防重连、错误码展示（`400/429/502/503`）与锁定处理 | P0 |
| TC-ROOM-01 | 会话列表分区 | #4 | 常用 / 不常用会话列表分区及 `last_read_msg_id`、`is_frequent`、`last_sender_*` 展示 | P0 |
| TC-ROOM-02 | 未读红点与计数 | #4 | 常用 & 不常用两区未读小红点、`unread_count` 及 `99+` 展示 | P0 |
| TC-ROOM-03 | 单调已读清零 | #4 | 进入会话触发单调已读上报，未读清零且低 ID 不回退 | P0 |
| TC-SSE-01 | SSE 多端实时同步 | #4 | `event: message` 实时更新列表预览、红点与聊天页消息 | P0 |
| TC-SSE-02 | SSE 多端实时同步 | #4 | `event: read` 多端同步清零未读状态 | P0 |
| TC-CHAT-01 | 原生聊天消息 | #4 | 会话信息加载与历史消息分页（`before_id` / `after_id`） | P0 |
| TC-CHAT-02 | 原生聊天发送 | #4 | 发送文本消息（管理员自动携带 `as_staff: true`） | P0 |
| TC-CHAT-03 | 原生聊天发送 | #4 | 发送图片与文件附件（`multipart/form-data`） | P0 |
| TC-CHAT-04 | 附件下载与缓存 | #4 / #3 | 聊天附件下载、本地缓存命中与重复点击免重复下载 | P1 |
| TC-DOC-01 | 文档浏览器（PDF） | #3 | `PdfRenderer` 原生渲染、翻页/缩放与页码指示（`1 / N`） | P0 |
| TC-DOC-02 | 文档浏览器（DOCX） | #3 | `ZipInputStream` + `XmlPullParser` 解析段落/标题/列表/表格/内嵌图 | P0 |
| TC-DOC-03 | 媒体浏览器（图片） | #3 | `.png/.jpg/.jpeg/.gif/.webp` 全屏原生看图、双指缩放与平移 | P1 |
| TC-DOC-04 | 文档浏览器（文本） | #3 | `.txt/.md/.log/.csv/.json/.yaml/.yml` 原生可滚动文本阅读 | P1 |
| TC-DOC-05 | 格式兜底与外开 | #3 | 老格式 `.doc` 或未知格式提示页 + 一键「用其他应用打开」 | P1 |
| TC-REG-01 | Android 既有能力与构建 | #4 / #3 / #5 | 零 `WebView`、无阿里云密钥、既有服务保留、`build.ps1` 与 CI 编译及 Release 安装 | P0 |
| TC-DESK-01 | Desktop 短信配置页与代理 | #6 | `setup_ui.go`「客户手机验证码登录」Tab、倒计时及 Go 后端代理转发 | P0 |
| TC-DESK-02 | Desktop 配置持久化与退出 | #6 | `config.go` `user` 模式持久化 `user_session_token`、脱敏手机号/昵称与重新验证/退出清除 | P0 |
| TC-DESK-03 | Desktop 客户 SSE 与通知 | #6 | `sse.go` 携带 `X-User-Session` 订阅 `/api/users/events`、系统通知/响铃、直达聊天室及 `401` 处理 | P0 |
| TC-DESK-04 | Desktop 向后兼容与构建测试 | #6 | 单群 URL / 管理员密码模式 100% 兼容、无阿里云密钥、`go test ./...` 与 Windows 打包 | P0 |

---

## 二、详细验收测试用例

### 1. Android 原生登录、短信验证码与 Cookie/Token 持久化（Issue #4 & #5）

#### TC-AUTH-01：管理员原生密码登录、校验与登出
- **前置条件**：App 已安装且处于未登录状态，后端服务 `https://chat.aibbm.cn` 可达。
- **操作步骤**：
  1. 启动 App，选择管理员登录 Tab，输入正确管理员密码与坐席名称（`staff_name`）提交。
  2. 观察登录后是否进入会话列表，并检查 `POST /api/admin/login` 返回的 `session_token` 及 `GET /api/admin/me` 校验结果。
  3. 点击登出操作。
- **预期结果**：
  1. `POST /api/admin/login` 保持管理员密码登录流程完全不变，返回成功并下发 `webchat_admin_session` Cookie 与 JSON `session_token` 字段，原生界面直接跳转至会话列表（无 WebView 页面）。
  2. 原生端携带 `X-Admin-Session: <session_token>` 请求头（及持久化 Cookie）请求 `GET /api/admin/me` 校验通过，展示当前管理员身份。
  3. 登出调用 `POST /api/admin/logout` 成功，本地登录态、`session_token` 与会话 Cookie 清除，页面退回原生登录页。

#### TC-AUTH-02：客户手机号 + 短信验证码登录、401 过期处理与登出（#5）
- **前置条件**：App 处于未登录状态；服务端已配置短信服务且测试手机号可用。
- **操作步骤**：
  1. 进入原生登录页「客户登录」Tab，确认界面包含 11 位手机号输入框、验证码输入框、「获取验证码」按钮、可选昵称输入框与「登录」按钮，且不再使用旧版免验证码 `POST /api/users/identify`。
  2. 输入有效 11 位大陆手机号点击「获取验证码」，收到短信后输入 6 位验证码（及可选昵称），点击「登录」。
  3. 验证登录成功后 `GET /api/users/me` 及后续 API/SSE 请求头。
  4. 模拟服务端会话失效（返回 `401`），观察客户端行为；再次登录后执行登出操作。
- **预期结果**：
  1. 客户端调用 `POST /api/users/sms/login`（请求体含 `phone`、`code`、`nickname`、`current_room_token`、`local_tokens`），返回 HTTP 200 及 `session_token`、`user`（脱敏手机号 `phone_masked`、`user_id`、`nickname`）、`rooms[]`。
  2. 原生端安全持久化保存 `session_token` 与用户信息，后续所有 API 与 SSE 请求均自动携带 `X-User-Session: <session_token>` 请求头；`GET /api/users/me` 校验通过并渲染用户会话列表。
  3. 遇到 `401` 会话过期时清除本地失效凭证并优雅退回登录页，不崩溃或死循环请求；主动登出调用 `POST /api/users/logout` 并清除本地鉴权状态。

#### TC-AUTH-03：Cookie 与 `X-*-Session` 请求头持久化及后台共享
- **前置条件**：已在 TC-AUTH-01 或 TC-AUTH-02 成功登录。
- **操作步骤**：
  1. 彻底杀掉 App 进程后重新冷启动。
  2. 观察前台 HTTP / SSE 请求是否稳定携带 `X-Admin-Session` / `X-User-Session` 请求头（及持久化 Cookie），并检查 `ChatPushService` 后台服务鉴权状态。
- **预期结果**：
  1. 冷启动后 `SharedPreferences` / `CookieManager` 持久化生效，无需重新输入账号密码或重新收验证码即可直接进入会话列表。
  2. `ChatPushService` 与前台 HTTP / SSE 客户端共享同一套持久化会话凭证（`X-Admin-Session` / `X-User-Session` 及 Cookie），鉴权请求不出现 `401 Unauthorized`。

#### TC-AUTH-04：Android 短信验证码发送、倒计时与风控错误提示（#5）
- **前置条件**：App 处于「客户登录」Tab。
- **操作步骤**：
  1. 输入非法手机号（如少于 11 位或非 `1` 开头）点击「获取验证码」或「登录」。
  2. 输入合法 11 位手机号点击「获取验证码」，观察按钮状态与倒计时，尝试连续点击。
  3. 分别验证服务端异常/风控响应展示：冷却未结束再触发（`429 SMS_COOLDOWN` 带 `retry_after`）、频控上限（`429 SMS_RATE_LIMITED`）、未配置/网关失败（`503 SMS_NOT_CONFIGURED` / `502 SMS_SEND_FAILED`）、验证码格式错误/空码（`400 INVALID_CODE_FORMAT` / `SMS_CODE_REQUIRED`）、验证码错误（`401 SMS_CODE_INVALID`）及连错 5 次锁定（`429 SMS_VERIFY_LOCKED`）。
- **预期结果**：
  1. 发送成功后 `POST /api/users/sms/send` 返回 `cooldown_seconds`（默认 60s）与 `phone_masked`，「获取验证码」按钮进入倒计时并置灰禁用，防止重复点击。
  2. 遇到 `429 SMS_COOLDOWN` 时按服务端返回的 `retry_after` 秒数同步倒计时。
  3. 所有错误场景均清晰展示服务端返回的 `error` 文案（如锁定、频控或验证码无效提示），UI 无闪退或卡死。

---

### 2. 会话列表、未读小红点与 99+ 计数（Issue #4）

#### TC-ROOM-01：常用 / 不常用会话列表分区及字段契约展示
- **前置条件**：账号下存在多条会话，分别包含 `is_frequent == true`、`message_count > 0`、`unread_count > 0`、本地置顶以及 `is_frequent == false && message_count == 0 && unread_count == 0` 的会话。
- **操作步骤**：
  1. 管理员登录拉取 `GET /api/admin/rooms?include_archived=0`（客户登录拉取 `GET /api/users/me` 中的 `rooms[]`）。
  2. 检查接口返回的 `last_read_msg_id`、`unread_count`、`is_frequent`、`last_sender_*`（如 `last_sender_name`、`last_sender_role`）字段，以及「常用」与「不常用」两个分区的会话归类和摘要信息（`last_preview`、`last_message_at`、最后发送人）。
- **预期结果**：
  1. `GET /api/admin/rooms` 正确返回 `last_read_msg_id`、`unread_count`、`is_frequent`、`last_sender_*` 字段；归档会话（`archived == true`）不出现在默认列表中。
  2. 满足 `is_frequent == true` 或 `message_count > 0 || unread_count > 0` 或本地置顶的会话归入「常用」分区，其余归入「不常用」分区；长按会话条目可切换本地常用置顶状态（提示「已置入常用会话」/「已取消常用置顶」）。
  3. 两个分区均能正常展开/滚动并展示分区标题统计（如 `常用会话 (N)`、`未读 X`）及最新消息预览（`last_sender_name: last_preview`）与发送时间。

#### TC-ROOM-02：常用 & 不常用两区未读小红点与 `99+` 条数展示
- **前置条件**：构造或准备以下三类未读数会话，且分别出现在「常用」与「不常用」分区中：
  - `unread_count == 0`
  - `1 <= unread_count <= 99`（如 `3`）
  - `unread_count > 99`（如 `120`）
- **操作步骤**：
  1. 刷新会话列表，分别观察「常用」分区和「不常用」分区的会话条目角标。
- **预期结果**：
  1. **「常用」和「不常用」两个分区**在 `unread_count > 0` 时均准确显示未读小红点与未读数字（如 `3`）。
  2. 当 `unread_count > 99` 时，角标展示 `99+` 而非截断或溢出。
  3. 当 `unread_count == 0` 时，不显示未读小红点。

#### TC-ROOM-03：进入会话单调已读清零（`#IL0EIP` 契约）
- **前置条件**：某会话当前 `unread_count > 0`（最新消息 ID 为 `M2`），列表显示小红点与未读数。
- **操作步骤**：
  1. 点击该会话进入原生聊天详情页，观察上报的 `last_read_msg_id`。
  2. 返回会话列表页，观察该会话未读角标变化并再次刷新列表。
  3. 验证单调性：通过接口或并发场景发送一个更小的 `last_read_msg_id`（`M1 < M2`）至 `POST /api/admin/rooms/read` 或 `POST /api/users/rooms/read`。
- **预期结果**：
  1. 进入会话后客户端携带 `X-Admin-Session` / `X-User-Session`（及 Cookie）调用 `POST /api/admin/rooms/read`（管理员）或 `POST /api/users/rooms/read`（客户），传入 `room_token` 与当前最新 `last_read_msg_id`（`M2`），服务端执行单调已读清零并广播 SSE `event: read`。
  2. 返回会话列表后，该会话小红点与未读计数立即清零；刷新列表后服务端 `unread_count == 0` 且 `last_read_msg_id == M2`。
  3. 提交较小的 `M1 < M2` 时，服务端 `last_read_msg_id` 保持单调不回退，已读会话不会重新变成未读。

---

### 3. SSE 多端实时同步（Issue #4）

#### TC-SSE-01：`event: message` 实时推送同步
- **前置条件**：App 端已建立 SSE 连接（管理员 `GET /api/admin/events` / 客户 `GET /api/users/events`）。
- **操作步骤**：
  1. 停留在**会话列表页**时，由另一端（Web/另一台设备）向某会话发送新消息。
  2. 进入该**聊天详情页**后，再由另一端发送新消息。
- **预期结果**：
  1. 在列表页时，对应会话的 `last_preview`、`last_message_at` 实时更新，且未读小红点/计数自动 `+1`（无需手动下拉刷新）。
  2. 在聊天详情页时，新消息实时追加到对话流中，不重复渲染、不丢消息。

#### TC-SSE-02：`event: read` 多端已读同步
- **前置条件**：App 端已建立 SSE 连接（管理员 `GET /api/admin/events` / 客户 `GET /api/users/events`）并停留在会话列表页，某会话显示未读数 `> 0`。
- **操作步骤**：
  1. 在另一端（如 Web 后台或同一账号另一设备）打开该会话并触发 `POST /api/admin/rooms/read` 或 `POST /api/users/rooms/read`。
  2. 观察 App 端会话列表变化。
- **预期结果**：
  1. App 端收到服务端广播的 `event: read` 后，自动更新本地 `last_read_msg_id` 并将该会话未读小红点与条数清零，与另一端保持一致。

---

### 4. 原生聊天文本/图片/文件收发（Issue #4）

#### TC-CHAT-01：会话信息与历史消息分页加载
- **前置条件**：目标会话已有超过 50 条历史消息。
- **操作步骤**：
  1. 点击进入会话，观察初始加载。
  2. 向上滑动至顶部触发历史消息翻页。
- **预期结果**：
  1. 调用 `GET /api/rooms/{token}` 获取房间信息，调用 `GET /api/rooms/{token}/messages?limit=50` 加载最新 50 条消息。
  2. 上滑加载更多时携带 `before_id=<id>` 拉取更早消息，列表位置平滑衔接不跳回底部。

#### TC-CHAT-02：发送文本消息
- **前置条件**：分别以管理员与客户身份进入聊天页。
- **操作步骤**：
  1. 输入普通文本、含换行/Emoji 文本并点击发送。
- **预期结果**：
  1. 调用 `POST /api/rooms/{token}/messages`（`Content-Type: application/json`），管理员身份请求体包含 `as_staff: true`。
  2. 消息发送成功后立即在聊天流中展示，且接收端可正常收到完全一致的文本。

#### TC-CHAT-03：发送图片与文件附件
- **前置条件**：测试机本地备有图片（`.png/.jpg`）与文档（`.pdf/.docx/.txt`）。
- **操作步骤**：
  1. 在原生聊天页选择图片发送。
  2. 在原生聊天页选择文件发送。
- **预期结果**：
  1. 调用 `POST /api/rooms/{token}/messages`（`multipart/form-data`，包含 `file` 字段及管理员时的 `as_staff`）。
  2. 上传成功后对话流正确渲染图片缩略图/文件卡片，点击可下载或打开。

#### TC-CHAT-04：附件下载与本地缓存
- **前置条件**：会话中存在附件消息。
- **操作步骤**：
  1. 首次点击附件，观察下载请求与进度提示。
  2. 退出查看器后再次点击同一附件（可尝试弱网或断网下验证缓存命中）。
- **预期结果**：
  1. 首次点击通过 `GET /api/rooms/{token}/attachments/{attID}/{fileName}` 下载并写入应用本地缓存。
  2. 再次点击直接命中本地缓存秒开，无需重复走网络下载。

---

### 5. 应用内原生文档与媒体浏览器（Issue #3）

#### TC-DOC-01：PDF 原生渲染与交互（`.pdf`）
- **前置条件**：聊天中包含多页 `.pdf` 附件。
- **操作步骤**：
  1. 在聊天页点击 `.pdf` 附件。
  2. 观察渲染效果、滑动翻页、缩放及页码指示器。
- **预期结果**：
  1. 直接在应用内打开 `DocumentViewerActivity`（不跳转外部浏览器或第三方 App），底层使用 `android.graphics.pdf.PdfRenderer` 原生渲染。
  2. 页面清晰无乱码，支持平滑滚动/缩放及翻页，顶部/底部页码指示（如 `1 / N`）随当前页实时更新。

#### TC-DOC-02：Word（`.docx`）原生解析与渲染
- **前置条件**：准备包含多级标题、正文段落、有序/无序列表、表格及内嵌图片的 `.docx` 文件并发送至会话。
- **操作步骤**：
  1. 点击该 `.docx` 附件在应用内打开。
- **预期结果**：
  1. 通过 `ZipInputStream` + `XmlPullParser` 解析 `word/document.xml` 在应用内原生渲染。
  2. 标题层级、段落、列表项、表格行列结构及内嵌图片均能正常展示，无崩溃或空白页。

#### TC-DOC-03：图片全屏原生查看（`.png/.jpg/.jpeg/.gif/.webp`）
- **前置条件**：会话中包含上述常见格式图片。
- **操作步骤**：
  1. 点击图片进入全屏查看器。
  2. 执行双指放大/缩小及放大后的单指拖动平移。
- **预期结果**：
  1. 全屏原生渲染图片（`.gif` 等格式可正常加载不闪退）。
  2. 双指缩放与平移手势流畅跟手，边界回弹/退出返回聊天页正常。

#### TC-DOC-04：文本与代码原生阅读（`.txt/.md/.log/.csv/.json/.yaml/.yml`）
- **前置条件**：会话中包含上述扩展名的 UTF-8 文本/代码文件（含长文本）。
- **操作步骤**：
  1. 点击文本类附件在应用内打开并上下/横向滑动。
- **预期结果**：
  1. `DocumentViewerActivity` 以原生可滚动文本视图打开，中文无乱码，长文本滚动流畅不卡顿。

#### TC-DOC-05：老格式 `.doc` 与不支持格式兜底跳转
- **前置条件**：会话中包含老式二进制 `.doc` 文件及一个未知扩展名文件（如 `.bin` 或 `.zip`）。
- **操作步骤**：
  1. 点击附件进入 `DocumentViewerActivity`。
  2. 点击页面中的「用其他应用打开」按钮。
- **预期结果**：
  1. 页面不崩溃、不白屏，展示清晰的「暂不支持应用内预览」提示界面。
  2. 点击「用其他应用打开」通过 `AttachmentContentProvider` 构造 `Intent.ACTION_VIEW`（带 `FLAG_GRANT_READ_URI_PERMISSION`），成功唤起系统应用选择器。

---

### 6. 编译、CI 与既有原生能力回归（Issue #4, #3 & #5）

#### TC-REG-01：Android 代码约束、安全红线、既有组件与构建发布验证
- **检查项**：
  1. 源码审查：`android/src/cn/aibbm/webchat/MainActivity.java` 及新增 `DocumentViewerActivity` 等代码中无任何 `WebView` 引用与第三方 JAR 依赖；不再通过 `POST /api/users/identify` 免验证码直登。
  2. 安全红线审查：仓库内无任何阿里云短信密钥（AccessKey / Secret）或直连阿里云 API 的代码，所有短信请求统一发往 `https://chat.aibbm.cn`。
  3. 既有组件与深链保留：`ChatPushService`、`BootReceiver`、`AppUpdater`、`AttachmentContentProvider`、`FileDownloader` 均保留且功能正常；`https://chat.aibbm.cn/r/<token>` 与 `/app` 深链唤起可直达对应原生会话。
  4. 本地与 CI 编译/测试：执行 `android/build.ps1` 与 GitHub Actions CI（`aapt2` + `javac`）均零错误通过（若后续引入 Gradle 单元测试则同步执行 `./gradlew testDebugUnitTest assembleDebug`）。
  5. Release 发版包验证：下载 CI 产出的 Release APK 在真机（Android 8.0+ / SDK 26+）安装、覆盖安装及冷启动运行正常。

---

### 7. Windows 桌面托盘客户端短信验证码登录与回归（Issue #6）

#### TC-DESK-01：本地配置页「客户手机验证码登录」与 Go 转发代理
- **前置条件**：运行桌面端进入本地配置页（`desktop/setup_ui.go`）。
- **操作步骤**：
  1. 检查配置页 Tab：确认除原有「客户单群 URL 模式」与「团队全部项目管理员密码模式」外，新增「客户手机验证码登录」页签。
  2. 在新页签输入 11 位手机号，点击「获取验证码」。
  3. 观察倒计时状态与服务端冷却/错误提示；输入 6 位验证码完成登录提交。
- **预期结果**：
  1. 前端按钮进入 60s（或服务端 `retry_after`）倒计时并禁用防重连。
  2. 浏览器请求提交至本地 Go 后端代理接口，由 Go 服务端转发 `POST /api/users/sms/send` 与 `POST /api/users/sms/login` 至 `https://chat.aibbm.cn`，无浏览器跨域报错。
  3. 验证错误/限流/冷却时页面准确展示服务端 `error` 文案。

#### TC-DESK-02：`config.go` 客户会话持久化与退出清除
- **前置条件**：在 TC-DESK-01 中通过短信验证码登录成功。
- **操作步骤**：
  1. 检查本地配置文件持久化字段并重启桌面托盘程序。
  2. 触发「重新验证登录」或「退出清除会话」操作。
- **预期结果**：
  1. `desktop/config.go` 保存客户会话模式（如 `user`）及 `user_session_token`、脱敏手机号（`phone_masked`）与昵称（`nickname`）。
  2. 重启桌面端后自动读取持久化会话并进入已连接状态，无需再次收短信。
  3. 退出清除后本地 `user_session_token` 清空，停止客户 SSE 订阅并引导重新登录。

#### TC-DESK-03：客户模式 SSE 订阅、桌面通知与 401 过期引导
- **前置条件**：桌面端处于客户会话模式并已登录。
- **操作步骤**：
  1. 检查 `desktop/sse.go` 建立 SSE 连接的请求路径与鉴权头。
  2. 由服务端/管理员向该客户名下任一项目房间发送新消息，观察桌面系统通知、响铃及点击通知行为。
  3. 模拟服务端会话过期返回 `401`，观察托盘状态提示。
- **预期结果**：
  1. `sse.go` 携带 `X-User-Session: <user_session_token>` 订阅 `/api/users/events`。
  2. 收到新消息后触发 Windows 系统通知与响铃提醒，点击通知可直达对应项目聊天室。
  3. 收到 `401` 时托盘明确提示会话过期并引导打开配置页重新进行短信验证码登录。

#### TC-DESK-04：桌面端既有模式兼容、安全红线与单元测试/打包验证
- **检查项**：
  1. 向后兼容：原有「客户单群 URL 模式」与「团队全部项目模式（管理员密码）」100% 正常工作，管理员登录兼容 `X-Admin-Session` / `X-Admin-Password`。
  2. 安全红线审查：`desktop/` 代码库中严禁出现任何阿里云短信密钥或直连阿里云接口逻辑。
  3. 自动化测试与打包：在 `desktop/` 目录执行 `go vet ./...` 与 `go test -v -count=1 ./...` 全部通过（覆盖配置读写、验证码转发代理与 SSE 鉴权头）；执行 Windows 打包脚本（`desktop/build.ps1`）成功产出带图标与 PE VersionInfo 的 `jianqiao-desktop.exe`。
