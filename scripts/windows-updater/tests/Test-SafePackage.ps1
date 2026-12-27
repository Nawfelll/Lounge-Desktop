# Read MSI tables only. No installation or uninstallation is executed.
param([Parameter(Mandatory)][string]$Msi, [Parameter(Mandatory)][string]$Legacy)
$ErrorActionPreference = 'Stop'
$check = Join-Path (Split-Path $PSScriptRoot) 'SafePackage.ps1'
& $check -Msi $Msi
$rejected = $false
try { & $check -Msi $Legacy } catch { $rejected = $true }
if (!$rejected) {throw 'Legacy MSI accepted'}
$installer = New-Object -ComObject WindowsInstaller.Installer
$db = $installer.OpenDatabase((Get-Item $Msi).FullName,0)
function Read-Table([string]$table) {
    $v = $db.OpenView("SELECT * FROM " + [char]96 + $table + [char]96)
    $null = $v.Execute()
    while($row = $v.Fetch()) { $row }
    $null = $v.Close()
}
$paths = @{}
foreach($dir in Read-Table Directory) {
    $paths[$dir.StringData(1)] = @($dir.StringData(2),$dir.StringData(3).Split('|')[-1])
}
$components = @{}
foreach($c in Read-Table Component) { $components[$c.StringData(1)] = $c.StringData(3) }
$owned = @{}
foreach($file in Read-Table File) {
    $key = $components[$file.StringData(2)]
    $path = $file.StringData(3).Split('|')[-1]
    $depth = 0
    while($key -ne 'INSTALLDIR') {
        if (!$paths.ContainsKey($key) -or ++$depth -gt 40) {throw 'Unexpected file location'}
        $path = $paths[$key][1] + '\' + $path
        $key = $paths[$key][0]
    }
    if ($path -match '[*?:]|(^|\\)\.\.(\\|$)') {throw 'Unsafe file name'}
    $owned[$path] = $true
}
if (!$owned.ContainsKey('Nawflix.exe') -or $owned.Count -lt 2) {throw 'Incomplete manifest'}
$witnesses = 'Premiere Pro\project.prproj','app\personal.txt','VLC\vlc.exe','Git\bin\git.exe','Photoshop\work.psd','runtime\personal.ini','test.txt'
# Simulate the manifest subtraction in memory, even if a legacy user picked a shared folder.
$tree = @{}
foreach ($name in $owned.Keys + $witnesses) { $tree[$name] = 1 }
foreach ($name in $owned.Keys) { $tree.Remove($name) }
foreach ($name in $witnesses) {if (!$tree.ContainsKey($name)) {throw 'Lost witness'}}
if ($tree.Count -ne $witnesses.Count) {throw 'Unexpected residue'}
"Safe manifest: $($owned.Count) owned files, $($tree.Count) witnesses preserved. Legacy rejected."
