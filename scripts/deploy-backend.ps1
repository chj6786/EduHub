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
    [int]$KeepReleases = 5,
    # Account that runs the scheduled task; gets read access to config\application.properties.
    [string]$ServiceAccount = ''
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

function ConvertTo-PropValue([string]$val) {
    # .properties is read as ISO-8859-1: escape backslash and non-ASCII as \uXXXX
    $sb = New-Object System.Text.StringBuilder
    foreach ($ch in $val.ToCharArray()) {
        if ($ch -eq '\') { [void]$sb.Append('\\') }
        elseif ([int]$ch -gt 126 -or [int]$ch -lt 32) { [void]$sb.Append(('\u{0:x4}' -f [int]$ch)) }
        else { [void]$sb.Append($ch) }
    }
    return $sb.ToString()
}

function Test-SameAccount([string]$a, [string]$b) {
    # Compare by SID; fall back to case-insensitive string compare if translation fails.
    try {
        $sa = (New-Object System.Security.Principal.NTAccount($a)).Translate([System.Security.Principal.SecurityIdentifier])
        $sb = (New-Object System.Security.Principal.NTAccount($b)).Translate([System.Security.Principal.SecurityIdentifier])
        return ($sa.Value -eq $sb.Value)
    } catch {
        return ($a -ieq $b)
    }
}

# Called only when the file is newly created. Existing files keep their (folder-inherited) ACL.
function Set-ConfigAcl([string]$path) {
    # Break inheritance. SYSTEM/Administrators: Full. Current user (this script, writes the file): Modify.
    # Task account: Read (merged into Modify when it is the same account).
    $me = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
    $grants = @('*S-1-5-18:(F)', '*S-1-5-32-544:(F)', ('{0}:(M)' -f $me))
    if ($ServiceAccount -and -not (Test-SameAccount $ServiceAccount $me)) { $grants += ('{0}:(R)' -f $ServiceAccount) }
    & icacls.exe $path /inheritance:r /grant:r $grants | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw 'icacls failed on application.properties. Run register-backend-task.ps1 in an admin PowerShell to reset the config folder permissions.'
    }
}

function Write-Config {
    # All four secrets or none. Partial set is an error (names only in the message, never values).
    $names = @('DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'EDUHUB_JWT_SECRET')
    $missing = @($names | Where-Object { -not [Environment]::GetEnvironmentVariable($_) })
    if ($missing.Count -eq $names.Count) {
        Write-Output 'config: no secrets in env, keeping existing application.properties'
        return
    }
    if ($missing.Count -gt 0) {
        throw ('Missing env variables: ' + ($missing -join ', '))
    }
    $lines = @()
    foreach ($n in $names) {
        $lines += ('{0}={1}' -f $n, (ConvertTo-PropValue ([Environment]::GetEnvironmentVariable($n))))
    }
    $path = Join-Path $configDir 'application.properties'
    # New file: create empty and restrict ACL BEFORE writing secrets. Existing file: keep its ACL.
    if (-not (Test-Path $path)) {
        New-Item -ItemType File -Path $path | Out-Null
        Set-ConfigAcl $path
    }
    $text = ($lines -join "`r`n") + "`r`n"
    try {
        [System.IO.File]::WriteAllText($path, $text, (New-Object System.Text.UTF8Encoding($false)))
    } catch {
        throw 'Cannot write application.properties. In an admin PowerShell, set the owner to the runner account (icacls <file> /setowner <runner>) or delete the file, then redeploy.'
    }
    Write-Output 'config: wrote 4 keys to application.properties (values hidden)'
}

function Stop-App {
    $script:Stopped = $true
    $task = Get-ScheduledTask -TaskName $TaskName -ErrorAction Stop
    if ($task.State -eq 'Running') { Stop-ScheduledTask -TaskName $TaskName }
    # wait for the task to leave Running and for java holding current.jar to exit
    $deadline = (Get-Date).AddSeconds(60)
    $warnedStop = $false
    while ((Get-Date) -lt $deadline) {
        $state = (Get-ScheduledTask -TaskName $TaskName).State
        $procs = @(Get-WmiObject Win32_Process -Filter "Name='java.exe'" |
                Where-Object { $_.CommandLine -and $_.CommandLine.Contains($currentJar) })
        if ($state -ne 'Running' -and $procs.Count -eq 0) { return }
        # Stop-ScheduledTask may leave the child java running; end it explicitly
        foreach ($p in $procs) {
            try {
                Stop-Process -Id $p.ProcessId -Force -ErrorAction Stop
            } catch {
                if (-not $warnedStop) {
                    $warnedStop = $true
                    Write-Warning ('Cannot end java (pid {0}): {1} It may belong to another account. End it as an administrator, or run the runner and the task as the same account.' -f $p.ProcessId, $_.Exception.Message)
                }
            }
        }
        Start-Sleep -Seconds 2
    }
    throw 'Timed out waiting for the application to stop. If java is still running under another account, end it as an administrator, or run the runner and the task as the same account.'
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
# The new jar is staged as current.jar.new BEFORE stopping, then moved into place.
function Switch-To([string]$ver) {
    $src = Join-Path $releases ('eduhub-{0}.jar' -f $ver)
    if (-not (Test-Path $src)) { throw ('Release not found: eduhub-{0}.jar' -f $ver) }
    $staged = $currentJar + '.new'
    Copy-Item -Path $src -Destination $staged -Force
    Stop-App
    Move-Item -Path $staged -Destination $currentJar -Force
    Start-ScheduledTask -TaskName $TaskName
    return [bool](Wait-Healthy)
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

$script:Stopped = $false
$oldVer = Read-Ver $currentTxt
$action = ''
$target = ''

if ($Jar) {
    if (-not (Test-Path $Jar)) { throw 'Jar not found.' }
    $name = [System.IO.Path]::GetFileNameWithoutExtension($Jar)
    if ($name -notmatch '^eduhub-(.+)$') { throw 'Jar name must be eduhub-<version>.jar' }
    $target = $Matches[1]
    if ($target -notmatch '^[0-9A-Za-z._-]+$') { throw 'Invalid version in jar name.' }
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

if ($action -ne 'deploy' -and $target -eq (Read-Ver $brokenTxt)) {
    Write-History $action $target 'fail:version-marked-broken'
    Write-Output 'Refusing: this version is recorded in broken.txt. Delete broken.txt to override.'
    exit 1
}

if ($target -eq $oldVer -and $action -ne 'deploy') {
    Write-History $action $target 'skip:already-current'
    exit 0
}

try {
    Write-Config
    $ok = [bool](Switch-To $target)
} catch {
    Write-History $action $target ('fail:' + $_.Exception.Message)
    # If the app was already stopped, try once to bring the previous version back.
    if ($script:Stopped -and $oldVer -and $oldVer -ne $target) {
        try {
            $restored = [bool](Switch-To $oldVer)
            if ($restored) { Write-History 'auto-restore' $oldVer 'ok' } else { Write-History 'auto-restore' $oldVer 'fail:unhealthy' }
        } catch {
            Write-History 'auto-restore' $oldVer ('fail:' + $_.Exception.Message)
        }
    }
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
        $restored = [bool](Switch-To $oldVer)
        if ($restored) { Write-History 'auto-restore' $oldVer 'ok' }
        else { Write-History 'auto-restore' $oldVer 'fail:unhealthy' }
    } catch {
        Write-History 'auto-restore' $oldVer ('fail:' + $_.Exception.Message)
    }
} else {
    Write-History 'auto-restore' '-' 'skip:no-previous-version'
}
exit 1
