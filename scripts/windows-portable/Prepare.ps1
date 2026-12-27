param([Parameter(Mandatory)][string]$Destination)
$ErrorActionPreference='Stop'
$project=Split-Path (Split-Path $PSScriptRoot)
$version = '3.0.3'
$src=Join-Path $project 'composeApp\build\compose\binaries\main-release\app\Nawflix'
if (!(Test-Path -LiteralPath "$src\Nawflix.exe") -or !(Get-Content "$project\composeApp\Configuration\DesktopVersion.properties" | Where-Object {$_ -eq "VERSION_NAME=$version"})) { throw "Vérifie le build Windows." }
if (Test-Path -LiteralPath $Destination) { throw 'Un nouveau dossier vide est nécessaire.' }
$path=Join-Path $Destination 'Lounge'
New-Item $path -ItemType Directory | Out-Null
if (Get-ChildItem -LiteralPath $src -Recurse -Attributes ReparsePoint) { throw 'Liens interdits dans la distribution' }
Copy-Item -LiteralPath "$src\app","$src\runtime" -Destination $path -Recurse
Copy-Item -LiteralPath "$src\Nawflix.exe" -Destination "$path\Lounge.exe"
Rename-Item -LiteralPath "$path\app\Nawflix.cfg" -NewName 'Lounge.cfg'
# jpackage outputs two read-only runtime files. Only change the attributes of the new distribution copies.
foreach ($item in Get-ChildItem -LiteralPath $path -File -Recurse -Attributes ReadOnly) { $item.IsReadOnly=$false }
[IO.File]::WriteAllText("$path\.lounge-portable","Lounge $version - Windows x64 - $([guid]::NewGuid().ToString())")
(Get-ChildItem $path -Recurse -File -Force|Measure-Object -Property Length -Sum)|Select-Object Count,Sum
