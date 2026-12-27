# Run against the final signed files before publishing either download.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Msi,
    [Parameter(Mandatory)][string]$Installer,
    [Parameter(Mandatory)][string]$Updater,
    [Parameter(Mandatory)][string]$PublisherThumbprint
)
$ErrorActionPreference = 'Stop'
$publisher = $PublisherThumbprint.Replace(' ', '')
$paths = @($Msi,$Installer,$Updater) | ForEach-Object { (Get-Item -LiteralPath $_).FullName }
if (($paths | Sort-Object -Unique).Count -ne 3) { throw 'Trois fichiers distincts sont requis.' }
foreach ($path in $paths) {
    $signature = Get-AuthenticodeSignature -LiteralPath $path
    if ($null -eq $signature.TimeStamperCertificate -or $signature.Status -ne 'Valid' -or $signature.SignerCertificate.Thumbprint -ne $publisher) {
        throw "Publication suspendue. Signature absente ou invalide pour $path"
    }
}
$state = Get-MpComputerStatus
if (!$state.AntivirusEnabled -or !$state.RealTimeProtectionEnabled -or $state.AntivirusSignatureAge -gt 1) {
    throw 'Protection indisponible ou définitions trop anciennes.'
}
$scanner = Join-Path $env:ProgramFiles 'Windows Defender/MpCmdRun.exe'
foreach ($path in $paths) {
    $hash = (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash
    $result = & $scanner -Scan -ScanType 3 -File $path 2>&1
    if ($LASTEXITCODE -ne 0 -or !(Test-Path -LiteralPath $path) -or
        ($result -join " ") -notmatch 'found no threats|aucune menace') { throw "Analyse incomplète de $path" }
    if ((Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash -ne $hash) { throw 'Le fichier a changé.' }
    $detections = Get-MpThreatDetection -ErrorAction Stop | Where-Object {
        @($_.Resources | Where-Object { $_ -like "*$path*" }).Count -gt 0
    }
    if ($detections) { throw "Détection à examiner pour $path" }
    "$hash  $([IO.Path]::GetFileName($path))"
}
Write-Output 'Contrôles locaux terminés. Vérifier aussi la clôture des signalements avant publication.'
