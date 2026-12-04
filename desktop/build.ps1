param(
    [string]$Version = "2.1.0",
    [string]$OutExe = "",
    [string]$DownloadUrl = "",
    [string]$ReleaseNotes = "Jianqiao (舰桥) Windows desktop tray client release.",
    [string]$MinSupportedVersion = "1.0.0",
    [string]$ManifestOut = "",
    [switch]$SkipWinRes
)

$ErrorActionPreference = "Stop"
$desktopDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$buildDir = Join-Path $desktopDir "build"
New-Item -ItemType Directory -Force -Path $buildDir | Out-Null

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
    if (-not $SkipWinRes) {
        Write-Host "[1/3] Embedding Windows icon and PE VersionInfo (v$Version)..."
        & go run github.com/tc-hib/go-winres@v0.3.3 make --in winres/winres.json --arch amd64 --product-version $Version --file-version $Version
        if ($LASTEXITCODE -ne 0) { throw "go-winres make failed" }
    } else {
        Write-Host "[1/3] Skipping winres generation (-SkipWinRes)."
    }

    Write-Host "[2/3] Building Windows jianqiao-desktop.exe (v$Version)..."
    $env:GOOS = "windows"
    $env:GOARCH = "amd64"
    $env:CGO_ENABLED = "0"
    & go build -trimpath -ldflags "-s -w -H=windowsgui -X main.Version=$Version" -o $OutExe .
    if ($LASTEXITCODE -ne 0) { throw "go build jianqiao-desktop failed" }
} finally {
    Pop-Location
}

Write-Host "[3/3] Computing SHA-256 and writing desktop version manifest..."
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
