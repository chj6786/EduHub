# Register the EduHubBackend scheduled task (OPS-07). Run in an ADMIN PowerShell, once.
# Windows PowerShell 5.1 compatible. Messages are ASCII on purpose.
#
#   .\register-backend-task.ps1 -Root D:\eduhub -User DOMAIN\svc-eduhub -JavaExe "C:\Program Files\Java\jre8\bin\java.exe"
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Root,
    [Parameter(Mandatory = $true)][string]$User,
    [string]$JavaExe = 'java',
    [string]$SpringProfile = 'staging',
    [string]$TaskName = 'EduHubBackend'
)

$ErrorActionPreference = 'Stop'

foreach ($d in @($Root, (Join-Path $Root 'config'), (Join-Path $Root 'logs'), (Join-Path $Root 'releases'))) {
    if (-not (Test-Path $d)) { New-Item -ItemType Directory -Path $d | Out-Null }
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

$cred = Get-Credential -UserName $User -Message 'Password of the task run account (not stored in this script)'
$principalPwd = $cred.GetNetworkCredential().Password

Register-ScheduledTask -TaskName $TaskName -Action $action -Trigger $trigger -Settings $settings `
    -User $User -Password $principalPwd -RunLevel Limited -Force | Out-Null

Write-Output "Registered task '$TaskName'. The task account needs read/write access to $Root."
Write-Output "Verify with:  Get-ScheduledTask -TaskName $TaskName"
Write-Output "Note: current.jar must exist before the first start (run deploy-backend.ps1)."
