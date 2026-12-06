# 舰桥（jianqiao）Android v2.5.4 正式版（应用内与跨端消除未读后自动清除系统通知栏）发版与验收报告

- **关联需求与发版单**：[Issue #130](https://github.com/AI-BBM/jianqiao/issues/130)（[PR #131](https://github.com/AI-BBM/jianqiao/pull/131)，commit `4a360da`）/ **本单**：[Issue #132](https://github.com/AI-BBM/jianqiao/issues/132)
- **验收基线**：`origin/main` commit `4a360dace947718ec68130aea7cedf7bcb48bbe4`
- **Release 版本**：[`v2.5.4`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.4)（GitHub Actions Release Run [`47686332151`](https://github.com/AI-BBM/jianqiao/actions/runs/47686332151)，Android `v2.5.4 / versionCode = 26`，`applicationId = "cn.aibbm.jianqiao"`）
- **验收执行**：项目测试团队（QA）
- **验收结论**：**通过（PASS，已第一时间回报 PM 放行同步国内 OSS 与更新通道；附 Redmi K50 非阻塞记录）**——在 `origin/main@4a360da` 隔离 worktree 复核旧包名 `cn.aibbm.webchat` 零残留、全仓零 `nm.cancelAll()` 误用、零私钥/零 `WebView`/零 Aliyun/OSS 硬编码；静态审计 `NotificationSyncHelper.kt`、`ChatPushService.java` 与 `MainActivity.java` 确认进房/标已读/返回恢复/跨端 `event: read`（含后台 SSE）/房间同步对账/登出与 `401` 全路径接入系统通知同步清理，冷启动离线缓存走 `renderRoomList(false)` 不误消，且严格隔离 `FOREGROUND_NOTIF_ID = 1001` / `CHANNEL_SERVICE = "webchat_service_v2"` 前台保活通知；Android 全部 21 套 JUnit 测试 **111/111 全绿**（含新增 `NotificationSyncHelperTest` 4/4 与 `PackageIdentityContractTest` 3/3）；GitHub Actions 三端 CI（Run [`47685771189`](https://github.com/AI-BBM/jianqiao/actions/runs/47685771189)）全绿。官方 Release `v2.5.4` 已正式发布，`jianqiao-android.apk`（**`1205974` bytes**，SHA-256 `4e7b888c22448288ebfb005a9bcda858f3a8461a4aba29e1c6df2035b456ea58`）经 `aapt2` 与 `apksigner` 验签通过，证书 MD5 `2186b4a2b2c112e874cb3d3f262b8456` 与 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d` 和工信部备案提取证书 **100% 字节级一致**（`CER_EXACT_MATCH=True`）。

---

## 一、静态代码审计、单测结果、安全红线与三端 CI

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 旧包名与安全红线复核 | `git grep "cn.aibbm.webchat" -- android/`、密钥 / `OSS` / `WebView` / `cancelAll` 扫描 | **通过** | `OLD_PKG_HITS=0`、`KEYSTORE_IN_REPO=0`、`OSS_HITS=0`、源码零 `WebView` 引用（仅 `DocumentViewerActivity` 注释说明零 WebView）；全仓零 `nm.cancelAll()` 调用（仅注释及 `cancelAllMessageNotifications` 安全过滤方法名） |
| 通知 ID 与保活隔离审计 | `NotificationSyncHelper.kt`、`ChatPushService.java` | **通过** | `notificationIdForRoom` 使用 `(token.hashCode() and 0x7fffffff) % 100000 + 2000`（空串返回 `-1`），发通知与清通知严格复用且彻底规避 `Integer.MIN_VALUE` 溢出及 `FOREGROUND_NOTIF_ID = 1001` 冲突；`isMessageNotification` 显式排除 `1001` 与 `CHANNEL_SERVICE = "webchat_service_v2"`；`cancelAllMessageNotifications` 遍历 `nm.getActiveNotifications()` 逐条判断精准取消 |
| 全路径清理与跨端 SSE 审计 | `ChatPushService.java`、`MainActivity.java`、`ForegroundSseClient.java` | **通过** | `MainActivity` 在 `openRoom`、`markRoomReadAsync`（乐观 + 服务端回包 `synced.unreadCount <= 0`）、`onResume`（停留聊天页）、`onReadEvent`、`renderRoomList`/`refreshRooms`（`reconcileRoomNotifications`）、`confirmLogout` 与 `handleAuthExpired` 全路径接入同步清理；冷启动本地 SQLite 缓存加载调用 `renderRoomList(false)` 不误消；`ChatPushService.streamSSE` 升级解析 `event:` 行并在后台收到跨端 `read` 事件（`unread_count <= 0`）直接清理对应通知 |
| Android 全量单元测试 | `.\gradlew.bat testDebugUnitTest --no-daemon` | **通过** | `BUILD SUCCESSFUL in 2m 6s`，**21 套测试共 `111/111` 全部通过（0 失败 / 0 错误 / 0 跳过）**（含新增 `NotificationSyncHelperTest` 4/4 与更新后 `PackageIdentityContractTest` 3/3，以及 `AttachmentShareHelperTest` 7、`ChatAutoScrollPolicyTest` 5、`ChatBubbleLayoutHelperTest` 3、`ChatMentionHelperTest` 7、`ChatSendStateHelperTest` 11、`CoreModelsAndContractTest` 4、`ImageZoomDecodeHelperTest` 4、`IncomingShareHelperTest` 4、`KeepAliveHelperTest` 6、`LocalSyncPolicyTest` 6、`LoginOnboardingPolicyTest` 5、`MarkdownPreviewFormatterTest` 5、`MarkdownTableParserTest` 6、`QrCameraLayoutHelperTest` 4、`QrDecoderTest` 4、`RoomListSortHelperTest` 6、`RoomMembersHelperTest` 7、`SystemNoticeHelperTest` 4、`VideoPlaybackHelperTest` 6） |
| GitHub Actions 三端 CI | `main@4a360da` Run [`47685771189`](https://github.com/AI-BBM/jianqiao/actions/runs/47685771189) | **通过** | `Windows Desktop (Electron test & build)`、`Web Frontend (Vue 3 test & Vite build)`、`Android Client (Gradle Kotlin test & debug APK)` 全部 `completed / success` |

---

## 二、GitHub Release `v2.5.4` 官方产物清单与 `aapt2` / `apksigner` 验签

- **工作流与状态**：`workflow run release.yml` Run [`47686332151`](https://github.com/AI-BBM/jianqiao/actions/runs/47686332151)（`headSha = 4a360dace947718ec68130aea7cedf7bcb48bbe4`），作业耗时 `3m28s`，发布于 `2026-12-06T18:40:10Z`（`isDraft=false`, `isPrerelease=false`）。
- **Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.4

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | **`1205974`** | `4e7b888c22448288ebfb005a9bcda858f3a8461a4aba29e1c6df2035b456ea58` | 本地落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 及 GitHub Release API 摘要完全一致 |
| `android-version.json` | `523` | `35136d7c820621238b71dc23bef13091a4dca7a406d2b96291dae476566aa4f4` | `version_code=26`、`version_name="2.5.4"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `504` | `e09df4d591110347eeb3f25d46b7c8627b400d24509bef1eb8f71d9de88e3155` | `version="2.5.4"`、`min_supported_version="1.0.0"`、`sha256` 匹配桌面 EXE |
| `SHA256SUMS.txt` | `260` | `5f305ba899375fa9d02e86df484a42da566b5007db5da5aaf47d54ae3a7e8632` | 收录 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与 `jianqiao-android.apk` |
| `jianqiao-desktop.exe` / `webchat-desktop.exe` | `121521484` | `17e56aaaab066ee02cdadf1185396431c624eafbebd3b679cb5f3d50a13f4455` | 由 GitHub Release 资产 API 与 `SHA256SUMS.txt` / `desktop-version.json` 交叉核验一致 |

### `aapt2` Manifest & `apksigner` 证书指纹一致性复核
- **`aapt2 dump badging` & `xmltree`**：`package: name='cn.aibbm.jianqiao' versionCode='26' versionName='2.5.4' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'`、`launchable-activity: name='cn.aibbm.jianqiao.MainActivity'`；Provider authority `cn.aibbm.jianqiao.fileprovider`、`.ShareReceiverAlias`（「发送到舰桥」，含 `SEND` / `SEND_MULTIPLE` / `content://` `VIEW`）、`/r/` 与 `/app` 深链、3 个 Activity 的 `screenOrientation=1`（竖屏）、`ChatPushService`（`foregroundServiceType=0x00000200`）、`PushKeepAliveJobService` 与 `BootReceiver` 全部完整保留。
- **`apksigner verify --verbose --print-certs`**：v2 / v3 签名校验通过（`APKSIGNER_EXIT=0`），证书 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`（RSA 2048），SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`、SHA-1 `9fd5c1ce1bbd2464563a7dc807643b3f0e6f4dac`、MD5 `2186b4a2b2c112e874cb3d3f262b8456`，与 `v2.5.0` 提取工信部备案证书对比 **`CER_EXACT_MATCH = True`**。

---

## 三、Redmi K50 真机检查客观记录（非阻塞项）

- 核查 Xiaomi Redmi K50（`WKT4FIBULVQONFOJ`，机型 `22011211C`）两次实测当前前台均为 `com.ss.android.ugc.aweme.lite/com.ss.android.ugc.aweme.socialnotice.view.activity.IntegratedInteractionActivity`，`pm list packages cn.aibbm` 仅存在旧包 `cn.aibbm.webchat`（`versionCode=21`, `versionName=2.4.11`，未安装 `cn.aibbm.jianqiao`）且 `ChatPushService`（`isForeground=true foregroundId=1001`, 渠道 `webchat_service_v2`）正常保活、`CRASH_LINES=0`。
- 按 [Issue #132](https://github.com/AI-BBM/jianqiao/issues/132) 非阻塞原则未打断前台任务，已于验签通过后第一时间向 PM 报备精确字节数与 SHA-256 放行同步国内 OSS 与更新通道，交由主力机原地检查更新直装体验进房/已读/跨端 Web 已读后系统通知自动同步清除及保活通知留存。

---

## 四、国内 OSS 与版本通道上线清单

- **Android 正式安装包（`cn.aibbm.jianqiao` / `versionCode=26` / `versionName="2.5.4"`）**：
  - GitHub Release 直链：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.4/jianqiao-android.apk`
  - **精确字节数**：`1205974`
  - **SHA-256**：`4e7b888c22448288ebfb005a9bcda858f3a8461a4aba29e1c6df2035b456ea58`
  - **`min_supported_code`**：`1`
  - **发布说明（`release_notes`）**：`修复应用内消除未读后系统通知栏未自动消除的问题：进聊天室/标已读/跨端 Web 已读及登出时自动精准清除对应会话系统通知，同时完整保留其他未读会话通知与后台保活服务`
- **Desktop Windows NSIS Installer（`2.5.4`）**：
  - GitHub Release 直链：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.4/jianqiao-desktop.exe`
  - **精确字节数**：`121521484`
  - **SHA-256**：`17e56aaaab066ee02cdadf1185396431c624eafbebd3b679cb5f3d50a13f4455`
