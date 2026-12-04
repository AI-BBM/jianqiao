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
$genDir = Join-Path $buildDir "gen"
$classesDir = Join-Path $buildDir "classes"
$dexDir = Join-Path $buildDir "dex"
if (-not $OutApk) {
    $OutApk = Join-Path $buildDir "jianqiao-android.apk"
}

$btDir = Join-Path $SdkRoot "build-tools\$BuildToolsVersion"
$androidJar = Join-Path $SdkRoot "platforms\$PlatformVersion\android.jar"
$aapt2 = Join-Path $btDir "aapt2.exe"
$d8 = Join-Path $btDir "d8.bat"
$zipalign = Join-Path $btDir "zipalign.exe"
$apksigner = Join-Path $btDir "apksigner.bat"

foreach ($req in @($androidJar, $aapt2, $d8, $zipalign, $apksigner)) {
    if (-not (Test-Path $req)) {
        throw "Required Android SDK tool not found: $req"
    }
}

if (Test-Path $buildDir) {
    Remove-Item -Recurse -Force $buildDir
}
New-Item -ItemType Directory -Force -Path $genDir, $classesDir, $dexDir | Out-Null

Write-Host "[1/6] Compiling resources with aapt2..."
$resZip = Join-Path $buildDir "res.zip"
& $aapt2 compile --dir (Join-Path $projDir "res") -o $resZip
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "[2/6] Linking resources and generating R.java..."
$unsignedApk = Join-Path $buildDir "unsigned.apk"
& $aapt2 link -o $unsignedApk --manifest (Join-Path $projDir "AndroidManifest.xml") -I $androidJar --java $genDir --auto-add-overlay $resZip
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "[3/6] Compiling Java sources..."
$javaFiles = @(
    Get-ChildItem -Path (Join-Path $projDir "src") -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName
    Get-ChildItem -Path $genDir -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName
)
& javac -encoding UTF-8 -source 8 -target 8 -g:lines,source -Xlint:-options -classpath $androidJar -d $classesDir @javaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "[4/6] Dexing with d8..."
$classesJar = Join-Path $buildDir "classes.jar"
& jar cf $classesJar -C $classesDir .
if ($LASTEXITCODE -ne 0) { throw "jar failed" }
& $d8 --release --min-api 26 --lib $androidJar --output $dexDir $classesJar
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "[5/6] Packaging classes.dex and zipaligning..."
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($unsignedApk, [System.IO.Compression.ZipArchiveMode]::Update)
try {
    foreach ($dex in Get-ChildItem -Path $dexDir -Filter "*.dex") {
        $existing = $zip.GetEntry($dex.Name)
        if ($existing) { $existing.Delete() }
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $dex.FullName, $dex.Name, [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
    }
} finally {
    $zip.Dispose()
}

$alignedApk = Join-Path $buildDir "aligned.apk"
& $zipalign -f -p 4 $unsignedApk $alignedApk
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "[6/6] Signing APK with apksigner..."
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

# Extract versionCode / versionName from AndroidManifest.xml and compute SHA-256 manifest
[xml]$manifestXml = Get-Content -Path (Join-Path $projDir "AndroidManifest.xml") -Raw -Encoding UTF8
$manifestNode = $manifestXml.SelectSingleNode("/manifest")
$versionCode = [int]$manifestNode.GetAttribute("versionCode", "http://schemas.android.com/apk/res/android")
$versionName = $manifestNode.GetAttribute("versionName", "http://schemas.android.com/apk/res/android")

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
