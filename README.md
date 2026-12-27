<p align="center"><img src="docs/lounge/lounge.svg" alt="Lounge pour Windows x64 · 3.0.0" width="100%"></p>

<h1 align="center">Ton cinéma chez toi. Tes amis à une pause près.</h1>

<p align="center"><a href="https://nawflix-duo.awflix--uo.workers.dev/site/">Découvrir Lounge</a>　·　<a href="CHANGELOG-3.0.0.md">Les nouveautés de la V3</a>　·　<a href="https://github.com/Nawfelll/Nawflix-TV">Version Android TV</a></p>

**Nawflix devient Lounge.** Prépare une soirée avec tes amis, retrouve tes films sur grand écran et regarde le même épisode à distance avec Lounge Together. Une application libre et gratuite pour Windows x64, développée par Nawfel.

## Télécharger Lounge pour Windows

| Sur ton PC | Fichier à lancer |
| --- | --- |
| Première installation | **[Installer Lounge 3.0.0](https://github.com/Nawfelll/Nawflix-Desktop/releases/download/v3.0.0/Lounge-Installation-3.0.0-Windows-x64.exe)** |
| Nawflix ou Lounge est déjà installé | **[Mettre à jour vers Lounge 3.0.0](https://github.com/Nawfelll/Nawflix-Desktop/releases/download/v3.0.0/Lounge-MAJ-3.0.0-Windows-x64.exe)** |

Choisis un seul fichier. Les deux EXE contiennent la même application. Moka accompagne l’installation et la mise à jour. Windows peut afficher un avertissement, les fichiers ne sont pas signés.

Le numéro **3.6.0** dans les programmes installés correspond au paquet technique de la V3. Il permet de mettre à jour les alphas 3.5.x. L’application affiche **3.0.0** et réutilise le dossier Nawflix.

## Dans le salon

| Le film de ce soir | Le tirage au sort |
| --- | --- |
| ![Le salon avec son écran et ses affiches](docs/lounge/groupe.webp) | ![Moka et l’urne entre les deux propositions](docs/lounge/urne.webp) |
| **Ta carte Lounge** | **Le calendrier des séances** |
| ![Profil, portrait et coups de cœur](docs/lounge/profil344.webp) | ![Choix du film et de l’heure](docs/lounge/date.webp) |

*Captures de la version de développement Windows avec des profils de démonstration.*

## Une soirée avec Lounge Together

1. **Choisissez un film.** Proposez vos titres dans le salon. À deux, Moka peut trancher. À partir de trois membres, votez pour les propositions des autres.
2. **Donnez-vous rendez-vous.** Choisissez une date dans Soirée et invitez des amis ou le groupe.
3. **Ouvrez une salle.** Une personne lance Lounge Together et communique le code aux autres. Chacun ouvre sa propre copie du même titre. Privilégiez la même édition.
4. **Lancez la séance.** La lecture, les pauses et la position se synchronisent entre Windows et Android TV.

Lounge ne fournit aucun film ni aucune série. Utilise tes fichiers, ton serveur multimédia ou des extensions compatibles auxquels tu as légalement accès. La salle ne transmet pas la vidéo aux autres participants.

## Ton profil

Le compte Google donne accès à Lounge. Dans Profil, choisis ton portrait, ton identifiant et tes coups de cœur. Passe par Confidentialité pour décider qui voit ta présence, le titre en cours, ton historique et tes notes. La migration depuis un ancien compte Nuvio se fait dans l’application Windows.

Sur PC, active la billetterie du salon pour conserver les coupons de tes séances et organise les Lounge Awards en fin d’année. Pour partager ton activité sur Discord avec Moka, active Discord Rich Presence dans les paramètres avancés.

## Compiler sur Windows

Prévois un JDK 21, Git LFS, Visual Studio avec les outils C++, le SDK WebView2 et les bibliothèques libmpv. Renseigne tes paramètres locaux dans `local.properties`. Ne publie pas tes clés privées. Les scripts de création des installateurs se trouvent dans `scripts/windows-updater`.

```powershell
git lfs pull
.\gradlew.bat :composeApp:packageReleaseMsi --no-configuration-cache
Copy-Item .\composeApp\build\compose\binaries\main-release\msi\Nawflix-3.6.0.msi .\Lounge.msi
cscript.exe //nologo .\scripts\windows-updater\LoungeLabels.vbs "$PWD\Lounge.msi"
.\scripts\windows-updater\build-fx.ps1 -Version 3.0.0 -Msi "$PWD\Lounge.msi" -Out "$PWD\Lounge-Installation.exe" -Installer
.\scripts\windows-updater\build-fx.ps1 -Version 3.0.0 -Msi "$PWD\Lounge.msi" -Out "$PWD\Lounge-MAJ.exe"
```

## Crédits et licence

Lounge pour Windows conserve la licence [GNU GPL v3](LICENSE) du projet d'origine. Les avis de licence et les crédits de NuvioMedia et des dépendances restent dans le code et l'application. Le code source modifié de chaque installateur Lounge est disponible sous le tag de sa release.

Ce logiciel est un client : il n'héberge ni contenu vidéo ni extension. Utilisez uniquement des sources auxquelles vous avez accès légalement.
