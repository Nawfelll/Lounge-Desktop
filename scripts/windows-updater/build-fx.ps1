# Fabrique l'exe de mise a jour anime. -Demo : fausse installation, sans droits administrateur.
param([Parameter(Mandatory)][string]$Version, [Parameter(Mandatory)][string]$Msi, [Parameter(Mandatory)][string]$Out, [switch]$Demo, [switch]$Installer)
$ErrorActionPreference = 'Stop'
if ($Version -notmatch '^[0-9]+[.][0-9]+[.][0-9]+$') { throw 'Version incorrecte.' }
$Msi = (Get-Item -LiteralPath $Msi -ErrorAction Stop).FullName
if ([IO.Path]::GetExtension($Msi) -ne '.msi') { throw 'Un paquet MSI est requis.' }
& "$PSScriptRoot\SafePackage.ps1" -Msi $Msi
$payloadHash = (Get-FileHash -LiteralPath $Msi -Algorithm SHA256).Hash
$root = Split-Path (Split-Path $PSScriptRoot)
$sounds = "$root\composeApp\src\desktopMain\resources"
$fonts = "$root\composeApp\src\commonMain\composeResources\font"
$chime = "$sounds\sounds\moka-chime.wav"
$work = Join-Path $env:TEMP ('nawflix-exe-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory $work | Out-Null
try {
    $public = [Version]$Version
    $offset = if ($public.Minor -eq 0) { 1 } else { 0 }
    $revision = if ($Version -eq '3.0.0') { 3 } else { 0 }
    $package = if ($public.Major -eq 3) { "3.$($public.Minor + 6).$($public.Build + $offset)" } else { $Version }
    "static partial class App { public const string FileNumber = `"$Version.$revision`"; public const string ExpectedMsi = `"$payloadHash`"; public const string Number = `"$Version`"; public const string PackageNumber = `"$package`"; }" | Out-File "$work\Version.cs" -Encoding utf8
    $net = "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319"
    $manifest = "$PSScriptRoot\fx.manifest"
    $more = @()
    if ($Installer) { $more += '/define:SETUP' }
    if ($Demo) {
        $manifest = "$work\demo.manifest"; $more += '/define:DEMO'
        (Get-Content "$PSScriptRoot\fx.manifest" -Raw).Replace('requireAdministrator', 'asInvoker') | Out-File $manifest -Encoding utf8
    }
    & "$net\csc.exe" /nologo /target:winexe /platform:x64 /optimize /codepage:65001 "/out:$Out" $more `
        "/win32icon:$sounds\icons\nawflix-app-icon.ico" "/win32manifest:$manifest" `
        "/resource:$Msi,Nawflix.msi" "/resource:$PSScriptRoot\Ui.xaml,Ui.xaml" "/resource:$sounds\icons\nawflix-app-icon.png,icon.png" `
        "/resource:$sounds\sounds\select.wav,select.wav" "/resource:$chime,chime.wav" `
        "/resource:$fonts\jetbrains_sans_regular.ttf,regular.ttf" "/resource:$fonts\jetbrains_sans_bold.ttf,bold.ttf" `
        "/lib:$net\WPF" /reference:PresentationCore.dll /reference:PresentationFramework.dll /reference:WindowsBase.dll /reference:System.Xaml.dll `
        "$PSScriptRoot\NawflixUpdaterFx.cs" "$PSScriptRoot\NawflixInstaller.cs" "$PSScriptRoot\InstallDiagnostics.cs" "$PSScriptRoot\InAppUpdate.cs" "$work\Version.cs"
    if ($LASTEXITCODE -ne 0) { throw "Compilation impossible ($LASTEXITCODE)" }
} finally { Remove-Item $work -Recurse -Force }
Get-Item $Out | Select-Object FullName, Length
