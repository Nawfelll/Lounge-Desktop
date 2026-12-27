Option Explicit
' Run on a new copy of the unsigned MSI before bundling, never on a live installation.
Dim wi,db,query,view,row,code
Set wi=CreateObject("WindowsInstaller.Installer")
Set db=wi.OpenDatabase(WScript.Arguments(0),1)
Set view=db.OpenView("SELECT `Value` FROM `Property` WHERE `Property`='UpgradeCode'")
view.Execute
Set row=view.Fetch
If row Is Nothing Then WScript.Quit 3
If UCase(row.StringData(1))<>"{9431C160-1B9E-416D-BBA0-19575DE299EB}" Then WScript.Quit 4
view.Close
For Each query In Array( _
 "UPDATE [Shortcut] SET [Name]='Lounge' WHERE [Name]='Nawflix'", _
 "UPDATE [Directory] SET [DefaultDir]='Lounge' WHERE [Directory_Parent]='ProgramMenuFolder' AND [DefaultDir]='Nawflix'", _
 "UPDATE [Property] SET [Value]='Lounge' WHERE [Property]='ProductName' AND [Value]='Nawflix'")
 Set view=db.OpenView(Replace(Replace(query,"[",Chr(96)),"]",Chr(96)))
 view.Execute
 view.Close
Next
db.Commit
