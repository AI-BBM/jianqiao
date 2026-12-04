# Security Policy / 安全政策

## Supported Versions / 支持版本

| Version | Supported |
| ------- | --------- |
| 2.0.x   | Yes       |
| < 2.0.0 | No        |

## Reporting a Vulnerability / 漏洞上报

If you discover a security vulnerability in **Jianqiao (舰桥)** desktop or Android clients, please **do not** open a public GitHub issue with exploit details.

Instead, report it privately via:
- GitHub Security Advisories: `https://github.com/AI-BBM/jianqiao/security/advisories/new`

Please include:
1. Affected client (`desktop/` or `android/`) and version (`--version` or APK `versionName`).
2. Steps to reproduce or a minimal proof of concept.
3. Expected impact and any suggested remediation.

We aim to acknowledge reports within **48 hours** and provide a fix or mitigation plan within **7 business days**.

如发现「舰桥」桌面端或安卓端安全漏洞，请勿直接在公开 Issue 中披露利用细节，请通过 GitHub Security Advisories 私密提交。我们将在 48 小时内确认响应，并于 7 个工作日内给出修复计划。

## Release Artifact Verification / 发布产物校验

All official Windows releases are built reproducibly via GitHub Actions and published under [GitHub Releases](https://github.com/AI-BBM/jianqiao/releases) alongside `SHA256SUMS.txt`.

Verify the SHA-256 checksum on Windows PowerShell:

```powershell
Get-FileHash .\jianqiao-desktop.exe -Algorithm SHA256
```

Verify the Authenticode signature (for SignPath-signed releases):

```powershell
Get-AuthenticodeSignature .\jianqiao-desktop.exe | Format-List Status, SignerCertificate, TimeStamperCertificate
```
