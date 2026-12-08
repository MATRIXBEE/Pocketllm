# Build the existing project on Windows using the checked-in Gradle wrapper.
[CmdletBinding()]
param(
    [string]$SdkRoot = "$env:LOCALAPPDATA\Android\Sdk",
    [string]$JdkRoot
)

$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
    if (!$JdkRoot) {
        $java = (Get-Command java.exe -ErrorAction Stop).Source
        $JdkRoot = Split-Path (Split-Path $java -Parent) -Parent
    }
    if (!(Test-Path "$JdkRoot\bin\javac.exe")) { throw "JDK not found: $JdkRoot" }
    $release = Get-Content "$JdkRoot\release" -Raw
    if ($release -notmatch 'JAVA_VERSION="17\.') { throw 'This project requires JDK 17. Pass -JdkRoot with its installation path.' }
    foreach ($part in @('platforms\android-35', 'build-tools\35.0.0', 'ndk\27.2.12479018', 'cmake\3.22.1')) {
        if (!(Test-Path (Join-Path $SdkRoot $part))) { throw "Required Android SDK component missing: $part in $SdkRoot" }
    }
    $env:JAVA_HOME = $JdkRoot
    $env:ANDROID_HOME = $SdkRoot
    $env:GRADLE_USER_HOME = Join-Path $root '.local-build\gradle'
    # local.properties is intentionally ignored by Git.
    [IO.File]::WriteAllText((Join-Path $root 'local.properties'), "sdk.dir=$($SdkRoot.Replace('\', '/'))`n")

    $pin = @{}
    Get-Content llama.cpp.pin | ForEach-Object {
        if ($_ -match '^(LLAMA_CPP_\w+)=(.+)$') { $pin[$Matches[1]] = $Matches[2].Trim() }
    }
    $llama = 'app/src/main/cpp/third_party/llama.cpp'
    if (!(Test-Path $llama)) {
        & git clone --depth 1 --branch $pin.LLAMA_CPP_TAG $pin.LLAMA_CPP_REPO $llama
        if ($LASTEXITCODE -ne 0) { throw 'Could not fetch llama.cpp' }
    }
    $actual = & git -C $llama rev-parse HEAD
    if ($LASTEXITCODE -ne 0 -or $actual -ne $pin.LLAMA_CPP_COMMIT) {
        throw "llama.cpp revision mismatch: expected $($pin.LLAMA_CPP_COMMIT), found $actual. Existing source was preserved."
    }
    & .\gradlew.bat help :app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --stacktrace --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed with exit code $LASTEXITCODE" }
    $apk = Get-Item 'app/build/outputs/apk/debug/app-debug.apk'
    Write-Output "APK: $($apk.FullName)"
    Write-Output "Bytes: $($apk.Length)"
    Get-FileHash $apk.FullName -Algorithm SHA256
} finally {
    Pop-Location
}
