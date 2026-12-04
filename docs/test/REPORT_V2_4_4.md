# 舰桥（jianqiao）Android v2.4.4 微信式会话置顶排序发版与实机验收报告

- **关联需求与发版单**：[Issue #74](https://github.com/AI-BBM/jianqiao/issues/74)（PR [#75](https://github.com/AI-BBM/jianqiao/pull/75)，commit `4525dc5`） / [Issue #77](https://github.com/AI-BBM/jianqiao/issues/77)
- **验收基线**：`origin/main` commit `03a7290`（`03a7290a974e54a22ea47fb8368b72a04489be02`，完整包含 PR #75 Android `v2.4.4`）
- **Release 版本**：[`v2.4.4`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.4)（GitHub Actions Release Run [`47409420142`](https://github.com/AI-BBM/jianqiao/actions/runs/47409420142)，`v2.4.4 / versionCode = 14`）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **实机环境**：Xiaomi Redmi K50（`22011211C` / `WKT4FIBULVQONFOJ` / Android 14），非破坏性原地升级（保留已登录身份 `客服 · 小旭` 与 `v2.4.3` 保活态）
- **验收结论**：**通过（PASS）**——安卓 `41/41` 单元测试与本地/CI Release 构建全绿；GitHub Release `v2.4.4` 全部 6 项官方产物校验与 SHA-256 一致；小米真机无损升级 `v2.4.3 (13) → v2.4.4 (14)` 成功，实机确认彻底移除「全部 / 常用 / 不常用」Tab、长按有序双置顶严格呈现「后置顶在上（`[CAD 制图, AI短视频项目群]`）」、强停冷启持久保留及无损取消恢复、`webchat_service_v2` 与 `PushKeepAliveJobService` 常驻保活延续，全程 **0 Crash / 0 FATAL**。

---

## 一、源码静态审计、单元测试与安全红线复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| PR [#75](https://github.com/AI-BBM/jianqiao/pull/75) Diff 审计 | `RoomListSortHelper.kt`、`RoomListView.java`、`ApiClient.java`、`MainActivity.java`、`UiTheme.java`、`ConfigView.java`、`build.gradle.kts` | **通过** | `versionCode = 14`、`versionName = "2.4.4"`；移除三段分类 Tab；新增 `pinned_rooms_ordered_v2`（`{version:2,order}` + 兼容迁移旧版无序 `Set<String>`）；长按弹窗 `置顶聊天 / 取消置顶`；发消息（文本与附件）实时调用 `applySentMessageToCachedRooms` 上浮普通区会话；`bgPinnedRow`（浅色 `#F3F3F3` / 深色 `#242424`）与「置顶」徽章 |
| Android 安全红线检查 | `android/app/src/main/java/cn/aibbm/webchat/*.{java,kt}` & `android/` 密钥文件 | **通过** | `BAD_FILES=0`、`STRICT_WEBVIEW_HITS=0`、`ALIYUN_OSS_HITS=0`（零 `WebView` 依赖、无签名密钥与阿里云直连代码） |
| Android 全部单元测试 | `.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` | **通过** | `BUILD SUCCESSFUL in 33s`（41 tasks）；8 套 JUnit 测试套件共 **`41/41`** 用例全绿（0 失败 / 0 错误 / 0 跳过）：`RoomListSortHelperTest` (5)、`ChatAutoScrollPolicyTest` (5)、`ChatMentionHelperTest` (7)、`CoreModelsAndContractTest` (4)、`KeepAliveHelperTest` (6)、`LoginOnboardingPolicyTest` (5)、`MarkdownPreviewFormatterTest` (5)、`SystemNoticeHelperTest` (4) |
| 本地签名构建自检 | `.\android\build.ps1 -AllowDebugKeystore` | **通过** | 4/4 步骤全绿（`:app:assembleRelease` 40 tasks `27s`、`zipalign`、`apksigner` v2/v3，`v2.4.4 code 14`） |
| GitHub Actions CI | PR #75 Run `47408391506` / `main` Run `47408691598` | **通过** | 两次 CI Run 均为 `completed / success` |

---

## 二、GitHub Release `v2.4.4` 官方正式签名产物与本地验签清单

- **工作流与状态**：`workflow run release.yml` Run [`47409420142`](https://github.com/AI-BBM/jianqiao/actions/runs/47409420142)（`headSha = 03a7290a974e54a22ea47fb8368b72a04489be02`），耗时 `4m36s`（Job `4m8s`），状态 `completed / success`，Release 已正式发布（`isDraft=false`, `isPrerelease=false`）。

| 产物文件名 | 本地实测字节数 | 本地实测 SHA-256（小写） | `SHA256SUMS.txt` / 清单校验 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | `890582` | `829ac008ee20a37307fa1b202db1d182b33d9bde6a23bbf789a37dbdfdd57058` | 与 `SHA256SUMS.txt` 及 `android-version.json` 一致 |
| `android-version.json` | `795` | `7d79c0ba27361293ea505052acd807f7426b92246538aaeab2d7e6dc02ff2c12` | `version_code=14`、`version_name="2.4.4"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `776` | `f5951561eec1a562555397901470ce46d1f6e4fa881ed1d52bef2961d08a34e0` | `version="2.4.4"`、`min_supported_version="1.0.0"`、`download_url` 与 `sha256` 匹配 EXE |
| `SHA256SUMS.txt` | `260` | `c1ac748fb0d3ef9b8aa9fb7d85cf79de4c6aac364ad2d565fc67532a416c544f` | 收录 3 个二进制产物（`jianqiao-desktop.exe`、`webchat-desktop.exe`、`jianqiao-android.apk`），全量逐字节匹配 |
| `jianqiao-desktop.exe` | `121521278` | `4aca544f3198293beacc414d93b96cbf2c502bba9a41ab70ac7323c8163064a4` | `FileVersion=2.4.4`、`ProductVersion=2.4.4`、`OriginalFilename=jianqiao-desktop.exe` |
| `webchat-desktop.exe` | `121521278` | `4aca544f3198293beacc414d93b96cbf2c502bba9a41ab70ac7323c8163064a4` | 同左（兼容历史别名安装包） |

### Android 官方 APK 证书与清单验证详情
- **`aapt2 dump badging`**：`package: name='cn.aibbm.webchat' versionCode='14' versionName='2.4.4' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`，`sdkVersion:'26'`，`targetSdkVersion:'34'`，`application-label:'舰桥'`。
- **`apksigner verify --verbose --print-certs`**：
  - `Verified using v2 scheme (APK Signature Scheme v2): true`
  - `Verified using v3 scheme (APK Signature Scheme v3): true`
  - `Signer #1 certificate DN: CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`
  - `Signer #1 certificate SHA-256 digest: e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`（RSA 2048-bit 官方正式签名证书，与 `v2.4.3` 完全一致）

---

## 三、USB 真机实测验收记录（Redmi K50 / `WKT4FIBULVQONFOJ`）

> Strict Redline 遵守声明：全程严禁退出登录、严禁 `pm clear`、严禁卸载安装、严禁向任意业务会话发送测试消息；临时置顶两个测试会话验证完毕后已当场全部取消置顶，手机端已干净恢复至 boss 原始列表顺序与登录态。

| 验证项 | 实操步骤与观测证据 | 结果 |
| :--- | :--- | :--- |
| 1. 非破坏性覆盖升级 | 升级前：`versionCode=13 (2.4.3)`，`firstInstallTime=2026-12-04 21:10:07`。执行 `adb -s WKT4FIBULVQONFOJ install -r jianqiao-android.apk` 返回 `Success (INSTALL_EXIT=0)`。升级后：`versionCode=14 (2.4.4)`、`lastUpdateTime=2026-12-05 03:38:45`，`firstInstallTime` 不变，`客服 · 小旭`（官方管理员）免重登直进列表 | **通过** |
| 2. 彻底移除「常用/不常用」与红点汇总 | 抓取列表首页 `v244_home.xml`（133 节点）与视觉截图 `v244_home.png`：顶部居中显示「舰桥」、右侧「放大镜 + `⊕`」图标；全树核验 `HAS_QUANBU=False`、`HAS_CHANGYONG=False`、`HAS_BUCHANGYONG=False`；底栏「消息」红点角标显示 `12`（等于顶部「agent-teams 企微群」`5` +「舰桥」`7` 全部未归档未读之和） | **通过** |
| 3. 置顶会话 A 与视觉标识 | 长按非顶部会话 `A`（`AI短视频项目群`）弹出原生对话框（标题 `AI短视频项目群`、操作 `置顶聊天`、`取消`）；点击 `置顶聊天` 后立即升至第 0 行，行背景呈柔和浅灰置顶底色，时间戳旁显示绿色「置顶」徽章（`[AI短视频项目群]`） | **通过** |
| 4. 置顶会话 B 与「后置顶在上」顺序 | 接着长按第 3 行的 `B`（`CAD 制图`）并点击 `置顶聊天`：实测 UI XML 与截图确认第 0 行为 **`CAD 制图`**（`置顶`）、第 1 行为 **`AI短视频项目群`**（`置顶`）、第 2~3 行恢复普通底色展示 **`agent-teams 企微群`** 与 **`舰桥`**，严格满足「后置顶排在早置顶上面（`[B, A]`）」 | **通过** |
| 5. 强停冷启持久化验证 | 执行 `adb shell am force-stop cn.aibbm.webchat` 并冷启动 `MainActivity` 等待 4 秒，UI 层级与截图确认 `[CAD 制图, AI短视频项目群]` 顺位 100% 持久保留在列表最顶两行 | **通过** |
| 6. 无损取消置顶与列表复原 | 依次长按 `CAD 制图` 与 `AI短视频项目群` 弹出「取消置顶」并确认取消，复测 `PINNED_BADGE_AFTER_RESTORE=0`，会话列表无损恢复原始时间序（`agent-teams 企微群`、`舰桥`、`AI短视频项目群`、`CAD 制图`……） | **通过** |
| 7. 普通区新消息上浮核验 | 红线限制未向现网房间发消息；已通过 `RoomListSortHelperTest` 5 项单测（含普通区较旧房间收到新消息上浮至置顶区下方第一位、取消与重排 B 呈 `[B,C,A]`、搜索保留两区排序）与 `MainActivity.applySentMessageToCachedRooms` / `RoomListSortHelper.applyMessageUpdate` 代码路径复核 | **通过** |
| 8. 搜索/配置页/聊天页与 `v2.4.3` 保活回归 | 点击顶栏搜索图标验证行内搜索框及「取消」收起；切换底部「配置」页确认 `客服 · 小旭`、`当前版本 2.4.4 (v2.4.4)`、`系统通知权限: 已开启`、`后台保活与电池优化: 建议设置`、`实时消息通道: 实时在线`；进「舰桥」聊天页验证 Markdown 渲染后按返回键回到列表。`dumpsys` 核实 `ChatPushService` 前台常驻（`isForeground=true foregroundId=1001 channel=webchat_service_v2 mImportance=2`）与 `PushKeepAliveJobService`（`#u0a181/2043` 15 分钟周期）；`logcat -b crash` 核查 **`CrashBufferLines=0 FatalHits=0`** | **通过** |

---

## 四、现网配置刷新同步清单

本次官方 Release [`v2.4.4`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.4) 产物与版本文件已完成全量核验，可交付 `jianqiao-gemini-3`（PM）用于更新国内 OSS 与服务端 `/api/client/version` 接口：

- **Android APK (`versionCode=14`, `versionName="2.4.4"`)**：
  - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.4/jianqiao-android.apk`
  - 精确字节数：`890582`
  - SHA-256：`829ac008ee20a37307fa1b202db1d182b33d9bde6a23bbf789a37dbdfdd57058`
- **Desktop EXE (Windows NSIS Installer `2.4.4`)**：
  - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.4/jianqiao-desktop.exe`
  - 精确字节数：`121521278`
  - SHA-256：`4aca544f3198293beacc414d93b96cbf2c502bba9a41ab70ac7323c8163064a4`
