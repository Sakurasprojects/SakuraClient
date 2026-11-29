# Removes Sakura Client (app files, shortcuts, Settings > Apps entry).
# Game data in %USERPROFILE%\.sakuraclient (worlds, settings, accounts, downloads) is kept
# unless you pass -RemoveData.
param([switch]$RemoveData, [switch]$Quiet)
$ErrorActionPreference = 'Stop'

$AppName = 'Sakura Client'
$Dest = Join-Path $env:LOCALAPPDATA "Programs\$AppName"
$Data = Join-Path $env:USERPROFILE '.sakuraclient'

if (-not $Quiet) {
    Add-Type -AssemblyName System.Windows.Forms
    $msg = "Uninstall $AppName?`n`nYour worlds, settings and downloads in $Data are kept."
    if ($RemoveData) { $msg = "Uninstall $AppName AND delete $Data (worlds, settings, accounts, downloads)?" }
    $r = [System.Windows.Forms.MessageBox]::Show($msg, $AppName, 'YesNo', 'Question')
    if ($r -ne 'Yes') { exit 0 }
}

if (Get-Process -Name $AppName -ErrorAction SilentlyContinue) {
    Write-Error "$AppName is running. Close it first."
}

Remove-Item (Join-Path ([Environment]::GetFolderPath('Programs')) "$AppName.lnk") -ErrorAction SilentlyContinue
Remove-Item (Join-Path ([Environment]::GetFolderPath('Desktop')) "$AppName.lnk") -ErrorAction SilentlyContinue
Remove-Item 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\SakuraClient' -Recurse -ErrorAction SilentlyContinue

Set-Location $env:TEMP   # don't hold the folder we are deleting
if (Test-Path $Dest) { Remove-Item $Dest -Recurse -Force }
if ($RemoveData -and (Test-Path $Data)) { Remove-Item $Data -Recurse -Force }

if (-not $Quiet) { [System.Windows.Forms.MessageBox]::Show("$AppName was uninstalled.", $AppName) | Out-Null }
