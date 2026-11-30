param(
    [Parameter(Mandatory)] [ValidateSet('before', 'after')] [string] $Variant,
    [Parameter(Mandatory)] [string] $OutputDirectory,
    [string] $Device = 'emulator-5556',
    [string] $Sdk = $env:ANDROID_HOME
)

$ErrorActionPreference = 'Stop'
$package = 'com.klein.studentplanner'
$adb = Join-Path $Sdk 'platform-tools/adb.exe'
$cli = Join-Path $Sdk 'cmdline-tools/latest/bin/android.exe'
$output = (New-Item -ItemType Directory -Force -Path $OutputDirectory).FullName
$trace = Join-Path $output "$Variant.cpu.perfetto-trace"
$heap = Join-Path $output "$Variant.heap.hprof"
if ((Test-Path -LiteralPath $trace) -or (Test-Path -LiteralPath $heap)) {
    throw "Choose a fresh output directory for $Variant"
}

function Invoke-Device {
    & $adb -s $Device @args
    if ($LASTEXITCODE -ne 0) { throw "ADB failed: $($args -join ' ')" }
}

Invoke-Device shell am force-stop $package
$originalRotation = (Invoke-Device shell wm user-rotation | Out-String).Trim()
Invoke-Device shell wm user-rotation lock 0
$recording = $false
try {
    Invoke-Device shell am start -W -n "$package/.MainActivity"
    Start-Sleep -Seconds 2
    $appPid = (Invoke-Device shell pidof -s $package | Out-String).Trim()
    if ($appPid -notmatch '^\d+$') { throw 'Application PID not found' }
    & $cli --no-metrics "--sdk=$Sdk" profiler systemtrace start "--device=$Device" "--package=$package" --enable=cpu.sched,cpu.slices "--output=$trace"
    if ($LASTEXITCODE -ne 0) { throw 'Could not start CPU recording' }
    $recording = $true
    foreach ($rotation in @(1, 0, 1, 0)) {
        Invoke-Device shell wm user-rotation lock $rotation
        Start-Sleep -Seconds 2
    }
    & $cli --no-metrics "--sdk=$Sdk" profiler systemtrace stop "--device=$Device"
    if ($LASTEXITCODE -ne 0) { throw 'Could not export CPU recording' }
    $recording = $false

    $currentPid = (Invoke-Device shell pidof -s $package | Out-String).Trim()
    if ($currentPid -ne $appPid) { throw 'Process restarted during measurement' }
    $lifecycle = @(Invoke-Device logcat -d --pid $appPid -v brief -s 'PlannerActivity:I' 'PlannerProfileDemo:I')
    $lifecycle | Set-Content -Encoding utf8 -LiteralPath (Join-Path $output "$Variant.lifecycle.txt")
    if (@($lifecycle -match 'PlannerActivity.*onDestroy changingConfiguration=true').Count -ne 4) {
        throw 'Expected four configuration changes in the original process'
    }

    & $cli --no-metrics "--sdk=$Sdk" profiler heapdump capture "--device=$Device" "--process=$package" --gc "--output=$heap"
    if ($LASTEXITCODE -ne 0) { throw 'Could not export heap dump' }
    Get-Item -LiteralPath $trace, $heap | Select-Object Name, Length
} finally {
    if ($recording) { & $cli --no-metrics "--sdk=$Sdk" profiler session terminate }
    if ($originalRotation -match '^lock\s+(\d)$') {
        Invoke-Device shell wm user-rotation lock $Matches[1]
    } else {
        Invoke-Device shell wm user-rotation free
    }
}
