# 舰桥（Jianqiao）v2.2.0 回归测试、产物验签与发版验收报告

- **关联 Issue**：[Issue #30](https://github.com/AI-BBM/jianqiao/issues/30)（覆盖 [Issue #29](https://github.com/AI-BBM/jianqiao/issues/29) / [PR #31](https://github.com/AI-BBM/jianqiao/pull/31)）、[Issue #33](https://github.com/AI-BBM/jianqiao/issues/33)（已登录 USB 真机 E2E 实机验收）
- **发布基线提交**：`091132d2ddd05b3d39039aa81aa5ed8dda803dcc`（`main`）
- **测试用例库**：[`docs/test/TEST_CASES.md`](./TEST_CASES.md)（共 39 条可追溯用例，含本次新增 `TC-ROOM-04`、`TC-CFG-01`、`TC-CHAT-07~09`）
- **正式 Release 页面**：[https://github.com/AI-BBM/jianqiao/releases/tag/v2.2.0](https://github.com/AI-BBM/jianqiao/releases/tag/v2.2.0)
- **执行日期**：2026-12-04
- **验收结论**：**全面通过（含已登录 USB 真机全链路 E2E 实机验收与逐屏视觉审查）** —— 基于 `main`（`091132d`）已完成 #29 核心修复与 1:1 网页端视觉代码审计、Android 55/55 纯 Java 契约断言、Windows 桌面端 `go vet` 与 15/15 单元测试、零 `WebView` / 零密钥红线核查、GitHub Release `v2.2.0` 全部 6 项官方产物本地下载验签与 SHA-256 核验、现网 OSS 与 `/api/client/version` 生效确认，以及 USB 真机 `WKT4FIBULVQONFOJ`（Redmi K50 / Android 14）管理员已登录态下的全链路真机交互、逐屏视觉对齐与 `DocumentViewerActivity` 点图缩放零崩溃实测。

---

## 一、#29 核心改动代码级审计与配置页底栏常驻核查

1. **P0 点图查看崩溃与大图解码加固（`DocumentViewerActivity.java`）**：
   - `DocumentViewerActivity.java` 第 `222` 行先执行 `setContentView(root)`，随后于第 `223` 行调用 `applySystemBarTheme(night)`；且 `applySystemBarTheme`（第 `938-954` 行）对 Android 11+ `w.getInsetsController()` 增加 `try/catch (Throwable ignored)` 与 `null` 判空防御，消除初始化时序空指针闪退。
   - `decodeSafeImageBitmap`（第 `844-871` 行）与 `applyExifOrientation`（第 `873-905` 行）在 `ARGB_8888` OOM 时降级 `1024 / RGB_565`，API 28+ 通过 `ImageDecoder` 使用 `ALLOCATOR_SOFTWARE` 软解降采样并校正 EXIF 旋转/镜像方向。
2. **聊天图片纯净圆角缩略图（`ChatView.java`）**：
   - `ChatView.java` 第 `829-870` 行直接构建独立圆角图卡 `imgCard`（`10dp` 圆角 + `RoundedOutlineProvider` + `setClipToOutline(true)`），绑定 `AttachmentClickListener` 跳转 `DocumentViewerActivity`，彻底移除外层绿色气泡边框与下方重复附件卡片。
3. **「配置」页切换后底部「消息 / 配置」双 Tab 栏常驻核查（`MainActivity.java`）**：
   - `MainActivity.java` 第 `251-277` 行中，`mainShell`（纵向 `LinearLayout`）依次装载 `tabContent`（`weight=1f`，包含 `roomListView` 与 `configView`）、`navDiv`（1px 分割线）及固定 `56dp` 高度的 `bottomNav`。
   - `selectBottomTab(int tab)`（第 `383-400` 行）仅切换 `tabContent` 内部 `roomListView` 与 `configView` 的可见性，**外层 `bottomNav` 始终保持常驻可见，不会在进入「配置」页后隐藏**。
   - `buildBottomNavBar()` 中左侧「消息」Tab（第 `320` 行）绑定 `selectBottomTab(BOTTOM_TAB_MESSAGES)`；同时 `onBackPressed()`（第 `965-968` 行）在 `activeBottomTab == BOTTOM_TAB_CONFIG` 时也会自动切回 `BOTTOM_TAB_MESSAGES`，保证点击底栏「消息」与系统返回键均可丝滑切回。
4. **测试用例库同步更新（`docs/test/TEST_CASES.md`）**：
   - 已补充纳入 #29 相关 `TC-ROOM-04`（对话列表 1:1 视觉与摘要去重）、`TC-CFG-01`（独立配置页功能、底部双 Tab 常驻可见与保活设置）、`TC-CHAT-07`（聊天详情页对齐与引用回复）、`TC-CHAT-08`（图片纯净缩略图与点击零崩溃）与 `TC-CHAT-09`（`+` 面板线性图标居中排布），全库共 **39 条**可追溯用例。

---

## 二、全量自动化回归与静态安全核查（基线 `091132d`）

| 检查项目 | 执行方式 / 覆盖范围 | 实测结果 |
| :--- | :--- | :--- |
| GitHub Actions `main` CI | Workflow `CI`（Run ID `47336022304`，SHA `091132d2ddd05b3d39039aa81aa5ed8dda803dcc`） | `completed / success` |
| 零 `WebView` 检查 | `Select-String -Path android\src\cn\aibbm\webchat\*.java -Pattern "WebView\|webkit\.Web"` | `WEBVIEW_HITS=0`（PASS） |
| 密钥与阿里云短信红线 | `git ls-files '*.jks' '*.keystore' '*.pfx' '*.p12' '*.pem' '*.key'`；扫描 `android/src/cn/aibbm/webchat/*.java` 与 `desktop/*.go` | `KEY_FILES=0`、`ALIYUN_HITS=0`（PASS） |
| Windows 桌面端静态检查 | `desktop/` 目录执行 `go vet ./...` | 退出码 `0`（PASS） |
| Windows 桌面端单元测试 | `desktop/` 目录执行 `go test -v -count=1 ./...` | **15/15 PASS**（`0.049s`） |
| Android 本地构建与清单 | `.\android\build.ps1 -AllowDebugKeystore`（基线 `091132d`） | 退出码 `0`；本地产出 `144,315 bytes`，`versionCode='8'`、`versionName='2.2.0'`、`apksigner` v2/v3 通过 |
| Android 纯 Java 契约断言 | 基于 `091132d` 编译并运行临时 QA Java 回归夹具（未向仓库写入冗余测试代码） | **55/55 assertions PASS**（`QA_JAVA_HARNESS_PASS: 55 assertions passed.`） |

---

## 三、GitHub Release `v2.2.0` 发布与全量 6 项产物本地验签核验

- **触发与状态**：Workflow `Release`（Run ID `47337112912`，基于 `main` `091132d2ddd05b3d39039aa81aa5ed8dda803dcc`），状态 `completed / success`；Release 页面已同步更新中文变更说明。
- **全量 6 个产物已下载至本地逐一核验字节大小、SHA-256、证书与版本清单**：

| 产物文件名 | 实测字节大小 | 实测文件 SHA-256 | 下载链接与专项核验 |
| :--- | :--- | :--- | :--- |
| `jianqiao-android.apk` | `148417 bytes` | `326b1bb5710f36a8548cca1ba3448652afc1b8c5de8ad7339131fffbf0cbd52d` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.2.0/jianqiao-android.apk)；`apksigner` **v2 & v3 PASS**（Signer #1 DN `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`，证书 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`）；`aapt2` 确认 `cn.aibbm.webchat`、`versionCode='8'`、`versionName='2.2.0'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`launchable-activity: name='cn.aibbm.webchat.MainActivity'` |
| `android-version.json` | `409 bytes` | `a3914700842ecfa36b2f541b1508462d75bfc5ac782a41b4df3e7f6c3a95c643` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.2.0/android-version.json)；`"version_code": 8`、`"version_name": "2.2.0"`、`"min_supported_code": 1`、`sha256` 与 APK 实测一致 |
| `jianqiao-desktop.exe` | `7237632 bytes` | `88f589d9d4de8401c44abd117e9371a1f3fd7dd3bfe43d73c4ae8d07435864be` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.2.0/jianqiao-desktop.exe)；PE VersionInfo `ProductName=舰桥 (Jianqiao Desktop)`、`FileDescription=Jianqiao Desktop Client`、`FileVersion=2.2.0`、`ProductVersion=2.2.0`；CLI `--version` 输出 `2.2.0` |
| `webchat-desktop.exe` | `7237632 bytes` | `88f589d9d4de8401c44abd117e9371a1f3fd7dd3bfe43d73c4ae8d07435864be` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.2.0/webchat-desktop.exe)；与 `jianqiao-desktop.exe` 哈希一致 |
| `desktop-version.json` | `391 bytes` | `d893d526ad1a35a533087056abedb55ec9dc9fc1b1734cc8c93e2a9b730c889b` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.2.0/desktop-version.json)；`"version": "2.2.0"`、`"min_supported_version": "1.0.0"`、`sha256` 与 EXE 实测一致 |
| `SHA256SUMS.txt` | `260 bytes` | `692ae93249271f1a18dd1580bca3b1ed0610dd4b0da8e16d66ea632d18ed2e17` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.2.0/SHA256SUMS.txt)；3 行二进制 SHA-256 与上表实测完全一致 |

---

## 四、现网 OSS 与 `/api/client/version` 刷新核验

- **早期阻塞解除说明**：Issue #30 结单阶段真机曾因小米 `INSTALL_FAILED_USER_RESTRICTED` 物理确认弹窗限制未完成二次实装复测；随后已由管理员放开 USB 安装授权、将正式签名版 `v2.2.0`（`versionCode=8`）装入真机并完成管理员真实登录，相关全链路实机验收记录归档见下方第五节。
- **现网 `/api/client/version` 与 OSS 一致性实测（2026-12-04 21:08 CST）**：
  - `GET https://chat.aibbm.cn/api/client/version?platform=android`：返回 `version_code: 8`、`version_name: "2.2.0"`、`min_supported_code: 1`、`sha256: "326b1bb5710f36a8548cca1ba3448652afc1b8c5de8ad7339131fffbf0cbd52d"`；OSS 下载地址 `HEAD` 响应 `Content-Length: 148417` bytes，与 Release `v2.2.0` APK 完全一致。
  - `GET https://chat.aibbm.cn/api/client/version?platform=desktop`：返回 `version: "2.2.0"`、`min_supported_version: "1.0.0"`、`sha256: "88f589d9d4de8401c44abd117e9371a1f3fd7dd3bfe43d73c4ae8d07435864be"`；OSS 下载地址 `HEAD` 响应 `Content-Length: 7237632` bytes，与 Release `v2.2.0` EXE 完全一致。

---

## 五、已登录 USB 真机全链路 E2E 实机验收与逐屏视觉审查（Issue #33）

- **测试设备与包体**：`WKT4FIBULVQONFOJ`（Xiaomi Redmi K50 / `22011211C` / Android 14 / `1080x2400`，`420 dpi`）；已安装正式签名包 `cn.aibbm.webchat` `v2.2.0`（`versionCode=8`，`lastUpdateTime=2026-12-04 21:10:07`）；已由管理员账号 `客服 · 小旭`（`官方管理员`）真实登录。
- **操作红线遵守**：全程严守绝不点击「退出登录」或清除应用数据、绝不向其他任何业务群发送消息的纪律；进入聊天室仅限「舰桥」房间并执行只读滚动、展开/收起面板与点图预览等非破坏性交互。

| 验收模块 / 用例 | 实机操作与对照基准 | 实测结果与视觉审查结论 |
| :--- | :--- | :--- |
| 对话列表 1:1 视觉（`TC-ROOM-04`） | 对照 `web_ref_2.png` 核查 `全部(41)` / `常用(8)`（红点 `2`）/ `不常用(33)`、头像、摘要、时间、分割线与底部双 Tab | **PASS**：居中 `舰桥` + 右侧线性搜索/⊕；三段胶囊 Tab 点击切换与白底高亮精准；46–48dp 圆角双字多色头像（`CA`/`舰桥`/`AG`/`AI`/`山人`/`杭州`/`外贸`/`期货`）+ 右上角红点；彻底无 `项目助手: 项目助手:` 重复前缀；`HH:mm` / `昨天` 时间格式与文本列对齐 1px 分割线还原度 1:1 |
| 对话列表搜索与 `⊕` 菜单（`TC-ROOM-04`） | 点击搜索图标输入 `CAD` 过滤后点 `取消`；点击 `⊕` 弹出菜单并执行 `刷新会话列表` | **PASS**：输入 `CAD` 即时过滤出 `CAD 制图`，点 `取消` 收起搜索栏与键盘并还原全部 41 个会话；`⊕` 弹出 `扫一扫登录电脑端` 与 `刷新会话列表`，刷新无异常 |
| 「配置」页与底栏常驻切回（`TC-CFG-01`） | 检查配置页全项内容、点击 `检查版本更新`；分别测试点击底部「消息」Tab 与系统 `Back` 键切回列表 | **PASS**：身份卡（`客服`、`客服 · 小旭`、`官方管理员`、`当前会话已通过安全认证`）、`系统通知权限（已开启）`、`后台保活与电池优化（建议设置）`、`实时消息通道（实时在线）`、`扫一扫登录电脑端`、`清理本地附件缓存`（由看图前 `0 B` 动态更新为看图后 `52.3 KB`）、`检查版本更新`（Toast 提示 `舰桥当前已是最新版本 (v2.2.0)`）与底部「退出登录」（未触发）展示正常；进入配置页后底部「消息 / 配置」双 Tab 常驻可见，点「消息」与系统返回键均可丝滑切回对话列表 |
| 「舰桥」聊天页与 `+` 面板（`TC-CHAT-07`, `TC-CHAT-09`） | 对照 `web_ref_1.png` 进入「舰桥」审查顶栏、气泡对齐、`...` 菜单与底部 `+` 面板展开/收起 | **PASS**：无框 `<`、绿点 `●` + 加粗 `舰桥`、无框 `...`（弹出 `刷新当前会话` / `清理图片与附件缓存`）；己方 `小旭 [官方] 12-04 21:12` 与 `引用回复` 严格右对齐，对方 `项目助手 [项目助手] 12-04 21:12` 与 `引用回复` 严格左对齐，URL 链接蓝色可点；底部 `+` 展开三列均分矢量线性图标（绿 `图片` / 蓝 `视频` / 琥珀 `文件`）严格居中对齐，再点 `+` 正常收起；进入查看后 `舰桥` 未读数自动清零（总未读由 `2` 降至 `1`） |
| P0 纯净缩略图与点图预览零崩溃（`TC-CHAT-08`, `TC-DOC-03`） | 上滑定位真实图片消息（`[659,210][1043,532]` / `[657,1095][1043,1778]`），`logcat -c` 后点击图片中心 `(851, 371)` 拉起 `DocumentViewerActivity`，双击放大后按 `Back` 返回并查崩溃日志 | **PASS**：图片呈纯净圆角缩略图，无外层绿色气泡框、无下方重复 `[附件]` 黑卡片；点击瞬间拉起 `cn.aibbm.webchat/.DocumentViewerActivity`（顶部显示 `← 返回`、`image.png`、`52.3 KB · 已下载`、`其他应用打开`），原图渲染完整；双击 `ZoomableImageView` 清晰放大，`Back` 返回 `MainActivity` 原聊天位置；`adb logcat -d -b crash` 及 `FATAL EXCEPTION` / `AndroidRuntime` 过滤全程 **0 条崩溃** |

### 非阻塞视觉与体验微调建议（供后续小版本参考）
1. **图片异步加载前后高度变化导致的轻度位移**：未缓存图片在列表刚滚入时先显示约 `341px` 高的「图片加载中...」占位卡，异步解码完成后按原图宽高比展开至约 `683px`，若用户正在浏览其附近消息会感受到一次垂直重排；后续若服务端附件对象补充下发 `width/height` 元信息，客户端即可在占位阶段直接按目标宽高比预留高度。
2. **对话列表摘要保留 Markdown 符号**：含加粗标记的最后一条消息（如 `**图舵...**`）在对话列表单行摘要中直接显示 `**`（当前与网页端行为一致），后续可按需统一在预览摘要中剥离 Markdown 标记提升阅读纯净度。
3. **空消息房间日期展示**：部分摘要为 `暂无消息` 的不常用房间右侧仍展示房间时间戳（如 `昨天`），可按需优化为空消息时隐藏日期或统一占位样式。
