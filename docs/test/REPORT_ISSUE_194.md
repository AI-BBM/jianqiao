# 舰桥（jianqiao）Web 端大文件上传超限（200MB 动态上限）前置校验与 HTTP 413 明确提示验收报告

- **关联需求与发版单**：[Issue #194](https://github.com/AI-BBM/jianqiao/issues/194)（[PR #195](https://github.com/AI-BBM/jianqiao/pull/195)，commit `ead271b563dd1e0fe270846197852cff6f0b0959`）/ **本单**：[Issue #196](https://github.com/AI-BBM/jianqiao/issues/196)
- **统一验收基线**：`origin/main` commit `ead271b563dd1e0fe270846197852cff6f0b0959`
- **发布范围说明**：本次为**纯 Web 前端功能更新**（**无需新建 Release Tag**；Windows 桌面端维持现网 `v2.5.14` 不变，Android 严格维持现网 `v2.5.11` 不动；网页端上线 `https://chat.aibbm.cn` 后，现有 Windows 桌面端与浏览器刷新即刻生效）
- **验收执行**：QA（全链路验收与发版放行）
- **验收结论**：**通过（PASS，已第一时间回报 PM 并附 `main@ead271b563dd1e0fe270846197852cff6f0b0959` 与 `web/dist/` 8 文件清单放行红中热更上线 `https://chat.aibbm.cn`）**——在 `origin/main@ead271b563dd1e0fe270846197852cff6f0b0959` 隔离 worktree 完成源码静态审计与安全红线复核：`web/src/utils/upload.js` 默认单文件上限提升至 `200 MB`（`DEFAULT_MAX_UPLOAD_MB = 200`、`DEFAULT_MAX_UPLOAD_BYTES = 200 * 1024 * 1024`），`validateUploadFileSize` 对 `200 MB + 1 B` 边界向上取一位小数避免矛盾文案，`buildUploadErrorMessage` 将 `HTTP 413`（含 Nginx 返回非 JSON HTML 响应体）精准映射为明确中文超限提示；`web/src/api/client.js` 新增 `fetchUploadLimitMb()` 静默读取 `GET /health` `max_upload_mb`（异常或非法值优雅回退 `200 MB`），`uploadAttachmentMessage()` 透传 `status` 并接入 `buildUploadErrorMessage`；`web/src/components/ChatShellApp.vue` 挂载拉取动态上限，上传前执行前置零网络请求秒级拦截、`showToast` 错误延长至 `4500ms`、通过 `activeUploadCount` 与 `targetRoom` 快照避免批量超限锁死 `sending` 或切房串房；`web/src/styles/legacy.css` 去除 `.toast` `white-space: nowrap` 并启用 `word-break: break-word` 与圆角矩形自动换行。Web Vitest **21 文件 `113/113`** 全绿，三端 CI（`main@ead271b` Run [`48220686330`](https://github.com/AI-BBM/jianqiao/actions/runs/48220686330)、PR #195 Run [`48220444392`](https://github.com/AI-BBM/jianqiao/actions/runs/48220444392)）全绿；Playwright 基于生产 `web/dist/` 在 **`1280×800`** 与 **`390×844`** 双视口完成 `106 MB` 放行、`256 MB` 零请求拦截与窄屏换行、混合批量跳过、动态 `100 MB` 上限、`HTTP 413` HTML 兜底及核心能力全量回归，全程 **`0` Console Error / `0` Page Error / `0` 外部请求**。

---

## 一、源码审计、单测、安全红线与 CI 复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| 源码与契约静态审计 | `web/src/utils/upload.js`、`web/src/api/client.js`、`web/src/components/ChatShellApp.vue`、`web/src/styles/legacy.css`、`web/test/upload.test.js` | **通过** | 1) `upload.js` 精确实现 `200 MB` 默认上限、`formatUploadSizeMb`、`200 MB + 1 B`（`200.1 MB`）向上取位、自定义 `maxBytes` 与 `413` 中文报错映射；<br>2) `client.js` `fetchUploadLimitMb()` 安全解析 `/health` `max_upload_mb` 并回退 `200`，`uploadAttachmentMessage()` 保留 `401`/`500`/`502` 语义并彻底消除 `413` HTML 模糊报错；<br>3) `ChatShellApp.vue` + `legacy.css` 实现零流量前置拦截、批量跳过不锁死、`targetRoom` 防切房串房、`4500ms` 展示时长与窄屏自动换行 |
| 安全与保密红线扫描 | `web/src/`、`web/dist/` 关键词扫描与原生版本号核查 | **通过** | 零海外 CDN 外链、零密钥/凭证硬编码、零内部协作总线或大模型名称泄漏；`android/app/build.gradle.kts` 保持 `versionCode = 31` / `versionName = "2.5.11"`，`desktop/package.json` 保持 `"version": "2.5.14"` 未改动 |
| Web 单元测试与生产构建 | `cd web && npm ci && npm test && npm run build` | **通过** | Vitest **21 文件 `113/113`** 全绿（`1.72s`，含新增 `test/upload.test.js` 4 项）；`vite v6.4.6` 耗时 `1.43s` 输出 `web/dist/` 共 8 个生产文件（详表见第二节） |
| GitHub Actions 三端 CI | `main@ead271b` CI Run [`48220686330`](https://github.com/AI-BBM/jianqiao/actions/runs/48220686330) & PR #195 Run [`48220444392`](https://github.com/AI-BBM/jianqiao/actions/runs/48220444392) | **通过** | `Web Frontend`、`Windows Desktop`、`Android Client` 全部 `completed / success` |

---

## 二、`web/dist/` 生产构建全文件清单（部署 `https://chat.aibbm.cn`）

- **构建基线**：`origin/main` `ead271b563dd1e0fe270846197852cff6f0b0959`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `apple-touch-icon.png` | `76800` | `17983505cb763d6a6196ffb9c3c7853901e7aa2ed53a739c9e962c25bfb54591` |
| `assets/index-CCMFsp-R.css` | `85025` | `278c0131af57dc8f4510fd288ef63c32b354109f865a3e8ba5f1523e63df63c9` |
| `assets/index-Ci1iA0_5.js` | `418730` | `569a5131b6e267f6afba4f9c73a4c00066ef948ef6283e81b01eba7554140db5` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `favicon.ico` | `11433` | `f056c09ef32408eff80d5ad30ba2050ffc3e41386f457ad1af6be210021d1e22` |
| `icon.svg` | `120` | `42cd5c119090870039cee2fe1d13ba75866b87082ff17ed95b10cb76f9e6f0df` |
| `index.html` | `2569` | `da64511562b4dda08fc15eee0fc7e9d7b534f49b2369ec35663d58a29fcd654f` |
| `logo.png` | `173908` | `bd536a799c226ef21cd015bc8b2478bdd1cd7628e1c6c38f9fa1c554e8454eb8` |

---

## 三、Playwright 真实浏览器双视口实测记录（基于生产 `web/dist/`）

在本地随机端口托管生产 `web/dist/`，于 **`1280×800`**（桌面宽屏）与 **`390×844`**（移动竖屏）分别在 Mock `GET /health` 返回 `max_upload_mb = 200` 与 `max_upload_mb = 100` 下完成实测（全部 **`console_errors: 0`**、**`page_errors: 0`**、**`external_requests: 0`**）：

| 验证场景 | 桌面端 `1280×800` 实测结果 | 移动端 `390×844` 实测结果 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. `/health` `200 MB` 放行 `106 MB` 标书 PDF | 构造 `106 MB` 真实 `File` 选择上传，正常发出 `POST /api/rooms/room_a/messages`（接收体积 `>= 106 MiB`），消息上屏、无误拦截 | 同左：`106 MB` 文件正常放行并完成上传，发送按钮状态恢复正常 | **通过** |
| 2. `256 MB` 超限前置零请求秒级拦截 + 窄屏换行 | **零上传网络请求** 拦截并立即弹出 `单文件最大支持 200 MB，当前文件（256.0 MB）超出限制，请压缩或拆分后重试` | 同左：零请求拦截，`.toast` 多行自动换行（`height > 36px`、`left >= 0`、`right <= 390`、`scrollWidth <= 390`）不截断不撑破 | **通过** |
| 3. 批量拖拽混选 `[256MB, 1KB 正常]` | 跳过 `过大附件.bin` 并弹超限提示，`正常附件.pdf` 正常上传完成且发送态不锁死 | 同左：跳过超限文件后 `正常附件.pdf` 顺利完成上传 | **通过** |
| 4. Nginx `HTTP 413` 非 JSON HTML 精准兜底 | 服务端返回 `413` HTML（`<html>413 Request Entity Too Large</html>`）时，Toast 准确显示 `单文件最大支持 200 MB，当前文件（106.0 MB）超出限制，请压缩或拆分后重试`（无「上传附件失败」） | 同左：准确映射超限中文提示且发送状态自动解锁 | **通过** |
| 5. `/health` 动态 `max_upload_mb = 100` 同步 | 新上下文读取 `100 MB` 后尝试上传 `106 MB` 文件，零请求拦截并提示 `单文件最大支持 100 MB，当前文件（106.0 MB）超出限制，请压缩或拆分后重试` | 同左：动态切换为 `100 MB` 拦截并提示对应上限 | **通过** |
| 6. 核心功能全量回归 | 桌面更新横幅、全宽零留白、分隔边调宽（`304 → 420 → 304`）、8 列宽表格、Twemoji、ChoiceCard、`Ctrl+V` 贴图、IndexedDB 本地优先翻页、深色主题与官网 `/` 全部通过 | 8 列宽表格横滚、Twemoji、ChoiceCard、`Ctrl+V`、IndexedDB 本地优先翻页、桌面更新横幅、深色主题与官网 `/` 全部通过 | **通过** |
