# 舰桥（jianqiao）Web/桌面端大文件 OSS 预签名直传（Direct-to-OSS Presigned PUT）验收报告

- **关联需求与验收单**：[Issue #213](https://github.com/AI-BBM/jianqiao/issues/213)（[PR #214](https://github.com/AI-BBM/jianqiao/pull/214)，代码 commit `446261157ede398bba0b246af1309ca093944d54`）/ **本单**：[Issue #216](https://github.com/AI-BBM/jianqiao/issues/216)
- **统一验收基线**：`origin/main` commit `d7821fbf2b0c064d781ee500a19c03918e6c4688`
- **发布范围说明**：本次为**纯 Web 端热更新**（**无需新建 Release Tag**；Windows 桌面端维持现网 `v2.5.14`、Android 严格维持现网 `v2.5.12 / versionCode = 32` 不变；服务端 `/health` 已生效 `"direct_upload": true`，本次发布的 `web/dist/` 同步包含 `#210` 自动感知无感热刷新与 `#213` OSS 预签名直传能力）
- **验收执行**：QA（全链路验收与发版清单核对）
- **验收结论**：**通过（PASS，已第一时间回报 PM 并附 `main@d7821fbf2b0c064d781ee500a19c03918e6c4688` 与 `web/dist/` 8 文件精确字节数及 SHA-256 清单放行网页端热更上线）**——在 `origin/main@d7821fbf2b0c064d781ee500a19c03918e6c4688` 隔离 worktree 完成源码静态审计与安全红线复核：`web/src/utils/upload.js` 新增 `normalizeUploadContentType`（空/空白 MIME 严格归一为 `application/octet-stream`）与 `isSafePresignedUploadUrl`（严格限制 `https:` + 有效域名）；`web/src/api/client.js` 扩展 `fetchUploadCapabilities`（解析 `/health` 的 `max_upload_mb` 与 `direct_upload`，保留 `fetchUploadLimitMb` 向后兼容），并在 `uploadAttachmentMessage` 实现三步直传链路：`POST /api/rooms/{token}/uploads/presign` → `XHR PUT` 直传 `upload_url`（`xhr.withCredentials = false`、逐字携带全部 `headers`、`onProgress`/`upload.onload`、长超时与 `AbortSignal`）→ `POST /api/rooms/{token}/messages`（携带 `upload_id`、`as_staff`、`reply_to_id`）；`direct_upload !== true` 或 `presign` 返回 `501/404` 时无缝自动降级至原 `multipart/form-data`，而 `401`/`413` 与非 HTTPS 地址严格不降级；`ChatShellApp.vue` 挂载并在 `online` 时刷新能力配置且失败重试可重新签发新 `presign` URL。Web Vitest **24 文件 `134/134`** 全绿、Desktop **`38/38`** 全绿、GitHub Actions 三端 CI（Run [`48239994202`](https://github.com/AI-BBM/jianqiao/actions/runs/48239994202) 与 [`48239998401`](https://github.com/AI-BBM/jianqiao/actions/runs/48239998401)）全绿；Playwright 基于生产 `web/dist/` 完成 `1280×800` 与 `390×844` 双视口（浅/深色双主题）全场景实测，全程 **`0` Console Error / `0` Page Error / `0` 非预期外部请求**。

---

## 一、源码审计、单测、安全红线与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 源码与契约静态审计 | `web/src/{api/client.js,utils/upload.js,components/ChatShellApp.vue}`、`web/test/upload.test.js` | **通过** | 1) **预签名与 MIME 安全**：`requestPresignedUpload` 透传 `signal`，对空 `file.type` 归一 `"application/octet-stream"`，`isSafePresignedUploadUrl` 严格拦截 `http://`、`javascript:` 与相对路径；<br>2) **直传隔离与逐字校验**：`putFileToPresignedUrl` 强制 `xhr.withCredentials = false` 绝不向 OSS 传输站点 Cookie，按 `entries(headers)` 原样逐字调用 `xhr.setRequestHeader`，发送原始 `File`；<br>3) **降级与隔离红线**：仅 `directUpload !== true` 或 `presign` 返回 `501`/`404` 自动回落 `uploadAttachmentMultipart`；`401`/`413` 与不安全 URL 严格阻断降级；`desktop/package.json`（`"2.5.14"`）与 `android/app/build.gradle.kts`（`2.5.12 / versionCode=32`）未改动 |
| 安全与保密红线扫描 | `web/src/`、`web/dist/` 关键词扫描 | **通过** | 零海外 CDN 外链、零密钥/凭证硬编码、零内部协作总线或大模型名称泄漏 |
| Web 单元测试与生产构建 | `cd web && npm ci && npm test && npm run build` | **通过** | Vitest **24 文件 `134/134`** 全绿（`1.83s`，含扩展 `test/upload.test.js` 9 项）；`vite v6.4.6` 耗时 `1.40s` 输出 `web/dist/` 共 8 个生产文件（详表见第二节） |
| Desktop 单元测试回归 | `cd desktop && npm test` | **通过** | `node --test test/*.test.js` **`38/38`** 全绿（`0` 失败 / `0` 跳过，`277.4497ms`） |
| GitHub Actions 三端 CI | Run [`48239994202`](https://github.com/AI-BBM/jianqiao/actions/runs/48239994202)（`4462611`）& Run [`48239998401`](https://github.com/AI-BBM/jianqiao/actions/runs/48239998401)（`d7821fb`） | **通过** | `Web Frontend`、`Windows Desktop`、`Android Client` 全部 `completed / success` |

---

## 二、`web/dist/` 生产构建全文件清单（纯 Web 热更交付）

- **构建基线**：`origin/main` `d7821fbf2b0c064d781ee500a19c03918e6c4688`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-m_s2hfNe.js` | `451523` | `30b362b2e43c8412e1e5d150b78a86e0ad3147bf84db98d83f94e6e09118dee6` |
| `assets/index-wNnzynp9.css` | `93048` | `1a76c95dabdf070206b1669c219297866c7572e7ed48514c1438b589e70d239f` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `59024a5899c2c4d41a7a043a1450c4d1b3e3003dff2e6d220d76c700881eaa82` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |

---

## 三、Playwright 真实浏览器双视口全场景仿真记录（基于生产 `web/dist/`）

在本地随机端口托管生产 `web/dist/`，配合 `https://mock-oss.jianqiao-test.invalid/**` CORS 预检与 `PUT` 路由拦截，完成 **`1280×800`（浅色）**、**`390×844`（深色）**、**`direct_upload: false` 降级** 与 **Step-2 进度/切房/`#210` 热刷新联动** 4 组全套实测，全程 **`console_errors: 0`**、**`page_errors: 0`**、**`unexpected_external_requests: 0`**：

| 验证场景 | 实测视口与主题 | 实测结果详情 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. 三步 OSS 预签名直传（PDF、无后缀空 MIME `.rar`、图片）、实时进度与切房保活 | `1280×800` 浅色、`390×844` 深色 | 选中文件秒出乐观气泡并顺序完成：`POST /uploads/presign`（`.rar` 空 MIME 精确发送 `content_type: "application/octet-stream"`）→ `OPTIONS` + `XHR PUT https://...`（探针确认 `withCredentials === false`、请求零 Cookie、逐字携带 `Content-Type` 与 `x-oss-object-acl: private`、实时展示 `42%` / `76%` 进度条，且 Step-2 在途切往房间 B 不串房、回房间 A 仍保留推进）→ `POST /messages`（携带 `upload_id` 进入 `服务端处理中…`，并发文字不阻塞，SSE 先到竞态下正式消息严格仅 1 条）；`multipart` 计数为 `0` | **通过** |
| 2. 自动降级（`direct_upload: false` / `501`）与不可降级边界（`413`） | `1280×800` 浅色、`390×844` 深色 | `/health` 返回 `direct_upload: false` 时直接走 `multipart/form-data`（`presign` 调用为 `0`）；`direct_upload: true` 下 `presign` 返回 `501` 无感自动降级至 `multipart/form-data` 并成功发送；`presign` 返回 `413` 时严格阻断降级（`multipart` 零增长），保留失败气泡明确提示 `单文件最大支持 200 MB…` 且「移除」清理干净 | **通过** |
| 3. OSS `PUT 403` 失败重签重试与上传中取消 | `1280×800` 浅色、`390×844` 深色 | OSS `PUT` 返回 `403` 时保留气泡展示 `云端直传签名校验失败或已过期，请点击重试`，点「重试」重新请求新 `presign` URL 并携带新 `upload_id` 提交成功；慢速 `presign` 阶段点「取消」立刻中止请求、移除气泡、零报错 Toast 且未发起 `PUT`/`commit` | **通过** |
| 4. 既有核心能力回归 | `1280×800` 浅/深色、`390×844` 深色 | `#210` 空闲自动热刷新（`loads: 1 → 2`）、`#201` 管理员已读回执弹窗、`#198` 客户端安装引导条及官网 `/` 全部正常工作，双视口双主题 `scrollWidth <= innerWidth` 且 `scrollHeight <= innerHeight` | **通过** |
