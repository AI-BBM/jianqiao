param(
    [string]$Version = "2.5.5",
    [string]$OutExe = "",
    [string]$DownloadUrl = "",
    [string]$ReleaseNotes = "",
    [string]$MinSupportedVersion = "1.0.0",
    [string]$ManifestOut = ""
)

$ErrorActionPreference = "Stop"
$desktopDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$buildDir = Join-Path $desktopDir "build"
$distDir = Join-Path $desktopDir "dist"
New-Item -ItemType Directory -Force -Path $buildDir | Out-Null

$Version = $Version.Trim().TrimStart("v", "V")
if (-not $ReleaseNotes) {
    $ReleaseNotes = "Jianqiao ($([char]0x8230)$([char]0x6865)) Windows desktop client release."
}
if (-not $OutExe) {
    $OutExe = Join-Path $buildDir "jianqiao-desktop.exe"
}
if (-not $DownloadUrl) {
    $DownloadUrl = "https://github.com/AI-BBM/jianqiao/releases/download/v$Version/jianqiao-desktop.exe"
}
$outDir = Split-Path -Parent $OutExe
if ($outDir) {
    New-Item -ItemType Directory -Force -Path $outDir | Out-Null
}

Push-Location $desktopDir
try {
    if (-not (Test-Path (Join-Path $desktopDir "node_modules"))) {
        Write-Host "[1/5] Installing desktop npm dependencies..."
        & npm ci
        if ($LASTEXITCODE -ne 0) { throw "npm ci failed" }
    } else {
        Write-Host "[1/5] Using existing node_modules..."
    }

    if (Test-Path $distDir) {
        Remove-Item -Recurse -Force $distDir
    }

    Write-Host "[2/5] Building unpacked Electron x64 app (v$Version)..."
    & npx --no-install electron-builder --win --x64 --dir `
        "-c.extraMetadata.version=$Version" `
        "-c.buildVersion=$Version" `
        "-c.win.legalTrademarks=AI-BBM"
    if ($LASTEXITCODE -ne 0) { throw "electron-builder unpacked dir build failed" }

    $unpackedDir = Join-Path $distDir "win-unpacked"
    $unpackedExe = Join-Path $unpackedDir "jianqiao-desktop.exe"
    if (-not (Test-Path $unpackedExe)) {
        throw "Unpacked app binary not found: $unpackedExe"
    }

    Write-Host "[3/5] Patching inner PE VersionInfo (OriginalFilename=jianqiao-desktop.exe) & packaging NSIS one-click installer..."
    & node (Join-Path $desktopDir "scripts\patch-pe-metadata.js") $unpackedExe `
        --original-filename "jianqiao-desktop.exe" `
        --file-description "Jianqiao Desktop Client" `
        --version "$Version"
    if ($LASTEXITCODE -ne 0) { throw "patch-pe-metadata.js failed on $unpackedExe" }

    $innerVi = (Get-Item $unpackedExe).VersionInfo
    if (-not $innerVi.OriginalFilename) {
        throw "Inner PE VersionInfo.OriginalFilename still missing on $unpackedExe!"
    }

    & npx --no-install electron-builder --win nsis --x64 `
        --prepackaged $unpackedDir `
        "-c.extraMetadata.version=$Version" `
        "-c.buildVersion=$Version" `
        "-c.win.legalTrademarks=AI-BBM"
    if ($LASTEXITCODE -ne 0) { throw "electron-builder NSIS build failed" }

    $builtExe = Join-Path $distDir "jianqiao-desktop.exe"
    if (-not (Test-Path $builtExe)) {
        $cand = Get-ChildItem -Path $distDir -Filter "*.exe" -File -ErrorAction SilentlyContinue | Select-Object -First 1
        if (-not $cand) {
            throw "No NSIS .exe artifact found in $distDir"
        }
        $builtExe = $cand.FullName
    }

    Copy-Item -Path $builtExe -Destination $OutExe -Force
} finally {
    Pop-Location
}

Write-Host "[4/5] Verifying embedded PE VersionInfo..."
$exeItem = Get-Item $OutExe
$vi = $exeItem.VersionInfo
$vi | Format-List ProductName, FileDescription, FileVersion, ProductVersion, CompanyName, LegalCopyright, OriginalFilename
if (-not $vi.ProductName -or -not $vi.FileDescription -or -not $vi.OriginalFilename) {
    throw "Embedded PE VersionInfo metadata (ProductName/FileDescription/OriginalFilename) missing on $OutExe!"
}

Write-Host "[5/5] Computing SHA-256 and writing desktop version manifest..."
$sha256 = (Get-FileHash -Path $OutExe -Algorithm SHA256).Hash.ToLowerInvariant()
if (-not $ManifestOut) {
    $ManifestOut = Join-Path $buildDir "desktop-version.json"
}
$meta = [ordered]@{
    version               = $Version
    download_url          = $DownloadUrl
    sha256                = $sha256
    release_notes         = $ReleaseNotes
    min_supported_version = $MinSupportedVersion
}
$metaJson = $meta | ConvertTo-Json -Depth 4
[System.IO.File]::WriteAllText($ManifestOut, $metaJson + "`n", (New-Object System.Text.UTF8Encoding($false)))

Write-Host "EXE SHA-256 : $sha256"
Write-Host "Version     : v$Version"
Write-Host "Manifest    : $ManifestOut"
Get-Item $OutExe | Select-Object FullName, Length, LastWriteTime
