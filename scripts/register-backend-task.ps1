# Register the EduHubBackend scheduled task (OPS-07). Run in an ADMIN PowerShell, once (re-run is safe).
# Windows PowerShell 5.1 compatible. Messages are ASCII on purpose.
#
# Defaults: the GitHub runner service account is NT AUTHORITY\NETWORK SERVICE, and the task runs as the SAME
# account as the runner (-User defaults to -RunnerAccount). Different accounts break the Stop-Process fallback
# of deploy-backend.ps1 (the runner cannot end another account's java), so a warning is printed.
#   .\register-backend-task.ps1 -Root C:\eduhub-staging\backend -JavaExe 'C:\Program Files\Java\jdk1.8.0_202\bin\java.exe'
# A non-service account (asks for the password; the script never stores or prints it):
#   .\register-backend-task.ps1 -Root C:\eduhub-staging\backend -User '<PCNAME>\<account>' -JavaExe ...
# The runner gets Modify on -Root and view/start/stop on the task.
# -Root must not contain or be inside the runner folder (-RunnerDir), the repository folder, a drive root
# or a system folder. Links (junctions/symlinks) are not resolved: do not point -Root through one.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Root,
    # Task run account. Default: same as -RunnerAccount. Service accounts (LOCAL SERVICE, NETWORK SERVICE,
    # SYSTEM) need no password; other accounts are asked for a password.
    # SYSTEM is not recommended (too powerful).
    [string]$User = '',
    # Account of the GitHub runner service (runs deploy-backend.ps1, writes config). Empty = skip runner grants.
    [string]$RunnerAccount = 'NT AUTHORITY\NETWORK SERVICE',
    [string]$RunnerDir = 'C:\actions-runner',
    [string]$JavaExe = 'java',
    [string]$SpringProfile = 'staging',
    [string]$TaskName = 'EduHubBackend'
)

$ErrorActionPreference = 'Stop'

function Get-ServiceAccountName([string]$name) {
    # Returns the short name (LOCAL SERVICE / NETWORK SERVICE / SYSTEM) or $null if not a service account.
    $n = $name.Trim()
    if ($n -imatch '^(NT AUTHORITY\\)?(LOCAL SERVICE|NETWORK SERVICE|SYSTEM)$') { return $Matches[2].ToUpper() }
    return $null
}

function Get-AccountSid([string]$name) {
    $svc = Get-ServiceAccountName $name
    if ($svc -eq 'LOCAL SERVICE') { return (New-Object System.Security.Principal.SecurityIdentifier('S-1-5-19')) }
    if ($svc -eq 'NETWORK SERVICE') { return (New-Object System.Security.Principal.SecurityIdentifier('S-1-5-20')) }
    if ($svc -eq 'SYSTEM') { return (New-Object System.Security.Principal.SecurityIdentifier('S-1-5-18')) }
    return (New-Object System.Security.Principal.NTAccount($name)).Translate([System.Security.Principal.SecurityIdentifier])
}

function Get-NormalPath([string]$path) {
    # Resolved against the current PowerShell location (not the process directory).
    $full = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($path)
    return ([System.IO.Path]::GetFullPath($full)).TrimEnd('\').ToLowerInvariant()
}

function Test-PathInside([string]$child, [string]$parent) {
    $c = Get-NormalPath $child
    $p = Get-NormalPath $parent
    return ($c -eq $p -or $c.StartsWith($p + '\'))
}

function Test-UnsafeRoot([string]$path) {
    # Drive root, or a system folder itself, or an ancestor of one (e.g. C:\, C:\Users, C:\Windows, C:\Program Files*).
    $c = Get-NormalPath $path
    if ($c -match '^[a-z]:$') { return $true }
    if ($c -notmatch '^([a-z]:)(\\.*)?$') { return $true }   # UNC or odd paths: refuse
    $drive = $Matches[1]
    # Folders that are refused themselves (a user folder under C:\Users is fine) ...
    foreach ($d in @('users', 'programdata')) {
        if ($c -eq ($drive + '\' + $d)) { return $true }
    }
    # ... and folders that are refused with everything below them.
    foreach ($d in @('windows', 'program files', 'program files (x86)')) {
        $s = $drive + '\' + $d
        if ($c -eq $s -or $c.StartsWith($s + '\')) { return $true }
    }
    return $false
}

function Get-TaskAceText([string]$sidValue) {
    # View + start/stop (file read/execute rights). No change rights.
    return ('(A;;FRFX;;;{0})' -f $sidValue)
}

function Add-TaskReadExecuteAce([string]$taskName, [string]$sidValue) {
    # Adds the ACE to the task DACL. Returns $false when it is already there (no duplicate).
    $ace = Get-TaskAceText $sidValue
    $svc = New-Object -ComObject 'Schedule.Service'
    $svc.Connect()
    $t = $svc.GetFolder('\').GetTask($taskName)
    $sddl = [string]$t.GetSecurityDescriptor(4)
    if ($sddl.Contains($ace)) { return $false }
    $t.SetSecurityDescriptor(($sddl + $ace), 0)
    return $true
}

function Test-AdminMember([string]$sidValue) {
    # True when the SID is a direct member of the local Administrators group (nested groups are not expanded).
    try {
        foreach ($m in @(Get-LocalGroupMember -SID 'S-1-5-32-544')) {
            if ($m.SID.Value -eq $sidValue) { return $true }
        }
    } catch { }
    return $false
}

# Refuse a -Root that would mix jars with the runner or the repository (both directions), or is too broad.
$repoDir = Join-Path $PSScriptRoot '..'
if ((Test-PathInside $Root $RunnerDir) -or (Test-PathInside $RunnerDir $Root)) { throw "-Root must not contain or be inside the runner folder ($RunnerDir)." }
if ((Test-PathInside $Root $repoDir) -or (Test-PathInside $repoDir $Root)) { throw '-Root must not contain or be inside the repository folder.' }
if (Test-UnsafeRoot $Root) { throw '-Root is a drive root or a system folder. Use a dedicated folder such as C:\eduhub-staging\backend.' }

# Default: the task runs as the same account as the runner.
if (-not $User) {
    if ($RunnerAccount) { $User = $RunnerAccount } else { $User = 'NT AUTHORITY\LOCAL SERVICE' }
}
$svcName = Get-ServiceAccountName $User
$sidUser = Get-AccountSid $User
$sidRunner = $null
if ($RunnerAccount) { $sidRunner = Get-AccountSid $RunnerAccount }
$sameAccount = ($sidRunner -and $sidUser.Value -eq $sidRunner.Value)
if ($sidRunner -and -not $sameAccount) {
    Write-Warning 'The task account differs from the runner account. deploy-backend.ps1 cannot end a java process of another account (Stop-Process fallback), so deploys may stop after 60 seconds. Use the same account for both unless you have a reason.'
}

foreach ($d in @($Root, (Join-Path $Root 'config'), (Join-Path $Root 'logs'), (Join-Path $Root 'releases'))) {
    if (-not (Test-Path $d)) { New-Item -ItemType Directory -Path $d | Out-Null }
}

# Root: task account Read+Execute (jar), runner account Modify (deploy writes releases, jar, history). Inherited.
$rootGrants = @()
if (-not $sameAccount) { $rootGrants += ('*{0}:(OI)(CI)RX' -f $sidUser.Value) }
if ($sidRunner) { $rootGrants += ('*{0}:(OI)(CI)M' -f $sidRunner.Value) }
if ($rootGrants.Count -eq 0) { $rootGrants = @(('*{0}:(OI)(CI)RX' -f $sidUser.Value)) }
& icacls.exe $Root /grant $rootGrants | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'icacls failed on the root folder.' }
# The task writes logs\eduhub.log (cmd redirect), so the task account also needs Modify on logs.
& icacls.exe (Join-Path $Root 'logs') /grant ('*{0}:(OI)(CI)M' -f $sidUser.Value) | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'icacls failed on the logs folder.' }

# Pre-set the config folder ACL (admin, once): break inheritance;
# SYSTEM/Administrators Full, runner account Modify, task account (-User) Read. Inherited by files.
$configDir = Join-Path $Root 'config'
$grants = @('*S-1-5-18:(OI)(CI)(F)', '*S-1-5-32-544:(OI)(CI)(F)')
if ($sidRunner) { $grants += ('*{0}:(OI)(CI)(M)' -f $sidRunner.Value) }
# Task account Read, unless it is the runner (already Modify) or SYSTEM (already Full).
if (-not $sameAccount -and $sidUser.Value -ne 'S-1-5-18') { $grants += ('*{0}:(OI)(CI)(R)' -f $sidUser.Value) }
& icacls.exe $configDir /inheritance:r /grant:r $grants | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'icacls failed on the config folder.' }
# Files already in the folder: reset to inherit from the folder.
foreach ($f in @(Get-ChildItem -Path $configDir -File)) {
    & icacls.exe $f.FullName /reset | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'icacls reset failed on a config file.' }
}

$jar = Join-Path $Root 'current.jar'
$cfg = ((Join-Path $Root 'config') -replace '\\', '/') + '/'
$log = Join-Path (Join-Path $Root 'logs') 'eduhub.log'

# cmd /c wrapper so stdout/stderr go to logs\eduhub.log
$inner = '"{0}" -jar "{1}" --spring.profiles.active={2} --spring.config.additional-location=file:{3} >> "{4}" 2>&1' -f $JavaExe, $jar, $SpringProfile, $cfg, $log
$arg = '/c "' + $inner + '"'

$action = New-ScheduledTaskAction -Execute 'cmd.exe' -Argument $arg -WorkingDirectory $Root
$trigger = New-ScheduledTaskTrigger -AtStartup
$settings = New-ScheduledTaskSettingsSet -RestartCount 3 -RestartInterval (New-TimeSpan -Minutes 1) `
    -ExecutionTimeLimit ([TimeSpan]::Zero) -StartWhenAvailable -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries

# -Force replaces an existing task of the same name (and resets its security descriptor).
if ($svcName) {
    # Service account: no password.
    $principal = New-ScheduledTaskPrincipal -UserId $svcName -LogonType ServiceAccount -RunLevel Limited
    Register-ScheduledTask -TaskName $TaskName -Action $action -Trigger $trigger -Settings $settings `
        -Principal $principal -Force | Out-Null
} else {
    $cred = Get-Credential -UserName $User -Message 'Password of the task run account (not stored in this script)'
    $principalPwd = $cred.GetNetworkCredential().Password
    Register-ScheduledTask -TaskName $TaskName -Action $action -Trigger $trigger -Settings $settings `
        -User $User -Password $principalPwd -RunLevel Limited -Force | Out-Null
}

# Grant on every run, so a re-registration keeps the runner's access.
if ($sidRunner) {
    # Even when the runner is the task account: the task is registered by an admin, so the runner needs the ACE.
    if (Test-AdminMember $sidRunner.Value) {
        Write-Output 'Runner account is an Administrators member: no extra task permission needed.'
    } elseif (Add-TaskReadExecuteAce $TaskName $sidRunner.Value) {
        Write-Output "Granted view/start/stop on '$TaskName' to the runner account."
    } else {
        Write-Output "Runner account already has access to '$TaskName'."
    }
}

Write-Output "Registered task '$TaskName' (account: $User)."
Write-Output "Verify with:  Get-ScheduledTask -TaskName $TaskName"
Write-Output "Runner access: run the Actions workflow 'runner-check' with task_control checked (runner account lists, starts and stops the task)."
Write-Output "Set the Environment variable SERVICE_ACCOUNT to the task account: $User"
Write-Output "Note: current.jar must exist before the first start (run deploy-backend.ps1)."
