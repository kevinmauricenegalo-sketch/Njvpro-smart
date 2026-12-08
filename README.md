# NJVPRO SMART — Projet Android & Android TV (Kotlin + Jetpack Media3 / ExoPlayer)

Application IPTV native complète (100 % vierge, sans chaînes préchargées) conçue pour **Android Mobile, Tablette, Android TV et Fire TV**, reproduisant le tableau de bord **NJVPRO SMART** et équipée du moteur vidéo natif **Jetpack Media3 (ExoPlayer)** sans restriction CORS ni blocage HTTP/HTTPS.

## Compilation automatique de l'APK depuis une tablette via GitHub Actions
Ce projet inclut déjà le workflow **`.github/workflows/build.yml`** ainsi que le script **`gradlew`**.
1. Crée un dépôt sur **GitHub** depuis le navigateur de ta tablette.
2. Envoie les fichiers extraits de ce ZIP dans le dépôt (en veillant à inclure le dossier caché `.github/workflows/build.yml`).
3. Va dans l'onglet **Actions** de ton dépôt : le workflow compile automatiquement l'APK et te permet de télécharger **`NJVPRO-SMART-APK`** (`app-debug.apk`) directement sur ta tablette.
