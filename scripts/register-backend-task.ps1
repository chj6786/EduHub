# Register the EduHubBackend scheduled task (OPS-07). Run in an ADMIN PowerShell, once (re-run is safe).
# Windows PowerShell 5.1 compatible. Messages are ASCII on purpose.
#
# Defaults: the task runs as NT AUTHORITY\LOCAL SERVICE (no password prompt). The GitHub runner service
# runs as NT AUTHORITY\NETWORK SERVICE and gets Modify on -Root plus view/start/stop on the task.
#   .\register-backend-task.ps1 -Root C:\eduhub-staging\backend -JavaExe 'C:\Program Files\Java\jdk1.8.0_202\bin\java.exe'
# Other task account (asks for its password):
#   .\register-backend-task.ps1 -Root D:\eduhub -User DOMAIN\svc-eduhub -RunnerAccount DOMAIN\svc-runner -JavaExe ...
# -Root must be outside the runner folder (-RunnerDir) and outside this repository folder.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Root,
    # Task run account. Service accounts (LOCAL SERVICE, NETWORK SERVICE, SYSTEM) need no password.
    # SYSTEM is not recommended (too powerful); use LOCAL SERVICE.
    [string]$User = 'NT AUTHORITY\LOCAL SERVICE',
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
    return ([System.IO.Path]::GetFullPath($path)).TrimEnd('\').ToLowerInvariant()
}

function Test-PathInside([string]$child, [string]$parent) {
    $c = Get-NormalPath $child
    $p = Get-NormalPath $parent
    return ($c -eq $p -or $c.StartsWith($p + '\'))
}

function Get-TaskAceText([string]$sidValue) {
    # View + start/stop (generic read/execute). No change rights (GW is not granted).
    return ('(A;;GRGX;;;{0})' -f $sidValue)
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

# Refuse a -Root that would mix jars with the runner or the repository.
if (Test-PathInside $Root $RunnerDir) { throw "-Root must not be inside the runner folder ($RunnerDir)." }
if (Test-PathInside $Root (Join-Path $PSScriptRoot '..')) { throw '-Root must not be inside the repository folder.' }

$svcName = Get-ServiceAccountName $User
$sidUser = Get-AccountSid $User
$sidRunner = $null
if ($RunnerAccount) { $sidRunner = Get-AccountSid $RunnerAccount }

foreach ($d in @($Root, (Join-Path $Root 'config'), (Join-Path $Root 'logs'), (Join-Path $Root 'releases'))) {
    if (-not (Test-Path $d)) { New-Item -ItemType Directory -Path $d | Out-Null }
}

# Root: task account Read+Execute (jar), runner account Modify (deploy writes releases, jar, history). Inherited.
$rootGrants = @(('*{0}:(OI)(CI)RX' -f $sidUser.Value))
if ($sidRunner) { $rootGrants += ('*{0}:(OI)(CI)M' -f $sidRunner.Value) }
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
if (-not ($sidRunner -and $sidUser.Value -eq $sidRunner.Value)) { $grants += ('*{0}:(OI)(CI)(R)' -f $sidUser.Value) }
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
    if (Add-TaskReadExecuteAce $TaskName $sidRunner.Value) { Write-Output "Granted view/start/stop on '$TaskName' to the runner account." }
    else { Write-Output "Runner account already has access to '$TaskName'." }
}

Write-Output "Registered task '$TaskName' (account: $User)."
Write-Output "Verify with:  Get-ScheduledTask -TaskName $TaskName"
Write-Output "Runner access: Actions 'runner-check' only prints Java version and the runner account name."
Write-Output "  To test start/stop, run Start-ScheduledTask / Stop-ScheduledTask -TaskName $TaskName as the runner account (e.g. psexec -u), or do a real deploy."
Write-Output "Set the Environment variable SERVICE_ACCOUNT to the task account: $User"
Write-Output "Note: current.jar must exist before the first start (run deploy-backend.ps1)."
