# 剑桥项目（jianqiao）客户端验收测试用例库

> 单一事实来源：`docs/test/TEST_CASES.md`
> 适用范围：
> - Android 原生客户端重构（[Issue #4](https://github.com/AI-BBM/jianqiao/issues/4)）、应用内原生文档与媒体浏览器（[Issue #3](https://github.com/AI-BBM/jianqiao/issues/3)）、客户短信验证码登录升级（[Issue #5](https://github.com/AI-BBM/jianqiao/issues/5)）、微信风格极简聊天输入栏（[Issue #12](https://github.com/AI-BBM/jianqiao/issues/12)）、原生扫一扫与扫码授权登录（[Issue #13](https://github.com/AI-BBM/jianqiao/issues/13)）、统一手机号验证码登录自动识别角色（[Issue #23](https://github.com/AI-BBM/jianqiao/issues/23)）、点图崩溃修复与 1:1 网页端视觉精修/找回配置页（[Issue #29](https://github.com/AI-BBM/jianqiao/issues/29)）、标准 Gradle + Kotlin 工程迁移与 Markwon 原生 Markdown 渲染及列表预览打磨（[Issue #37](https://github.com/AI-BBM/jianqiao/issues/37)）、聊天发送与贴底态自动滚至真实底部及摘要行内标题清理（[Issue #41](https://github.com/AI-BBM/jianqiao/issues/41)）、聊天气泡双侧头像与 `@` 选人/胶囊高亮（[Issue #48](https://github.com/AI-BBM/jianqiao/issues/48)）、微信风格居中 3 行可折叠系统通知（[Issue #52](https://github.com/AI-BBM/jianqiao/issues/52) / [PR #54](https://github.com/AI-BBM/jianqiao/pull/54)）、`v2.4.2` 极简弹窗登录引导与普通用户单项目直进聊天页（[Issue #56](https://github.com/AI-BBM/jianqiao/issues/56) / [PR #57](https://github.com/AI-BBM/jianqiao/pull/57)）、`v2.4.3` 后台常驻保活加固、断网瞬间重连与小米等厂商保活引导（[Issue #65](https://github.com/AI-BBM/jianqiao/issues/65) / [PR #66](https://github.com/AI-BBM/jianqiao/pull/66)）、`v2.4.4` 移除「常用/不常用」与微信式多会话有序置顶及新消息实时上浮（[Issue #74](https://github.com/AI-BBM/jianqiao/issues/74) / [PR #75](https://github.com/AI-BBM/jianqiao/pull/75)）、`v2.4.5` 长按会话置顶/取消置顶标准双按钮确认弹窗升级（[Issue #79](https://github.com/AI-BBM/jianqiao/issues/79) / [PR #80](https://github.com/AI-BBM/jianqiao/pull/80)）、`v2.4.6` 相册级 4096px + `BitmapRegionDecoder` 高清查看大图与 Markdown 宽表格原生横向滚动（[Issue #83](https://github.com/AI-BBM/jianqiao/issues/83) / [PR #84](https://github.com/AI-BBM/jianqiao/pull/84)）、`v2.4.7` 全屏看表自动横屏、极简悬浮返回与全应用竖屏锁定（[Issue #91](https://github.com/AI-BBM/jianqiao/issues/91) / [PR #92](https://github.com/AI-BBM/jianqiao/pull/92)）、`v2.4.8` 应用内原生视频硬解播放器（[Issue #99](https://github.com/AI-BBM/jianqiao/issues/99) / [PR #100](https://github.com/AI-BBM/jianqiao/pull/100)）、`v2.4.9` 消息气泡与文件卡片宽度扩展贴近屏幕右侧边缘（[Issue #103](https://github.com/AI-BBM/jianqiao/issues/103) / [PR #104](https://github.com/AI-BBM/jianqiao/pull/104)）、`v2.4.10` 视频/附件系统分享转发微信与保存到系统相册（[Issue #107](https://github.com/AI-BBM/jianqiao/issues/107) / [PR #108](https://github.com/AI-BBM/jianqiao/pull/108)），及 **`v2.4.11` 聊天室成员与在线/离线人数实时展示**（[Issue #110](https://github.com/AI-BBM/jianqiao/issues/110) / [PR #111](https://github.com/AI-BBM/jianqiao/pull/111)）、`v2.5.0` 工信部备案正式包名 **`cn.aibbm.jianqiao`** 独立迁移（[Issue #115](https://github.com/AI-BBM/jianqiao/issues/115) / [PR #116](https://github.com/AI-BBM/jianqiao/pull/116)），以及 **`v2.5.1` 扫一扫 `TextureView` CenterCrop 零变形预览、点击对焦/手电筒与工业级 `ZXing` 抗摩尔纹秒扫升级**（[Issue #118](https://github.com/AI-BBM/jianqiao/issues/118) / [PR #119](https://github.com/AI-BBM/jianqiao/pull/119)），以及 **`v2.5.2` 外部系统分享接收（「发送到舰桥」单/多文件、文本与 `content://` 用其他应用打开）**（[Issue #122](https://github.com/AI-BBM/jianqiao/issues/122) / [PR #123](https://github.com/AI-BBM/jianqiao/pull/123)），以及 **`v2.5.3` 微信式乐观发送与本地 SQLite 缓存 `after_id` 增量同步**（[Issue #126](https://github.com/AI-BBM/jianqiao/issues/126) / [PR #127](https://github.com/AI-BBM/jianqiao/pull/127)），以及 **`v2.5.4` 应用内与跨端消除未读后系统通知栏自动同步清除及保活隔离**（[Issue #130](https://github.com/AI-BBM/jianqiao/issues/130) / [PR #131](https://github.com/AI-BBM/jianqiao/pull/131)），以及 **`v2.5.6` 纯原生轻量 Excel（`.xlsx` / `.csv`）表格应用内浏览**（[Issue #142](https://github.com/AI-BBM/jianqiao/issues/142) / [PR #143](https://github.com/AI-BBM/jianqiao/pull/143)），以及 **`v2.5.7` 聊天「＋」面板拆分「相册」与「拍摄」独立入口、相册多选按序发送与独立高清拍照**（[Issue #150](https://github.com/AI-BBM/jianqiao/issues/150) / [PR #151](https://github.com/AI-BBM/jianqiao/pull/151)），以及 **`v2.5.8` 原生交互式选择题卡片（单/多选/默认以上都不选，复用底栏＋变发送）**（[Issue #157](https://github.com/AI-BBM/jianqiao/issues/157) / [PR #159](https://github.com/AI-BBM/jianqiao/pull/159)），以及 **`v2.5.9` 全平台写实「舰桥宇宙飞船」新 Logo 焕新（含自适应图标与纯白通知图标保留）**（[Issue #162](https://github.com/AI-BBM/jianqiao/issues/162) / [PR #163](https://github.com/AI-BBM/jianqiao/pull/163)），以及 **`v2.5.11` 根治相册选图 `REQ_PICK_IMAGE_MULTI` 请求码撞号失效热修复（`1006` 零碰撞与反射契约单测）**（[Issue #169](https://github.com/AI-BBM/jianqiao/issues/169) / [PR #171](https://github.com/AI-BBM/jianqiao/pull/171)），**`v2.5.12` 管理员专属消息级「已读 / 未读」回执与名单明细**（[Issue #201](https://github.com/AI-BBM/jianqiao/issues/201) / [PR #203](https://github.com/AI-BBM/jianqiao/pull/203)），**`v2.5.13` 方案 C 管理员视角「项目助手已读」回执与同消息多题选择题卡片防覆盖修复**（[Issue #224](https://github.com/AI-BBM/jianqiao/issues/224) / [PR #225](https://github.com/AI-BBM/jianqiao/pull/225)），**`v2.5.14` 系统消息彻底静默（零未读红点、零闪动、零推送，保留现有未读预览）**（[Issue #228](https://github.com/AI-BBM/jianqiao/issues/228) / [PR #229](https://github.com/AI-BBM/jianqiao/pull/229)），以及 **`v2.5.15` 管理员「隐身模式（`visibility="admin_only"`）」与「单条消息删除 + `message_deleted` 缓存同步抹除」**（[Issue #232](https://github.com/AI-BBM/jianqiao/issues/232) / [PR #233](https://github.com/AI-BBM/jianqiao/pull/233)），以及 **`v2.5.16` 管理员成员列表实时在线多端与最后离线端类型展示（`X-Jianqiao-Client: android` / `?client=android`）**（[Issue #236](https://github.com/AI-BBM/jianqiao/issues/236) / [PR #237](https://github.com/AI-BBM/jianqiao/pull/237)），以及 **`v2.5.17` 全部附件客户端预签名直传 OSS（`presign -> PUT -> commit`）与 302 跳转下载跨站鉴权头剥离加固**（[Issue #252](https://github.com/AI-BBM/jianqiao/issues/252) / [PR #253](https://github.com/AI-BBM/jianqiao/pull/253)）
> - Windows 桌面端历史 Go 托盘客户手机验证码登录模式（[Issue #6](https://github.com/AI-BBM/jianqiao/issues/6)）、手机扫码登录模式（[Issue #14](https://github.com/AI-BBM/jianqiao/issues/14)）、统一无密码登录设置页升级（[Issue #24](https://github.com/AI-BBM/jianqiao/issues/24)）、单实例进程互斥/单窗口防抖复用加固（[Issue #34](https://github.com/AI-BBM/jianqiao/issues/34)）、`v2.4.0` 全新 Electron 独立桌面应用迁移（[Issue #44](https://github.com/AI-BBM/jianqiao/issues/44) / [PR #46](https://github.com/AI-BBM/jianqiao/pull/46)）、**`v2.4.1` 标准 NSIS 一键安装器（根治沙箱 ACL 崩溃与双开挂起）与微信 PC 风紧凑登录小窗升级**（[Issue #49](https://github.com/AI-BBM/jianqiao/issues/49) / [PR #53](https://github.com/AI-BBM/jianqiao/pull/53)）、**`v2.5.5` 全局 `Alt+A` 微信同款截图与标注**（[Issue #138](https://github.com/AI-BBM/jianqiao/issues/138) / [PR #139](https://github.com/AI-BBM/jianqiao/pull/139)）、**`v2.5.9` 写实「舰桥宇宙飞船」多尺寸圆角 `.ico` 新 Logo 换装**（[Issue #162](https://github.com/AI-BBM/jianqiao/issues/162) / [PR #163](https://github.com/AI-BBM/jianqiao/pull/163)）、**`v2.5.10` 根治 SPA 加载期登录窄窗误撑宽屏与强化 `Alt+A` 截图剪贴板验真重试及全局贴图**（[Issue #166](https://github.com/AI-BBM/jianqiao/issues/166) / [PR #167](https://github.com/AI-BBM/jianqiao/pull/167)）、**`v2.5.12` 分级本地磁盘媒体缓存（聊天图片全自动缓存与普通文件严格按需下载缓存）**（[Issue #174](https://github.com/AI-BBM/jianqiao/issues/174) / [PR #175](https://github.com/AI-BBM/jianqiao/pull/175)）、**`v2.5.13` 取消桌面右下角 Toast 弹窗改微信同款系统托盘与任务栏图标闪动提醒**（[Issue #178](https://github.com/AI-BBM/jianqiao/issues/178) / [PR #179](https://github.com/AI-BBM/jianqiao/pull/179)），以及 **`v2.5.14` 桌面端自动更新全链路重构（防隐藏模态锁死、后台静默预下载与 SHA-256 复用、`cmd.exe /d /c` 延迟无锁静默覆盖安装及自启双保险）**（[Issue #190](https://github.com/AI-BBM/jianqiao/issues/190) / [PR #191](https://github.com/AI-BBM/jianqiao/pull/191)），以及 **`v2.5.20` 原生独立顶层视频播放窗口与全局安全置顶控制**（[Issue #240](https://github.com/AI-BBM/jianqiao/issues/240) / [PR #241](https://github.com/AI-BBM/jianqiao/pull/241)），以及 **`v2.5.21` 彻底废弃 `.cmd` / `tasklist | find` 管道改用无头隐藏 PowerShell 5.1 `Wait-Process` 自更新（根治自更新弹出黑窗 `find` 挂死 Bug）**（[Issue #244](https://github.com/AI-BBM/jianqiao/issues/244) / [PR #245](https://github.com/AI-BBM/jianqiao/pull/245)），以及 **`v2.5.22` 独立视频窗口导航漂移回正、标题防劫持、同源非视频静默拦截与 `fullscreen` 权限放行加固**（[Issue #248](https://github.com/AI-BBM/jianqiao/issues/248) / [PR #249](https://github.com/AI-BBM/jianqiao/pull/249)）
> - Web 独立前端工程：**全新独立 Vue 3 + Vite 网页端 `web/`**（[Issue #59](https://github.com/AI-BBM/jianqiao/issues/59) / [PR #60](https://github.com/AI-BBM/jianqiao/pull/60)、路由修复 [Issue #62](https://github.com/AI-BBM/jianqiao/issues/62) / [PR #63](https://github.com/AI-BBM/jianqiao/pull/63)、1:1 原版视觉还原 [Issue #67](https://github.com/AI-BBM/jianqiao/issues/67) / [PR #69](https://github.com/AI-BBM/jianqiao/pull/69)、微信式多会话置顶排序 [Issue #71](https://github.com/AI-BBM/jianqiao/issues/71) / [PR #72](https://github.com/AI-BBM/jianqiao/pull/72)、官方网站与四端下载上手指南页面 [Issue #87](https://github.com/AI-BBM/jianqiao/issues/87) / [PR #88](https://github.com/AI-BBM/jianqiao/pull/88)、新消息贴底自动吸附滚动修复 [Issue #95](https://github.com/AI-BBM/jianqiao/issues/95) / [PR #96](https://github.com/AI-BBM/jianqiao/pull/96)、聊天室成员与在线/离线人数实时展示 [Issue #110](https://github.com/AI-BBM/jianqiao/issues/110) / [PR #111](https://github.com/AI-BBM/jianqiao/pull/111)，聊天室首屏最新 30 条与上滚自动分批加载优化 [Issue #134](https://github.com/AI-BBM/jianqiao/issues/134) / [PR #135](https://github.com/AI-BBM/jianqiao/pull/135)，**网页版 Emoji 彩色字体兜底与管理员专属复制聊天室 URL [Issue #145](https://github.com/AI-BBM/jianqiao/issues/145) / [PR #147](https://github.com/AI-BBM/jianqiao/pull/147)**、**聊天室交互式选择题卡片 [Issue #154](https://github.com/AI-BBM/jianqiao/issues/154) / [PR #155](https://github.com/AI-BBM/jianqiao/pull/155)**、**全平台写实「舰桥宇宙飞船」品牌 Logo 焕新 [Issue #162](https://github.com/AI-BBM/jianqiao/issues/162) / [PR #163](https://github.com/AI-BBM/jianqiao/pull/163)**、**桌面端登录/退出窗口模式联动与聊天室任意位置 `Ctrl+V` 无感贴图加固 [Issue #166](https://github.com/AI-BBM/jianqiao/issues/166) / [PR #167](https://github.com/AI-BBM/jianqiao/pull/167)**、**聊天记录账号隔离 IndexedDB 本地缓存、`after_id` 增量同步、上滑优先读本地与桌面端媒体缓存联动 [Issue #174](https://github.com/AI-BBM/jianqiao/issues/174) / [PR #175](https://github.com/AI-BBM/jianqiao/pull/175)**、**桌面端无 Toast 改图标闪动分流与设置页文案适配 [Issue #178](https://github.com/AI-BBM/jianqiao/issues/178) / [PR #179](https://github.com/AI-BBM/jianqiao/pull/179)**、**Web 端全宽铺满、去最外层滚动条、消息区 `92%` 加宽与 Markdown 宽表格不断字优化 [Issue #182](https://github.com/AI-BBM/jianqiao/issues/182) / [PR #183](https://github.com/AI-BBM/jianqiao/pull/183)**、**桌面端左侧会话列表分隔边拖动调宽、持久化、双击重置与右侧自适应占满 [Issue #185](https://github.com/AI-BBM/jianqiao/issues/185) / [PR #187](https://github.com/AI-BBM/jianqiao/pull/187)**，及 **桌面端设置页真实版本号/检查更新与顶部自动更新进度/重启横幅联动 [Issue #190](https://github.com/AI-BBM/jianqiao/issues/190) / [PR #191](https://github.com/AI-BBM/jianqiao/pull/191)**）、**大文件上传超限（200MB 动态上限）前置校验与 HTTP 413 明确中文提示 [Issue #194](https://github.com/AI-BBM/jianqiao/issues/194) / [PR #195](https://github.com/AI-BBM/jianqiao/pull/195)**、**非强制客户端安装温柔引导条与 7 天免打扰 [Issue #198](https://github.com/AI-BBM/jianqiao/issues/198) / [PR #199](https://github.com/AI-BBM/jianqiao/pull/199)**、**管理员专属消息级「已读 / 未读」回执与实时名单明细 [Issue #201](https://github.com/AI-BBM/jianqiao/issues/201) / [PR #203](https://github.com/AI-BBM/jianqiao/pull/203)**，以及 **文件与图片上传即时消息气泡、XHR 实时进度条、取消与失败一键重试 [Issue #206](https://github.com/AI-BBM/jianqiao/issues/206) / [PR #207](https://github.com/AI-BBM/jianqiao/pull/207)**、**Web/桌面端界面新版本自动感知与空闲无感热刷新 [Issue #210](https://github.com/AI-BBM/jianqiao/issues/210) / [PR #211](https://github.com/AI-BBM/jianqiao/pull/211)**、**Web/桌面端大文件 OSS 预签名直传 Direct-to-OSS Presigned PUT 与自动无感降级 [Issue #213](https://github.com/AI-BBM/jianqiao/issues/213) / [PR #214](https://github.com/AI-BBM/jianqiao/pull/214)**，**断网冷启动离线浏览本地历史记录与已缓存媒体（同源 Service Worker + 离线只读态 + 联网自动重连）[Issue #218](https://github.com/AI-BBM/jianqiao/issues/218) / [PR #219](https://github.com/AI-BBM/jianqiao/pull/219)**、**同消息多张选择题卡片作答互不覆盖与合并提交 [Issue #221](https://github.com/AI-BBM/jianqiao/issues/221) / [PR #222](https://github.com/AI-BBM/jianqiao/pull/222)**，**方案 C 管理员视角「项目助手已读」回执与实时名单明细 [Issue #224](https://github.com/AI-BBM/jianqiao/issues/224) / [PR #225](https://github.com/AI-BBM/jianqiao/pull/225)**，**系统消息彻底静默（零未读红点、零闪动/弹窗推送、不覆盖真实未读预览、上翻不误弹 `↓ 新消息`）[Issue #228](https://github.com/AI-BBM/jianqiao/issues/228) / [PR #229](https://github.com/AI-BBM/jianqiao/pull/229)**，以及 **管理员「隐身模式（`visibility="admin_only"`）」与「单条消息删除 + `message_deleted` 实时同步抹除本地缓存」[Issue #232](https://github.com/AI-BBM/jianqiao/issues/232) / [PR #233](https://github.com/AI-BBM/jianqiao/pull/233)**，以及 **管理员成员列表实时在线多端（`PC EXE` / `安卓端` / `PC 网页` / `手机网页`）与最后离线端类型展示（`X-Jianqiao-Client` / `?client=` 且 OSS 预签名 PUT 零附带）[Issue #236](https://github.com/AI-BBM/jianqiao/issues/236) / [PR #237](https://github.com/AI-BBM/jianqiao/pull/237)**，以及 **Web 端微信风视频封面预览卡、可拖拽缩放独立浮窗与桌面原生视频窗口自动降级（`/app?video_window=1` 零冗余 SSE）[Issue #240](https://github.com/AI-BBM/jianqiao/issues/240) / [PR #241](https://github.com/AI-BBM/jianqiao/pull/241)**，以及 **独立视频窗口冷启动隔离（`router.isReady()` + `resolveAppShellView` 防 `START_LOCATION` 误挂载 `ChatShellApp`、零 SW 注册）、播放 15s 超时看门狗、非阻断加载遮罩、按 `MediaError.code` 精准中文报错与一键本机播放器打开 [Issue #248](https://github.com/AI-BBM/jianqiao/issues/248) / [PR #249](https://github.com/AI-BBM/jianqiao/pull/249)**，兼容标准浏览器与 Electron 桌面端紧凑登录/宽屏主窗切换。
> 约束基线：
> - Android：标准 Gradle 8.7 + AGP + Kotlin + Java 工程（`android/`，`minSdk 26 / targetSdk 34`），零 `WebView`，接入开源原生 `io.noties.markwon`（4.6.2，基于 CommonMark AST，无浏览器内核依赖），须通过 `./gradlew testDebugUnitTest assembleDebug`、`android/build.ps1` 与 CI 检查。
> - Desktop：Windows Electron 独立桌面客户端（`desktop/`，Electron 45 + `electron-builder` NSIS 一键安装器 x64，附带 `build/installer.nsh` 沙箱 ACL 授权与 `scripts/patch-pe-metadata.js`），须通过 `cd desktop && npm ci && npm test` 与 `desktop/build.ps1` 构建验证（含 `assets/jianqiao.ico` 与完整 PE VersionInfo）；历史 `v1.x~v2.3.1` Go 托盘能力归档于 `TC-DESK-01~10`。
> - Web：独立 Vue 3 + Vite SPA 工程（`web/`，`base: '/'`、`assetsDir: 'assets'`，产物输出 `web/dist/` 供 Nginx 托管），须通过 `cd web && npm ci && npm test && npm run build` 与 CI 检查，禁用原始 HTML 渲染以防范 XSS。
> - 安全基线：开源客户端源码严禁包含任何阿里云短信密钥或直连阿里云短信 API，所有验证码发送与校验一律走服务端 `https://chat.aibbm.cn`。

---

## 一、用例总览与需求追踪矩阵

| 用例编号 | 模块 | 关联 Issue | 核心验收点 | 优先级 |
| :--- | :--- | :--- | :--- | :--- |
| TC-AUTH-01 | Android 原生登录与鉴权（v1.x~v2.0 历史） | #4 / #5 | 管理员密码登录、`session_token`（`X-Admin-Session`）、校验与登出（v2.1.0 由 TC-AUTH-05/06 取代） | P0 |
| TC-AUTH-02 | Android 客户短信登录（v2.0 历史） | #4 / #5 | 客户手机号+短信验证码登录（`/api/users/sms/login`）、`X-User-Session`、401 退回与登出（v2.1.0 由 TC-AUTH-05/06 取代） | P0 |
| TC-AUTH-03 | Cookie 与请求头鉴权持久化 | #4 / #5 / #23 | `X-Admin-Session` / `X-User-Session` + Cookie 冷启动免重登及 `ChatPushService` 共享鉴权态 | P0 |
| TC-AUTH-04 | Android 短信发送与风控 | #5 / #23 | `/api/users/sms/send` 倒计时防重连、错误码展示（`400/429/502/503`）与锁定处理 | P0 |
| TC-AUTH-05 | Android 统一短信登录界面 | #23 | 移除客户/管理员 Tab 与管理密码框，单一「手机号+验证码」登录屏与「自动识别身份」引导 | P0 |
| TC-AUTH-06 | Android 自动角色分流与会话隔离 | #23 | `/api/users/sms/login` 按 `role:"admin"\|"user"` 自动写入对应会话并清理对端旧凭证，联动 SSE/扫一扫 | P0 |
| TC-AUTH-07 | Android 极简弹窗引导与单项目直进 | #56 / #57 | `LoginOnboardingPolicy` 判定 `missing_invite`/`invalid_invite` 弹窗补链接、首次登录弹窗补昵称、单项目普通用户直进聊天 | P0 |
| TC-ROOM-01 | 会话列表分区（v2.4.3 前历史） | #4 | 常用 / 不常用会话列表分区及 `last_read_msg_id`、`is_frequent`、`last_sender_*` 展示（v2.4.4 由 `TC-ROOM-06` 取消分类） | P0 |
| TC-ROOM-02 | 未读红点与计数 | #4 | 列表未读小红点、`unread_count`、底栏汇总及 `99+` 展示 | P0 |
| TC-ROOM-03 | 单调已读清零 | #4 | 进入会话触发单调已读上报，未读清零且低 ID 不回退 | P0 |
| TC-ROOM-04 | 对话列表 1:1 网页端视觉与去重 | #29 | 搜索/⊕ 线性图标、三段胶囊 Tab、48dp 双字多色头像、去重发送人前缀、`HH:mm/昨天/MM-dd`、双 Tab 底栏 | P0 |
| TC-ROOM-05 | 列表摘要去 Markdown 与空房隐时间 | #37 / #41 | `MarkdownPreviewFormatter.formatPreview` 剥离语法符、行内 `### ` 与截断孤立 `*`（保留 `#41`/`C#`/`snake_case`）；空房隐时间 | P0 |
| TC-ROOM-06 | 移除常用不常用与微信式多会话有序置顶 | #74 / #75 | 彻底移除「全部/常用/不常用」Tab；长按会话「置顶聊天/取消置顶」，后置顶排在早置顶上面（`[B,A]`）并冷启持久化，普通区新消息排最顶 | P0 |
| TC-ROOM-07 | 长按置顶/取消置顶标准双按钮确认弹窗 | #79 / #80 | 长按会话弹出「置顶聊天 / 取消置顶」标准确认框（含会话名提示、灰色「取消」与加粗微信绿 `#07C160`「确认置顶 / 确认取消」） | P0 |
| TC-CFG-01 | 独立「配置」页与保活管理 | #29 | 底部「配置」Tab 账号卡片、通知/电池保活跳转、版本号/更新、缓存清理、扫一扫入口与退出 | P0 |
| TC-CFG-02 | 后台保活与厂商自启动/加锁引导 | #65 / #66 | 「配置」页「后台保活与电池优化」实时状态（「已放行/建议设置」），三步向导拉起免电池优化、小米等自启动与多任务加锁提示 | P0 |
| TC-SSE-01 | SSE 多端实时同步 | #4 | `event: message` 实时更新列表预览、红点与聊天页消息 | P0 |
| TC-SSE-02 | SSE 多端实时同步 | #4 | `event: read` 多端同步清零未读状态 | P0 |
| TC-SSE-03 | 后台常驻保活、断网瞬连与系统通知静默 | #65 / #66 | `webchat_service_v2`（`IMPORTANCE_LOW` + `IMMEDIATE`）、`NetworkCallback` 瞬间重连、`15m` `PushKeepAliveJobService`、屏蔽 `system` 弹窗及短时 `WakeLock` | P0 |
| TC-SSE-04 | 应用内与跨端已读自动清除系统通知栏及保活隔离 | #130 / #131 | `NotificationSyncHelper` 统一 ID 与 `1001` 保活隔离、`openRoom`/`markRoomReadAsync`/`onResume`/`onReadEvent`/`refreshRooms` 对账、后台 SSE `event: read` 消警、登出/`401` 清理（零 `nm.cancelAll()`）与离线缓存防误消 | P0 |
| TC-CHAT-01 | 原生聊天消息 | #4 | 会话信息加载与历史消息分页（`before_id` / `after_id`） | P0 |
| TC-CHAT-02 | 原生聊天发送 | #4 | 发送文本消息（管理员自动携带 `as_staff: true`） | P0 |
| TC-CHAT-03 | 原生聊天发送 | #4 | 发送图片与文件附件（`multipart/form-data`） | P0 |
| TC-CHAT-04 | 附件下载与缓存 | #4 / #3 | 聊天附件下载、本地缓存命中与重复点击免重复下载 | P1 |
| TC-CHAT-05 | 极简底栏与动态发送键 | #12 | 去掉 `@`/别针/表情/语音与常驻发送键；空/空白态圆形 `+` 与非空态绿色 `发送` 动态切换 | P0 |
| TC-CHAT-06 | 微信风格 `+` 面板直传 | #12 | 展开「图片/视频/文件」三入口、带鉴权上传及点击输入/列表/返回键自动收起 | P0 |
| TC-CHAT-07 | 聊天页 1:1 网页端对齐与样式 | #29 | 左`<`/中绿点房间名/右`...` 顶栏、己方右对齐/对方左对齐元信息+引用回复、`Linkify` 与双主题 | P0 |
| TC-CHAT-08 | 图片纯净缩略图与点击零崩溃 | #29 | 图片纯净圆角自适应缩略图（去绿框与黑附件卡）、选图与点图进查看器零崩溃（`logcat` 零 FATAL） | P0 |
| TC-CHAT-09 | `+` 面板线性图标与居中排布 | #29 | 自绘/矢量线性图标（相册/摄像机/文件夹）替代汉字，三列均分且文字严格居中对齐 | P0 |
| TC-CHAT-10 | Markwon 原生 Markdown 渲染与长按防误触 | #37 | 聊天气泡与 `.md` 阅读器使用 `Markwon` 渲染标题/加粗（CJK 括号边界）/代码/表格/链接，长按复制不误触链接 | P0 |
| TC-CHAT-11 | 聊天页自动滚至真实底部与贴底保护 | #41 | 己方发送（含 SSE 竞态）强滚真底、贴底收新消息追底、上翻不抢滚、键盘/`+`/图扩贴底与翻页保位 | P0 |
| TC-CHAT-12 | 聊天气泡双侧确定性圆角头像与角色配色 | #48 | `ChatAvatarHelper` 区分 AI（翠绿）/官方（琥珀橙）/成员（7 色哈希）双侧头像，图片消息同步显示 | P0 |
| TC-CHAT-13 | `@` 选人浮层、气泡 `@` 胶囊高亮与 `[有人@我]` | #48 / #52 | 输入 `@`/`＠` 弹出可过滤成员浮层（排除 `system`/邮箱/URL），补全 `@成员 `，气泡胶囊高亮与列表提醒 | P0 |
| TC-CHAT-14 | 微信风格居中灰色 3 行可折叠系统通知 | #52 | `sender_role=="system" \|\| msg_type=="system"` 居中无头像无气泡渲染，3 行内直出、超 3 行折叠支持展开/收起 | P0 |
| TC-CHAT-15 | Markdown 宽表格原生横向滚动、全屏横屏与极简悬浮返回 | #83 / #91 | `MarkdownTableParser` 拆分横滑卡片；「全屏查看」自动切 `SENSOR_LANDSCAPE` 横屏沉浸展示、去顶栏去复制按钮、左上角安全区悬浮 `← 返回`（不遮表头）且退出自动回竖屏 | P0 |
| TC-CHAT-16 | 消息气泡与文件卡片边距及右侧边缘扩展 | #103 / #104 | 外层行 `10dp` 边距；对方（`!mine`）文本/宽表气泡与文件卡片 `rightMarginDp = 0`（长消息/宽表延至距右缘 `10dp`，短消息 `WRAP_CONTENT` 紧凑包裹）；己方普通气泡/文件卡 `leftMarginDp = 16`、文件名 `210dp` | P0 |
| TC-CHAT-17 | Android 聊天室标题栏人数与底部成员在线/离线面板 | #110 / #111 | 顶栏独立计数 `(N)` 不随长标题截断；`⋯` 弹出 `RoomMembersDialog` 展示已加入/在线/离线真人统计、在线/离线成员分组、独立「常驻助手」与底部「刷新当前会话/清理图片与附件缓存」且零手机号明文、`presence` 实时刷新 | P0 |
| TC-CHAT-18 | 微信式乐观发送、失败重发/删除与本地 SQLite 增量同步 | #126 / #127 | 文本/附件秒上屏清框不锁发送按钮、左侧转圈/`!` 红点点击「重新发送 / 删除」、SSE 防重、SQLite WAL 按账号隔离、重启 `STATE_SENDING` 降级、离线冷启动不踢登录、`after_id` 增量拉取与退登清库 | P0 |
| TC-CHAT-19 | 聊天「＋」面板四入口拆分与「相册」多选按序批量发送 | #150 / #151 | 「＋」面板拆分「相册」「拍摄」「视频」「文件」四格等宽排布（兼容 360dp 窄屏与双主题）；Android 13+ 优先 `MediaStore.ACTION_PICK_IMAGES`、低版本平滑降级 `ACTION_GET_CONTENT + EXTRA_ALLOW_MULTIPLE`；最多 9 张保序去重截断提示、先暂存本地 outbox 再批量乐观上屏与串行上传、不可读 URI 容错跳过 | P0 |
| TC-CHAT-20 | 独立「拍摄」入口高清原图、EXIF 自动矫正与临时缓存清理 | #150 / #151 | `CAMERA` 运行时权限引导；`AttachmentContentProvider` `/camera/<safeFileName>` 可写路由与严格路径穿越防御（原下载只读路径零回归）；`EXTRA_OUTPUT` + `ClipData.newRawUri` + `<queries>` `IMAGE_CAPTURE`；`onSaveInstanceState` 进程重建恢复、原生 `ExifInterface` 竖拍转正、取消/入队即时清理临时文件及 24h 过期清理 | P0 |
| TC-CHAT-21 | Android 原生交互式选择题卡片（复用底栏＋变发送） | #157 / #159 | `ChatChoiceHelper` 与网页端 `choice` v1 协议 100% 互通；极简原生卡片无内部提交按钮/无自定义输入框、默认「以上都不选」、单/多选互斥、底部草稿条与 `ChatComposerState`「＋↔发送」联动、空文本直发或附带补充文字带 `reply_to_id` 发送、锁定「✓ 已回复」/重选/历史及缓存还原、预览与通知 `[选择题]` 净化 | P0 |
| TC-CHAT-22 | Android 相册选图 `REQ_PICK_IMAGE_MULTI` 唯一请求码与反射零碰撞契约 | #169 / #171 | `MainActivity.REQ_PICK_IMAGE_MULTI = 1006` 消除与 `AppUpdater.REQ_UNKNOWN_APP_SOURCES = 1003` 碰撞截胡、`onActivityResult` 空选图轻量 Toast 提示、反射守卫断言全工程 `REQ_*` 常量两两互不相等及 `v2.5.11`（`versionCode=31`）单测全绿 | P0 |
| TC-CHAT-23 | Android 管理员专属消息级「已读 / 未读」回执与实时名单明细弹窗 | #201 / #203 | `ReadReceiptHelper.kt`、`ReadReceiptDialog.java`、`ForegroundSseClient`、`NotificationSyncHelper`：仅 `isAdmin=true` 渲染官方/AI 已落库消息角标（`未读`/`已读`/`1/2人已读`/`全部已读`）并打开底部名单明细；`read_receipt` SSE 单调推进且不误清通知、`mergeRoomMembersReadCursors` 防止旧 `/members` 快照回退；客户态严格隐藏；`v2.5.12`（`versionCode=32`）`ReadReceiptHelperTest` 5 项全绿 | P0 |
| TC-CHAT-24 | Android 方案 C 管理员视角「项目助手已读」回执与同消息多题选择题卡片防覆盖修复 | #224 / #225 | `ReadReceiptHelper.kt`、`RoomMembersHelper.kt`、`ReadReceiptDialog.java`、`ChatChoiceHelper.kt`、`ChatView.java`、`MainActivity.java`：解析 `/members` 顶层 `assistant` 与 `role:"ai"` 单调更新（`助手未读`/`助手已读` 仅管理员可见，纯内部房隐藏 AI 自发角标，客户态零渲染），多卡片 `ActiveChoiceDraft` 独立选中互不覆盖、一次合并引用提交与刷新回显；`v2.5.13`（`versionCode=33`）Gradle **25 套件 `145/145`** 全绿 | P0 |
| TC-CHAT-25 | Android 系统消息彻底静默（零未读红点、零后台弹窗、保留未读预览） | #228 / #229 | `RoomListSortHelper.kt`、`MainActivity.java`、`KeepAliveHelper.kt`、`ChatPushService.java`：`shouldIncrementUnreadForMessage` 对 `isSystemNotice` / `isSystemNoticeEvent` 严禁增加 `unreadCount`（`0` 保持 `0`、`2` 保持 `2`）；`applyMessageUpdate` 在 `unreadCount > 0` 时保留真实未读预览不被系统消息覆盖；进房可见且正常消息未读与推送零回归；`v2.5.14`（`versionCode=34`）Gradle **25 套件 `146/146`** 全绿 | P0 |
| TC-CHAT-26 | Android 管理员「隐身模式（`admin_only`）」与「单条消息删除」 | #232 / #233 | `Models.java`、`LocalCacheDb.java`（v2 升级 `visibility` 列及 `deleteMessage`）、`ApiClient.java`、`ForegroundSseClient.java`、`ChatPushService.java`、`ReadReceiptHelper.kt`、`ChatView.java`、`MainActivity.java`：仅 `isAdmin=true` 可开关隐身（切房自动关闭）并透传 `visibility="admin_only"`（含引用隐身消息），气泡标注 `🔒 仅内部可见` 且绝不统计外部客户未读；长按删除二次确认调 `DELETE`、`onMessageDeletedEvent` 双态原子抹除 SQLite 缓存且客户态严禁渲染入口；`v2.5.15`（`versionCode=35`）Gradle **25 套件 `147/147`** 全绿 | P0 |
| TC-CHAT-27 | Android 管理员成员列表实时在线多端与最后离线端类型展示及 `android` 客户端标识上报 | #236 / #237 | `RoomMembersHelper.kt`、`ApiClient.java`、`ForegroundSseClient.java`、`ChatPushService.java`、`RoomMembersDialog.java`、`PackageIdentityContractTest.kt`：认证请求头携带 `X-Jianqiao-Client: android`、SSE URL 统一透传 `?client=android`；仅 `isAdmin=true` 弹窗按 `desktop→android→web_pc→web_mobile`（`PC EXE` / `安卓端` / `PC 网页` / `手机网页`）渲染实时在线多端或最后离线端胶囊，项目助手与普通客户态严格零渲染；`v2.5.16`（`versionCode=36`）Gradle **25 套件 `150/150`** 全绿 | P0 |
| TC-CHAT-28 | Android 全入口附件客户端直传 OSS 与 302 跳转下载跨站鉴权头剥离加固 | #252 / #253 | `OssTransferHelper.kt`、`ApiClient.java`、`FileDownloader.java`、`OssTransferHelperTest.kt`：全部附件入口（`File` / `byte[]`，含图片/拍照/视频/文件/外部系统分享）走 `POST /uploads/presign -> PUT upload_url -> POST /messages(upload_id)`；严格校验公网 HTTPS 防 SSRF、直传 `PUT` 零舰桥鉴权头且大文件走 `setFixedLengthStreamingMode` 流式传输无 OOM；仅 `404`/`501` 平滑回退 `multipart`，`401` 抛 `AuthExpiredException`，`413` 透出 200MB 超限文案不回退；`FileDownloader` 与 `fetchBytes` 显式跟随 301/302/303/307/308（上限 5 跳），防 HTTPS->HTTP 降级与 SSRF 并跨站剥离全部敏感鉴权头；`v2.5.17`（`versionCode=37`）Gradle **26 套件 `159/159`** 全绿 | P0 |
| TC-DOC-01 | 文档浏览器（PDF） | #3 | `PdfRenderer` 原生渲染、翻页/缩放与页码指示（`1 / N`） | P0 |
| TC-DOC-02 | 文档浏览器（DOCX） | #3 | `ZipInputStream` + `XmlPullParser` 解析段落/标题/列表/表格/内嵌图 | P0 |
| TC-DOC-03 | 媒体浏览器（图片） | #3 | `.png/.jpg/.jpeg/.gif/.webp` 全屏原生看图、双指缩放与平移 | P1 |
| TC-DOC-04 | 文档浏览器（文本） | #3 | `.txt/.md/.log/.csv/.json/.yaml/.yml` 原生可滚动文本阅读 | P1 |
| TC-DOC-05 | 格式兜底与外开 | #3 | 老格式 `.doc` 或未知格式提示页 + 一键「用其他应用打开」 | P1 |
| TC-DOC-06 | 相册级 4096px 与局部原图高清放大解码 | #83 / #84 | 静态大图基础解码上限 4096px、`8×~12×` 动态缩放，`BitmapRegionDecoder` 防抖局部原图切片叠加（EXIF 换算 + OOM 降级 + 回收） | P0 |
| TC-DOC-07 | 应用内原生视频硬解播放器与横竖屏播控 | #99 / #100 | `DocFormat.KIND_VIDEO` 识别主流视频与 `video/*`；`TextureView` + `MediaPlayer` 零 WebView 原比例居中播放、播控显隐/暂停重播/SeekBar 拖动/静音、后台保位、横竖屏切换退出锁回竖屏与解码失败降级 | P0 |
| TC-DOC-08 | 视频/图片/附件系统分享转发微信与保存到相册 | #107 / #108 | 预览顶栏「分享」+「⋯」菜单；`ACTION_SEND` + 精确 MIME + `ClipData` + `FLAG_GRANT_READ_URI_PERMISSION` 调起系统分享（视频分享前自动暂停），视频/图片支持保存至 `Movies/舰桥` / `Pictures/舰桥`，非媒体隐藏相册项，保留「其他应用打开」 | P0 |
| TC-DOC-09 | 外部系统分享接收「发送到舰桥」指定聊天室 | #122 / #123 | `.ShareReceiverAlias` 接收微信/相册/文件管理 `ACTION_SEND`/`SEND_MULTIPLE`（上限 9 个）与 `content://` `ACTION_VIEW`（不劫持 `https` 深链），`IncomingShareHelper` 沙箱拷贝与安全命名、`ShareTargetDialog` 搜索选群+确认防误触、未登录暂存续传 | P0 |
| TC-DOC-10 | 纯原生轻量 Excel（`.xlsx` / `.csv`）表格应用内浏览 | #142 / #143 | 零 `WebView` / 零重型 POI 第三方库；`XlsxParser` 原生解析多 Sheet、公式缓存值/日期百分比与合并单元格，Zip Bomb 防护（单条目 20MB / 解压总计 48MB / CSV 10MB）与 `500×64` / `32` Sheet 截断保护；原生格线矩阵视图、`A-`/`A+` 缩放、横竖屏切换、单元格查看复制及 `.xls` 降级外部打开 | P0 |
| TC-QR-01 | Android 扫一扫入口与双通道解码 | #13 / #118 | 列表顶部「扫一扫」入口、`CAMERA` 权限引导及基于 `com.google.zxing:core:3.5.3` 的实时扫码 + 相册选图双通道解码 | P0 |
| TC-QR-02 | 二维码白名单与授权确认 | #13 | `jianqiao://qr-login?id=<qr_id>` 白名单拦截、`/api/auth/qr/scan` 展示端/设备/身份及确认/取消 | P0 |
| TC-QR-03 | 扫码授权异常与风控态 | #13 | 处理 `401 UNAUTHORIZED`、`403 QR_ACTOR_MISMATCH`、`409 QR_ALREADY_SCANNED`/`QR_NOT_SCANNED`、`410 QR_EXPIRED` | P1 |
| TC-QR-04 | 扫一扫预览零变形与抗摩尔纹秒扫 | #118 / #119 | `QrCameraLayoutHelper` 等比 `CenterCrop` Matrix 消除全面屏拉伸、点击手动对焦与顶栏「手电筒」、`QrDecoder` 多阶段降采样抗摩尔纹实拍解码 | P0 |
| TC-REG-01 | Android 既有能力、包名迁移与构建 | #4 / #3 / #5 / #12 / #13 / #23 / #29 / #37 / #41 / #48 / #52 / #56 / #65 / #74 / #79 / #83 / #91 / #99 / #103 / #107 / #110 / #115 / #118 / #122 / #126 / #130 / #142 / #150 / #157 / #162 / #169 / #201 / #224 / #228 / #232 / #236 / #252 | 零 `WebView`、无阿里云密钥/外网依赖、全端 `PORTRAIT` 竖屏锁定、`cn.aibbm.jianqiao` 包名清零与旧包共存、`fileprovider` 与证书指纹一致性、`.ShareReceiverAlias` 与深链隔离、自适应图标与纯白 `ic_notification.xml` 保留、`REQ_*` 零碰撞、OSS 直传/302 跨站零鉴权头泄露、`v2.5.17`（`versionCode=37`）、Gradle 26 套件 **159/159** 单测 | P0 |
| TC-DESK-01 | Desktop 短信配置页与代理（v1.x~v2.3.1 历史） | #6 | `setup_ui.go` 短信验证码登录表单、倒计时及 Go 后端代理转发（v2.4.0 由 Electron 独立客户端取代） | P0 |
| TC-DESK-02 | Desktop 配置持久化与退出（v1.x~v2.3.1 历史） | #6 | `config.go` `user` 模式持久化 `user_session_token`、脱敏手机号/昵称与重新验证/退出清除（v2.4.0 取代） | P0 |
| TC-DESK-03 | Desktop 客户 SSE 与通知（v1.x~v2.3.1 历史） | #6 | `sse.go` 携带 `X-User-Session` 订阅 `/api/users/events`、系统通知/响铃、直达聊天室及 `401` 处理（v2.4.0 取代） | P0 |
| TC-DESK-04 | Desktop 向后兼容与构建测试（v1.x~v2.3.1 历史） | #6 / #24 | 单群 URL / 存量 `admin_password` 配置 100% 兼容、无阿里云密钥、`go test ./...` 与 Windows 打包（v2.4.0 取代） | P0 |
| TC-DESK-05 | Desktop 扫码登录页与代理（v1.x~v2.3.1 历史） | #14 | `setup_ui.go`「扫码登录」Tab、Go 回环代理 `/api/qr/*`（不暴露 `session_token`）及状态流转刷新（v2.4.0 取代） | P0 |
| TC-DESK-06 | Desktop 扫码双角色落盘与 SSE（v1.x~v2.3.1 历史） | #14 | 管理员/客户双角色 `confirmed` 自动落盘（`X-Admin-Session`/`X-User-Session`）、`401` 引导及单测打包（v2.4.0 取代） | P0 |
| TC-DESK-07 | Desktop 统一设置页入口精简（v2.1~v2.3.1 历史） | #24 | `setup_ui.go` 移除「管理员密码」独立 Tab，保留扫码（推荐）/手机号验证码（自动分流）/单群 URL 三入口（v2.4.0 取代） | P0 |
| TC-DESK-08 | Desktop `/api/sms/login` 按 `role` 自动落盘与隔离（v2.1~v2.3.1 历史） | #24 | Go `/api/sms/login` 代理按 `role:"admin"\|"user"` 自动落盘、互斥清旧凭证、不透传 `session_token`（v2.4.0 取代） | P0 |
| TC-DESK-09 | Desktop 进程级单实例互斥与 IPC 唤醒（v2.3.x 历史） | #34 | 命名互斥锁拦截重复进程并通过 `signalTrayWindowByClass` / `wmAppActivate` 唤醒既有实例窗口后退出（v2.4.0 由 `TC-DESK-13` 覆盖） | P0 |
| TC-DESK-10 | Desktop `SingleWindowManager` 单窗口复用与防抖（v2.3.x 历史） | #34 | `EnumWindows` 精确识别 `--app` 窗口（不误触普通浏览器标签页），`1.5s` 冷却防抖且不重复弹出多窗口（v2.4.0 由 `TC-DESK-13` 覆盖） | P0 |
| TC-DESK-11 | Electron 安全隔离、受控预加载与权限白名单 | #44 | `contextIsolation/sandbox/webSecurity` 开启、`nodeIntegration` 关闭、`preload.js` 冻结最小桥接、`isTrustedMainSender` 与权限校验 | P0 |
| TC-DESK-12 | Electron 同源导航限制、外链路由与危险协议拦截 | #44 | 仅放行 `https://chat.aibbm.cn` 与 `about:blank`/内置 `offline.html`；第三方 `http(s)` 外开；阻断 `file/javascript/vbscript/data/cmd` | P0 |
| TC-DESK-13 | Electron 独立窗口、单实例互斥与通知聚焦闪烁 | #44 | `AppUserModelId` 独立任务栏图标、`requestSingleInstanceLock` 唤醒前置、`Notification` 钩子触发任务栏闪烁与点击聚焦 | P0 |
| TC-DESK-14 | Electron 原生托盘、关闭驻留与自启动持久化 | #44 | 中文托盘菜单（打开/检查更新/开机自启动/退出）、关闭窗口隐藏驻留、`config.json` 原子写入与 `PORTABLE_EXECUTABLE_FILE` 自启联动 | P0 |
| TC-DESK-15 | Electron 窗口几何记忆与断屏居中回落 | #44 | 防抖保存 `window-state.json`（含最大化还原尺寸）、最小尺寸钳制 `420×560`、副屏拔除/JSON 损坏自动居中回落主屏 | P0 |
| TC-DESK-16 | Electron 会话持久化与离线兜底重试页 | #44 | 默认 `userData` 分区持久化登录态免重登；主框架断网加载内置 `offline.html` 展示中文故障详情与「重新连接」恢复 | P0 |
| TC-DESK-17 | Electron 自动更新（256MB+SHA-256）、CLI 与构建验签 | #44 / #49 | SemVer 检查、`256MB` + SHA-256 校验后 `/S --force-run` 静默调起 NSIS 安装器升级与清理、`--version`、`build.ps1` | P0 |
| TC-DESK-18 | Windows NSIS 安装器沙箱 ACL 授权与二次启动秒退 | #49 | `installer.nsh` 授予 `$INSTDIR` `*S-1-15-2-1:(OI)(CI)(RX)` 根治 `0x80000003`、默认 `%TEMP%` 零崩溃、双开秒退与 `OriginalFilename` | P0 |
| TC-DESK-19 | Electron 微信 PC 风 `430×590` 紧凑登录窗与平滑扩窗 | #49 | 未登录隐藏 iOS 引导卡与留白以 `430×590` 居中（不覆盖 `window-state.json`），登录后扩至宽屏主窗、登出回缩 | P0 |
| TC-DESK-20 | Electron 全局 `Alt+A` 微信同款截图与标注、多屏适配与安全隔离 | #138 / #139 | 主进程先截屏再置顶沙箱遮罩、多屏 DPI 1:1 框选/8 点微调/4x 放大镜、矩形/箭头/画笔/马赛克/文字/`Ctrl+Z`、仅写入剪贴板/保存 PNG 关遮罩防挡、托盘降级与 `27/27` 单测 | P0 |
| TC-DESK-21 | Electron SPA 加载态登录窄窗守卫与截图剪贴板验真重试 | #166 / #167 | `/app`（及 `/`）SPA 加载空窗稳守 `430×590` 登录窄窗、`setResizable(false)`+防拉扁 `430px` 居中与 `MutationObserver` 双保险；PNG DataURL 传输、`readImage` 验真+40ms×3 次重试、`setImmediate` 延后销毁遮罩并派发 `screenshot-copied` 自动聚焦输入框 | P0 |
| TC-DESK-22 | Electron 分级本地磁盘媒体缓存（图片全缓存 / 文件按需下载） | #174 / #175 | `media-cache.js` 区分 `images/`（500MB LRU）与 `files/`（1024MB LRU）、SHA-256 防路径穿越与原子写；特权协议 `jianqiao-cache://image/` 仅 HTTP 200 且 `image/*` 落盘；`getCachedFileStatus` 纯本地查盘零预拉取、`openOrDownloadAttachment` 按需下载复用缓存与 Desktop **`33/33`** 单测 | P0 |
| TC-DESK-23 | Electron 取消右下角 Toast 改微信同款托盘与任务栏图标闪动提醒 | #178 / #179 | `installNotificationBridge` 彻底移除 `NativeNotification` 零 OS Toast；`tray.js` 用 16×16 真透明 PNG 450ms 交替闪动、幂等防重入；聚焦/托盘唤起/未读归零 `jianqiao:clear-incoming`/退出自动止闪清理与 Desktop **`35/35`** 单测 | P0 |
| TC-DESK-24 | Electron 自动更新全链路重构（防隐藏模态锁死、后台预下载与延迟无锁重启安装） | #190 / #191 | `showMessageBoxSafe` 严禁隐藏/最小化窗口挂载模态锁死；`findVerifiedInstaller` SHA-256 复用防重下；`downloadAndVerify` 节流推送进度至 `jianqiao:update-status`/任务栏/托盘；`buildDelayedInstallerScript` + `cmd.exe /d /c` 防注入、等 `parentPid` 退锁后 `/S --force-run` 静默升级、非 0 回退向导及自启双保险与 Desktop **`38/38`** 单测 | P0 |
| TC-DESK-25 | Electron 原生独立顶层视频播放窗口、安全校验与置顶控制 | #240 / #241 | `video-player-window.js` + `main.js` + `preload.js`（`v2.5.20`）：仅信任主窗 IPC 触发 `openVideoPlayer` 且经 `SAFE_CACHE_ID_RE` 校验与同源 `/app?video_window=1` 拼接（拒载任意外链）；独立顶层窗无 `parent`/`modal` 阻塞、启用 `contextIsolation/sandbox/webSecurity` 与单窗复用；`isTrustedVideoSender` 守护 `setAlwaysOnTop` / `close`、`before-quit` 销毁与 Desktop **`43/43`** 单测 | P0 |
| TC-DESK-26 | Electron 自更新废弃 `.cmd` / `tasklist \| find` 改用无头隐藏 PowerShell 5.1 `Wait-Process` | #244 / #245 | `updater.js` + `main.js` + `preload.js` + `video-player-window.js`（`v2.5.21`）：彻底消除 `cmd.exe` / `.cmd` / `tasklist \| find` / `.vbs`；生成 UTF-8 BOM（`\uFEFF`）`.ps1`（`Wait-Process` + `Start-Process -PassThru -Wait -WindowStyle Hidden` + 失败回退可见向导 + `Get-Process` 防失联拉起 + `try ... finally` 自删）；`windowsHide: true` + UTF-16LE `-EncodedCommand` 隐藏引导（规避 libuv `DETACHED_PROCESS` 坑）；严拦 `&\|<>^%!$``';\r\n` 注入、兼容空格/中文路径、Windows 实机 PowerShell 5.1 AST + E2E 与 Desktop **`44/44`** 单测 | P0 |
| TC-DESK-27 | Electron 独立视频窗口导航漂移回正、标题防劫持与全屏权限放行（`v2.5.22`） | #248 / #249 | `video-player-window.js` + `main.js` + `preload.js` + `package.json`（`v2.5.22`）：`did-navigate-in-page`/`did-navigate` 检测偏离 `isAllowedVideoNavigationUrl` 时自动拉回 `currentUrl`（带 `inPageGuardCount < 2` 防死循环保护）；`page-title-updated` 拒绝非「舰桥视频播放」标题篡改；`will-navigate` 静默拦截同源非视频导航（零误开系统浏览器）；同视频复用漂移自愈；`setupPermissions` 仅对同源白名单放行 `'fullscreen'`；Desktop **`44/44`** 单测与 Electron 实机回归全绿 | P0 |
| TC-WEB-01 | Vue 3 网页端路由、构建产物与桌面兼容 | #59 / #62 / #63 | `/`, `/app`, `/app/`, `/app?view=workspace`, `/r/:token`, 兜底跳转 `/app` 零死循环；`/assets/` 构建路径与 Electron 选择器兼容 | P0 |
| TC-WEB-02 | Vue 3 网页端极简首屏、扫码与弹窗引导 | #59 / #60 | 移除常驻昵称/URL 框及 iOS 引导卡；QR 扫码轮询；`missing_invite` 弹窗填链接透传与 `need_nickname` 首次补昵称弹窗 | P0 |
| TC-WEB-03 | Vue 3 网页端单/多项目自适应布局 | #59 / #60 | 桌面宽屏单项目隐藏左栏且顶栏保留设置/退出控制；多项目/管理员双栏自适应；移动端单项目直进聊天页 | P0 |
| TC-WEB-04 | Vue 3 网页端安全 Markdown 防 XSS 与聊天交互 | #59 / #60 | `markdown-it` 禁用原始 HTML 与 `javascript:`/`data:`/`vbscript:` 链接；双侧头像、`@` 浮层胶囊、3 行折叠系统通知与主题 | P0 |
| TC-WEB-05 | Vue 3 网页端 1:1 原版视觉骨架还原与设置页 | #67 / #69 | 顶栏、移动底栏 `.mobile-tabbar`（`消息/配置`）、桌面左侧底栏 `.sidebar-desktop-foot`、4 组独立配置页（`< 返回`/三态主题）与微信式 `+`/绿色发送栏 | P0 |
| TC-WEB-06 | Vue 3 网页端微信式多会话置顶与新消息上浮 | #71 / #72 | 移除「全部/常用/不常用」Tab；多会话依次置顶 `A→B→C` 严格呈 `[C,B,A]` 且刷屏持久化，普通区新消息排最顶（在置顶区下），右键/悬停/长按可用 | P0 |
| TC-WEB-07 | 舰桥官网、四端动态版本下载与离线 SVG 二维码 | #87 / #88 | `/`（含 `/home`）自然纵滚、深浅主题、标语逐段点亮、动态 `/api/client/version` 拉取与异常回退、纯前端 `<svg>` 二维码零外链、5 Tab 上手指南与 8 FAQ | P0 |
| TC-WEB-08 | 官网公开保密红线与 `/app` / `/r/:token` 零回归隔离 | #87 / #88 | 官网零内部架构/协作总线/大模型名称泄露；点击「打开网页版」与直访 `/app` / `/r/:token` 隔离 `data-page="app"` 零样式污染及工作台功能零回归 | P0 |
| TC-WEB-09 | 网页端新消息贴底自动吸附与 `↓ N 条新消息` 控制 | #95 / #96 | 进房首刷落底；贴底态连续 SSE、`ResizeObserver`/输入框/附件/引用/视口缩扩/异步图片加载均不误解绑；上翻保位显示 `↓ N 条新消息`；发信强滚底、点胶囊平滑回底、翻页保位 | P0 |
| TC-WEB-10 | Web/桌面端聊天室人数、成员抽屉与 SSE `presence` 实时刷新 | #110 / #111 | 标题栏 `房间名 (N)`；`⋯` 弹出 `RoomMembersDrawer`（桌面右侧抽屉/移动底部圆角弹层）展示已加入/在线/离线真人统计、在线/离线分组、独立「常驻助手」、底部「全局配置与账号设置 ›」、SSE `presence` 实时刷新、`404` 降级重试且零手机号明文 | P0 |
| TC-WEB-11 | 网页端聊天室首屏最新 30 条与上滚自动分批加载及防级联 | #134 / #135 | `ROOM_MESSAGE_PAGE_SIZE=30` 首屏仅发 1 次请求零级联、上滚近顶（`<=120px`）自动拉取 `before_id` + 锚点不跳屏、30 整数倍空页收口「已显示全部历史消息」、快速切房 `roomLoadSeq` 防串房、失败保留兜底重试与 `TC-WEB-09` 零回归 | P0 |
| TC-WEB-12 | 网页版 Emoji 彩色字体兜底与管理员专属复制聊天室 URL | #145 / #147 | 零海外 CDN；自托管 `twemoji-colr-font`（`@font-face` `JianqiaoEmoji`）排在 `Segoe UI Symbol` 前且覆盖气泡/代码/预览/输入框/系统通知/官网；`truncateUnicodeSafe` 不拆碎代理对与 ZWJ；仅管理员抽屉渲染 `#adminRoomUrlCard` / `#copyRoomUrlBtn` 复制 `/r/:token`，普通用户 DOM 零渲染 | P0 |
| TC-WEB-13 | 网页端（含桌面端）聊天室交互式选择题卡片 | #154 / #155 | `choice`/`jianqiao-choice` 解析、极简卡片无内部提交按钮/无输入栏/纯文本防 XSS、默认「以上都不选」、单/多选互斥与跨卡片草稿独占、`#choiceDraftBanner` 联动底栏「＋↔发送」及补充文字合并 `replyToId` 发送、锁定「✓ 已回复」/重选/刷新还原、预览 `[选择题] <题干>` 净化、非法 JSON 降级代码块与 Vitest **74/74** | P0 |
| TC-WEB-14 | 三端（Android / Windows / Web）写实「舰桥宇宙飞船」品牌新 Logo 焕新 | #162 / #163 | Android 5 档 `mipmap` + `anydpi-v26` 自适应图标 + 保留纯白 `ic_notification.xml`（`v2.5.9`/`versionCode=30`）；Windows `jianqiao.ico` 7 档尺寸（16~256px）及 `2.5.9` PE 元数据；Web `/logo.png`（256px）、`/favicon.ico`、`/apple-touch-icon.png`（180px）在官网 `/` 导航/页脚与 `/app` 登录页 `200 OK` 加载及 `76/76` 单测全绿 | P0 |
| TC-WEB-15 | 网页端与桌面端窗口模式同步及聊天室全局 `Ctrl+V` 无感贴图 | #166 / #167 | `ChatShellApp` 监听 `bootstrapping` 与 `authenticated` 同步 `setWindowMode('login'\|'main')` 及 `onScreenshotCopied` 聚焦提示；`ChatWorkspace` 在焦点未落入 `#msgInput` 时支持 `items`/`files`/`Ctrl+V`/`onPasteRequested` 读取原生图片上传，不劫持搜索框等外来输入且纯文本粘贴零干扰，Web Vitest **15 文件 `83/83`** 全绿 | P0 |
| TC-WEB-16 | Web/桌面端聊天记录本地缓存、`after_id` 增量同步、上滑优先读本地与桌面端媒体缓存联动 | #174 / #175 | `localCache.js` L1 内存+L2 IndexedDB（`jianqiao_chat_cache_v1`、单房 500 条裁剪、账号隔离、退登清 L1、无 IndexedDB 降级）；`fetchSessionState` 并行鉴权；切房与重启 0ms 秒开、`fetchRoomDetail` 解耦、`after_id` 增量同步（超 3 页回退全量）、上滑优先读本地、Markdown/选择卡片 500 条 LRU、桌面图片缓存与 `@error` 回退及文件仅按需下载不预拉取、Web Vitest **16 文件 `93/93`** 全绿 | P0 |
| TC-WEB-17 | Web/桌面端新消息通知环境分流（桌面无 Toast 闪动 vs 浏览器原弹窗）与设置页文案适配 | #178 / #179 | `notifications.js` 在 `window.jianqiaoDesktop` 下无视浏览器通知权限直调 `notifyIncoming({ roomToken, unreadCount })` 且绝不构造 `Notification`；聚焦与未读归零调 `clearIncomingAlert`；`SettingsView` 桌面端展示「图标闪动」不弹权限窗；普通浏览器保留原弹窗且 Web Vitest **17 文件 `97/97`** 全绿 | P0 |
| TC-WEB-18 | Web 端全宽铺满、去最外层滚动条、消息区加宽与 Markdown 宽表格不断字 | #182 / #183 | `.chat-app` 取消 `1280px` 居中框铺满 `1920×1080` / `1280×800` / `390×844`；`html.is-chat-shell` / `body.is-chat-shell` 锁死聊天壳外层滚动且登出与官网 `/` 释放可纵滚；桌面端 `.msg-row` 扩至 `92%`（移动 `88%`）；`th` 不换行且 `td` 仅自然单词换行，8 列表格桌面不断字、移动气泡内横滚且零页溢出，Web Vitest **18 文件 `101/101`** 全绿 | P0 |
| TC-WEB-19 | 桌面端左侧会话列表拖动调宽、持久化、双击重置与右侧自适应占满 | #185 / #187 | `sidebarWidth.js` 约束默认 `304px`、`[220, 520]` 边界与右侧最小 `420px`；桌面多房态 `#sidebarResizeHandle` `col-resize` 实时拖宽/拖窄且右侧 `.chat-main` 严密占满剩余宽度零留白，`localStorage['jianqiao_sidebar_width_v1']` 持久化生效、双击与 `Home` 重置 `304px`、键盘左右微调、缩窄视口自动 clamp 并保留偏好、`430×590` 登录窄窗展开无损恢复，移动端与单房隐藏且 Web Vitest **19 文件 `105/105`** 全绿 | P0 |
| TC-WEB-20 | Web/桌面端设置页真实版本号/检查更新与顶部自动更新进度/重启横幅联动 | #190 / #191 | `desktopUpdate.js` + `SettingsView.vue` + `ChatShellApp.vue`：桌面端设置页展示 `桌面版 v2.5.14` 且点「检查更新」调 `checkForUpdates()`（绝不误报 Web 版）；`downloading` 实时更新顶部浮层 `#desktopUpdateBanner` 百分比/细进度条与设置徽章且零外层滚动；`downloaded` 展示「立即重启更新」「稍后」联动 `installDownloadedUpdate()`；普通浏览器维持「Web 端」及原提示且 Web Vitest **20 文件 `109/109`** 全绿 | P0 |
| TC-WEB-21 | Web/桌面端大文件上传超限（200MB 动态上限）前置校验与 HTTP 413 明确中文提示 | #194 / #195 | `upload.js` + `client.js` + `ChatShellApp.vue` + `legacy.css`：默认 `200 MB` + `GET /health` `max_upload_mb` 动态同步（失败安全回退 `200 MB`）；上传前零网络请求秒级拦截超限（`200 MB + 1 B` 向上取一位小数不矛盾）、批量混选跳过超限不影响合法文件继续上传且不锁 `sending`、`HTTP 413` 非 JSON HTML 精准映射明确中文提示、长 Toast 延长至 `4500ms` 且窄屏自动换行，Web Vitest **21 文件 `113/113`** 全绿 | P0 |
| TC-WEB-22 | Web 端非强制客户端安装温柔引导条与 7 天免打扰 | #198 / #199 | `installGuide.js` + `ChatShellApp.vue` + `ChatWorkspace.vue` + `RoomSidebar.vue` + `legacy.css`：Windows PC 浏览器引导 `/download/desktop`、Android 浏览器引导 `/download/android`，严格非强制不阻断聊天/发送/拖拽；Electron 桌面端（`window.jianqiaoDesktop` / `Electron` UA）、Standalone PWA、iOS/macOS/Linux 严格隐藏；点「暂不需要」写入 `localStorage['jianqiao_install_guide_dismissed_until_v1']` 分端 7 天冷却且过期自动恢复，深浅色及双端零外层滚动条且 Web Vitest **22 文件 `117/117`** 全绿 | P0 |
| TC-WEB-23 | Web/桌面端管理员专属消息级「已读 / 未读」回执与实时名单明细弹窗 | #201 / #203 | `readReceipts.js` + `ReadReceiptModal.vue` + `members.js` + `sse.js` + `ChatShellApp.vue` + `ChatWorkspace.vue`：仅 `isAdmin=true` 渲染官方/AI 已落库消息角标（`未读`/`已读`/`1/2人已读`/`全部已读`）并点击打开 `#readReceiptModal` 分组名单；`event: read_receipt` SSE 无刷新实时更新列表与已开启弹窗；`mergeRoomMembersReadCursors` 防旧 `/members` 快照回退；客户态严格 0 渲染且 Web Vitest **23 文件 `122/122`** 全绿 | P0 |
| TC-WEB-24 | Web/桌面端文件与图片上传即时消息气泡、XHR 实时进度条、取消与失败重试 | #206 / #207 | `upload.js` + `client.js` + `readReceipts.js` + `ChatShellApp.vue` + `ChatWorkspace.vue` + `legacy.css`：选文件/拖拽/粘贴瞬间插入内存态乐观气泡（图片本地 `blob:` 预览、`URL.revokeObjectURL` 清理，文件展示文件名/大小），`XMLHttpRequest` 流式 `上传中 XX% · 已传 / 总大小` 与 `上传中 99% · 服务端处理中…` 且不阻塞发文字与并发上传；取消中止请求移除气泡零误报；500/413 失败保留原位显错支持重试/移除；切房保活不串房、SSE 竞态零重复、IndexedDB 与已读角标零污染、双主题双视口零溢出且 Web Vitest **23 文件 `124/124`** 全绿 | P0 |
| TC-WEB-25 | Web/桌面端界面新版本自动感知与空闲无感热刷新 | #210 / #211 | `webUpdate.js` + `ChatShellApp.vue` + `ChatWorkspace.vue` + `legacy.css`：拉取 `/app?_v=<ts>`（`no-store`、`30s` 节流、`3m` 轮询、`focus`/`visibilitychange`/`online`/SSE 重连触发），严格比对合法 `/assets/index-*.js|.css` 哈希（Dev 与 502/异常页零误判）；空闲态自动静默热刷新并写 15s 一次性 `jianqiao_restore_room_v1` 原房秒回 + 60s `jianqiao_web_reload_guard_v1` 防死循环；有草稿/在途上传/打开弹窗时绝不强刷且顶部展示 `#webUpdateBanner`/`#webUpdateMobileBanner`（支持「稍后」与「立即刷新」），Web Vitest **24 文件 `131/131`** 全绿 | P0 |
| TC-WEB-26 | Web/桌面端大文件 OSS 预签名直传（Direct-to-OSS Presigned PUT）与自动降级 | #213 / #214 | `client.js` + `upload.js` + `ChatShellApp.vue`：`/health` 解析 `direct_upload` 并在 `online` 刷新；三步直传 `POST /uploads/presign`（空 MIME 归一 `application/octet-stream`）→ `XHR PUT` 校验 `https:`/`withCredentials=false`/逐字 `headers`/实时进度 → `POST /messages`（`upload_id` + `processing`）；`direct_upload:false` 及 `presign 501/404` 自动降级 multipart，`401/413` 严格不降级；失败重试重新申请预签名、取消全阶段可中断，Web Vitest **24 文件 `134/134`** 全绿 | P0 |
| TC-WEB-27 | Web/桌面端断网冷启动离线浏览与同源 Service Worker 联网自动重连 | #218 / #219 | `sw.js` + `offline.js` + `client.js` + `main.js` + `ChatShellApp.vue` + `ChatWorkspace.vue`：`sw.js` 100% 保留现网 Web Push（含 iOS Safari 16.4+）与 `notificationclick`，对 `/app`/`/r/*` 走 Network-First 离线回退、`/assets/*` 走 Cache-First 并严格旁路非 GET/跨域/OSS `/api/*`/`/health`/`/download/*`/`/sw.js`/`?_v=`；`fetchSessionState` 区分 `networkError`（`status === 0`）与 `401`；`jianqiao_offline_auth_v1` 仅存脱敏显示字段，退登/`401` 彻底清除绝不免密越权；离线秒开 IndexedDB 历史并展示 `#offlineBanner`（禁用发传、支持离线切房），联网自动重连 `after_id` 增量补齐且 Web Vitest **25 文件 `139/139`** 全绿 | P0 |
| TC-WEB-28 | Web 端方案 C 管理员视角「项目助手已读」回执与同消息多题选择题卡片防覆盖 | #221 / #222 / #224 / #225 | `readReceipts.js` + `ReadReceiptModal.vue` + `members.js` + `choice.js` + `ChatShellApp.vue` + `ChatWorkspace.vue`：纯内部房管理员消息 `助手未读`/`助手已读`、客户房管理员消息客户进度+弹窗同步显示 `项目助手`、客户消息 `助手未读`/`助手已读`、SSE `role:"ai"` 实时单调跳变且普通客户态严格 0 渲染；同消息多张 `jianqiao-choice` 卡片独立勾选互不覆盖、单次合并提交、刷新精准回显、单题「重选」与单卡向下兼容，Web Vitest **25 文件 `148/148`** 全绿 | P0 |
| TC-WEB-29 | Web/桌面端系统消息彻底静默（零红点、零闪动推送、保留未读预览、上翻不误弹） | #228 / #229 | `rooms.js` + `scroll.js` + `ChatShellApp.vue` + `ChatWorkspace.vue`：`applyMessageToRoomList` 对系统消息零未读递增（0 保持 0、已有 2 保持 2 且保留真实未读预览）、`maybeNotifyIncoming` 直接放行系统消息（桌面 `notifyIncoming` 0 次调用、浏览器 `Notification` 0 弹窗、标签页标题无未读前缀）、`afterAppendMessage({ silent: true })` 上翻浏览时不误弹 `↓ N 条新消息`、进房正常渲染居中灰字且普通消息/方案 C/多题卡/离线/直传零回归，Web Vitest **25 文件 `149/149`** 全绿 | P0 |
| TC-WEB-30 | Web/桌面端管理员「隐身模式（`admin_only`）」与「单条消息删除 + `message_deleted` 实时抹除缓存」 | #232 / #233 | `client.js` + `sse.js` + `localCache.js` + `readReceipts.js` + `ChatShellApp.vue` + `ChatWorkspace.vue`：仅 `isAdmin=true` 渲染 `#stealthModeBtn`（默认关闭、切房自动关闭、暖色 `#stealthModeBanner`、文本/OSS 直传/`multipart` 及引用隐身回复均透传 `visibility="admin_only"`、虚线 `.bubble-stealth` + `🔒 仅内部可见` 且排除外部客户未读）；「删除」二次确认触发 `DELETE`、`message_deleted` SSE 实时清 DOM/IndexedDB/指向引用草稿；普通客户态严禁渲染入口与发送 `admin_only`，Web Vitest **26 文件 `156/156`** 全绿 | P0 |
| TC-WEB-31 | Web/桌面端管理员成员列表实时在线多端与最后离线端类型展示（`X-Jianqiao-Client` / `?client=`） | #236 / #237 | `members.js` + `client.js` + `sse.js` + `RoomMembersDrawer.vue` + `ChatWorkspace.vue`：`detectClientType()` 自动判定 `web_pc` / `web_mobile` / `desktop`，REST 与 `multipart` 上传携带 `X-Jianqiao-Client`、SSE URL 透传 `?client=`，OSS 预签名 `PUT` 严格零附带；仅 `isAdmin=true` 成员抽屉（`#roomMembersDrawer`）按固定顺序展示在线多端（`.rmd-client-pill.is-online`）或最后离线端（`.rmd-client-pill.is-offline`），项目助手与普通客户态严格零渲染；`1280×800` 浅色与 `390×844` 深色双视口零溢出，Web Vitest **27 文件 `166/166`** 全绿 | P0 |
| TC-WEB-32 | Web 端微信风视频封面预览卡、可拖拽缩放独立浮窗与桌面原生窗口降级 | #240 / #241 | `videoPlayer.js` + `VideoPlayerWindow.vue` + `ChatWorkspace.vue` + `App.vue` + `legacy.css`：消息气泡渲染 `.msg-video-card`（不再内联 `<video controls>`）；`1280×800` 点开非阻塞 `#videoPlayerWindow.is-floating` 验证标题栏拖拽/角点缩放/最大化还原/倍速（`0.75x~2x`）/下载/`Esc`/收 `message_deleted` SSE 自动关闭；桥接 `openVideoPlayer` 返回 `{ ok:false }` 或抛异常无缝降级 Web 浮窗；`/app?video_window=1` 独立模式零 ChatShell 零 SSE、支持 `#videoPinBtn` 置顶联动并拒载 `..` 或 `/` 等非法参数；`390×844` 渲染全屏紧凑播放器 `.is-compact` 零溢出且 Web Vitest **28 文件 `173/173`** 全绿 | P0 |
| TC-WEB-33 | 独立视频窗口冷启动隔离、防主页面劫持与播放加载超时/容错加固 | #248 / #249 | `main.js` + `index.html` + `App.vue` + `videoPlayer.js` + `ChatShellApp.vue` + `ChatWorkspace.vue` + `VideoPlayerWindow.vue`：`router.isReady()` 后挂载 + `resolveAppShellView` 杜绝 `START_LOCATION` 误挂 `ChatShellApp`、独立窗跳过 SW 注册、`ChatShellApp` 增 `isUnmounted` 异步防漂移与 `hasOpenVideoPlayer()` 阻止看视频时热更；`<video>` 增 `loadeddata/canplaythrough/timeupdate` 与 `VIDEO_LOAD_TIMEOUT_MS=15000` 看门狗、`.is-loading` `pointer-events: none`、`NotAllowedError` 优雅解除遮罩、按 `MediaError.code` 精准中文提示及桌面报错态「重试加载 / 本机播放器打开 / 下载原视频」三按钮，Web Vitest **28 文件 `175/175`** 全绿 | P0 |

---

## 二、详细验收测试用例

### 1. Android 原生登录、统一短信验证码与 Cookie/Token 持久化（Issue #4, #5 & #23）

#### TC-AUTH-01：管理员原生密码登录、校验与登出（v1.x ~ v2.0 历史基线，v2.1.0 起由 TC-AUTH-05/06 取代）
- **前置条件**：App 已安装且处于未登录状态，后端服务 `https://chat.aibbm.cn` 可达。
- **操作步骤**：
  1. 启动 App，选择管理员登录 Tab，输入正确管理员密码与坐席名称（`staff_name`）提交。
  2. 观察登录后是否进入会话列表，并检查 `POST /api/admin/login` 返回的 `session_token` 及 `GET /api/admin/me` 校验结果。
  3. 点击登出操作。
- **预期结果**：
  1. `POST /api/admin/login` 保持管理员密码登录流程完全不变，返回成功并下发 `webchat_admin_session` Cookie 与 JSON `session_token` 字段，原生界面直接跳转至会话列表（无 WebView 页面）。
  2. 原生端携带 `X-Admin-Session: <session_token>` 请求头（及持久化 Cookie）请求 `GET /api/admin/me` 校验通过，展示当前管理员身份。
  3. 登出调用 `POST /api/admin/logout` 成功，本地登录态、`session_token` 与会话 Cookie 清除，页面退回原生登录页。

#### TC-AUTH-02：客户手机号 + 短信验证码登录、401 过期处理与登出（#5，v2.0 历史基线，v2.1.0 起由 TC-AUTH-05/06 取代）
- **前置条件**：App 处于未登录状态；服务端已配置短信服务且测试手机号可用。
- **操作步骤**：
  1. 进入原生登录页「客户登录」Tab，确认界面包含 11 位手机号输入框、验证码输入框、「获取验证码」按钮、可选昵称输入框与「登录」按钮，且不再使用旧版免验证码 `POST /api/users/identify`。
  2. 输入有效 11 位大陆手机号点击「获取验证码」，收到短信后输入 6 位验证码（及可选昵称），点击「登录」。
  3. 验证登录成功后 `GET /api/users/me` 及后续 API/SSE 请求头。
  4. 模拟服务端会话失效（返回 `401`），观察客户端行为；再次登录后执行登出操作。
- **预期结果**：
  1. 客户端调用 `POST /api/users/sms/login`（请求体含 `phone`、`code`、`nickname`、`current_room_token`、`local_tokens`），返回 HTTP 200 及 `session_token`、`user`（脱敏手机号 `phone_masked`、`user_id`、`nickname`）、`rooms[]`。
  2. 原生端安全持久化保存 `session_token` 与用户信息，后续所有 API 与 SSE 请求均自动携带 `X-User-Session: <session_token>` 请求头；`GET /api/users/me` 校验通过并渲染用户会话列表。
  3. 遇到 `401` 会话过期时清除本地失效凭证并优雅退回登录页，不崩溃或死循环请求；主动登出调用 `POST /api/users/logout` 并清除本地鉴权状态。

#### TC-AUTH-03：Cookie 与 `X-*-Session` 请求头持久化及后台共享
- **前置条件**：已在 TC-AUTH-01 或 TC-AUTH-02 成功登录。
- **操作步骤**：
  1. 彻底杀掉 App 进程后重新冷启动。
  2. 观察前台 HTTP / SSE 请求是否稳定携带 `X-Admin-Session` / `X-User-Session` 请求头（及持久化 Cookie），并检查 `ChatPushService` 后台服务鉴权状态。
- **预期结果**：
  1. 冷启动后 `SharedPreferences` / `CookieManager` 持久化生效，无需重新输入账号密码或重新收验证码即可直接进入会话列表。
  2. `ChatPushService` 与前台 HTTP / SSE 客户端共享同一套持久化会话凭证（`X-Admin-Session` / `X-User-Session` 及 Cookie），鉴权请求不出现 `401 Unauthorized`。

#### TC-AUTH-04：Android 短信验证码发送、倒计时与风控错误提示（#5 / #23）
- **前置条件**：App 处于统一短信登录页（`LoginView`）。
- **操作步骤**：
  1. 输入非法手机号（如少于 11 位或非 `1` 开头）点击「获取验证码」或「登录」。
  2. 输入合法 11 位手机号点击「获取验证码」，观察按钮状态与倒计时，尝试连续点击。
  3. 分别验证服务端异常/风控响应展示：冷却未结束再触发（`429 SMS_COOLDOWN` 带 `retry_after`）、频控上限（`429 SMS_RATE_LIMITED`）、未配置/网关失败（`503 SMS_NOT_CONFIGURED` / `502 SMS_SEND_FAILED`）、验证码格式错误/空码（`400 INVALID_CODE_FORMAT` / `SMS_CODE_REQUIRED`）、验证码错误（`401 SMS_CODE_INVALID`）及连错 5 次锁定（`429 SMS_VERIFY_LOCKED`）。
- **预期结果**：
  1. 发送成功后 `POST /api/users/sms/send` 返回 `cooldown_seconds`（默认 60s）与 `phone_masked`，「获取验证码」按钮进入倒计时并置灰禁用，防止重复点击。
  2. 遇到 `429 SMS_COOLDOWN` 时按服务端返回的 `retry_after` 秒数同步倒计时。
  3. 所有错误场景均清晰展示服务端返回的 `error` 文案（如锁定、频控或验证码无效提示），UI 无闪退或卡死。

#### TC-AUTH-05：Android 统一短信登录界面（移除分 Tab 与管理密码框）（#23，对接 `#IL0GOD`）
- **前置条件**：App 升级至 `v2.1.0`（`versionCode=7`）且处于未登录状态。
- **操作步骤**：
  1. 启动 App 进入 `LoginView`，检查整个登录界面所有输入框、按钮与文案。
  2. 分别校验空手机号、非法手机号、合法手机号但空验证码点击「登录」的前端拦截提示。
- **预期结果**：
  1. 页面已彻底移除「客户登录 / 管理员登录」角色切换 Tab、坐席名称框及管理员密码框，界面无任何密码登录入口。
  2. 仅保留单一「11 位中国大陆手机号」输入框、「6 位短信验证码」输入框、「获取验证码」按钮、统一「登录」按钮及引导文案「手机号验证码登录，系统将自动识别您的身份」。
  3. 本地未登录态直接拦截非法手机号与空验证码并展示清晰提示，不触发无效网络请求。

#### TC-AUTH-06：Android 统一登录按 `role` 自动分流、会话隔离与联动（#23，对接 `#IL0GOD`）
- **前置条件**：分别准备管理员白名单手机号与普通客户手机号；可选先以旧角色登录一次以验证角色切换隔离。
- **操作步骤**：
  1. 使用管理员白名单手机号 + 短信验证码提交登录（`POST /api/users/sms/login` 返回 `role: "admin"`、`session_token`、`staff_name`、`phone_masked`），检查持久化凭证、拉取列表与 SSE 订阅。
  2. 退出后改用普通客户手机号 + 短信验证码提交登录（返回 `role: "user"`、`session_token`、`user`、`rooms`），再次检查凭证与前一次管理员会话清理情况。
  3. 在两种登录态下分别打开「扫一扫」（`QrScanActivity`）验证扫码授权角色。
- **预期结果**：
  1. `Models.parseSmsLoginResult` 正确解析 `role`（缺失时默认兼容 `user`）；当 `role == "admin"` 时 `ApiClient.userSmsLogin` 清除旧客户会话（`clearRoleSession(ctx, true/false)` 及客户本地信息）、持久化 `X-Admin-Session` 与 `webchat_admin_session`，调用 `GET /api/admin/me` / `/api/admin/rooms` 并启动 `/api/admin/events` SSE 与推送服务（展示常用/不常用分区与未读红点）。
  2. 当 `role == "user"` 时清除旧管理员会话、持久化 `X-User-Session` 与 `webchat_user_session`，调用 `GET /api/users/me` 并启动 `/api/users/events` SSE。
  3. 两种身份进入 `QrScanActivity` 均携带对应 `as_role`（`"admin"`/`"user"`）与有效会话头完成扫码授权。

#### TC-AUTH-07：Android 极简弹窗登录引导、首次昵称弹窗与普通用户单项目直进（#56 / PR #57）
- **前置条件**：App 升级至 `v2.4.2`（`versionCode=12`）；核验 `LoginOnboardingPolicy.kt`、`LoginOnboardingPolicyTest.kt`、`LoginView.java` 与真机无损升级行为。
- **操作步骤**：
  1. 检查登录首屏输入框布局，并在短信发送失败返回 `403`（`missing_invite` 或 `invalid_invite`）时观察专属项目链接弹窗。
  2. 验证填写专属项目/房间 URL 确认后携带 `invite_token` 重新提交短信发送，以及首次登录返回 `need_nickname=true` 时弹窗调用 `POST /api/users/nickname` 保存昵称。
  3. 分别以「普通用户且仅 1 个房间」与「管理员或多房间用户」账号登录，观察落地页面流向（`LoginOnboardingPolicy` 单项目直进判断）。
- **预期结果**：
  1. 首屏精简为手机号 + 验证码输入，仅在命中 `missing_invite`/`invalid_invite` 时弹出专属项目链接框（`resolveSmsInvitePromptDecision`），填写合法链接或 token 后透传自动重发。
  2. 命中 `need_nickname` 时弹窗要求补填昵称后再进入工作区。
  3. 普通用户且仅加入 1 个房间时跳过列表页直进聊天页（`shouldAutoEnterSingleRoom` 返回 `true`），管理员与多房间用户保留列表页分区视图。

---

### 2. 会话列表、未读小红点与 99+ 计数（Issue #4）

#### TC-ROOM-01：常用 / 不常用会话列表分区及字段契约展示
- **前置条件**：账号下存在多条会话，分别包含 `is_frequent == true`、`message_count > 0`、`unread_count > 0`、本地置顶以及 `is_frequent == false && message_count == 0 && unread_count == 0` 的会话。
- **操作步骤**：
  1. 管理员登录拉取 `GET /api/admin/rooms?include_archived=0`（客户登录拉取 `GET /api/users/me` 中的 `rooms[]`）。
  2. 检查接口返回的 `last_read_msg_id`、`unread_count`、`is_frequent`、`last_sender_*`（如 `last_sender_name`、`last_sender_role`）字段，以及「常用」与「不常用」两个分区的会话归类和摘要信息（`last_preview`、`last_message_at`、最后发送人）。
- **预期结果**：
  1. `GET /api/admin/rooms` 正确返回 `last_read_msg_id`、`unread_count`、`is_frequent`、`last_sender_*` 字段；归档会话（`archived == true`）不出现在默认列表中。
  2. 满足 `is_frequent == true` 或 `message_count > 0 || unread_count > 0` 或本地置顶的会话归入「常用」分区，其余归入「不常用」分区；长按会话条目可切换本地常用置顶状态（提示「已置入常用会话」/「已取消常用置顶」）。
  3. 两个分区均能正常展开/滚动并展示分区标题统计（如 `常用会话 (N)`、`未读 X`）及最新消息预览（`last_sender_name: last_preview`）与发送时间。

#### TC-ROOM-02：常用 & 不常用两区未读小红点与 `99+` 条数展示
- **前置条件**：构造或准备以下三类未读数会话，且分别出现在「常用」与「不常用」分区中：
  - `unread_count == 0`
  - `1 <= unread_count <= 99`（如 `3`）
  - `unread_count > 99`（如 `120`）
- **操作步骤**：
  1. 刷新会话列表，分别观察「常用」分区和「不常用」分区的会话条目角标。
- **预期结果**：
  1. **「常用」和「不常用」两个分区**在 `unread_count > 0` 时均准确显示未读小红点与未读数字（如 `3`）。
  2. 当 `unread_count > 99` 时，角标展示 `99+` 而非截断或溢出。
  3. 当 `unread_count == 0` 时，不显示未读小红点。

#### TC-ROOM-03：进入会话单调已读清零（`#IL0EIP` 契约）
- **前置条件**：某会话当前 `unread_count > 0`（最新消息 ID 为 `M2`），列表显示小红点与未读数。
- **操作步骤**：
  1. 点击该会话进入原生聊天详情页，观察上报的 `last_read_msg_id`。
  2. 返回会话列表页，观察该会话未读角标变化并再次刷新列表。
  3. 验证单调性：通过接口或并发场景发送一个更小的 `last_read_msg_id`（`M1 < M2`）至 `POST /api/admin/rooms/read` 或 `POST /api/users/rooms/read`。
- **预期结果**：
  1. 进入会话后客户端携带 `X-Admin-Session` / `X-User-Session`（及 Cookie）调用 `POST /api/admin/rooms/read`（管理员）或 `POST /api/users/rooms/read`（客户），传入 `room_token` 与当前最新 `last_read_msg_id`（`M2`），服务端执行单调已读清零并广播 SSE `event: read`。
  2. 返回会话列表后，该会话小红点与未读计数立即清零；刷新列表后服务端 `unread_count == 0` 且 `last_read_msg_id == M2`。
  3. 提交较小的 `M1 < M2` 时，服务端 `last_read_msg_id` 保持单调不回退，已读会话不会重新变成未读。

#### TC-ROOM-04：对话列表页 1:1 复刻网页端视觉与摘要去重（#29）
- **前置条件**：已登录进入会话列表首页（`v2.2.0`+），存在带不同房间名（中文与英文）及 `last_preview` 已含发送人前缀的会话。
- **操作步骤**：
  1. 检查顶栏布局与交互：点击放大镜搜索图标过滤会话，点击 `⊕` 图标菜单弹出「扫一扫」「刷新列表」。
  2. 检查三段式胶囊 Tab：`全部(N)` | `常用(N)` | `不常用(N)` 切换及未读红点角标。
  3. 检查列表行头像（48dp 圆角方形双字/双字母多色）、摘要前缀、时间戳格式与文字起对齐 1px 分割线，以及底部「消息 / 配置」双 Tab 栏。
- **预期结果**：
  1. 顶栏居中显示 `舰桥`，右侧仅搜索与 `⊕` 线性图标，无旧版 4 个方块大按钮；搜索过滤与 `⊕` 菜单项均正常可用。
  2. 三段胶囊 Tab 准确切换过滤且红点/数字（`>99` 显示 `99+`）准确展示。
  3. 头像为 48dp 圆角方形（`10dp` 圆角）、双汉字/双大写字母、稳定 6 色哈希配色且未读红点在头像右上角（无底部重复 `X条未读`）；若 `last_preview` 已含 `senderName:` / `senderName：` 前缀则不重复拼接（消除 `项目助手: 项目助手:` Bug）；时间显示今天 `HH:mm` / 昨天 `昨天` / 更早 `MM-dd`；底部双 Tab 栏可流畅切换消息列表与配置页。

#### TC-ROOM-05：会话列表摘要剥离 Markdown 符号与空消息房间隐藏时间戳（#37 / #41）
- **前置条件**：会话列表中存在最后一条消息包含 Markdown 语法（如 `###`、服务端折行压缩后的行内 `： ### 1.`、截断未闭合的 `**...*` 或孤立尾 `*`、`**加粗**`、`__加粗__`、`` `code` ``、`[链接文本](url)`、`~~删除线~~`、`> 引用`、列表符号及 `#41` / `C#` / `2 * 3 = 6` / `snake_case`）的房间，以及摘要为 `暂无消息` 的历史空消息房间。
- **操作步骤**：
  1. 在「全部」「常用」「不常用」列表页逐行核对会话摘要与右侧时间列。
  2. 核对 `MarkdownPreviewFormatter.formatPreview` 与 `Models.RoomInfo.hasMessagesForPreview` 单元测试用例。
- **预期结果**：
  1. 标准 Markdown 修饰符（`###`、行内空白/中文标点后置 `### `、`**`、`` ` ``、`~~`、`>`、`[text](url)`）及服务端截断残留的孤立尾 `*` 在单行摘要中洁净剥离为纯文本，同时 `#41`、`C#`、`2 * 3 = 6` 与 `snake_case_name` 保持完整不被误删。
  2. `暂无消息`（`!hasMessagesForPreview()`）的空消息房间隐藏右侧时间戳（`View.GONE`），不再显示 `昨天` 等陈旧日期。

#### TC-ROOM-06：移除「常用/不常用」分类与微信式多会话有序置顶、持久化及新消息上浮（#74 / PR #75）
- **前置条件**：Android `v2.4.4`（`versionCode=14`）已登录多会话账号（至少存在 `A/B` 两个非顶部会话），核验 `RoomListSortHelper.kt`、`RoomListSortHelperTest.kt`、`RoomListView.java`、`ApiClient.java` 与 `MainActivity.java`。
- **操作步骤**：
  1. 检查「消息」列表首页顶部栏与列表区域，确认已彻底移除「全部 / 常用 / 不常用」三段胶囊 Tab 栏，仅保留居中「舰桥」与搜索/`⊕` 图标，同时检查底栏「消息」红点是否汇总全部未归档会话未读数。
  2. 长按会话 `A` 弹出对话框并点击「置顶聊天」，观察列表顺序、行底色（`bgPinnedRow`）与「置顶」徽章；随后再长按另一非置顶会话 `B` 点击「置顶聊天」，核对 `[B, A]` 先后顺序。
  3. 对应用执行强行停止（`am force-stop cn.aibbm.jianqiao`）后冷启动 `MainActivity`，确认 `[B, A]` 置顶排序是否持久保留（`pinned_rooms_ordered_v2` JSON `{version:2,order}`，并兼容迁移历史无序 `Set<String>`）；再依次长按 `B` 与 `A` 选择「取消置顶」恢复原始列表。
  4. 在 `RoomListSortHelperTest` 及列表搜索、`MainActivity` 收/发消息更新路径核验普通区新消息实时上浮与搜索置顶分区逻辑。
- **预期结果**：
  1. 页面不存在任何「全部 / 常用 / 不常用」分类 Tab，底栏「消息」红点准确等于全部未归档房间未读数之和；点击右上角放大镜展开行内搜索框，点「取消」收起恢复列表。
  2. 置顶 `A` 后 `A` 立即升至第 0 行并呈现柔和置顶底色（浅色 `#F3F3F3` / 深色 `#242424`）及绿色「置顶」标识；再置顶 `B` 后，**`B` 严格排在 `A` 上方（`[B, A]`，后置顶排在早置顶上面）**；再行长按已置顶会话弹出「取消置顶」，取消后恢复普通区时间排序。
  3. 强停冷启动后 `[B, A]` 顺位保持不变（同时 `ChatPushService` 恢复前台常驻）；`RoomListSortHelper.filterAndSortRooms` 在普通区收/发消息（`applyMessageUpdate` + `last_message_at` / `last_message_id` 倒序）后将最新会话实时排到普通区第 1 位（严格位于置顶区下方），关键词搜索同样维持置顶区与普通区两区序。

#### TC-ROOM-07：长按会话置顶/取消置顶标准双按钮确认弹窗与高对比确认按钮（#79 / PR #80）
- **前置条件**：Android `v2.4.5`（`versionCode=15`）已登录多会话账号（至少存在一个未置顶会话），核验 `RoomListSortHelper.buildPinConfirmDialogSpec`、`RoomListSortHelperTest.kt` 与 `MainActivity.showRoomPinDialog`。
- **操作步骤**：
  1. 在当前（浅色/深色）模式下长按一个未置顶普通会话，观察弹出的 `AlertDialog` 标题、正文文案与底部按钮样式。
  2. 点击底部右侧确认按钮，核对列表置顶结果与 Toast 提示；再长按该已置顶会话，观察「取消置顶」确认弹窗，先点击「取消」确认状态不变，再长按并点击「确认取消」恢复列表。
  3. 核验 `RoomListSortHelperTest.buildPinConfirmDialogSpec_formatsPinUnpinAndFallbackName` 单元测试（含名称空白/null 回退为「该会话」）。
- **预期结果**：
  1. 未置顶会话长按弹出标准双按钮 `AlertDialog`：标题「置顶聊天」、正文「确定将「`<会话名>`」置顶到会话列表顶部吗？」、底部清晰可见灰色「取消」与加粗微信绿（`#07C160`）「确认置顶」按钮。
  2. 点击「确认置顶」立即弹出「已置顶聊天」并置顶到列表第 0 行；已置顶会话长按弹出「取消置顶」确认弹窗（正文「确定取消「`<会话名>`」的置顶吗？」、底部灰色「取消」+ 微信绿加粗「确认取消」），点「取消」仅关闭弹窗且保留置顶，点「确认取消」立即弹出「已取消置顶」并无损复原。
  3. 当会话名称为空白或 `null` 时，`buildPinConfirmDialogSpec` 自动回退为「该会话」，单元测试全部通过。

#### TC-CFG-01：独立「配置」页面功能、底部导航常驻与保活设置（#29）
- **前置条件**：已登录状态下停留在「消息」列表首页，底部显示「消息 / 配置」双 Tab 导航栏。
- **操作步骤**：
  1. 从「消息」点击底部导航栏右侧「配置」Tab，核对底部导航栏是否仍常驻可见。
  2. 点击底部「消息」Tab（以及点击系统返回键），验证是否能丝滑切回消息列表首页。
  3. 切回「配置」页，检查账号信息卡片与推送/保活状态区块；点击系统通知权限跳转、电池优化/保活引导、检查更新、清理缓存与扫一扫快捷入口。
  4. 点击底部「退出登录」按钮并观察确认弹窗。
- **预期结果**：
  1. 切入「配置」页后，底部「消息 / 配置」双 Tab 导航栏必须**常驻可见且不被遮挡或隐藏**（严禁出现网页端曾报障的进入配置页后底部导航消失退不出问题）。
  2. 点击「消息」Tab 或按系统返回键均可立即丝滑切回消息列表页，不丢失页面状态或触发重复加载闪烁。
  3. 账号卡片准确展示当前登录身份（管理员/客户）、脱敏手机号或昵称；显示当前版本号（`v2.2.0`）、前台推送服务状态、本地缓存大小；通知权限跳转（`Settings.ACTION_APP_NOTIFICATION_SETTINGS`）、检查更新、清理缓存与扫一扫均可用无崩溃。
  4. 退出登录弹出确认弹窗，确认后清除本地凭证并退回登录页。

#### TC-CFG-02：后台保活实时状态与一键电池优化/小米自启动及加锁向导（#65 / PR #66）
- **前置条件**：Android `v2.4.3`（`versionCode=13`）声明 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 与 `WAKE_LOCK`；核验 `KeepAliveHelper.kt`、`KeepAliveHelperTest.kt`、`ConfigView.java`。
- **操作步骤**：
  1. 进入「配置」页观察「后台保活与电池优化」状态标签（是否已加入系统电池优化白名单）。
  2. 点击该条目弹出三步保活向导对话框，依次点击测试：
     - 「1. 一键忽略电池优化（已放行/未放行）」；
     - 「2. 去开启自启动 / 无限制省电（适配小米等机型）」；
     - 「3. 查看多任务加锁提示」。
  3. 核验 `KeepAliveHelper` 对 Xiaomi/Redmi/POCO、Huawei/Honor、OPPO/OnePlus/realme、vivo/iQOO 及通用机型的厂商 Intent 路由与兜底逻辑。
- **预期结果**：
  1. `KeepAliveHelper.isIgnoringBatteryOptimizations` 为 `true` 时显示绿色「已放行」（点击项 1 提示无需重复设置），为 `false` 时显示橙色「建议设置」；每次回到应用（`MainActivity.onResume`）自动刷新状态。
  2. 项 1 优先拉起 `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`（小米/部分 ROM 自动跳转省电策略详情页），异常回落系统电池优化列表或应用详情页；项 2 在 Xiaomi/Redmi 机型直达 `AutoStartManagementActivity` / `HiddenAppsConfigActivity` 等自启动或无限制省电页且失败必有 `ACTION_APPLICATION_DETAILS_SETTINGS` 兜底，全程零崩溃；项 3 展示对应厂商的多任务加锁与省电四步引导文案。

---

### 3. SSE 多端实时同步（Issue #4）

#### TC-SSE-01：`event: message` 实时推送同步
- **前置条件**：App 端已建立 SSE 连接（管理员 `GET /api/admin/events` / 客户 `GET /api/users/events`）。
- **操作步骤**：
  1. 停留在**会话列表页**时，由另一端（Web/另一台设备）向某会话发送新消息。
  2. 进入该**聊天详情页**后，再由另一端发送新消息。
- **预期结果**：
  1. 在列表页时，对应会话的 `last_preview`、`last_message_at` 实时更新，且未读小红点/计数自动 `+1`（无需手动下拉刷新）。
  2. 在聊天详情页时，新消息实时追加到对话流中，不重复渲染、不丢消息。

#### TC-SSE-02：`event: read` 多端已读同步
- **前置条件**：App 端已建立 SSE 连接（管理员 `GET /api/admin/events` / 客户 `GET /api/users/events`）并停留在会话列表页，某会话显示未读数 `> 0`。
- **操作步骤**：
  1. 在另一端（如 Web 后台或同一账号另一设备）打开该会话并触发 `POST /api/admin/rooms/read` 或 `POST /api/users/rooms/read`。
  2. 观察 App 端会话列表变化。
- **预期结果**：
  1. App 端收到服务端广播的 `event: read` 后，自动更新本地 `last_read_msg_id` 并将该会话未读小红点与条数清零，与另一端保持一致。

#### TC-SSE-03：后台常驻服务权重升级、断网切换重连、`JobScheduler` 守护与 `system` 弹窗静默（#65 / PR #66）
- **前置条件**：已登录账号并在真机运行 `v2.4.3`（`ChatPushService`、`PushKeepAliveJobService`、`BootReceiver`、`KeepAliveHelper`）；停留在其他房间或应用退居后台。
- **操作步骤**：
  1. 通过 `adb shell dumpsys notification --noredact`、`dumpsys activity services cn.aibbm.jianqiao` 与 `dumpsys jobscheduler` 检查通知渠道、前台服务与周期守护任务。
  2. 将 App 按 Home 键退居后台静置观察进程与服务存活；切换 Wi-Fi / 移动网络并核对 `ConnectivityManager.NetworkCallback` 重连逻辑。
  3. 分别向非当前房间推送普通人类/AI 消息（`sender_role != "system"`）与 `system` 系统通知（`sender_role == "system" || msg_type == "system"`），核对系统通知栏行为与锁屏 `WakeLock` 释放。
- **预期结果**：
  1. 前台服务 `ChatPushService` 使用新渠道 `webchat_service_v2`（`IMPORTANCE_LOW = 2` + API 31+ `FOREGROUND_SERVICE_IMMEDIATE`），规避旧 `IMPORTANCE_MIN` 通道在 Android 8+ 不可原地提权导致小米杀停问题；`PushKeepAliveJobService`（`JOB_ID=2043`）以 `15 分钟` 周期 + `PERSISTED` + `NETWORK_TYPE_ANY` 成功调度，且登录凭证切换/登出时正确调度与取消。
  2. 退后台期间 `ChatPushService`（`isForeground=true foregroundId=1001`）与主进程持续存活不掉线；`NetworkCallback.onAvailable`（跳过首次注册回调）在网络切换恢复瞬间打断旧流并按指数退避（`2s -> 30s`）立刻重建 SSE；`onTaskRemoved` 与 `PushKeepAliveJobService.onStartJob` 捕获 Android 12+ 后台启动限制异常绝不崩溃。
  3. `KeepAliveHelper.isSystemNoticeEvent` 对 `system` 角色/类型消息静默跳过通知栏弹窗（仅人类/AI 消息弹 `webchat_messages`），构建通知期间申请 `3000ms` 超时 `PARTIAL_WAKE_LOCK` 并在 `finally` 块立即释放，`logcat` 零崩溃。

#### TC-SSE-04：应用内与跨端消除未读后系统通知栏自动同步清除及保活隔离（#130 / PR #131）
- **前置条件**：Android `v2.5.4`（`versionCode=26`，`cn.aibbm.jianqiao`），核验 `NotificationSyncHelper.kt`、`ChatPushService.java`、`MainActivity.java` 与 `NotificationSyncHelperTest.kt`；后台服务 `ChatPushService` 正在运行（前台常驻保活通知 `FOREGROUND_NOTIF_ID = 1001`、渠道 `CHANNEL_SERVICE = "webchat_service_v2"` 处于激活态）。
- **操作步骤**：
  1. 处于后台或非目标会话时，分别在聊天室 A 与 B 收到新消息通知（验证通知 ID 使用 `NotificationSyncHelper.notificationIdForRoom` 生成，区间 `[2000, 101999]` 且含 `Integer.MIN_VALUE` 哈希如 `"polygenelubricants"` 防溢出）；随后点击进入 A 聊天室（`openRoom`）或从后台切回正在查看的 A 聊天室（`onResume`）。
  2. 阅读并消除全部会话未读（`markRoomReadAsync` 本地乐观标已读 + 服务端回包 `synced.unreadCount <= 0`、`refreshRooms` 同步拉取触发 `reconcileRoomNotifications`），同时核对冷启动先加载本地 SQLite 离线缓存时（`renderRoomList(false)`）系统通知栏行为。
  3. 手机锁屏或退至后台收到 A 聊天室系统通知后，在 Web/桌面端阅读 A 聊天室触发服务端下发 `event: read`（`unread_count = 0`），核对 `ChatPushService.streamSSE` / `handleEventJSON` 后台消警及 `MainActivity.onReadEvent` 前台消警。
  4. 触发退出登录（`confirmLogout`）或会话过期（`handleAuthExpired`），核对残留消息通知清理及代码全仓 `nm.cancelAll()` 禁用约束。
  5. 运行 `.\gradlew.bat testDebugUnitTest --no-daemon` 核验 `NotificationSyncHelperTest`（4 项）与 `PackageIdentityContractTest`（3 项）。
- **预期结果**：
  1. 进入 A 聊天室或切回 A 聊天室后，系统通知栏中 A 的消息通知立即精准消除，B 的未读通知以及 `FOREGROUND_NOTIF_ID = 1001`（`webchat_service_v2`）前台保活常驻通知完好保留、绝不误删。
  2. 所有非归档会话均已读（`shouldCancelAllMessageNotifications == true`）且服务端列表同步返回后，所有消息通知（含已归档/移除会话残留消息通知）自动清零；冷启动加载本地离线缓存走 `renderRoomList(false)`，在服务端真实状态返回前不误消现有通知。
  3. 后台 `ChatPushService.streamSSE` 正确解析 `event:` 行并传给 `handleEventJSON` -> `NotificationSyncHelper.parseReadEventRoomToCancel`，跨端阅读触发 `unread_count <= 0` 后手机后台/锁屏状态自动清除对应会话系统通知。
  4. 登出或过期调用 `ChatPushService.cancelAllMessageNotifications` 遍历 `nm.getActiveNotifications()` 并严格按 `NotificationSyncHelper.isMessageNotification(id, channelId)` 过滤消除（全仓零 `nm.cancelAll()`），仅清理消息通知而完整保留 `1001` 保活通知。
  5. `NotificationSyncHelperTest` 4/4 与 `PackageIdentityContractTest` 3/3（`versionCode=26`、`versionName="2.5.4"`）全部通过。

---

### 4. 原生聊天文本/图片/文件收发（Issue #4）

#### TC-CHAT-01：会话信息与历史消息分页加载
- **前置条件**：目标会话已有超过 50 条历史消息。
- **操作步骤**：
  1. 点击进入会话，观察初始加载。
  2. 向上滑动至顶部触发历史消息翻页。
- **预期结果**：
  1. 调用 `GET /api/rooms/{token}` 获取房间信息，调用 `GET /api/rooms/{token}/messages?limit=50` 加载最新 50 条消息。
  2. 上滑加载更多时携带 `before_id=<id>` 拉取更早消息，列表位置平滑衔接不跳回底部。

#### TC-CHAT-02：发送文本消息
- **前置条件**：分别以管理员与客户身份进入聊天页。
- **操作步骤**：
  1. 输入普通文本、含换行/Emoji 文本并点击发送。
- **预期结果**：
  1. 调用 `POST /api/rooms/{token}/messages`（`Content-Type: application/json`），管理员身份请求体包含 `as_staff: true`。
  2. 消息发送成功后立即在聊天流中展示，且接收端可正常收到完全一致的文本。

#### TC-CHAT-03：发送图片与文件附件
- **前置条件**：测试机本地备有图片（`.png/.jpg`）与文档（`.pdf/.docx/.txt`）。
- **操作步骤**：
  1. 在原生聊天页选择图片发送。
  2. 在原生聊天页选择文件发送。
- **预期结果**：
  1. 调用 `POST /api/rooms/{token}/messages`（`multipart/form-data`，包含 `file` 字段及管理员时的 `as_staff`）。
  2. 上传成功后对话流正确渲染图片缩略图/文件卡片，点击可下载或打开。

#### TC-CHAT-04：附件下载与本地缓存
- **前置条件**：会话中存在附件消息。
- **操作步骤**：
  1. 首次点击附件，观察下载请求与进度提示。
  2. 退出查看器后再次点击同一附件（可尝试弱网或断网下验证缓存命中）。
- **预期结果**：
  1. 首次点击通过 `GET /api/rooms/{token}/attachments/{attID}/{fileName}` 下载并写入应用本地缓存。
  2. 再次点击直接命中本地缓存秒开，无需重复走网络下载。

#### TC-CHAT-05：微信风格极简底部输入栏与 `+` / `发送` 动态切换（#12）
- **前置条件**：已登录进入原生聊天页（`ChatView`）。
- **操作步骤**：
  1. 检查底部输入栏组件构成，确认无 `@` 按钮、无别针（📎）图标、无表情包/语音麦克风图标、无常驻「发送」按钮。
  2. 在输入框保持为空及输入纯空格/换行符时观察右侧按钮形态。
  3. 输入非空文本后观察右侧按钮切换；发送消息或手动删空文字后再次观察。
- **预期结果**：
  1. 底部仅保留自适应多行输入框（`maxLines=4`）与右侧单个动态操作位（`ChatComposerState.resolveActionButton`）。
  2. 空或仅空白字符时右侧仅显示圆形 **`+`** 按钮；输入非空文本后平滑切换为绿色 **`发送`** 按钮；发送清空或删空后立即切回 **`+`** 按钮。

#### TC-CHAT-06：微信风格 `+` 功能面板交互与分类直传（#12）
- **前置条件**：处于聊天页且输入框为空（右侧显示 `+` 按钮）。
- **操作步骤**：
  1. 点击 `+` 按钮，检查软键盘与底部功能面板状态，确认仅展示 **图片**（`image/*`）、**视频**（`video/*`）、**文件**（`*/*`）3 个入口。
  2. 依次验证收起触发：再次点击 `+`、点击输入框、点击消息列表区域、展开面板时按系统返回键。
  3. 从面板分别选取图片、视频、文件上传发送。
- **预期结果**：
  1. 点击 `+` 收起系统软键盘并展开 3 格宫格面板；再次点击 `+`、点击/聚焦输入框、触摸消息列表或按系统返回键时优先收起面板（返回键展开态不直接退出聊天页）。
  2. 3 个入口分别路由至对应 MIME 过滤器（`ChatComposerState.mimeTypeForPickKind`），选择后自动收起面板并携带 `X-Admin-Session` / `X-User-Session` 上传（上传中禁用输入控件，完成后刷新消息流）。

#### TC-CHAT-07：聊天详情页 1:1 对齐网页端视觉与引用回复（#29）
- **前置条件**：在真机（浅色与深色模式）进入包含双方多条消息与 URL 链接的聊天页。
- **操作步骤**：
  1. 检查顶栏元素与右侧 `...` 菜单功能。
  2. 对照网页端视觉核对己方与对方消息的元信息、身份标签、气泡与「引用回复」对齐方向。
  3. 点击文本消息中的 `https://` 网址链接。
- **预期结果**：
  1. 顶栏左侧为无框返回箭头 `<`，中间为绿色圆点 `●` + 加粗房间名，右侧为 `...` 更多菜单（支持刷新消息/清缓存等操作）。
  2. 自己发的消息：元信息（昵称 + 金色 `[官方]` 标签 + `MM-dd HH:mm`）严格**右对齐**在绿色气泡上方，下方右对齐轻量「引用回复」；对方消息：元信息（昵称 + 浅绿 `[项目助手]` 标签 + `MM-dd HH:mm`）严格**左对齐**在气泡上方，下方左对齐轻量「引用回复」。
  3. 消息中的网址可通过 `Linkify` 自动识别并点击打开；浅色/深色双主题对比度清晰。

#### TC-CHAT-08：图片消息纯净缩略图展示与点击零崩溃（#29）
- **前置条件**：在真机（`WKT4FIBULVQONFOJ`）进入包含图片消息与非图片文档附件的会话。
- **操作步骤**：
  1. 检查聊天流中图片消息与文件消息的 UI 结构。
  2. 从 `+` 面板选取大图/常见图片发送，随后点击聊天流中的图片缩略图进入 `DocumentViewerActivity` 并执行缩放与返回。
  3. 通过 `adb logcat -b crash -d` 检查全过程异常日志。
- **预期结果**：
  1. 图片消息以微信式纯净圆角缩略图自适应原图宽高比展示，**无外层绿色厚气泡框，无下方重复 `[附件] xxx.jpg · 点击打开/下载` 黑卡片**；视频与非图片文档保持清爽圆角文件卡片。
  2. 选图上传及点击任意图片进入全屏查看器、双指缩放及返回全程 100% 稳定零崩溃，`adb logcat -b crash` 无 FATAL 异常（修复 `getInsetsController` / OOM / EXIF / URI 权限崩溃）。

#### TC-CHAT-09：底部 `+` 面板线性图标与严格居中对齐（#29）
- **前置条件**：处于聊天页，点击底部 `+` 展开功能面板。
- **操作步骤**：
  1. 检查「图片」「视频」「文件」三个入口的图标绘制方式与对齐位置。
- **预期结果**：
  1. 采用 Canvas 自绘/矢量线性图标（相册山峰、摄像机、文件夹）置于圆角方框内，已彻底去除粗糙 `图`/`影`/`文` 汉字。
  2. 三列均分排布，每个宫格内部图标框与正下方「图片」「视频」「文件」文字标签严格垂直居中对齐，无偏左错位。

#### TC-CHAT-10：Markwon 原生 Markdown 渲染、CJK 边界规范化与长按防误触（#37）
- **前置条件**：在聊天气泡与 `.md` / `.markdown` 附件预览场景中包含多级标题、中英文/全角括号紧邻加粗（如 `**P0 加固（#86） **`、`**（重要）**`）、行内代码、代码块、GFM 表格、引用、有序/无序列表、删除线及 URL 链接。
- **操作步骤**：
  1. 在聊天流中查看双方气泡的 Markdown 渲染效果（亮色/暗色主题），并长按含链接的消息气泡触发复制。
  2. 点击 `.md` 文件进入 `DocumentViewerActivity` 检查原生 Markdown 文档排版。
  3. 运行 `./gradlew testDebugUnitTest` 核验 `MarkdownPreviewFormatterTest` 与 `CoreModelsAndContractTest`。
- **预期结果**：
  1. 全程零 `WebView`，由 `MarkdownRenderer`（基于 `Markwon 4.6.2`）在 `TextView` 上原生渲染；`normalizeForCommonMark` 自动修复中英文标点/括号紧邻 `**` 时的加粗识别且不破坏行内代码与围栏代码块；含表格/代码块/分割线消息自动切换气泡宽铺模式防列折叠；`snake_case` 不误判为斜体。
  2. 长按文本复制时 `SafeLinkMovementMethod` 拦截长按超时的 `ACTION_UP` 事件，不误跳浏览器；轻点 `http(s)/mailto/tel` 链接可安全拉起系统处理程序（异常 URL 不崩溃）。
  3. `.md` / `.markdown` 文件与 `text/markdown` 附件在 `DocumentViewerActivity` 中走 `MarkdownRenderer.renderMarkdownDocument` 排版渲染（标题底线、表格斑马纹、引用左竖线清晰）。

#### TC-CHAT-11：聊天页发送强滚真底、贴底态新消息追底与上翻保位（#41）
- **前置条件**：进入包含多屏长 Markwon 气泡与图片消息的聊天室（`ChatView`），分别构造以下交互态。
- **操作步骤**：
  1. 初次进入聊天室（含超出一屏高的末条 Markwon 长消息），检查初始落点位置。
  2. 分别处于「贴底态」与「上翻浏览历史态」时，自己发送文本/附件消息（包含 SSE 先于 HTTP 响应到达的同 ID 更新竞态场景）。
  3. 分别处于「贴底态」与「上翻浏览历史态」时，收到对方推送的新 SSE 消息。
  4. 在「贴底态」下分别点击底部 `+` 展开功能面板、点击输入框弹出系统软键盘、或底部未缓存图片异步解码展开；同时验证上翻点击「加载更早消息」（`prependMessages`）时视口位置变化。
  5. 运行 `./gradlew testDebugUnitTest` 核验 `ChatAutoScrollPolicyTest`。
- **预期结果**：
  1. 初次进入房间通过 `scrollLastChildToExactBottom` 分步像素收敛直接抵达末条消息完整底部（包括超屏长气泡的末段正文与下方「引用回复」均完整可见）。
  2. 自己发送文本或附件消息（`appendOrUpdateMessage(msg, true)`）**无论当前是否上翻**均强制重新置底并滚至真实像素底部；即使 SSE 更新抢先到达也不丢失强制滚底。
  3. 处于底部或容差（`28dp`）内时收到新消息自动平滑追至真实底部；**上翻浏览历史消息时绝不被新消息、键盘弹出或视口变化强行拽回底部**。
  4. 贴底态下弹出软键盘、展开 `+` 面板（视口高度缩小时经 `shouldSyncPinnedOnScroll` 防误清状态再触发 `shouldAutoScrollOnViewportChange`）或底部图片异步解码展高时，自动重贴真实底部；`prependMessages` 加载更早消息后保留当前阅读偏移不跳底。

#### TC-CHAT-12：聊天气泡双侧确定性圆角头像与角色配色（#48 / PR #50）
- **前置条件**：进入包含 AI 助手（`项目助手` / 房间 `bot_name`）、官方人员（`小旭` / `staff`/`admin`）及普通客户成员多方发言与图片消息的聊天室。
- **操作步骤**：
  1. 在聊天流中核对对方消息（左对齐）与己方消息（右对齐）的圆角头像展示（含文字消息与图片消息）。
  2. 运行 `./gradlew testDebugUnitTest` 核验 `ChatAvatarHelperTest`（`avatarHelperReturnsDeterministicLabelsAndDistinctRoleTones`）。
- **预期结果**：
  1. 对方消息顶部左侧、己方消息顶部右侧均显示圆角头像徽标（含图片消息）；系统通知消息不显示头像。
  2. `ChatAvatarHelper.resolve` 按角色稳定配色：AI 助手使用翠绿（`COLOR_AI_ACCENT = 0xFF059669`，默认文案 `AI`）、官方人员使用琥珀橙（`COLOR_OFFICIAL_ACCENT = 0xFFD97706`，双字缩写如 `小旭`）、普通成员按发送人名字确定性哈希映射到 7 色成员色板（`MEMBER_PALETTE`），与会话列表头像风格一致且不漂移。

#### TC-CHAT-13：`@` 选人浮层触发/过滤/补全、气泡 `@` 胶囊高亮与 `[有人@我]` 提醒（#48 / #52）
- **前置条件**：已进入包含历史发言与系统通知的聊天室；另准备含 `@当前用户` 未读消息的会话列表条目。
- **操作步骤**：
  1. 在聊天输入框输入 `@` 及中文全角 `＠`（以及局部关键词如 `＠小`、`@ali`），观察浮层候选列表与排序；随后输入邮箱（`user@example.com`）、URL（`https://example.com/@abc`）或超过 24 字符的文本。
  2. 点击浮层中某一候选人（如 `小旭`），检查输入框文本与光标位置及浮层收起状态。
  3. 查看聊天气泡（亮色/暗色主题）中对 `@成员名`、`@自己`、行内代码 `` `@小旭` ``、围栏代码块及 URL 中 `@` 的渲染效果；在会话列表检查未读含 `@自己` 摘要行。
  4. 运行 `./gradlew testDebugUnitTest` 核验 `ChatMentionHelperTest` 与 `SystemNoticeHelperTest`。
- **预期结果**：
  1. 输入有效触发字符后弹出「选择要 @ 的成员」浮层，候选顺序对齐网页端 `getMentionPool()`：房间 `botName`（默认 `项目助手 [AI]`）置顶第一、`小旭 [官方]` 第二，其后按时间倒序去重普通成员，**且严格排除 `系统通知`（`sender_role=="system"`/`msg_type=="system"`）**；邮箱、URL、空白后及超 24 字符不误触发。
  2. 点击候选人后自动替换为标准半角 `@成员名 `（含尾随空格）并将光标置后，浮层自动关闭。
  3. 气泡内已知成员 `@` 渲染为高对比度圆角胶囊（`@自己` 突出区分色），行内代码/代码块/URL/邮箱内的 `@` 不被误染；存在未读 `@自己` 消息时会话列表摘要前置加粗红色 `[有人@我] `。

#### TC-CHAT-14：微信风格居中灰色 3 行可折叠「系统通知」渲染（#52 / PR #54）
- **前置条件**：聊天室及会话列表中存在 `sender_role == "system"` 或 `msg_type == "system"` 的消息（涵盖 3 行以内短通知及超 3 行带 Markdown 链接的长通知）。
- **操作步骤**：
  1. 在聊天流中查看 3 行以内与超 3 行的系统通知卡片布局、字体与居中对齐情况。
  2. 对超 3 行系统通知点击「展开全文 ▾」，检查全文与蓝链渲染并点击链接；随后点击「收起 ▴」。
  3. 在会话列表页检查最后一条为系统通知时的单行摘要展示（含 `last_sender_name="系统通知"` 去重）。
  4. 运行 `./gradlew testDebugUnitTest` 核验 `SystemNoticeHelperTest`。
- **预期结果**：
  1. 系统通知以微信风格居中浅灰小字胶囊展示，**无头像、无左右气泡框、无「引用回复」按钮**。
  2. `<= 3` 行文本直接完整展示且不显示多余折叠按钮；`> 3` 行文本默认折叠为 3 行并居中显示 `展开全文 ▾`，点击后无闪烁展开完整 Markwon 内容与可点击蓝链并切换为 `收起 ▴`，再点即恢复折叠。
  3. 会话列表摘要按 `系统通知: <纯文本摘要>` 展示，剥离标准 Markdown 语法符且不重复拼接发送人前缀。

#### TC-CHAT-15：Markdown 宽表格原生横向滚动卡片、全屏自动横屏与极简悬浮返回（#83 / #91 / PR #92）
- **前置条件**：聊天消息或 `.md` 文档包含多列 GFM Markdown 表格（如 3~10 列宽表，可含行内 `**加粗**` / `` `代码` `` / 转义 `\|`），真机系统自动旋转可处于开启状态；同时核验 `MarkdownTableParser.kt`、`MarkdownTableParserTest.kt`、`MarkdownTableViewBuilder.kt`、`ChatView.java` 与 `DocumentViewerActivity.java`。
- **操作步骤**：
  1. 在聊天流中定位包含宽表格的消息气泡，检查表格排版、列宽与顶栏提示。
  2. 在表格区域执行左右横向滑动手势，观察右侧列露出效果及外层 `ListView` 是否发生纵向误滚动。
  3. 点击表格卡片右上角「全屏查看」进入 `DocumentViewerActivity` 表格全屏模式，核对屏幕方向、顶部区域、挖孔/导航栏安全区、左上角悬浮按钮与表头第 1 行第 1 列遮挡情况，并上下左右双向滑动浏览全部行列；随后点击左上角悬浮「← 返回」。
  4. 运行 `./gradlew testDebugUnitTest` 核验 `MarkdownTableParserTest`（含代码块内竖线严格忽略、无外竖线表格、短行补空、舒适列宽计算，以及 `resolveFullscreenConfig_*` 策略单测）。
- **预期结果**：
  1. 气泡内混合文本与表格按块顺序渲染，表格区域展示为原生 `HorizontalScrollView + TableLayout` 卡片，顶部显示「`<N>列 · <M>行 · 左右滑动`」与「全屏查看」按钮；各列宽裕横排，彻底消除单字竖排挤压，表头加粗、斑马纹、网格线与行内代码/加粗完整保留且适配深浅双主题。
  2. `TableHorizontalScrollView` 在水平滑动时调用 `requestDisallowInterceptTouchEvent(true)`，左右滑出后续列流畅且顶部栏 `y` 坐标不偏移，不与外层聊天列表纵向滚动冲突。
  3. 点击「全屏查看」打开 `DocumentViewerActivity` 后**自动切换为横屏（`SCREEN_ORIENTATION_SENSOR_LANDSCAPE`）**并启用沉浸式状态栏隐藏与挖孔安全区避让；**顶部标题栏（`headerBar` / `headerDivider`）彻底消失且不显示「复制表格」按钮**，仅左上角安全区可见极简半透明悬浮圆角 **`← 返回`** 按钮；初始状态下表头第 1 行第 1 列清晰完整不被遮挡，双向滚表流畅；点击悬浮 `← 返回` 后立即回到聊天页并**自动恢复竖屏（`SCREEN_ORIENTATION_PORTRAIT`）**。
  4. `MarkdownTableParserTest` 6 项单测 100% 通过，不含表格的普通消息走原单 `TextView` 路径零回归。

#### TC-CHAT-16：消息气泡与文件卡片边距优化及对方消息贴近右侧边缘（#103 / PR #104）
- **前置条件**：Android `v2.4.9`（`versionCode = 19`）已登录进入聊天详情页，消息流中包含对方（含项目助手）长报告消息、宽 Markdown 表格消息、短文本消息、己方短/长文本消息及长文件名文件卡片；核验 `ChatBubbleLayoutHelper.kt`、`ChatBubbleLayoutHelperTest.kt` 与 `ChatView.java`。
- **操作步骤**：
  1. 通过 `uiautomator dump` 与真机截屏核对对方长文本消息与含 Markdown 表格消息的外层消息行左右内边距及气泡右侧像素坐标（对照设备屏幕宽，如 `1080px @ 420dpi`）。
  2. 核对聊天流中短文本消息气泡的宽度包裹方式（`WRAP_CONTENT` vs `MATCH_PARENT`）及己方消息右侧头像对齐与左侧留白间距。
  3. 核对文件附件卡片（如长文件名 `.mp4`/文档）的右侧边距及文件名最大宽度（`210dp`）截断表现。
  4. 运行 `./gradlew testDebugUnitTest` 核验 `ChatBubbleLayoutHelperTest`。
- **预期结果**：
  1. 外层消息行水平内边距对称收紧为 `10dp`（`ChatBubbleLayoutHelper.ROW_HORIZONTAL_PADDING_DP = 10`）；对方消息（`!mine`）无论普通文本或全宽表格均由 `resolveTextBubbleMarginsDp(false, ...)` 返回 `rightMarginDp = 0`，长消息与宽表格气泡右边界直接贴近屏幕右侧 `10dp` 边缘（`1080px @ 420dpi` 下右缘 `1054px`，消除旧版 `28dp` 叠加导致的约 `106px` 右侧大空白）。
  2. 不含宽表格/代码块/分割线的短文本气泡继续保持 `WRAP_CONTENT` 紧凑包裹不强行拉满全行；己方普通气泡由 `resolveTextBubbleMarginsDp(true, false)` 返回 `leftMarginDp = 16, rightMarginDp = 0`（全宽消息 `leftMarginDp = 0`），右侧贴近己方头像左缘清晰美观。
  3. 文件卡片通过 `resolveFileCardMarginsDp(mine)` 对对方消息取消额外右侧留白（`rightMarginDp = 0`）、己方保留 `16dp` 左侧区分留白，文件名最大宽度放宽至 `FILE_CARD_TITLE_MAX_WIDTH_DP = 210`（减少长文件名过早省略）。
  4. `ChatBubbleLayoutHelperTest` 3 项单元测试 100% 通过。

#### TC-CHAT-17：Android 聊天室标题栏人数、底部圆角 `RoomMembersDialog` 与在线/离线实时刷新（#110 / PR #111）
- **前置条件**：Android 客户端升级至 `v2.4.11 (versionCode = 21)`，核验 `RoomMembersHelper.kt`、`RoomMembersHelperTest.kt`、`RoomMembersDialog.java`、`MainActivity.java`、`ChatView.java`、`ApiClient.java` 与 `ForegroundSseClient.java`。
- **操作步骤**：
  1. 运行 `.\gradlew.bat testDebugUnitTest` 核验 `RoomMembersHelperTest`（7 项单测）及全量单测；对比 `MainActivity` 顶栏在短标题与超长标题房间（如 `外贸 AI 海外事业部联营项目库`）的人数 `(N)` 展示。
  2. 点击聊天室右上角 `⋯` 弹出 `RoomMembersDialog`，核验「已加入 / 在线 / 离线」三项统计、在线成员（含「官方 / 我」徽章与绿点）、离线成员（灰点与相对活跃时间）、独立「常驻助手（不计入真人人数）」行及无手机号明文泄露。
  3. 分别测试面板右上角「刷新」、底部「刷新当前会话」与「清理图片与附件缓存」，并验证 `presence` SSE 实时刷新与 `v2.4.10` 视频分享零回归。
- **预期结果**：
  1. `RoomMembersHelperTest` 7/7 全绿；超长房间标题与独立计数 `(N)` 分列布局清晰不挤压截断。
  2. 底部圆角面板真实渲染线上成员与三项统计，在线/离线分组排序正确、零手机号明文暴露。
  3. 「刷新」「刷新当前会话」「清理图片与附件缓存」均正常触发无崩溃；`v2.4.10` 视频「分享」与既有保活/竖屏锁定零回归，全程 `CrashBufferLines=0 FatalHits=0`。

#### TC-CHAT-18：微信式乐观发送、失败红点重发/删除与本地 SQLite 缓存增量同步（#126 / PR #127）
- **前置条件**：Android `v2.5.3`（`versionCode=25`，`cn.aibbm.jianqiao`），核验 `LocalCacheDb.java`、`ChatSendStateHelper.kt`、`LocalSyncPolicy.kt`、`ChatView.java`、`MainActivity.java`、`ApiClient.java`、`ChatSendStateHelperTest.kt` 与 `LocalSyncPolicyTest.kt`。
- **操作步骤**：
  1. 在 `ChatView` / `MainActivity` 测试连续发送多条文字消息及图片/文件附件（含断网/服务端失败模拟），观察发送按钮是否锁死、输入框清空时机、消息左侧状态指示（`ProgressBar` 转圈 vs `#FA5151` 红色圆形 `!` 图标及 `36dp` 点击热区）及点击红点弹窗操作。
  2. 模拟弱网下先收到 `SSE` 推送已发送消息再收到 HTTP 响应（或相反顺序），核对 `ChatSendStateHelper.mergeIncomingServerMessage` 与 `reconcileSendSuccess` 是否正确去重合并。
  3. 检查 `LocalCacheDb`（`jianqiao_local_cache.db` WAL 模式、`cached_rooms`/`cached_messages`/`room_sync_meta` 表）账号隔离键 `resolveAccountKey`、应用强停重启后遗留 `STATE_SENDING` 降级为 `STATE_FAILED`、断网冷启动 `LocalSyncPolicy.resolveAuthBootDecision`、已缓存房间进房 `after_id` 增量同步计划与退出登录/401 清理逻辑。
  4. 运行 `.\gradlew.bat testDebugUnitTest --no-daemon` 核验 `ChatSendStateHelperTest`（11 项）与 `LocalSyncPolicyTest`（6 项）。
- **预期结果**：
  1. 点击发送即刻清空输入框、追加本地 `STATE_SENDING` 气泡并保持可连续输入发送（绝不锁死 `sendBtn`）；失败转入 `STATE_FAILED` 并展示红圈 `!`，点击弹出「消息发送失败」确认框提供绿色加粗 **「重新发送」**、红色 **「删除」** 与「取消」（附件重发前校验 `outbox` 本地文件存在）。
  2. `ChatSendStateHelper` 严格按 `localId` 与 FIFO 在途匹配消除 HTTP/SSE 竞态双气泡，成功后清理 `outbox` 临时附件。
  3. 断网（`httpCode == 0`）或服务端 `5xx` 冷启动时判定 `OFFLINE_CACHE_OK` 秒开本地缓存不误踢登录（仅明确 `401/403` 或服务端返回未认证才触发 `EXPIRED_401`）；强停遗留 `STATE_SENDING` 自动降级为「发送中断，请点击重试」；有缓存房间走 `INCREMENTAL_AFTER_ID`（`limit=100`, `maxPages=3`）拉取；登出/过期立即调用 `cacheDb.clearAll()` 与 `clearOutboxDir()` 彻底清库。
  4. `ChatSendStateHelperTest` 11/11 与 `LocalSyncPolicyTest` 6/6 全部通过。

#### TC-CHAT-19：聊天「＋」面板拆分四入口与「相册」多选按序批量发送（#150 / PR #151）
- **前置条件**：Android `v2.5.7`（`versionCode = 28`，`cn.aibbm.jianqiao`）已登录进入聊天室（`ChatView` / `MainActivity`）；核验 `ChatView.java`、`ChatComposerState.java`、`UiIcons.java`、`MainActivity.java`、`MediaPickerHelper.kt`、`MediaPickerHelperTest.kt` 与 `CoreModelsAndContractTest.kt`。
- **操作步骤**：
  1. 点击聊天输入框右侧 `+` 展开底部功能面板，核对宫格数量、图标（`ICON_GALLERY`、`ICON_CAMERA`、`ICON_VIDEO`、`ICON_FOLDER`）、文案与 `360dp` 窄屏/亮暗主题下排布，并检查「视频」「文件」入口既有行为。
  2. 点击 **「相册」** 分别在 Android 13+（API 33+）与 API 26–32 / 无 Photo Picker 定制 ROM 下验证拉起的系统选择器，核对 `MediaPickerHelper.shouldUseAndroidPhotoPicker`、`buildPhotoPickerIntent` 与 `buildLegacyGalleryMultiPickIntent`。
  3. 在相册中单选、多选（2~9 张）以及超限选择（如 12 张，或模拟部分 URI 不可读/重复 URI）后确认返回，检查聊天流预览顺序、串行上传状态、单张失败红点重试/删除与 `MediaPickerHelperTest` 单元测试。
- **预期结果**：
  1. 底部「＋」面板以微信同款一行 4 格等宽（`weight = 1f`，水平 padding `12dp`）清晰展示 **「相册」「拍摄」「视频」「文件」**，拍照与相册彻底分离，窄屏单行不换行不拥挤；「视频」「文件」入口零回归。
  2. Android 13+ 优先启动 `MediaStore.ACTION_PICK_IMAGES`（上限 `min(9, getPickImagesMaxLimit())`）直达纯相册多选，低版本或 `ActivityNotFoundException` 平滑降级为 `ACTION_GET_CONTENT + CATEGORY_OPENABLE + EXTRA_ALLOW_MULTIPLE = true`。
  3. `extractUrisFromResultIntent` / `extractPickedUris` 按勾选顺序去重提取，超 9 张自动截取前 9 张并提示「单次最多选择 9 张图片，已自动选取前 9 张」；后台先将整批可读图片拷贝暂存本地 outbox、再按勾选顺序全部乐观上屏并串行 `dispatchAttachmentSend`（部分不可读 URI 自动跳过并温和提示，单张失败独立红点支持重试或删除，不影响其余图片发送）。

#### TC-CHAT-20：独立「拍摄」入口高清原图、安全可写 Provider、EXIF 方向矫正与缓存清理（#150 / PR #151）
- **前置条件**：Android `v2.5.7`（`versionCode = 28`，`cn.aibbm.jianqiao`）；核验 `AndroidManifest.xml`、`AttachmentContentProvider.java`、`MainActivity.java`、`MediaPickerHelper.kt` 与 `MediaPickerHelperTest.kt`。
- **操作步骤**：
  1. 在聊天室「＋」面板点击 **「拍摄」**，依次覆盖未授权 `CAMERA`、永久拒绝权限、无可用相机应用及已授权拉起系统相机场景。
  2. 核对 `AttachmentContentProvider` `/camera/<safeFileName>` 可写路由、`downloadsRoot` 单段只读路由、`resolveSafeChildFile` 路径穿越拦截、`Intent` 的 `EXTRA_OUTPUT` + `FLAG_GRANT_WRITE/READ_URI_PERMISSION` + `ClipData.newRawUri` 与 `<queries>` `IMAGE_CAPTURE` 声明。
  3. 验证拍摄完成返回（包含 `onSaveInstanceState` / `onRestoreInstanceState` 进程重建恢复、横/竖拍含 EXIF `ORIENTATION_ROTATE_90/180/270` 照片、极少数仅返回 `extras["data"]` 缩略图降级、未登录态延迟发送）及取消拍摄/超 24 小时过期临时文件清理。
- **预期结果**：
  1. 首次点击按标准流程申请 `CAMERA` 权限，永久拒绝时弹窗引导前往系统设置开启，无相机应用捕获 `ActivityNotFoundException` 并提示「未检测到可用相机应用」；授权后直接拉起系统相机输出高清原图，零 `FileUriExposedException`。
  2. `AttachmentContentProvider` 仅对 `/camera/<safeFileName>`（`cacheDir/camera_captures/`）放行写入并严格拦截 `..`/`/`/`\`/`\0` 越权路径，既有 `/<safeFileName>` 下载分享路由严格保持只读零回归。
  3. `onSaveInstanceState` / `onRestoreInstanceState` 完整保留 `pendingCameraCapturePath` 与 `pendingCameraRoomToken`；`stageCameraCaptureWithExifFix` 自动按 `ExifInterface` 旋转/翻转像素后再入 outbox 发送（命名 `IMG_yyyyMMdd_HHmmss.jpg`），取消拍摄、入队完毕及启动/新拍前超过 24 小时遗留临时文件均及时清理；`MediaPickerHelperTest` 9/9 与 `CoreModelsAndContractTest` 4/4 全部通过。

#### TC-CHAT-21：Android 原生交互式选择题卡片与底栏「＋变发送」联动（#157 / PR #159）
- **前置条件**：Android `v2.5.8`（`versionCode = 29`，`cn.aibbm.jianqiao`）已登录进入聊天室（`ChatView` / `MainActivity`）；核验 `ChatChoiceHelper.kt`、`ChatView.java`、`ChatComposerState.java`、`ApiClient.java`、`Models.java`、`MarkdownPreviewFormatter.kt`、`ChatPushService.java`、`MainActivity.java`、`ChatChoiceHelperTest.kt`、`MarkdownPreviewFormatterTest.kt` 与 `CoreModelsAndContractTest.kt`。
- **操作步骤**：
  1. 审计 `ChatView.buildNativeChoiceCard` 与 `ChatChoiceHelper.parseChoiceJson`：在消息流同时渲染 Markdown 混排的单选（```` ```choice ````，未传 `allow_none` 且传入 `allow_custom: true`）、多选（```` ```jianqiao-choice ````）及非法 JSON 代码块，核查亮/暗双主题、窄屏不溢出与卡片内控件构成。
  2. 点击单选/多选卡片选项及「以上都不选」：验证点击不直接发送、底部输入栏上方出现紧凑绿色提示条 `choiceDraftBar`、输入栏右侧「＋」按钮切为绿色 `发送`；验证单/多选互斥、再次点击取消、点击草稿条 `×`（`clearActiveChoiceDraft`）以及切换房间/退出清框自动清理草稿恢复「＋」按钮。
  3. 分别测试：单选空文本直接点击 `发送`、多选勾选多项并在输入框填入补充文字后点击 `发送`、点击已回复卡片「重选」再改选发出，以及强杀/重进房间后历史还原与后台推送通知/引用回复摘要展示。
- **预期结果**：
  1. 零 `WebView` 原生渲染，`ChatChoiceHelper` 与网页端 `choice` v1 协议 100% 对齐（20 项上限、自动补 `A/B/C…`、默认 `allow_none = true`、忽略 `allow_custom`）；卡片内**严格无提交按钮、无自定义输入框**；非法 JSON 优雅降级为普通代码块。
  2. 点选任意选项立即将 `ChatComposerState.resolveActionButton(rawInput, true)` 切换为 `ACTION_SEND` 并显示提示条；单/多选与「以上都不选」互斥，取消选中或清除草稿且输入框为空时恢复 `ACTION_PLUS`；切换房间或 `clearInput` 自动清理 `activeChoiceDraft`。
  3. 发送调用 `ApiClient.sendTextMessage(..., replyToId)` 正确传递 `reply_to_id`，空文本直发或合并 `\n补充说明：<文字>` 发送成功后锁定为「✓ 已回复」带轻量「重选/取消」；刷新或重进按 `inferAnswerFromMessages`（含无 `reply_to_id` 标题兜底）与 `SharedPreferences`（`MAX_STORED_CHOICE_RECORDS = 200`）还原；会话预览、`Models.ChatMessage.buildQuotePrefix` 与 `ChatPushService` 通知栏均净化为 `[选择题] <题干>` 零 JSON 源码泄漏；`ChatChoiceHelperTest` 9/9、24 套件 **135/135** 全绿。

#### TC-CHAT-22：Android 相册选图 `REQ_PICK_IMAGE_MULTI` 唯一请求码与反射零碰撞契约（#169 / PR #171）
- **前置条件**：Android 升级至 **`v2.5.11`（`versionCode = 31`，`cn.aibbm.jianqiao`）**；核验 `MainActivity.java`、`AppUpdater.java`、`ConfigView.java`、`android/app/build.gradle.kts`、`MediaPickerHelperTest.kt` 与 `PackageIdentityContractTest.kt`。
- **操作步骤**：
  1. 静态审查 `MainActivity`、`AppUpdater` 与 `QrScanActivity` 中全部 `REQ_*` 常量定义以及 `startActivityForResult` / `requestPermissions` / `onActivityResult` 分支路由顺序。
  2. 在 `MainActivity.onActivityResult` 核查 `REQ_PICK_IMAGE_MULTI` 返回处理：分别覆盖正常返回单张/多张图（`data != null` 且 `picked.uris` 非空）、以及 `resultCode == RESULT_OK` 但 `data == null` 或 `picked.uris` 为空的边界场景。
  3. 运行 `cd android && .\gradlew.bat testDebugUnitTest --no-daemon`，核验 `MediaPickerHelperTest.activityRequestCodes_mainActivityAndAppUpdaterHaveZeroCollisions` 与 `PackageIdentityContractTest` 等全部 Gradle 单元测试。
- **预期结果**：
  1. `MainActivity.REQ_PICK_IMAGE_MULTI == 1006` 与 `AppUpdater.REQ_UNKNOWN_APP_SOURCES == 1003` 及 `REQ_PICK_FILE (1001)`、`REQ_NOTIF_PERMISSION (1002)`、`REQ_CAMERA_CAPTURE (1004)`、`REQ_CAMERA_PERMISSION (1005)` 严格两两互不相等；`onActivityResult` 不再发生 `AppUpdater` 截胡吞掉相册选图回调。
  2. `resultCode == RESULT_OK` 时正常进入 `MediaPickerHelper.extractUrisFromResultIntent` 批量上传；空选图场景安全提示「`未获取到所选图片，请重试`」而不静默无反应。
  3. Gradle **24 套件 `136/136`** 单元测试全绿（含反射扫描 `MainActivity` 与 `AppUpdater` 全部静态整型 `REQ_*` 常量唯一性契约及 `versionCode=31` / `versionName="2.5.11"` 校验）。

#### TC-CHAT-23：Android 管理员专属消息级「已读 / 未读」回执与实时名单明细弹窗（#201 / PR #203）
- **前置条件**：Android 升级至 **`v2.5.12`（`versionCode = 32`，`cn.aibbm.jianqiao`）**；核验 `ReadReceiptHelper.kt`、`ReadReceiptDialog.java`、`Models.java`、`RoomMembersHelper.kt`、`ForegroundSseClient.java`、`NotificationSyncHelper.kt`、`ChatPushService.java`、`ChatView.java`、`MainActivity.java`、`ReadReceiptHelperTest.kt`、`NotificationSyncHelperTest.kt` 与 `PackageIdentityContractTest.kt`。
- **操作步骤**：
  1. 运行 `cd android && .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon`，核验 `ReadReceiptHelperTest`（5 项）、`NotificationSyncHelperTest`（4 项含 `read_receipt` 不误消管理员通知）、`PackageIdentityContractTest`（3 项含 `versionCode=32` / `versionName="2.5.12"`）及全量 **25 套件 `141/141`** 单测。
  2. 静态审计 `ChatView.java`、`MainActivity.java`、`ReadReceiptDialog.java` 与 `ForegroundSseClient.java`：核查仅 `isAdmin == true` 时在官方/AI 已落库非系统消息下方渲染 `.msg-read-badge` 样式状态标签（单客户 `未读`/`已读`，多客户 `未读`/`X/Y人已读`/`全部已读`），普通客户态 `setRoomMembers` 直接忽略且不挂载点击事件。
  3. 审计实时同步与防回退契约：收到 `event: read_receipt` SSE 时调用 `ReadReceiptHelper.applyReadReceiptToMembers` 单调推进游标并同步刷新 `chatView` 与已打开的 `ReadReceiptDialog`；后台 `/members` 返回时调用 `mergeRoomMembersReadCursors` 保留更高 SSE 游标；`NotificationSyncHelper.parseReadEventRoomToCancel` 与 `ChatPushService` 严格跳过 `read_receipt` 事件。
- **预期结果**：
  1. Android Gradle **25 套件 `141/141`** 单元测试全绿，`assembleDebug` 与官方 Release 正式签名 APK（`aapt2` / `apksigner` 校验通过）无异常。
  2. 普通客户态严格零显示、零入口、零误清未读/通知；管理员态单/多客户房精准显示角标与底部 `ReadReceiptDialog`（分组展示已读时间与暂未阅读），实时 `read_receipt` 跳变不回退。

#### TC-CHAT-24：Android 方案 C 管理员视角「项目助手已读」回执与同消息多题选择题卡片防覆盖修复（#224 / PR #225）
- **前置条件**：Android 升级至 **`v2.5.13`（`versionCode = 33`，`cn.aibbm.jianqiao`）**；核验 `ReadReceiptHelper.kt`、`RoomMembersHelper.kt`、`ReadReceiptDialog.java`、`ChatChoiceHelper.kt`、`ChatView.java`、`MainActivity.java`、`ReadReceiptHelperTest.kt`（7 项）、`ChatChoiceHelperTest.kt`（11 项）、`RoomMembersHelperTest.kt`（7 项）、`NotificationSyncHelperTest.kt`（4 项）与 `PackageIdentityContractTest.kt`（3 项）。
- **操作步骤**：
  1. 运行 `cd android && .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon`，核验 Android 全量 **25 套件 `145/145`** 单元测试全绿及 `assembleDebug` 构建成功。
  2. 静态审计方案 C 助手已读回执逻辑：核验 `RoomMembersHelper` 保留 `/api/rooms/{token}/members` 顶层 `assistant` 对象；`ReadReceiptHelper` 按方案 C 对客户消息及纯内部房员工消息展示 `助手未读`/`助手已读`、纯内部房隐藏 AI 自身消息角标、客户房管理员消息主标签显示客户进度并在 `ReadReceiptDialog` 附加展示「项目助手阅读状态」，`applyReadReceiptToAssistant` / `mergeAssistantReadCursor` 严格单调防回退；普通客户态 `isAdmin=false` 严禁渲染任何角标或打开 `ReadReceiptDialog`。
  3. 静态审计多题选择题卡片逻辑：核验 `ChatChoiceHelper.ActiveChoiceDraft` 维护整条消息 `cards` 字典（勾选第 1/2/3 卡互不覆盖）、`formatMultiReplyText` 一次合并引用发送并在历史回显及 `#N` 索引歧义消解下精准还原各卡已选状态，单卡旧格式保持 100% 兼容。
  4. 核验官方 GitHub Actions Release 构建（以全新 `v2.5.16` Tag 发布，严禁复用历史 `v2.5.13` Tag 覆盖资产）：使用 `aapt2` 与 `apksigner` 校验产出 `jianqiao-android.apk` 元数据（`cn.aibbm.jianqiao`、`versionCode='33'`、`versionName='2.5.13'`）及 `CN=Jianqiao` `v2+v3` 签名证书与 SHA-256。
- **预期结果**：
  1. Android Gradle **25 套件 `145/145`** 单元测试全绿，`aapt2` / `apksigner` 与 SHA-256 独立验签通过（`version_code=33`, `version_name="2.5.13"`）。
  2. 管理员与普通客户权限隔离 100% 严格；方案 C「项目助手已读」与同消息多题选择题卡片逻辑与 Web 端行为完全对齐。

#### TC-CHAT-25：Android 系统消息彻底静默与真实未读预览保留（#228 / PR #229）
- **前置条件**：Android 升级至 **`v2.5.14`（`versionCode = 34`，`cn.aibbm.jianqiao`）**；核验 `RoomListSortHelper.kt`、`MainActivity.java`、`KeepAliveHelper.kt`、`ChatPushService.java`、`RoomListSortHelperTest.kt`（7 项）、`KeepAliveHelperTest.kt`（6 项）、`SystemNoticeHelperTest.kt`（4 项）、`NotificationSyncHelperTest.kt`（4 项）与 `PackageIdentityContractTest.kt`（3 项）。
- **操作步骤**：
  1. 运行 `cd android && .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon`，核验 Android 全量 **25 套件 `146/146`** 单元测试全绿及 `assembleDebug` 构建成功。
  2. 静态与单测审计未读计数策略：核验 `RoomListSortHelper.shouldIncrementUnreadForMessage` 对 `msg_type="system"` 与 `sender_role="system"` 一律返回 `false`；`MainActivity.java` 在非当前查看房收到系统消息时严禁增加 `target.unreadCount`（`0` 保持 `0`、`2` 保持 `2`）；`applyMessageUpdate` 在 `unreadCount > 0` 时保持现有未读会话预览与发送人时间不被系统消息覆盖；`ChatPushService.java` 经 `KeepAliveHelper.isSystemNoticeEvent` 静默跳过通知栏弹窗。
  3. 核验官方 GitHub Actions Release 构建（以全新 `v2.5.17` Tag 发布，严禁复用历史 `v2.5.14` Tag 覆盖资产）：使用 `aapt2` 与 `apksigner` 校验 `jianqiao-android.apk` 元数据（`cn.aibbm.jianqiao`、`versionCode='34'`、`versionName='2.5.14'`）及 `CN=Jianqiao` `v2+v3` 签名证书与 SHA-256。
- **预期结果**：
  1. Android Gradle **25 套件 `146/146`** 单元测试全绿，`aapt2` / `apksigner` 与 SHA-256 独立验签通过（`version_code=34`, `version_name="2.5.14"`）。
  2. 系统消息在后台与非当前房完全静默（零红点、零通知栏弹窗、不覆盖真实未读预览），普通消息未读计数与提醒 100% 零回归。

#### TC-CHAT-26：Android 管理员「隐身模式（`admin_only`）」与「单条消息删除 + 缓存抹除」（#232 / PR #233）
- **前置条件**：Android 升级至 **`v2.5.15`（`versionCode = 35`，`cn.aibbm.jianqiao`）**；核验 `Models.java`、`LocalCacheDb.java`、`ApiClient.java`、`ForegroundSseClient.java`、`ChatPushService.java`、`ReadReceiptHelper.kt`、`ChatView.java`、`MainActivity.java`、`ReadReceiptHelperTest.kt`（8 项）与 `PackageIdentityContractTest.kt`（3 项）。
- **操作步骤**：
  1. 运行 `cd android && .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon`，核验 Android 全量 **25 套件 `147/147`** 单元测试全绿及 `assembleDebug` 构建成功。
  2. 静态审计隐身模式与权限隔离：核验 `LocalCacheDb` `DB_VERSION=2` 支持无损迁移增加 `visibility` 列及 `deleteMessage`；`ApiClient` 文本与附件 `multipart` 上传在 `asStaff=true` 且 `visibility="admin_only"` 时透传该字段；`MainActivity` 仅 `isAdmin=true` 展示隐身开关并在切房/退出自动复位，引用隐身消息自动继承内部可见；`ReadReceiptHelper`（8 项单测）确保 `admin_only` 消息绝不统计外部客户未读。
  3. 静态审计单条删消息与 `message_deleted` 实时抹除：核验 `MainActivity` 仅 `isAdmin=true` 弹出长按「删除」二次确认并调用 `ApiClient.deleteRoomMessage`；`ForegroundSseClient` 解析 `event: message_deleted` 并回调 `MainActivity.onMessageDeletedEvent`，在管理员与普通客户双态下原子移除内存与 SQLite 缓存；`ChatPushService` 静默忽略 `message_deleted` 事件。
  4. 核验官方 GitHub Actions Release 构建（以全新 `v2.5.18` Tag 发布，严禁复用历史 `v2.5.15` Tag 覆盖资产）：使用 `aapt2` 与 `apksigner` 校验 `jianqiao-android.apk` 元数据（`cn.aibbm.jianqiao`、`versionCode='35'`、`versionName='2.5.15'`）及 `CN=Jianqiao` `v2+v3` 签名证书与 SHA-256。
- **预期结果**：
  1. Android Gradle **25 套件 `147/147`** 单元测试全绿，`aapt2` / `apksigner` 与 SHA-256 独立验签通过（`version_code=35`, `version_name="2.5.15"`）。
  2. 管理员与普通客户权限隔离 100% 严格，隐身消息绝不向外部客户计未读，单条删消息与 `message_deleted` 在 UI 与本地 SQLite 均实时清除且无回退。

#### TC-CHAT-27：Android 管理员成员列表实时在线多端与最后离线端类型展示及客户端上报（Issue #236 / PR #237）
- **前置条件**：安装基于 Release `v2.5.19` 构建的 Android 官方正式包（`versionName="2.5.16"`、`versionCode=36`）；准备包含多端在线成员（如 `["web_pc", "android"]`）、纯离线有记录成员（`last_client_type="desktop"`）、项目助手及普通客户角色的聊天房间，分别准备管理员账号（`isAdmin=true`）与普通客户账号（`isAdmin=false`）。
- **操作步骤**：
  1. 抓包核查 Android 端 `ApiClient.java` 所有认证 REST 请求是否携带请求头 `X-Jianqiao-Client: android`，以及 `ForegroundSseClient.java` / `ChatPushService.java` 建立 SSE 连接时是否通过 `RoomMembersHelper.appendClientTypeQuery` 附带 `?client=android`。
  2. 使用管理员账号进入房间并打开 `RoomMembersDialog`（传入 `isAdmin=true`），核对在线多端成员是否在成员姓名行下方通过 `FlowRowLayout` 渲染多个按 `desktop → android → web_pc → web_mobile` 排序的端类型标签（`PC EXE` / `安卓端` / `PC 网页` / `手机网页`）；离线成员仅显示单一最后离线端类型；项目助手分组（`isAssistant=true`）零渲染端类型标签。
  3. 切换为普通客户账号（`isAdmin=false`）进入同一房间打开成员列表，核对所有成员均不渲染任何在线/离线端类型标签。
- **预期结果**：
  1. Android Gradle **25 套件 `150/150`** 单元测试全绿（含 `RoomMembersHelperTest` 10 条、`PackageIdentityContractTest` 3 条），Release `v2.5.19` 中 `jianqiao-android.apk` 经 `aapt2` / `apksigner` 与 SHA-256 独立验签通过（`version_code=36`, `version_name="2.5.16"`）。
  2. 管理员端成员弹窗准确展示实时在线多端与最后离线端类型，项目助手及普通客户视角 100% 零泄漏。

#### TC-CHAT-28：Android 全入口附件客户端直传 OSS 与 302 跳转下载跨站鉴权头剥离加固（Issue #252 / PR #253）
- **前置条件**：检出 `origin/main@71fa1b8a`（`android/app/build.gradle.kts` 为 `versionName = "2.5.17"`、`versionCode = 37`）；核验现网 `https://chat.aibbm.cn/health` 返回 `direct_upload: true`、`max_upload_mb: 200`、`storage_mode: "oss"`；核验 `OssTransferHelper.kt`、`ApiClient.java`、`FileDownloader.java`、`MainActivity.java`、`MediaPickerHelper.kt`、`IncomingShareHelper.kt`、`LocalCacheDb.java` 及 `OssTransferHelperTest.kt`。
- **操作步骤**：
  1. **全入口直传 OSS 链路核验**：
     - 核查 Android 全部附件上传入口（相册多选、相机拍照、视频选择、文件选择、系统外部「发送到舰桥」分享）均统一汇聚至 `ApiClient.sendFileMessage`（`File` / `byte[]` 重载），执行三步直传：`POST /api/rooms/{roomToken}/uploads/presign`（`file_name` / `content_type` / `size_bytes`，带舰桥鉴权头）→ 校验公网 HTTPS `upload_url` 与 `method == "PUT"` 后直接 `PUT upload_url`（`setInstanceFollowRedirects(false)` + `setFixedLengthStreamingMode(contentLength)` + 16KB 流式读取，10 分钟读超时，严禁附加任何舰桥鉴权头）→ `POST /api/rooms/{roomToken}/messages`（携带 `upload_id`、`as_staff`，仅 `asStaff && visibility=="admin_only"` 时附带 `visibility`，同步 Cookie 并复用 `parseSentMessage`）。
     - 核查 `MainActivity.java`、`MediaPickerHelper.kt`、`IncomingShareHelper.kt`、`LocalCacheDb.java` 无冲突的硬编码小文件大小限制，与 `OssTransferHelper.DEFAULT_MAX_UPLOAD_MB = 200` 对齐。
  2. **异常状态与降级策略核验**：
     - `presign` 返回 `404` / `501`（服务端未启用直传）：自动平滑降级回退既有 `multipart/form-data` 上传；
     - `presign` 返回 `401`：直接抛出 `ApiClient.AuthExpiredException`，绝不回退 `multipart`；
     - `presign` 返回 `413`：通过 `formatTooLargeErrorMessage` 透出服务端中文超限提示或标准 200MB 限制文案并报错，绝不盲目回退 `multipart`；
     - `presign` 返回 `http://`、含 `user:pass@`、非 `PUT` 方法、缺少 `upload_id` 或私网/回环/元数据 SSRF 地址（`localhost` / `127.0.0.1` / `10.x` / `172.16-31.x` / `192.168.x` / `169.254.169.254` / `100.64.x` / IPv6 ULA/Link-Local/IPv4-mapped / 混淆整数、十六进制、八进制 IP）：直接安全拦截报错不发起上传。
  3. **302 跳转下载跨站鉴权头剥离核验**：
     - 核查 `FileDownloader.downloadToCache`、`FileDownloader.downloadAndOpen` 与 `ApiClient.fetchBytes` 全部统一通过 `ApiClient.openGetWithSafeRedirects` 发起下载；
     - 验证显式禁用自动重定向（`setInstanceFollowRedirects(false)`），支持显式跟随 `301/302/303/307/308`（最多 `MAX_REDIRECTS = 5` 跳，超 5 跳抛「下载重定向次数过多」）；
     - 验证同源重定向保留鉴权头，跨站跳转至公网 OSS 预签名直链（如 `zhihuicaochang.oss-cn-hangzhou.aliyuncs.com`）时经 `filterHeadersForTarget` 强制剥离 `Authorization`、`Proxy-Authorization`、`Cookie`、`Set-Cookie`、`X-Admin-Session`、`X-User-Session`、`X-Webchat-*`、`X-Jianqiao-Client`，且拦截 HTTPS→HTTP 协议降级与跨站私网/SSRF 目标；
     - 验证最终 200 响应的 `Content-Type` 与 `Content-Disposition`（含 `response-content-disposition` 中 `filename*=UTF-8''...` 与 `filename="..."`）由 `FileDownloader.pickFileName` 与 `AppState.resolveMimeType` 准确解析。
  4. **本地自动化测试与构建复跑**：执行 `.\gradlew.bat testDebugUnitTest --rerun-tasks --console=plain` 与 `.\gradlew.bat assembleDebug --console=plain`。
- **预期结果**：
  1. Android Gradle **26 套件 `159/159`** 单元测试全绿（0 fail / 0 err / 0 skip），其中 `OssTransferHelperTest` **9/9**（含本地 HTTP 端到端直传、404/501 回退、401/413 不回退、302 跨站剥离与重定向死循环保护）、`PackageIdentityContractTest` **3/3**（校验 `versionCode=37`、`versionName="2.5.17"`）全部通过。
  2. `assembleDebug` 构建成功产出 `app-debug.apk`，`aapt2 dump badging` 精确核对 `versionCode='37'`、`versionName='2.5.17-debug'`；Web 端与 Windows 桌面端零非预期改动；GitHub Actions 三端 CI 全绿通过。

---

### 5. 应用内原生文档与媒体浏览器（Issue #3）

#### TC-DOC-01：PDF 原生渲染与交互（`.pdf`）
- **前置条件**：聊天中包含多页 `.pdf` 附件。
- **操作步骤**：
  1. 在聊天页点击 `.pdf` 附件。
  2. 观察渲染效果、滑动翻页、缩放及页码指示器。
- **预期结果**：
  1. 直接在应用内打开 `DocumentViewerActivity`（不跳转外部浏览器或第三方 App），底层使用 `android.graphics.pdf.PdfRenderer` 原生渲染。
  2. 页面清晰无乱码，支持平滑滚动/缩放及翻页，顶部/底部页码指示（如 `1 / N`）随当前页实时更新。

#### TC-DOC-02：Word（`.docx`）原生解析与渲染
- **前置条件**：准备包含多级标题、正文段落、有序/无序列表、表格及内嵌图片的 `.docx` 文件并发送至会话。
- **操作步骤**：
  1. 点击该 `.docx` 附件在应用内打开。
- **预期结果**：
  1. 通过 `ZipInputStream` + `XmlPullParser` 解析 `word/document.xml` 在应用内原生渲染。
  2. 标题层级、段落、列表项、表格行列结构及内嵌图片均能正常展示，无崩溃或空白页。

#### TC-DOC-03：图片全屏原生查看（`.png/.jpg/.jpeg/.gif/.webp`）
- **前置条件**：会话中包含上述常见格式图片。
- **操作步骤**：
  1. 点击图片进入全屏查看器。
  2. 执行双指放大/缩小及放大后的单指拖动平移。
- **预期结果**：
  1. 全屏原生渲染图片（`.gif` 等格式可正常加载不闪退）。
  2. 双指缩放与平移手势流畅跟手，边界回弹/退出返回聊天页正常。

#### TC-DOC-04：文本与代码原生阅读（`.txt/.md/.log/.csv/.json/.yaml/.yml`）
- **前置条件**：会话中包含上述扩展名的 UTF-8 文本/代码文件（含长文本）。
- **操作步骤**：
  1. 点击文本类附件在应用内打开并上下/横向滑动。
- **预期结果**：
  1. `DocumentViewerActivity` 以原生可滚动文本视图打开，中文无乱码，长文本滚动流畅不卡顿。

#### TC-DOC-05：老格式 `.doc` 与不支持格式兜底跳转
- **前置条件**：会话中包含老式二进制 `.doc` 文件及一个未知扩展名文件（如 `.bin` 或 `.zip`）。
- **操作步骤**：
  1. 点击附件进入 `DocumentViewerActivity`。
  2. 点击页面中的「用其他应用打开」按钮。
- **预期结果**：
  1. 页面不崩溃、不白屏，展示清晰的「暂不支持应用内预览」提示界面。
  2. 点击「用其他应用打开」通过 `AttachmentContentProvider` 构造 `Intent.ACTION_VIEW`（带 `FLAG_GRANT_READ_URI_PERMISSION`），成功唤起系统应用选择器。

#### TC-DOC-06：相册级 4096px 基础解码与 `BitmapRegionDecoder` 局部原图高清放大渲染（#83 / PR #84）
- **前置条件**：会话中包含高分辨率多宫格定量图表、长截图或大尺寸静图（含不同 EXIF 旋转方向），同时包含 `.gif` 动图；核验 `ImageZoomDecodeHelper.kt`、`ImageZoomDecodeHelperTest.kt`、`ZoomableImageView.java` 与 `DocumentViewerActivity.java`。
- **操作步骤**：
  1. 在聊天流点击高分辨率大图进入 `DocumentViewerActivity` 图像查看器。
  2. 执行双击放大（`1× → 3×`）与双指捏合放大（动态上限 `8× ~ 12×`），并在放大态单指拖拽平移至图像局部文字/线条密集区。
  3. 观察停稳后局部清晰度，随后再双击复位至 `1×` 并返回聊天页；另打开 `.gif` 动图及退出页面核查内存回收。
  4. 运行 `./gradlew testDebugUnitTest` 核验 `ImageZoomDecodeHelperTest`。
- **预期结果**：
  1. 基础解码长边上限提升至 `4096px`（16MP 像素预算内优先 `inSampleSize = 1` 原分辨率解码，保留 `2048 -> 1600 RGB_565` OOM 降级兜底；API 28+ 避免 EXIF 重复旋转）。
  2. 放大或拖拽停稳 `70ms` 后，`ZoomableImageView` 通过 `BitmapRegionDecoder` 后台线程按当前视口映射回原图坐标系解码高清切片叠加绘制，文字与坐标轴锐利清晰，缩放/拖拽全程流畅无卡顿，不支持局部解码格式平滑回退且不崩溃。
  3. GIF 继续走 `AnimatedImageDrawable` 播放；退出查看器或销毁视图严格释放 `regionBitmap` 并关闭 `BitmapRegionDecoder`，`ImageZoomDecodeHelperTest` 4 项单测全部通过。

#### TC-DOC-07：应用内原生视频硬解播放器、播控交互、后台保位与横竖屏切换（#99 / PR #100）
- **前置条件**：聊天会话中包含 `.mp4`（或 `m4v/mov/webm/mkv/3gp/3gpp/ts/avi`、`video/*`）视频附件；真机系统自动旋转可处于开启状态；同时核验 `DocFormat.java`、`AppState.java`、`VideoPlaybackHelper.kt`、`VideoPlaybackHelperTest.kt` 与 `DocumentViewerActivity.java`。
- **操作步骤**：
  1. 在聊天流点击 `.mp4` 视频附件卡片进入 `DocumentViewerActivity`，等待附件缓存就绪后观察播放器渲染、画面比例、顶栏按钮与播控条。
  2. 连续观测播放时长跳动（`t1` → `t2`）及 `3.5s` 无操作自动隐匿与轻触画面重新呼出；依次点击「暂停」「播放」「重播」、拖动/点击 `SeekBar` 进度条，并点击「静音 / 取消静音」。
  3. 播放期间按系统 Home 键切回桌面后重新回到前台，检查播放状态与进度保位。
  4. 点击播控条「横屏」切换至横屏沉浸播放，检查画面比例、安全区避让与「竖屏」按钮；再测试「竖屏」按钮切回及直接从横屏点击顶栏「← 返回」退出至 `MainActivity` 聊天页。
  5. 校验异常视频解码失败路径与 `VideoPlaybackHelperTest` 单元测试。
- **预期结果**：
  1. 不再弹出「暂不支持应用内预览此文件格式」，全程零 `WebView`、零臃肿第三方播放器 SDK，由 `TextureView + MediaPlayer` 在黑色舞台区按原视频宽高比居中完整渲染且不拉伸；顶栏保留「← 返回」与「其他应用打开」。
  2. 播放时长文本（如 `00:01 / 01:33` → `00:04 / 01:33`）实时推进，播放期自动保持屏幕常亮（`FLAG_KEEP_SCREEN_ON`）并 `3.5s` 自动隐藏控制条、轻触画面可恢复显示；暂停/播放/重播（播完显示「重播」）、`SeekBar` 跳转与静音/取消静音切换均即时响应且无崩溃。
  3. 退至后台触发 `onPause` 自动暂停、释放屏幕常亮与音频焦点并保存进度，回到前台 `onResume` 准确停留在原进度（如 `00:50 / 01:33`）不回退至 `00:00`。
  4. 点击「横屏」自动切至 `SCREEN_ORIENTATION_SENSOR_LANDSCAPE` 横屏沉浸态（保持原视频比例并避让挖孔/导航栏安全区），点击「竖屏」或直接从横屏点击「← 返回」退出均自动恢复 `MainActivity` 严格竖屏（`SCREEN_ORIENTATION_PORTRAIT`）并严格释放 `MediaPlayer` / `Surface`。
  5. `VideoPlaybackHelperTest` 6 项单测 100% 通过（覆盖时长格式化、进度钳制、居中适配尺寸、SeekBar 双向换算、异常码可读中文降级提示与全视频格式识别）；异常/损坏视频走优雅降级卡片引导「用其他应用打开」且零崩溃。

#### TC-DOC-08：视频/图片/附件系统分享转发微信与保存到相册（#107 / PR #108）
- **前置条件**：聊天会话中包含 `.mp4` 视频、`.png/.jpg` 图片及 `.pdf/.docx` 等文档附件；同时核验 `AttachmentShareHelper.kt`、`AttachmentShareHelperTest.kt`、`AttachmentContentProvider.java`、`FileDownloader.java` 与 `DocumentViewerActivity.java`。
- **操作步骤**：
  1. 分别点开 `.mp4` 视频、`.png` 图片与 `.pdf` 文档进入 `DocumentViewerActivity`，核验文件加载前/就绪后顶部操作栏按钮状态与文件名宽度。
  2. 在视频播放期间点击顶栏 **「分享」**，核验视频播放状态与系统分享面板参数（`Intent.ACTION_SEND`、精确 MIME、`EXTRA_STREAM`、`ClipData`、`FLAG_GRANT_READ_URI_PERMISSION`、`AttachmentContentProvider` `DISPLAY_NAME` 扩展名保留）；取消后返回播放器。
  3. 分别在视频、图片与 PDF 预览页点击顶栏 **「⋯」** 菜单核对菜单项差异。
  4. 在视频与图片预览页点击 **「⋯ → 保存到相册」**，核验提示弹窗及系统 `MediaStore` / `/sdcard/Movies/舰桥/`、`/sdcard/Pictures/舰桥/` 落盘结果。
  5. 点击 **「⋯ → 其他应用打开」**，核验原有 `Intent.ACTION_VIEW` 系统打开方式（含播放器列表）零回归。
- **预期结果**：
  1. 顶部操作栏右侧清晰展示 **「分享」**（绿色主按钮）与 **「⋯」**（`contentDescription="更多操作"`）按钮，未就绪时置灰禁用，就绪后启用且文件名不被过度挤压。
  2. 视频播放中点击「分享」自动暂停播放并保位；调起系统 `ACTION_SEND` 分享选择器，携带精确 MIME（`video/mp4` / `image/png` 等，绝不退化为 `*/*`）、`content://cn.aibbm.jianqiao.fileprovider/...`、`ClipData` 与 `FLAG_GRANT_READ_URI_PERMISSION`（Android 10+ / MIUI 授权微信等第三方 App 读取不报错；测试机若安装微信则面板出现微信发送目标）。
  3. 视频/图片预览「⋯」菜单包含「保存到相册」「保存到下载」「其他应用打开」；PDF/DOCX 等非媒体文档预览「⋯」菜单自动隐藏「保存到相册」，仅展示「保存到下载」「其他应用打开」。
  4. 「保存到相册」后台异步通过 `MediaStore`（`IS_PENDING=1 -> 0`）写入 `Movies/舰桥/`（视频）或 `Pictures/舰桥/`（图片）并弹出中文成功提示，立即可被系统相册检索。
  5. 「⋯ → 其他应用打开」继续正常弹出 `ACTION_VIEW` 打开方式（如视频播放器列表）；`AttachmentShareHelperTest` 7 项单测全部通过。

#### TC-DOC-09：外部系统分享接收与「发送到舰桥」指定聊天室（#122 / PR #123）
- **前置条件**：Android `v2.5.2`（`versionCode=24`，`cn.aibbm.jianqiao`），`AndroidManifest.xml` 中 `.ShareReceiverAlias`（`android:label="发送到舰桥"`）已启用并指向 `.MainActivity`；同时核验 `IncomingShareHelper.kt`、`IncomingShareHelperTest.kt`、`ShareTargetDialog.java` 与 `MainActivity.java`。
- **操作步骤**：
  1. 在微信、系统相册或文件管理分别选中单文件（如 `.pdf`/`.docx`/`.jpg`/`.dwg`）、多图/多文件（含超过 `MAX_SHARE_FILES=9` 个与重复 URI）、纯文本，点系统「分享 → 发送到舰桥」或在微信/WPS 文件预览点「用其他应用打开 → 发送到舰桥」。
  2. 核对 `IncomingShareHelper.parseRawShareSpec`、`isFileViewScheme` 与 `resolveIncomingFileName` 对 `https://chat.aibbm.cn/r/...` / `/app` 链接、`content://` / `file://` URI、路径穿越字符（`../`、`:`、`*`）及无扩展名文件（如微信 `mmexport170000`）的过滤与安全清洗。
  3. 核对已登录态唤起 `ShareTargetDialog`（底部圆角弹层「发送到舰桥聊天室」）时的置顶优先排序、实时搜索过滤（`filterTargetRooms`）、清除按钮、点选聊天室弹出防误触二次确认弹窗及确认发送后的进度遮罩（「正在发送...」）与 `incoming_share` 临时缓存清理；同时核对未登录拦截暂存待发（`pendingSharePayload`）与登出清空逻辑。
- **预期结果**：
  1. Manifest 的 `.ShareReceiverAlias`（`label="发送到舰桥"`）准确覆盖 `ACTION_SEND`（`*/*`、`text/plain`）、`ACTION_SEND_MULTIPLE`（`*/*`）与 `ACTION_VIEW`（`scheme="content"`, `mimeType="*/*"`）；`IncomingShareHelper.parseRawShareSpec` 对 `https://` 深链与 `ACTION_MAIN` 严格返回 `null`，绝不劫持进房链接。
  2. 多文件自动去重并在超过 9 个时截断提示（`truncatedByLimit=true`）；临时文件拷贝至 App 私有缓存 `incoming_share/`（脱离发送方临时读权限周期），`DocFormat.sanitizeFileName` + `AttachmentShareHelper` 剥离路径穿越危险字符并按 MIME 自动补全扩展名（如 `.jpg` / `.mp4` / `.png`）；发送完、取消或 24h 超时启动时彻底清理缓存。
  3. `ShareTargetDialog` 默认置顶群排前，搜索与清除可用，点击目标群弹出防误触确认提示并带发送遮罩防连点；未登录分享先暂存 `pendingSharePayload` 并在短信/扫码登录完毕后自动续弹选群弹窗，登出同步清理；`IncomingShareHelperTest` 4 项单测全部通过。

#### TC-DOC-10：纯原生轻量 Excel（.xlsx / .csv）表格应用内浏览（#142 / PR #143）
- **前置条件**：Android `v2.5.6`（`versionCode=27`，`cn.aibbm.jianqiao`），零 `WebView`、未引入 Apache POI / JXL / EasyExcel 等重型第三方依赖，依赖清单保持 `markwon` 4.6.2、`zxing:core:3.5.3`、`junit:4.13.2`、`org.json:20240303`。
- **操作步骤**：
  1. 在聊天室点击 `.xlsx`（如含多个 Sheet、合并单元格、公式缓存值及日期/百分比数值格式的工程量清单）与 `.csv` 附件卡片进入 `DocumentViewerActivity`，核查原生表格矩阵浏览、Sheet 标签切换、顶部 `A-` / `A+` 字号缩放、横竖屏一键切换与点击单元格弹窗查看/一键复制交互。
  2. 在聊天室点击旧版二进制 `.xls` 附件，核查 `DocFormat` 识别 `isLegacyXls` 后是否正确走轻量引导降级提示与「其他应用打开」路径，且全量 `.xlsx`/`.csv`/`.docx`/`.pdf` 预览回归正常。
  3. 审计 `XlsxParser.kt` 对畸形或超大压缩包的防御阈值与单元边界测试 `XlsxParserTest`。
- **预期结果**：
  1. `.xlsx` 与 `.csv` 直接在 `DocumentViewerActivity` 内以纯原生表格网格渲染，支持多 Sheet 标签切换、公式结果显示、日期/百分比格式化、合并单元格展示、`A-`/`A+` 缩放、横竖屏切换及点击单元格弹出完整内容与一键复制，全程无需跳转 WPS 或外部应用，也不依赖系统 `WebView`。
  2. 安全上限与截断保护生效：`XlsxParser.kt` 强制限制 Zip Bomb 边界（`MAX_XML_ENTRY_BYTES = 20MB`、`MAX_TOTAL_UNZIP_BYTES = 48MB`、`MAX_CSV_BYTES = 10MB`）及预览上限（`MAX_PREVIEW_ROWS = 500`、`MAX_PREVIEW_COLS = 64`、`MAX_SHEETS = 32`），超限安全截断且不 OOM。
  3. 旧版 `.xls` 通过 `isLegacyXls` 准确识别并引导外部应用打开，不影响原有顶部「分享」与「⋯（其他应用打开）」菜单及普通文档竖屏锁定；`XlsxParserTest` 5 项单测全部通过。

---

### 6. Android 原生「扫一扫」与扫码授权登录（Issue #13 & #118，对接 `#IL0GD9`）

#### TC-QR-01：「扫一扫」入口、相机权限引导与双通道解码（#13 / #118）
- **前置条件**：App 已通过管理员或客户短信登录后停留在会话列表页（`RoomListView`）；网页端或桌面端已生成登录二维码。
- **操作步骤**：
  1. 检查会话列表顶部操作栏「扫一扫」按钮（确认未登录态不可进入）。
  2. 点击「扫一扫」进入 `QrScanActivity`，分别测试首次授权 `CAMERA` 权限与拒绝权限场景。
  3. 测试实时相机预览扫码，并测试点击「从相册选择二维码」从相册选取含二维码截图进行识别。
- **预期结果**：
  1. 仅已登录态可点击顶部「扫一扫」入口进入 `QrScanActivity`。
  2. 拒绝相机权限时展示清晰引导遮罩（「授予相机权限」「前往系统设置开启」与「从相册选择二维码」兜底），不闪退。
  3. 实时相机预览与相册图片均通过内置纯 Java `QrDecoder`（基于 `com.google.zxing:core:3.5.3`，零 `WebView`、零原生 `.so`/外网依赖）稳定解码。

#### TC-QR-02：二维码白名单拦截、设备/身份展示与确认/取消授权（#13）
- **前置条件**：已在 `QrScanActivity` 触发扫码或相册选图。
- **操作步骤**：
  1. 扫描或选取非舰桥格式二维码（如普通 `https://` 网址、空 `id` 或含非法字符/注入字符的 `jianqiao://qr-login?id=...`）。
  2. 扫描有效的网页端（`web`）或桌面端（`desktop`）登录二维码（`jianqiao://qr-login?id=<qr_id>`），观察跳转后的登录确认页。
  3. 在确认页分别测试点击「确认登录」以及点击「取消登录」/顶部「关闭」/系统返回键。
- **预期结果**：
  1. `QrLoginContract.parseQrLoginId` 严格校验 `jianqiao://qr-login?id=<qr_id>` 白名单与安全字符集，拦截非法/钓鱼二维码并提示「无效的舰桥登录二维码」，不向服务端发起请求。
  2. 合法码携带 `X-Admin-Session` / `X-User-Session` 调用 `POST /api/auth/qr/scan`，成功后进入确认页并准确展示目标端类型（「网页端」/「Windows 桌面端」）、`device_name`、有效倒计时与当前授权账号身份（管理员 / 客户）。
  3. 点击「确认登录」调用 `POST /api/auth/qr/confirm`（`approve: true`），提示成功并返回会话列表且目标端同步登录；点击「取消登录」「关闭」或按返回键调用 `approve: false` 通知目标端取消。

#### TC-QR-03：扫码授权异常状态与风控提示（#13）
- **前置条件**：构造或模拟以下服务端扫码/确认异常响应。
- **操作步骤**：
  1. 未登录/凭证失效下调用 `scan`（`401 UNAUTHORIZED`）。
  2. 扫描已被他人扫描的二维码（`409 QR_ALREADY_SCANNED`）或已过期二维码（`410 QR_EXPIRED`）。
  3. 在确认页提交时发生账号不匹配（`403 QR_ACTOR_MISMATCH`）、状态未扫码（`409 QR_NOT_SCANNED`）或过期（`410 QR_EXPIRED`）。
- **预期结果**：
  1. `QrLoginContract.parseScanResult` / `parseConfirmResult` 准确解析服务端错误码与 `error` 文案并在页面友好提示，无崩溃或按钮永久卡死，允许用户重新扫码或返回。

#### TC-QR-04：全面屏 `TextureView` `CenterCrop` 预览零变形、点击对焦/手电筒与 `ZXing` 抗摩尔纹秒扫（#118 / PR #119）
- **前置条件**：Android `v2.5.1`（`versionCode=23`，`cn.aibbm.jianqiao`），核验 `QrCameraLayoutHelper.kt`、`QrScanActivity.java`、`QrDecoder.java` 与 `QrCameraLayoutHelperTest.kt` / `QrDecoderTest.kt`。
- **操作步骤**：
  1. 核查 `QrCameraLayoutHelper.chooseBestPreviewSize` 与 `computeCenterCropLayout` 对 `16:9` / `18:9` / `20:9` / `21:9` 屏幕与 `4:3` / `16:9` 相机尺寸组合的等比矩阵及 `QrCameraLayoutHelperTest` 单元测试。
  2. 在 `QrScanActivity` 中核查 `TextureView`（`setTransform`）预览渲染、点击预览区域触发手动自动对焦（`800ms` 节流并恢复 `FOCUS_MODE_CONTINUOUS_PICTURE`）及顶栏「手电筒 / 关灯」切换。
  3. 核查 `QrDecoder` 多阶段 `com.google.zxing:core:3.5.3` 管线（`0.78f` 中心裁剪 + `HybridBinarizer`、全帧、2x/4x 盒滤波降采样抗屏幕摩尔纹 + `GlobalHistogramBinarizer`、`90°` 旋转及反色、`QrDecoderTest` 4 项单测）对手机实拍电脑屏幕高密二维码与相册选图场景的识别表现。
- **预期结果**：
  1. `QrCameraLayoutHelperTest` 4/4 通过，`effectiveScaleX == effectiveScaleY`（误差 `< 1e-4`），全面屏扫码预览等比铺满无黑边、无纵向拉伸或横向压缩。
  2. 点击预览画面触发防抖对焦后自动回切连续对焦；支持闪光灯的真机在顶栏展示「手电筒」且点击可在「手电筒 / 关灯」间正常切换、释放相机时自动复位。
  3. `QrDecoderTest` 4/4 通过，覆盖高密度登录码、微倾斜+反光渐变+LCD 摩尔纹、离轴 `90°` 旋转、反色与空白异常帧容错（全部不崩溃且毫秒级识别）。

---

### 7. 编译、CI 与既有原生能力回归（Issue #4, #3, #5, #12, #13, #23, #29, #37, #41, #48, #52, #56, #65, #74, #79, #83, #91, #99, #103, #107, #110, #115, #118, #122, #126, #130, #142, #150, #157, #162, #169, #201, #224, #228, #232, #236 & #252）

#### TC-REG-01：Android 代码约束、安全红线、全端竖屏锁定与构建发布验证
- **检查项**：
  1. 源码审查：`android/app/src/main/java/cn/aibbm/jianqiao/*.{java,kt}` 中无任何 `WebView` 引用，`git grep "cn.aibbm.webchat" -- android/` 返回空（0 残留）；不再通过 `POST /api/users/identify` 免验证码直登；全仓零 `NotificationManager.cancelAll()` 调用。
  2. 安全红线审查：仓库内无任何签名密钥文件、阿里云短信密钥（AccessKey / Secret）或直连阿里云 API 的代码，所有短信与扫码请求统一走 `https://chat.aibbm.cn`；零实拍测试图片入仓；OSS 预签名直传 `PUT` 与 302 跨站跳转下载严格剥离 `Authorization`、`Cookie`、`X-Admin-Session`、`X-User-Session`、`X-Webchat-*`、`X-Jianqiao-Client` 等敏感鉴权头并拦截私网/SSRF/协议降级。
  3. 全应用严格竖屏锁定、新包名契约与既有组件保留：`AndroidManifest.xml` 中 `MainActivity`、`DocumentViewerActivity`（默认态）与 `QrScanActivity` 均锁定 `android:screenOrientation="portrait"`（普通看图/PDF/DOCX/文本模式保持竖屏与原有顶栏「← 返回」、文件名、「分享」+「⋯（其他应用打开）」零回归，仅表格全屏与视频横屏模式切为横屏）；`.ShareReceiverAlias`（「发送到舰桥」）不干扰 `MainActivity` 的 `https://chat.aibbm.cn/r/` 与 `/app` 深链唤起；`ChatPushService`（`cn.aibbm.jianqiao.ACTION_START/RECONNECT`）、`BootReceiver`、`AppUpdater`、`AttachmentContentProvider`（authority 为 `cn.aibbm.jianqiao.fileprovider`，安装时与旧包 `cn.aibbm.webchat` 同机共存零 Provider 冲突；`/camera/` 可写路由与既有下载只读路由严格隔离）、`FileDownloader` 均保留且功能正常；`AndroidManifest.xml` 正确声明 `CAMERA` 权限、`<queries>` `IMAGE_CAPTURE`、`QrScanActivity` 及对应版本号（`android/app/build.gradle.kts` 中 `applicationId="cn.aibbm.jianqiao"`、`versionCode=37`、`versionName="2.5.17"`，`PackageIdentityContractTest` 3/3 通过），自适应图标 `mipmap-anydpi-v26/ic_launcher.xml` 与纯白通知轮廓 `drawable/ic_notification.xml` 完整保留且无旧墨绿 `drawable/ic_launcher.xml` 残留。
  4. 本地与 CI 编译/测试：执行 `.\gradlew.bat testDebugUnitTest assembleDebug --console=plain`（26 套件 **159/159** 全绿，含 `OssTransferHelperTest` 9/9）、`desktop/` `npm test`（**44/44**）、`web/` `npm test`（28 文件 **175/175**）与 GitHub Actions 三端 CI 均零错误通过。
  5. Release 发版包验证：下载 CI 产出的官方正式签名 Release APK 验证 v2/v3 正式签名证书（证书 MD5/SHA-256 与工信部备案提取值一致）、清单与哈希一致，版本化下载直链与 `/api/client/version?platform=android` 同步校验无误。

---

### 8. Windows 桌面托盘客户端历史基线（v1.x ~ v2.3.1 Go 架构，Issue #6, #14, #24 & #34；v2.4.0 起由第 9 节 Electron 用例取代）

#### TC-DESK-01：本地配置页「客户手机验证码登录」与 Go 转发代理
- **前置条件**：运行桌面端进入本地配置页（`desktop/setup_ui.go`）。
- **操作步骤**：
  1. 检查配置页 Tab：确认除原有「客户单群 URL 模式」与「团队全部项目管理员密码模式」外，新增「客户手机验证码登录」页签。
  2. 在新页签输入 11 位手机号，点击「获取验证码」。
  3. 观察倒计时状态与服务端冷却/错误提示；输入 6 位验证码完成登录提交。
- **预期结果**：
  1. 前端按钮进入 60s（或服务端 `retry_after`）倒计时并禁用防重连。
  2. 浏览器请求提交至本地 Go 后端代理接口，由 Go 服务端转发 `POST /api/users/sms/send` 与 `POST /api/users/sms/login` 至 `https://chat.aibbm.cn`，无浏览器跨域报错。
  3. 验证错误/限流/冷却时页面准确展示服务端 `error` 文案。

#### TC-DESK-02：`config.go` 客户会话持久化与退出清除
- **前置条件**：在 TC-DESK-01 中通过短信验证码登录成功。
- **操作步骤**：
  1. 检查本地配置文件持久化字段并重启桌面托盘程序。
  2. 触发「重新验证登录」或「退出清除会话」操作。
- **预期结果**：
  1. `desktop/config.go` 保存客户会话模式（如 `user`）及 `user_session_token`、脱敏手机号（`phone_masked`）与昵称（`nickname`）。
  2. 重启桌面端后自动读取持久化会话并进入已连接状态，无需再次收短信。
  3. 退出清除后本地 `user_session_token` 清空，停止客户 SSE 订阅并引导重新登录。

#### TC-DESK-03：客户模式 SSE 订阅、桌面通知与 401 过期引导
- **前置条件**：桌面端处于客户会话模式并已登录。
- **操作步骤**：
  1. 检查 `desktop/sse.go` 建立 SSE 连接的请求路径与鉴权头。
  2. 由服务端/管理员向该客户名下任一项目房间发送新消息，观察桌面系统通知、响铃及点击通知行为。
  3. 模拟服务端会话过期返回 `401`，观察托盘状态提示。
- **预期结果**：
  1. `sse.go` 携带 `X-User-Session: <user_session_token>` 订阅 `/api/users/events`。
  2. 收到新消息后触发 Windows 系统通知与响铃提醒，点击通知可直达对应项目聊天室。
  3. 收到 `401` 时托盘明确提示会话过期并引导打开配置页重新进行短信验证码登录。

#### TC-DESK-04：桌面端既有模式兼容、安全红线与单元测试/打包验证
- **检查项**：
  1. 向后兼容：原有「客户单群 URL 模式」与「团队全部项目模式（管理员密码）」100% 正常工作，管理员登录兼容 `X-Admin-Session` / `X-Admin-Password`。
  2. 安全红线审查：`desktop/` 代码库中严禁出现任何阿里云短信密钥或直连阿里云接口逻辑。
  3. 自动化测试与打包：在 `desktop/` 目录执行 `go vet ./...` 与 `go test -v -count=1 ./...` 全部通过（覆盖配置读写、验证码转发代理与 SSE 鉴权头）；执行 Windows 打包脚本（`desktop/build.ps1`）成功产出带图标与 PE VersionInfo 的 `jianqiao-desktop.exe`。

#### TC-DESK-05：Desktop「扫码登录」配置页与回环代理安全（#14，对接 `#IL0GD9`）
- **前置条件**：运行桌面端进入本地配置页（`desktop/setup_ui.go`）；Android 端已登录可用。
- **操作步骤**：
  1. 打开本地配置页，检查「扫码登录」Tab 与「客户手机验证码登录」「客户单群 URL」「团队全部项目（管理员密码）」共存布局。
  2. 切换到「扫码登录」Tab，检查 Go 后端代理 `/api/qr/create`、`/api/qr/image`、`/api/qr/status` 请求与前端二维码图片展示及 2 秒轮询状态。
  3. 分别验证 `pending`（等待手机扫码）、`scanned`（已扫码并显示 `display_name`，提示请在手机端确认）、`cancelled` / `expired`（提示已取消/已过期并提供「刷新二维码」）及 `confirmed` 状态前端响应内容。
- **预期结果**：
  1. 本地配置页清晰展示扫码二维码与实时状态流转，过期或取消可一键点击「刷新二维码」重新生成。
  2. 本地代理仅监听回环地址且无 CORS 报错；**`/api/qr/status` 代理返回给浏览器的 JSON 中绝不暴露 `session_token`**，由 Go 侧在收到 `confirmed` 后直接落盘并触发 `onApply` 重启 SSE。

#### TC-DESK-06：Desktop 扫码双角色自动落盘、SSE 鉴权与构建验证（#14）
- **前置条件**：分别使用 Android 管理员账号和客户手机号账号扫描桌面端二维码并点击「确认登录」。
- **操作步骤**：
  1. 管理员扫码确认后检查 `desktop/config.go` 落盘字段及 `desktop/sse.go` 订阅路径与请求头。
  2. 客户账号扫码确认后检查 `desktop/config.go` 落盘字段及 `desktop/sse.go` 订阅路径与请求头。
  3. 模拟服务端会话过期返回 `401`，检查托盘状态提示；执行 Go 单测与 Windows 打包。
- **预期结果**：
  1. `role == "admin"` 时保存 `admin_session_token` 与 `staff_name`（兼容保留既有 `admin_password`），优先携带 `X-Admin-Session` 订阅 `/api/admin/events`。
  2. `role == "user"` 时保存 `user_session_token` 及脱敏手机号/昵称，携带 `X-User-Session` 订阅 `/api/users/events`。
  3. 收到 `401` 时托盘友好提示会话过期并引导重新扫码或验证码登录；`go vet ./...`、`go test -v -count=1 ./...`（覆盖扫码代理与双角色落盘/SSE 鉴权）及 `desktop/build.ps1` 全部通过。

#### TC-DESK-07：Desktop 统一设置页入口精简与存量配置兼容（#24，对接 `#IL0GOD`）
- **前置条件**：运行 `v2.1.0` 桌面端打开本地配置页（`desktop/setup_ui.go`）；另准备一份含历史 `admin_password` 的存量配置文件。
- **操作步骤**：
  1. 检查设置页全部 Tab 与表单控件，确认已移除「团队全部项目（管理员密码）」Tab 及管理密码输入框。
  2. 检查保留入口：确认存在「手机扫码登录（推荐）」「手机号验证码登录（自动识别管理员或客户身份）」与「单群永久 URL（兼容）」。
  3. 加载仅含存量 `admin_password` 的历史配置文件启动托盘监听（`desktop/sse.go`），验证其兼容鉴权连通性。
- **预期结果**：
  1. 本地配置页无任何独立管理员密码登录入口，文案清晰提示手机号验证码登录自动识别管理员或客户身份。
  2. 存量配置中的 `admin_password` 仍可由 `desktop/sse.go` 正常鉴权拉取 `/api/admin/events`，升级后无破坏性失效。

#### TC-DESK-08：Desktop `/api/sms/login` 按 `role` 自动落盘、互斥清旧与脱敏安全（#24）
- **前置条件**：本地 Go 设置服务已启动，模拟或连接服务端返回 `role: "admin"` 与 `role: "user"` 两种响应。
- **操作步骤**：
  1. 在「手机号验证码登录」页签提交登录，服务端返回 `role: "admin"`、`session_token`、`staff_name`、`phone_masked`；检查浏览器响应体、配置落盘与 SSE 订阅。
  2. 再次提交登录，服务端返回 `role: "user"`、`session_token`、`user`；检查浏览器响应体、配置落盘及旧 `AdminSessionToken` 清理情况。
  3. 在 `desktop/` 执行 `go vet ./...`、`go test -v -count=1 ./...` 与 `.\desktop\build.ps1`。
- **预期结果**：
  1. `role == "admin"` 时落盘 `ModeAdmin` + `AdminSessionToken` + `IgnoreStaffName`（取 `staff_name`）+ 脱敏手机号，清空旧 `UserSessionToken`，立即调用 `onApply` 以 `X-Admin-Session` 订阅 `/api/admin/events`。
  2. `role == "user"`（或默认缺省）时落盘 `ModeUser` + `UserSessionToken` + 脱敏手机号/昵称，清空旧 `AdminSessionToken`，立即调用 `onApply` 以 `X-User-Session` 订阅 `/api/users/events`。
  3. 本地 `/api/sms/login` 与 `/api/config` 返回给浏览器前端的 JSON **绝不暴露原始 `session_token`**；新增单元测试及全量 `go test` 与 `v2.1.0` 打包均通过。

#### TC-DESK-09：Windows 桌面端进程级单实例互斥锁与 IPC 唤醒聚焦（#34）
- **前置条件**：Windows 环境已运行一个 `jianqiao-desktop.exe` 主实例（`trayWindowClassName = "WebChatDesktopTrayClass"`）。
- **操作步骤**：
  1. 再次双击启动第二个 `jianqiao-desktop.exe` 实例，观察托盘区图标数量、进程数与既有窗口状态。
  2. 核验 `TestWin32SingleInstanceIPCWakeup` 单测与 `acquireSingleInstanceWithRetry` / `signalTrayWindowByClass` 逻辑。
- **预期结果**：
  1. 新进程通过 Windows 命名互斥量识别已有运行实例后，调用 `signalTrayWindowByClass` 向主实例隐藏窗口投递 `wmAppActivate`（若主窗口句柄尚未就绪则先执行 `EnumWindows` 兜底聚焦），随后立即安静退出，**不产生第二个托盘图标或重复后台进程**。
  2. 升级重启场景（`--upgraded-from`）下，主实例主动关闭互斥锁后拉起新进程，新进程可安全重试获取互斥锁接管运行。

#### TC-DESK-10：Windows 桌面端 `SingleWindowManager` 单窗口复用与防抖冷却（#34）
- **前置条件**：桌面端运行中，且系统内可能同时打开普通多标签浏览器窗口（标题以 ` - Microsoft Edge`、` - Google Chrome`、` - Mozilla Firefox` 等结尾）。
- **操作步骤**：
  1. 在 `1.5s` 启动冷却窗内连续双击托盘图标或点击通知弹窗，观察实际拉起的独立 `--app` 窗口数量。
  2. 将已打开的「舰桥」独立窗口最小化或置于后台，再次触发打开聊天/配置页。
  3. 将「舰桥」页签在普通浏览器窗口中打开，触发桌面端激活。
  4. 核验 `TestJianqiaoWindowTitleMatching`、`TestSingleWindowManagerReuseAndDebounce` 与 `TestWin32EnumWindowsNoCallbackLeak`。
- **预期结果**：
  1. 首次启动触发异步句柄捕获，冷却窗口内重复点击返回 `windowActionDebounced` 而不重复启动浏览器进程；已有窗口最小化/后台时通过 `ShowWindow(SW_RESTORE/SW_SHOW)` + `SetForegroundWindow`（必要时 `AttachThreadInput`）直接前置复用，不额外弹出新窗口。
  2. `isStandaloneBrowserAppTitle` 严格过滤普通多标签浏览器后缀，**绝不误激活或干扰用户常规浏览器窗口**；`EnumWindows` 复用单一包级回调指针，高频调用零回调槽位泄漏。

---

### 9. Windows Electron 独立桌面客户端（v2.4.0 ~ v2.5.10，Issue #44, #49, #138 & #166）

#### TC-DESK-11：Electron 渲染进程安全隔离、受控预加载与权限白名单（#44）
- **前置条件**：已构建或运行 `desktop/` Electron 应用（`src/main.js`、`src/preload.js`）。
- **操作步骤**：
  1. 审计 `BrowserWindow` `webPreferences` 配置与 `preload.js` 暴露的 `contextBridge` 接口。
  2. 审计主进程 IPC 监听器（`jianqiao:notify-incoming`、`jianqiao:notify-click`、`jianqiao:retry-connect`）的 `isTrustedMainSender` 校验逻辑。
  3. 审计 `session.defaultSession.setPermissionRequestHandler` 对网页权限请求的授权边界。
- **预期结果**：
  1. `webPreferences` 严格启用 `contextIsolation: true`、`nodeIntegration: false`、`sandbox: true`、`webSecurity: true`。
  2. `preload.js` 仅通过 `contextBridge.exposeInMainWorld('jianqiaoDesktop', Object.freeze({ getVersion, notifyIncoming, notifyClick, retryConnect }))` 暴露冻结最小桥接，**绝不暴露 `ipcRenderer`、Node API 或文件系统权限**。
  3. `isTrustedMainSender` 校验 `event.sender === mainWindow.webContents` 且 `senderFrame.url` 必须同源允许（仅 `jianqiao:retry-connect` 额外允许 `allowOffline: true` 且严格限定精确匹配的 `offline.html`）；权限请求仅对同源 `https://chat.aibbm.cn` 放行 `notifications`、`media`、`clipboard-read`、`clipboard-sanitized-write`。

#### TC-DESK-12：同源导航限制、外部链接路由与危险协议拦截（#44）
- **前置条件**：应用主窗口加载 `https://chat.aibbm.cn/app`，准备同源跳转、第三方 `http(s)` 链接、子域/非 HTTPS 链接与危险伪协议测试输入。
- **操作步骤**：
  1. 运行 `navigation-policy.test.js` 并审计 `mainWindow.webContents.setWindowOpenHandler` 与 `will-navigate` 处理流程。
  2. 验证同源 URL（如 `https://chat.aibbm.cn/r/abc123?tab=1`、`https://chat.aibbm.cn/admin`）、`about:blank` 与精确内置 `offline.html`（含 query 参数）。
  3. 验证第三方 `http(s)` 链接（如 `https://github.com/AI-BBM/jianqiao`、不同协议 `http://chat.aibbm.cn/app`、不同子域 `https://docs.aibbm.cn/guide`）。
  4. 验证危险协议与畸形输入：`file:///C:/Windows/System32/cmd.exe`、`file:///C:/evil/offline.html`、`javascript:alert(1)`、`vbscript:msgbox(1)`、`data:text/html,...`、`cmd://whoami`、`ms-msdt:/id`、`ftp://...`、空串与非法 URL。
- **预期结果**：
  1. 仅允许 `https://chat.aibbm.cn` 同源及 `about:blank` 在应用窗口内加载；`will-navigate` 对 `file://` 仅额外放行路径严格等于 `src/offline.html` 的本地兜底页。
  2. 第三方 `http(s)` 链接（含弹窗 `window.open` 与页面导航）均阻止在 Electron 窗口内加载，并经 `isSafeExternalUrl` 校验后交由 `shell.openExternal` 调用系统默认浏览器打开。
  3. 所有非 `http(s)` 危险协议与无效 URL 一律返回 `action: 'block'` 并彻底拦截，不触发任何本地文件执行或跨协议拉起。

#### TC-DESK-13：独立应用窗口、进程单实例互斥与消息通知闪烁聚焦（#44）
- **前置条件**：Windows 桌面环境（支持任务栏 `AppUserModelId` 分组与窗口闪烁）。
- **操作步骤**：
  1. 启动 `jianqiao-desktop.exe`，检查独立应用窗口标题（`舰桥 (Jianqiao Desktop)`）、内嵌 `jianqiao.ico` 图标、任务栏独立分组（`cn.aibbm.jianqiao.desktop`）与极简中文菜单/右键菜单。
  2. 最小化或隐藏主窗口至后台后，再次双击启动第二个 `jianqiao-desktop.exe` 实例。
  3. 窗口失焦或隐藏状态下，验证 `installNotificationBridge` 拦截同源页 `new Notification(...)` 后的任务栏闪烁（`flashFrame(true)`）及点击通知恢复聚焦（`showAndFocusMainWindow` + `flashFrame(false)`）。
- **预期结果**：
  1. 应用以独立 VS Code 风格桌面窗口运行，彻底脱离外置浏览器 `--app` 模式与普通多标签浏览器干扰。
  2. 第二实例因 `app.requestSingleInstanceLock()` 失败立即退出，首实例触发 `second-instance` 事件调用 `showAndFocusMainWindow()` 恢复、显示并前置唯一主窗口。
  3. 后台收到网页通知自动闪烁任务栏提醒，点击通知或窗口重新获得焦点时自动停止闪烁并置前。

#### TC-DESK-14：原生系统托盘、关闭隐藏驻留与开机自启动持久化（#44）
- **前置条件**：应用正常启动运行；核验 `tray.js`、`config.js` 及 `config-and-tray.test.js`。
- **操作步骤**：
  1. 悬停并右键系统托盘图标，核对托盘提示文案与中文右键菜单项。
  2. 点击主窗口右上角关闭（`×`）按钮，观察托盘驻留状态；随后左键单击/双击托盘图标或点击「打开舰桥」。
  3. 勾选/取消勾选「开机自启动」，核验 `%APPDATA%\...\config.json` 原子写入、`PORTABLE_EXECUTABLE_FILE` 路径解析及 Windows `setLoginItemSettings` 联动。
  4. 点击托盘菜单「退出舰桥」，确认进程完整退出。
- **预期结果**：
  1. 托盘 Tooltip 为 `舰桥 (Jianqiao Desktop) v<version>`，右键菜单依次包含「打开舰桥」「检查更新 (v<version>)」「开机自启动」（复选框）、分隔线与「退出舰桥」。
  2. 非退出状态点击关闭按钮时 `shouldHideInsteadOfQuit` 返回 `true` 并阻止退出（`event.preventDefault(); mainWindow.hide()`），单击/双击托盘或点击「打开舰桥」立即恢复窗口；仅点击「退出舰桥」置 `isQuitting = true` 并彻底退出。
  3. `config.js` 通过 `.tmp` 原子重命名持久化 `serverUrl` 与 `autoStart`（坏 JSON 安全回落默认值），打包便携版优先使用 `PORTABLE_EXECUTABLE_FILE` 注册开机自启。

#### TC-DESK-15：窗口位置尺寸持久化与多屏断屏/损坏配置安全回落（#44）
- **前置条件**：核验 `window-state.js` 与 `window-state.test.js`。
- **操作步骤**：
  1. 调整窗口大小、位置或最大化后关闭并重启应用，观察恢复的窗口位置尺寸。
  2. 模拟保存的尺寸小于最小限制（如 `150×200`）或超出屏幕工作区。
  3. 模拟曾在副屏（如 `x=2100`）保存位置后拔除副屏（仅剩主屏 `0..1920`），以及 `window-state.json` 缺失或内容损坏的场景。
- **预期结果**：
  1. 窗口移动/缩放防抖（`250ms`）及关闭前即时保存 `x`/`y`/`width`/`height`/`isMaximized`（最大化时取 `getNormalBounds()`）至 `window-state.json`。
  2. 宽高钳制在最小 `420×560` 至主屏工作区尺寸之间；若保存区域与任意在线显示器重叠满足 `>= 120×80` 则精确恢复，否则自动在主屏居中回落默认 `1180×780`，JSON 缺失或损坏时零崩溃安全回落。

#### TC-DESK-16：持久会话登录态与内置离线兜底页重试（#44）
- **前置条件**：应用连接 `https://chat.aibbm.cn/app`。
- **操作步骤**：
  1. 在独立窗口内使用扫码或手机号短信验证码登录舰桥后，彻底退出并重新启动桌面应用。
  2. 断开网络或阻断目标域名后启动/刷新应用，观察 `did-fail-load` 触发行为与界面展示。
  3. 恢复网络后点击离线页面「重新连接」按钮。
- **预期结果**：
  1. Cookie 与 WebStorage 持久化保存在应用 `userData` 目录，重启后无需重新登录。
  2. 主框架网络加载失败（非 `errorCode === -3` 主动中止、非子框架、非 `file://`）自动加载内置 `src/offline.html`，通过 query 展示目标地址与失败原因并显示「重新连接」按钮。
  3. 点击「重新连接」通过受控桥接 `window.jianqiaoDesktop.retryConnect()` 触发主进程重新加载 `https://chat.aibbm.cn/app` 恢复使用。

#### TC-DESK-17：桌面端自动更新（256 MB 限额 + SHA-256 校验）、CLI 与 NSIS 构建验签（#44 / #49）
- **前置条件**：核验 `updater.js`、`updater.test.js`、`build.ps1`、`scripts/patch-pe-metadata.js` 及发布产物 `jianqiao-desktop.exe`。
- **操作步骤**：
  1. 运行 `cd desktop && npm ci && npm test`，核验 SemVer 比较、URL 白名单（仅允许 `https:` 或 `127.0.0.1`/`localhost`）、64 位 `sha256` 格式校验、`256 MB` 下载上限、篡改包拦截、`prepareInstallerFile` / `launchInstallerUpdate`（`/S --force-run`）与 `cleanupOldInstallers` 清理全部单测。
  2. 执行 `.\desktop\build.ps1 -Version "2.4.1"` 与 GitHub Release 发布流水线，检查生成的 `jianqiao-desktop.exe`、`webchat-desktop.exe` 与 `desktop-version.json`。
  3. 验证安装后主程序 `jianqiao-desktop.exe --version` 输出与仓库零秘密红线。
- **预期结果**：
  1. `npm test` 全部单元测试通过（`27/27` 含截图单测）；`downloadAndVerify` 拒绝超 `256 MB`、空包或 SHA-256 不匹配文件并清理临时文件；校验通过后以 `/S --force-run` 静默调起 NSIS 安装器完成原地覆盖并重启，下次启动 3 秒后清理 `updatesDir` 残留安装包。
  2. `jianqiao-desktop.exe` 与 `webchat-desktop.exe` SHA-256 完全一致，内嵌 `jianqiao.ico` 与完整 PE VersionInfo（`ProductName=舰桥 (Jianqiao Desktop)`、`FileDescription=Jianqiao Desktop Client`、`FileVersion=2.4.1`、`ProductVersion=2.4.1`、`OriginalFilename=jianqiao-desktop.exe`）；`desktop-version.json` 字段完整且 `sha256` 匹配。
  3. 已安装 `jianqiao-desktop.exe --version` 返回退出码 `0` 且输出 `2.4.1`；仓库零签名密钥/阿里云密钥泄漏。

#### TC-DESK-18：Windows NSIS 一键安装器沙箱 ACL 授权、默认 `%TEMP%` 零崩溃与双开秒退（#49 / PR #53）
- **前置条件**：在存在常规 Windows AppContainer 包 SID（`S-1-15-2-...`）的宿主机默认 `%TEMP%` / `%LOCALAPPDATA%` 环境下测试官方 `jianqiao-desktop.exe`（严禁任何 `TEMP` 路径绕过）。
- **操作步骤**：
  1. 执行 `jianqiao-desktop.exe /S` 静默一键安装至 `%LOCALAPPDATA%\Programs\jianqiao-desktop`。
  2. 通过 `icacls` 检查安装目录 ACL，并检查安装目录内主程序 `jianqiao-desktop.exe` 的 PE `OriginalFilename`。
  3. 直接启动已安装的 `jianqiao-desktop.exe`，观察是否发生 `0x80000003`（`install_dir_access.cc:52`）崩溃，核查 Windows `Application` 事件日志与运行进程树。
  4. 首实例运行期间再次执行已安装的 `jianqiao-desktop.exe`，观测退出码与耗时；测完静默卸载清理。
- **预期结果**：
  1. `installer.nsh`（`!macro customInstall`）在安装阶段成功授予 `$INSTDIR` `APPLICATION PACKAGE AUTHORITY\ALL APPLICATION PACKAGES:(OI)(CI)(RX)`，安装退出码 `0`，主程序 PE `OriginalFilename=jianqiao-desktop.exe`。
  2. 默认 `%TEMP%` / `%LOCALAPPDATA%` 下主进程、`gpu-process`、`network.mojom.NetworkService` 与沙箱 `renderer` 全部正常启动，`Application` 事件日志 **0 条崩溃**，零 `APPCRASH` 弹窗。
  3. 二次启动直接命中 `app.requestSingleInstanceLock()` 唤醒前置既有窗口并以 `ExitCode=0` 毫秒级秒退（无外壳文件锁挂起）；静默卸载 `/S` 完整清除安装目录与桌面/开始菜单快捷方式。

#### TC-DESK-19：Electron 微信 PC 风格 `430×590` 紧凑登录窗、样式净化与登录后平滑扩窗（#49 / PR #53）
- **前置条件**：核验 `window-mode.js`、`desktop-styles.js`、`window-mode.test.js` 及安装版 `jianqiao-desktop.exe` 运行态。
- **操作步骤**：
  1. 未登录状态下启动桌面客户端（可预先在 `window-state.json` 保留宽屏主窗几何如 `1180×780`），观测初始窗口显隐时机、宽高、居中位置与页面样式。
  2. 核查登录页 DOM 样式注入（`desktopStyles.LOGIN_DESKTOP_CSS`）及切换「手机号登录 / 扫码登录」Tab 排版。
  3. 登录成功进入聊天工作区（或访问 `/r/<token>` / `/admin`）及退出登录返回 `/app` 登录页，核查窗口尺寸切换与 `window-state.json` 持久化状态。
- **预期结果**：
  1. 启动等待首次模式探测后再 `show()`，无大窗闪烁缩小的视觉跳变；未登录态严格以居中 **`430×590`** 紧凑登录小窗呈现，且绝不覆盖 `window-state.json` 中既有的宽屏主窗尺寸。
  2. 仅在 `https://chat.aibbm.cn` 同源注入桌面端 CSS，隐藏 `#iosGuideCard`、`.ios-guide-card`、`#otherClientsRow` 与边缘灰白留白，双登录 Tab 完整居中无横向滚动条。
  3. 登录成功自动平滑切换至宽屏主窗（恢复 `window-state.json` 或默认 `1180×780`，`minWidth=880`/`minHeight=600`）；退出登录先快照主窗几何再收敛回 `430×590` 紧凑登录窗。

#### TC-DESK-20：Electron 全局 `Alt+A` 微信同款截图与标注、多屏适配与安全隔离（#138 / PR #139）
- **前置条件**：Windows Electron 桌面端升级至 `v2.5.5`（`desktop/package.json` `version="2.5.5"`）；核验 `screenshot-utils.js`、`screenshot-controller.js`、`screenshot-preload.js`、`screenshot.html`、`screenshot-renderer.js`、`main.js`、`tray.js`、`config.js`、`preload.js` 与 `test/screenshot.test.js`。
- **操作步骤**：
  1. 运行 `cd desktop && npm ci && npm test`，核验 `screenshot.test.js`（9 项）与 `config-and-tray.test.js`（3 项）等全部 **27** 项单测；审计 `screenshot-controller.js` / `screenshot-preload.js` / `screenshot.html` 沙箱与剪贴板安全边界。
  2. 触发截图（全局快捷键 `Alt+A`、托盘菜单「截图 (Alt+A)」或菜单栏「工具 → 截图」；若 `Alt+A` 被第三方软件占用则核对托盘菜单文案），观察多屏截屏顺序、主屏/副屏覆盖与冻结底图 DPI 清晰度。
  3. 在冻结遮罩上测试拖拽框选（四象限）、8 点手柄微调、选区平移、4x 实时放大镜（坐标/HEX）与尺寸浮标/工具栏防越界翻转；依次使用矩形、实心箭头、画笔、像素块马赛克、原地文字编辑、6 色 3 档线宽与 `Ctrl+Z` 撤销。
  4. 分别测试：点击「保存 PNG」（或 `Ctrl+S`）、点击「完成 ✓」（或 `Enter`/选区双击）写入系统剪贴板后在聊天窗按 `Ctrl+V` 粘贴、点击「退出 ×」（或 `Esc`/右键）取消，以及多次连续触发防重入与退出应用后全局快捷键反注册。
- **预期结果**：
  1. `desktop/` 27 项单测 **27/27** 全绿；叠加窗体严格启用 `contextIsolation: true`、`nodeIntegration: false`、`sandbox: true`、`webSecurity: true`（`screenshot-preload.js` 仅冻结暴露最小 `jianqiaoScreenshot` 桥，零 `ipcRenderer` / Node / `fetch` / `innerHTML`）；`onOverlayConfirm` **仅**调用 `clipboard.writeImage(img)`，绝不未经粘贴自动发送聊天消息。
  2. `desktopCapturer.getSources` 在创建任何遮罩窗体前先抓取原生物理分辨率桌面截图并按 `display_id` 精确匹配对应显示器；快捷键被占时 `registerScreenshotShortcut()` 安全降级为 `false` 并在托盘显示「截图 (Alt+A 已被占用)」，点击托盘/菜单入口仍可直接发起截图。
  3. 框选、8 点缩放/翻转、放大镜、各类标注、真实马赛克与文字编辑流畅清晰，工具栏/浮标在边缘与全屏场景自动翻转不溢出屏幕。
  4. 点击保存先调用 `closeAllOverlays()` 关闭全屏遮罩再弹出系统原生保存对话框（不遮挡对话框），默认命名为 `jianqiao-screenshot-YYYYMMDD-HHmmss.png`；完成截图写入系统剪贴板并恢复原聚焦窗口供用户手动 `Ctrl+V` 粘贴；取消或完成彻底销毁遮罩窗体并重置 `isCapturing`，`will-quit` 调用 `globalShortcut.unregisterAll()` 与 `dispose()` 零残留。

#### TC-DESK-21：Electron SPA 加载期登录窄窗守卫、双保险窗口同步与截图剪贴板验真重试（#166 / PR #167）
- **前置条件**：Windows Electron 桌面端升级至 **`v2.5.10`**（`desktop/package.json` `version="2.5.10"`）；核验 `window-mode.js`、`desktop-styles.js`、`main.js`、`preload.js`、`screenshot-controller.js`、`screenshot-renderer.js`、`test/window-mode.test.js` 与 `test/screenshot.test.js`。
- **操作步骤**：
  1. 运行 `cd desktop && npm ci && npm test`，核验 `window-mode.test.js` 中 `/app`（及 `/`）SPA 加载期（`hasLoginCard=false && hasChatWorkspace=false`）判定、`LOGIN_DESKTOP_CSS` 防拉扁样式与 `27/27` 全量单测，以及 `screenshot.test.js` 中 DataURL/Uint8Array 解码、剪贴板验真重试与 `setImmediate` 延后销毁逻辑。
  2. 静态审计 `main.js` 与 `preload.js`：核查 `applyWindowModeResult` 在 `login` 态对 `setResizable(false)` / `setMaximizable(false)` 与居中 `430×590` 的锁定及切回 `main` 态的恢复；核查 `installWindowModeObserver`（60ms 防抖 `MutationObserver`）、受信任发送者校验 `isTrustedMainSender`（`jianqiao:set-window-mode`、`jianqiao:read-clipboard-image`）及菜单 `CmdOrCtrl+V` 派发 `jianqiao:paste-requested`。
  3. 静态审计 `screenshot-renderer.js` 与 `screenshot-controller.js`：核查 `renderCroppedPngPayload` 优先输出纯 ASCII `image/png` DataURL 经 `contextBridge` 传输、`writeImageToClipboardWithRetry` 写后调用 `clipboard.readImage()` 验真并在 Windows 占锁时按 40ms 间隔最多重试 3 次、`setImmediate` 延后销毁遮罩后再发送 `jianqiao:screenshot-copied`。
- **预期结果**：
  1. `desktop/` 单元测试 **`27/27`** 全绿（0 失败 / 0 跳过）；`/app`（及 `/`）加载空窗阶段严格维持 `MODE_LOGIN`（`430×590` 居中），绝不误切宽屏或覆盖 `window-state.json`；`.app-entry-card` 锁定 `max-width: 430px !important; margin: 0 auto !important;` 防横拉扁，且桌面端 `LOGIN_DESKTOP_CSS` 仅在同源生效。
  2. 仅受信任主窗口同源调用方允许调用 `setWindowMode('login'|'main')` 与只读 `readClipboardImage()`；登录时自动解除锁定并还原宽屏尺寸/最大化态，登出自动快照并回缩为不可缩放 `430×590` 居中窄窗。
  3. 截图确认经纯 ASCII DataURL（兼容 `Uint8Array`/`Buffer`）解码并写入系统剪贴板、校验非空且具备占锁重试保护，IPC 响应返回后才通过 `setImmediate` 销毁遮罩窗体并恢复主窗焦点、通知渲染层 `jianqiao:screenshot-copied`。

#### TC-DESK-22：Electron 分级本地磁盘媒体缓存（图片全部自动缓存 / 普通文件严格按需下载缓存）（#174 / PR #175）
- **前置条件**：Windows Electron 桌面端升级至 **`v2.5.12`**（`desktop/package.json`、`package-lock.json`、`src/main.js`、`src/preload.js` 均为 `2.5.12`）；核验 `desktop/src/media-cache.js`、`desktop/src/main.js`、`desktop/src/preload.js`、`desktop/test/media-cache.test.js` 及 `desktop/test/window-mode.test.js`。
- **操作步骤**：
  1. 运行 `cd desktop && npm ci && npm test`，核验 `media-cache.test.js`（6 项）与既有套件全量 **`33/33`** 单测，执行 `.\node_modules\.bin\electron.cmd . --version` 验证输出 `2.5.12`。
  2. 审计 `media-cache.js` 与 `main.js` 自定义协议注册：`protocol.registerSchemesAsPrivileged` 必须在 `app.whenReady()` 之前注册 `jianqiao-cache`；`setupMediaCacheProtocol` 校验 `parseCacheImageUrl`（拒绝 `jianqiao-cache://file/`、`..`、`%2e`/`%2f`/`%5c`、`\`）与 `request.referrer` 同源性；`getOrFetchImage` 仅在 HTTP `200` 且 `Content-Type` 为 `image/*` 时写入 `media-cache/images/`（默认 500 MB LRU），严禁把 HTML 错误页或普通文件缓存进 `images/`。
  3. 审计文件按需缓存 IPC 与 LRU 自愈：`getCachedFileStatus` 仅执行纯本地磁盘检查（不发任何网络请求），`openOrDownloadAttachment` 校验 `isTrustedMainSender` 与合法 `roomToken`/`attachmentId`，命中 `media-cache/files/`（默认 1024 MB LRU）时零网络请求直接 `shell.openPath` 或保存对话框拷贝，未命中才下载并原子写入（`.tmp` + `rename`），损坏 `.meta.json` 或缺失数据文件自愈清理。
- **预期结果**：
  1. `desktop/` 全量单测 **`33/33`** 全绿（0 失败 / 0 跳过），Electron `--version` 输出 `2.5.12`；`v2.5.10` 登录窄窗与 `Alt+A` 截图无损保留。
  2. 聊天图片与灯箱优先走 `jianqiao-cache://image/{roomToken}/{attachmentId}`，首次拉取合法图片后持久化落盘，切房或重启 exe 后零网络请求直接秒出；HTML/非 `image/*` 响应与路径穿越载荷被严格拦截不落盘。
  3. 文件卡片渲染阶段绝不自动预拉取或写入 `files/`；仅在用户主动点击「预览」或「下载」后才写入 `media-cache/files/`，二次打开/保存直接复用本地文件零重复网络流量。

#### TC-DESK-23：Electron 彻底取消右下角 OS Toast，改用微信同款系统托盘与任务栏图标闪动提醒（#178 / PR #179）
- **前置条件**：Windows Electron 桌面端升级至 **`v2.5.13`**（`desktop/package.json`、`package-lock.json`、`src/main.js`、`src/preload.js` 均为 `2.5.13`）；核验 `desktop/src/tray.js`、`desktop/src/main.js`、`desktop/src/preload.js`、`desktop/test/config-and-tray.test.js`、`desktop/test/media-cache.test.js` 与 `desktop/test/window-mode.test.js`。
- **操作步骤**：
  1. 运行 `cd desktop && npm ci && npm test`，核验 `config-and-tray.test.js` 新增托盘闪动与反 OS Toast 静态契约测试及全部 **`35/35`** 单测；执行 `.\node_modules\.bin\electron.cmd . --version` 验证输出 `2.5.13`。
  2. 静态审计 `desktop/src/main.js` 与 `tray.js`：`installNotificationBridge()` 严禁出现 `new NativeNotification(`，以 `DesktopFlashNotification` 桩拦截并透传 `notifyIncoming`；`tray.js` 校验 `TRANSPARENT_16X16_PNG`（16×16 RGBA PNG）、`FLASH_INTERVAL_MS = 450`、`startFlashing({ tooltip })` 幂等不叠加定时器、`stopFlashing()` 恢复正常 `jianqiao.ico` 与默认 tooltip、`dispose()` 销毁清理。
  3. 审计主进程 IPC 与止闪生命周期：`jianqiao:notify-incoming`（校验 `isTrustedMainSender`）在 `!isFocused() || isMinimized() || !isVisible()` 时始终启动托盘闪动，且窗口可见时同步 `mainWindow.flashFrame(true)`；`jianqiao:clear-incoming`、`mainWindow.on('focus')`、`showAndFocusMainWindow()`（含点击/双击托盘）与 `before-quit`/`will-quit` 均立即止闪并清理定时器。
- **预期结果**：
  1. `desktop/` 全量单测 **`35/35`** 全绿（0 失败 / 0 跳过），Electron `--version` 输出 `2.5.13`；`v2.5.12` 媒体缓存与 `v2.5.10` 登录窄窗/`Alt+A` 截图无损保留。
  2. 桌面端收到新消息时 **0 弹窗**（绝对不触发 Windows 右下角 Toast），失焦/最小化/收起托盘下均稳定触发托盘图标交替闪动与可见态任务栏闪烁。
  3. 窗口聚焦、托盘点击唤起、未读清零或程序退出后托盘图标与 tooltip 立即恢复，无定时器残留泄漏。

#### TC-DESK-24：Electron 自动更新全链路重构（防隐藏模态锁死、后台预下载与延迟无锁重启安装）（#190 / PR #191）
- **前置条件**：Windows Electron 桌面端升级至 **`v2.5.14`**（`desktop/package.json`、`package-lock.json`、`src/main.js`、`src/preload.js` 均为 `2.5.14`）；核验 `desktop/src/updater.js`、`desktop/src/main.js`、`desktop/src/preload.js`、`desktop/src/tray.js` 及 `desktop/test/updater.test.js`。
- **操作步骤**：
  1. 运行 `cd desktop && npm ci && npm test`，核验 `updater.test.js`（含 `findVerifiedInstaller`、`buildDelayedInstallerScript`、命令注入拦截、带空格路径 `cmd.exe /d /c`、及 `main.js`/`preload.js`/`tray.js` 静态契约等全套新增测试）与全部 **`38/38`** 单测，执行 `.\node_modules\.bin\electron.cmd . --version` 验证输出 `2.5.14`。
  2. 静态审计 `main.js` 与 `preload.js`：核查 `preload.js` 冻结白名单暴露 `checkForUpdates`、`installDownloadedUpdate`、`getUpdateState`、`onUpdateStatus`；核查 `showMessageBoxSafe()` 仅在 `mainWindow.isVisible() && !mainWindow.isMinimized()` 时挂载父窗口（后台/隐藏态绝对不弹窗锁死 `isCheckingUpdate`）；核查 `jianqiao:check-for-updates`、`jianqiao:install-update`、`jianqiao:get-update-state` 均强制校验 `isTrustedMainSender`。
  3. 静态审计 `updater.js` 与 `tray.js`：核查 `isAllowedUpdateUrl`（仅 HTTPS 与本地回环）与 `validateSha256Hex`（64 位 Hex）、`findVerifiedInstaller` 对同版本完好安装包免重下复用及损坏清理、`onProgress` 节流推送 `jianqiao:update-status` / 任务栏 `setProgressBar` / 托盘 `setStatusTooltip` 与 `立即重启更新 (v...)` 菜单项；核查 `assertSafeWindowsExePath` 拦截 `&|<>^%!\r\n`、`buildDelayedInstallerScript` 等待 `parentPid` 退出后执行 `/S --force-run`、退出非 0 回退可见向导、`0` 后延时检查 `IMAGENAME` 自动拉起新版并自删脚本、`cmd.exe /d /c`（无 `/s`）兼容带空格路径与 `cleanupOldInstallers` 保留更新版预下载安装包。
- **预期结果**：
  1. `desktop/` 全量单测 **`38/38`** 全绿（0 失败 / 0 跳过），Electron `--version` 输出 `2.5.14`。
  2. 隐藏/最小化或启动后台检查绝不因模态对话框永久锁死 `isCheckingUpdate`；本地已有同版本完好安装包时直接复用免重复下载；下载中实时推送百分比至渲染层、任务栏与托盘。
  3. 触发更新先记录 `parentPid` 与 `appExePath`，退出主进程释放全部文件锁后再静默安装并确保新版本自动拉起（受单实例互斥保护绝不开双窗），路径命令注入被严格拒绝。

#### TC-DESK-25：Electron 原生独立顶层视频播放窗口、安全隔离与置顶联动（#240 / PR #241）
- **前置条件**：Windows Electron 桌面端升级至 **`v2.5.20`**（`desktop/package.json` `version="2.5.20"`、`preload.js` 回退版本 `'2.5.20'`）；核验 `desktop/src/video-player-window.js`、`desktop/src/main.js`、`desktop/src/preload.js` 及 `desktop/test/video-player-window.test.js`。
- **操作步骤**：
  1. 运行 `cd desktop && npm ci && npm test`，核验 `video-player-window.test.js` 与既有用例全量 **43/43** 通过，且检查 PR 提交未改动 `android/` 目录。
  2. 静态审计 `video-player-window.js` 与 `main.js`：`buildVideoPlayerUrl` 必须先校验 `getAllowedOrigin()` 与 `mediaCacheMod.isValidCacheId(roomToken)` / `isValidCacheId(attachmentId)`（拦截空值、`..`、`/`、`\` 及非法字符），仅构建同源 `/app?video_window=1&room=...&att=...&name=...`（绝不接受任意外部 URL）。
  3. 审计独立 `BrowserWindow` 与 IPC 防护：无 `parent`/`modal` 阻塞以支持跨显示器自由移动；启用 `contextIsolation: true`、`nodeIntegration: false`、`sandbox: true`、`webSecurity: true`；`setWindowOpenHandler` 与 `will-navigate` 仅放行同源 `isAllowedVideoNavigationUrl`；同视频二次打开复用聚焦、切换不同视频重加载新 URL；`jianqiao:open-video-player` 强制 `isTrustedMainSender`、`jianqiao:set-video-always-on-top` 与 `jianqiao:close-video-player` 强制 `isTrustedVideoSender`（校验同源发送者 URL）、`before-quit` 调用 `videoPlayerManager.dispose()` 彻底销毁。
  4. 下载并核验 Release `v2.5.20` 产出官方 `jianqiao-desktop.exe` 的 PE VersionInfo、Authenticode 状态、字节数及 SHA-256（确认与 `desktop-version.json` / `SHA256SUMS.txt` 一致）。
- **预期结果**：
  1. `desktop/` 全量单测 **`43/43`** 全绿（0 失败 / 0 跳过）。
  2. 桌面端点击视频卡片通过 `window.jianqiaoDesktop.openVideoPlayer` 拉起原生独立顶层视频窗口并可自由拖拽至副屏与独立置顶；任何非法/越界参数或跨源导航均被拦截。
  3. 官方 Release `v2.5.20` `jianqiao-desktop.exe` PE `FileVersion` / `ProductVersion` 等元数据与 SHA-256 核验完全一致。

#### TC-DESK-26：Electron 自更新废弃 `.cmd` / `tasklist | find` 改用无头隐藏 PowerShell 5.1 `Wait-Process`（#244 / PR #245）
- **前置条件**：Windows Electron 桌面端升级至 **`v2.5.21`**（`desktop/package.json`、`desktop/src/main.js`、`desktop/src/preload.js`、`desktop/src/video-player-window.js` 一致为 `2.5.21`，`web/` 与 `android/` 零改动）；核验 `desktop/src/updater.js` 与 `desktop/test/updater.test.js`。
- **操作步骤**：
  1. 静态审计 `desktop/src/updater.js` 与 `desktop/src/*.js`：确认零 `cmd.exe`、零 `.cmd` 脚本生成、零 `tasklist`、零 `| find` 管道、零 `.vbs`；确认 `buildDelayedInstallerScript` 生成纯 PowerShell 5.1 脚本（`Wait-Process -Id <pid> -Timeout <secs> -ErrorAction SilentlyContinue`、`Start-Sleep`、`Start-Process -FilePath $installerPath -ArgumentList @('/S', '--force-run') -PassThru -Wait -WindowStyle Hidden`、`$exitCode -ne 0` 自动回退可见安装向导、`Get-Process -Name $appProcessName` 防失联拉起、`try { ... } finally { Remove-Item -LiteralPath $PSCommandPath -Force -ErrorAction SilentlyContinue }` 自删），磁盘写入强制带 UTF-8 BOM（`\uFEFF`），且 `cleanupOldInstallers` 同时清理历史 `.cmd` 与 `.ps1` 残留。
  2. 审计隐藏引导与防注入逻辑：确认 `launchInstallerUpdate` 在 `win32` 下使用 `%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe` + `windowsHide: true` + UTF-16LE `-EncodedCommand` 执行 `Start-Process -FilePath '<psExe>' -ArgumentList @('-NoProfile', '-NonInteractive', '-WindowStyle', 'Hidden', '-ExecutionPolicy', 'Bypass', '-File', '"<scriptPath>"') -WindowStyle Hidden`（规避 Node.js/libuv `detached: true` 传入 `DETACHED_PROCESS` 导致 PowerShell 5.1 `ConsoleHost` 静默退出不执行 `-File` 的缺陷）；确认 `UNSAFE_PATH_CHARS_RE` 严格拦截 `&`、`|`、`\r`、`\n`、`$`、`` ` ``、`;`、`'`、`"`、`<`、`>`、`^`、`%`、`!` 等注入字符，脚本内路径与参数均采用单引号字面量零双引号插值。
  3. 运行 `cd desktop && npm ci && npm test` 与 `npx --no-install electron . --version`，在真实 Windows 环境下执行全量 **`44/44`** 单测（含真实 PowerShell 5.1 AST 中文空格路径解析校验与短命子进程 `Wait-Process` 等待 + `.ps1` 自删端到端实测），验证零黑窗、零语法错误、零残留脚本。
  4. 独立下载官方 Release `v2.5.21` 产物 `jianqiao-desktop.exe`、`desktop-version.json`、`SHA256SUMS.txt`，核验 PE `VersionInfo`（`FileVersion`/`ProductVersion` 为 `2.5.21`、`ProductName`/`FileDescription`/`OriginalFilename` 完整）、Authenticode 状态、精确字节数与 64 位 SHA-256 四方一致。
- **预期结果**：
  1. `desktop/` 全量单测 **`44/44`** 全绿（`fail=0 / skipped=0`），Windows 实机 PowerShell 5.1 AST 中文路径与短命子进程 `Wait-Process` + `.ps1` 自删 E2E 稳定通过，`electron . --version` 输出 `2.5.21`。
  2. 自更新全链路彻底消除 `find "<pid>"` 黑窗与挂死死锁，在含空格/中文路径与 Electron `app.quit()` 后稳定隐藏执行并自动自删临时 `.ps1`，危险字符注入 100% 拦截。
  3. 官方 Release `v2.5.21` `jianqiao-desktop.exe`、`desktop-version.json`、`SHA256SUMS.txt` 与 Release API 四方字节数与 64 位 SHA-256 完全一致，`web/` 与 `android/` 零回归。

#### TC-DESK-27：Electron 独立视频窗口导航漂移回正、标题防劫持与全屏权限放行（#248 / PR #249）
- **前置条件**：Windows Electron 桌面端升级至 **`v2.5.22`**（`desktop/package.json`、`desktop/src/main.js`、`desktop/src/preload.js`、`desktop/src/video-player-window.js` 版本号一致为 `2.5.22`，`android/` 零改动）；构建最新 `web/dist/` 并准备真实可播放视频流、404 视频与悬挂超时视频端点。
- **操作步骤**：
  1. 静态审计 `desktop/src/video-player-window.js`、`desktop/src/main.js` 与 `desktop/src/preload.js`：核验 `did-navigate-in-page` 与 `did-navigate` 监听偏离 `isAllowedVideoNavigationUrl` 时自动回正 `currentUrl` 且受 `inPageGuardCount < 2` 循环保护限制；核验 `page-title-updated` 拦截任何不含「舰桥视频播放」的标题篡改；核验 `will-navigate` 对同源非视频 URL（如 `/app`、`/r/...`）仅 `event.preventDefault()` 而不误调 `openExternalSafely`；核验同视频二次调用 `openVideo` 检测到 URL 漂移时强制重载自愈；核验 `setupPermissions` 白名单仅对同源 `allowedOrigin` 放行 `'fullscreen'`。
  2. 运行 `cd desktop && npm test` 与 `electron . --version`，核验 `44/44` 全量通过且输出 `2.5.22`。
  3. 启动真实 Electron 45 独立视频窗口实机验证：
     - 打开 `/app?video_window=1&room=room_huiben&att=vid_01&name=buai_kanshu_de_xiaohuli_karaoke_sample_v2.mp4` 校验零 `/api/admin/*` 与 `/sw.js` 泄漏、流畅播放、拖动进度、暂停/继续、`1.5x` 倍速、置顶切换、下载 IPC、全屏权限授权及切换 `vid_02` 单窗复用；
     - 注入 `history.pushState(null, '', '/r/room_huiben')` 校验立即被拉回原视频 URL 且恢复播放；注入 `document.title = '舰桥'` 校验窗口标题仍保留「舰桥视频播放」；注入 `window.location.assign('/app')` 校验静默拦截且零外链弹窗。
  4. 核验官方 Release `v2.5.22` 产物 `jianqiao-desktop.exe`、`desktop-version.json`、`SHA256SUMS.txt` 的精确字节数、64 位 SHA-256 四方一致及 PE `VersionInfo`（`2.5.22`）。
- **预期结果**：
  1. `desktop/` 全量单测 **`44/44`** 全绿，`electron . --version` 输出 `2.5.22`。
  2. 独立视频窗口在任何 SPA 漂移、标题篡改或同源跳链场景下均稳守当前视频播放页，零死循环、零误开外部浏览器、零主页面劫持，且全屏/置顶/下载/切换均正常。
  3. 官方 Release `v2.5.22` 产物四方校验与 PE 元数据 100% 一致，`android/` 保持零改动。

---

### 10. 独立 Vue 3 + Vite 网页端（`web/`，Issue #59, #60, #62, #63, #67, #71, #87, #95, #110, #134, #145, #154, #162, #166, #174, #178, #182, #185, #190, #194, #198 & #201）

#### TC-WEB-01：独立网页端 SPA 路由解析、生产构建结构与桌面端兼容（#59 / #62 / #63）
- **前置条件**：检出 `web/`（`router.js`、`vite.config.js`），运行 `cd web && npm ci && npm test && npm run build`。
- **操作步骤**：
  1. 执行 `router.test.js`（`createMemoryHistory`）及浏览器实机访问 `/`、`/app`、`/app/`、`/app?view=workspace`、`/r/<token>` 与未匹配路径 `/unknown-route`。
  2. 检查 `vite build` 产物 `web/dist/index.html` 与 `web/dist/assets/*` 资源引用前缀。
  3. 在 `430×590`（Electron 紧凑登录窗）视口检查登录页 DOM 选择器与横向溢出情况。
- **预期结果**：
  1. 所有路由均正常解析无 `RangeError: Maximum call stack size exceeded` 无限重定向崩溃，未知路径安全回落 `/app`（zero console error）。
  2. `dist/index.html` 与打包资源统一采用 `/assets/...`（`base: '/'`、`assetsDir: 'assets'`），不依赖或冲突后端 `/static/` 路径。
  3. 登录态稳定渲染 `.app-entry-wrap` / `.app-entry-card`、`430×590` 视口 `scrollWidth === clientWidth`（无横向溢出），登录后工作区暴露 `#chatApp.chat-app.chat-shell` 与 `#msgList` 选择器以兼容 Electron `window-mode.js`。

#### TC-WEB-02：网页端极简登录首屏、扫码二维码授权与弹窗式异常引导（#59 / PR #60）
- **前置条件**：启动独立 Vue 网页端（代理 `/api` 至服务端，需含 `#IL0I5E` 准入细化接口）；分别准备未绑定测试手机号与正常账号/扫码环境。
- **操作步骤**：
  1. 打开 `/app` 与 `/r/<token>` 检查首屏表单控件、Tab 切换及桌面端可视区域。
  2. 切换至「扫码登录」Tab，观察 `/api/auth/qr/create` 与 `/api/auth/qr/status` 轮询以及二维码与有效期倒计时展示。
  3. 在 `/app` 输入未登记测试手机号并点击「获取验证码」（触发 `POST /api/users/sms/send` 返回 `403 missing_invite`），检查「绑定专属项目链接」弹窗与取消/透传重发逻辑；登录返回 `need_nickname=true` 时核查昵称弹窗调用 `POST /api/users/nickname`。
- **预期结果**：
  1. 首屏仅保留「手机号登录 / 扫码登录」双 Tab、`#cPhone` 手机号与 `#cCode` 验证码框，无常驻昵称框、无常驻房间链接输入框、无 `#iosGuideCard` / `#otherClientsRow`；`/r/<token>` 清晰展示「已识别当前专属项目链接，登录后自动加入」。
  2. 点击扫码登录正常触发 `POST /api/auth/qr/create => 200` 渲染 `#qrImg`（`舰桥扫码登录二维码`）与剩余秒数倒计时，全程 0 Console 报错。
  3. 服务端返回 `403 missing_invite` 时仅弹出「绑定专属项目链接」对话框（不发短信），支持取消或填入 `/r/<token>` 自动重发；`need_nickname=true` 时弹出昵称框并保存后进入工作区。

#### TC-WEB-03：网页端单/多项目自适应布局与响应式直进体验（#59 / PR #60）
- **前置条件**：核验 `App.vue`、`onboarding.js`（`onboarding.test.js`）、`RoomSidebar.vue` 与 `ChatWorkspace.vue`。
- **操作步骤**：
  1. 验证普通单项目用户（`!isAdmin && rooms.length === 1`）在桌面宽屏与移动端视口登录后的界面结构与控制栏。
  2. 验证多项目用户或管理员（`isAdmin || rooms.length > 1`）在桌面宽屏与移动端视口下的会话切换与列表返回行为。
- **预期结果**：
  1. 桌面宽屏下，普通单项目用户自动隐藏左侧栏全宽展示聊天区（`#chatApp.is-single-room-desktop`），同时点击顶栏右上角 `⋯`（`#openChatSettingsBtn`）仍可进入独立配置页切换主题或退出并返回聊天；移动端单项目直进聊天页且不显示无效返回按钮。
  2. 多项目用户或管理员桌面端显示左侧会话栏与右侧聊天区双栏布局；移动端默认显示会话列表并支持进房与返回切换。

#### TC-WEB-04：网页端安全 Markdown 防 XSS 渲染与全量聊天交互能力（#59 / PR #60）
- **前置条件**：核验 `web/src/utils/markdown.js`、`markdown.test.js`、`mentions.test.js`、`systemNotice.test.js`、`rooms.test.js` 与 `ChatWorkspace.vue`。
- **操作步骤**：
  1. 验证原始 `<script>`/`<img onerror=...>` HTML 标签、危险协议链接（`javascript:`/`data:`/`vbscript:`）及常规 `https://` / `mailto:` / `/r/...` / 中文括注加粗渲染输出。
  2. 验证 `@成员` 高亮胶囊（代码/链接内不受干扰）、成员选择浮层过滤规则、双方确定性多色圆角头像及 `system` 居中 3 行可折叠系统通知。
  3. 验证附件上传/图片灯箱、引用回复、SSE 增量同步与自动贴底、深浅主题持久化。
- **预期结果**：
  1. `markdown-it` 配置 `html: false`，原始 HTML 作为纯文本安全转义，`validateLink` 仅允许 `https:|mailto:|tel:|/` 并剥离控制字符、外链强制 `rel="noopener noreferrer"`，`renderSafeMarkdown` 对 `@成员` 胶囊执行 `escapeHtml`。
  2. 双侧气泡头像区分 AI / 官方 / 普通成员，输入 `@` 过滤成员（排除 `system`/邮箱/URL），`system` 系统通知居中显示、超 3 行自动折叠支持展开/收起。
  3. Vitest 全量单测（含 `markdown`、`mentions`、`systemNotice`、`onboarding`、`rooms`、`router`、`navigation`）100% 通过。

#### TC-WEB-05：独立网页端 1:1 原版视觉骨架还原、4 组配置页与微信式输入栏（#67 / PR #69）
- **前置条件**：分别准备移动端竖屏（`390×844`）与桌面端宽屏（`1280×800`）视口，核验 `App.vue`、`RoomSidebar.vue`、`SettingsView.vue`、`ChatWorkspace.vue` 与 `navigation.js`。
- **操作步骤**：
  1. 在移动端列表页检查顶栏标题与线性动作按钮、底部导航栏（`.mobile-tabbar`），切换底部「配置」Tab 查看 4 组微信风卡片设置页及浅/深/跟随系统三态主题开关。
  2. 进入聊天详情页检查顶栏 `<` 返回（含其余会话未读胶囊 `#backUnreadBadge`）、绿点状态、右上角 `⋯`（进入配置页时检查左上 `< 返回`）以及底部输入栏 `#composerActionBtn` 与附件面板 `#attachPanel`。
  3. 在桌面端多项目模式检查左侧底栏 `#sidebarDesktopFoot`（头像 + 文案 + 齿轮）与双栏结构。
- **预期结果**：
  1. 移动端首页顶栏居中显示「舰桥」配搜索与 `⊕` 按钮，底部常驻 `.mobile-tabbar`（「消息」带未读角标 +「配置」）；点击「配置」进入 `data-view="settings"`，保留 `.mobile-tabbar` 且隐藏 `#settingsBackBtn`，展示「账号与身份 / 消息与通知 / 外观主题 / 客户端与版本」4 组卡片，三态主题切换立即更新 `document.documentElement.dataset.theme`。
  2. 聊天页顶栏展示 `<` 返回与 `⋯`，由 `⋯` 进配置页时显示 `#settingsBackBtn` 可返回聊天；底部空态展示圆形 `+`（点击展开「图片 / 视频 / 文件」三列 `#attachPanel`），输入字符（含 `@` 触发 `#mentionMenu`）立即切换绿色 `发送`（`data-mode="send"`）。
  3. 桌面端多项目模式稳定显示左侧 `.sidebar-desktop-foot` 与双栏 `#chatApp.chat-app.chat-shell` + `#msgList`。

#### TC-WEB-06：网页端移除常用/不常用与微信式多会话置顶、持久化及新消息上浮（#71 / PR #72）
- **前置条件**：多会话已登录环境（至少包含 `A/B/C/D/E` 五个会话），核验 `rooms.js`、`RoomSidebar.vue` 与 `rooms.test.js`。
- **操作步骤**：
  1. 检查会话列表顶部与筛选区域，确认「全部 / 常用 / 不常用」分类 Tab 已彻底移除。
  2. 在桌面端依次通过悬停图钉按钮（`.sidebar-item-pin`）与右键菜单（`.room-context-menu`）置顶会话 `A → B → C`，检查 DOM 顺序、置顶背景色/图钉标识后刷新页面；随后取消置顶 `B`、再次置顶 `B`。
  3. 模拟普通区最旧会话（如 `E`）收到实时 SSE 新消息（或发送消息）后检查排序，并测试关键词搜索及移动端长按（`touchstart` -> `.room-action-sheet`）置顶交互。
- **预期结果**：
  1. 列表中不存在任何「全部 / 常用 / 不常用」Tab，默认按最新消息时间倒序展示全部未归档会话。
  2. 依次置顶 `A → B → C` 后 DOM 顺序严格为 **`[C, B, A]`（后置顶排在早置顶上面）** 且具备置顶底色与 `.sidebar-pin-tag`；刷新页面后以 `{ version: 2, order }`（`localStorage['jianqiao_pinned_rooms_v1']`）保留 `[C, B, A]`；取消 `B` 后置顶区变 `[C, A]`、`B` 回普通区，再置顶 `B` 后变为 `[B, C, A]`。
  3. 普通区会话收到新消息立即上浮至普通区第一名（严格位于置顶区 `[B, C, A]` 下方）；搜索匹配结果仍保持置顶区（后置顶在上）+ 普通区（新消息在上）；移动端长按弹出「置顶聊天 / 移出会话列表 / 取消」面板可正常置顶会话。

#### TC-WEB-07：舰桥官方网站、四端动态版本下载、离线 SVG 二维码与多视口上手指南（#87 / PR #88）
- **前置条件**：检出 `web/`（`OfficialLandingPage.vue`、`landing.js`、`landing.css`、`qrcode.js`、`landing.test.js`），启动生产构建静态服务并代理现网 `/api/client/version`。
- **操作步骤**：
  1. 在桌面端（`1280×800`）与移动端（`390×844`）访问 `/`（及 `/home`），检查自然纵向滚动、横向溢出、悬浮毛玻璃顶栏、深浅主题切换及移动全高抽屉开合。
  2. 向下滚动经过价值标语区（`.lp-tagline-section`），核对 `.lp-tagline-seg.is-lit` 逐段点亮；进入 `#download` 核对 Android / Windows 动态版本与下载链接、离线 `<svg>` 二维码网络请求及 SHA-256 展开面板；另模拟 `/api/client/version` 返回 `500` 异常验证兜底回退。
  3. 点击 iPhone 卡片「查看添加步骤」检查跳转并激活 `guide-tab-iphone`，依次切换 5 个上手指南 Tab，并展开/收起 8 条 FAQ 手风琴。
- **预期结果**：
  1. `/` 与 `/home` 设置 `document.documentElement.dataset.page = 'landing'`，支持自然纵向滚动且 `scrollWidth === clientWidth`（`1280` / `390` 均无横向溢出），深浅主题无缝切换、移动端全高抽屉点锚点自动收起且 0 Console/Page 报错。
  2. 标语 8 个分段随滚动逐步全部点亮；`#download` 实时展示现网 `Android` / `Windows` 最新版本号（如 `v2.4.6` / `v2.4.1`）与 `/download/android`、`/download/desktop` 链接，二维码由纯前端 `qrcode.js` 生成离线 `<svg>` 且零外部二维码 API 请求；版本接口失败时展示 `.lp-fallback-note` 并回退 `DEFAULT_CLIENT_VERSIONS` 不白屏。
  3. 「查看添加步骤」准确跳转并选中「iPhone 主屏幕」Tab，5 类上手指南（各 3 步）与 8 条 FAQ 交互及页脚/CTA 均可用。

#### TC-WEB-08：官网对外保密红线审查及 `/app` / `/r/:token` 工作台零样式污染隔离（#87 / PR #88）
- **前置条件**：检查 `OfficialLandingPage.vue`、`landing.js`、`landing.css`、`qrcode.js`、`index.html`、`web/dist/` 构建产物及 `ChatShellApp.vue`。
- **操作步骤**：
  1. 对官网源码、构建产物与浏览器渲染 `document.body.innerText` 执行保密关键词扫描（核查内部协作总线、后台架构实现及大模型/供应商名称）。
  2. 从 `/` 点击顶栏「打开网页版」跳转至 `/app`，并在 `430×590` 视口分别直访 `/app`、`/app/`、`/r/testroom123` 与未知路径 `/unknown-route-check`，核验扫码登录与未登记手机号 `403` 弹窗。
  3. 在 `/app` Mock 已登录态下检查 `1280×800` 与 `390×844` 聊天工作台（置顶排序、无旧版分类 Tab、底栏导航与 `landing.css` 零污染）。
- **预期结果**：
  1. 公开官网源码、构建产物与页面渲染文本中内部架构、协作总线及大模型/供应商名称命中数均为 **0**。
  2. 跳转 `/app` 与直访工作台路由均切换为 `html[data-page="app"]` 与标题 `舰桥`，无 `.lp-root` 残留或纵向滚动/样式污染，`430×590` 视口登录页、扫码与 403 弹窗完全兼容 Electron 桌面端。
  3. 已登录工作台（`#chatApp.chat-app.chat-shell` + `#msgList`）保留既有微信置顶、双栏/单项目与移动端 `.mobile-tabbar` 全部能力，0 Console/Page 报错。

#### TC-WEB-09：网页端新消息贴底自动吸附、几何变化防误判与 `↓ N 条新消息` 回底控制（#95 / PR #96）
- **前置条件**：检出 `web/`（`scroll.js`、`ChatWorkspace.vue`、`ChatShellApp.vue`、`legacy.css`、`scroll.test.js`），运行 `npm test` 与 `npm run build` 并在桌面（`1280×800`）及移动端（`390×844`）真实浏览器访问生产构建 `web/dist/`。
- **操作步骤**：
  1. 运行 `cd web && npm test` 核验 `test/scroll.test.js` 贴底状态机全套单元测试（`NEAR_BOTTOM_TOLERANCE_PX = 80`、`JUMP_SHOW_THRESHOLD_PX = 200`、`detectGeometryChange`、`createScrollController`）。
  2. 进入包含长历史消息的房间，核查首刷后 `#msgList` 距离底部距离（`scrollHeight - (scrollTop + clientHeight)`）及 `#scrollBottomBtn` 状态；随后保持贴底态连续接收多条 SSE 推送消息。
  3. 保持贴底态依次触发：输入框多行增高、展开 `+` 附件面板、点击引用消息展示 `#replyBanner`、缩放浏览器视口高度、接收含延迟加载图片的 SSE 消息，随后再接收新 SSE 消息。
  4. 主动向上滚动超过 `200px` 浏览历史消息，记录 `scrollTop` 并经 SSE 推送 2 条他人消息；随后发送一条己方消息；再次上翻并收到 1 条他人消息后点击 `#scrollBottomBtn` 再收一条 SSE 新消息；最后滑至顶部点击「加载更早消息」（`#loadMoreBtn`）。
- **预期结果**：
  1. `test/scroll.test.js` 7 项单元测试全绿通过。
  2. 进房首刷与贴底态连续接收多条 SSE 新消息均精确吸附到底部（`gap <= 2px`），且不显示 `#scrollBottomBtn`。
  3. 贴底态下任何容器/内容几何变化均由 `detectGeometryChange` 与双容器 `ResizeObserver` / 媒体 `load` 捕获事件及时重锁底部，`pinnedToBottom` 不被误取消，后续来信仍自动吸附到底（`gap <= 2px`）。
  4. 主动上翻超过 `200px` 先显示 `↓ 回到底部`，收到 2 条他人新消息后 `scrollTop` 严格保位不变且 `#scrollBottomBtn` 显示 **`↓ 2 条新消息`**（`.has-unread`）；己方发信立即强滚至底并清零计数；点击 `#scrollBottomBtn` 平滑回底并恢复后续新消息自动吸附；点击「加载更早消息」按 `scrollHeight` 增量补偿 `scrollTop`，严格保位不跳底。

#### TC-WEB-10：Web/桌面端聊天室标题栏人数、`RoomMembersDrawer` 成员抽屉与 SSE `presence` 实时同步（#110 / PR #111）
- **前置条件**：检出 `web/`（`members.js`、`RoomMembersDrawer.vue`、`ChatWorkspace.vue`、`ChatShellApp.vue`、`client.js`、`sse.js`、`members.test.js`），运行 `npm test` 与 `npm run build` 并在桌面宽屏（`1280×800`）与移动竖屏（`390×844`）浏览器访问生产构建 `web/dist/`。
- **操作步骤**：
  1. 运行 `cd web && npm test` 核验 `test/members.test.js` 6 项单测；进入房间核对标题栏 `#roomTitle` 与 `#roomMemberCount` 展示及浅/深色样式。
  2. 点击右上角 `#openChatSettingsBtn`（`⋯`）打开 `#roomMembersDrawer`，核验桌面右侧抽屉 / 移动底部圆角弹层形态、三列真人统计（已加入 / 在线 / 离线，排除 AI）、在线/离线成员分组及徽章（`官方`/`我`）/相对活跃时间、独立「常驻助手（不计入真人人数）」行及无手机号明文。
  3. 保持面板开启，由服务端经 SSE 推送 `event: presence` 更新在线人数与新增在线成员，检查标题栏与抽屉实时同步；测试点击底部「全局配置与账号设置 ›」跳转、`Esc` 与点击遮罩关闭。
  4. 模拟 `/api/rooms/{token}/members` 返回 `404` 后点击 `⋯` 检查降级重试态，再恢复接口并点击「重新加载」。
- **预期结果**：
  1. `test/members.test.js` 6/6 全绿；标题栏准确展示 `房间名 (N)`。
  2. 桌面端呈右侧 `360px` 抽屉、移动端呈 `16px` 顶部圆角底部弹层，浅/深色模式清晰无透底或溢出；三项统计准确排除 AI 助手，成员信息零手机号明文。
  3. 收到 SSE `presence` 后标题栏数字与已开启抽屉自动静默刷新并同步增减成员；点击「全局配置与账号设置 ›」进入 `SettingsView`，`Esc` 与遮罩均正常关闭抽屉。
  4. `404` 时不白屏不报错，展示「当前服务暂未返回成员列表，请稍后重试」与「重新加载」按钮，点击「重新加载」后恢复正常展示；官网 `/` 与登录页 `/app` 零回归且全程 `0 Page Error`。

#### TC-WEB-11：网页端聊天室首屏最新 30 条与上滚自动分批加载及防级联守卫（#134 / PR #135）
- **前置条件**：检出 `web/`（`client.js`、`scroll.js`、`ChatShellApp.vue`、`ChatWorkspace.vue`、`legacy.css`、`pagination.test.js`），运行 `npm test` 与 `npm run build` 并在桌面宽屏（`1280×800`）与移动竖屏（`390×844`）真实浏览器访问生产构建 `web/dist/`。
- **操作步骤**：
  1. 运行 `cd web && npm test` 核验 `test/pagination.test.js`（5 项单测：`ROOM_MESSAGE_PAGE_SIZE = 30`、`TOP_LOAD_THRESHOLD_PX = 120`、`fetchRoomMessages` 默认参数与 `hasMore` 兜底、`shouldTriggerLoadMoreOnScroll` 全边界防级联、`computePrependedScrollTop` 锚点补偿与 `mergeOlderMessagesPage` 去重及 30 整数倍空页收敛）及既有 `test/scroll.test.js`（7 项）。
  2. 进入包含 90 条消息的聊天室，监控网络请求与页面加载态（`#initialLoadingState`），进房落底后静置观察是否产生多余分页请求。
  3. 使用鼠标滚轮/触摸向上滚动至 `#msgList` 顶部阈值（`scrollTop <= 120px`）内，观察顶部加载态（`#historyLoadingTip`）、请求参数、头插 30 条后 `scrollTop` 位置与阅读锚点保位情况，并静置观察是否继续级联连拉。
  4. 进入总消息数恰好为 30 整数倍（60 条）且后端前两页返回 `has_more: true` 的房间，连续上滚拉取至第 3 次返回 `messages: []` + `has_more: false` 的边界，核对顶部提示与后续上滑行为。
  5. 快速从慢响应房间切至另一房间验证 `roomLoadSeq` + `activeRoomToken` 竞态隔离；模拟 `before_id` 请求返回 HTTP 500 后点击兜底按钮 `#loadMoreBtn` 重试；同步回归 `TC-WEB-09` 贴底自动吸附与 `↓ N 条新消息` 交互及 `/`, `/app` 公开页。
- **预期结果**：
  1. `test/pagination.test.js`（5/5）与 `test/scroll.test.js`（7/7）全绿通过。
  2. 进房期间展示「正在加载最近消息…」而非误闪空房间提示，网络层严格仅发出 1 次 `GET /api/rooms/:token/messages?limit=30`（渲染 30 条并精确贴底 `gap = 0`），`roomScrollReady` 守卫彻底屏蔽初进贴底期级联请求。
  3. 主动上滚进入 `<= 120px` 时自动发起 1 次 `before_id=<oldestId>&limit=30` 并展示 `#historyLoadingTip`（「正在加载更早消息…」），头插 30 条后 `computePrependedScrollTop` 精确补偿 `scrollTop` 保持阅读锚点丝毫不跳屏，且释放后重置 `hasUserScrolled = false` 绝不级联连拉下一页。
  4. 30 整数倍边界在收到空页 `[]` 后平滑收敛为 `hasMore = false`，顶部展示 `#historyEndTip`（「已显示全部历史消息」）、隐藏 `#loadMoreBtn` 且再次上滚不发重复请求。
  5. 慢响应旧房间消息被 `roomLoadSeq` 严格丢弃绝不串房；HTTP 500 失败弹出错误提示并保留 `#loadMoreBtn` 可点击重试成功；`TC-WEB-09` 自动贴底与 `↓ N 条新消息`、官网 `/` 与 `/app` 登录页零回归，全程 `0 Page Error`。

#### TC-WEB-12：网页版 Emoji 彩色字体兜底与管理员专属复制聊天室 URL（#145 / PR #147）
- **前置条件**：检出 `web/`（`tokens.css`、`landing.css`、`markdown.css`、`rooms.js`、`RoomMembersDrawer.vue`、`ChatShellApp.vue`、`ChatWorkspace.vue`、`web/test/emoji-and-room-url.test.js`），运行 `npm ci && npm test`（12 文件 59/59 全绿）与 `npm run build`（产出包含自托管 `.woff2` 的 `web/dist/`），并在桌面宽屏（`1280×800`）与移动竖屏（`390×844`）真实浏览器访问生产构建 `web/dist/`。
- **操作步骤**：
  1. 审计 `tokens.css`、`landing.css`、`markdown.css`、`web/package.json` 及生产 `web/dist/`，核查 `@font-face` `JianqiaoEmoji` 与 `twemoji-colr-font` 打包情况、字体栈优先级及外部 CDN 请求命中数。
  2. 在真浏览器进入含全套彩色 Emoji（`🎉 👍 🔀 🆕 ✅ 💡 👨‍👩‍👧‍👦 ⚠️`）、行内代码、代码块、系统通知与长消息引用的聊天室，检查各区域计算样式 `fontFamily`、`twemoji-*.woff2` 响应状态及 `truncateUnicodeSafe` 对长消息引用摘要的截断结果；同时核查 `desktop/` `npm test`（`27/27`）。
  3. 分别以管理员（`isAdmin=true`）和普通用户（`isAdmin=false`）身份打开聊天室右上角「⋯」抽屉 `#roomMembersDrawer`：管理员视图检查 `#adminRoomUrlCard` 与 `#copyRoomUrlBtn` 点击复制到剪贴板、按钮文字切换与 Toast 反馈；普通用户视图检查 DOM 节点与文案是否严格隐藏；并同步回归 `TC-WEB-09` / `TC-WEB-11` 与 `/`、`/app` 页面。
- **预期结果**：
  1. 源码与生产 `web/dist/` 零海外 CDN URL（`CDN_SECURITY_HITS=0`、`CSS_EXTERNAL_URL_COUNT=0`），`assets/twemoji-*.woff2` 经 Vite 打包入 `web/dist/assets/` 且真浏览器加载返回 HTTP `200`（`font/woff2`）、`document.fonts` `JianqiaoEmoji` 状态为 `loaded`。
  2. 聊天气泡 `.md-body`、`.md-body code`、`.md-body pre code`、`#msgInput`、`.sys-notice-body`、`.sidebar-item-preview` 与官网 `.lp-root` 的计算 `fontFamily` 均完整包含 `'Apple Color Emoji'`、`'Segoe UI Emoji'`、`'Noto Color Emoji'`、`'JianqiaoEmoji'` 且严格排在 `'Segoe UI Symbol'` 之前；`truncateUnicodeSafe` 截断后零孤立 UTF-16 代理对且完整保留 `👨‍👩‍👧‍👦` 复合序列；`web/` **59/59** 与 `desktop/` **27/27** 单测全绿。
  3. 管理员打开抽屉展示 `#adminRoomUrlCard` 及完整 `<origin>/r/<token>`，点击 `#copyRoomUrlBtn` 写入剪贴板、按钮切为「已复制」并弹出「已复制聊天室链接」Toast；普通用户抽屉 DOM 中 `adminCardCount === 0`、`copyBtnCount === 0` 且无任何链接文本；`TC-WEB-09`/`11` 及 `/`, `/app` 零回归且无异常报错。

#### TC-WEB-13：网页端（含桌面端）聊天室交互式选择题卡片（#154 / PR #155）
- **前置条件**：检出 `web/`（`src/utils/choice.js`、`src/components/ChoiceCard.vue`、`src/components/ChatWorkspace.vue`、`src/components/ChatShellApp.vue`、`src/utils/markdown.js`、`src/utils/navigation.js`、`src/utils/__tests__/choice.test.js`），运行 `npm ci && npm test`（13 文件 **74/74** 全绿）与 `npm run build`（产出 `web/dist/`），并在桌面宽屏（`1280×800`）与移动竖屏（`390×844`）真实浏览器访问生产构建 `web/dist/`。
- **操作步骤**：
  1. 审计 `ChoiceCard.vue` 与 `choice.js`：核查选项文本纯文本插值（零 `v-html`）、无内嵌提交按钮与「其他」输入框、显式传入 `allow_custom: true` 仍不渲染输入框、默认 `allow_none=true` 渲染「以上都不选」（仅 `allow_none: false` 隐藏）及最大 `20` 项截断。
  2. 分别渲染单选（```` ```choice ````）与多选（```` ```jianqiao-choice ````）卡片并点击选项：验证单选「A → 以上都不选 → 再次点击取消」及 `#clearChoiceDraftBtn` 清除逻辑，验证多选「A+C → 以上都不选 → 重选 A+C」、跨卡片选稿独占以及底部 `#choiceDraftBanner` 提示条与 `#composerActionBtn`（`plus` ↔ `send`）联动。
  3. 勾选多选选项并在 `#msgInput` 输入补充文字点击「发送」、使用「重选」空文本发送及单选按 `Enter` 发送，检查请求体 `content` 格式与 `reply_to_id`、发送后卡片锁定态（「✓ 已回复」+「重选」）及刷新页面后的已选状态还原。
  4. 检查左侧会话列表预览 `.sidebar-item-preview`、引用回复 `#replyBanner`、桌面通知摘要及非法 JSON ```` ```choice ```` 块降级渲染，同时测试暗色主题（`data-theme="dark"`）与既有能力（彩色 Emoji、管理员复制链接、30 条分页、贴底 SSE、`/` 与 `/app`）回归。
- **预期结果**：
  1. `ChoiceCard.vue` 零 `v-html`、零 `<input>`/`<textarea>`、零内部「确认提交」按钮，默认展示「以上都不选」；`web/` **13 文件 74/74** 与 `desktop/` **27/27** 单测全绿。
  2. 点击选项绝不直接发出消息，底部立即展现 `#choiceDraftBanner` 并将 `#composerActionBtn` 切为绿色 `发送`；单选/多选与「以上都不选」及跨卡片待发草稿严格互斥，取消选择或点 `×` 且输入框为空时平滑恢复 `+` 按钮。
  3. 发送时携带标准引用格式（`> [选择题] <题干>\n\n已选择…` + 可选 `\n补充说明：<文字>`）及 `reply_to_id`，发出后锁定卡片、清空草稿条与输入框、恢复 `+`；点击「重选」可再次改选发送，刷新页面按最新回复与 `localStorage` 准确还原已选状态。
  4. 会话列表预览、引用横幅与通知均干净展示 `[选择题] <题干>` 而不露 JSON 源码；非法 JSON 块优雅降级为普通代码块；暗色主题与手机窄屏均无横向溢出；既有功能全绿且全程 **`0` Console Error / `0` Page Error**。

#### TC-WEB-14：三端统一更换写实「舰桥宇宙飞船」品牌新 Logo（#162 / PR #163）
- **前置条件**：检出 `origin/main@45c3192`（Android `v2.5.9 / versionCode=30`、Windows Desktop `v2.5.9`、Web `web/`），分别运行 `cd web && npm ci && npm test && npm run build`（14 文件 **76/76**）、`cd desktop && npm ci && npm test`（**27/27**）与 `cd android && .\gradlew.bat testDebugUnitTest --no-daemon`（24 套件 **135/135**），并在 `1280×800` 与 `390×844` 真浏览器访问生产 `web/dist/`。
- **操作步骤**：
  1. 校验 Android 资源：`mipmap-mdpi/hdpi/xhdpi/xxhdpi/xxxhdpi/ic_launcher.png`（48/72/96/144/192px）、`mipmap-anydpi-v26/ic_launcher.xml` + `values/colors.xml`（`#0C1438`）+ `drawable-nodpi/ic_launcher_foreground.png`（432px），确认旧 `drawable/ic_launcher.xml` 已移除且纯白状态栏图标 `drawable/ic_notification.xml` 完好保留。
  2. 校验 Windows Desktop 资源：`desktop/assets/jianqiao.ico` 含 `[16, 24, 32, 48, 64, 128, 256]` 全部 7 档尺寸且已清理 `desktop/assets/icon.svg`，校验官方 Release `v2.5.9` `jianqiao-desktop.exe` 的 PE `VersionInfo`（`FileVersion=2.5.9`、`ProductVersion=2.5.9`、`OriginalFilename=jianqiao-desktop.exe`）。
  3. 校验 Web 图标与 Playwright 实测：核对 `web/public/logo.png`（256×256）、`favicon.ico`（16/32/48px）、`apple-touch-icon.png`（180×180）、`icon.svg`（委托 `/logo.png`）、`index.html`、`LoginScreen.vue`、`OfficialLandingPage.vue`（导航栏与页脚）与 `ChatShellApp.vue` 通知图标；在双视口下验证 `/`、`/app`（亮/暗主题）图像加载与既有聊天室功能回归。
- **预期结果**：
  1. 三端单测全绿（Web **76/76**、Desktop **27/27**、Android **135/135**），`aapt2` 与 `apksigner` 验证 Release `v2.5.9` APK（`versionCode=30` / `versionName="2.5.9"` / 自适应图标 `res/BW.xml`）通过且备案证书指纹 100% 一致。
  2. Windows 官方安装器 `jianqiao-desktop.exe` 精确字节数与 SHA-256 匹配 `SHA256SUMS.txt` 与 `desktop-version.json`，PE 版本元数据准确升级至 `2.5.9`。
  3. Playwright 双视口下 `/logo.png`、`favicon.ico`、`apple-touch-icon.png` 均返回 HTTP `200 OK`；官网 `/` 顶栏/页脚及 `/app` 登录页 `<img>` 均加载 `256×256` `/logo.png`（`complete=true`），无 `.lp-brand-mark` 或 `/icon.svg` 残留，亮/暗主题均零横向溢出，选择题/Emoji/复制链接/分页/SSE 全部零回归且 **`0` Console Error / `0` Page Error**。

#### TC-WEB-15：网页端与桌面端登录/退出窗口模式联动及聊天室全局 `Ctrl+V` 无感贴图加固（#166 / PR #167）
- **前置条件**：检出 `origin/main@6008250`（`web/src/utils/clipboard.js`、`ChatShellApp.vue`、`ChatWorkspace.vue`、`web/test/clipboard-and-desktop.test.js`），运行 `cd web && npm ci && npm test && npm run build`（15 文件 **83/83** 全绿）与 `cd desktop && npm ci && npm test`（**27/27** 全绿），并在桌面宽屏（`1280×800`）与移动竖屏（`390×844`）真实浏览器注入模拟 `window.jianqiaoDesktop` 桥接访问生产 `web/dist/`。
- **操作步骤**：
  1. 运行 `cd web && npm test` 核验 `test/clipboard-and-desktop.test.js`（7 项：`extractClipboardImageFile` 的 `items`/`files` 提取与自动命名、`clipboardHasPlainText`、`dataUrlToImageFile`、`isForeignEditableTarget`、`resolveDesktopWindowMode` 以及 Vue 组件联动契约）及全量 **15 文件 83 项**单测。
  2. 在 `/app` 注入模拟 `window.jianqiaoDesktop` 后依次观测：启动 `bootstrapping` 与未登录态 `setWindowMode` 调用记录 -> 手机号验证码登录成功进入聊天室 -> 经设置页退出登录返回 `/app`。
  3. 在聊天室 `/r/:token` 分别测试：焦点离开 `#msgInput` 时触发 `onScreenshotCopied` 回调；焦点离开 `#msgInput` 时通过 `clipboardData.items`、`clipboardData.files`（空文件名自动命名为 `screenshot-YYYYMMDD-HHmmss.png`）、真实 `Control+v`（触发 `readClipboardImage()` 兜底）以及桌面菜单 `onPasteRequested`（触发 `readClipboardImage()` 兜底）粘贴截图上传。
  4. 核验安全保护与全回归：焦点落在搜索框 `#sidebarSearch` 或外来可编辑输入控件时触发图片粘贴检查是否劫持；焦点在 `#msgInput` 粘贴纯文本检查是否误走图片上传或调用 `readClipboardImage()`；同步回归 `/logo.png`（`256×256`）、选择题卡片、Twemoji、管理员复制链接、30 条分页、贴底 SSE 与暗色模式溢出。
- **预期结果**：
  1. `web/` 单测 **15 文件 `83/83`** 与 `desktop/` **`27/27`** 全绿，源码与 `web/dist/` 安全扫描零海外 CDN / 零密钥 / 零内部词泄漏。
  2. `bootstrapping` 与未登录态仅调用 `setWindowMode('login')`（绝不提前误发 `'main'`），登录成功后切为 `setWindowMode('main')`，退出登录后立即回调 `setWindowMode('login')`。
  3. `onScreenshotCopied` 自动聚焦 `#msgInput` 并弹出 Toast「`截图已复制到剪贴板，按 Ctrl+V 粘贴发送`」；离焦状态下四种粘贴路径（`items`、`files`、`Control+v` 与 `onPasteRequested`）均稳定触发图片上传。
  4. 焦点位于搜索框或外来输入控件时 `defaultPrevented === false` 且不触发上传；`#msgInput` 纯文本粘贴保持原生行为（`defaultPrevented === false`、零 `readClipboardImage()` 调用、零上传）；所有既有功能零回归，全程 **`0` Console Error / `0` Page Error / `0` 外部请求**。

#### TC-WEB-16：Web/桌面端账号隔离本地聊天缓存、`after_id` 增量同步、上滑优先读本地与桌面端媒体缓存联动（#174 / PR #175）
- **前置条件**：检出 `origin/main@8d77d39`（`web/src/utils/localCache.js`、`web/src/api/client.js`、`ChatShellApp.vue`、`ChatWorkspace.vue`、`ImageLightbox.vue`、`markdown.js`、`choice.js`、`web/test/local-cache.test.js`），运行 `cd web && npm ci && npm test && npm run build`（16 文件 **93/93** 全绿）与 `cd desktop && npm ci && npm test`（**33/33** 全绿），并在桌面宽屏（`1280×800`）与移动竖屏（`390×844`）真实浏览器注入模拟 `window.jianqiaoDesktop` 桥接访问生产 `web/dist/`。
- **操作步骤**：
  1. 运行 `cd web && npm test` 核验 `test/local-cache.test.js`（10 项：`resolveAccountKey` 账号隔离、`planRoomSync`/`nextIncrementalStep`/`planOlderHistoryLoad`、IndexedDB `jianqiao_chat_cache_v1` 跨重启持久化与单房容量裁剪、无 IndexedDB 降级、`after_id` 增量同步与超 3 页回退全量、SSE 后台写穿缓存、`fetchSessionState` 并行鉴权、Markdown/Choice 500 条有界 LRU 缓存及组件联动契约）与全量 **16 文件 93 项**单测。
  2. 在 `/app` 验证并行鉴权（`/api/admin/me` 与 `/api/users/me` 并发发出）、未确认登录前稳守 `setWindowMode('login')` 绝不渲染聊天主区；SMS 登录后进入含历史消息的房间 A（先加载最新 30 条并上滑加载 1 页存入 IndexedDB），切至房间 B 再切回房间 A（同时服务端新增消息），并执行页面 `reload()` 模拟冷重启。
  3. 刷新后检查浏览器 IndexedDB `jianqiao_chat_cache_v1` 数据落盘及 `after_id` 增量同步结果；在房间 A 滑至顶部点击加载更早消息，检查前 1 次是否零网络 `before_id` 纯读本地且保位不跳屏、本地不足时再走远端 `before_id`。
  4. 在包含图片与普通文件附件的房间 B（模拟 `window.jianqiaoDesktop.mediaCacheEnabled = true`）：检查图片优先请求 `jianqiao-cache://image/{roomToken}/{attachmentId}` 及 `@error` 回退与灯箱预览；检查渲染文件卡片时仅调用本地 `getCachedFileStatus` 且零文件网络请求、零「已缓存」角标；点击「下载」与「预览」校验 `openOrDownloadAttachment` 调用、「已缓存」角标展现及刷新后零重复下载；同步回归选择题卡片、全局 `Ctrl+V` 贴图、Twemoji、管理员复制链接、暗色模式与桌面窄宽窗。
- **预期结果**：
  1. Web Vitest **16 文件 `93/93`** 与 Desktop **`33/33`** 全绿；源码与 `web/dist/` 安全扫描零海外 CDN / 零密钥 / 零内部词泄漏。
  2. 切换已缓存房间与页面刷新冷重启 0ms 秒显本地聊天记录（无 `#initialLoadingState` 清屏转圈），`fetchRoomDetail` 不阻塞消息展示，后台静默发出 `after_id` 增量请求无缝合并新消息；IndexedDB `jianqiao_chat_cache_v1` 按 `admin:<staffName>` / `user:<id>` 严格隔离，登出/401 清理 L1 内存缓存。
  3. 上滑翻历史优先从 IndexedDB 读出并保持滚动锚点（`scrollTop > 0`），不发多余 `before_id` 请求；本地不足且 `hasMoreHistory` 为真时再发 `before_id` 拉远端至显示 `#historyEndTip`。
  4. 图片与灯箱优先绑定 `jianqiao-cache://image/` 并支持 `@error` 回退 `/api/rooms/...`；文件卡片展示阶段零文件网络预拉取，点击「下载」/「预览」才走 `openOrDownloadAttachment` 并显示「已缓存」标识；所有既有能力零回归，全程 **`0` Console Error / `0` Page Error / `0` 外部请求**。

#### TC-WEB-17：Web/桌面端新消息通知环境分流（桌面无 Toast 闪动 vs 浏览器原弹窗）与设置页文案适配（#178 / PR #179）
- **前置条件**：检出 `origin/main@3e97b92`（`web/src/utils/notifications.js`、`ChatShellApp.vue`、`SettingsView.vue`、`web/test/notifications.test.js`），运行 `cd web && npm ci && npm test && npm run build`（17 文件 **97/97** 全绿）与 `cd desktop && npm ci && npm test`（**35/35** 全绿），并在桌面宽屏（`1280×800`）与移动竖屏（`390×844`）真实浏览器分别以「模拟 `window.jianqiaoDesktop`」与「普通浏览器（无 `window.jianqiaoDesktop`）」访问生产 `web/dist/`。
- **操作步骤**：
  1. 运行 `cd web && npm test` 核验 `test/notifications.test.js`（4 项：`dispatchIncomingNotification` 桌面/浏览器双分流、`resolveNotificationSettingsStatus` 文案与组件连线契约）及全量 **17 文件 97 项**单测。
  2. 在桌面端模拟上下文中，分别于 `Notification.permission === 'default'` 与 `'granted'` 下通过 SSE 推送非当前房间新消息，检查 `window.Notification` 构造次数与 `window.jianqiaoDesktop.notifyIncoming({ roomToken, unreadCount })` 参数；触发窗口 `focus` 或进入未读房间使总未读归零，校验 `clearIncomingAlert()` 调用。
  3. 进入「配置」页校验桌面端 `#settingsNotifyStatus`（「图标闪动」）、`#settingsNotifySub`（「新消息通过任务栏与托盘图标闪动提醒（不弹右下角窗口）」）及 `#settingsPcDownloadRow` 副标题，点击 `#settingsNotifyRow` 检查是否仅弹 Toast 而不调用 `Notification.requestPermission()`。
  4. 在普通浏览器上下文（无 `window.jianqiaoDesktop`、`Notification.permission === 'granted'`）下推送后台 SSE 新消息并进入「配置」页，核验原生 `Notification` 构造与原文案；同步回归 `v2.5.12` 本地缓存/媒体按需缓存、`v2.5.10` 登录窄窗/`Ctrl+V`、选择题、Twemoji 与暗色模式。
- **预期结果**：
  1. Web Vitest **17 文件 `97/97`** 与 Desktop **`35/35`** 全绿，源码与 `web/dist/` 安全扫描零敏感信息/外链泄漏。
  2. 桌面端无论浏览器通知权限是否授权，`Notification` 构造次数严格为 **`0`**，且准确触发 `notifyIncoming({ roomToken, unreadCount })`；窗口聚焦或未读归零准确调用 `clearIncomingAlert()`。
  3. 桌面端设置页展示「图标闪动」及说明文案，点击不触发浏览器权限申请弹窗；普通浏览器端原生系统通知弹窗与「已开启 / 系统弹窗消息通知已开启」文案 100% 零回归。
  4. 所有既有能力全绿且全程 **`0` Console Error / `0` Page Error / `0` 外部请求**。

#### TC-WEB-18：Web 端全宽铺满、去最外层滚动条、消息区 `92%` 加宽与 Markdown 宽表格不断字（#182 / PR #183）
- **前置条件**：检出 `origin/main@cee8575`（`web/src/styles/legacy.css`、`web/src/styles/markdown.css`、`web/src/components/ChatShellApp.vue`、`web/test/layout-and-table.test.js`），运行 `cd web && npm ci && npm test && npm run build`（18 文件 **101/101** 全绿）产出生产 `web/dist/`；分别在 **`1920×1080`**（2K 宽屏）、**`1280×800`**（常规桌面）与 **`390×844`**（移动端）三套视口真实浏览器访问生产构建及官网首页 `/`。
- **操作步骤**：
  1. 运行 `cd web && npm test` 核验 `test/layout-and-table.test.js`（4 项：`legacy.css` 去 `1280px` 居中限制与 `.chat-app` 满屏、外层 `is-chat-shell` 滚动锁与 `92%` / `88%` 消息宽度、`markdown.css` 宽表格 `width: max-content; max-width: 100%` + `th { white-space: nowrap; }` + `td { overflow-wrap: break-word; word-break: normal; }` 规则、`ChatShellApp.vue` `syncChatShellViewportLock` 挂载与卸载清理）及全量 **18 文件 101 项**单测。
  2. 在 `1920×1080` 与 `1280×800` 登录后进入聊天室，测量 `.chat-app` `getBoundingClientRect()`、检查 `document.documentElement` 与 `document.body` 类名 `is-chat-shell`、计算 `overflowY`、`documentElement.scrollHeight === window.innerHeight` 与 `#msgList` 内部滚动能力。
  3. 渲染包含 8 列服务器巡检表（含长英文路径与主机名字段）的 Markdown 回复消息，检查 `.msg-row` 桌面 `max-width: 92%`（移动端 `390×844` `88%`）、表头 `th` 是否单行不竖排拆字、单元格是否无非单词边界拆断，以及 `table.scrollWidth` 与 `table.clientWidth` 在三视口下的表现。
  4. 点击退出登录验证 `setWindowMode('login')` 与 `is-chat-shell` 类名移除，再跳转官网首页 `/` 检查 `data-page="landing"`、`!is-chat-shell` 与页面正常纵向滚动；同步回归 `v2.5.13` 桌面托盘闪动通知（0 次 `Notification` 构造）、`v2.5.12` 本地缓存、登录窄窗与暗色主题。
- **预期结果**：
  1. Web Vitest **18 文件 `101/101`** 全绿，源码与 `web/dist/` 安全扫描零海外 CDN / 零密钥 / 零内部词泄漏。
  2. `1920×1080`、`1280×800` 与 `390×844` 下 `.chat-app` 四边均严格贴合视口（`left=0, top=0, width=viewportWidth, height=viewportHeight`），聊天态外层 `scrollHeight === innerHeight` 且 `overflowY === 'hidden'`，零双滚动条。
  3. 桌面端 `.msg-row` 计算 `max-width` 为 `92%`（移动端为 `88%`），8 列服务器巡检表在 `1920×1080` 与 `1280×800` 下完整展开（`table.scrollWidth === table.clientWidth`）不断字；在 `390×844` 下严格限宽在气泡内横向滚动，页面整体零水平溢出。
  4. 退出登录与访问官网 `/` 自动卸除 `is-chat-shell`，官网可正常上下滚动；`v2.5.13`/`v2.5.12`/暗色主题全回归通过且全程 **`0` Console Error / `0` Page Error**。

#### TC-WEB-19：桌面端左侧会话列表分隔边拖动调宽、持久化、双击重置与右侧自适应占满（#185 / PR #187）
- **前置条件**：检出 `origin/main@bd07e6f`（`web/src/utils/sidebarWidth.js`、`web/src/components/ChatShellApp.vue`、`web/src/styles/legacy.css`、`web/test/sidebar-width.test.js`），运行 `cd web && npm ci && npm test && npm run build`（19 文件 **105/105** 全绿）产出生产 `web/dist/`；分别在 **`1920×1080`**、**`1280×800`** 与 **`390×844`** 三套视口真实浏览器访问生产构建及官网首页 `/`。
- **操作步骤**：
  1. 运行 `cd web && npm test` 核验 `test/sidebar-width.test.js`（4 项：导出常量与键名、`resolveSidebarMaxWidth` / `clampSidebarWidth` 对宽屏 `[220, 520]`、`800px` 窄屏右栏保留 `420px` 上限 `380px` 及异常输入兜底、`loadSavedSidebarWidth`/`saveSidebarWidth` 持久化与存储异常容错、以及组件与 CSS 变量连线契约）及全量 **19 文件 105 项**单测。
  2. 在 `1920×1080` 与 `1280×800` 登录后进入桌面多房聊天页，核对 `.chat-sidebar` 初始宽 `304px`、`#sidebarResizeHandle` 可见且 `cursor: col-resize` 居中覆盖左栏右边界、`.chat-main` 严格占满 `viewportWidth - 304`。
  3. 模拟真实鼠标按住 `#sidebarResizeHandle` 拖拽至 `420px`、`240px`，并分别拖超下界（`60px`）与上界（`800px`），检验拖拽中 `body.is-resizing-sidebar` / `.is-dragging` 高亮防误选、`localStorage['jianqiao_sidebar_width_v1']` 落盘、`440px` 刷新冷加载还原；再先后测试 `setViewportSize(800×700)` -> 拉回原宽、双击重置 `304px`、键盘 `ArrowRight` / `Home`、以及先存 `415px` 后经 `430×590` 紧凑登录窗展开恢复偏好宽度。
  4. 在 `390×844` 移动竖屏检查 `#sidebarResizeHandle` 隐藏情况，同步回归 8 列宽表格、`v2.5.13` 桌面闪动通知、深色主题、登出与官网 `/` 纵滚。
- **预期结果**：
  1. Web Vitest **19 文件 `105/105`** 全绿，源码与 `web/dist/` 安全扫描零敏感词 / 零外链泄漏。
  2. 桌面端拖拽期间及松手后 `.chat-sidebar` 实时调整并紧贴边界限制 `[220, 520]`，右侧 `.chat-main` 始终严密贴齐右缘（`mainLeft === sidebarWidth`、`mainWidth === viewportWidth - sidebarWidth`、`mainRight === viewportWidth`），零左右留白、零水平溢出、零外层滚动条。
  3. `localStorage['jianqiao_sidebar_width_v1']` 刷新准确复原；缩窄至 `800×700` 时左栏自动收敛至 `380px` 保护右栏 `>=420px`，恢复窗口宽度及经 `430×590` 紧凑登录展开后均无损恢复用户偏好宽度；双击与 `Home` 立即回正 `304px`。
  4. `390×844` 移动端严格隐藏分隔条且三视图/宽表格气泡内横滚正常，官网 `/` 可正常上下滚动，全过程 **`0` Console Error / `0` Page Error**。

#### TC-WEB-20：Web/桌面端设置页真实版本号/检查更新与顶部自动更新进度/重启横幅联动（#190 / PR #191）
- **前置条件**：检出 `origin/main@830f58e`（`web/src/utils/desktopUpdate.js`、`ChatShellApp.vue`、`SettingsView.vue`、`legacy.css`、`web/test/desktop-update.test.js`），运行 `cd web && npm ci && npm test && npm run build`（20 文件 **109/109** 全绿）产出生产 `web/dist/`；分别在 **`1920×1080`**、**`1280×800`** 与 **`390×844`** 真实浏览器按「注入 `window.jianqiaoDesktop`（`getVersion() === '2.5.14'`）」与「普通浏览器（无 `window.jianqiaoDesktop`）」双模式实测。
- **操作步骤**：
  1. 运行 `cd web && npm test` 核验 `test/desktop-update.test.js`（4 项：`getDesktopVersionLabel`、`formatUpdateCheckFeedback` 全状态文案、`shouldShowUpdateBanner` 进度/就绪/手动异常与稍后收起逻辑、及 `ChatShellApp.vue`/`SettingsView.vue` 连线契约）及全量 **20 文件 109 项**单测。
  2. 在桌面端模拟上下文中进入设置页，校验 `#settingsVersionText` 展示 `桌面版 v2.5.14`；点击 `#settingsUpdateRow`「检查更新」，核验调用 `window.jianqiaoDesktop.checkForUpdates()` 且 Toast 绝不误报「当前已是最新 Web 端版本」。
  3. 通过 `onUpdateStatus` 推送 `downloading (version: '2.5.15', percent: 42)`，核验顶部 `#desktopUpdateBanner.is-downloading` 展示 `正在后台下载舰桥新版本 v2.5.15（42%）…`、进度条 `style="width: 42%;"`、设置页徽章同步为 `下载中 42%`，且外层页面 `scrollHeight === innerHeight` 无外层滚动条。
  4. 推送 `downloaded (version: '2.5.15', percent: 100)`，核验横幅切换「舰桥新版本 v2.5.15 已下载就绪」、设置页徽章为 `有新版本 v2.5.15`，点击 `#desktopInstallUpdateBtn` 触发 `installDownloadedUpdate()`，点击 `#desktopDismissUpdateBtn`「稍后」收起横幅。
  5. 在普通浏览器上下文（无 `window.jianqiaoDesktop`）验证 `#settingsVersionText` 显示「Web 端」、无 `#desktopUpdateBanner`、点击「检查更新」弹出「当前已是最新 Web 端版本」；同步全量回归全宽布局、分隔边调宽、8 列宽表格、桌面零 Toast 闪动、IndexedDB 本地缓存、登录窄窗 `430×590`、暗色主题与官网 `/`。
- **预期结果**：
  1. Web Vitest **20 文件 `109/109`** 全绿，源码与 `web/dist/` 安全扫描零敏感词 / 零外链泄漏。
  2. 桌面端设置页准确显示真实桌面版本号及实时更新进度/就绪徽章，点击「检查更新」直调桌面端检查逻辑且绝不误报 Web 版本。
  3. 顶部浮层横幅不改变页面布局或引发外层滚动条，支持实时下载进度展示、一键「立即重启更新」与「稍后」收起；普通浏览器端原生体验 100% 零回归；所有回归场景通过且全程 **`0` Console Error / `0` Page Error / `0` 外部请求**。

#### TC-WEB-21：Web/桌面端大文件上传超限（200MB 动态上限）前置校验与 HTTP 413 明确中文提示（#194 / PR #195）
- **前置条件**：检出 `origin/main@ead271b`（`web/src/utils/upload.js`、`web/src/api/client.js`、`web/src/components/ChatShellApp.vue`、`web/src/styles/legacy.css`、`web/test/upload.test.js`），运行 `cd web && npm ci && npm test && npm run build`（21 文件 **113/113** 全绿）产出生产 `web/dist/`；分别在 **`1280×800`** 与 **`390×844`** 真实浏览器托管生产 `web/dist/` 并按 Mock `GET /health` 返回 `max_upload_mb = 200` 与 `max_upload_mb = 100` 双配置实测。
- **操作步骤**：
  1. 运行 `cd web && npm test` 核验 `test/upload.test.js`（4 项：`DEFAULT_MAX_UPLOAD_MB = 200` 放行 `106 MB` 与精确 `200 MB` 拦截 `200 MB + 1 B` / `256 MB` 及自定义 `maxBytes`、`uploadAttachmentMessage` 映射 Nginx 非 JSON `HTTP 413` HTML 并保留 `401`/`500`/`502` 语义、`fetchUploadLimitMb` 读取 `/health` 并安全回退 `200`、`ChatShellApp.vue`/`legacy.css` 连线与自动换行契约）及全量 **21 文件 113 项**单测。
  2. 在 `GET /health` 返回 `{"ok": true, "max_upload_mb": 200}` 下选择上传 `106 MB` 文件，核验前端放行发起 `POST /api/rooms/:token/messages` 且成功上屏无报错；选择上传 `256 MB` 文件，核验 **零上传网络请求** 立即弹出「`单文件最大支持 200 MB，当前文件（256.0 MB）超出限制，请压缩或拆分后重试`」，并在 `390×844` 窄屏核验 Toast 多行自动换行不撑破视口；拖拽混合批次 `[256MB, 1KB 正常]` 核验超限跳过且合法文件正常发出、不锁死 `sending`。
  3. 切换服务端对 `POST /api/rooms/:token/messages` 返回 `HTTP 413` + Nginx HTML 响应体（`<html>413 Request Entity Too Large</html>`），上传 `106 MB` 文件核验 Toast 准确显示含上限与当前体积的明确超限提示（绝不出现模糊的「上传附件失败」）且发送态自动解锁。
  4. 刷新新上下文并让 `GET /health` 返回 `{"ok": true, "max_upload_mb": 100}`，尝试上传 `106 MB` 文件核验动态生效拦截并提示 `100 MB` 上限；同步回归桌面更新横幅、全宽布局、分隔边调宽、8 列宽表格、Twemoji、ChoiceCard、`Ctrl+V`、IndexedDB 缓存、深色主题与官网 `/`。
- **预期结果**：
  1. Web Vitest **21 文件 `113/113`** 全绿，源码与 `web/dist/` 安全扫描零海外 CDN / 零密钥 / 零敏感词泄漏。
  2. `/health` `max_upload_mb` 动态上限同步生效（异常回退 `200 MB`），`<= 上限`（含 `106 MB`）正常放行，超限文件零流量秒级拦截提示，混合批量上传不误中断后续合法文件。
  3. Nginx `HTTP 413` 非 JSON HTML 精准兜底输出清晰中文超限引导；长 Toast 展示 `4500ms` 且在 `390×844` 窄屏正常换行无横向溢出；所有回归场景通过且全程 **`0` Console Error / `0` Page Error / `0` 外部请求**。

#### TC-WEB-22：Web 端非强制客户端安装温柔引导条与 7 天免打扰（#198 / PR #199）
- **前置条件**：检出 `origin/main@96b9476`（`web/src/utils/installGuide.js`、`ChatShellApp.vue`、`ChatWorkspace.vue`、`RoomSidebar.vue`、`legacy.css`、`web/test/install-guide.test.js`），运行 `cd web && npm ci && npm test && npm run build`（22 文件 **117/117** 全绿）产出生产 `web/dist/`；在真浏览器分别仿真 Windows Chrome（`1280×800` / `1920×1080`）、Android Chrome（`390×844`）、Electron 桌面端（`window.jianqiaoDesktop` 及 `Electron` UA）、Standalone PWA（`matchMedia('(display-mode: standalone)')`）、iOS Safari、macOS Safari 与 Linux Chrome。
- **操作步骤**：
  1. 运行 `cd web && npm test` 核验 `test/install-guide.test.js`（4 项：Windows/Edge 识别 `desktop`、Android 识别 `android`、Electron/Standalone PWA/iOS/macOS/Linux/空 UA 严格返回 `null`、分端 7 天冷却存储及异常存储容错、组件插槽与暗色/移动端样式契约）及全量 **22 文件 117 项**单测。
  2. 以 Windows Chrome UA 登录进入聊天工作区（`1280×800` 与 `1920×1080`）：核验 `#clientInstallGuideBanner` 展示「桌面版」与 `/download/desktop`（`target="_blank" rel="noopener noreferrer"`）、`scrollHeight === innerHeight` 无外层滚动条、聊天发送/200MB 校验/分栏调宽/深浅色切换零干扰；点击「暂不需要」核验隐藏与 `localStorage['jianqiao_install_guide_dismissed_until_v1']` 写入 7 天后时间戳，刷新仍隐藏，拨回过期时间后刷新恢复。
  3. 以 Android Chrome UA（`390×844`）登录进入列表与聊天页：核验 `#clientInstallGuideMobileBanner` 与 `#clientInstallGuideBanner` 均展示「安卓版」与 `/download/android`、紧凑换行零横向溢出且不遮挡输入发送栏；深浅色切换正常；点击「暂不需要」后刷新列表与聊天均保持隐藏，过期后恢复展示。
  4. 分别在 Electron 桌面壳（注入 `window.jianqiaoDesktop` 或 `Electron` UA）、Standalone PWA（Win/Android）、iOS Safari、macOS Safari、Linux Chrome 及未登录 `/app` 核验引导条节点数量严格为 `0`；同步回归官网首页 `/`。
- **预期结果**：
  1. Web Vitest **22 文件 `117/117`** 全绿，源码与 `web/dist/` 安全扫描零密钥 / 零海外 CDN / 零敏感词泄漏。
  2. Windows 普通浏览器与 Android 普通浏览器精准按端引导对应安装包，严格非强制且 7 天免打扰与过期恢复逻辑准确；Electron、PWA、iOS、macOS、Linux 与未登录态 **100% 严格不显示**。
  3. 浅色/深色主题与窄宽视口下均零横向溢出、零最外层滚动条；核心回归通过且全程 **`0` Console Error / `0` Page Error / `0` 外部请求**。

#### TC-WEB-23：Web/桌面端管理员专属消息级「已读 / 未读」回执与实时名单明细弹窗（#201 / PR #203）
- **前置条件**：检出 `origin/main@4f687e7`（`web/src/utils/readReceipts.js`、`web/src/components/ReadReceiptModal.vue`、`members.js`、`sse.js`、`ChatShellApp.vue`、`ChatWorkspace.vue`、`legacy.css`、`web/test/read-receipts.test.js`），运行 `cd web && npm ci && npm test && npm run build`（23 文件 **122/122** 全绿）产出生产 `web/dist/`；分别在 **`1920×1080`**、**`1280×800`** 与 **`390×844`**（管理员态）及 **`1280×800`**、**`390×844`**（普通客户态）真浏览器托管生产 `web/dist/` 实测。
- **操作步骤**：
  1. 运行 `cd web && npm test` 核验 `test/read-receipts.test.js`（5 项：`normalizeRoomMembersPayload` 解析 `last_read_msg_id`/`read_at`、管理员权限与消息过滤规则、`computeMessageReadSummary` 单/多客户文案、SSE `read_receipt` 单调递增与 `mergeRoomMembersReadCursors` 防回退、时间格式化与组件连线契约）及全量 **23 文件 122 项**单测。
  2. 以管理员态（`isAdmin=true`）分别在单客户房（`未读`/`已读`）、多客户房（`全部已读`/`1/2人已读`/`未读`）及纯内部无客户房检查 `.msg-read-badge` 渲染（客户自发消息、系统通知与无客户房严格隐藏）；点击角标打开 `#readReceiptModal` 核验「已读 (N) / 未读 (M)」分组名单与友好阅读时间。
  3. 保持 `#readReceiptModal` 开启并经 SSE 推送 `event: read_receipt`，核验消息列表角标与**已打开的弹窗**同时无需刷新实时跳变；随后模拟旧版 `/api/rooms/:token/members` 快照返回验证游标不回退；测试浅/深色主题与 `390×844` 窄屏零溢出。
  4. 以普通客户态（`isAdmin=false`）进入房间并推送 `read_receipt` SSE，核验页面严格 **0** 个 `.msg-read-badge` 与 **0** 个 `#readReceiptModal`；同步回归客户端引导条（#198）、分栏调宽（#185）、200MB 上传预检（#194）、本地缓存（#174）与官网 `/`。
- **预期结果**：
  1. Web Vitest **23 文件 `122/122`** 全绿，源码与 `web/dist/` 安全扫描零密钥 / 零海外 CDN / 零敏感词泄漏。
  2. 管理员态单/多客户房精准展示角标与详情弹窗，SSE `read_receipt` 实时驱动列表与弹窗同步刷新且旧 `/members` 快照绝不回退游标；普通客户态 **100% 严格权限隔离零泄露**。
  3. 浅/深色主题与三套视口均零截断、零横向/外层滚动条；全回归通过且全程 **`0` Console Error / `0` Page Error / `0` 外部请求**。

#### TC-WEB-24：Web/桌面端文件与图片上传即时乐观气泡、XHR 实时进度条、取消与失败一键重试（#206 / PR #207）
- **前置条件**：检出 `origin/main@6b6b634`（`web/src/utils/upload.js`、`web/src/api/client.js`、`web/src/utils/readReceipts.js`、`web/src/components/ChatShellApp.vue`、`web/src/components/ChatWorkspace.vue`、`web/src/styles/legacy.css`、`web/test/upload.test.js`），运行 `cd web && npm ci && npm test && npm run build`（23 文件 **124/124** 全绿）产出生产 `web/dist/`；在 **`1280×800`** 与 **`390×844`**（浅/深色双主题及管理员/客户视角）真浏览器托管生产 `web/dist/` 实测。
- **操作步骤**：
  1. 运行 `cd web && npm test` 与 `cd desktop && npm test` 核验 `test/upload.test.js`（6 项：`200 MB` 上限校验、`formatFileBytes`、`computeUploadProgress`、`formatUploadStatusText`、`uploadAttachmentMessage` 基于 `XMLHttpRequest` 流式进度/`processing` 阶段/`AbortSignal` 取消/HTTP 413/401/500/502 处理、`mergeMessagesWithPendingUploads` 去重与管理员已读角标排除）全绿。
  2. 通过选文件（PDF、PNG）、拖拽多文件并行及剪贴板 `paste` 发起上传，检查发起瞬间即时出现 `[data-upload-status="uploading"]` 乐观气泡（图片为本地 `blob:` 预览、`naturalWidth > 0`，文件卡片含扩展名徽标与友好大小）；发送普通文字消息检查是否零阻塞。
  3. 验证进度条（`role="progressbar"`）与文案实时推进（`上传中 42% · 21.0 MB / 50.0 MB` → `76%` → `上传中 99% · 服务端处理中…`）；分别测试 SSE `new_message` 先于 HTTP 200 到达与 HTTP 200 先于 SSE 到达两类竞态。
  4. 点击上传中气泡「取消」验证请求中止、气泡立即移除且无误报 Toast；模拟 HTTP 500 与 Nginx HTML 413 失败验证气泡保留在聊天流原位并展示红字原因，分别点击「重试」恢复成功与点击「移除」清理。
  5. 房间 A 上传中（及后台多文件并传中）切至房间 B 验证不串房、切回房间 A 进度保留或已落库刷新呈现；检查管理员视角下乐观气泡 `.msg-read-badge` 数量与 IndexedDB（`jianqiao_chat_cache_*`）中 `localUpload` / `id <= 0` 泄漏数量，并回归 `205 MB` 超限拦截、`#readReceiptModal` 与 `/` 官网布局。
- **预期结果**：
  1. Web Vitest **23 文件 `124/124`** 全绿、Desktop **`38/38`** 全绿，源码与 `web/dist/` 安全扫描零密钥 / 零海外 CDN / 零敏感词泄漏。
  2. 选文件/拖拽/粘贴秒出乐观气泡、进度条与阶段文案准确、不阻塞并发发文字；SSE 双向竞态均仅渲染 **1** 条正式消息、零重复；取消无误报、失败留原位且重试/移除可靠；切房保活绝不串房；管理员视角乐观气泡 `.msg-read-badge === 0` 且 IndexedDB 泄漏数为 **`0`**。
  3. 浅/深色双主题、`1280×800` 与 `390×844` 双视口均零文字截断与零横向/外层滚动条溢出，核心历史功能零回归且全程 **`0` Console Error / `0` Page Error / `0` 外部请求**。

#### TC-WEB-25：Web/桌面端界面新版本自动感知与空闲无感热刷新（#210 / PR #211）
- **前置条件**：检出 `origin/main@7d34952`（`web/src/utils/webUpdate.js`、`web/src/components/ChatShellApp.vue`、`web/src/components/ChatWorkspace.vue`、`web/src/styles/legacy.css`、`web/test/web-update.test.js`），运行 `cd web && npm ci && npm test && npm run build`（24 文件 **131/131** 全绿）产出生产 `web/dist/`；在 **`1280×800`** 与 **`390×844`**（浅/深色双主题）真浏览器托管生产 `web/dist/` 实测。
- **操作步骤**：
  1. 运行 `cd web && npm test` 与 `cd desktop && npm test` 核验 `test/web-update.test.js`（7 项：生产入口 JS/CSS 解析、Dev `/src/main.js` 与 `502 Bad Gateway` 零误判、同/异版本签名比对、空闲安全三判据、`60s` 防死循环护栏、`15s` 一次性原房恢复、`/app?_v=...` `no-store` 请求及组件与 CSS 连线）及全量 **24 文件 131 项**单测全绿。
  2. 在 `1280×800` 与 `390×844` 下先让 `/app?_v=...` 返回同哈希 `index.html` 与 HTTP `502` HTML，触发窗口 `focus` 检测，检查是否不触发刷新且无 `#webUpdateBanner`。
  3. 在输入框保留未发送草稿，随后分别叠加在途上传附件（`[data-upload-status="uploading"]`）与开启弹窗（`#readReceiptModal`），mock `/app?_v=...` 返回新哈希 JS/CSS 并触发检测，核验绝不自动刷新、草稿/进度/弹窗零丢失，顶部显示 `#webUpdateBanner`（移动列表态为 `#webUpdateMobileBanner`）且与引导条叠加零外层溢出，点击「稍后」可收起、点击「立即刷新」触发重载并恢复原房。
  4. 切入房间 B（`room_b`）处于完全空闲态后 mock 新哈希并触发检测，核验自动静默重载、15 秒内经 `jianqiao_restore_room_v1` 自动秒回房间 B 并消费清理 key，同时写入 60 秒 `jianqiao_web_reload_guard_v1` 防死循环护栏；60 秒内再次检测同一目标版本验证绝不二次自动重载；同步回归 `/` 官网与上传/已读核心功能。
- **预期结果**：
  1. Web Vitest **24 文件 `131/131`** 全绿、Desktop **`38/38`** 全绿，源码与 `web/dist/` 安全扫描零密钥 / 零海外 CDN / 零敏感词泄漏。
  2. 同哈希与 502 错误页零误触发；有草稿/上传/弹窗三类忙碌态严格阻断自动刷新并友好展示 `#webUpdateBanner`；空闲态无感自动热刷新且重载后 15 秒内精准秒回原房间、`60s` 护栏彻底杜绝死循环。
  3. 浅/深色双主题、`1280×800` 与 `390×844` 双视口均零截断与零横向/外层滚动条溢出，全回归通过且全程 **`0` Console Error / `0` Page Error / `0` 外部请求**。

#### TC-WEB-26：Web/桌面端大文件 OSS 预签名直传（Direct-to-OSS Presigned PUT）与自动降级（#213 / PR #214）
- **前置条件**：检出 `origin/main@d7821fb`（`web/src/api/client.js`、`web/src/utils/upload.js`、`web/src/components/ChatShellApp.vue`、`web/test/upload.test.js`），运行 `cd web && npm ci && npm test && npm run build`（24 文件 **134/134** 全绿）产出生产 `web/dist/`；在 **`1280×800`** 与 **`390×844`**（浅/深色双主题）真浏览器托管生产 `web/dist/` 并拦截 `https://` 预签名域名实测。
- **操作步骤**：
  1. 运行 `cd web && npm test` 与 `cd desktop && npm test` 核验 `test/upload.test.js`（9 项：`normalizeUploadContentType` 空 MIME 归一、`isSafePresignedUploadUrl` 严格 `https:` 校验证书协议、`fetchUploadCapabilities` 解析 `max_upload_mb` & `direct_upload`、三步 `presign → XHR PUT (withCredentials=false + 逐字 headers + progress) → /messages (upload_id)`、`501/404` 自动降级、`401/413` 严格不降级、全 3 阶段 `AbortSignal` 取消）及全量 **24 文件 134 项**单测全绿。
  2. 设置 `GET /health` 返回 `"direct_upload": true`，在 `1280×800`（浅色）与 `390×844`（深色）分别上传 PDF、无后缀/空 MIME `.rar` 文件及 PNG 图片：检查依次发出 `POST /api/rooms/:token/uploads/presign`（验证 `.rar` 为 `content_type: "application/octet-stream"`）→ `CORS OPTIONS` 与 `XHR PUT https://...`（验证 `xhr.withCredentials === false`、无 Cookie 泄漏、逐字携带 `Content-Type` 与 `x-oss-object-acl`、实时进度条推进 `42%` / `76%` 且支持切房保活）→ `POST /api/rooms/:token/messages`（带 `upload_id` 进入 `服务端处理中…`，SSE 先到竞态下正式消息严格仅 1 条、不阻塞发文字）。
  3. 依次模拟：`presign` 返回 `501`（验证无感降级 `multipart/form-data` 成功）、`/health` 返回 `direct_upload: false`（验证跳过 `presign` 直走 `multipart`）、`presign` 返回 `413`（验证严格不降级、保留失败气泡显错并支持移除）、OSS `PUT` 返回 `403`（验证报错后点「重试」重新请求新 `presign` URL 并成功落库）、慢速 `presign` 阶段点击「取消」（验证中止请求、清除气泡、零 Toast 且不触发 `PUT`/`commit`）。
  4. 同步回归 `#210` 空闲无感热刷新、`#201` 已读回执、`#198` 安装引导条与官网 `/`。
- **预期结果**：
  1. Web Vitest **24 文件 `134/134`** 全绿、Desktop **`38/38`** 全绿，源码与 `web/dist/` 安全扫描零密钥 / 零海外 CDN / 零敏感词泄漏。
  2. `direct_upload: true` 下 100% 走通安全 `https:` 三步 OSS 预签名直传（绝不带站点 Cookie、`headers` 逐字对齐、空 MIME 自动兜底、`401/413` 不降级）；降级开关与 `501/404` 100% 平滑兜底 `multipart`；取消/重试/切房/SSE 去重全部可靠。
  3. 浅/深色双主题、`1280×800` 与 `390×844` 双视口均零截断与零横向/外层滚动条溢出，全回归通过且全程 **`0` Console Error / `0` Page Error / `0` 非预期外部请求**。

#### TC-WEB-27：Web/桌面端断网冷启动离线浏览与同源 Service Worker 联网自动重连（#218 / PR #219）
- **前置条件**：检出 `origin/main@150b3cd`（`web/public/sw.js`、`web/src/utils/offline.js`、`web/src/api/client.js`、`web/src/main.js`、`web/src/components/ChatShellApp.vue`、`web/src/components/ChatWorkspace.vue`、`web/src/styles/legacy.css`、`web/test/offline.test.js`），运行 `cd web && npm ci && npm test && npm run build`（25 文件 **139/139** 全绿，产出含 `sw.js` 共 9 个生产文件）；在 **`1280×800`**（管理员态浅色）与 **`390×844`**（普通用户态深色）真浏览器托管生产 `web/dist/`（`/sw.js` 响应 `Cache-Control: no-cache`、`Service-Worker-Allowed: /`）实测。
- **操作步骤**：
  1. 逐行审计 `web/public/sw.js` 与 `web/src/utils/offline.js`，核对 `push`（含 iOS Safari 16.4+ 规范、`icon/badge: '/icon-192.png'`、`tag/renotify`）与 `notificationclick`（`OPEN_ROOM` postMessage、`client.navigate`、`clients.openWindow`）100% 保留；核对非 GET、跨域/OSS `PUT`、`/api/*`、`/health`、`/download/*`、`/sw.js`、`?_v=` 及 `no-store` 旁路规则；核对 `jianqiao_offline_auth_v1` 脱敏字段及 `test/offline.test.js` 5 项全绿。
  2. 有网登录 `/app` 后分别浏览房间 A 与房间 B 使 IndexedDB 落盘，确认 `/sw.js` 激活接管页面且 `jianqiao-app-shell-v1` 已缓存 `/app` 与 `/assets/index-*.js|.css`。
  3. 将浏览器 Context 切换为彻底离线（`offline: true`）并执行冷启动 `page.reload()`：检查是否直接进入聊天页展示缓存房间与历史消息（零白屏、零跳登录页）、顶部渲染 `#offlineBanner`（窄屏列表态 `#offlineMobileBanner`）及零溢出、切换至房间 B 零报错、禁用发送/上传并提示友好离线文案、点击「立即重连」在未联网时保持离线提示。
  4. 服务端向房间 A 追加断网期间新消息后恢复 `offline: false`，检查是否自动消除 `#offlineBanner`、重连 SSE 并 `after_id` 增量同步补齐新消息，同时回归发消息、OSS 直传（#213）与 `/app?_v=` 热更探针（#210）确认 SW 旁路正确。
  5. 分别测试联网重验返回 `401` 与 Settings 页面主动退出登录：检查是否立即清除 `jianqiao_offline_auth_v1` 并回退登录页，随后再次 `offline: true` 冷启动确认无法免密进入聊天页。
- **预期结果**：
  1. Web Vitest **25 文件 `139/139`** 全绿、Desktop **`38/38`** 全绿，源码与 `web/dist/`（含 `sw.js`）安全扫描零密钥 / 零海外 CDN / 零敏感词泄漏。
  2. `offline: true` 下冷启动直达聊天历史并支持切房浏览与防误操作提示；恢复网络自动无缝重连并补齐断网消息；`401` 与退登 100% 清空离线快照杜绝越权浏览。
  3. 浅/深色双主题、`1280×800` 与 `390×844` 双视口均零截断与零横向/外层滚动条溢出，既往功能全回归通过且全程无未预期控制台/页面/外链错误。

#### TC-WEB-28：Web 端方案 C 管理员视角「项目助手已读」回执与同消息多题选择题卡片防覆盖（#221 / #222 & #224 / #225）
- **前置条件**：检出 `origin/main@05ad43e`（`web/src/utils/readReceipts.js`、`web/src/utils/members.js`、`web/src/utils/choice.js`、`web/src/components/ChatShellApp.vue`、`web/src/components/ChatWorkspace.vue`、`web/src/components/ReadReceiptModal.vue`、`web/test/read-receipts.test.js`、`web/src/utils/__tests__/choice.test.js`），运行 `cd web && npm ci && npm test && npm run build`（25 文件 **148/148** 全绿，产出含 `sw.js` 共 9 个生产文件）；在 **`1280×800`**（浅色）与 **`390×844`**（深色）真浏览器托管生产 `web/dist/` 实测。
- **操作步骤**：
  1. 运行 `cd web && npm test` 与 `cd desktop && npm test`，核验 `test/read-receipts.test.js`（8 项）、`src/utils/__tests__/choice.test.js`（20 项）及全量 **25 文件 `148/148`**、Desktop **`38/38`** 全绿。
  2. 以管理员身份登录 `/app`，先进入无客户纯内部房：确认员工已落库消息显示 `助手已读` / `助手未读`、AI 自身消息无角标；点击 `助手未读` 打开 `#readReceiptModal` 验证展示「项目助手阅读状态」与「暂未阅读」，随后推送 `event: read_receipt`（`role: "ai"`, `member_id: "ai:assistant"`），核验弹窗实时去除「暂未阅读」且气泡角标无刷新跳变为 `助手已读`。
  3. 切换至含外部客户房间：核验客户消息显示 `助手未读`（随 `role: "ai"` SSE 跳变 `助手已读`）、员工消息主标签展示客户进度（`1/2人已读`）且点击弹窗同时展示客户已读/未读分组及「项目助手」阅读状态、AI 消息展示客户进度并随 `role: "customer"` SSE 实时跳变。
  4. 切换普通客户态（`isAdmin=false`）在双房间接收 `role: "ai"` SSE：核验 DOM 中严格 **0 个 `.msg-read-badge`** 且无 `#readReceiptModal` 入口。
  5. 同消息多张选择题卡片（含 3 题单/多选 `jianqiao-choice`）：依次选中第 1 题、第 2 题、第 3 题并取消部分多选项，确认互不覆盖、`.choice-draft-banner` 展示「已选 3 题」；点击一次发送确认合并为单条引用 POST；刷新页面核验 3 张卡精准回显；单独点击第 2 题「重选」不影响第 1/3 题状态，并验证旧版单张 `choice` 卡片 100% 兼容。
  6. 同步回归 `/` 官网、同源 `sw.js` 注册激活、`#218` 断网冷启动离线浏览与联网自动补齐、`#213` OSS 预签名三步直传、`#206` 上传气泡与 `#210` `#webUpdateBanner` 热更拦截。
- **预期结果**：
  1. Web Vitest **25 文件 `148/148`** 全绿、Desktop **`38/38`** 全绿，源码与 `web/dist/`（含 `sw.js`）安全扫描零密钥 / 零海外 CDN / 零敏感词泄漏。
  2. 方案 C 各消息角色组合渲染与 SSE 单调跳变 100% 符合规范，普通客户态严格零泄漏；多题选择题卡片勾选/合并提交/刷新回显/局部重选及单卡兼容全数准确。
  3. 浅/深色双主题、`1280×800` 与 `390×844` 双视口均零截断与零横向/外层滚动条溢出，既往核心回归全通过且全程无未预期控制台/页面/外链错误。

#### TC-WEB-29：Web/桌面端系统消息彻底静默与正常消息零回归（#228 / PR #229）
- **前置条件**：检出 `origin/main@d9b060c`（`web/src/utils/rooms.js`、`web/src/utils/scroll.js`、`web/src/components/ChatShellApp.vue`、`web/src/components/ChatWorkspace.vue`、`web/test/rooms.test.js`），运行 `cd web && npm ci && npm test && npm run build`（25 文件 **149/149** 全绿，产出含 `sw.js` 共 9 个生产文件）；分别在 **`1280×800`（浅色桌面桥接 `window.jianqiaoDesktop` 仿真）** 与 **`390×844`（深色浏览器 `Notification` 权限已开启仿真）** 托管生产 `web/dist/` 实测。
- **操作步骤**：
  1. 运行 `cd web && npm test` 与 `cd desktop && npm test`，核验 `test/rooms.test.js`（9 项含 Issue #228 系统消息静默专项）及全量 **25 文件 `149/149`**、Desktop **`38/38`** 全绿。
  2. 停留在房间 A 时，向非当前房 B（初始未读 `0`）推送 SSE 系统消息（`msg_type="system"`）并向房间 C（初始未读 `2`、已有一条客户消息预览）推送 SSE 系统消息（`sender_role="system"`）：核验房间 B 侧边栏保持 **0** 红点、房间 C 未读红点仍严格保持 **`2`** 且保留原客户未读预览不被覆盖、桌面 `jianqiaoDesktop.notifyIncoming` 调用 **`0`** 次、总未读与标签页标题零增量；切换进入房间 B 确认居中灰字系统通知卡片 `.system-notice-row` 正常可见且无任何已读角标。
  3. 在房间 A 向上滚动历史消息离开底部使 `#scrollBottomBtn` 显示「回到底部」，随后向房间 A 推送系统消息：确认气泡插入列表同时 `#scrollBottomBtn` 绝不附加 `.has-unread` 或出现「新消息」提示。
  4. 向非当前房 B 与当前已上翻的房间 A 推送普通客户消息，确认房间 B 立即递增至 `1` 并触发桌面 `notifyIncoming` / 浏览器 `Notification` 与移动底栏 `#tabMessagesBadge` 递增，上翻态房间 A 正常展示 `#scrollBottomBtn.has-unread` 提示；同步回归方案 C 助手已读、多题选择题卡片、同源 `sw.js` 断网离线浏览、OSS 预签名直传与界面自动热刷新。
- **预期结果**：
  1. Web Vitest **25 文件 `149/149`** 全绿、Desktop **`38/38`** 全绿，源码与 `web/dist/` 安全扫描零密钥 / 零海外 CDN / 零敏感词泄漏。
  2. 系统消息在桌面桥接与标准浏览器下 100% 实现零红点、零闪动、零弹窗、零标题未读、不覆盖真实未读预览、上翻不误弹新消息按钮；普通消息告警与既往全功能零回归。
  3. 浅/深色双主题、`1280×800` 与 `390×844` 双视口零横向/外层滚动条溢出且全程 **`0` Console Error / `0` Page Error / `0` 外部请求**。

#### TC-WEB-30：Web/桌面端管理员「隐身模式（`admin_only`）」与「单条消息删除 + `message_deleted` 实时抹除缓存」（#232 / PR #233）
- **前置条件**：检出 `origin/main@2838c1b`（`web/src/api/client.js`、`web/src/api/sse.js`、`web/src/utils/localCache.js`、`web/src/utils/readReceipts.js`、`web/src/components/ChatShellApp.vue`、`web/src/components/ChatWorkspace.vue`、`web/src/styles/legacy.css`、`web/test/stealth-and-delete.test.js`），运行 `cd web && npm ci && npm test && npm run build`（26 文件 **156/156** 全绿，产出含 `sw.js` 共 9 个生产文件）；在 **`1280×800`**（浅色）与 **`390×844`**（深色）及普通客户态实测。
- **操作步骤**：
  1. 运行 `cd web && npm test` 与 `cd desktop && npm test`，核验 `test/stealth-and-delete.test.js`（7 项）及全量 **26 文件 `156/156`**、Desktop **`38/38`** 全绿。
  2. 管理员登录 `/app`：确认输入区 `#stealthModeBtn` 默认 `aria-pressed="false"`；开启后按钮转为 `🔒 隐身中` 并展示暖色 `#stealthModeBanner`，在开启态发送文字、OSS 预签名直传文件（`direct_upload: true`）与降级 `multipart` 上传文件（`direct_upload: false`），核验所有请求精确携带 `visibility: "admin_only"`，气泡渲染虚线 `.bubble-stealth` 与 `🔒 仅内部可见`。
  3. 验证隐身已读排除与切房复位：在含外部客户房间确认管理员隐身消息仅显示 `助手未读`（随 `role: "ai"` SSE 跳变 `助手已读`）、AI 隐身回复不显示客户已读角标；切换至另一房间确认隐身模式自动复位关闭；返回后以非隐身状态点击「引用回复」一条 `admin_only` 消息，核验 `#replyBanner` 提示 `（引用隐身消息，回复将自动仅内部可见）` 且发出携带 `visibility: "admin_only"`。
  4. 删除与 `message_deleted` 实时抹除：管理员引用一条普通消息后推送 `event: message_deleted`，核验消息从 DOM 消失、引用草稿自动清理、IndexedDB `jianqiao_chat_cache_v1` `messages` 表原子抹除；点击另一条消息「删除」触发二次确认弹窗，确认后调用 `DELETE /api/rooms/:token/messages/:id`，DOM 与 IndexedDB 同步清除且刷新不再复现。
  5. 切换普通客户态（`isAdmin=false`）核验：`#stealthModeBtn`、`#stealthModeBanner` 与 `.mini-link.danger` 严格 `0` 渲染，发消息不携带 `admin_only`，接收 SSE `event: message_deleted` 立即从 DOM 与 IndexedDB 清除对应消息；同步回归 `#228`、`#224`、`#221`、`#218`、`#213`、`#206`、`#210` 及官网 `/`。
- **预期结果**：
  1. Web Vitest **26 文件 `156/156`** 全绿、Desktop **`38/38`** 全绿，源码与 `web/dist/` 安全扫描零密钥 / 零海外 CDN / 零敏感词泄漏。
  2. 管理员隐身状态管理、文字/双通道附件透传、客户已读排除、引用自动继承、`DELETE` 二次确认与 `message_deleted` 原子清库全部精确通过，普通客户态严格零入口零泄漏。
  3. 浅/深色双主题、`1280×800` 与 `390×844` 双视口零横向/外层滚动条溢出、全回归通过且全程 **`0` Console Error / `0` Page Error / `0` 非预期外部请求**。

#### TC-WEB-31：Web/桌面端管理员成员列表实时在线多端与最后离线端类型展示（Issue #236 / PR #237）
- **前置条件**：构建最新 Web 生产包 `web/dist/`；准备三种运行环境（标准 PC 浏览器 `web_pc`、手机浏览器 `web_mobile`、桌面端桥接 `desktop`）；模拟或接入支持 `online_client_types` / `last_client_type` 的成员接口及 OSS 预签名直传接口，分别以管理员账号（`is_admin=true`）和普通客户账号（`is_admin=false`）登录。
- **操作步骤**：
  1. 在 PC 浏览器（`1280×800` 浅色）、手机浏览器（`390×844` 深色）和 Electron 桌面端桥接环境分别发起房间列表、历史消息、`multipart` 上传、SSE 全局/房间连接以及 OSS 预签名 `PUT` 请求，拦截并校验请求头与查询参数。
  2. 管理员点击右上角 `#openChatSettingsBtn` 打开 `#roomMembersDrawer`，核查同时多端在线成员（如同时在线 `desktop` + `web_pc`）与离线成员在 `.rmd-member-sub-row` 中渲染 `.rmd-client-pill.is-online` / `.rmd-client-pill.is-offline` 的排序、中文文案（`PC EXE` / `安卓端` / `PC 网页` / `手机网页`）与排版折行情况，并确认项目助手区块 `0` 个端类型胶囊、抽屉无横向溢出或胶囊裁切。
  3. 普通客户登录进入房间并打开 `#roomMembersDrawer`，检查 DOM 中端类型胶囊数量及落地页 `/` 正常无异常报错。
- **预期结果**：
  1. Web Vitest **27 文件 `166/166`** 全绿（含 `test/client-types.test.js` 10 条、`test/members.test.js` 6 条），Desktop Node 测试 **`38/38`** 全绿。
  2. REST 与 `multipart` 精确携带 `X-Jianqiao-Client`（`web_pc` / `web_mobile` / `desktop`）、SSE URL 精确透传 `?client=`，OSS 预签名 `PUT` 请求严格不附带 `X-Jianqiao-Client`（避免 CORS 失败）。
  3. 管理员端准确展示在线多端与最后离线端胶囊且项目助手为 `0` 个；普通客户态 `#roomMembersDrawer` 内严格 `0` 个 `.rmd-client-pill`；`1280×800` 浅色、`390×844` 深色双视口及既有回归场景全部通过且 `0` 非预期 Console/Page Error。

#### TC-WEB-32：Web 端微信风视频封面预览卡、可拖拽缩放独立浮窗与桌面原生窗口降级（#240 / PR #241）
- **前置条件**：构建最新 `web/dist/`（共 9 个文件含 `sw.js`）；准备可正常触发 `<video>` 元数据与 Range 播放的真实测试视频附件（`.webm`/`.mp4`），分别在标准 PC 浏览器（`1280×800` 浅色）、桌面桥接模拟环境、`960×640` 独立窗口路由（`/app?video_window=1...`）及手机浏览器（`390×844` 深色）执行端到端验证。
- **操作步骤**：
  1. 运行 `cd web && npm test`，核验 `video-player.test.js`（7 项）与全量 **28 文件 `173/173`** 通过。
  2. PC 网页端（`1280×800`）：核查聊天区视频消息渲染 `.msg-video-card`（显示文件名与视频时长徽标 `00:02`，且零内联 `<video controls>`）；点击打开 `#videoPlayerWindow.is-floating`（`aria-modal="false"`），确认开启状态仍可直接在聊天输入框打字；拖拽 `.vpw-header` 移动浮窗、拖拽 `.vpw-resize-corner.is-se` 缩放尺寸、点击 `#videoMaximizeBtn` 最大化与还原、点击 `#videoRateBtn` 切换 `1.5x` 倍速、核验 `#videoDownloadBtn` 下载链接（`?download=1`）、测试 `Esc` 关闭以及推送 `event: message_deleted` 时对应浮窗自动关闭。
  3. 桌面桥接与自动降级：注入 `window.jianqiaoDesktop.openVideoPlayer` 返回 `{ ok: true }` 时确认调用原生桥接且不弹 Web 浮窗；切换为返回 `{ ok: false }` 与抛出异常时确认均无缝降级打开 Web `#videoPlayerWindow.is-floating`。
  4. 独立窗口路由（`/app?video_window=1&room=room_1&att=att_vid1&name=product-demo.webm`）：核查页面直接挂载 `.vpw-shell.is-standalone`（`data-page="video-player"`）、零 `#chatApp`/`.sidebar` 且 **0 条 `/api/*/events` SSE 请求**；测试 `#videoPinBtn` 切换 `pinned` 状态与 `2x` 倍速并点击 `#videoCloseBtn` 调 `closeVideoPlayerWindow`；访问 `room=..%2Fevil`、`att=bad/path` 与缺参 URL 核验均拒绝挂载独立播放器。
  5. 手机网页端（`390×844` 深色）：点击视频卡片弹出全屏 `.is-compact` 播放器（无最大化与缩放手柄），双视图零横向或外层溢出并同步回归官网 `/` 及 `#236`/`#232`/`#228`/`#224`/`#221`/`#218`/`#213` 既有核心链路。
- **预期结果**：
  1. Web Vitest **28 文件 `173/173`** 全绿、Desktop **`43/43`** 全绿、Android Gradle **25 套件 `150/150`** 全绿。
  2. PC 浮窗拖拽、缩放、最大化/还原、倍速、下载、`Esc`/删消息关闭、桌面桥接与降级、standalone 零 SSE 与置顶联动、非法参数拒载及手机全屏沉浸播放全部精确通过。
  3. 浅/深色双主题、多视口零横向或外层滚动条溢出、全回归通过且全程 **`0` 非预期 Console Error / `0` Page Error / `0` 外部请求**。

#### TC-WEB-33：独立视频窗口冷启动隔离、防主页面劫持与播放加载超时/容错加固（#248 / PR #249）
- **前置条件**：检出 `origin/main@7640a4d` 并构建 `web/dist/`；模拟已登录管理员态后端（提供 `/api/admin/me`、`/api/admin/rooms`、`/api/admin/events` 以及正常视频、404 视频、悬挂超时视频附件接口）。
- **操作步骤**：
  1. 静态审计 `web/src/main.js`、`web/index.html`、`web/src/App.vue`、`web/src/utils/videoPlayer.js`、`web/src/components/ChatShellApp.vue`、`web/src/components/ChatWorkspace.vue`、`web/src/components/VideoPlayerWindow.vue`：确认 `router.isReady().finally(() => app.mount('#app'))` 与 `resolveAppShellView` 在 `START_LOCATION`（`route.name` 为空）绝不落入 `ChatShellApp`；确认独立视频窗跳过 `registerOfflineServiceWorker()`；确认 `index.html` 内联首屏脚本正确识别 `/app?video_window=1` 并对 `name` 剥离控制字符截断 120 字符；确认 `ChatShellApp` 增 `isUnmounted` 守卫全部异步回调与路由跳转，且 `isIdleForWebAutoReload` 通过 `hasOpenVideoPlayer()` 阻止播放期间触发热更重载。
  2. 运行 `cd web && npm test && npm run build`，核验 `test/video-player.test.js`（9 项）与全量 **28 文件 `175/175`** 全绿及 `vite build` 产物结构完整。
  3. 实机加载 `/app?video_window=1&room=...&att=...&name=...` 验证：
     - 冷启动全程不挂载 `ChatShellApp`、不发 `/api/admin/me` / `/api/admin/rooms` / `/api/admin/events` / `/sw.js`，`data-page="video-player"` 且真实视频可播放/拖动/暂停/倍速切换；
     - 404/损坏视频迅速解除加载遮罩并展示 `classifyVideoMediaError` 精准中文报错与「重试加载 / 本机播放器打开 / 下载原视频」操作区，点击「本机播放器打开」触发 `openOrDownloadAttachment({ mode: 'preview' })`；
     - 悬挂无响应视频在 `VIDEO_LOAD_TIMEOUT_MS`（15s）触发看门狗解除转圈遮罩并展示超时中文提示与三按钮，且 `.vpw-overlay.is-loading` 设置 `pointer-events: none` 不阻断原生视频控件交互；
     - 回归 `/` 官网与 `/app` 主工作台确认路由与会话恢复均正常无回归。
- **预期结果**：
  1. Web Vitest **28 文件 `175/175`** 全绿、`npm run build` 成功产出 `web/dist/`。
  2. 独立视频窗口冷启动严格零 `ChatShellApp` 挂载与零管理/SSE/SW 请求泄漏；正常视频流畅播放，404 与 15s 超时均及时退出加载态并提供完整中文报错与三按钮兜底。
  3. `/` 官网与 `/app` 主聊天工作台正常无回归，线上生产 Web（`https://chat.aibbm.cn`）产物 SHA-256 与构建基线完全一致。
