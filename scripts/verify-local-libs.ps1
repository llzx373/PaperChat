<#
.SYNOPSIS
    校验随仓库提交的本地二进制依赖（app/libs 下的 AAR）的 SHA-256。

.DESCRIPTION
    读取 app/libs/README.md 依赖清单中记录的 SHA-256，对清单里的每个文件重新计算并比对。

    退出码：
      0  全部一致。
      1  文件缺失，或哈希不匹配（会打印期望值与实际值）。
      2  清单缺失、清单中没有有效条目，或条目缺少合法的 64 位十六进制校验和。

    清单里记录的是「本机实测」校验和，用于发现文件被意外改动或替换；
    它不能证明二进制由上游发布者产出，来源信息请看 app/libs/README.md。

.PARAMETER Manifest
    依赖清单路径，默认 app/libs/README.md。
    相对路径按仓库根目录解析；清单中记录的文件名按清单所在目录解析。

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File .\scripts\verify-local-libs.ps1

.NOTES
    兼容 Windows PowerShell 5.1 与 PowerShell 7。
#>
[CmdletBinding()]
param(
    [string]$Manifest = 'app/libs/README.md'
)

$ErrorActionPreference = 'Stop'

# 中文输出在 Windows PowerShell 5.1 下需要显式指定 UTF-8，避免乱码。
$utf8 = New-Object System.Text.UTF8Encoding($false)
try { [Console]::OutputEncoding = $utf8 } catch { }
$OutputEncoding = $utf8

$tick = [char]96
$fileNamePattern = '^[A-Za-z0-9][A-Za-z0-9._-]*\.(aar|jar)$'
$hashPattern = '^[0-9A-Fa-f]{64}$'

function Resolve-RepoRelativePath {
    param(
        [string]$Path,
        [string]$Base
    )

    if ([System.IO.Path]::IsPathRooted($Path)) {
        return $Path
    }
    return (Join-Path $Base $Path)
}

# 解析清单里的 Markdown 表格行：首格是文件名，任意一格是 64 位十六进制校验和。
function Get-LocalLibEntries {
    param([string]$Path)

    $entries = New-Object System.Collections.ArrayList
    $invalid = New-Object System.Collections.ArrayList

    foreach ($line in (Get-Content -LiteralPath $Path -Encoding UTF8)) {
        $trimmed = $line.Trim()
        if (-not $trimmed.StartsWith('|')) { continue }

        $cells = @()
        foreach ($raw in $trimmed.Split('|')) {
            $cell = $raw.Replace([string]$tick, '').Trim()
            if ($cell.Length -gt 0) { $cells += $cell }
        }
        if ($cells.Count -lt 2) { continue }

        $fileName = $cells[0]
        if ($fileName -notmatch $fileNamePattern) { continue }

        $hash = $null
        for ($i = 1; $i -lt $cells.Count; $i++) {
            if ($cells[$i] -match $hashPattern) {
                $hash = $cells[$i].ToUpperInvariant()
                break
            }
        }

        if ($null -eq $hash) {
            [void]$invalid.Add($fileName)
            continue
        }

        [void]$entries.Add([pscustomobject]@{
            File   = $fileName
            Sha256 = $hash
        })
    }

    return [pscustomobject]@{
        Entries = $entries
        Invalid = $invalid
    }
}

$scriptDir = $PSScriptRoot
if (-not $scriptDir) {
    $scriptDir = (Get-Location).Path
}
$repoRoot = Split-Path -Parent $scriptDir
if (-not $repoRoot) {
    $repoRoot = $scriptDir
}

$manifestPath = Resolve-RepoRelativePath -Path $Manifest -Base $repoRoot
if (-not (Test-Path -LiteralPath $manifestPath -PathType Leaf)) {
    Write-Host ('错误：找不到依赖清单 {0}' -f $manifestPath) -ForegroundColor Red
    Write-Host '用法：powershell -ExecutionPolicy Bypass -File .\scripts\verify-local-libs.ps1'
    exit 2
}

$libDir = Split-Path -Parent $manifestPath
$parsed = Get-LocalLibEntries -Path $manifestPath

if ($parsed.Invalid.Count -gt 0) {
    foreach ($name in $parsed.Invalid) {
        Write-Host ('错误：清单条目 {0} 没有合法的 SHA-256（需要 64 位十六进制）' -f $name) -ForegroundColor Red
    }
    Write-Host ('清单：{0}' -f $manifestPath)
    exit 2
}

if ($parsed.Entries.Count -eq 0) {
    Write-Host ('错误：清单中没有可校验的条目（{0}）' -f $manifestPath) -ForegroundColor Red
    Write-Host '期望格式：| `文件.aar` | 版本 | 用途 | 引入方式 | `SHA256...` |'
    exit 2
}

$checked = 0
$failures = 0

foreach ($entry in $parsed.Entries) {
    $libPath = Join-Path $libDir $entry.File
    $checked++

    if (-not (Test-Path -LiteralPath $libPath -PathType Leaf)) {
        Write-Host ('[缺失] {0}' -f $entry.File) -ForegroundColor Red
        Write-Host ('       期望值：{0}' -f $entry.Sha256)
        Write-Host ('       路径：{0}' -f $libPath)
        $failures++
        continue
    }

    $actual = (Get-FileHash -LiteralPath $libPath -Algorithm SHA256).Hash.ToUpperInvariant()

    if ($actual -eq $entry.Sha256) {
        Write-Host ('[通过] {0}  {1}' -f $entry.File, $actual) -ForegroundColor Green
        continue
    }

    Write-Host ('[不匹配] {0}' -f $entry.File) -ForegroundColor Red
    Write-Host ('         期望值：{0}' -f $entry.Sha256)
    Write-Host ('         实际值：{0}' -f $actual)
    Write-Host ('         路径：{0}' -f $libPath)
    Write-Host '         若确实替换了二进制，请按 app/libs/README.md 的「更新 / 替换流程」重新计算并更新校验和。'
    $failures++
}

Write-Host ''
if ($failures -gt 0) {
    Write-Host ('校验失败：{0} 个文件中 {1} 个未通过。' -f $checked, $failures) -ForegroundColor Red
    exit 1
}

Write-Host ('校验通过：{0} 个本地二进制依赖的 SHA-256 与清单一致。' -f $checked) -ForegroundColor Green
exit 0
