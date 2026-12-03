# EduHub backend deploy script (OPS-07). Windows PowerShell 5.1 compatible.
# Messages are kept in English/ASCII on purpose: PS 5.1 reads BOM-less files as ANSI.
#
# Usage (one of -Jar / -Rollback / -Version):
#   .\deploy-backend.ps1 -Root D:\eduhub -Jar C:\path\eduhub-<sha12>.jar
#   .\deploy-backend.ps1 -Root D:\eduhub -Rollback
#   .\deploy-backend.ps1 -Root D:\eduhub -Version <sha12>
#
# Layout under -Root:
#   current.jar, current.txt, previous.txt, broken.txt, releases\eduhub-<ver>.jar,
#   config\application.properties, logs\, deploy-history.log
# The app is started by the scheduled task (see register-backend-task.ps1).
# Secrets come from env (DB_URL, DB_USERNAME, DB_PASSWORD, EDUHUB_JWT_SECRET); values are never logged.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Root,
    [string]$Jar,
    [switch]$Rollback,
    [string]$Version,
    [string]$TaskName = 'EduHubBackend',
    [string]$HealthUrl = 'http://localhost:8080/api/health',
    [int]$KeepReleases = 5
)

$ErrorActionPreference = 'Stop'

$modes = 0
if ($Jar) { $modes++ }
if ($Rollback) { $modes++ }
if ($Version) { $modes++ }
if ($modes -ne 1) { throw 'Specify exactly one of -Jar, -Rollback, -Version.' }
if ($Version -and $Version -notmatch '^[0-9A-Za-z._-]+$') { throw 'Invalid -Version.' }

$releases = Join-Path $Root 'releases'
$configDir = Join-Path $Root 'config'
$logsDir = Join-Path $Root 'logs'
$currentJar = Join-Path $Root 'current.jar'
$currentTxt = Join-Path $Root 'current.txt'
$previousTxt = Join-Path $Root 'previous.txt'
$brokenTxt = Join-Path $Root 'broken.txt'
$historyLog = Join-Path $Root 'deploy-history.log'

foreach ($d in @($Root, $releases, $configDir, $logsDir)) {
    if (-not (Test-Path $d)) { New-Item -ItemType Directory -Path $d | Out-Null }
}

function Write-History([string]$action, [string]$ver, [string]$result) {
    $line = ("{0}`t{1}`t{2}`t{3}" -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $action, $ver, $result)
    Add-Content -Path $historyLog -Value $line
    Write-Output $line
}

function Read-Ver([string]$path) {
    if (Test-Path $path) {
        $v = (Get-Content -Path $path -TotalCount 1)
        if ($v) { return $v.Trim() }
    }
    return ''
}

function Write-Config {
    # Write only the values present in env. Same names as application.yml placeholders.
    $names = @('DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'EDUHUB_JWT_SECRET')
    $lines = @()
    foreach ($n in $names) {
        $val = [Environment]::GetEnvironmentVariable($n)
        if ($val) {
            # escape for .properties: backslash, and newlines are not expected
            $esc = $val.Replace('\', '\\')
            $lines += ('{0}={1}' -f $n, $esc)
        }
    }
    if ($lines.Count -eq 0) {
        Write-Output 'config: no secrets in env, keeping existing application.properties'
        return
    }
    $path = Join-Path $configDir 'application.properties'
    $text = ($lines -join "`r`n") + "`r`n"
    [System.IO.File]::WriteAllText($path, $text, (New-Object System.Text.UTF8Encoding($false)))
    Write-Output ('config: wrote {0} keys to application.properties (values hidden)' -f $lines.Count)
}

function Stop-App {
    $task = Get-ScheduledTask -TaskName $TaskName -ErrorAction Stop
    if ($task.State -eq 'Running') { Stop-ScheduledTask -TaskName $TaskName }
    # wait for the task to leave Running and for java holding current.jar to exit
    $deadline = (Get-Date).AddSeconds(60)
    while ((Get-Date) -lt $deadline) {
        $state = (Get-ScheduledTask -TaskName $TaskName).State
        $procs = @(Get-WmiObject Win32_Process -Filter "Name='java.exe'" |
                Where-Object { $_.CommandLine -and $_.CommandLine.Contains($currentJar) })
        if ($state -ne 'Running' -and $procs.Count -eq 0) { return }
        # Stop-ScheduledTask may leave the child java running; end it explicitly
        foreach ($p in $procs) { Stop-Process -Id $p.ProcessId -Force -ErrorAction SilentlyContinue }
        Start-Sleep -Seconds 2
    }
    throw 'Timed out waiting for the application to stop.'
}

function Wait-Healthy {
    $deadline = (Get-Date).AddSeconds(90)
    while ((Get-Date) -lt $deadline) {
        try {
            $r = Invoke-WebRequest -Uri $HealthUrl -UseBasicParsing -TimeoutSec 5
            if ($r.StatusCode -eq 200 -and $r.Content -match 'UP') { return $true }
        } catch { }
        Start-Sleep -Seconds 3
    }
    return $false
}

# Swap current.jar to the given release, start, and report health.
function Switch-To([string]$ver) {
    $src = Join-Path $releases ('eduhub-{0}.jar' -f $ver)
    if (-not (Test-Path $src)) { throw ('Release not found: eduhub-{0}.jar' -f $ver) }
    Stop-App
    Copy-Item -Path $src -Destination $currentJar -Force
    Start-ScheduledTask -TaskName $TaskName
    return (Wait-Healthy)
}

function Remove-OldReleases {
    $keep = @($currentTxt, $previousTxt) | ForEach-Object { Read-Ver $_ } | Where-Object { $_ }
    $files = Get-ChildItem -Path $releases -Filter 'eduhub-*.jar' | Sort-Object LastWriteTime -Descending
    $idx = 0
    foreach ($f in $files) {
        $idx++
        $ver = $f.BaseName.Substring('eduhub-'.Length)
        if ($idx -gt $KeepReleases -and ($keep -notcontains $ver)) {
            Remove-Item -Path $f.FullName -Force
        }
    }
}

$oldVer = Read-Ver $currentTxt
$action = ''
$target = ''

if ($Jar) {
    if (-not (Test-Path $Jar)) { throw 'Jar not found.' }
    $name = [System.IO.Path]::GetFileNameWithoutExtension($Jar)
    if ($name -notmatch '^eduhub-(.+)$') { throw 'Jar name must be eduhub-<version>.jar' }
    $target = $Matches[1]
    $action = 'deploy'
    # 1. copy new jar into releases
    Copy-Item -Path $Jar -Destination (Join-Path $releases ('eduhub-{0}.jar' -f $target)) -Force
} elseif ($Rollback) {
    $target = Read-Ver $previousTxt
    $action = 'rollback'
    if (-not $target) { Write-History $action '-' 'fail:no-previous'; throw 'previous.txt is empty; nothing to roll back to.' }
} else {
    $target = $Version
    $action = 'version'
}

if ($target -eq $oldVer -and $action -ne 'deploy') {
    Write-History $action $target 'skip:already-current'
    exit 0
}

try {
    Write-Config
    $ok = Switch-To $target
} catch {
    Write-History $action $target ('fail:' + $_.Exception.Message)
    exit 1
}

if ($ok) {
    if ($oldVer -and $oldVer -ne $target) { Set-Content -Path $previousTxt -Value $oldVer -Encoding ASCII }
    Set-Content -Path $currentTxt -Value $target -Encoding ASCII
    Remove-OldReleases
    Write-History $action $target 'ok'
    exit 0
}

# Health check failed: record and restore the previous version automatically.
Set-Content -Path $brokenTxt -Value $target -Encoding ASCII
Write-History $action $target 'fail:unhealthy'
if ($oldVer -and $oldVer -ne $target) {
    try {
        $restored = Switch-To $oldVer
        if ($restored) { Write-History 'auto-restore' $oldVer 'ok' }
        else { Write-History 'auto-restore' $oldVer 'fail:unhealthy' }
    } catch {
        Write-History 'auto-restore' $oldVer ('fail:' + $_.Exception.Message)
    }
} else {
    Write-History 'auto-restore' '-' 'skip:no-previous-version'
}
exit 1
