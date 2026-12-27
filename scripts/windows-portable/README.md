# Lounge 3.0.3 pour Windows

Le format portable garde son lanceur et son environnement Java dans un répertoire dédié. La racine du paquet contient le guide et le désinstalleur. Les données de profil habituelles sont conservées.

1. Construire la distribution avec Gradle et la tâche :composeApp:createReleaseDistributable depuis la racine du projet.
2. Exécuter Prepare.ps1 -Destination <nouveau-dossier> avec un chemin absolu local qui n’existe pas encore.
3. Exécuter Build-Removal.ps1 -Destination <même-dossier> -BuildWork <dossier-de-travail> avec un dossier de travail séparé. Le portrait de Moka est inclus par défaut. Le manifeste embarqué associe l’outil à cette copie grâce à un repère unique et aux empreintes des fichiers. Reconstruire cet outil à chaque nouveau paquet.
4. Archiver le répertoire complet avec son repère et les deux exécutables. Vérifier la décompression, le lanceur et les tests sur une copie de travail avant diffusion.

Le mode -Preview compile un rendu hors écran. Le mode -Test construit un programme de validation réservé à un dossier témoin jetable de préfixe fixture-. La vérification contrôle les liens physiques, les fichiers verrouillés et modifiés, le repère et les autres fichiers. Le désinstalleur livré ne possède aucun mode automatique. Il agit uniquement sur le dossier Lounge adjacent, ignore les installations antérieures, contrôle les fichiers avant le retrait et utilise le même descripteur pour valider puis retirer chaque élément. Seuls les dossiers vides de la liste attendue peuvent ensuite être retirés.

Ne jamais appeler l’ancien désinstalleur MSI depuis ce paquet.
