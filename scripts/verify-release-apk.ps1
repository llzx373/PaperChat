<#
.SYNOPSIS
    Verify that a public Release APK contains no API keys and is not Debug-signed.

.DESCRIPTION
    Scans classes*.dex, AndroidManifest.xml and resources.arsc for:
      - every non-empty value in the repo .env file (exact match, UTF-8 and UTF-16)
      - common API key / private key patterns
    Then optionally verifies the signing certificate with apksigner.

    Key values are never printed. Findings only show the APK entry and the key name/pattern.

.PARAMETER ApkPath
    Path to the APK to verify.

.PARAMETER EnvFile
    Optional .env path. Defaults to <repo>/.env.

.PARAMETER AllowDebugSigning
    Do not fail when the APK is signed with the Android Debug certificate.
    Use only for local RC verification, never for a public release.

.PARAMETER SkipSignerCheck
    Skip apksigner verification entirely.

.EXAMPLE
    .\scripts\verify-release-apk.ps1 -ApkPath app\build\outputs\apk\release\PaperChat-0.4.0-31-release.apk
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$ApkPath,

    [string]$EnvFile = "",

    [switch]$AllowDebugSigning,

    [switch]$SkipSignerCheck
)

$ErrorActionPreference = 'Stop'

Add-Type -AssemblyName System.IO.Compression.FileSystem

if (-not (Test-Path -LiteralPath $ApkPath)) {
    throw "APK not found: $ApkPath"
}
$apk = (Resolve-Path -LiteralPath $ApkPath).Path
$repoRoot = Split-Path -Parent $PSScriptRoot

if ([string]::IsNullOrWhiteSpace($EnvFile)) {
    $EnvFile = Join-Path $repoRoot '.env'
}

$secrets = @()
if (Test-Path -LiteralPath $EnvFile) {
    Get-Content -LiteralPath $EnvFile | ForEach-Object {
        if ($_ -match '^\s*([A-Za-z0-9_]+)\s*=\s*(.*)$') {
            $name = $matches[1]
            $value = $matches[2].Trim().Trim('"').Trim("'")
            if ($value.Length -ge 8) {
                $secrets += [pscustomobject]@{ Name = $name; Value = $value }
            }
        }
    }
    Write-Output "Loaded $($secrets.Count) non-empty values from $EnvFile for exact matching."
} else {
    Write-Warning "No .env found at $EnvFile; exact-value matching skipped, pattern scan still runs."
}

$patterns = @(
    @{ Label = 'sk- token'; Regex = '(?<![A-Za-z0-9])sk-[A-Za-z0-9_-]{20,}' },
    @{ Label = 'Google API key'; Regex = 'AIza[0-9A-Za-z_-]{35}' },
    @{ Label = 'AWS access key'; Regex = '(?:AKIA|ASIA)[0-9A-Z]{16}' },
    @{ Label = 'GitHub token'; Regex = '(?:ghp_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,})' },
    @{ Label = 'HuggingFace token'; Regex = '(?<![A-Za-z0-9])hf_[A-Za-z0-9]{30,}(?![A-Za-z0-9])' },
    @{ Label = 'Cloud access key'; Regex = '(?:LTAI[A-Za-z0-9]{12,}|AKID[A-Za-z0-9]{30,}|AKLT[A-Za-z0-9_-]{10,})' },
    @{ Label = 'private key'; Regex = '-----BEGIN [A-Z ]*PRIVATE KEY-----' }
)

# Only scan entries that carry build-time strings. Native .so files are skipped because
# third-party binaries can contain false positives such as "task-event".
$entryFilter = '^(classes.*\.dex|AndroidManifest\.xml|resources\.arsc|assets/.*\.(json|txt|js|html|css))$'
$findings = New-Object System.Collections.Generic.List[string]

$zip = [System.IO.Compression.ZipFile]::OpenRead($apk)
try {
    foreach ($entry in $zip.Entries) {
        if ($entry.Length -eq 0 -or $entry.Length -gt 64MB) { continue }
        if ($entry.FullName -notmatch $entryFilter) { continue }

        $stream = $entry.Open()
        $memory = New-Object System.IO.MemoryStream
        try {
            $stream.CopyTo($memory)
            $bytes = $memory.ToArray()
        } finally {
            $stream.Dispose()
            $memory.Dispose()
        }

        $latin = [System.Text.Encoding]::GetEncoding(28591).GetString($bytes)
        $evenLength = $bytes.Length - ($bytes.Length % 2)
        if ($evenLength -gt 0) {
            $utf16 = [System.Text.Encoding]::Unicode.GetString($bytes, 0, $evenLength)
        } else {
            $utf16 = ""
        }

        foreach ($secret in $secrets) {
            if ($latin.Contains($secret.Value) -or $utf16.Contains($secret.Value)) {
                $findings.Add("$($entry.FullName): $($secret.Name)") | Out-Null
            }
        }

        foreach ($pattern in $patterns) {
            if ($latin -cmatch $pattern.Regex -or $utf16 -cmatch $pattern.Regex) {
                $findings.Add("$($entry.FullName): $($pattern.Label)") | Out-Null
            }
        }
    }
} finally {
    $zip.Dispose()
}

if (-not $SkipSignerCheck) {
    $apksigner = $null

    if (-not [string]::IsNullOrWhiteSpace($env:APKSIGNER_PATH) -and (Test-Path -LiteralPath $env:APKSIGNER_PATH)) {
        $apksigner = $env:APKSIGNER_PATH
    }

    if (-not $apksigner) {
        $command = Get-Command apksigner -ErrorAction SilentlyContinue
        if ($command) { $apksigner = $command.Source }
    }
    if (-not $apksigner) {
        $command = Get-Command apksigner.bat -ErrorAction SilentlyContinue
        if ($command) { $apksigner = $command.Source }
    }

    if (-not $apksigner) {
        $sdkCandidates = @(@($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT) | Where-Object { -not [string]::IsNullOrWhiteSpace($_) })
        $localProperties = Join-Path $repoRoot 'local.properties'
        if (Test-Path -LiteralPath $localProperties) {
            $sdkLine = Get-Content -LiteralPath $localProperties | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
            if ($sdkLine) {
                $sdkDir = $sdkLine -replace '^sdk\.dir=', ''
                $sdkDir = $sdkDir -replace '\\:', ':' -replace '\\\\', '\'
                if (-not [string]::IsNullOrWhiteSpace($sdkDir)) { $sdkCandidates += $sdkDir }
            }
        }

        foreach ($sdkDir in $sdkCandidates) {
            $buildTools = Join-Path $sdkDir 'build-tools'
            if (-not (Test-Path -LiteralPath $buildTools)) { continue }
            $candidate = Get-ChildItem -LiteralPath $buildTools -Recurse -File -ErrorAction SilentlyContinue |
                Where-Object { $_.Name -eq 'apksigner' -or $_.Name -eq 'apksigner.bat' } |
                Sort-Object FullName -Descending |
                Select-Object -First 1
            if ($candidate) {
                $apksigner = $candidate.FullName
                break
            }
        }
    }

    if ($apksigner) {
        $signerOutput = & $apksigner verify --print-certs $apk 2>&1
        if ($LASTEXITCODE -ne 0) {
            $findings.Add('APK signature verification failed (unsigned or malformed)') | Out-Null
        } elseif (($signerOutput -join "`n") -match 'CN=Android Debug' -and -not $AllowDebugSigning) {
            $findings.Add('APK is signed with the Android Debug certificate') | Out-Null
        }
    } else {
        Write-Warning 'apksigner not found; signing check skipped.'
    }
}

$uniqueFindings = @($findings | Sort-Object -Unique)
if ($uniqueFindings.Count -gt 0) {
    Write-Output 'FAIL: release APK is not safe to publish:'
    foreach ($finding in $uniqueFindings) {
        Write-Output " - $finding"
    }
    exit 1
}

Write-Output 'OK: no embedded API keys or forbidden signing detected.'
