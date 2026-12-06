# Builds and checks the Android app in Docker (no Java or Android SDK on Windows).
#
#   android\build.ps1 test      unit tests: the wire against tools/interop/vectors.json, the answer rules
#   android\build.ps1 screens   the 13 demo screens as PNGs in android\out\screens
#   android\build.ps1 apk       debug and release APKs in android\out\apk
#   android\build.ps1 <gradle tasks…>
#
# The release APK is signed when ~/.mailpilot/glance-android/signing.properties exists (see README).
param([Parameter(ValueFromRemainingArguments = $true)] [string[]] $Tasks)

$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$image = 'glance-android'

docker image inspect $image *> $null
if ($LASTEXITCODE -ne 0) {
    docker build -t $image (Join-Path $PSScriptRoot 'docker')
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

if (-not $Tasks -or $Tasks.Count -eq 0) { $Tasks = @('test') }
$gradle = @()
foreach ($t in $Tasks) {
    switch ($t) {
        'test'    { $gradle += ':app:testDebugUnitTest' }
        'screens' { $gradle += ':app:recordRoborazziDebug' }
        'apk'     { $gradle += ':app:assembleDebug'; $gradle += ':app:assembleRelease' }
        default   { $gradle += $t }
    }
}

$slot = if ($env:GLANCE_SLOT) { $env:GLANCE_SLOT } else { 'main' }
$mounts = @('-v', "${repo}:/src", '-v', 'glance-gradle:/root/.gradle', '-v', "glance-work-${slot}:/work", '-e', "GLANCE_SLOT=${slot}")
$signing = Join-Path $HOME '.mailpilot\glance-android'
if (Test-Path (Join-Path $signing 'signing.properties')) {
    $mounts += @('-v', "${signing}:/signing:ro", '-e', 'GLANCE_SIGNING=/signing/signing.properties')
}

docker run --rm @mounts $image glance-build @gradle
exit $LASTEXITCODE
