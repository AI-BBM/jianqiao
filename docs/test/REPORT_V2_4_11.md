# 舰桥（jianqiao）全端聊天室成员与在线/离线人数（Web/桌面端 + Android v2.4.11）发版及实机验收报告

- **关联需求与发版单**：[Issue #110](https://github.com/AI-BBM/jianqiao/issues/110)（[PR #111](https://github.com/AI-BBM/jianqiao/pull/111)，commit `d98131c`） / [Issue #113](https://github.com/AI-BBM/jianqiao/issues/113)
- **验收基线**：`origin/main` commit `f7478b7`（包含 PR #111 `d98131c` 及 `v2.4.10` 验收报告归档）
- **Release 版本**：[`v2.4.11`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.4.11)（GitHub Actions Release Run [`47628369597`](https://github.com/AI-BBM/jianqiao/actions/runs/47628369597)，Android `v2.4.11 / versionCode = 21` + 最新 `web/dist/`）
- **验收执行**：项目测试团队（QA）
- **实测环境**：
  - **Web / 桌面端**：生产构建 `web/dist/`（Vite 6.4.6），Chromium Headless Playwright 双视口（桌面 `1280×800` + 移动 `390×844`）浅/深色全场景实测 + 本地真实 SSE 推送验证；
  - **Android 实机**：Xiaomi Redmi K50（`22011211C` / `WKT4FIBULVQONFOJ` / Android 14 / `1080×2400 @ 420dpi`），非破坏性原地覆盖升级并直连线上 `https://chat.aibbm.cn` 真实数据联调。
- **验收结论**：**通过（PASS）**——Web **50/50** Vitest 单测、Desktop **17/17** 单测、Android **75/75** JUnit 单测（含 `RoomMembersHelperTest` 7/7）与三端 CI 全绿；Web `web/dist/` Playwright 在 `1280×800` 与 `390×844` 浅/深色模式完整跑通标题栏人数、右侧抽屉/底部 `16px` 圆角面板、SSE `presence` 实时同步（`(3) -> (4)`）、配置跳转、`Esc`/遮罩关闭与 `404` 降级重试（0 Page Error，官网 `/` 与登录页 `/app` 零回归）；GitHub Release `v2.4.11` 官方 Android APK（`947926` 字节）及版本清单 SHA-256 与正式签名证书（v2+v3）验签一致；小米真机无损升级 `v2.4.10 (20) → v2.4.11 (21)` 成功，在严守不退出登录、不 `pm clear`、不发消息、不改置顶、不点开带未读红点房间红线的前提下，于 0 未读「AI短视频项目群」「外贸 AI 海外事业部联营项目库」对接真实线上 `https://chat.aibbm.cn` 实证标题栏人数（含长标题不截断）、`RoomMembersDialog` 三项人数统计、在线/离线成员分组、独立「常驻助手」行、底部「刷新当前会话/清理图片与附件缓存」、`v2.4.10` 视频转发分享与后台保活全部正常且零手机号明文泄露，全程 **0 Crash / 0 FATAL**。

---

## 一、源码静态审计、全端单测、构建产物与安全红线复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| PR [#111](https://github.com/AI-BBM/jianqiao/pull/111) Diff 审计 | `web/`（`members.js`、`RoomMembersDrawer.vue`、`ChatShellApp.vue`、`ChatWorkspace.vue`、`client.js`、`sse.js`）与 `android/`（`RoomMembersHelper.kt`、`RoomMembersDialog.java`、`MainActivity.java`、`ChatView.java`、`ApiClient.java`、`ForegroundSseClient.java`、`build.gradle.kts`、`ConfigView.java`） | **通过** | `versionCode = 21`、`versionName = "2.4.11"`；Web 与 Android 均严格区分真人成员（`total_count` / `online_count` / `offline_count`）与独立常驻 `assistant`（不计入真人人数），支持 `/api/rooms/{token}/members` 拉取与 SSE `event: presence` 实时刷新；Android 保留底部「刷新当前会话」与「清理图片与附件缓存」按钮 |
| 全端安全与隐私红线 | 密钥、`WebView`、阿里云硬编码及成员面板手机号明文扫描 | **通过** | 零 `*.jks / *.keystore / *.p12 / *.pfx` 密钥入仓、零非注释 `WebView` 依赖、零 `aliyuncs` / `oss-cn-` 硬编码；`RoomMembersDrawer.vue`、`members.js`、`RoomMembersDialog.java` 与 `RoomMembersHelper.kt` 均不引用或展示手机号明文（`PLAINTEXT_PHONE_HITS = 0`） |
| Web 单测与构建 | `cd web && npm ci && npm test && npm run build` | **通过** | Vitest 10 套测试文件共 **`50/50`** 用例全绿（含 `test/members.test.js` 6/6）；`vite build` 耗时 `1.29s` 输出 `web/dist/`（4 个文件） |
| Desktop 兼容单测 | `cd desktop && npm ci && npm test` | **通过** | **`17/17`** 用例全绿（0 失败 / 0 跳过） |
| Android 全部单元测试 | `.\gradlew.bat testDebugUnitTest --no-daemon` | **通过** | 14 套 JUnit 测试套件共 **`75/75`** 用例全绿（0 失败 / 0 错误 / 0 跳过），含新增 `RoomMembersHelperTest` (**7/7**) |
| GitHub Actions 三端 CI | `main@d98131c` Run [`47627226630`](https://github.com/AI-BBM/jianqiao/actions/runs/47627226630) & `main@f7478b7` Run [`47627686643`](https://github.com/AI-BBM/jianqiao/actions/runs/47627686643) | **通过** | 三端（`Windows Desktop` / `Android Client` / `Web Frontend`）均为 `completed / success` |

### `web/dist/` 生产构建文件校验清单（供红中上线覆盖部署核验）

| 文件相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `index.html` | `2441` | `431828be402a6008f7b8c48e5dc2b967973e32160bb18eb9aab2375a74411658` |
| `icon.svg` | `571` | `dd0d2ad9ff6b4da37d848281862585d302259299b42758852dcbab06ebe55390` |
| `assets/index-BO4C02uX.js` | `365638` | `5ab607926a70c372cf0cc2d21a0454553c48d26a8e050b1f327faef683b79988` |
| `assets/index-BPlAltZd.css` | `73888` | `097d424547447dc08d799869dc08f4b053953e49e20cff6afac5b70c9bbb2e26` |

---

## 二、Web / 桌面端 Playwright 真实浏览器全场景验收（`web/dist/`）

| 验证场景 | 视口与主题 | 实测详情与结果 |
| :--- | :--- | :--- |
| 1. 官网 `/` 与 `/app` 登录页回归 | `1280×800` & `390×844` | `/`（`.lp-root`）与未登录 `/app`（`.app-entry-wrap`）渲染正常，双视口零横向溢出（`scrollWidth <= innerWidth`），`0` Console Error / `0` Page Error |
| 2. 标题栏人数与 `RoomMembersDrawer` 成员抽屉 | `1280×800`（浅/深色） | 进房标题栏正确展示 `舰桥项目群 (3)`；点击右上角 `⋯` 滑出右侧 `360px` 抽屉，精确显示「已加入 `3` / 在线 `2` / 离线 `1`」（已剔除 AI），「在线成员 (2)」含 `小旭 [官方][我]`、`黄总`（绿点），「离线成员 (1)」含 `王工`（灰点 + `25分钟前活跃`），底部独立展示「常驻助手（不计入真人人数）」`项目助手 [常驻服务]`；DOM 内无任何 11 位手机号明文 |
| 3. SSE `event: presence` 实时同步与面板交互 | `1280×800`（浅/深色） | 保持抽屉打开时由 Mock SSE 推送 `{"room_token":"room_alpha","member_count":4,"online_count":3,"offline_count":1}`，标题栏立即由 `(3)` 更新为 `(4)`，抽屉静默刷新同步更新为 `4 / 3 / 1` 且「在线成员 (3)」新增 `张三`；点击底部 `#drawerOpenSettingsBtn`（「全局配置与账号设置 ›」）关闭抽屉并进入 `SettingsView`（切换深色 `data-theme="dark"` 并返回聊天正常）；`Escape` 键与点击遮罩 `#roomMembersBackdrop` 均正常关闭抽屉 |
| 4. 移动竖屏底部圆角弹层与 `404` 降级重试 | `390×844`（浅/深色）& `1280×800` | 移动端 `390×844` 浅/深色均呈现 `borderTopLeftRadius=16px` 底部圆角弹层（`0` 报错）；切换至模拟 `/members` 返回 `404` 的「测试降级房间」并点击 `⋯`，友好展示「当前服务暂未返回成员列表，请稍后重试」与「重新加载」按钮（`0` Page Error），点击「重新加载」后恢复正常展示 `2 / 1 / 1` 成员列表 |

---

## 三、GitHub Release `v2.4.11` 官方正式签名产物与本地验签清单

- **工作流与状态**：`workflow run release.yml` Run [`47628369597`](https://github.com/AI-BBM/jianqiao/actions/runs/47628369597)（`headSha = f7478b72bed73546e96dd48a5e62dd305082ba26`），耗时 `3m59s`，状态 `completed / success`，Release 已正式发布（`isDraft=false`, `isPrerelease=false`, `publishedAt=2026-12-06T08:35:53Z`）。

| 产物文件名 | 实测字节数 | SHA-256（小写） | 校验方式与详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-android.apk` | `947926` | `f40c546c0f29405a78aa325c13803e6ec80b09ad2c414ac25e5e0d971898f8f5` | 本地落盘实测，与 `SHA256SUMS.txt`、`android-version.json` 及 GitHub Release 元数据完全一致 |
| `android-version.json` | `563` | `5c2371ffc823c6e2c95403fb0c16da369b9f9d03c5a290f5aa6bd65353825d2f` | 本地实测：`version_code=21`、`version_name="2.4.11"`、`min_supported_code=1`、`download_url` 与 `sha256` 匹配 APK |
| `desktop-version.json` | `544` | `1bc4926829956714ddd33cf16501ceb332b3d02afe06b589b8636b75eab297a3` | 本地实测：`version="2.4.11"`、`min_supported_version="1.0.0"`、`sha256` 为 `0f96102d5740ea385dd644daa3ae285542d07eeac7721d469214acd20e770cc4` |
| `SHA256SUMS.txt` | `260` | `c06158105421943f85cb204fa50487a4f70e3d690afe3db4452cc21035e8369b` | 本地实测收录 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与 `jianqiao-android.apk` |
| `jianqiao-desktop.exe` / `webchat-desktop.exe` | `121521254` | `0f96102d5740ea385dd644daa3ae285542d07eeac7721d469214acd20e770cc4` | 由 GitHub Release 资产 API、`SHA256SUMS.txt` 与 `desktop-version.json` 交叉核验一致 |

### Android 官方 APK 证书与清单验证详情
- **`aapt2 dump badging`**：`package: name='cn.aibbm.webchat' versionCode='21' versionName='2.4.11' platformBuildVersionName='14' platformBuildVersionCode='34' compileSdkVersion='34'`，`sdkVersion:'26'`，`targetSdkVersion:'34'`。
- **`apksigner verify --verbose --print-certs`**：
  - `Verified using v2 scheme (APK Signature Scheme v2): true`
  - `Verified using v3 scheme (APK Signature Scheme v3): true`
  - `Signer #1 certificate DN: CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`
  - `Signer #1 certificate SHA-256 digest: e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`（RSA 2048-bit 官方正式签名证书，与历史正式版完全一致）

---

## 四、USB 真机联调实测验收记录（Redmi K50 / `WKT4FIBULVQONFOJ` 直连 `https://chat.aibbm.cn`）

> Strict Redline 遵守声明：全程未退出登录、未执行 `pm clear`、未卸载重装、未向任何房间发送消息、未修改置顶；进入任意房间前均先由 UI XML 核验头像区域无未读红点——实测期间带未读红点房间（「山人炒货」「agent-teams 企微群」「舰桥」「曾工的 CAD」）全程严格避开未点开，改用 **0 未读** 的「AI短视频项目群」与「外贸 AI 海外事业部联营项目库」对接真实线上接口完成联调验收，完整保留全部未读红点与既有状态。（客观记录：Redmi K50 实机界面保持 MIUI 浅色系统外观，深色模式视觉与层级已于 Web Playwright 完整实证，Android 端深色主题由 `UiTheme` 同源色表与 `RoomMembersDialog` 渲染逻辑锁定。）

| 验证项 | 实操步骤与观测证据 | 结果 |
| :--- | :--- | :--- |
| 1. 无损升级、登录态与基础回归 | `adb -s WKT4FIBULVQONFOJ install -r jianqiao-android.apk` 返回 `Success (INSTALL_EXIT=0)`。升级后 `versionCode=21 (2.4.11)`、`lastUpdateTime=2026-12-06 16:36:47`，`firstInstallTime=2026-12-04 21:10:07` 不变；免重登保留 `客服 · 小旭`（`官方管理员`）；「配置」页显示 `当前版本 2.4.11` / `v2.4.11`、`系统通知权限: 已开启`、`实时消息通道: 实时在线`；`ChatPushService`（`isForeground=true foregroundId=1001`）与 `PushKeepAliveJobService`（`15m`）常驻延续；`MainActivity` 严格竖屏（`mRotation=ROTATION_0`） | **通过** |
| 2. 真实线上标题栏人数与长标题不截断 | 进入 0 未读「AI短视频项目群」，顶部真实展示独立计数 **`AI短视频项目群`** (`[377,113][684,173]`) + **`(3)`** (`[692,116][742,170]`)；进入超长名称的 0 未读「外贸 AI 海外事业部联营项目库」，顶部展示 **`外贸 AI 海外事业部联营项目库`** (`[232,113][829,173]`) + **`(4)`** (`[837,116][887,170]`)，长标题与独立计数均完整清晰不挤压截断 | **通过** |
| 3. 真实线上 `RoomMembersDialog` 成员面板、交互与零手机号明文 | 点击「AI短视频项目群」右上角 `⋯`，弹出底部圆角 `RoomMembersDialog`（`聊天室信息`）：真实渲染线上返回的 `已加入 3 / 在线 1 / 离线 2`，`在线成员 (1)` 显示 `小旭 [官方][我]`（绿点 + `在线`），`离线成员 (2)` 显示 `红中 [官方]` 与 `pm-verify [官方]`（灰点 + `离线`），`常驻助手（不计入真人人数）` 显示 `项目助手 [常驻服务]`；在「外贸 AI 海外事业部联营项目库」同样真实渲染 `已加入 4 / 在线 1 / 离线 3`，`离线成员 (3)` 展示 `小旭`（`12-04 12:01活跃`）、`红中 [官方]`、`pm-verify [官方]`；验证面板右上角「刷新」与底部「刷新当前会话」「清理图片与附件缓存」均正常触发无报错；UI XML 扫描 `PLAINTEXT_PHONE_HITS = 0` | **通过** |
| 4. `v2.4.10` 视频分享零回归与零崩溃 | 在 0 未读「AI短视频项目群」重新点开 `single_tuduo_tianzheng_proof_v143.mp4` 并点击顶栏「分享」，确认 `MiuiChooserActivity`（`flg=0x800001`、`clip={text/uri-list ...}`、`readUriPermissions` 含该视频 `content://` URI）正常唤起后取消退出；返回主页后核查 `logcat -b crash` 确认 **`CrashBufferLines=0 FatalHits=0`** | **通过** |

---

## 五、现网部署与配置刷新同步清单

本次验收已全部通过，可交付产品经理（PM）协调红中一次性同步线上服务端与版本通道：

1. **Web 静态产物（`web/dist/`）部署至 `https://chat.aibbm.cn`**：
   - `index.html`：`2441` B（SHA-256 `431828be402a6008f7b8c48e5dc2b967973e32160bb18eb9aab2375a74411658`）
   - `icon.svg`：`571` B（SHA-256 `dd0d2ad9ff6b4da37d848281862585d302259299b42758852dcbab06ebe55390`）
   - `assets/index-BO4C02uX.js`：`365638` B（SHA-256 `5ab607926a70c372cf0cc2d21a0454553c48d26a8e050b1f327faef683b79988`）
   - `assets/index-BPlAltZd.css`：`73888` B（SHA-256 `097d424547447dc08d799869dc08f4b053953e49e20cff6afac5b70c9bbb2e26`）
2. **Android APK (`versionCode=21`, `versionName="2.4.11"`) 同步至国内 OSS（`jianqiao-android-v2.4.11.apk`）与 `/api/client/version?platform=android`**：
   - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.11/jianqiao-android.apk`
   - 精确字节数：`947926`
   - SHA-256：`f40c546c0f29405a78aa325c13803e6ec80b09ad2c414ac25e5e0d971898f8f5`
3. **Desktop EXE (Windows NSIS Installer `2.4.11`)**：
   - GitHub 下载地址：`https://github.com/AI-BBM/jianqiao/releases/download/v2.4.11/jianqiao-desktop.exe`
   - Release 资产字节数：`121521254`
   - SHA-256：`0f96102d5740ea385dd644daa3ae285542d07eeac7721d469214acd20e770cc4`
