# 舰桥（Jianqiao）v2.0.0 最终全量回归测试与发版验收报告

- **关联 Issue**：[Issue #20](https://github.com/AI-BBM/jianqiao/issues/20)（依赖版本升级单 [Issue #19](https://github.com/AI-BBM/jianqiao/issues/19) / [PR #21](https://github.com/AI-BBM/jianqiao/pull/21)）
- **发布基线提交**：`72f333b51cec82a15db039eda0bfd36518e558fa`（`main`）
- **测试用例库**：[`docs/test/TEST_CASES.md`](./TEST_CASES.md)（29 条可追溯用例，覆盖 #4/#3/#5/#6/#12/#13/#14）
- **正式 Release 页面**：[https://github.com/AI-BBM/jianqiao/releases/tag/v2.0.0](https://github.com/AI-BBM/jianqiao/releases/tag/v2.0.0)
- **执行日期**：2026-12-04
- **验收结论**：**通过（可对外交付）** —— 基于 `main`（`72f333b`）已完成版本配置校验、安全与零 `WebView` 静态审查、Windows 桌面端 14/14 单元测试与打包、Android 39 项纯 Java 契约断言与本地构建、现网非破坏性契约核验、`Release v2.0.0` 正式发布及全部 6 项产物与 Android 正式签名证书核验，结果全绿一致。

---

## 一、覆盖特性与版本基线确认（Issue #19 / PR #21）

已同步拉取最新 `main`（`72f333b`），确认全部 7 项核心特性及 v2.0.0 版本升级已合入且 `CI` 流水线（Run ID `47321540191`）全绿通过：

1. **特性合入基线**：
   - **#4**（PR #7 / `ed52701`）：Android 纯原生客户端重构（零 `WebView`、双区会话与红点/`99+`、单调已读、SSE 同步、聊天收发）
   - **#3**（PR #9 / `db8870d`）：Android 应用内原生文档与媒体浏览器（PDF、DOCX、图片缩放/GIF、文本/代码）
   - **#5**（PR #10 / `d05f6c0`）：Android 客户手机短信验证码登录升级
   - **#6**（PR #11 / `f0da3e2`）：Windows 桌面端客户手机验证码登录模式
   - **#12**（PR #15 / `7acf0c5`）：Android 微信风格极简聊天底部输入栏（`ChatComposerState` + `ChatView`）
   - **#13**（PR #16 / `dc2f287`）：Android 原生「扫一扫」与扫码授权登录（`QrScanActivity`、`QrDecoder`、`QrLoginContract`）
   - **#14**（PR #17 / `812d545`）：Windows 桌面端「扫码登录」页签与双角色自动落盘
2. **双端版本号核查（#19 / `72f333b`）**：
   - `android/AndroidManifest.xml`：`android:versionCode="6"`、`android:versionName="2.0.0"`
   - `desktop/updater.go`：`Version = "2.0.0"`
   - `desktop/build.ps1`：默认 `-Version = "2.0.0"`
   - `desktop/winres/winres.json`：`file_version` / `product_version` / `FileVersion` / `ProductVersion` 均为 `2.0.0.0`

---

## 二、全量自动化回归与静态审查（基线 `72f333b`）

| 检查项目 | 执行命令 / 检查范围 | 实测结果 |
| :--- | :--- | :--- |
| GitHub Actions `main` CI | Workflow `CI`（Run ID `47321540191`，SHA `72f333b`） | `completed / success` |
| 零 `WebView` 检查 | `Select-String -Path android/src/cn/aibbm/webchat/*.java -Pattern "WebView\|webkit\.Web"` | **0 处匹配**（PASS） |
| 密钥与阿里云短信红线 | `git ls-files '*.jks' '*.keystore' '*.pfx' '*.p12' '*.pem' '*.key'`；扫描 `android/src/cn/aibbm/webchat/*.java` 与 `desktop/*.go` | **0 个密钥文件**、**0 处阿里云密钥/直连调用**（PASS） |
| Windows 桌面端静态检查 | `desktop/` 下执行 `go vet ./...` | 退出码 `0`（PASS） |
| Windows 桌面端单元测试 | `desktop/` 下执行 `go test -v -count=1 ./...`（含 #6/#14 用例 `TestSetupServerQrLoginAdminAndUser`、`TestListenerAdminModeXAdminSessionAndExpired` 等） | **14/14 PASS**（`0.036s`） |
| Windows 桌面端本地构建 | `.\desktop\build.ps1`（默认 `v2.0.0`） | 退出码 `0`；产出 `jianqiao-desktop.exe`（7,454,208 bytes），`FileVersion=2.0.0`、`ProductVersion=2.0.0`、`--version` 输出 `2.0.0` |
| Android 本地构建与清单 | `.\android\build.ps1 -AllowDebugKeystore` 与 `aapt2 dump badging` | 退出码 `0`；产出 `jianqiao-android.apk`（127,931 bytes），`package: name='cn.aibbm.webchat' versionCode='6' versionName='2.0.0'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`apksigner` v2/v3 通过 |
| Android 纯 Java 契约断言 | 基于 `72f333b` 编译并运行临时 QA Java 回归测试（覆盖 `Models`、`ApiClient`、`ChatComposerState`、`DocFormat`、`QrLoginContract.parseQrLoginId`） | **39/39 assertions PASS**（仓库未内置独立 Java 单测文件，该验证由临时沙箱夹具完成，未污染仓库） |

---

## 三、现网 `https://chat.aibbm.cn` 非破坏性契约核验

所有探测均为只读或非法参数校验（未发送真实短信，未创建/修改业务会话）：

| 服务端能力 / 接口 | 实测响应 | 核验结论 |
| :--- | :--- | :--- |
| `GET /api/client/version?platform=android` | HTTP 200：`{"version_code":5,"version_name":"1.3.0",...,"min_supported_code":1}` | 当前线上仍指向 `1.3.0`（code 5），待发版后同步红中更新至 `2.0.0`（code 6） |
| `GET /api/admin/me`（未登录） | HTTP 200：`{"authenticated":false}` | 匹配原生启动鉴权校验（#4） |
| `GET /api/users/me`（未登录） | HTTP 200：`{"authenticated":false}` | 匹配原生启动鉴权校验（#4） |
| `GET /api/admin/rooms?include_archived=0`（未登录） | HTTP 401：`{"error":"请先登录管理后台","ok":false}` | 鉴权拦截正常（`#IL0EIP`） |
| `POST /api/admin/rooms/read`（未登录） | HTTP 401：`{"error":"请先登录管理后台","ok":false}` | 鉴权拦截正常（`#IL0EIP`） |
| `POST /api/users/identify`（旧直登入口） | HTTP 400：`{"code":"SMS_CODE_REQUIRED","error":"请输入短信验证码","ok":false}` | 旧免密入口已封堵（`#IL0G3Q` / #5） |
| `POST /api/users/sms/send`（非法手机号 `123`） | HTTP 400：`{"code":"INVALID_PHONE","error":"手机号格式不正确，请输入 11 位中国大陆手机号","ok":false}` | 符合 #5 / #6 契约 |
| `POST /api/users/sms/login`（非法手机号 `123`） | HTTP 400：`{"code":"INVALID_PHONE","error":"手机号格式不正确，请输入 11 位中国大陆手机号","ok":false}` | 符合 #5 / #6 契约 |
| `POST /api/auth/qr/scan`（未登录） | HTTP 401：`{"code":"UNAUTHORIZED","error":"请先在手机端登录舰桥账号","ok":false}` | 符合 `#IL0GD9` / #13 契约 |
| `POST /api/auth/qr/confirm`（未登录） | HTTP 401：`{"code":"UNAUTHORIZED","error":"请先在手机端登录舰桥账号","ok":false}` | 符合 `#IL0GD9` / #13 契约 |
| `GET /api/auth/qr/status?qr_id=nonexistent&poll_secret=bad` | HTTP 404：`{"code":"QR_NOT_FOUND","error":"二维码不存在","ok":false}` | 符合 `#IL0GD9` / #14 契约 |
| `GET /app` | HTTP 200（`23,301 bytes`） | 网页端入口可正常访问 |

---

## 四、GitHub Release `v2.0.0` 发布与 6 项产物及签名核验

- **触发流水线**：`gh workflow run release.yml --repo AI-BBM/jianqiao -f version=2.0.0`（最终清流 Run ID `47322233393`，基于 `main` `72f333b`，状态 `completed / success`，耗时 `1m11s`）。
- **已下载全量 6 个产物至本地逐一校验（`gh release download v2.0.0`）**：

| 产物文件名 | 实测大小 | SHA-256 校验值（与 `SHA256SUMS.txt` / JSON 一致） | 专项核验结果 |
| :--- | :--- | :--- | :--- |
| `jianqiao-android.apk` | `132,033 bytes` | `17a3ff030f0dc166473285da47e849180fac5633450c09630e7deb08ece4866c` | `apksigner verify` v2/v3 **PASS**；正式签名证书 `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`（证书 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`）；`aapt2` 校验 `package='cn.aibbm.webchat'`、`versionCode='6'`、`versionName='2.0.0'`、`sdkVersion:'26'`、`targetSdkVersion:'34'` |
| `android-version.json` | `464 bytes` | —（Asset digest `615aa646...`） | `"version_code": 6`、`"version_name": "2.0.0"`、`"min_supported_code": 1`、`sha256` 与 APK 实测一致 |
| `jianqiao-desktop.exe` | `7,233,536 bytes` | `3498da9cbad4975244b2f8e28ae3f87e9a32d37de29519006275db868bf18f86` | PE VersionInfo `ProductName=舰桥 (Jianqiao Desktop)`、`FileVersion=2.0.0`、`ProductVersion=2.0.0`；CLI `--version` 输出 `2.0.0`（按 `release.yml` 逻辑未启用 SignPath 时发布开源未签名版） |
| `webchat-desktop.exe` | `7,233,536 bytes` | `3498da9cbad4975244b2f8e28ae3f87e9a32d37de29519006275db868bf18f86` | 与 `jianqiao-desktop.exe` 字节与哈希完全一致（兼容旧版自更新别名） |
| `desktop-version.json` | `446 bytes` | —（Asset digest `54e714f4...`） | `"version": "2.0.0"`、`"min_supported_version": "1.0.0"`、`sha256` 与 EXE 实测一致 |
| `SHA256SUMS.txt` | `260 bytes` | —（Asset digest `9d3a7414...`） | 3 行二进制 SHA-256 与本地 `Get-FileHash` 实测 100% 吻合 |

---

## 五、测试边界说明与发版后续建议（非阻塞）

1. **实机交互测试边界**：本轮自动化验收未持有现网管理员密码且未发送真实短信验证码，亦未在真机安装运行端到端实时消息收发、相机扫码与桌面端托盘联动交互；建议开发/产品/技术负责人交付时按 [`docs/test/TEST_CASES.md`](./TEST_CASES.md) 抽检一轮真机扫码登录与收发主流程。
2. **服务端 `/api/client/version` 同步提醒**：当前 `https://chat.aibbm.cn/api/client/version?platform=android` 仍返回 `version_code: 5`（`1.3.0`），请同步服务端团队将客户端更新配置更新至 `v2.0.0`（`version_code: 6`、`sha256: 17a3ff030f0dc166473285da47e849180fac5633450c09630e7deb08ece4866c` 及对应下载链接）。
3. **非阻塞代码观察**：
   - `.github/workflows/ci.yml` 中 Windows 构建步骤当前仍显式传入 `-Version "1.3.0"`，不影响 `release.yml`（按触发参数 `2.0.0` 构建），建议后续顺手统一改为 `2.0.0` 或读取默认参数。
   - `BootReceiver.onReceive` 目前仅检查 `CookieManager` 中的会话 Cookie，建议后续改为调用 `ApiClient.hasAnySession(context)` 以同时覆盖仅存于 `SharedPreferences` 的会话令牌。
