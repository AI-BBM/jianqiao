# 舰桥（Jianqiao）v2.1.0 统一登录回归测试与发版验收报告

- **关联 Issue**：[Issue #26](https://github.com/AI-BBM/jianqiao/issues/26)（覆盖 [Issue #23](https://github.com/AI-BBM/jianqiao/issues/23) / [PR #25](https://github.com/AI-BBM/jianqiao/pull/25)、[Issue #24](https://github.com/AI-BBM/jianqiao/issues/24) / [PR #27](https://github.com/AI-BBM/jianqiao/pull/27)）
- **发布基线提交**：`1c3b278dba18b02f922728a0340957e912bf2bb3`（`main`）
- **测试用例库**：[`docs/test/TEST_CASES.md`](./TEST_CASES.md)（33 条可追溯用例，含本次新增 `TC-AUTH-05~06` 与 `TC-DESK-07~08`）
- **正式 Release 页面**：[https://github.com/AI-BBM/jianqiao/releases/tag/v2.1.0](https://github.com/AI-BBM/jianqiao/releases/tag/v2.1.0)
- **执行日期**：2026-12-04
- **验收结论**：**通过（可对外交付）** —— 基于 `main`（`1c3b278`）已完成双端统一无密码登录静态审查、Windows 桌面端 15/15 单元测试与打包、Android 43 项纯 Java 契约断言与本地构建、现网 `#IL0GOD` 非破坏性契约核验、`Release v2.1.0` 正式发布及全部 6 项产物与 Android 正式签名证书核验，结果全绿一致。

---

## 一、统一登录改造核查与测试用例更新（#23 / #24）

已在 [`docs/test/TEST_CASES.md`](./TEST_CASES.md) 同步新增 `TC-AUTH-05`~`06`（#23）与 `TC-DESK-07`~`08`（#24），全库共 33 条可追溯用例，并确认代码实现与验收标准一致：

1. **Android 统一登录与版本升级（#23 / PR #25 / `b0c54b5`）**：
   - `LoginView` 彻底移除「客户 / 管理员」Tab 切换、坐席名称框与管理员密码输入框，仅保留单一「手机号 + 6 位短信验证码」登录表单及「手机号验证码登录，系统将自动识别您的身份」引导。
   - `Models.parseSmsLoginResult` 解析服务端 `role`（缺省兼容 `"user"`）及 `staff_name` / `phone_masked` / `user` / `rooms`；`ApiClient.userSmsLogin` 根据 `parsed.isAdminRole()` 互斥写入 `X-Admin-Session` 或 `X-User-Session` 并清理对端旧会话。
   - `android/AndroidManifest.xml`：`android:versionCode="7"`、`android:versionName="2.1.0"`。
2. **Windows 桌面端统一设置页与版本升级（#24 / PR #27 / `1c3b278`）**：
   - `desktop/setup_ui.go` 移除「团队全部项目（管理员密码）」独立 Tab 与 `adminPwd` 密码输入框，统一保留「手机扫码登录（推荐）」「手机号验证码登录（自动识别管理员或客户身份）」「单群永久 URL（兼容）」。
   - `handleSmsLogin` 按服务端 `role`（`"admin"` / `"user"`）自动落盘 `ModeAdmin` / `ModeUser` 并清空对端旧令牌，前端响应绝不暴露原始 `session_token`；`desktop/sse.go` 兼容存量 `admin_password` 配置。
   - `desktop/updater.go`（`Version = "2.1.0"`）、`desktop/build.ps1`（默认 `2.1.0`）、`desktop/winres/winres.json`（`2.1.0.0`）同步升级。

---

## 二、全量自动化回归与静态审查（基线 `1c3b278`）

| 检查项目 | 执行命令 / 检查范围 | 实测结果 |
| :--- | :--- | :--- |
| GitHub Actions `main` CI | Workflow `CI`（Run ID `47326856229`，SHA `1c3b278`） | `completed / success` |
| 零 `WebView` 检查 | `Select-String -Path android/src/cn/aibbm/webchat/*.java -Pattern "WebView\|webkit\.Web"` | **0 处匹配**（PASS） |
| 密钥与阿里云短信红线 | `git ls-files '*.jks' '*.keystore' '*.pfx' '*.p12' '*.pem' '*.key'`；扫描 `android/src/cn/aibbm/webchat/*.java` 与 `desktop/*.go` | **0 个密钥文件**、**0 处阿里云密钥/直连调用**（PASS） |
| Windows 桌面端静态检查 | `desktop/` 下执行 `go vet ./...` | 退出码 `0`（PASS） |
| Windows 桌面端单元测试 | `desktop/` 下执行 `go test -v -count=1 ./...`（含新增 `TestSetupServerSmsLoginAdminRoleAndSessionIsolation` 与升级版 `TestDesktopBrandJianqiaoAndVersion`） | **15/15 PASS**（`0.033s`） |
| Windows 桌面端本地构建 | `.\desktop\build.ps1`（默认 `v2.1.0`） | 退出码 `0`；产出 `jianqiao-desktop.exe`（7,452,672 bytes），`FileVersion=2.1.0`、`ProductVersion=2.1.0`、`--version` 输出 `2.1.0` |
| Android 本地构建与清单 | `.\android\build.ps1 -AllowDebugKeystore` 与 `aapt2 dump badging` | 退出码 `0`；产出 `jianqiao-android.apk`（127,931 bytes），`package: name='cn.aibbm.webchat' versionCode='7' versionName='2.1.0'`、`sdkVersion:'26'`、`targetSdkVersion:'34'`、`apksigner` v2/v3 通过 |
| Android 纯 Java 契约断言 | 基于 `1c3b278` 编译并运行临时 QA Java 回归测试（覆盖 `Models.SmsLoginResult.isAdminRole`、`Models`、`ApiClient`、`ChatComposerState`、`DocFormat`、`QrLoginContract.parseQrLoginId`） | **43/43 assertions PASS**（临时沙箱夹具运行，未向仓库写入冗余文件） |

---

## 三、现网 `https://chat.aibbm.cn` 非破坏性契约核验（含 `#IL0GOD`）

所有探测均为只读或非法参数校验（未发送真实短信，未修改业务会话）：

| 服务端能力 / 接口 | 实测响应 | 核验结论 |
| :--- | :--- | :--- |
| `GET /api/client/version?platform=android` | HTTP 200：`{"version_code":6,"version_name":"2.0.0",...,"min_supported_code":1}` | 当前线上指向 `v2.0.0`，待发版后同步红中刷新至 `v2.1.0`（`version_code: 7`） |
| `POST /api/users/sms/send`（非法手机号 `123`） | HTTP 400：`{"code":"INVALID_PHONE","error":"手机号格式不正确，请输入 11 位中国大陆手机号","ok":false}` | 校验正常 |
| `POST /api/users/sms/login`（非法手机号 `123`） | HTTP 400：`{"code":"INVALID_PHONE","error":"手机号格式不正确，请输入 11 位中国大陆手机号","ok":false}` | 校验正常 |
| `POST /api/auth/sms/send`（`#IL0GOD` 新别名，非法手机号 `123`） | HTTP 400：`{"code":"INVALID_PHONE","error":"手机号格式不正确，请输入 11 位中国大陆手机号","ok":false}` | 确认 `#IL0GOD` 统一短信发送别名已上线 |
| `POST /api/auth/sms/login`（`#IL0GOD` 新别名，非法手机号 `123`） | HTTP 400：`{"code":"INVALID_PHONE","error":"手机号格式不正确，请输入 11 位中国大陆手机号","ok":false}` | 确认 `#IL0GOD` 统一短信登录别名已上线 |
| `POST /api/users/identify`（旧免密直登） | HTTP 400：`{"code":"SMS_CODE_REQUIRED","error":"请输入短信验证码","ok":false}` | 旧免密直登保持封堵 |
| `GET /api/admin/me` & `GET /api/users/me` | HTTP 200：`{"authenticated":false}` | 鉴权校验正常 |
| `GET /api/admin/rooms?include_archived=0` & `POST /api/admin/rooms/read` | HTTP 401：`{"error":"请先登录管理后台","ok":false}` | 未登录拦截正常 |
| `POST /api/auth/qr/scan` & `POST /api/auth/qr/confirm` | HTTP 401：`{"code":"UNAUTHORIZED","error":"请先在手机端登录舰桥账号","ok":false}` | `#IL0GD9` 扫码鉴权正常 |
| `GET /api/auth/qr/status?qr_id=nonexistent&poll_secret=bad` | HTTP 404：`{"code":"QR_NOT_FOUND","error":"二维码不存在","ok":false}` | `#IL0GD9` 轮询校验正常 |
| `GET /app` | HTTP 200 | 网页端入口可用 |

---

## 四、GitHub Release `v2.1.0` 发布与 6 项产物及签名核验

- **触发流水线**：`gh workflow run release.yml --repo AI-BBM/jianqiao -f version=2.1.0`（Workflow `Release` Run ID `47327091521`，基于 `main` `1c3b278`，状态 `completed / success`，耗时 `1m9s`）。
- **已下载全量 6 个产物至本地逐一校验（`gh release download v2.1.0`）**：

| 产物文件名 | 实测大小 | SHA-256 校验值（与 `SHA256SUMS.txt` / JSON 一致） | 下载链接与专项核验 |
| :--- | :--- | :--- | :--- |
| `jianqiao-android.apk` | `132,033 bytes` | `3eef28c94aab0e945d3cfa6a3ca2314b9618788cbbced0d81aef3c9b05286dd7` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.1.0/jianqiao-android.apk)；`apksigner` v2/v3 **PASS**（证书 `CN=Jianqiao, OU=AI-BBM, O=AI-BBM, L=Hangzhou, ST=Zhejiang, C=CN`，证书 SHA-256 `e85df44e34e5822c0dbd86a35b39ddc969f8c99eea583c06be38afe8107f251d`）；`aapt2` 确认 `cn.aibbm.webchat`、`versionCode='7'`、`versionName='2.1.0'`、`sdkVersion:'26'`、`targetSdkVersion:'34'` |
| `android-version.json` | `438 bytes` | —（Asset digest `1dc6a315...`） | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.1.0/android-version.json)；`"version_code": 7`、`"version_name": "2.1.0"`、`"min_supported_code": 1`、`sha256` 与 APK 实测一致 |
| `jianqiao-desktop.exe` | `7,237,632 bytes` | `b7ef64fb6692d3d5ed1bb8837671805406eddbf08db69f68674ba884aa183134` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.1.0/jianqiao-desktop.exe)；PE VersionInfo `ProductName=舰桥 (Jianqiao Desktop)`、`FileVersion=2.1.0`、`ProductVersion=2.1.0`；CLI `--version` 输出 `2.1.0` |
| `webchat-desktop.exe` | `7,237,632 bytes` | `b7ef64fb6692d3d5ed1bb8837671805406eddbf08db69f68674ba884aa183134` | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.1.0/webchat-desktop.exe)；与 `jianqiao-desktop.exe` 完全一致（兼容旧版更新别名） |
| `desktop-version.json` | `420 bytes` | —（Asset digest `7b3fc93f...`） | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.1.0/desktop-version.json)；`"version": "2.1.0"`、`"min_supported_version": "1.0.0"`、`sha256` 与 EXE 实测一致 |
| `SHA256SUMS.txt` | `260 bytes` | —（Asset digest `dcd212d4...`） | [下载链接](https://github.com/AI-BBM/jianqiao/releases/download/v2.1.0/SHA256SUMS.txt)；3 行二进制哈希与本地实测 100% 吻合 |

---

## 五、测试边界说明与后续同步

1. **实机交互测试边界**：本轮自动化验收未持有真实管理员白名单/客户短信验证码并实际登录现网会话；建议交付发版时使用管理员白名单手机号与普通客户手机号分别在真机与 Windows 桌面端完成一轮验证码登录自动识别角色的端到端冒烟验证。
2. **服务端版本清单刷新**：请同步红中将 OSS 同步产物与 `https://chat.aibbm.cn/api/client/version` 刷新为 `v2.1.0`（Android `version_code: 7`、`sha256: 3eef28c94aab0e945d3cfa6a3ca2314b9618788cbbced0d81aef3c9b05286dd7`；Desktop `version: "2.1.0"`、`sha256: b7ef64fb6692d3d5ed1bb8837671805406eddbf08db69f68674ba884aa183134`）。
