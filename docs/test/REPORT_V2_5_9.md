# 舰桥（jianqiao）三端 v2.5.9 正式版（统一写实「舰桥宇宙飞船」新 Logo）发版与验收报告

- **关联需求与发版单**：[Issue #162](https://github.com/AI-BBM/jianqiao/issues/162)（[PR #163](https://github.com/AI-BBM/jianqiao/pull/163)，commit `45c3192`）/ **本单**：[Issue #164](https://github.com/AI-BBM/jianqiao/issues/164)
- **统一验收基线**：`origin/main` commit `45c3192684430259528a9a85db1bfb6fc9cab844`
- **Release 版本**：[`v2.5.9`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.9)（GitHub Actions Release Run [`47952226343`](https://github.com/AI-BBM/jianqiao/actions/runs/47952226343)，同时发布 Android `v2.5.9 / versionCode = 30` 与 Windows 桌面端 `v2.5.9`）
- **验收执行**：`jianqiao-gemini-2`（QA）
- **验收结论**：**通过（PASS，已第一时间回报 PM 一次性放行三端同步上线 `chat.aibbm.cn` 网页 + Android OSS + Windows OSS；附 Redmi K50 非阻塞记录）**——在 `origin/main@45c3192` 隔离 worktree 完成三端源码、图标规格与安全红线复核：Android 5 档密度 `mipmap` 与 `anydpi-v26` 自适应图标（`432×432` 前景 + `#0C1438` 深空底）完整替换、旧 `drawable/ic_launcher.xml` 移除、纯白轮廓通知图标 `ic_notification.xml` 完好保留，旧包名 `cn.aibbm.webchat` 零残留、零私钥/OSS/外链 CDN 硬编码；Windows `jianqiao.ico` 含 `[16, 24, 32, 48, 64, 128, 256]` 全部 7 档尺寸、旧 `desktop/assets/icon.svg` 移除；Web 端 `logo.png`（`256×256`）、`favicon.ico`（`16/32/48`）、`apple-touch-icon.png`（`180×180`）与 `icon.svg`（委托 `/logo.png`）全部就位。三端全量单测全绿（Web Vitest **14 文件 76/76**、Desktop **27/27**、Android **24 套件 135/135**），`main@45c3192` 三端 CI（Run [`47951767178`](https://github.com/AI-BBM/jianqiao/actions/runs/47951767178)）全绿；Playwright 基于生产 `web/dist/` 在 `1280×800` 与 `390×844` 双视口实测全过；官方 Release `v2.5.9` 已发布，Android `jianqiao-android.apk`（**`1648398` bytes**）通过 `aapt2` 与 `apksigner` 工信部备案指纹验签，Windows `jianqiao-desktop.exe`（**`122518686` bytes**）校验 PE `VersionInfo`（`2.5.9`）与 `SHA256SUMS.txt` 100% 一致。

---

## 一、三端源码、图标规范、单测、安全红线与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 图标像素与结构规格审计 | Android `mipmap-*` / `drawable-nodpi` / `anydpi-v26` / `ic_notification.xml`、Desktop `jianqiao.ico`、Web `public/*` | **通过** | Android：`mdpi` `48×48`（`6052` B）、`hdpi` `72×72`（`13095` B）、`xhdpi` `96×96`（`22744` B）、`xxhdpi` `144×144`（`49894` B）、`xxxhdpi` `192×192`（`87003` B）、`ic_launcher_foreground.png` `432×432`（`229493` B）、`colors.xml` `#0C1438`、旧 `drawable/ic_launcher.xml` 已删、纯白 `ic_notification.xml` 完好保留；Desktop：`jianqiao.ico` 含 `[16, 24, 32, 48, 64, 128, 256]` 7 档尺寸、旧 `icon.svg` 已删；Web：`logo.png` `256×256`（`173908` B）、`apple-touch-icon.png` `180×180`（`76800` B）、`favicon.ico`（16/32/48px、`11433` B）、`icon.svg` 委托 `/logo.png` |
| 安全与保密红线扫描 | `git grep`（Android 旧包名、密钥、OSS、海外 CDN）+ `web/dist/` 全文件扫描 | **通过** | `OLD_PKG_EXIT=1`（`cn.aibbm.webchat` 0 残留）、`BAD_FILES=0`、`SEC_GREP_EXIT=1`、`REAL_SEC_HITS=0`（源码及 `web/dist/` 零海外 CDN、零密钥/OSS 硬编码、零内部协作/模型词泄漏） |
| Web 单测与生产构建 | `cd web && npm ci && npm test && npm run build` | **通过** | Vitest **14 文件 `76/76`** 全绿（`1.37s`，含新增 `test/brand-logo.test.js` 2 项）；`vite v6.4.6` 耗时 `1.33s` 输出 `web/dist/` 共 8 个生产文件（详表见第二节） |
| Desktop 单元测试 | `cd desktop && npm ci && npm test` | **通过** | `node --test test/*.test.js` **`27/27`** 全绿（`fail 0 / skipped 0`，`229.7558ms`，含 `window-mode.test.js` 对 `jianqiao.ico` 7 档尺寸与 `version="2.5.9"` 校验） |
| Android 单元测试 | `.\gradlew.bat testDebugUnitTest --no-daemon` | **通过** | `BUILD SUCCESSFUL in 42s`（`GRADLE_EXIT=0`），**24 套件 `135/135`** 全绿（0 失败 / 0 错误 / 0 跳过，含 `PackageIdentityContractTest` `versionCode=30` / `versionName="2.5.9"`） |
| GitHub Actions 三端 CI | `main@45c3192` CI Run [`47951767178`](https://github.com/AI-BBM/jianqiao/actions/runs/47951767178) | **通过** | `Web Frontend`（12s）、`Android Client`（1m31s）、`Windows Desktop`（1m38s）全部 `completed / success` |

---

## 二、`web/dist/` 生产构建全文件清单（部署 `https://chat.aibbm.cn`）

- **构建基线**：`origin/main` `45c3192684430259528a9a85db1bfb6fc9cab844`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-DGrOSL8g.css` | `82156` | `b7744905e8fd0313dec8c6e4cc55a989f11865b68c67e535ecfb5678cd4d4147` |
| `assets/index-Ds2-bP5P.js` | `386354` | `c3c6e4407efc55baaa129af45610ebff0e4c20518339b52763efe757d3912cf5` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `6754687a603729a996571ee8c08a63d7b1d5170bc400503e6e33fd02058300aa` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |

---

## 三、Playwright 真实浏览器双视口实测记录（`web/dist/`）

在本地 `127.0.0.1:52009` 托管生产 `web/dist/`，于桌面宽屏 **`1280×800`** 与移动竖屏 **`390×844`** 实测全场景（`E2E_EXIT=0`），全程 **`externalRequests = []`**、**`unexpectedHttpErrors = []`**、**`unexpectedConsoleErrors = []`**、**`pageErrors = []`**（仅未登录探测产生预期内的 `expectedAuthProbe401Count = 4`）：

| 验证场景 | 桌面端 `1280×800` 实测结果 | 移动端 `390×844` 实测结果 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. `<head>` 图标资源 HTTP 200 | `/logo.png`（`200`, `173908` B）、`/favicon.ico`（`200`, `11433` B）、`/apple-touch-icon.png`（`200`, `76800` B），零 `/icon.svg` 引用 | 同左 3 项图标全部 `200 OK`，`legacyIconSvgRefs=false` | **通过** |
| 2. 官网 `/`（顶栏与页脚）品牌 Logo | 2 处 `img.lp-brand-logo` 均 `src="/logo.png"`、`complete=true`、`256×256`（展示 `32×32`），`legacyBrandMarkCount=0`，亮/暗主题均 `overflow=false` | 2 处 `img.lp-brand-logo` 均 `src="/logo.png"`、`complete=true`、`256×256`，亮/暗主题均 `overflow=false` | **通过** |
| 3. 登录页 `/app` 品牌 Logo | `.app-brand img` 加载 `/logo.png`（`complete=true`、`256×256`、展示 `46×46`），`#cPhone`/`#tabQr` 正常，亮/暗主题均 `overflow=false` | `.app-brand img` 加载 `/logo.png`（`complete=true`、`256×256`、展示 `46×46`），亮/暗主题均 `overflow=false` | **通过** |
| 4. 聊天室既有能力全回归 | 选择题（`#choiceDraftBanner` + `data-mode="send"` + `✓ 已回复` + `reply_to_id=59`）、`JianqiaoEmoji` `loaded`、管理员复制 URL、分页 `historyEndTipVisible=true`、贴底 SSE `pinnedSseGap=0` | 上述全部功能与 `1280×800` 一致全绿通过，`0` 报错 | **通过** |

---

## 四、官方 Release `v2.5.9` 双端产物清单、`aapt2`/`apksigner` 与 PE 校验

- **工作流与状态**：`workflow run release.yml` Run [`47952226343`](https://github.com/AI-BBM/jianqiao/actions/runs/47952226343)（job `147092991862`，耗时 `4m7s`，发布于 `2026-12-08T00:20:36Z`，`isDraft=false`, `isPrerelease=false`）。
- **Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.9

| 产物文件名 | 精确字节数 | SHA-256（小写） | 核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | **`1648398`** | `eb730b616ebb7dd788f9be37a014b619dd4cb7d17ca971d7ea5f73493b2802e3` | 本地落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 一致 |
| `jianqiao-desktop.exe` | **`122518686`** | `02fbe4b489b6f4b9133f79d8f52c0edd098de591c535c778db0d585671770baa` | 本地落盘实测，与 `SHA256SUMS.txt`、`desktop-version.json` 一致 |
| `webchat-desktop.exe` | `122518686` | `02fbe4b489b6f4b9133f79d8f52c0edd098de591c535c778db0d585671770baa` | 兼容别名，与 `jianqiao-desktop.exe` 哈希一致 |
| `android-version.json` | `517` | `ccf05da0c385e7f54b86dc823f35d186f43b6bc779123a749188a6239e6d3012` | `version_code=30`、`version_name="2.5.9"`、`min_supported_code=1` |
| `desktop-version.json` | `498` | `e1933622f9e91519fdaa6a312a61e55fd1fca01925fe8fde32f59823d788ae8f` | `version="2.5.9"`、`min_supported_version="1.0.0"` |
| `SHA256SUMS.txt` | `260` | `160fb431b8dc4a6a6b95e62ab3d1baa8ce4aec032d7f32812813d7963fa1733e` | 收录三端二进制精确摘要 |

### 双端二进制深入验签
- **Android APK `aapt2` & `apksigner`**：
  - `aapt2 dump badging` & `xmltree`：`package: name='cn.aibbm.jianqiao' versionCode='30' versionName='2.5.9' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`application-label:'舰桥'`、`application-icon:'res/BW.xml'`（自适应图标）、`screenOrientation=1`、`.ShareReceiverAlias`（「发送到舰桥」）、`cn.aibbm.jianqiao.fileprovider`、`CAMERA` 权限、`<queries>` `IMAGE_CAPTURE`、`ChatPushService` 与 `BootReceiver` 全部完整保留。
  - `apksigner verify`：`Verifies`（`APKSIGNER_EXIT=0`），v2=`true`、v3=`true`，证书 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`（RSA 2048），SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`、SHA-1 `9fd5c1ce1bbd2464563a7dc807643b3f0e6f4dac`、MD5 `2186b4a2b2c112e874cb3d3f262b8456`，与工信部备案证书一致。
- **Windows 安装包 PE `VersionInfo`**：
  - `ProductName`: `舰桥 (Jianqiao Desktop)`、`FileDescription`: `Jianqiao Desktop Client`、`FileVersion`: `2.5.9`、`ProductVersion`: `2.5.9`、`CompanyName`: `AI-BBM`、`LegalCopyright`: `Copyright (c) 2026 AI-BBM Contributors`、`OriginalFilename`: `jianqiao-desktop.exe`。

---

## 五、Redmi K50 真机检查客观记录（非阻塞项）

- 核查 Xiaomi Redmi K50（`WKT4FIBULVQONFOJ` / model `22011211C`）当前前台焦点为 `com.ss.android.ugc.aweme.lite/com.ss.android.ugc.aweme.detail.ui.DetailActivity`（用户正在使用前台应用），设备仅安装旧包 `cn.aibbm.webchat`（`versionCode=21` / `versionName=2.4.11`），`ChatPushService`（`isForeground=true foregroundId=1001`, 渠道 `webchat_service_v2`）保活正常、`logcat -b crash -d -t 20` 输出为空（0 崩溃记录）。
- 按 [Issue #164](https://github.com/AI-BBM/jianqiao/issues/164) 非阻塞原则未打断前台使用，已第一时间向 PM 回报完整三端上线清单。

---

## 六、三端同步上线放行汇总

- **Web 网页端**：部署第二节清单对应 `web/dist/`（Commit `45c3192684430259528a9a85db1bfb6fc9cab844`）至 `https://chat.aibbm.cn`。
- **Android OSS 与更新通道**：`jianqiao-android.apk`（`1648398` bytes / SHA-256 `eb730b616ebb7dd788f9be37a014b619dd4cb7d17ca971d7ea5f73493b2802e3`，`version_code=30` / `version_name="2.5.9"` / `min_supported_code=1`）。
- **Windows 桌面端 OSS 与更新通道**：`jianqiao-desktop.exe`（`122518686` bytes / SHA-256 `02fbe4b489b6f4b9133f79d8f52c0edd098de591c535c778db0d585671770baa`，`version="2.5.9"` / `min_supported_version="1.0.0"`）。
- **共用 `release_notes`**：`全平台（Android / Windows 桌面端 / 网页端）统一焕新写实「舰桥宇宙飞船」品牌 Logo，全面适配 Android 自适应桌面图标、Windows 多尺寸高清托盘/应用图标及网页与 iOS 主屏图标`
