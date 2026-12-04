param(
    [string]$SdkRoot = $(if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { "$env:LOCALAPPDATA\Android\Sdk" }),
    [string]$BuildToolsVersion = "34.0.0",
    [string]$PlatformVersion = "android-34",
    [string]$KeystorePath = $env:ANDROID_KEYSTORE_PATH,
    [string]$KeyAlias = $env:ANDROID_KEY_ALIAS,
    [string]$KeyPass = $env:ANDROID_KEYSTORE_PASSWORD,
    [string]$OutApk = "",
    [string]$DownloadUrl = "",
    [string]$ReleaseNotes = "Jianqiao (舰桥) Android client release.",
    [int]$MinSupportedCode = 1,
    [string]$ManifestOut = "",
    [switch]$AllowDebugKeystore
)

$ErrorActionPreference = "Stop"
$projDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$buildDir = Join-Path $projDir "build"
if (-not $OutApk) {
    $OutApk = Join-Path $buildDir "jianqiao-android.apk"
}

if (-not $SdkRoot -or -not (Test-Path $SdkRoot)) {
    throw "Android SDK not found at: $SdkRoot"
}

$btDir = Join-Path $SdkRoot "build-tools\$BuildToolsVersion"
if (-not (Test-Path $btDir)) {
    $latestBt = Get-ChildItem -Path (Join-Path $SdkRoot "build-tools") -Directory -ErrorAction SilentlyContinue | Sort-Object Name | Select-Object -Last 1
    if ($latestBt) { $btDir = $latestBt.FullName }
}
$zipalign = Join-Path $btDir "zipalign.exe"
$apksigner = Join-Path $btDir "apksigner.bat"
$gradlew = Join-Path $projDir "gradlew.bat"

foreach ($req in @($zipalign, $apksigner, $gradlew)) {
    if (-not (Test-Path $req)) {
        throw "Required Android build tool not found: $req"
    }
}

if (Test-Path $buildDir) {
    Remove-Item -Recurse -Force $buildDir
}
New-Item -ItemType Directory -Force -Path $buildDir | Out-Null

# Ensure Gradle finds the exact requested Android SDK
$env:ANDROID_HOME = $SdkRoot
$env:ANDROID_SDK_ROOT = $SdkRoot
$escapedSdk = $SdkRoot.Replace("\", "\\")
[System.IO.File]::WriteAllText((Join-Path $projDir "local.properties"), "sdk.dir=$escapedSdk`n", (New-Object System.Text.UTF8Encoding($false)))

Write-Host "[1/4] Building release APK via Gradle (:app:assembleRelease)..."
Push-Location $projDir
try {
    & $gradlew :app:assembleRelease --no-daemon --stacktrace
    if ($LASTEXITCODE -ne 0) { throw "Gradle :app:assembleRelease failed" }
} finally {
    Pop-Location
}

$apkDir = Join-Path $projDir "app\build\outputs\apk\release"
$unsignedApk = Join-Path $apkDir "app-release-unsigned.apk"
if (-not (Test-Path $unsignedApk)) {
    $cand = Get-ChildItem -Path $apkDir -Filter "*.apk" -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $cand) {
        throw "Gradle release APK not found in $apkDir"
    }
    $unsignedApk = $cand.FullName
}

Write-Host "[2/4] Zipaligning release APK..."
$alignedApk = Join-Path $buildDir "aligned.apk"
& $zipalign -f -p 4 $unsignedApk $alignedApk
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "[3/4] Signing APK with apksigner..."
if (-not $KeystorePath) {
    if (-not $AllowDebugKeystore) {
        throw "No keystore supplied. Set ANDROID_KEYSTORE_PATH / ANDROID_KEY_ALIAS / ANDROID_KEYSTORE_PASSWORD (or pass -AllowDebugKeystore for an ephemeral local debug keystore)."
    }
    $KeystorePath = Join-Path $buildDir "debug-ephemeral.jks"
    $KeyAlias = "debug"
    $KeyPass = "android-debug-only"
    Write-Warning "Generating ephemeral local debug keystore at $KeystorePath (NOT for production releases)."
    & keytool -genkeypair -noprompt -keystore $KeystorePath -storepass $KeyPass -keypass $KeyPass -alias $KeyAlias -keyalg RSA -keysize 2048 -validity 30 -dname "CN=Jianqiao Debug, O=AI-BBM, C=CN"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
} else {
    if (-not (Test-Path $KeystorePath)) {
        throw "Keystore file not found: $KeystorePath"
    }
    if (-not $KeyAlias -or -not $KeyPass) {
        throw "When -KeystorePath is provided, -KeyAlias and -KeyPass (or ANDROID_KEY_ALIAS / ANDROID_KEYSTORE_PASSWORD) are required."
    }
}

$outDir = Split-Path -Parent $OutApk
if ($outDir) {
    New-Item -ItemType Directory -Force -Path $outDir | Out-Null
}

& $apksigner sign --ks $KeystorePath --ks-key-alias $KeyAlias --ks-pass "pass:$KeyPass" --key-pass "pass:$KeyPass" --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --out $OutApk $alignedApk
if ($LASTEXITCODE -ne 0) { throw "apksigner sign failed" }

& $apksigner verify --verbose $OutApk
if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed" }

Write-Host "[4/4] Extracting version metadata and writing android-version.json..."
$gradleFile = Get-Content -Path (Join-Path $projDir "app\build.gradle.kts") -Raw -Encoding UTF8
$vcMatch = [regex]::Match($gradleFile, 'versionCode\s*=\s*(\d+)')
$vnMatch = [regex]::Match($gradleFile, 'versionName\s*=\s*"([^"]+)"')
if (-not $vcMatch.Success -or -not $vnMatch.Success) {
    throw "Could not parse versionCode / versionName from android/app/build.gradle.kts"
}
$versionCode = [int]$vcMatch.Groups[1].Value
$versionName = $vnMatch.Groups[1].Value

if (-not $DownloadUrl) {
    $DownloadUrl = "https://github.com/AI-BBM/jianqiao/releases/download/v$versionName/jianqiao-android.apk"
}

$sha256 = (Get-FileHash -Path $OutApk -Algorithm SHA256).Hash.ToLowerInvariant()
if (-not $ManifestOut) {
    $ManifestOut = Join-Path $buildDir "android-version.json"
}
$meta = [ordered]@{
    version_code       = $versionCode
    version_name       = $versionName
    download_url       = $DownloadUrl
    sha256             = $sha256
    release_notes      = $ReleaseNotes
    min_supported_code = $MinSupportedCode
}
$metaJson = $meta | ConvertTo-Json -Depth 4
[System.IO.File]::WriteAllText($ManifestOut, $metaJson + "`n", (New-Object System.Text.UTF8Encoding($false)))

Write-Host "APK SHA-256 : $sha256"
Write-Host "Version     : v$versionName (code $versionCode)"
Write-Host "Manifest    : $ManifestOut"
Get-Item $OutApk | Select-Object FullName, Length, LastWriteTime
