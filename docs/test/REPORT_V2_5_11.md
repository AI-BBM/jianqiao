# 舰桥（jianqiao）Android v2.5.11 热修复正式版（相册选图发图修复）发版与验收报告

- **关联需求与发版单**：[Issue #169](https://github.com/AI-BBM/jianqiao/issues/169)（[PR #171](https://github.com/AI-BBM/jianqiao/pull/171)，commit `1d284c524fb911fe1e51c0439dc3b897c7d29551`）/ **本单**：[Issue #172](https://github.com/AI-BBM/jianqiao/issues/172)
- **统一验收基线**：`origin/main` commit `1d284c524fb911fe1e51c0439dc3b897c7d29551`
- **Release 版本**：[`v2.5.11`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.11)（GitHub Actions Release Run [`47995278976`](https://github.com/AI-BBM/jianqiao/actions/runs/47995278976)，Android 升级至 `v2.5.11 / versionCode = 31`；Windows 桌面端维持现网 `v2.5.10` 不动，网页端不动）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **验收结论**：**通过（PASS，已第一时间回报 PM 放行红中同步上线国内 Android OSS 与更新通道；Windows 维持 `v2.5.10`、网页端不动；附 ADB 设备未挂载非阻塞记录）**——在 `origin/main@1d284c524fb911fe1e51c0439dc3b897c7d29551` 隔离 worktree 完成源码审计与安全扫描：`MainActivity.REQ_PICK_IMAGE_MULTI` 已从碰撞值 `1003` 调整为唯一值 **`1006`**，彻底消除被 `AppUpdater.REQ_UNKNOWN_APP_SOURCES (1003)` 在 `onActivityResult` 优先分支截胡吞掉相册回调的根因，并补齐空选图轻量 Toast 提示（`未获取到所选图片，请重试`）与反射守卫请求码唯一性契约单测；旧包名 `cn.aibbm.webchat` 零残留、零私钥/OSS 硬编码；本地 Gradle **`24` 套件 `136/136`** 全绿，`main@1d284c5` 三端 CI（Run [`47994862159`](https://github.com/AI-BBM/jianqiao/actions/runs/47994862159)）全绿；官方 Release `v2.5.11` 产物 `jianqiao-android.apk`（**`1648398` bytes**）与 `SHA256SUMS.txt`、`android-version.json` 100% 一致，通过 `aapt2` 与 `apksigner` v2/v3 工信部备案指纹验签。

---

## 一、源码审计、安全红线、Gradle 单测与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 请求码唯一性与 `onActivityResult` 路由审计 | `MainActivity.java`、`AppUpdater.java`、`QrScanActivity.java`、`ConfigView.java`、`build.gradle.kts` | **通过** | `MainActivity` 请求码分别为 `REQ_PICK_FILE=1001`、`REQ_NOTIF_PERMISSION=1002`、`REQ_CAMERA_CAPTURE=1004`、`REQ_CAMERA_PERMISSION=1005`、`REQ_PICK_IMAGE_MULTI=1006`，`AppUpdater.REQ_UNKNOWN_APP_SOURCES=1003`，`QrScanActivity` 为 `2001`/`2002`，全工程两两互不相等；`onActivityResult` 先判 `1003` 后直达 `1006` 走 `MediaPickerHelper.extractUrisFromResultIntent` 并对空结果 Toast 提示；`versionCode=31`、`versionName="2.5.11"`（`ConfigView.java` 兜底同步更新为 `"2.5.11"`） |
| 安全与保密红线扫描 | `git grep -n "cn\.aibbm\.webchat" -- android/` + `git grep -niE ... -- android/` | **通过** | `OLD_PKG_EXIT=1`（`cn.aibbm.webchat` 零残留）；`SEC_GREP_EXIT=1`（零阿里云短信密钥/OSS 硬编码、零内部协作/模型词泄漏） |
| Android Gradle 全量单测 | `cd android && .\gradlew.bat testDebugUnitTest --no-daemon` | **通过** | `BUILD SUCCESSFUL in 38s`（`GRADLE_EXIT=0`），**`24` 套件 `136/136`** 全绿（`FAIL=0 / ERR=0 / SKIP=0`，含 `MediaPickerHelperTest.activityRequestCodes_mainActivityAndAppUpdaterHaveZeroCollisions` 反射守卫及 `PackageIdentityContractTest` `31` / `2.5.11` 校验） |
| GitHub Actions 三端 CI | `main@1d284c5` CI Run [`47994862159`](https://github.com/AI-BBM/jianqiao/actions/runs/47994862159) | **通过** | `Web Frontend`（20s）、`Android Client`（1m40s）、`Windows Desktop`（1m8s）全部 `completed / success` |

---

## 二、官方 Release `v2.5.11` Android 产物清单、`aapt2` 与 `apksigner` 验签

- **工作流与状态**：`workflow run release.yml` Run [`47995278976`](https://github.com/AI-BBM/jianqiao/actions/runs/47995278976)（job `147237020288`，耗时 `4m17s`，发布于 `2026-12-08T05:38:25Z`，`isDraft=false`, `isPrerelease=false`）。
- **Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.11

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | **`1648398`** | `6c0b7c5e22c0fbe00e8101f5256cab87ddbd06520cd0d84912daad2102d7306b` | 本地完整落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 100% 一致 |
| `android-version.json` | `434` | `b30940aeb705ba197149ab211b5fa86331739dd5e9cfbd5e9fe44e3deac8b1a0` | `version_code=31`、`version_name="2.5.11"`、`min_supported_code=1`、`download_url` 指向 `v2.5.11` |
| `SHA256SUMS.txt` | `260` | `6882a8e213a4a64a4fb413e201513a591f24dc6ff9f4f62909be1b8861040cc3` | 收录发布二进制精确摘要 |

### `aapt2` 清单与 `apksigner` 工信部备案证书指纹核验
- **`aapt2 dump badging` & `xmltree`**：
  - `package: name='cn.aibbm.jianqiao' versionCode='31' versionName='2.5.11' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`
  - `sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'`、`application-icon:'res/BW.xml'`（自适应写实飞船 Logo）
  - `screenOrientation=1`、`.ShareReceiverAlias`（「发送到舰桥」）、`cn.aibbm.jianqiao.fileprovider`、`CAMERA` 权限、`<queries>` `android.media.action.IMAGE_CAPTURE`、`ChatPushService`、`PushKeepAliveJobService` 与 `BootReceiver` 全部完整保留。
- **`apksigner verify --verbose --print-certs`**：
  - `Verifies`（`APKSIGNER_EXIT=0`），`v2=true`、`v3=true`
  - 证书 DN：`CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`（RSA 2048）
  - **SHA-256**：`e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`
  - **SHA-1**：`9fd5c1ce1bbd2464563a7dc807643b3f0e6f4dac`
  - **MD5**：`2186b4a2b2c112e874cb3d3f262b8456`（与工信部备案提取值 100% 一致）

---

## 三、测试真机状态核查（非阻塞项）

- 执行 `adb devices -l` 检查宿主机连接设备，输出 `List of devices attached` 为空（当前无实体 Android 测试机在线挂载）。按 [Issue #172](https://github.com/AI-BBM/jianqiao/issues/172) 非阻塞核查规范如实记录。

---

## 四、Android OSS 放行上线汇总（Windows / Web 维持不变）

- **Android OSS 与更新通道**：升级至 `jianqiao-android.apk`（`1648398` bytes / SHA-256 `6c0b7c5e22c0fbe00e8101f5256cab87ddbd06520cd0d84912daad2102d7306b`，`version_code=31` / `version_name="2.5.11"` / `min_supported_code=1`）。
- **Android `release_notes`**：`紧急修复安卓端点击「相册」选择图片后无法发送的问题，恢复单张及多选（最多 9 张）批量发图正常使用`
- **跨端红线维持**：本次**仅升级 Android 通道**；Windows 桌面端维持现网 `v2.5.10` 不动，网页端维持现网构建不动。
