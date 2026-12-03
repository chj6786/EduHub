# EduHub frontend deploy script (MFE-06). Windows PowerShell 5.1 compatible.
# Messages are kept in English/ASCII on purpose: PS 5.1 reads BOM-less files as ANSI.
#
# Usage:
#   .\scripts\deploy-frontend.ps1 -App <shell|course-mfe|enrollment-mfe> [-Source <dist dir>] [-WebRoot <web dir>]
#   .\scripts\deploy-frontend.ps1 -App <app> -Rollback
#
# Layout under -WebRoot: shell\, mfe\course\, mfe\enrollment\ (each with .new/.prev/.broken siblings),
# deploy-history.log. The web server (nginx) needs no restart: folders are swapped by rename.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][ValidateSet('shell', 'course-mfe', 'enrollment-mfe')][string]$App,
    [string]$Source,
    [string]$WebRoot,
    [switch]$Rollback
)

$ErrorActionPreference = 'Stop'

# Defaults are computed here (not in param) because $PSScriptRoot can be empty there on PS 5.1.
$repoRoot = Split-Path -Parent $PSScriptRoot
if (-not $WebRoot) { $WebRoot = Join-Path $repoRoot 'run\web' }
if (-not $Source) { $Source = Join-Path $repoRoot ('frontend\apps\{0}\dist' -f $App) }

switch ($App) {
    'shell' { $dest = Join-Path $WebRoot 'shell'; $entry = 'index.html' }
    'course-mfe' { $dest = Join-Path $WebRoot 'mfe\course'; $entry = 'remoteEntry.js' }
    'enrollment-mfe' { $dest = Join-Path $WebRoot 'mfe\enrollment'; $entry = 'remoteEntry.js' }
}
$new = $dest + '.new'
$prev = $dest + '.prev'
$broken = $dest + '.broken'
$historyLog = Join-Path $WebRoot 'deploy-history.log'
$action = 'deploy'
if ($Rollback) { $action = 'rollback' }

function Write-History([string]$result) {
    if (-not (Test-Path -LiteralPath $WebRoot)) { New-Item -ItemType Directory -Path $WebRoot -Force | Out-Null }
    $line = ("{0}`t{1}`t{2}`t{3}" -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $action, $App, $result)
    Add-Content -LiteralPath $historyLog -Value $line
    Write-Output $line
}

function Remove-Dir([string]$path) {
    if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path -Recurse -Force }
}

# Windows may briefly refuse a rename while the web server reads files: retry 5 times, 0.5 s apart.
function Rename-WithRetry([string]$from, [string]$toName) {
    for ($i = 1; $i -le 5; $i++) {
        try {
            Rename-Item -LiteralPath $from -NewName $toName
            return
        } catch {
            if ($i -eq 5) { throw }
            Start-Sleep -Milliseconds 500
        }
    }
}

try {
    if ($Rollback) {
        if (-not (Test-Path -LiteralPath $prev)) { throw ('no previous version for {0}' -f $App) }
        Remove-Dir $broken
        if (Test-Path -LiteralPath $dest) { Rename-WithRetry $dest (Split-Path -Leaf $broken) }
        try {
            Rename-WithRetry $prev (Split-Path -Leaf $dest)
        } catch {
            $msg = $_.Exception.Message
            try {
                if (Test-Path -LiteralPath $broken) { Rename-WithRetry $broken (Split-Path -Leaf $dest) }
            } catch {
                $msg = $msg + ' (restore also failed: ' + $_.Exception.Message + ')'
            }
            throw $msg
        }
        Write-Output ('Rolled back: {0} (bad version kept in {1})' -f $App, $broken)
    } else {
        if (-not (Test-Path -LiteralPath (Join-Path $Source $entry))) {
            throw ('{0} not found in {1}; run npm run build:deploy first' -f $entry, $Source)
        }
        $parent = Split-Path -Parent $dest
        if (-not (Test-Path -LiteralPath $parent)) { New-Item -ItemType Directory -Path $parent -Force | Out-Null }
        Remove-Dir $new
        New-Item -ItemType Directory -Path $new | Out-Null
        Copy-Item -Path (Join-Path $Source '*') -Destination $new -Recurse -Force
        Remove-Dir $prev
        $hadDest = Test-Path -LiteralPath $dest
        if ($hadDest) { Rename-WithRetry $dest (Split-Path -Leaf $prev) }
        try {
            Rename-WithRetry $new (Split-Path -Leaf $dest)
        } catch {
            $msg = $_.Exception.Message
            try {
                if ($hadDest) { Rename-WithRetry $prev (Split-Path -Leaf $dest) }
            } catch {
                $msg = $msg + ' (restore also failed: ' + $_.Exception.Message + ')'
            }
            throw $msg
        }
        Write-Output ('Deployed: {0} -> {1}' -f $App, $dest)
    }
} catch {
    $reason = $_.Exception.Message -replace '[\r\n\t]+', ' '
    Write-History ('fail:' + $reason) | Out-Null
    throw
}
Write-History 'ok' | Out-Null
