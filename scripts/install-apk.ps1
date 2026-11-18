<#
.SYNOPSIS
    通过 adb 安装 APK，并自动确认小米 / HyperOS 的 USB 安装弹窗。

.DESCRIPTION
    在小米 / HyperOS 上执行 adb install 时，系统会弹出安全中心的「USB安装提示」，
    需要手动点击「继续安装」，否则会在倒计时结束后按用户取消处理。

    本脚本在 adb install 运行期间轮询设备 UI 层级，识别该确认页并自动点击
    「继续安装」；如后续还有安装器确认按钮，也会一并处理。非小米设备或
    无需确认的安装不受影响。

.PARAMETER Apk
    APK 路径。

.PARAMETER Serial
    设备序列号。连接了多台设备时必须指定。

.PARAMETER TimeoutSeconds
    安装超时时间（秒），默认 300。

.PARAMETER Adb
    adb 可执行文件，默认从 PATH 中查找。

.EXAMPLE
    .\scripts\install-apk.ps1 app\build\outputs\apk\debug\PaperChat-0.4.0-23-debug.apk

.EXAMPLE
    .\scripts\install-apk.ps1 -Serial 25053RP5CC -Apk app\build\outputs\apk\debug\PaperChat-0.4.0-23-debug.apk
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true, Position = 0)]
    [string]$Apk,

    [string]$Serial,

    [int]$TimeoutSeconds = 300,

    [string]$Adb = 'adb'
)

$ErrorActionPreference = 'Stop'

# adb 输出为 UTF-8；Windows PowerShell 5.1 默认按控制台代码页解码，先统一。
$utf8 = New-Object System.Text.UTF8Encoding($false)
try { [Console]::OutputEncoding = $utf8 } catch { }
$OutputEncoding = $utf8

$apkPath = (Resolve-Path -LiteralPath $Apk -ErrorAction Stop).Path
if (-not (Test-Path -LiteralPath $apkPath -PathType Leaf)) {
    throw "APK 不存在：$Apk"
}

$deviceArgs = @()
if ($Serial) {
    $deviceArgs += @('-s', $Serial)
}

$state = (& $Adb @deviceArgs get-state 2>&1) -join ''
if ($LASTEXITCODE -ne 0 -or $state.Trim() -ne 'device') {
    throw "设备未就绪（adb get-state: $($state.Trim())）。请连接手机并允许 USB 调试；多台设备时用 -Serial 指定。"
}

$installerPackages = @(
    'com.miui.securitycenter',
    'com.miui.packageinstaller',
    'com.android.packageinstaller',
    'com.google.android.packageinstaller',
    'com.android.permissioncontroller'
)

$positiveLabels = @(
    '继续安装', '继续', '安装', '确定', '允许', '仍然安装', '完成',
    'Continue installation', 'Continue', 'Install', 'Install anyway', 'Allow', 'OK', 'Done'
)

$negativeLabels = @(
    '取消', '拒绝', '暂不', '稍后',
    'Cancel', 'Deny', 'Not now'
)

function Test-NegativeLabel([string]$Text) {
    if ([string]::IsNullOrWhiteSpace($Text)) { return $false }
    $value = $Text.Trim()
    foreach ($label in $negativeLabels) {
        if ($value.IndexOf($label, [StringComparison]::OrdinalIgnoreCase) -ge 0) { return $true }
    }
    return $false
}

function Test-PositiveLabel([string]$Text) {
    if ([string]::IsNullOrWhiteSpace($Text)) { return $false }
    $value = $Text.Trim()
    if (Test-NegativeLabel $value) { return $false }
    foreach ($label in $positiveLabels) {
        if ($value.Equals($label, [StringComparison]::OrdinalIgnoreCase)) { return $true }
        if ($value.StartsWith($label, [StringComparison]::OrdinalIgnoreCase)) { return $true }
    }
    return $false
}

function Get-UiDocument {
    $raw = & $Adb @deviceArgs shell "uiautomator dump /sdcard/paperchat_install_ui.xml >/dev/null 2>&1; cat /sdcard/paperchat_install_ui.xml" 2>$null
    if ($LASTEXITCODE -ne 0 -or -not $raw) { return $null }
    $text = ($raw -join "`n").Trim()
    if ($text.IndexOf('<hierarchy', [StringComparison]::Ordinal) -lt 0) { return $null }
    try { return [xml]$text } catch { return $null }
}

$stdoutFile = Join-Path ([IO.Path]::GetTempPath()) ("paperchat-adb-install-{0}.out" -f [guid]::NewGuid())
$stderrFile = Join-Path ([IO.Path]::GetTempPath()) ("paperchat-adb-install-{0}.err" -f [guid]::NewGuid())

$argList = @()
if ($Serial) {
    $argList += @('-s', $Serial)
}
$argList += @('install', '-r', "`"$apkPath`"")

Write-Host "正在安装 $([IO.Path]::GetFileName($apkPath)) ..."

$proc = Start-Process -FilePath $Adb -ArgumentList $argList -NoNewWindow -PassThru `
    -RedirectStandardOutput $stdoutFile -RedirectStandardError $stderrFile

$deadline = (Get-Date).AddSeconds($TimeoutSeconds)
$lastSignature = $null
$lastClickAt = [DateTime]::MinValue
$clickCounts = @{}

try {
    while (-not $proc.HasExited) {
        if ((Get-Date) -gt $deadline) {
            throw "安装超时（${TimeoutSeconds}s）。"
        }

        $doc = Get-UiDocument
        if ($null -ne $doc) {
            $target = $null
            $miuiPrompt = $doc.SelectSingleNode('//node[@resource-id="com.miui.securitycenter:id/do_not_ask_checkbox"]')

            if ($null -ne $miuiPrompt) {
                # 小米安全中心「USB安装提示」：button2 为「继续安装」。
                $target = $doc.SelectSingleNode('//node[@resource-id="android:id/button2" and @clickable="true"]')
            }

            if ($null -eq $target) {
                foreach ($node in $doc.SelectNodes('//node[@clickable="true"]')) {
                    $package = [string]$node.package
                    if ($installerPackages -notcontains $package) { continue }
                    $label = [string]$node.text
                    if ([string]::IsNullOrWhiteSpace($label)) { $label = [string]$node.'content-desc' }
                    if (Test-PositiveLabel $label) {
                        $target = $node
                        break
                    }
                }
            }

            if ($null -ne $target) {
                $label = [string]$target.text
                if ([string]::IsNullOrWhiteSpace($label)) { $label = [string]$target.'content-desc' }
                if ([string]::IsNullOrWhiteSpace($label)) { $label = [string]$target.'resource-id' }

                $bounds = [string]$target.bounds
                $numbers = [regex]::Matches($bounds, '\d+')
                if ($numbers.Count -eq 4) {
                    $signature = '{0}|{1}|{2}' -f $target.package, $label, $bounds
                    $count = 0
                    if ($clickCounts.ContainsKey($signature)) { $count = $clickCounts[$signature] }
                    $sinceLastClick = ((Get-Date) - $lastClickAt).TotalMilliseconds

                    if ($count -lt 3 -and ($signature -ne $lastSignature -or $sinceLastClick -gt 1200)) {
                        $x = [int](([int]$numbers[0].Value + [int]$numbers[2].Value) / 2)
                        $y = [int](([int]$numbers[1].Value + [int]$numbers[3].Value) / 2)
                        & $Adb @deviceArgs shell input tap $x $y | Out-Null
                        $clickCounts[$signature] = $count + 1
                        $lastSignature = $signature
                        $lastClickAt = Get-Date
                        Write-Host ("检测到安装确认页，已点击「{0}」({1},{2})" -f $label, $x, $y)
                        Start-Sleep -Milliseconds 500
                        continue
                    }
                }
            }
        }

        Start-Sleep -Milliseconds 250
    }
}
finally {
    if (-not $proc.HasExited) {
        try { $proc.Kill() } catch { }
    }
    & $Adb @deviceArgs shell rm -f /sdcard/paperchat_install_ui.xml 2>$null | Out-Null
}

$proc.WaitForExit()
$exitCode = [int]$proc.ExitCode

$stdout = ''
$stderr = ''
if (Test-Path -LiteralPath $stdoutFile) {
    $stdout = Get-Content -Raw -Encoding UTF8 -LiteralPath $stdoutFile
    Remove-Item -LiteralPath $stdoutFile -Force -ErrorAction SilentlyContinue
}
if (Test-Path -LiteralPath $stderrFile) {
    $stderr = Get-Content -Raw -Encoding UTF8 -LiteralPath $stderrFile
    Remove-Item -LiteralPath $stderrFile -Force -ErrorAction SilentlyContinue
}

$output = (($stdout + "`n" + $stderr).Trim())
if ($exitCode -eq 0) {
    Write-Host '安装完成。'
    if ($output) { Write-Host $output }
    exit 0
}

[Console]::Error.WriteLine("安装失败（exit $exitCode）")
if ($output) { [Console]::Error.WriteLine($output) }
exit $exitCode
