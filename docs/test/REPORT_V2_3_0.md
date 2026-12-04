# 舰桥（Jianqiao）v2.3.0 双端回归测试、产物验签与发版验收报告

- **关联 Issue**：[Issue #39](https://github.com/AI-BBM/jianqiao/issues/39)（覆盖 [Issue #34](https://github.com/AI-BBM/jianqiao/issues/34) / [PR #36](https://github.com/AI-BBM/jianqiao/pull/36) 与 [Issue #37](https://github.com/AI-BBM/jianqiao/issues/37) / [PR #38](https://github.com/AI-BBM/jianqiao/pull/38)）
- **发布基线提交**：`8cc9cf4d956349f96fbeef004102064cfab1e55a`（`main`，含 `faacb959d84bd9090b6f2262772081d5301f2da8`）
- **测试用例库**：[`docs/test/TEST_CASES.md`](./TEST_CASES.md)（共 43 条可追溯用例，含本次新增 `TC-ROOM-05`、`TC-CHAT-10`、`TC-DESK-09`、`TC-DESK-10` 并同步更新 Gradle + Kotlin 与 Markwon 基线）
- **正式 Release 页面**：[https://github.com/AI-BBM/jianqiao/releases/tag/v2.3.0](https://github.com/AI-BBM/jianqiao/releases/tag/v2.3.0)
- **执行日期**：2026-12-04
- **验收结论**：**全面通过（含双端自动化回归、官方签名 Release v2.3.0 全量 6 项产物本地验签、以及已登录 USB 真机非破坏性覆盖升级与 Markwon 实机验证）**

---

## 一、v2.3.0 核心改动代码级审计（#34 & #37）

1. **Windows 桌面端单实例保护与单窗口防抖复用（#34 / PR #36，`faacb95`）**：
   - `desktop/tray_windows.go`（`runDesktop`、`signalTrayWindowByClass`、`wndProc`）：启动时通过 `acquireSingleInstanceWithRetry` 获取命名互斥锁；检测到已有实例运行时调用 `signalTrayWindowByClass(trayWindowClassName, ...)` 向主实例发送 `wmAppActivate` 消息激活已有窗口（若主窗句柄未就绪则走 `EnumWindows` 兜底聚焦），随后安静退出；应用升级重启时先释放互斥锁并在失败分支支持重新接管与回滚。
   - `desktop/window_manager.go`（`SingleWindowManager`、`isStandaloneBrowserAppTitle`）与 `desktop/tray_windows.go`（`listVisibleBrowserWindows`、`enumBrowserWindowsProc`）：分别独立追踪 `WindowKindChat` 与 `WindowKindSetup` 句柄，已有窗口存活时直接前置聚焦，未追踪时通过 `EnumWindows` 单回调指针（`enumBrowserWinCallback`）精确匹配 `--app` 独立窗标题并排除普通多标签浏览器后缀（Edge/Chrome/Chromium/Firefox/Brave/Opera），同时对新拉起窗口实施 `1500ms` 启动冷却防抖。
2. **Android Gradle + Kotlin 迁移、Markwon 原生 Markdown 渲染与列表细节打磨（#37 / PR #38，`8cc9cf4`）**：
   - `android/app/build.gradle.kts`：`applicationId = "cn.aibbm.webchat"`、`minSdk = 26`、`targetSdk = 34`、`versionCode = 9`、`versionName = "2.3.0"`；引入 `io.noties.markwon`（`core` / `ext-tables` / `ext-strikethrough` / `linkify` `4.6.2`）实现纯原生渲染（零 `WebView`）；`AttachmentContentProvider` 在 `AndroidManifest.xml` 中使用 `${applicationId}.fileprovider`（Release 包解析为 `cn.aibbm.webchat.fileprovider`）。
   - `MarkdownRenderer.kt` & `MarkdownPreviewFormatter.kt`：`ChatView` 聊天气泡与 `DocumentViewerActivity`（`.md` / `.markdown` / `text/markdown`）统一经 `MarkdownRenderer` 渲染；内置 `normalizeForCommonMark` 对中英文标点/全角括号紧邻 `**` 的边界插入窄空格 `\u200A` 并清理内侧误空格，同时保护行内代码与围栏代码块；`needsFullBubbleWidth` 在含 GFM 表格/围栏代码块/分割线时自动展宽气泡；`SafeLinkMovementMethod` 在长按达到系统长按阈值后拦截 `ACTION_UP` 防止长按复制误跳链接。
   - `RoomListView.java` & `Models.java`：`RoomInfo.displayPreview()` 调用 `MarkdownPreviewFormatter.formatPreview` 剥离常见 Markdown 语法并保留 `snake_case`；`RoomListView` 通过 `r.hasMessagesForPreview()` 对无消息房间隐藏右侧时间列（`View.GONE`）。

---

## 二、全量自动化回归与静态安全核查（基线 `8cc9cf4`）

| 检查项目 | 执行方式 / 覆盖范围 | 实测结果 |
| :--- | :--- | :--- |
| GitHub Actions `main` CI | Workflow `CI`（Run ID `47363254162`，SHA `8cc9cf4d956349f96fbeef004102064cfab1e55a`） | `completed / success`（Windows Desktop & Android Gradle Kotlin 双 Job 全绿） |
| PR #36 合入 `main` CI | Workflow `CI`（Run ID `47347955550`，SHA `faacb959d84bd9090b6f2262772081d5301f2da8`） | `completed / success` |
| 密钥文件跟踪检查 | `git ls-files "*.jks" "*.keystore" "*.pfx" "*.p12" "*.pem" "*.key"` | `KEY_FILES=0`（PASS） |
| 零 `WebView` 架构检查 | 扫描 `android/app/src/main` 全量 `*.java`、`*.kt` 匹配 `WebView\|webkit\.Web` | `WEBVIEW_HITS=0`（PASS） |
| 阿里云短信密钥红线 | 扫描 `android/app/src/main`（`*.java,*.kt`）与 `desktop/*.go` | `ALIYUN_HITS=0`（PASS） |
| Windows 桌面端静态检查 | `desktop/` 目录执行 `go vet ./...` | 退出码 `0`（PASS） |
| Windows 桌面端单元测试 | `desktop/` 目录执行 `go test -v -count=1 ./...` | **19/19 PASS**（`0.056s`，含 `TestJianqiaoWindowTitleMatching`、`TestSingleWindowManagerReuseAndDebounce`、`TestWin32EnumWindowsNoCallbackLeak`、`TestWin32SingleInstanceIPCWakeup`） |
| Android Gradle 单测与 Debug 构建 | `android/` 目录执行 `.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` | `BUILD SUCCESSFUL in 44s`（`GRADLE_EXIT=0`）；Kotlin JUnit **8/8 PASS**（`CoreModelsAndContractTest` 4/4 + `MarkdownPreviewFormatterTest` 4/4） |

---

## 三、GitHub Release `v2.3.0` 发布与全量 6 项产物本地验签核验

- **触发与状态**：通过 `workflow_dispatch` 触发 `.github/workflows/release.yml`（Run ID [`47364356758`](https://github.com/AI-BBM/jianqiao/actions/runs/47364356758)，基于 `main` `8cc9cf4d956349f96fbeef004102064cfab1e55a`），耗时 `3m16s`，状态 `completed / success`；Release 页面已更新中文发版说明。
- **全量 6 个产物已下载至本地逐一核验字节大小、SHA-256、签名证书与版本清单**：

| 产物文件名 | 实测字节大小 | 实测文件 SHA-256 | 下载链接与专项核验 |
| :--- | :--- | :--- | :--- |
| `jianqiao-android.apk` | `853718 bytes` | `8effc28d34e7d2476f8fe197d527e75f98bed693ec2148026bb653f3d4c0481e` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.3.0/jianqiao-android.apk)；`apksigner` **v2 & v3 PASS**（Signer #1 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`，证书 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`）；`aapt2` 确认 `cn.aibbm.webchat`、`versionCode='9'`、`versionName='2.3.0'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`launchable-activity: name='cn.aibbm.webchat.MainActivity'`、`AttachmentContentProvider` authority=`cn.aibbm.webchat.fileprovider` |
| `android-version.json` | `531 bytes` | `38d2c9d025ee18907b85a687f744a488791d4024689ba5d062778f042cf52e50` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.3.0/android-version.json)；`"version_code": 9`、`"version_name": "2.3.0"`、`"min_supported_code": 1`、`sha256` 与 APK 实测一致 |
| `jianqiao-desktop.exe` | `7261696 bytes` | `350e2edf73a6692f77da0716422ac9851d1eeb896ef969fb1145ec49e394b2f5` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.3.0/jianqiao-desktop.exe)；PE VersionInfo `ProductName=舰桥 (Jianqiao Desktop)`、`FileDescription=Jianqiao Desktop Client`、`FileVersion=2.3.0`、`ProductVersion=2.3.0`、`CompanyName=AI-BBM`、`OriginalFilename=jianqiao-desktop.exe`；CLI `--version` 输出 `2.3.0` |
| `webchat-desktop.exe` | `7261696 bytes` | `350e2edf73a6692f77da0716422ac9851d1eeb896ef969fb1145ec49e394b2f5` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.3.0/webchat-desktop.exe)；与 `jianqiao-desktop.exe` 哈希完全一致 |
| `desktop-version.json` | `513 bytes` | `3265aee87d65f96e8033fef30c4f16cbf813aefc55fd91b0dc702f2785928f55` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.3.0/desktop-version.json)；`"version": "2.3.0"`、`"min_supported_version": "1.0.0"`、`sha256` 与 EXE 实测一致 |
| `SHA256SUMS.txt` | `260 bytes` | `7a80630cab5cf9ec7ff070b49bc373f375aa713585e95dc9d2cb9eb3224b69ea` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.3.0/SHA256SUMS.txt)；3 行二进制 SHA-256 与上表实测完全一致 |

---

## 四、USB 真机非破坏性覆盖升级与实机视觉验收（WKT4FIBULVQONFOJ）

- **测试设备与升级过程**：`WKT4FIBULVQONFOJ`（Xiaomi Redmi K50 / `22011211C` / Android 14）。升级前包状态为 `v2.2.0`（`versionCode=8`，`firstInstallTime=2026-12-04 21:10:07`）；使用正式签名包执行原地覆盖安装 `adb -s WKT4FIBULVQONFOJ install -r jianqiao-android.apk` 返回 **`Success`**，包状态平滑升至 `v2.3.0`（`versionCode=9`，`lastUpdateTime=2026-12-04 23:31:43`），`firstInstallTime` 不变且原管理员账号 `客服 · 小旭` 登录态 100% 保留。
- **操作红线遵守**：全程严守绝不点击「退出登录」、绝不清数据（`pm clear`）、绝不卸载原包、绝不向任何业务群发消息；仅进入「舰桥」房间执行只读滚动与点图预览。

| 验收模块 / 用例 | 实机操作与观察内容 | 实测结果与视觉审查结论 |
| :--- | :--- | :--- |
| 会话列表 Markdown 摘要剥离与空房隐时间（`TC-ROOM-05`, `TC-ROOM-04`） | 截屏审查 41 个会话列表行及实时 SSE 刷新 | **PASS**：`CAD 制图` 原 `**图舵...**` 已剥离为洁净纯文本 `图舵能...`；`浙工大`（`暂无消息`）右侧时间戳已隐藏（无 `昨天` 展示）；实测期间 `agent-teams 企微群` 实时刷新为 `23:36`，SSE 在线同步正常 |
| 「舰桥」聊天页 Markwon 渲染（`TC-CHAT-10`, `TC-CHAT-07`） | 进入「舰桥」审查 `23:18` 富 Markdown 报告及历史消息链路 | **PASS**：大标题（`本次已完成内容` / `下一步安排`）、中英文混排加粗（`Gradle + Kotlin + Markwon（v2.3.0）` 等无残留 `**`）、绿色序号有序列表（`1.~4.`）、圆角等宽行内代码（`android/`、`io.noties.markwon`、`.md`、`snake_case`、`v2.3.0`）、蓝色下划线链接（`https://chat.aibbm.cn/app`）及己方右对齐/对方左对齐气泡排版全部清晰达标 |
| 纯净图片缩略图与 `DocumentViewerActivity` 零崩溃（`TC-CHAT-08`, `TC-DOC-03`） | 清空 crash 日志后上滑点击真实图片消息打开全屏预览并按 `Back` 返回 | **PASS**：图片保持纯净圆角缩略图；点击瞬间拉起 `cn.aibbm.webchat/.DocumentViewerActivity`（展示 `← 返回`、`image.png`、`45.3 KB · 已下载`、`其他应用打开`）且返回聊天页正常；`adb logcat -d -b crash` 及 `FATAL` 过滤全程 `FATAL_HITS=0` |
| 「配置」页升级版本确认与底栏切换（`TC-CFG-01`, `TC-REG-01`） | 切入「配置」页检查身份、缓存与版本显示，再切回「消息」页 | **PASS**：`客服 · 小旭`（`官方管理员`、`当前会话已通过安全认证`）完整保留；`清理本地附件缓存` 更新为 `97.7 KB`；`检查版本更新` 显示 `v2.3.0`（`当前版本 2.3.0`）；底部「消息 / 配置」双 Tab 常驻可见且点击「消息」丝滑切回列表 |

### 非阻塞观察与现网版本接口状态
1. **服务端折行压缩后的单行摘要残留符号（非阻塞观察）**：在 `01_room_list.png` 列表中观察到个别由服务端预先压缩换行符的 `last_preview`（如 `外贸 AI 海外事业部联营项目库` 的 `向小旭汇报本次三项执行结果： ### 1. 特...` 以及 `舰桥` 末位截断的 `*`），因 `### ` 不在行首或末位 `*` 被截断不成对，单行摘要中会保留该原始符号；当前对完整闭环 Markdown（如 `**图舵...**`）及行首结构已正确剥离，后续可按需在 `MarkdownPreviewFormatter.formatPreview` 增补行内空白后置 `### ` 剥离与截断孤立 `*` 收尾处理。
2. **现网 `/api/client/version` 接口探测**：截至本报告归档时，`https://chat.aibbm.cn/api/client/version?platform=android` 与 `platform=desktop` 仍指向 `2.2.0`（Android `version_code: 8` / Desktop `version: "2.2.0"`）；待 PM 安排服务端 OSS 上传与版本接口同步刷新后，已发布至 GitHub Release `v2.3.0` 的正式签名 APK/EXE 即可对外触发端内 OTA 更新。
