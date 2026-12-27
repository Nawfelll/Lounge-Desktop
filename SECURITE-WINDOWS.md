# Lounge pour Windows · suivi des téléchargements

## Installation Windows 3.0.3

La version Windows est maintenant distribuée sous forme d’un seul [EXE](https://github.com/Nawfelll/Lounge-Desktop/releases/tag/v3.0.3). L’installeur place l’application dans un répertoire réservé au compte Windows et refuse de fusionner avec une installation différente. Il ne lance aucun ancien désinstalleur. **Ne désinstalle pas les anciennes éditions pour changer de version.** Le risque de suppression de fichiers voisins reste présent pour les anciens désinstalleurs.

Le retrait se demande dans **Paramètres → Lounge → Sur ce PC → Désinstaller Lounge**. Le composant interne attend la confirmation et l’arrêt de Lounge, vérifie le repère et les empreintes des fichiers, puis retire les composants reconnus et les dossiers vides. Les profils et fichiers personnels restent en place. Voir [le périmètre et les tests](scripts/windows-setup/README.md).

L’installeur est non signé. Les notifications de mise à jour ouvrent le téléchargement officiel dans le navigateur. Lounge n’exécute pas le fichier téléchargé. En cas d’alerte, laisse le fichier bloqué.

## Historique de la copie portable 3.0.3

La première édition se lançait depuis un dossier extrait. Pour passer à la nouvelle édition, ferme cette copie, conserve son dossier et ouvre l’EXE officiel une fois. Les deux éditions ont le même numéro et la mise à jour ne sera pas proposée automatiquement entre elles.

## Préversion publique 3.0.0 R3

La [R3](https://github.com/Nawfelll/Lounge-Desktop/releases/tag/v3.0.0-r3) est disponible séparément en préversion non signée. Son empreinte SHA-256 est `19f7d2e8a1096109cd293abdc74074a31f1d6f2e3db516283772371f64c297b2`. Le contrôle Defender local de cette révision n’a rien détecté. Les exigences de signature pour la diffusion stable et la suspension des mises à jour automatiques restent en vigueur.

## Alerte concernant la version 3.0.0

L’installation et la mise à jour Windows ont été retirées. Microsoft Defender a signalé un cheval de Troie sur l’installateur chez un utilisateur. Le rapport VirusTotal communiqué pour ce même fichier affichait trois détections sur 61 moteurs. Le diagnostic reste ouvert. Ne pas exécuter ces fichiers, les restaurer ou créer d’exception antivirus.

| Fichier retiré | SHA-256 |
| --- | --- |
| Lounge-Installation-3.0.0-Windows-x64.exe | `b40104250fffd2b29a19e2144542f30eb8247374ba73197e33e1de84c139ddbe` |
| Lounge-MAJ-3.0.0-Windows-x64.exe | `4d1308982601944f74110df7f727ea2ffd0ce37448f2e70ef6fc78794bf7ad91` |

Les deux empreintes concordent avec les fichiers publiés sur GitHub et avec les copies locales. Les deux EXE contiennent exactement le même MSI. La lecture hors ligne du MSI a permis de retrouver ses 293 fichiers, dont 140 JAR. Le contrôle local de l’installateur avec Defender et les définitions 1.467.201.0 n’a pas reproduit la détection. Les fichiers natifs extraits n’ont pas déclenché d’alerte lors du contrôle local. Ces résultats ne permettent pas de conclure à un faux positif. Aucune analyse dynamique du fichier signalé n’a été effectuée pendant cet examen.

Si tu as exécuté le fichier, lance une [analyse complète](https://support.microsoft.com/fr-fr/windows/security/threat-malware-protection/virus-and-threat-protection-in-the-windows-security-app). Conserve uniquement le nom de la menace, la version de Defender, l’heure et le nom du fichier pour le diagnostic. Ne publie pas les captures contenant le nom de ta session, les URL temporaires de téléchargement ou tes données personnelles.

## Historique des contrôles de l’ancien MSI 3.0.0

- La personnalisation des raccourcis partagés par PowerShell et la demande de droits administrateur associée sont supprimées. L’icône Windows est gérée par le paquet.
- L’installation vérifie l’empreinte du MSI avant de fermer Lounge et maintient le fichier ouvert en lecture pendant la transaction. La révision R3 accorde explicitement la lecture des fichiers temporaires au compte Windows de l’installation. Les droits d’écriture restent réservés aux administrateurs et au système.
- En cas d’échec de Windows Installer, R3 affiche le code principal et, lorsque Windows le fournit, un code plus précis. « Copier le diagnostic » copie la version, le type d’installation, les codes, une étape connue, la progression et les éventuels indicateurs de fichier occupé ou d’espace disque. Aucune transmission automatique. Le programme tente de supprimer le journal temporaire à la fin de l’opération. Ne pas partager le journal brut.
- Le code [1603](https://learn.microsoft.com/fr-fr/troubleshoot/windows-server/application-management/msi-installation-error-1603) peut avoir plusieurs causes. Pour examiner un échec antérieur sans relancer le fichier, ouvrir l’Observateur d’événements, puis Journaux Windows → Application. Chercher la source MsiInstaller à l’heure de l’échec et relever uniquement le code détaillé concernant Lounge.
- La récupération et l’installation de mises à jour Windows depuis l’application sont suspendues dans ces sources. Les anciennes versions installées ne sont pas modifiées à distance.
- Les contrôles de publication exigent une signature valide, un horodatage et une analyse locale de chacun des trois fichiers. Ils ne remplacent pas l’analyse de la détection d’origine.

## Avant toute nouvelle diffusion de l’ancien MSI

1. Obtenir le nom exact de la détection Microsoft et faire examiner l’original par [Microsoft Security Intelligence](https://www.microsoft.com/en-us/wdsi/filesubmission). Pour un fichier qui dépasse la limite du formulaire, une organisation disposant de [Defender pour point de terminaison](https://learn.microsoft.com/en-us/defender-endpoint/admin-submissions-mde) peut demander une analyse par empreinte. Documenter la conclusion et corriger la cause avant la remise en ligne.
2. Choisir un éditeur vérifié. Pour un projet libre, étudier les [conditions de SignPath Foundation](https://signpath.org/terms). Une [signature individuelle](https://ssl.com/fr/products/software-integrity/code-signing/iv/) permet de signer sous son identité après validation. Conserver la clé sur le dispositif sécurisé ou chez le prestataire. Ne jamais déposer la clé, les codes ou le certificat privé dans le projet.
3. Recompiler depuis un environnement propre et vérifier l’origine des outils, des JAR et des bibliothèques natives. Signer le lanceur Windows avant l’empaquetage. Appliquer les libellés définitifs au MSI, puis signer et horodater le MSI. Construire ensuite les deux EXE avec ce MSI signé. Signer et horodater les EXE en dernier.
4. Si le certificat est accessible via le magasin de certificats Windows, utiliser [SignTool du SDK Windows](https://learn.microsoft.com/en-us/windows/win32/seccrypto/signtool). Les variables ci-dessous désignent l’empreinte publique du certificat, le serveur d’horodatage RFC 3161 indiqué par le prestataire et le fichier final de chaque étape. Pour une signature hébergée, utiliser la procédure du prestataire.

```powershell
signtool sign /sha1 $EmpreinteCertificat /fd SHA256 /tr $ServeurHorodatage /td SHA256 $Fichier
signtool verify /pa /v $Fichier
```

5. Tester chaque artefact final sur Windows isolé, protections activées. Faire contrôler les trois fichiers avant toute publication. La commande suivante refuse les fichiers non signés.

```powershell
./scripts/windows-updater/Test-WindowsRelease.ps1 -Msi $Msi -Installer $Installation -Updater $MiseAJour -PublisherThumbprint $EmpreinteCertificat
```

6. Ne réactiver les mises à jour Windows qu’après examen de la détection et mise en place d’une vérification de l’éditeur au téléchargement. Publier les empreintes des fichiers définitifs. Un nouveau fichier signé peut encore déclencher [un avertissement de réputation SmartScreen](https://learn.microsoft.com/en-us/windows/apps/package-and-deploy/smartscreen-reputation).
