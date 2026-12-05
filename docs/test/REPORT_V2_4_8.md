# 舰桥（jianqiao）Android v2.4.8 应用内原生视频播放器发版与实机验收报告

- **关联需求与发版单**：[Issue #99](https://github.com/AI-BBM/jianqiao/issues/99)（[PR #100](https://github.com/AI-BBM/jianqiao/pull/100)，commit `57d9f0a`） / [Issue #101](https://github.com/AI-BBM/jianqiao/issues/101)
- **验收基线**：`origin/main` commit `57d9f0a`（`57d9f0a953a30c82c0551b96a441b22a12f65827`）
- **Release 版本**：[`v2.4.8`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.8)（GitHub Actions Release Run [`47544332867`](https://github.com/AI-BBM/jianqiao/actions/runs/47544332867)，`v2.4.8 / versionCode = 18`）
- **验收执行**：项目测试团队（QA）
- **实机环境**：Xiaomi Redmi K50（`22011211C` / `WKT4FIBULVQONFOJ` / Android 14 / 系统自动旋转开启 `accelerometer_rotation=1`），非破坏性原地覆盖升级（保留已登录身份 `客服 · 小旭`、未读红点与后台保活态）
- **验收结论**：**通过（PASS）**——安卓 **`58/58`** 单元测试（11 套 JUnit 套件）与本地/CI 构建全绿；GitHub Release `v2.4.8` 官方 Android APK（`923350` 字节）及版本清单 SHA-256 与官方正式签名证书（v2+v3）验签一致；小米真机无损升级 `v2.4.7 (17) → v2.4.8 (18)` 成功，在严守不退出登录、不 `pm clear`、不发消息、不点开带未读红点业务房间红线的前提下，于 0 未读「AI短视频项目群」真实点击 `single_tuduo_cad_v142_short.mp4`（`9.7 MB` / `01:33` / `1080×1440` 3:4），实证不再提示「暂不支持应用内预览此文件格式」，原生 `TextureView + MediaPlayer` 按 3:4 原比例居中清晰硬解播放（竖屏 `1080×1440`、横屏 `698×931`），播放期屏幕常亮、`00:01 → 00:04` 实时跳动、暂停/重播、`SeekBar` 拖跳 `00:48 / 01:33`、静音/取消静音、`Home` 切后台回前台保位 `00:50 / 01:33`、「横屏」切至 `2400×1080`（`ROTATION_90` / `SCREEN_ORIENTATION_SENSOR_LANDSCAPE`）再切回「竖屏」或从横屏直接点击「← 返回」自动锁回 `MainActivity` 竖屏（`1080×2400` / `ROTATION_0` / `SCREEN_ORIENTATION_PORTRAIT`）全部流畅通过；普通图片预览（`cover_3_4_tuduo_v142.png` + `3×` 放大）与后台常驻保活服务延续零回归，全程 **0 Crash / 0 FATAL**。

---

## 一、源码静态审计、单元测试与安全红线复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| PR [#100](https://github.com/AI-BBM/jianqiao/pull/100) Diff 审计 | `build.gradle.kts`、`AppState.java`、`ConfigView.java`、`DocFormat.java`、`DocumentViewerActivity.java`、`VideoPlaybackHelper.kt`、`VideoPlaybackHelperTest.kt` | **通过** | `versionCode = 18`、`versionName = "2.4.8"`；`DocFormat` 新增 `KIND_VIDEO = 5`（识别 `mp4/m4v/mov/webm/mkv/3gp/3gpp/ts/avi` 与 `video/*`），`AppState.resolveMimeType` 补齐对应视频 MIME；`DocumentViewerActivity` 使用 `TextureView + MediaPlayer + AudioFocusRequest` 原生硬件解码渲染（零 `WebView`），支持居中比例拟合、`3.5s` 播控条自动隐匿/轻触呼出、暂停/继续/重播、`SeekBar` 拖动、静音/取消静音、一键横竖屏切换、`onPause` 保位暂停及解码异常降级引导「用其他应用打开」 |
| Android 安全红线检查 | `android/app/src/main/java/cn/aibbm/webchat/*.{java,kt}` & `android/` 密钥文件 | **通过** | `BAD_FILES=0`、`STRICT_WEBVIEW_HITS=0`、`ALIYUN_OSS_HITS=0`（零签名密钥入仓、零 `WebView` 依赖、零阿里云直连代码） |
| Android 全部单元测试 | `.\gradlew.bat testDebugUnitTest --no-daemon` | **通过** | 11 套 JUnit 测试套件共 **`58/58`** 用例全绿（0 失败 / 0 错误 / 0 跳过）：`VideoPlaybackHelperTest` (6，覆盖时长格式化、进度钳制、原比例居中适配尺寸、SeekBar 双向换算、异常码降级提示与全视频格式识别)、`ChatAutoScrollPolicyTest` (5)、`ChatMentionHelperTest` (7)、`CoreModelsAndContractTest` (4)、`ImageZoomDecodeHelperTest` (4)、`KeepAliveHelperTest` (6)、`LoginOnboardingPolicyTest` (5)、`MarkdownPreviewFormatterTest` (5)、`MarkdownTableParserTest` (6)、`RoomListSortHelperTest` (6)、`SystemNoticeHelperTest` (4) |
| 本地签名构建自检 | `.\android\build.ps1 -AllowDebugKeystore` | **通过** | 4/4 步骤全绿（`:app:assembleRelease`、`zipalign`、`apksigner` v2/v3，`v2.4.8 code 18`） |
| GitHub Actions CI | `main@57d9f0a` CI Run [`47543937217`](https://github.com/AI-BBM/jianqiao/actions/runs/47543937217) | **通过** | 耗时 `1m24s`，三端（Web / Windows / Android）均为 `completed / success` |

---

## 二、GitHub Release `v2.4.8` 官方正式签名产物与本地验签清单

- **工作流与状态**：`workflow run release.yml` Run [`47544332867`](https://github.com/AI-BBM/jianqiao/actions/runs/47544332867)（`headSha = 57d9f0a953a30c82c0551b96a441b22a12f65827`），耗时 `4m1s`，状态 `completed / success`，Release 已正式发布（`isDraft=false`, `isPrerelease=false`, `publishedAt=2026-12-05T16:54:21Z`）。

| 产物文件名 | 实测字节数 | SHA-256（小写） | 校验方式与详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | `923350` | `7bce661d293943dfe8df21f681bbd11d3d5cf7e27844585712298a659204be8c` | 本地落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 及 GitHub Release 元数据完全一致 |
| `android-version.json` | `616` | `6a247cc346f26b52aed072be4580d69b7507f8d52c35852305c8186fc007fc4e` | 本地实测：`version_code=18`、`version_name="2.4.8"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `597` | `99766a5a568c03cc6aa7cb8229ab796b773d730647779118ec8350decc584168` | 本地实测：`version="2.4.8"`、`min_supported_version="1.0.0"`、`sha256` 为 `76d6481b977b7ac38182c156594b7804c97bf85ec0482ec7d56e12736bf84227` |
| `SHA256SUMS.txt` | `260` | `76b8454041b51fff5dc20b49b5eca1324f5f933149be1a610c270c708c1fbe08` | 本地实测收录 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与 `jianqiao-android.apk` |
| `jianqiao-desktop.exe` / `webchat-desktop.exe` | `121521371` | `76d6481b977b7ac38182c156594b7804c97bf85ec0482ec7d56e12736bf84227` | 由 GitHub Release 资产 API、`SHA256SUMS.txt` 与 `desktop-version.json` 交叉核验一致（本单聚焦 Android `v2.4.8`，121MB Windows 安装包未在本地完整拉取） |

### Android 官方 APK 证书与清单验证详情
- **`aapt2 dump badging`**：`package: name='cn.aibbm.webchat' versionCode='18' versionName='2.4.8' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`，`sdkVersion:'26'`，`targetSdkVersion:'34'`。
- **`apksigner verify --verbose --print-certs`**：
  - `Verified using v2 scheme (APK Signature Scheme v2): true`
  - `Verified using v3 scheme (APK Signature Scheme v3): true`
  - `Signer #1 certificate DN: CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`
  - `Signer #1 certificate SHA-256 digest: e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`（RSA 2048-bit 官方正式签名证书，与历史正式版完全一致）

---

## 三、USB 真机实测验收记录（Redmi K50 / `WKT4FIBULVQONFOJ`）

> Strict Redline 遵守声明：全程未退出登录、未执行 `pm clear`、未卸载重装、未向任何会话发送消息、未修改置顶；进入任意房间前均先由 UI XML 核验头像区域无未读红点，实测期间带未读红点房间（`期货量化实战`、`山人炒货`）全程严格避开未点开，完整保留全部未读红点与既有会话状态。

| 验证项 | 实操步骤与观测证据 | 结果 |
| :--- | :--- | :--- |
| 1. 无损升级、竖屏锁定与保活回归 | 执行 `adb -s WKT4FIBULVQONFOJ install -r jianqiao-android.apk` 返回 `Success (INSTALL_EXIT=0)`。升级后 `versionCode=18 (2.4.8)`、`lastUpdateTime=2026-12-06 00:56:28`，`firstInstallTime=2026-12-04 21:10:07` 不变；免重登保留 `客服 · 小旭`（`官方管理员`）；「配置」页实测显示 `当前版本 2.4.8` / `v2.4.8`、`系统通知权限: 已开启`、`实时消息通道: 实时在线`；`ChatPushService`（`webchat_service_v2` / `isForeground=true` / `foregroundId=1001`）与 `PushKeepAliveJobService`（`#u0a181/2043` / `15m` 周期）常驻延续；在系统自动旋转开启（`accelerometer_rotation=1`）下，`dumpsys activity activities` 与 `dumpsys window displays` 实证 `MainActivity` 严格锁定 `SCREEN_ORIENTATION_PORTRAIT`（`1080×2400`、`mRotation=ROTATION_0`） | **通过** |
| 2. 应用内 MP4 原生硬解与比例居中渲染 | 在 0 未读房间「AI短视频项目群」点击 `single_tuduo_cad_v142_short.mp4`（`9.7 MB · 点击预览`）进入 `DocumentViewerActivity`：不再出现「暂不支持应用内预览此文件格式」，顶栏保留 `← 返回`（`[26,106][180,195]`）、文件名与 `其他应用打开`（`[816,106][1054,195]`）；`dumpsys activity` 与截屏实证 `ProgressBar` 隐藏（`GONE`），`TextureView` 在黑色舞台中尺寸为 **`0,345-1080,1785`（`1080×1440`，严格保持 3:4 原视频宽高比无拉伸）**，播放期间 `mHoldScreenWindow` 保持屏幕常亮 | **通过** |
| 3. 播控交互（进度推进 / 暂停 / 拖动 / 静音 / 后台保位） | 实测首轮完整播至 `01:33 / 01:33`（底部主按钮自动切换为 `重播`）；点击 `重播` 后截屏与 UI 实证时间从 `00:01 / 01:33` 实时推进至 `00:04 / 01:33`、`3.5s` 无操作自动隐匿控制条且轻触舞台重新呼出；点击 `暂停` 按钮切换为 `播放` 且进度停留在 `00:04 / 01:33`；点击 `SeekBar` 中段后立即跳转并渲染 `00:48 / 01:33` 对应帧画面；点击 `静音` 切换为 `取消静音` 再复原无异常；继续播放后按 `KEYCODE_HOME` 切回桌面并由近期任务返回前台，实证 `DocumentViewerActivity` 自动暂停并精准保位于 `00:50 / 01:33`（未归零） | **通过** |
| 4. 一键横屏 / 竖屏切换与退出锁回竖屏 | 点击播控条 `横屏` 后，`dumpsys window displays` 实测屏幕自动切换为 **`cur=2400x1080`、`app=2322x1038`、`mRotation=ROTATION_90`**，`requestedOrientation=SCREEN_ORIENTATION_SENSOR_LANDSCAPE`；`TextureView` 自动按 3:4 适配为 **`851,0-1549,931`（`698×931`，比例 `0.7497` 严丝合缝居中黑边不拉伸）**，顶栏与底栏避让挖孔/导航栏安全区（`← 返回` `[104,28][258,117]`、`其他应用打开` `[2136,28][2374,117]`），播控按钮切换为 `竖屏`；点击 `竖屏` 立即恢复 `1080×2400` / `ROTATION_0`；再次切入横屏并直接点击顶栏 `← 返回` 退出 `DocumentViewerActivity`，实测 `MainActivity` 立即恢复 **`1080×2400`、`ROTATION_0`、`SCREEN_ORIENTATION_PORTRAIT`** | **通过** |
| 5. 普通看图回归、异常下载兜底与零崩溃 | 在 0 未读「AI短视频项目群」点击 `cover_3_4_tuduo_v142.png`（`304.4 KB · 已下载`）进入 `DocumentViewerActivity`，实测保持竖屏（`1080×2400`、`ROTATION_0`、`SCREEN_ORIENTATION_PORTRAIT`）、原顶栏完整保留、双击 `3×` 高清放大文字与图元锐利；另前置实测 `single_tuduo_cad_mcp_tianzheng_v14.mp4`（`25.3 MB`）遇到服务端断流时展示清晰错误页 `下载失败：Software caused connection abort` 零崩溃；返回首页实时未读红点与登录态完整保留，全程 `logcat -b crash` 确认 **`CrashBufferLines=0 FatalHits=0`** | **通过** |

---

## 四、现网配置刷新同步清单

本次官方 Release [`v2.4.8`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.8) Android 产物与版本文件已完成全量核验，可交付项目产品经理（PM）用于同步国内 OSS 版本化直链（`jianqiao-android-v2.4.8.apk`）与服务端 `/api/client/version?platform=android` 接口：

- **Android APK (`versionCode=18`, `versionName="2.4.8"`)**：
  - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.8/jianqiao-android.apk`
  - 精确字节数：`923350`
  - SHA-256：`7bce661d293943dfe8df21f681bbd11d3d5cf7e27844585712298a659204be8c`
- **Desktop EXE (Windows NSIS Installer `2.4.8`)**：
  - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.8/jianqiao-desktop.exe`
  - Release 资产字节数：`121521371`
  - SHA-256：`76d6481b977b7ac38182c156594b7804c97bf85ec0482ec7d56e12736bf84227`
