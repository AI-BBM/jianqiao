# 舰桥（jianqiao）Android v2.5.3 正式版（微信式乐观发送 + 本地 SQLite 缓存增量同步）发版与验收报告

- **关联需求与发版单**：[Issue #126](https://github.com/AI-BBM/jianqiao/issues/126)（[PR #127](https://github.com/AI-BBM/jianqiao/pull/127)，commit `6668c9c`）/ **本单**：[Issue #128](https://github.com/AI-BBM/jianqiao/issues/128)
- **验收基线**：`origin/main` commit `6668c9cb712545a7c86c87111778658b33aa5583`
- **Release 版本**：[`v2.5.3`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.3)（GitHub Actions Release Run [`47642934156`](https://github.com/AI-BBM/jianqiao/actions/runs/47642934156)，Android `v2.5.3 / versionCode = 25`，`applicationId = "cn.aibbm.jianqiao"`）
- **验收执行**：项目测试团队（QA）
- **验收结论**：**通过（PASS，可同步国内 OSS 上线；附 Redmi K50 非阻塞记录）**——在 `origin/main@6668c9c` 上复核旧包名 `cn.aibbm.webchat` 零残留、零私钥/零 `WebView`/零 Aliyun OSS 硬编码；完成 `LocalCacheDb`、`ChatSendStateHelper`、`LocalSyncPolicy`、`ChatView`、`MainActivity` 与 `ApiClient` 静态审计（不锁发送按钮、失败红点交互、SSE 防重、按账号隔离、退登彻底清库、离线冷启动不误踢登录）；Android 全部 20 套 JUnit 测试 **107/107 全绿**（含新增 `ChatSendStateHelperTest` 11/11 与 `LocalSyncPolicyTest` 6/6）；GitHub Actions 三端 CI（Run [`47642700538`](https://github.com/AI-BBM/jianqiao/actions/runs/47642700538)）全绿。官方 Release `v2.5.3` 已正式发布，`jianqiao-android.apk`（**`1205974` bytes**，SHA-256 `aed711064675190ae5edf69ef314db072e0c662cea02a8ceec15a944b38bc6ba`）经 `aapt2` 与 `apksigner` 验签通过，证书 MD5 `2186b4a2b2c112e874cb3d3f262b8456` 与 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d` 和工信部备案提取证书 **100% 字节级一致**（`CER_EXACT_MATCH=True`），已第一时间通知 PM 协调红中同步国内 OSS。

---

## 一、静态代码审计、单测结果、安全红线与三端 CI

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 旧包名与安全红线复核 | `git grep "cn.aibbm.webchat" -- android/`、密钥 / `OSS` / `WebView` 扫描 | **通过** | `OLD_PKG_HITS=0`、`KEYSTORE_IN_REPO=0`、`OSS_HITS=0`、源码零 `WebView` 引用（仅 `MimeTypeMap`/`CookieManager` 工具类及注释提及） |
| 微信式乐观发送审计 | `ChatView.java`、`MainActivity.java`、`ChatSendStateHelper.kt` | **通过** | 点击发送即清空输入框、追加本地 `STATE_SENDING` 气泡并保持 `sendBtn` 不锁死支持连发；气泡左侧显示轻量加载转圈，发送失败切 `STATE_FAILED` 并展示 `#FA5151` 红圈 `!`（`36dp` 热区），点击弹窗提供加粗绿字「重新发送」与红字「删除」；`ChatSendStateHelper.mergeIncomingServerMessage` / `reconcileSendSuccess` 按 `localId` 与 FIFO 在途匹配消除 SSE 竞态双气泡 |
| SQLite 缓存、离线与退登审计 | `LocalCacheDb.java`、`LocalSyncPolicy.kt`、`MainActivity.java`、`ApiClient.java` | **通过** | 原生 `SQLiteOpenHelper`（`jianqiao_local_cache.db` WAL 模式、`cached_rooms`/`cached_messages`/`room_sync_meta`）严格按 `accountKey` 分区隔离；启动 `downgradeAllSendingToFailed` 自动将遗留 `STATE_SENDING` 降级为 `STATE_FAILED`；`bootstrapAuth` 区分 `OFFLINE_CACHE_OK`（断网/5xx 保留登录进本地缓存）与 `EXPIRED_401`（仅明确未认证踢回登录）；有缓存房间进房走 `after_id` 增量同步；登出与过期立即调用 `cacheDb.clearAll()` 与 `LocalCacheDb.clearOutboxDir()` 彻底清库 |
| Android 全量单元测试 | `.\gradlew.bat testDebugUnitTest --no-daemon` | **通过** | `BUILD SUCCESSFUL in 33s`，**20 套测试共 `107/107` 全部通过（0 失败 / 0 错误 / 0 跳过）**（含新增 `ChatSendStateHelperTest` 11/11、`LocalSyncPolicyTest` 6/6，以及 `AttachmentShareHelperTest` 7、`ChatAutoScrollPolicyTest` 5、`ChatBubbleLayoutHelperTest` 3、`ChatMentionHelperTest` 7、`CoreModelsAndContractTest` 4、`ImageZoomDecodeHelperTest` 4、`IncomingShareHelperTest` 4、`KeepAliveHelperTest` 6、`LoginOnboardingPolicyTest` 5、`MarkdownPreviewFormatterTest` 5、`MarkdownTableParserTest` 6、`PackageIdentityContractTest` 3、`QrCameraLayoutHelperTest` 4、`QrDecoderTest` 4、`RoomListSortHelperTest` 6、`RoomMembersHelperTest` 7、`SystemNoticeHelperTest` 4、`VideoPlaybackHelperTest` 6） |
| GitHub Actions 三端 CI | `main@6668c9c` Run [`47642700538`](https://github.com/AI-BBM/jianqiao/actions/runs/47642700538) | **通过** | `Android Client (Gradle Kotlin test & debug APK)`、`Windows Desktop (Electron test & build)`、`Web Frontend (Vue 3 test & Vite build)` 全部 `completed / success` |

---

## 二、GitHub Release `v2.5.3` 官方产物清单与 `aapt2` / `apksigner` 验签

- **工作流与状态**：`workflow run release.yml` Run [`47642934156`](https://github.com/AI-BBM/jianqiao/actions/runs/47642934156)（`headSha = 6668c9cb712545a7c86c87111778658b33aa5583`），作业耗时 `3m1s`（整体 `3m19s`），发布于 `2026-12-06T11:19:39Z`（`isDraft=false`, `isPrerelease=false`）。
- **Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.3

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | **`1205974`** | `aed711064675190ae5edf69ef314db072e0c662cea02a8ceec15a944b38bc6ba` | 本地落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 及 GitHub Release 元数据完全一致 |
| `android-version.json` | `579` | `fa02bb02292299285b583905a2eb1bdcc4cd6d8be8d117118ee107d952d68816` | `version_code=25`、`version_name="2.5.3"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `560` | `c9cbdb1aac261f7f39237bd3a5b9689529660442af5444648935229da1db5b44` | `version="2.5.3"`、`min_supported_version="1.0.0"`、`sha256` 匹配桌面 EXE |
| `SHA256SUMS.txt` | `260` | `b5a430fa2d32fe0aff964ffd53da6934b0c0b04650cec436548ef5182c6fd590` | 收录 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与 `jianqiao-android.apk` |
| `jianqiao-desktop.exe` / `webchat-desktop.exe` | `121521378` | `33a780f40b7fbd89f0925981e688c47fd9b8e0a7497a38945ced34107be37a4f` | 由 GitHub Release 资产 API、`SHA256SUMS.txt` 与 `desktop-version.json` 交叉核验一致 |

### `aapt2` Manifest & `apksigner` 证书指纹一致性复核
- **`aapt2 dump badging` & `xmltree`**：`package: name='cn.aibbm.jianqiao' versionCode='25' versionName='2.5.3'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'`；Provider authority `cn.aibbm.jianqiao.fileprovider`、`.ShareReceiverAlias`（「发送到舰桥」，含 `ACTION_SEND_MULTIPLE`）、`/r/` 与 `/app` 深链及 3 个 Activity 的 `screenOrientation=1`（竖屏）全部完整保留。
- **`apksigner verify --verbose --print-certs`**：v2 / v3 签名校验通过，证书 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`（RSA 2048），SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`、SHA-1 `9fd5c1ce1bbd2464563a7dc807643b3f0e6f4dac`、MD5 `2186b4a2b2c112e874cb3d3f262b8456`，与 `v2.5.0` 提取工信部备案证书对比 **`CER_EXACT_MATCH = True`**。

---

## 三、Redmi K50 真机检查客观记录（非阻塞项）

- 核查 Xiaomi Redmi K50（`WKT4FIBULVQONFOJ`）当前前台仍为 `com.ss.android.ugc.aweme.lite/com.ss.android.ugc.aweme.splash.SplashActivity`，`pm list packages cn.aibbm` 仅存在旧包 `cn.aibbm.webchat`（`versionCode=21`, `versionName=2.4.11`）且 `ChatPushService`（`isForeground=true foregroundId=1001`）正常保活、`CrashBufferLines=0`。
- 按 [Issue #128](https://github.com/AI-BBM/jianqiao/issues/128) 非阻塞原则未打断前台任务，已提前向 PM 报备精确字节数与 SHA-256 放行同步国内 OSS，交由主用设备原地检查更新直装体验离线秒开、连续发消息与失败红点重发/删除。

---

## 四、国内 OSS 与版本通道上线清单

- **Android 正式安装包（`cn.aibbm.jianqiao` / `versionCode=25` / `versionName="2.5.3"`）**：
  - GitHub Release 直链：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.3/jianqiao-android.apk`
  - **精确字节数**：`1205974`
  - **SHA-256**：`aed711064675190ae5edf69ef314db072e0c662cea02a8ceec15a944b38bc6ba`
  - **`min_supported_code`**：`1`
  - **发布说明（`release_notes`）**：`升级微信式乐观发送：发消息秒上屏不卡死发送按钮，发送失败在气泡左侧显示红点感叹号支持点击「重新发送 / 删除」；新增本地 SQLite 持久化缓存与 after_id 增量同步，断网秒开会话与历史记录不空屏、大幅节省流量`
- **Desktop Windows NSIS Installer（`2.5.3`）**：
  - GitHub Release 直链：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.3/jianqiao-desktop.exe`
  - **精确字节数**：`121521378`
  - **SHA-256**：`33a780f40b7fbd89f0925981e688c47fd9b8e0a7497a38945ced34107be37a4f`
