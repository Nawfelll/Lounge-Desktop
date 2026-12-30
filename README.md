<p align="center"><img src="docs/lounge/lounge.svg" alt="Lounge pour Windows x64 · 3.0.6" width="100%"></p>

<h1 align="center">Ton cinéma chez toi. Tes amis à une pause près.</h1>

<p align="center"><a href="https://nawflix-duo.awflix--uo.workers.dev/site/">Découvrir Lounge</a>　·　<a href="CHANGELOG-3.0.0.md">Les nouveautés de la V3</a>　·　<a href="https://github.com/Nawfelll/Lounge-TV">Version Android TV</a></p>

**Nawflix devient Lounge.** Prépare une soirée avec tes amis, retrouve tes films sur grand écran et regarde le même épisode à distance avec Lounge Together. Une application libre et gratuite pour Windows x64, développée par Nawfel.

## Lounge Server 3.0.3

**[Installer Lounge 3.0.6 pour Windows x64 · EXE](https://github.com/Nawfelll/Lounge-Desktop/releases/download/v3.0.6/Lounge-Installation-3.0.6-Windows-x64.exe)** · Application non signée · [Guide et nouveautés](CHANGELOG-3.0.6.md)

Ferme Lounge, ouvre le fichier téléchargé et clique sur **Installer Lounge**. Utilise ensuite **Lounge 3.0.6** dans le menu Démarrer. Dans **Paramètres → Lounge Server**, coche un dossier de vidéos et associe ta télé. Sur [Android TV 3.0.3](https://github.com/Nawfelll/Lounge-TV/releases/tag/v3.0.3), retrouve les titres sur ton réseau local. Le PC doit rester éveillé et la télé doit pouvoir lire les fichiers d’origine.

**Mises à jour** · Depuis la 3.0.3 ou une version plus ancienne, lance cet EXE une fois. À partir de la 3.0.4, les nouvelles versions se téléchargent et s’installent toutes seules.

> **Anciennes installations** — N’utilise pas l’ancien désinstalleur pour essayer cette version. Des fichiers voisins peuvent être supprimés si plusieurs applications partagent le même dossier. Pour retirer cette nouvelle installation, ouvre **Paramètres → Lounge → Sur ce PC → Désinstaller Lounge**. [Consulter le suivi Windows](SECURITE-WINDOWS.md)

Les deux anciens EXE 3.0.0 restent retirés après une alerte Defender sur le premier installateur. Le contrôle local de la version 3.0.1 n’a rien détecté. L’alerte initiale reste ouverte. En cas d’alerte, laisse le fichier bloqué.

Si tu as déjà exécuté un de ces fichiers, lance une [analyse complète avec Sécurité Windows](https://support.microsoft.com/fr-fr/windows/security/threat-malware-protection/virus-and-threat-protection-in-the-windows-security-app) et consulte [l’historique de protection](https://support.microsoft.com/fr-fr/windows/security/windows-security/protection-history-in-the-windows-security-app).

## Sur téléphone Android

**[Télécharger Lounge 3.0.6 pour téléphone Android · APK](https://github.com/Nawfelll/Lounge-Desktop/releases/download/v3.0.6/Lounge-3.0.6-Android-Telephone.apk)** · [Ce qu’il contient](CHANGELOG-3.0.6.md#lounge-sur-ton-téléphone-android)

Connecte-toi avec le même compte Google que sur ton PC. Il faut un téléphone 64 bits (arm64).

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

Prévois un JDK 21, Git LFS, Visual Studio avec les outils C++, le SDK WebView2 et les bibliothèques libmpv. Renseigne tes paramètres locaux dans `local.properties`. Ne publie pas tes clés privées. Pour produire le fichier d’installation, consulte [le guide Windows](scripts/windows-setup/README.md).

```powershell
git lfs pull
.\gradlew.bat :composeApp:createReleaseDistributable --no-configuration-cache
```

## Crédits et licence

Lounge pour Windows conserve la licence [GNU GPL v3](LICENSE) du projet d'origine. Les avis de licence et les crédits de NuvioMedia et des dépendances restent dans le code et l'application. Le code source modifié de chaque installateur Lounge est disponible sous le tag de sa release.

Ce logiciel est un client : il n'héberge ni contenu vidéo ni extension. Utilisez uniquement des sources auxquelles vous avez accès légalement.
