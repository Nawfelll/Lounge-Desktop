param([Parameter(Mandatory)][string]$Destination,[string]$Portrait="$PSScriptRoot\Moka-Salut.png",[Parameter(Mandatory)][string]$BuildWork,[switch]$Preview,[switch]$Test)
$ErrorActionPreference='Stop'
$project=Split-Path (Split-Path $PSScriptRoot)
$src=Join-Path $project 'composeApp\build\compose\binaries\main-release\app\Nawflix'
$path=Join-Path $Destination 'Lounge'
if(!(Test-Path -LiteralPath "$path\.lounge-portable")){throw 'Fichier repère absent.'}
$net="$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319"
$icon="$project\composeApp\src\desktopMain\resources\icons\nawflix-app-icon.ico"
New-Item $BuildWork -ItemType Directory -Force | Out-Null
$list=Join-Path $BuildWork 'files.txt'
$lines=foreach($file in Get-ChildItem -LiteralPath $src -Recurse -File -Force){
    $rel=$file.FullName.Substring($src.Length+1)
    if($rel -eq 'Nawflix.exe'){$rel='Lounge.exe'}
    elseif($rel -eq 'app\Nawflix.cfg'){$rel='app\Lounge.cfg'}
    elseif($rel -notmatch '^(app|runtime)\\'){throw "Fichier inconnu $rel"}
    $hash=(Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash
    if ((Get-FileHash -LiteralPath (Join-Path $path $rel) -Algorithm SHA256).Hash -ne $hash){throw "Fichier différent $rel"}
    "$hash$([char]9)$($file.Length)$([char]9)$rel"
}
$marker=Get-Item -LiteralPath "$path\.lounge-portable" -Force
$lines+="$( (Get-FileHash -LiteralPath $marker.FullName -Algorithm SHA256).Hash )$([char]9)$($marker.Length)$([char]9).lounge-portable"
[IO.File]::WriteAllLines($list,[string[]]$lines,[Text.UTF8Encoding]::new($false))
$out=Join-Path $Destination 'Désinstaller Lounge.exe'
$flags=@('/target:winexe')
$sources=@("$PSScriptRoot\PortableScope.cs","$PSScriptRoot\Moka.cs","$PSScriptRoot\Goodbye.cs")
if($Preview){$flags+='/define:PREVIEW';$out=Join-Path $BuildWork 'Preview.exe'}
if($Test){
    $flags=@('/target:exe')
    $sources=@("$PSScriptRoot\PortableScope.cs","$PSScriptRoot\RemovalTests.cs")
    $out=Join-Path $BuildWork 'RemovalTests.exe'
}
& "$net\csc.exe" /nologo /platform:x64 /optimize /codepage:65001 "/out:$out" $flags "/win32icon:$icon" "/resource:$list,contents" "/resource:$Portrait,moka" "/lib:$net\WPF" /reference:PresentationCore.dll /reference:PresentationFramework.dll /reference:WindowsBase.dll /reference:System.Xaml.dll $sources
if($LASTEXITCODE -ne 0){throw 'Compilation impossible.'}
Get-Item -LiteralPath $out | Select-Object Name,Length
