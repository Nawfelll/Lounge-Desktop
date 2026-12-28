# Lounge 3.0.5 pour Windows x64

Le seul fichier à distribuer est `Lounge-Installation-3.0.5-Windows-x64.exe`. Le lanceur dépend de son environnement Java et ne fonctionne pas isolément.

## Construction

Depuis la racine du dépôt, sur Windows x64 avec JDK 21, .NET Framework 4.8, Python 3.11 ou supérieur et les prérequis du projet, utilise un répertoire de travail neuf et distinct des dossiers de l’application.

```powershell
$work = Join-Path $env:TEMP ("lounge-build-" + [guid]::NewGuid())
$out = Join-Path $work "out"
.\gradlew.bat "-Plounge.windows.setup=true" "-Pnuvio.desktop.versionName=3.0.5" "-Pnuvio.desktop.versionCode=32" :composeApp:createReleaseDistributable :composeApp:desktopTest --tests "*LoungeInstallationTest" --tests "*PortableNoticeTest" --tests "*LoungeHostTest" --tests "*AppUpdaterRepositoryTest"
python scripts/windows-setup/build.py preview $work $out
python scripts/windows-setup/build.py build $work $out
python scripts/windows-setup/build.py test $work $out
```

La commande de test ouvre le contenu du véritable paquet, vérifie les empreintes, simule une réinstallation et teste le retrait dans un répertoire temporaire dédié. Le test utilise un raccourci local, remplace le composant de maintenance par son propre binaire de test et n’écrit pas dans le registre. Il conserve les traces du test dans son dossier témoin. Il ne valide pas toute l’interface de Windows. Vérifier également l’installation et la désinstallation sur une session de test indépendante.

## Périmètre

- Installation pour le compte courant dans `%LOCALAPPDATA%\Programs\Lounge Desktop\3.0.5`. Aucun droit administrateur demandé. Le chemin n’est pas saisi par l’utilisateur.
- Les fichiers sont vérifiés dans un dossier de préparation avant son renommage. Un dossier cible déjà présent est accepté seulement si tous les composants correspondent. Aucune fusion ni suppression de l’ancienne installation.
- Un raccourci apparaît dans le menu Démarrer. Une entrée par version est déclarée sous HKCU. Les applications installées de Windows peuvent appeler `Lounge.exe --uninstall`.
- **Paramètres → Lounge → Sur ce PC → Désinstaller Lounge** fonctionne sans compte. La confirmation est obligatoire. En cas d’annulation, la fenêtre reste ouverte. Après confirmation, l’application se ferme normalement et le composant de maintenance attend sa fermeture.
- Le composant privé est lancé depuis un dossier temporaire pour libérer les fichiers de l’application. Une copie temporaire peut subsister si le processus principal s’arrête avant son nettoyage.
- Le composant utilise le repère intégré, une liste interne et les empreintes des fichiers. Les fichiers modifiés sont conservés. Les liens, les fichiers verrouillés et les emplacements inattendus interrompent le contrôle. Seuls des dossiers vides peuvent être retirés. Aucun chemin de suppression ne peut être fourni en argument.
- L’ancien MSI n’est jamais invoqué. Les comptes, leur stockage, les répertoires partagés et les installations antérieures restent à part. Depuis la 3.0.4, Lounge télécharge l’installeur de la nouvelle version publiée, vérifie son empreinte, le lance avec `--update` puis redémarre. Il attend la fin du film en cours.

Le fichier d’empreinte est destiné au contrôle d’intégrité. Le binaire de cette édition est non signé.
