[CmdletBinding()]
param([Parameter(Mandatory)][string]$Msi, [switch]$Prepare)
$ErrorActionPreference = 'Stop'
$path = (Get-Item -LiteralPath $Msi).FullName
if ([IO.Path]::GetExtension($path) -ne '.msi') { throw 'MSI expected' }
if ($Prepare -and (Get-AuthenticodeSignature -LiteralPath $path).Status -ne 'NotSigned') { throw 'Modify unsigned build output only' }
$wi = New-Object -ComObject WindowsInstaller.Installer
$db = $wi.OpenDatabase($path, [int]$Prepare.IsPresent)
function Invoke-TableQuery([string]$sql) {
    $v = $db.OpenView($sql.Replace('[',[string][char]96).Replace(']',[string][char]96))
    try {
        $null = $v.Execute()
        if ($sql -notlike "SELECT *") {return}
        while ($row = $v.Fetch()) {
            $columns = foreach ($i in 1..($row.FieldCount())) { $row.StringData($i) }
            $columns -join '|'
        }
    } finally { $null = $v.Close() }
}
function Require-Value([string]$query,[string]$expected) {
    $rows = @(Invoke-TableQuery $query)
    if ($rows.Count -ne 1 -or $rows[0] -cne $expected) { throw "Unexpected MSI data for $query got ($rows) expected ($expected)" }
}
Require-Value "SELECT [Value] FROM [Property] WHERE [Property]='UpgradeCode'" '{9431C160-1B9E-416D-BBA0-19575DE299EB}'
Require-Value "SELECT [Directory_Parent],[DefaultDir] FROM [Directory] WHERE [Directory]='INSTALLDIR'" 'ProgramFiles64Folder|Nawflix'
$version = [version](Invoke-TableQuery "SELECT [Value] FROM [Property] WHERE [Property]='ProductVersion'")
if ($version -lt [version]'3.6.3') { throw 'Unsafe legacy version. Build a new package.' }
$first = $Prepare -and !(Invoke-TableQuery "SELECT [Action] FROM [CustomAction] WHERE [Action]='LoungeFixedPath'")
$guard = 'NOT Installed AND (JP_UPGRADABLE_FOUND OR JP_DOWNGRADABLE_FOUND)'
$fixedPath = '[ProgramFiles64Folder]Nawflix'
if ($first) {
    # Never call the previous product's cached uninstall sequence. Fail closed even
    # if its registration is incomplete and FindRelatedProducts cannot see it.
    Invoke-TableQuery "DELETE FROM [InstallExecuteSequence] WHERE [Action]='RemoveExistingProducts'"
    Invoke-TableQuery "DELETE FROM [InstallExecuteSequence] WHERE [Action]='WixRemoveFoldersEx'"
    Invoke-TableQuery "DELETE FROM [CustomAction] WHERE [Action]='WixRemoveFoldersEx'"
    Invoke-TableQuery 'DELETE FROM [WixRemoveFolderEx]'
    # Resolve the fixed directory before CostFinalize in both silent and UI installs.
    $v = $db.OpenView("INSERT INTO [CustomAction] ([Action],[Type],[Source],[Target]) VALUES ('LoungeFixedPath',51,'INSTALLDIR',?)".Replace('[',[string][char]96).Replace(']',[string][char]96))
    $record = $wi.CreateRecord(1)
    $record.StringData(1) = $fixedPath
    $v.Execute($record)
    $null = $v.Close()
    Invoke-TableQuery "INSERT INTO [CustomAction] ([Action],[Type],[Target]) VALUES ('LoungeBlockLegacy',19,'Existing installation detected. Do not uninstall. Contact Lounge support.')"
    foreach ($table in 'InstallExecuteSequence','InstallUISequence') {
        Invoke-TableQuery "INSERT INTO [$table] ([Action],[Condition],[Sequence]) VALUES ('LoungeBlockLegacy','$guard',27)"
        Invoke-TableQuery "INSERT INTO [$table] ([Action],[Condition],[Sequence]) VALUES ('LoungeFixedPath','NOT Installed',950)"
    }
    $dialogs = $db.OpenView("SELECT * FROM [ControlEvent] WHERE [Argument]='InstallDirDlg'".Replace('[',[string][char]96).Replace(']',[string][char]96))
    $dialogs.Execute()
    while ($eventRow=$dialogs.Fetch()) {
        $eventRow.StringData(4) = $(if ($eventRow.StringData(2) -eq 'Back') {'WelcomeDlg'} else {'VerifyReadyDlg'})
        $dialogs.Modify(4,$eventRow)
    }
    $dialogs.Close()
    Invoke-TableQuery "UPDATE [Shortcut] SET [Name]='Lounge' WHERE [Name]='Nawflix'"
    Invoke-TableQuery "UPDATE [Directory] SET [DefaultDir]='Lounge' WHERE [Directory_Parent]='ProgramMenuFolder' AND [DefaultDir]='Nawflix'"
    Invoke-TableQuery "UPDATE [Property] SET [Value]='Lounge' WHERE [Property]='ProductName'"
    $info = $db.SummaryInformation(1)
    $info.Property(9) = [guid]::NewGuid().ToString('B').ToUpperInvariant()
    $info.Persist()
}
Require-Value "SELECT [Value] FROM [Property] WHERE [Property]='ProductName'" 'Lounge'
Require-Value "SELECT [Type],[Source],[Target] FROM [CustomAction] WHERE [Action]='LoungeFixedPath'" "51|INSTALLDIR|$fixedPath"
Require-Value "SELECT [Type] FROM [CustomAction] WHERE [Action]='LoungeBlockLegacy'" '19'
foreach ($table in 'InstallExecuteSequence','InstallUISequence') {
    Require-Value "SELECT [Condition],[Sequence] FROM [$table] WHERE [Action]='LoungeBlockLegacy'" "$guard|27"
    Require-Value "SELECT [Condition],[Sequence] FROM [$table] WHERE [Action]='LoungeFixedPath'" 'NOT Installed|950'
    if (Invoke-TableQuery "SELECT [Action] FROM [$table]" | Where-Object { $_ -match 'RemoveExistingProducts|RemoveFoldersEx' }) {throw 'Destructive action'}
}
if (Invoke-TableQuery 'SELECT * FROM [WixRemoveFolderEx]') {throw 'Recursive cleanup rule'}
if (Invoke-TableQuery 'SELECT [Target] FROM [CustomAction]' | Where-Object {$_ -match 'RemoveFoldersEx'}) {throw 'Recursive action'}
foreach ($file in Invoke-TableQuery 'SELECT [FileName],[DirProperty] FROM [RemoveFile]') {
    if ($file -ne '|dir17c280cf5ff9377d8211233c7e48dc56') {throw "Unexpected cleanup rule $file"}
}
Require-Value "SELECT [Attributes] FROM [Upgrade] WHERE [ActionProperty]='JP_UPGRADABLE_FOUND'" '257'
Require-Value "SELECT [Attributes] FROM [Upgrade] WHERE [ActionProperty]='JP_DOWNGRADABLE_FOUND'" '1'
if ($first) { $db.Commit() }
Write-Output "Lounge MSI $version verified"
