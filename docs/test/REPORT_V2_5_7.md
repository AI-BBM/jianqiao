# 舰桥（jianqiao）Android v2.5.7 正式版（拆分「相册」与「拍摄」独立入口及相册多选发送）发版与验收报告

- **关联需求与发版单**：[Issue #150](https://github.com/AI-BBM/jianqiao/issues/150)（[PR #151](https://github.com/AI-BBM/jianqiao/pull/151)，commit `33fe631`）/ **本单**：[Issue #152](https://github.com/AI-BBM/jianqiao/issues/152)
- **验收基线**：`origin/main` commit `33fe6316f2412d626030486d7c45ec5f77f758a9`
- **Release 版本**：[`v2.5.7`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.7)（GitHub Actions Release Run [`47815006959`](https://github.com/AI-BBM/jianqiao/actions/runs/47815006959)，Android `v2.5.7 / versionCode = 28`，`applicationId = "cn.aibbm.jianqiao"`；Windows 桌面端生产 OSS 维持 `v2.5.5` 不动）
- **验收执行**：项目测试团队（QA）
- **验收结论**：**通过（PASS，已第一时间回报 PM 放行同步国内 Android OSS；附 Redmi K50 非阻塞记录）**——在 `origin/main@33fe631` 隔离 worktree 复核旧包名 `cn.aibbm.webchat` 零残留、零密钥与零 Aliyun/OSS 硬编码、零 `WebView` 代码引用（仅 `DocumentViewerActivity.java` 3 处注释提及）；审计确认 `ChatView.java`、`ChatComposerState.java`、`UiIcons.java` 将底部「＋」面板拆分为微信同款 4 格独立入口（**「相册」「拍摄」「视频」「文件」**），`MainActivity.java` 与 `MediaPickerHelper.kt` 实现 Android 13+ 系统 Photo Picker 多选（最多 9 张）与低版本 `ACTION_GET_CONTENT + EXTRA_ALLOW_MULTIPLE` 兼容降级、保序去重截断提示、先暂存 outbox 再按序乐观上屏串行发送及失败独立重试/删除；`AttachmentContentProvider.java` 扩展 `/camera/<safeFileName>` 安全可写路由并严格拦截路径穿越（既有下载分享只读路由零回归），配合 `EXTRA_OUTPUT` + `ClipData.newRawUri`、`onSaveInstanceState` 恢复、原生 `ExifInterface` 竖拍方向矫正与 24h 临时文件清理；Android 全部 23 套 JUnit 测试 **`125/125` 全绿**（含新增 `MediaPickerHelperTest` 9/9）；GitHub Actions 三端 CI（Run [`47814250052`](https://github.com/AI-BBM/jianqiao/actions/runs/47814250052)）全绿。官方 Release `v2.5.7` 已正式发布，`jianqiao-android.apk`（**`1238742` bytes**，SHA-256 `4dfb6887eb4137ae85ba2c5aa67927fc791d601ef5f7af894c1aadc3715d0c13`）经 `aapt2` 与 `apksigner` 验签通过，证书 MD5 `2186b4a2b2c112e874cb3d3f262b8456` 与 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d` 和工信部备案证书一致。

---

## 一、静态代码审计、单测结果、安全红线与三端 CI

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 旧包名与安全/依赖红线 | `git grep "cn.aibbm.webchat" -- android/`、密钥/OSS/`WebView` 扫描、`android/app/build.gradle.kts` | **通过** | `OLD_PKG_EXIT=1`（0 残留）、`BAD_FILES=0`、`OSS_GREP_EXIT=1`（无 Aliyun/OSS 硬编码）、代码零 `WebView` 引用（仅 `DocumentViewerActivity.java` 3 处注释）；依赖清单维持 `markwon` 4.6.2、`zxing:core:3.5.3`、`junit:4.13.2`、`org.json:20240303` |
| 入口拆分、多选与相机安全审计 | `ChatView.java`、`ChatComposerState.java`、`UiIcons.java`、`MainActivity.java`、`MediaPickerHelper.kt`、`AttachmentContentProvider.java`、`AndroidManifest.xml`、`ConfigView.java` | **通过** | 「＋」面板 4 格等宽拆分为「相册」「拍摄」「视频」「文件」（`PICK_IMAGE=1`/`PICK_CAMERA=4`/`PICK_VIDEO=2`/`PICK_FILE=3`、`MAX_MULTI_PICK_COUNT=9`、`UiIcons.ICON_CAMERA`）；Android 13+ 优先 `MediaStore.ACTION_PICK_IMAGES`、低版本降级 `ACTION_GET_CONTENT + EXTRA_ALLOW_MULTIPLE`；`extractUrisFromResultIntent` 保序去重截断提示，先拷贝暂存本地 outbox 再全部乐观上屏并串行 `dispatchAttachmentSend`，不可读 URI 跳过提示；`AttachmentContentProvider` `/camera/<safeFileName>` 指向 `cacheDir/camera_captures/` 并严格防御 `..`/`/`/`\`/`\0`（原 `/<safeFileName>` 下载路由保持只读），`EXTRA_OUTPUT` + `ClipData.newRawUri` + `<queries>` `IMAGE_CAPTURE`、`onSaveInstanceState` 恢复、`stageCameraCaptureWithExifFix` 竖拍转正与取消/24h 清理完备 |
| Android 全量单元测试 | `.\gradlew.bat testDebugUnitTest --no-daemon` | **通过** | `BUILD SUCCESSFUL in 1m`（`GRADLE_EXIT=0`），**23 套测试共 `125/125` 全部通过（0 失败 / 0 错误 / 0 跳过）**：新增 `MediaPickerHelperTest` 9/9，更新 `CoreModelsAndContractTest` 4/4 与 `PackageIdentityContractTest` 3/3（`versionCode=28` / `versionName="2.5.7"`），既有 `AttachmentShareHelperTest` 7、`ChatAutoScrollPolicyTest` 5、`ChatBubbleLayoutHelperTest` 3、`ChatMentionHelperTest` 7、`ChatSendStateHelperTest` 11、`ImageZoomDecodeHelperTest` 4、`IncomingShareHelperTest` 4、`KeepAliveHelperTest` 6、`LocalSyncPolicyTest` 6、`LoginOnboardingPolicyTest` 5、`MarkdownPreviewFormatterTest` 5、`MarkdownTableParserTest` 6、`NotificationSyncHelperTest` 4、`QrCameraLayoutHelperTest` 4、`QrDecoderTest` 4、`RoomListSortHelperTest` 6、`RoomMembersHelperTest` 7、`SystemNoticeHelperTest` 4、`VideoPlaybackHelperTest` 6、`XlsxParserTest` 5 |
| GitHub Actions 三端 CI | `main@33fe631` Run [`47814250052`](https://github.com/AI-BBM/jianqiao/actions/runs/47814250052) | **通过** | `Web Frontend`（13s）、`Android Client`（1m19s）、`Windows Desktop`（1m29s）全部 `completed / success` |

---

## 二、GitHub Release `v2.5.7` 官方产物清单与 `aapt2` / `apksigner` 验签

- **工作流与状态**：`workflow run release.yml` Run [`47815006959`](https://github.com/AI-BBM/jianqiao/actions/runs/47815006959)（job `146614822324`，耗时 `4m36s`，发布于 `2026-12-07T12:01:03Z`，`isDraft=false`, `isPrerelease=false`）。
- **Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.7

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | **`1238742`** | `4dfb6887eb4137ae85ba2c5aa67927fc791d601ef5f7af894c1aadc3715d0c13` | 本地落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 一致 |
| `android-version.json` | `498` | `45936576587aee3e2ed26554e134c4bddc9ec66f4306af31644586e04e593aca` | UTF-8 正常：`version_code=28`、`version_name="2.5.7"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `479` | `9e885dc11b4b9ea4d058ef1f348bdcfdf15cd9787912fdf7507466290c3b1239` | `version="2.5.7"`、`min_supported_version="1.0.0"`、`sha256` 匹配 Release 附带桌面端 EXE |
| `SHA256SUMS.txt` | `260` | `9ae679eca5d03e6bb0115882bb209e083fb8a93d4240ad50ee940338e8128c13` | 收录 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与 `jianqiao-android.apk` |
| `jianqiao-desktop.exe` / `webchat-desktop.exe` | `121534985` | `626787c45dd7b89128c21d75bf4524e2bf83838a6b08b165a1ce7f3e9ea26e10` | Release 同步构建产物；按 [Issue #152](https://github.com/AI-BBM/jianqiao/issues/152) 规定，Windows 桌面端生产 OSS 通道维持 `v2.5.5` 不动 |

### `aapt2` Manifest & `apksigner` 证书指纹一致性复核
- **`aapt2 dump badging` & `xmltree`**：`package: name='cn.aibbm.jianqiao' versionCode='28' versionName='2.5.7' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'`、`launchable-activity: name='cn.aibbm.jianqiao.MainActivity'`；完整声明 `android.permission.CAMERA` 与 `<queries><intent><action android:name="android.media.action.IMAGE_CAPTURE"/></intent></queries>`；`MainActivity`/`DocumentViewerActivity`/`QrScanActivity` 均保持 `screenOrientation=1`（竖屏）、`.ShareReceiverAlias`（「发送到舰桥」）、`/r/` & `/app` 深链、`cn.aibbm.jianqiao.fileprovider`、`ChatPushService`、`PushKeepAliveJobService` 与 `BootReceiver` 全部完整保留。
- **`apksigner verify`**：`Verifies`（`APKSIGNER_EXIT=0`），v2=`true`、v3=`true`，证书 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`（RSA 2048），SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`、SHA-1 `9fd5c1ce1bbd2464563a7dc807643b3f0e6f4dac`、MD5 `2186b4a2b2c112e874cb3d3f262b8456`，与工信部备案提取证书完全一致。

---

## 三、Redmi K50 真机检查客观记录（非阻塞项）

- 核查 Xiaomi Redmi K50（`WKT4FIBULVQONFOJ` / model `22011211C`）当前前台焦点为 `com.ss.android.ugc.aweme.lite/com.ss.android.ugc.aweme.detail.ultra.ui.UltraDetailActivity`（用户正在使用前台应用），设备仅安装旧包 `cn.aibbm.webchat`（`versionCode=21` / `versionName=2.4.11`），`ChatPushService`（`isForeground=true foregroundId=1001`, 渠道 `webchat_service_v2`）保活正常、`logcat -b crash -d -t 20` 输出为空（0 崩溃记录）。
- 按 [Issue #152](https://github.com/AI-BBM/jianqiao/issues/152) 非阻塞原则未打断前台使用，已于验签通过后第一时间向 PM 回报精确字节数与 SHA-256 放行同步国内 Android OSS，由老板主力机原地检查更新直装体验。

---

## 四、国内 OSS 上线与维持策略清单

- **Android 正式安装包（`cn.aibbm.jianqiao` / `versionCode=28` / `versionName="2.5.7"`，放行同步国内 Android OSS 与 `chat.aibbm.cn/download/android`）**：
  - GitHub Release 直链：`https://github.com/AI-BBM/jianqiao/releases/download/v2.5.7/jianqiao-android.apk`
  - **精确字节数**：`1238742`
  - **SHA-256**：`4dfb6887eb4137ae85ba2c5aa67927fc791d601ef5f7af894c1aadc3715d0c13`
  - **`min_supported_code`**：`1`
  - **发布说明（`release_notes`）**：`安卓端聊天「＋」面板拆分「相册」与「拍摄」两个独立入口，并新增相册多选（最多 9 张）按序批量发送及独立相机高清原图拍摄（含竖拍方向自动矫正）`
- **Desktop Windows NSIS Installer（维持 `v2.5.5` 不动）**：
  - 按 [Issue #152](https://github.com/AI-BBM/jianqiao/issues/152) 要求，国内 Desktop OSS 与桌面客户端版本通道保持 `v2.5.5`（`121535219` bytes / SHA-256 `b20ab26d19bdfb70c1a2854b54733fa9e0bcc5ce2c0e2a5231cb6bcdca425e58`）不变。
