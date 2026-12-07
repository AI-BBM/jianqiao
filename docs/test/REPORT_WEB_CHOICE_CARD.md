# 舰桥（jianqiao）网页端（含桌面端）聊天室交互式选择题卡片验收报告

- **关联需求与验收单**：[Issue #154](https://github.com/AI-BBM/jianqiao/issues/154)（[PR #155](https://github.com/AI-BBM/jianqiao/pull/155)，commit `cadb103`） / **本单**：[Issue #156](https://github.com/AI-BBM/jianqiao/issues/156)
- **验收基线**：`origin/main` commit `cadb103a2328bea2a0262b1051b646cd36ce4fe1`
- **验收执行**：`jianqiao-gemini-2`（QA）
- **验收范围**：`web/` 源码与外部 CDN / XSS 安全红线审计、全量 Vitest 单测与 Vite 生产构建产物（`web/dist/`）、`desktop/` 兼容单测、GitHub Actions 三端 CI，以及基于生产 `web/dist/` 的 Playwright 真实 Chromium 双视口（`1280×800` 与 `390×844`）全场景实测（本次不触发新 GitHub Release，验完第一时间回报 PM 放行红中原子部署 `web/dist/` 至 `https://chat.aibbm.cn`）。
- **验收结论**：**通过（PASS，已第一时间回报 PM 放行红中原子部署上线 `chat.aibbm.cn`）**——`web/` **`74/74`** Vitest 单测（13 个测试文件，含新增 `src/utils/__tests__/choice.test.js` 14 项与 `markdown.test.js` 选择题预览测试）与 `vite build` 全绿、`desktop/` **`27/27`** 兼容单测全绿、`main@cadb103` 三端 CI（Run [`47875572411`](https://github.com/AI-BBM/jianqiao/actions/runs/47875572411)）全绿、源码及产物零海外 CDN 请求与敏感词泄漏（`SRC_CDN_HITS=0`、`DIST_SEC_HITS=0`）；Playwright 双视口（`1280×800` 桌面宽屏 + `390×844` 移动竖屏）全场景实测通过：极简 `ChoiceCard` 无内嵌提交按钮、无 `<input>`/`<textarea>`、零 `v-html`、默认展示「以上都不选」，单/多选互斥、跨卡片待发草稿独占、底部 `#choiceDraftBanner` 与「＋↔发送」联动、补充文字合并及 `Enter` 空文本发送（携带 `reply_to_id`）、锁定「✓ 已回复」与「重选」/刷新回显、会话预览与引用横幅 `[选择题]` 净化、非法 JSON 优雅回退代码块、暗色主题无溢出及既有 Emoji/管理员复制链接/30 条分页/贴底 SSE/`/`/`/app` 全部零回归，全程 **`0` 异常 Console / HTTP Error、`0` Page Error**。

---

## 一、源码静态审计、单元测试、CI 与安全红线复核

| 检查项 | 执行范围 / 命令 | 结果 | 实测详情 |
| :--- | :--- | :--- | :--- |
| PR [#155](https://github.com/AI-BBM/jianqiao/pull/155) Diff 审计 | `choice.js`、`ChoiceCard.vue`、`ChatWorkspace.vue`、`ChatShellApp.vue`、`markdown.js`、`navigation.js`、`legacy.css`、`vitest.config.js` | **通过** | `choice.js` 解析 ```` ```choice ```` 与 ```` ```jianqiao-choice ```` JSON 围栏块（20 项上限、自动 `A/B/C…`、`allow_none` 默认 `true`、显式忽略 `allow_custom`、非法 JSON/空选项返回 `null` 回退普通 Markdown 代码块）；`ChoiceCard.vue` 纯文本插值（零 `v-html`、零 `<input>`/`<textarea>`、零内部提交按钮）；`ChatWorkspace.vue` 维护单激活待发草稿 `activeChoiceDraft` 并联动 `#choiceDraftBanner` 与 `getComposerActionMode`（有待发草稿即切为 `send`），发送成功才保存 `CHOICE_STORAGE_KEY` 并锁定「✓ 已回复」，失败保留草稿可重试；`markdown.js` 与 `ChatShellApp.vue` 通过 `replaceChoiceBlocksForPreview` / `stripMarkdownToPreview` 统一净化预览与桌面通知 |
| XSS、CDN 与保密红线检查 | `ChoiceCard.vue`、`git grep` `web/src/`、`Select-String` `web/dist/*` | **通过** | `ChoiceCard.vue` `v-html` / `<input>` / `<textarea>` / `确认提交` 均 0 命中；`SRC_CDN_HITS=0`、`DIST_SEC_HITS=0`（零海外 CDN URL、零密钥与内部架构/模型词泄漏） |
| Web 全部单元测试 | `cd web && npm ci && npm test` | **通过** | `13` 个测试文件共 **`74/74`** 用例全绿（`1.52s`）：新增 `src/utils/__tests__/choice.test.js` (14)、`markdown.test.js` (5)、`scroll.test.js` (7)、`onboarding.test.js` (5)、`mentions.test.js` (3)、`members.test.js` (6)、`pagination.test.js` (5)、`navigation.test.js` (5)、`rooms.test.js` (8)、`emoji-and-room-url.test.js` (4)、`landing.test.js` (7)、`systemNotice.test.js` (3)、`router.test.js` (2) |
| Web 生产构建 | `cd web && npm run build` | **通过** | `vite v6.4.6` 耗时 `1.54s`，139 模块打包输出 `web/dist/`（共 5 个生产文件，全量摘要见第二节） |
| Desktop 兼容单元测试 | `cd desktop && npm ci && npm test` | **通过** | `node --test test/*.test.js` 共 **`27/27`** 用例全绿（`fail 0 / skipped 0`，`318.6206ms`） |
| GitHub Actions 三端 CI | `main@cadb103` CI Run [`47875572411`](https://github.com/AI-BBM/jianqiao/actions/runs/47875572411) | **通过** | `Android Client`（1m22s）、`Web Frontend`（11s）、`Windows Desktop`（1m12s）全部 `completed / success` |

---

## 二、`web/dist/` 生产构建产物校验清单（供运维原子覆盖部署核对）

- **构建基线**：`origin/main` `cadb103a2328bea2a0262b1051b646cd36ce4fe1`（`cd web && npm ci && npm run build`）

| 相对路径 | 精确字节数 | SHA-256（小写） |
| :--- | ---: | :--- |
| `assets/index-CAdJtKXk.css` | `81961` | `5a617af0c79876320ca30ea493de85e8f8cd454e65d29dcac81636022823a565` |
| `assets/index-d57D9k8q.js` | `387034` | `dd1f8bc5365f5c1be2fd620b8695f2773c382e372fb404578080cebec9c1d234` |
| `assets/twemoji-BaQjYSUZ.woff2` | `476456` | `598b6867d47954acab46edd6a9773d734b844d221d3a95834da7442d5df64f98` |
| `icon.svg` | `571` | `dd0d2ad9ff6b4da37d848281862585d302259299b42758852dcbab06ebe55390` |
| `index.html` | `2441` | `2fc8285d084fb0e43f0f04be1c733ec50155e241b103ef06edc8e7f3a7dba757` |

---

## 三、Playwright 真实浏览器双视口全场景实测记录（`web/dist/`）

在本地 `127.0.0.1:58466` 托管生产 `web/dist/` 并配合支持分页、消息提交、`reply_to_id` 记录、SSE 与管理员/普通用户/未登录态切换的本地后端，分别对桌面宽屏 **`1280×800`** 与移动竖屏 **`390×844`** 执行完整端到端实测，全程 **`externalRequests = []`**、**`unexpectedHttpErrors = []`**、**`unexpectedConsoleErrors = []`**、**`pageErrors = []`**（仅未登录/普通用户初始化探测 `/api/admin/me` 与 `/api/users/me` 产生预期内的 `expectedAuthProbe401Count = 5`）：

| 验证场景 | 桌面端 `1280×800` 实测结果 | 移动端 `390×844` 实测结果 | 结果 |
| :--- | :--- | :--- | :--- |
| 1. 极简卡片、默认「以上都不选」与非法 JSON 降级 | 2 张卡片（`单选` 3 项 / `多选` 4 项），均含「`以上都不选`」，`inputCount=0`、`hasInternalSubmitText=false`、`scrollOverflow=false`；非法 JSON 降级展示于 `.md-body pre code`（`{ broken_json_payload: [`） | 2 张卡片（宽 `260px`、`scrollOverflow=false`、`listHorizontalOverflow=false`），均含「`以上都不选`」，`inputCount=0`、`hasInternalSubmitText=false`；非法 JSON 优雅降级为代码块 | **通过** |
| 2. 单选互斥与底栏 `#choiceDraftBanner` / 「＋↔发送」联动 | 点选 A 不直接发出（`autoSentCount=0`），`#choiceDraftBanner` 显示「`已选 [选择题] 选择优先落地方案：A. 方案一：极速上线版`」，`#composerActionBtn` 切为 `data-mode="send"`（「`发送`」）；点「以上都不选」互斥取消 A；再点取消选中与点 `#clearChoiceDraftBtn` 均清条并恢复 `data-mode="plus"` | 点选 A `autoSentCount=0`、`#choiceDraftBanner` 与 `data-mode="send"` 即时联动；「以上都不选」与 A 严格互斥；再次点击取消及点 `#clearChoiceDraftBtn` 均清空草稿并恢复 `data-mode="plus"` | **通过** |
| 3. 跨卡片草稿独占、多选互斥与补充文字合并发送 | 先选单选再选多选卡片时单选草稿自动清除（`crossCardSingleCleared=true`）；勾选 A+C 显示 `A、C（已选 2 项）`，点「以上都不选」自动清 A/C，再选 A+C 清除「以上都不选」；填入补充文字点发送，请求携带 `reply_to_id: 60` 与完整多选+`补充说明`；发后锁定「`✓ 已回复`」、按钮 `disabled`、草稿条与输入框清空恢复 `plus` | `crossCardSingleCleared=true`；多选与「以上都不选」双向互斥；填入补充文字发出携带 `reply_to_id: 60` 与 `补充说明：请优先兼容老设备`；发出后锁定「`✓ 已回复`」并清空草稿与输入框恢复 `plus` | **通过** |
| 4. 「重选」、空文本 Enter 发送与刷新持久化回显 | 点多选卡「`重选`」改选「`以上都不选`」空文本发出（`reply_to_id: 60`）；再对单选卡选 A 空文本按 `Enter` 发送（`reply_to_id: 59`）；`page.reload()` 后单选卡锁定恢复 `A` 选中、多选卡锁定恢复「`以上都不选`」选中（`multiOptASelected=false`） | 「`重选`」改选「`以上都不选`」及单选 `Enter` 空文本发送均准确落库；`page.reload()` 后双卡片锁定态与各自最终选择（单选 `A` / 多选「`以上都不选`」）完整还原 | **通过** |
| 5. 会话预览净化、引用横幅与暗色主题适配 | 左侧 `.sidebar-item-preview` 与引用 `#replyBanner` 均净化展示 `[选择题] 选择优先落地方案`（`LeaksJson=false`）；`data-theme="dark"` 下卡片背景 `rgb(34, 34, 34)` 且 `anyOverflow=false` | 引用 `#replyBanner` 与移动端会话列表预览 `.sidebar-item-preview` 均展示 `[选择题] 选择优先落地方案`（`LeaksJson=false`）；`data-theme="dark"` 下无任何横向溢出 | **通过** |
| 6. 既有能力全回归（Emoji/URL/分页/SSE/公开页） | `JianqiaoEmoji` `loaded`、字体栈顺序合规、管理员复制链接匹配、分页 `historyEndTipVisible=true`、贴底 SSE `pinnedSseGap=0`、普通用户 `adminCardCount=0`、`/` 与 `/app` 正常 | `JianqiaoEmoji` `loaded`、字体栈顺序合规、管理员复制链接匹配、分页 `historyEndTipVisible=true`、贴底 SSE `pinnedSseGap=0`、普通用户 `adminCardCount=0`、`/` 与 `/app` 正常 | **通过** |

---

## 四、上线放行说明

- `web/` 静态生产构建（`dist/`，Commit `cadb103a2328bea2a0262b1051b646cd36ce4fe1`）已通过全套 Vitest 单测（`74/74`）、桌面兼容单测（`27/27`）、三端 CI 及 Playwright 双视口全场景实测验收，已于第一时间回报 PM 放行红中将第二节清单对应 `web/dist/` 原子覆盖部署至 `https://chat.aibbm.cn`（注意原子替换目录以清理历史旧 hashed 资产）。
