# Installs Sakura Client for the current user:
#   %LOCALAPPDATA%\Programs\Sakura Client\   app files (exe + bundled Java runtime)
#   Start menu + desktop shortcuts, and an entry in Settings > Apps for uninstalling.
# Game data stays in %USERPROFILE%\.sakuraclient and is not touched.
param([switch]$NoDesktopShortcut, [switch]$NoLaunch)
$ErrorActionPreference = 'Stop'

$AppName = 'Sakura Client'
$Src = Join-Path $PSScriptRoot $AppName
$Dest = Join-Path $env:LOCALAPPDATA "Programs\$AppName"
$Exe = Join-Path $Dest "$AppName.exe"
$StartMenu = Join-Path ([Environment]::GetFolderPath('Programs')) "$AppName.lnk"
$Desktop = Join-Path ([Environment]::GetFolderPath('Desktop')) "$AppName.lnk"
$UninstallKey = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\SakuraClient'

if (-not (Test-Path (Join-Path $Src "$AppName.exe"))) {
    Write-Error "Can't find '$AppName\$AppName.exe' next to this script. Extract the whole zip first."
}

if (Get-Process -Name $AppName -ErrorAction SilentlyContinue) {
    Write-Error "$AppName is running. Close it and run the installer again."
}

Write-Host "Installing $AppName to $Dest"
if (Test-Path $Dest) { Remove-Item $Dest -Recurse -Force }
New-Item -ItemType Directory -Force (Split-Path $Dest) | Out-Null
Copy-Item $Src $Dest -Recurse
Copy-Item (Join-Path $PSScriptRoot 'uninstall.ps1') $Dest

$shell = New-Object -ComObject WScript.Shell
function New-Shortcut($Path) {
    $s = $shell.CreateShortcut($Path)
    $s.TargetPath = $Exe
    $s.WorkingDirectory = $Dest
    $s.IconLocation = "$Exe,0"
    $s.Description = 'Sakura Client launcher for Minecraft'
    $s.Save()
}
New-Shortcut $StartMenu
if (-not $NoDesktopShortcut) { New-Shortcut $Desktop }

$version = (Get-Item $Exe).VersionInfo.ProductVersion
$size = [int]((Get-ChildItem $Dest -Recurse -File | Measure-Object Length -Sum).Sum / 1KB)
New-Item -Path $UninstallKey -Force | Out-Null
$props = @{
    DisplayName     = $AppName
    DisplayVersion  = "$version"
    Publisher       = 'kindmops'
    DisplayIcon     = "$Exe,0"
    InstallLocation = $Dest
    UninstallString = "powershell.exe -NoProfile -ExecutionPolicy Bypass -File `"$Dest\uninstall.ps1`""
    NoModify        = 1
    NoRepair        = 1
    EstimatedSize   = $size
}
foreach ($k in $props.Keys) {
    $type = if ($props[$k] -is [int]) { 'DWord' } else { 'String' }
    New-ItemProperty -Path $UninstallKey -Name $k -Value $props[$k] -PropertyType $type -Force | Out-Null
}

Write-Host "Installed $AppName $version. Start it from the Start menu$(if (-not $NoDesktopShortcut) { ' or the desktop' })."
if (-not $NoLaunch) { Start-Process $Exe }
