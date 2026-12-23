param(
    [switch]$Release,
    [string]$StorePass = $env:KEYSTORE_PASS,
    [string]$KeyAlias = $(if ($env:KEY_ALIAS) { $env:KEY_ALIAS } else { "release" }),
    [string]$KeyPass = $env:KEY_PASS
)

$ErrorActionPreference = "Stop"

$SdkDir = if ($env:ANDROID_HOME -and (Test-Path "$env:ANDROID_HOME\platforms\android-35\android.jar")) {
    $env:ANDROID_HOME
} else {
    "D:\Flutter"
}

$AndroidJar = "$SdkDir\platforms\android-35\android.jar"
$BuildTools = "$SdkDir\build-tools\35.0.0"
$Aapt2 = "$BuildTools\aapt2.exe"
$D8 = "$BuildTools\d8.bat"
$ZipAlign = "$BuildTools\zipalign.exe"
$ApkSigner = "$BuildTools\apksigner.bat"

$Root = $PSScriptRoot
$BundleTool = "$Root\tools\bundletool-all.jar"
$BuildDir = "$Root\build"
$GenDir = "$BuildDir\gen"
$ClassesDir = "$BuildDir\classes"
$DexDir = "$BuildDir\dex"
$AabBaseDir = "$BuildDir\aab_base"

if (Test-Path $BuildDir) {
    Remove-Item -Recurse -Force $BuildDir
}
New-Item -ItemType Directory -Force -Path $GenDir, $ClassesDir, $DexDir, "$AabBaseDir\manifest", "$AabBaseDir\dex" | Out-Null

Write-Host "[1/8] Compiling resources with aapt2..."
& $Aapt2 compile --dir "$Root\app\src\main\res" -o "$BuildDir\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "[2/8] Linking resources and manifest (APK + proto AAB)..."
& $Aapt2 link `
    --manifest "$Root\app\src\main\AndroidManifest.xml" `
    -I $AndroidJar `
    --java $GenDir `
    --min-sdk-version 33 `
    --target-sdk-version 35 `
    -o "$BuildDir\app-unaligned.apk" `
    "$BuildDir\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link (apk) failed" }

& $Aapt2 link `
    --proto-format `
    --manifest "$Root\app\src\main\AndroidManifest.xml" `
    -I $AndroidJar `
    --min-sdk-version 33 `
    --target-sdk-version 35 `
    -o "$BuildDir\base-proto.apk" `
    "$BuildDir\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link (proto) failed" }

Write-Host "[3/8] Compiling Java sources..."
$JavaFiles = @(
    Get-ChildItem -Recurse "$Root\app\src\main\java" -Filter "*.java" | Select-Object -ExpandProperty FullName
    Get-ChildItem -Recurse $GenDir -Filter "*.java" | Select-Object -ExpandProperty FullName
)
& javac --release 11 -encoding UTF-8 -classpath $AndroidJar -d $ClassesDir @JavaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "[4/8] Converting bytecode to DEX with d8..."
$ClassFiles = Get-ChildItem -Recurse $ClassesDir -Filter "*.class" | Select-Object -ExpandProperty FullName
$D8Args = @("--min-api", "33", "--lib", $AndroidJar, "--output", $DexDir)
if ($Release) {
    $D8Args += "--release"
}
& $D8 @D8Args @ClassFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "[5/8] Packaging and aligning APK..."
& jar uf "$BuildDir\app-unaligned.apk" -C $DexDir classes.dex
if ($LASTEXITCODE -ne 0) { throw "jar uf failed" }

& $ZipAlign -f -p 4 "$BuildDir\app-unaligned.apk" "$BuildDir\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

if ($Release) {
    $Keystore = "$Root\release.keystore"
    if (-not (Test-Path $Keystore)) {
        throw "release.keystore not found at $Keystore"
    }
    if (-not $StorePass) {
        throw "Please provide -StorePass (or set KEYSTORE_PASS) for release.keystore"
    }
    if (-not $KeyPass) {
        $KeyPass = $StorePass
    }
    $OutApk = "$BuildDir\LanguageChange-release.apk"
    $OutAab = "$BuildDir\LanguageChange-release.aab"
    $SignStorePass = $StorePass
    $SignKeyAlias = $KeyAlias
    $SignKeyPass = $KeyPass
} else {
    $Keystore = "$Root\debug.keystore"
    if (-not (Test-Path $Keystore)) {
        & keytool -genkeypair -v `
            -keystore $Keystore `
            -storepass android `
            -alias androiddebugkey `
            -keypass android `
            -keyalg RSA `
            -keysize 2048 `
            -validity 10000 `
            -dname "CN=Android Debug,O=Android,C=US" | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
    }
    $OutApk = "$BuildDir\LanguageChange-debug.apk"
    $OutAab = "$BuildDir\LanguageChange-debug.aab"
    $SignStorePass = "android"
    $SignKeyAlias = "androiddebugkey"
    $SignKeyPass = "android"
}

Write-Host "[6/8] Signing APK..."
& $ApkSigner sign `
    --ks $Keystore `
    --ks-pass "pass:$SignStorePass" `
    --ks-key-alias $SignKeyAlias `
    --key-pass "pass:$SignKeyPass" `
    --out $OutApk `
    "$BuildDir\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

if (Test-Path $BundleTool) {
    Write-Host "[7/8] Building AAB with bundletool..."
    Push-Location $AabBaseDir
    & jar xf "$BuildDir\base-proto.apk"
    Pop-Location
    if ($LASTEXITCODE -ne 0) { throw "jar xf base-proto.apk failed" }

    Move-Item -Force "$AabBaseDir\AndroidManifest.xml" "$AabBaseDir\manifest\AndroidManifest.xml"
    Copy-Item -Force "$DexDir\classes.dex" "$AabBaseDir\dex\classes.dex"

    & jar cMf "$BuildDir\base.zip" -C $AabBaseDir .
    if ($LASTEXITCODE -ne 0) { throw "jar cMf base.zip failed" }

    & java -jar $BundleTool build-bundle --modules="$BuildDir\base.zip" --output="$OutAab"
    if ($LASTEXITCODE -ne 0) { throw "bundletool build-bundle failed" }

    Write-Host "[8/8] Signing and validating AAB..."
    & jarsigner -keystore $Keystore -storepass $SignStorePass -keypass $SignKeyPass "$OutAab" $SignKeyAlias | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "jarsigner failed" }

    & java -jar $BundleTool validate --bundle="$OutAab"
    if ($LASTEXITCODE -ne 0) { throw "bundletool validate failed" }

    Write-Host "Build succeeded:"
    Write-Host "  APK: $OutApk"
    Write-Host "  AAB: $OutAab"
} else {
    Write-Host "Build succeeded (bundletool not found, skipped AAB): $OutApk"
}
