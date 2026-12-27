# Fabrique Nawflix-Mise-a-jour-X.Y.Z.exe a partir du MSI deja compile.
param([Parameter(Mandatory)][string]$Version)
$ErrorActionPreference = 'Stop'
$root = Split-Path (Split-Path $PSScriptRoot)
$msi = Join-Path $root "composeApp\build\compose\release-msis\Nawflix-Windows-x64-$Version.msi"
if (-not (Test-Path $msi)) { throw "Installateur absent : $msi" }
& "$PSScriptRoot\SafePackage.ps1" -Msi $Msi
$out = Join-Path $root "composeApp\build\compose\release-msis\Nawflix-Mise-a-jour-$Version.exe"
$work = Join-Path $env:TEMP ('nawflix-exe-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory $work | Out-Null
try {
    "static partial class NawflixUpdater { public const string Number = `"$Version`"; }" | Out-File "$work\Version.cs" -Encoding utf8
    $csc = "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
    & $csc /nologo /target:winexe /platform:x64 /optimize /codepage:65001 "/out:$out" `
        "/win32icon:$root\composeApp\src\desktopMain\resources\icons\nawflix-app-icon.ico" `
        "/win32manifest:$PSScriptRoot\app.manifest" "/resource:$msi,Nawflix.msi" `
        /reference:System.Windows.Forms.dll /reference:System.Drawing.dll `
        "$PSScriptRoot\NawflixUpdater.cs" "$work\Version.cs"
    if ($LASTEXITCODE -ne 0) { throw "Compilation du .exe impossible ($LASTEXITCODE)" }
} finally { Remove-Item $work -Recurse -Force }
Get-Item $out | Select-Object FullName, Length
