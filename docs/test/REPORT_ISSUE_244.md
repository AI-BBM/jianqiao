# 舰桥（jianqiao）Windows 桌面端 v2.5.21 自更新修复全链路验收及发版报告

- **关联需求与交付**：
  - 开发 Issue：[#244](https://github.com/AI-BBM/jianqiao/issues/244) / PR：[#245](https://github.com/AI-BBM/jianqiao/pull/245)（`fix(desktop): replace cmd tasklist/find updater with headless hidden PowerShell (v2.5.21)`）
  - QA 验收与发版单：[#246](https://github.com/AI-BBM/jianqiao/issues/246)
- **统一验收基线**：`origin/main` 完整 commit `b968a94ace08847de57cb5a5e10c4a18e64e253c`（Tag `v2.5.21^{commit}` 精确一致）
- **验收归档分支**：`qa/issue-246-v2.5.21-ps1-updater`
- **Release 版本与上线范围红线**：
  - **全新 Release Tag**：[`v2.5.21`](https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.21)（发布时间 `2026-12-10T02:49:10Z`，GitHub Actions Release Run [`48459004465`](https://github.com/AI-BBM/jianqiao/actions/runs/48459004465)，严格不复用或覆盖历史 `v2.5.20` 及更早版本）
  - **本次放行范围**：**仅上线 Windows 桌面端 `v2.5.21`（`jianqiao-desktop.exe`）**
  - **Web 与 Android 零改动红线**：PR #245 对 `web/` 与 `android/` 严格零改动；生产 Web 端保持现状无需热更，**生产 Android 端严格维持既有 `v2.5.16`（`versionCode = 36`）不动**，切勿将生产 Android APK 替换为 Release `v2.5.21` 附带的 `.apk`。
- **验收结论**：**通过（PASS）**——已完成全量代码审计、安全合规扫描、本地 Windows Desktop 全量单测（44/44，含真实 Windows PowerShell 5.1 AST 中文路径解析与短命子进程 `Wait-Process` + `.ps1` 自删端到端实测）、`electron . --version` 核验、GitHub Actions 三端 CI 与 Release 流水线核验，以及现有 Release `v2.5.21` 产物独立下载与 PE/Authenticode/SHA-256 四方一致性验签，建议正式放行 Windows 桌面端 `v2.5.21` 上线。

---

## 一、CI 与发布流水线核验

| 检查项 | 流水线 / Run ID | 状态与实测详情 |
| :--- | :--- | :--- |
| PR #245 CI 检查（`fix/issue-244-ps1-updater@875800c`） | [Run 48457088535](https://github.com/AI-BBM/jianqiao/actions/runs/48457088535) | 3 个 Job 全部 `completed / success`（`Web Frontend` 17s ID `148847799275`、`Windows Desktop` 102s ID `148847799592`、`Android Client` 87s ID `148847799771`） |
| `main@b968a94` 三端 CI（Web / Desktop / Android） | [Run 48457411326](https://github.com/AI-BBM/jianqiao/actions/runs/48457411326) | 3 个 Job 全部 `completed / success`（`Web Frontend` 16s ID `148848907533`、`Windows Desktop` 101s ID `148848907771`、`Android Client` 86s ID `148848907851`） |
| 官方 Release `v2.5.21` 构建与发布 | [Run 48459004465](https://github.com/AI-BBM/jianqiao/actions/runs/48459004465) | `completed / success`（Job `Build, Sign, and Publish Release (Windows & Android)` 238s ID `148854317697`，指向 `main@b968a94ace08847de57cb5a5e10c4a18e64e253c`） |

---

## 二、代码审计与 Electron / PowerShell 安全红线复核

1. **彻底消除 `.cmd` / `cmd.exe` / `tasklist | find` 管道与 `.vbs`**（`desktop/src/updater.js`）：
   - 全量检索 `desktop/src/*.js` 对 `cmd.exe`、`tasklist`、`| find`、`.vbs` 均零命中。
   - `buildDelayedInstallerScript` 生成纯 PowerShell 5.1 脚本（`jianqiao-update-launcher-<pid>-<ts>.ps1`），落盘严格附带 **UTF-8 BOM（`\uFEFF`）**，确保中文 Windows 下 PowerShell 5.1 解析含空格及中文/Unicode 路径零乱码。
   - 核心流程完备：
     - `Wait-Process -Id <pid> -Timeout <secs> -ErrorAction SilentlyContinue` 毫秒级等待旧主进程退出，彻底消灭 `tasklist | find` 管道黑窗与 QuickEdit 死锁；
     - `Start-Sleep -Milliseconds <settleMs>` 短暂落盘缓冲；
     - `Start-Process -FilePath $installerPath -ArgumentList @('/S', '--force-run') -PassThru -Wait -WindowStyle Hidden` 静默覆盖安装并读取 `[int]$proc.ExitCode`；
     - `$exitCode -ne 0` 时自动回退可见安装向导（`Start-Process -FilePath $installerPath -ArgumentList @('--force-run')`），避免静默吞错；
     - 安装成功且启用重启时，通过原生 `Get-Process -Name $appProcessName -ErrorAction SilentlyContinue` 与 `Test-Path -LiteralPath $appExePath` 做防失联自动拉起双保险；
     - `try { ... } finally { if ($PSCommandPath) { Remove-Item -LiteralPath $PSCommandPath -Force -ErrorAction SilentlyContinue } }` 确保无论成败均自删临时脚本；
     - `cleanupOldInstallers` 继续同时清理历史遗留 `.cmd` 与新版 `.ps1` 脚本，同时保留更新版本预下载安装包。
2. **无头隐藏脱离引导（彻底规避 libuv `DETACHED_PROCESS` 隐蔽缺陷）**：
   - `resolveWindowsPowerShellExe` 优先解析系统绝对路径 `%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe`。
   - `launchInstallerUpdate` 在 `win32` 延迟更新路径下，使用 `spawnSyncImpl(psExe, ['-NoProfile', '-NonInteractive', '-WindowStyle', 'Hidden', '-ExecutionPolicy', 'Bypass', '-EncodedCommand', encodePowerShellCommand(launchCommand)], { stdio: 'ignore', windowsHide: true, timeout: 15000 })`，其中 UTF-16LE 编码的引导命令为：
     `Start-Process -FilePath '<safePs>' -ArgumentList @('-NoProfile', '-NonInteractive', '-WindowStyle', 'Hidden', '-ExecutionPolicy', 'Bypass', '-File', '"<safeScript>"') -WindowStyle Hidden`。
   - 该方案规避了 Node.js / Electron 直接 `spawn('powershell.exe', ..., { detached: true })` 传入 `DETACHED_PROCESS` 导致 PowerShell 5.1 `ConsoleHost` 在约 55ms 静默退出不执行 `-File` 的问题，零黑窗、零 `.vbs`、支持含空格与中文路径且在 Electron `app.quit()` 后稳定存活。
3. **路径与参数注入防护**：
   - `UNSAFE_PATH_CHARS_RE = /[\x00-\x1f\x7f"&|<>^%!$`';]/`，对 `installerPath`、`appExePath`（原始与 `path.resolve` 后及 `.exe` 扩展名）与安装参数均做严格拦截；`buildHiddenPs1LaunchCommand` 对 `scriptPath` 拦截控制字符与双引号并做单引号转义；脚本内所有路径与参数均为单引号字面量，零双引号插值。
4. **版本号一致性、改动边界与源码安全扫描**：
   - `desktop/package.json`、`desktop/src/main.js`、`desktop/src/preload.js`、`desktop/src/video-player-window.js` 默认版本号一致为 **`2.5.21`**。
   - `git diff b968a94~1..b968a94 -- web/` 与 `-- android/` 均为 **0 行**（零改动）；`android/app/build.gradle.kts` 维持 `versionCode = 36`、`versionName = "2.5.16"`。
   - 对 `desktop/src/*.js` 与 `desktop/package.json` 执行密钥、内部协作总线及敏感信息正则扫描，**零命中**。

---

## 三、本地单测、Electron 版本与 Windows 实机 E2E 验证

| 验证项 | 执行命令 | 实测结果 |
| :--- | :--- | :--- |
| **Desktop 依赖与全量单测** | `cd desktop && npm ci && npm test`（Node `v22.14.0` / npm `10.9.2`） | **`44/44` 全部通过**（`pass=44 / fail=0 / cancelled=0 / skipped=0`，总耗时 `3485.44ms`） |
| **Windows 实机 PowerShell 5.1 E2E** | `desktop/test/updater.test.js` Subtest #31（本地 Windows 真实运行，未跳过） | **`ok 31` 通过**（耗时 `3145.38ms`）：真实 PowerShell 5.1 `Language.Parser::ParseFile` 解析含中文与空格路径的 UTF-8 BOM `.ps1` 零语法错误且 Unicode 保真；真实拉起短命子进程与 `launchInstallerUpdate`（隐藏引导 `Wait-Process` + `hostname.exe` + `finally` 自删 `.ps1`）全程零黑窗通过 |
| **Electron 版本命令行校验** | `cd desktop && npx --no-install electron . --version` | 实测输出 **`2.5.21`**（`exit=0`） |

---

## 四、Release `v2.5.21` 官方产物独立下载与四方验签

- **GitHub Release 页面**：https://github.com/AI-BBM/jianqiao/releases/tag/v2.5.21
- **发布时间**：`2026-12-10T02:49:10Z`（`draft=false`, `prerelease=false`, `target_commitish="main"`, `v2.5.21^{commit}=b968a94ace08847de57cb5a5e10c4a18e64e253c`）
- **Windows 桌面端官方下载地址**：https://github.com/AI-BBM/jianqiao/releases/download/v2.5.21/jianqiao-desktop.exe

### 1. 产物字节数与 64 位 SHA-256 四方一致性比对

| 产物文件名 | 精确字节数 (Bytes) | 64 位 SHA-256 摘要（小写） | 四方一致性核验详情 |
| :--- | ---: | :--- | :--- |
| `jianqiao-desktop.exe` | **`122531649`** | `de82eedb6849bd74fbdf75da49a12667898a51b0074544eb6d2c69065d914108` | 独立完整下载落盘实测，与 `desktop-version.json`、`SHA256SUMS.txt`、GitHub Release API `digest` 四方 100% 一致 |
| `webchat-desktop.exe` | `122531649` | `de82eedb6849bd74fbdf75da49a12667898a51b0074544eb6d2c69065d914108` | Release 兼容别名（Release API `size` / `digest` 与 `SHA256SUMS.txt` 100% 一致） |
| `desktop-version.json` | `408` | `5cf402ad70bf7b8d1fa08cda60d29f096c93eb5d16fafd445e6e047d5be6577e` | `version: "2.5.21"`、`min_supported_version: "1.0.0"`、`download_url` 指向 `v2.5.21/jianqiao-desktop.exe`、`sha256` 精确匹配、`release_notes: "Jianqiao (舰桥) Windows Desktop v2.5.21 release: replace cmd tasklist/find updater with headless hidden PowerShell 5.1 Wait-Process."` |
| `SHA256SUMS.txt` | `260` | `57eb0f7bd7ebb7baa52adea5947b89b2a933bbabe2f48a21124726ff8f621ddd` | 清单中三项产物摘要与 Release API 实测 100% 一致 |

### 2. PE `VersionInfo` 与 Authenticode 签名实测（`jianqiao-desktop.exe`）

- **`FileVersion`**：`2.5.21`
- **`ProductVersion`**：`2.5.21`
- **`ProductName`**：`舰桥 (Jianqiao Desktop)`
- **`FileDescription`**：`Jianqiao Desktop Client`
- **`OriginalFilename`**：`jianqiao-desktop.exe`
- **`CompanyName`**：`AI-BBM`
- **`LegalCopyright`**：`Copyright (c) 2026 AI-BBM Contributors`
- **`Language`**：`English (United States)`
- **`Authenticode Status`**：`NotSigned`（符合 Release 说明 `Unsigned open-source release`；SignPath 代码签名流水线已预接 `.github/workflows/release.yml`，待配置凭据后自动启用）
- **Android 通道零改动提醒**：Release `v2.5.21` 附带流水线共跑的 `jianqiao-android.apk`（`1672974` bytes / `SHA-256: d87faf19065f25bb8ac5759e5273f3c358a7054390fe18ae429f410cb74cced9`），**生产 Android 端严格保持既定 `v2.5.16`（`versionCode=36`）不动，本次严禁覆盖替换**。

---

## 五、上线放行结论

**PASS（建议正式上线 Windows 桌面端 `v2.5.21`；生产 Web 端与 Android `v2.5.16 / versionCode=36` 保持不动）**。全部代码审计、安全合规扫描、本地 Desktop 44/44 单测与 Windows 实机 PowerShell 5.1 E2E、`electron . --version`、三端 CI 及 Release `v2.5.21` 独立下载四方验签均已通过，无任何阻塞缺陷。
