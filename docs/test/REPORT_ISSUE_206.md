# 舰桥（jianqiao）Web/桌面端文件与图片上传即时消息气泡、实时进度条、取消与重试验收报告

- **关联需求与验收单**：[Issue #206](https://github.com/AI-BBM/jianqiao/issues/206)（[PR #207](https://github.com/AI-BBM/jianqiao/pull/207)，commit `6b6b634bfd7de44a8f425541fd662c8ea6b54e3d`）/ **本单**：[Issue #208](https://github.com/AI-BBM/jianqiao/issues/208)
- **统一验收基线**：`origin/main` commit `6b6b634bfd7de44a8f425541fd662c8ea6b54e3d`
- **发布范围说明**：本次为**纯 Web 端热更新**（**无需新建 Release Tag**；Windows 桌面端维持现网 `v2.5.14` 刷新即可自动生效，Android 严格维持现网 `v2.5.12 / versionCode = 32` 不变；网页端部署上线后即刻生效）
- **验收执行**：QA（全链路验收与发版清单核对）
- **验收结论**：**通过（PASS，已第一时间回报 PM 并附 `main@6b6b634bfd7de44a8f425541fd662c8ea6b54e3d` 与 `web/dist/` 8 文件精确字节数及 SHA-256 清单放行网页端热更上线）**——在 `origin/main@6b6b634bfd7de44a8f425541fd662c8ea6b54e3d` 隔离 worktree 完成源码静态审计与安全红线复核：`web/src/api/client.js` 将 `uploadAttachmentMessage` 升级为 `XMLHttpRequest`（保持 `withCredentials = true`、原有 FormData 字段、`401/413` 中文报错与 `≥ 180s` 大文件超时，`UPLOAD_TIMEOUT_MS = 600000ms`），新增 `onProgress`、`upload.onload` 转 `processing` 阶段与 `AbortSignal` 取消支持；`web/src/utils/upload.js` 封装 `formatFileBytes`、`computeUploadProgress`、`formatUploadStatusText`、`createOptimisticUploadMessage` 与 `mergeMessagesWithPendingUploads`；`web/src/utils/readReceipts.js` 明确跳过 `message.localUpload` 排除乐观气泡渲染已读角标；`ChatShellApp.vue`、`ChatWorkspace.vue` 与 `legacy.css` 按 `roomToken` 维护纯内存态 `pendingUploadsByRoom`（不写入 IndexedDB、完成/取消/移除/卸载时执行 `URL.revokeObjectURL`、不锁死 `sending`）。Web Vitest **23 文件 `124/124`** 全绿、Desktop **`38/38`** 全绿、GitHub Actions 三端 CI（Run [`48234973278`](https://github.com/AI-BBM/jianqiao/actions/runs/48234973278) & PR #207 Run [`48234692309`](https://github.com/AI-BBM/jianqiao/actions/runs/48234692309)）全绿；Playwright 基于生产 `web/dist/` 完成 `1280×800` 与 `390×844` 双视口（浅/深色主题、客服/客户双视角）全场景实测，全程 **`0` Console Error / `0` Page Error / `0` 外部请求**。

---

## 一、源码审计、单测、安全红线与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 源码与契约静态审计 | `web/src/{api/client.js,utils/upload.js,utils/readReceipts.js,components/ChatShellApp.vue,components/ChatWorkspace.vue,styles/legacy.css}`、`web/test/upload.test.js` | **通过** | 1) **XHR 实时进度与取消**：`uploadAttachmentMessage` 基于 `XMLHttpRequest` 保留 `withCredentials = true`、`file`/`content`/`as_staff`/`reply_to_id`、`UPLOAD_TIMEOUT_MS = 10 * 60 * 1000`、401/413/5xx 错误解析，`xhr.upload.onprogress` 推进 `0~99%`，`xhr.upload.onload` 切换 `processing` 阶段，`AbortSignal` 触发 `xhr.abort()` 并标记 `err.aborted = true`；<br>2) **内存态隔离与释放**：`pendingUploadsByRoom` 按 `roomToken` 仅存于内存、绝不写入 `chatCache`（IndexedDB），完成/取消/移除/退登/卸载均执行 `URL.revokeObjectURL`；<br>3) **权限与版本核对**：`shouldShowMessageReadStatus` 首行判定 `if (message.localUpload) return false`；`desktop/package.json` 保持 `"2.5.14"`、`android/app/build.gradle.kts` 保持 `versionName = "2.5.12"` / `versionCode = 32` |
| 安全与保密红线扫描 | `web/src/`、`web/dist/` 关键词扫描 | **通过** | 零海外 CDN 外链、零密钥/凭证硬编码、零内部协作总线或大模型名称泄漏 |
| Web 单元测试与生产构建 | `cd web && npm ci && npm test && npm run build` | **通过** | Vitest **23 文件 `124/124`** 全绿（`1.74s`，含扩展 `test/upload.test.js` 6 项）；`vite v6.4.6` 耗时 `1.28s` 输出 `web/dist/` 共 8 个生产文件（详表见第二节） |
| Desktop 单元测试回归 | `cd desktop && npm test` | **通过** | `node --test test/*.test.js` **`38/38`** 全绿（`0` 失败 / `0` 跳过，`259.4765ms`） |
| GitHub Actions 三端 CI | `main@6b6b634` CI Run [`48234973278`](https://github.com/AI-BBM/jianqiao/actions/runs/48234973278) & PR #207 Run [`48234692309`](https://github.com/AI-BBM/jianqiao/actions/runs/48234692309) | **通过** | `Web Frontend`、`Windows Desktop`、`Android Client` 全部 `completed / success` |

---

## 二、`web/dist/` 生产构建全文件清单（纯 Web 热更交付）

- **构建基线**：`origin/main` `6b6b634bfd7de44a8f425541fd662c8ea6b54e3d`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-515XQico.css` | `91849` | `45ec4c9eb1aadc70aa0e7bfab2ab364ce2aada48ccf15c54766357ede60ba19f` |
| `assets/index-BSZKuy0T.js` | `440006` | `06d060a16b16b7ca4344ed1c1c34f69b4f4d0c17528041c8046ef417b7f46214` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `211fc15bacafed3d79f95586c58c461c9aaa862d9b5306fb23f625c82b21a5c4` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb` |

---

## 三、Playwright 真实浏览器双视口与双主题实测记录（基于生产 `web/dist/`）

在本地随机端口托管生产 `web/dist/`，完成 **`1280×800`（浅色 & 深色）**、**`390×844`（深色 & 浅色）** 及 **普通客户视角（`1280×800`）** 全流程实测，全程 **`console_errors: 0`**、**`page_errors: 0`**、**`external_requests: 0`**：

| 验证场景 | 实测视口与主题 | 实测结果详情 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. 秒出乐观气泡、实时百分比、`processing`、发文字不阻塞与 SSE 竞态 | `1280×800` 浅/深色、`390×844` 浅/深色 | 选择 PDF/PNG、拖拽并行两文件或剪贴板粘贴 PNG 后瞬间展示 `[data-upload-status="uploading"]` 气泡（图片为本地 `blob:` 预览、`naturalWidth > 0`，文件卡片含文件名与友好大小）；实时推进 `上传中 42% · 21.0 MB / 50.0 MB`（进度条 `width: 42%`）→ `76%` → `上传中 99% · 服务端处理中…`；上传在途发送文本消息即时上屏不锁死；分别验证 SSE `new_message` 先于 HTTP 200 与 HTTP 200 先于 SSE 两种竞态，均仅渲染 **1** 条正式消息、零重复 | **通过** |
| 2. 取消中止、失败留位显错、重试恢复与移除清理 | `1280×800` 浅色、`390×844` 深色 | 上传中点「取消」立刻中止 HTTP 请求并移除乐观气泡、无错误 Toast；模拟 HTTP 500 展示 `上传失败：磁盘写入失败`，点击「重试」重新上传并无缝替换为 1 条正式消息；模拟 Nginx HTML HTTP 413 展示 `单文件最大支持 200 MB…` 中文提示，点击「移除」正常清除；205MB 文件选入触发零网络请求 Toast 拦截且窄屏自动换行无溢出 | **通过** |
| 3. 切房保活、IndexedDB 零泄漏与管理员已读角标隔离 | `1280×800` 浅色、`390×844` 深色、客户态 `1280×800` | 房间 A 上传中切至房间 B 严格不串房（`[data-upload-status]` 为 `0`），切回房间 A 仍完整保留正在上传的气泡；多文件拖拽上传中切往房间 B 待后台完成后返回房间 A，正式消息精准同步各 **1** 条；管理员视角乐观气泡下 `.msg-read-badge === 0`；上传中及失败态下核查 IndexedDB `jianqiao` 仓库 `messages` 表，`localUpload` 或 `id <= 0` 泄漏记录严格为 **`0`** | **通过** |
| 4. 历史核心功能与双端双主题零溢出回归 | `1280×800` 浅/深色、`390×844` 浅/深色 | 官网 `/`、客户端安装引导条（#198）、已读/未读角标与 `#readReceiptModal`（#201）、200MB 校验（#194）均正常工作，全程 `scrollWidth <= innerWidth` 且 `scrollHeight <= innerHeight` | **通过** |
