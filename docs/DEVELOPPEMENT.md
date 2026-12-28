# Développer Bifurk

Compiler, essayer et publier l'application. Voir aussi l'[architecture](ARCHITECTURE.md), la
[décision sur le routage](adr/0001-routing.md), la [charte graphique](design/README.md), le [serveur](../server/README.md), les
[profils](../profiles/README.md) et les [points d'intérêt](../poi/README.md).

## Prérequis

1. Installer [Nix](https://nixos.org/download/) et activer les flakes
   (`experimental-features = nix-command flakes` dans `~/.config/nix/nix.conf`).
2. Entrer dans l'environnement de développement :
   ```sh
   nix develop          # ou, avec direnv + nix-direnv : direnv allow
   ```
   Le shell fournit JDK 17, le SDK Android (platform 35, build-tools 35.0.0, émulateur et image
   x86_64), adb et git, et définit `JAVA_HOME`, `ANDROID_HOME` et `ANDROID_SDK_ROOT`. Un
   avertissement s'affiche si l'une de ces variables manque.
3. Compiler :
   ```sh
   task build            # « task » seul liste toutes les commandes
   ```
4. Docker (avec le démon démarré) pour le serveur de routage local.

Notes :
- Le SDK est déclaré dans `flake.nix`. N'utilisez pas `sdkmanager`, car le store Nix est en lecture
  seule : modifiez `composeAndroidPackages`, puis lancez `nix flake lock`.
- Les commandes courantes sont dans `Taskfile.yml`, qui appelle les scripts du dépôt et le Gradle Wrapper
  (`./gradlew`).
- Les flakes ne voient que les fichiers suivis par git : faites `git add` après avoir créé un fichier Nix.
- Android Studio : pointez-le vers le SDK de `$ANDROID_HOME` (lancez-le depuis `nix develop`).

## Émulateur et appareil

Émulateur (image AOSP Android 15 sans services Google, plus légère ; GPU de la machine, 4 Go de RAM) :
```sh
task emulator:create              # une fois : crée l'AVD « bifurk »
task emulator                     # dans un autre terminal ; GPU NVIDIA si présent (comme prime-run), sinon le GPU intégré
task install                      # attend la fin du démarrage, installe et lance Bifurk
```
- `task emulator` indique à l'émulateur de Nix les pilotes graphiques du système : seul, il ne
  les trouve pas hors de NixOS et retombe sur un rendu logiciel très lent. Options, après `--` : `--intel` (GPU
  intégré, moins de chauffe), `--soft` (rendu logiciel, dernier recours).
- Premier démarrage à froid : environ 1 min 30. Fermez l'émulateur par la croix de sa fenêtre : son
  état est enregistré et les démarrages suivants ne prennent que quelques secondes.

Téléphone : activez le débogage USB, branchez-le, vérifiez avec `adb devices`, puis
`task install`. Pour revoir l'écran de premier lancement : `adb shell pm clear fr.bifurk.debug`.

La version de développement s'appelle « Bifurk dev » : elle s'installe à côté de la version signée, avec ses propres
trajets et réglages.

## Tests

```sh
task test                         # tests unitaires, sans émulateur
```

## Serveur de routage

```sh
task server:segments              # une fois : télécharge une tuile de données
task server:up                    # démarre le serveur local, http://127.0.0.1:17777
```

L'application n'a aucun serveur par défaut. Sur l'émulateur, l'adresse du serveur local (`http://10.0.2.2:17777`, sans clé) est déjà
remplie tant qu'aucun serveur n'est enregistré ; un téléphone ne la propose jamais. Ailleurs, HTTPS est obligatoire.

Le serveur doit avoir les profils de Bifurk ([`profiles/`](../profiles/README.md)) : un serveur BRouter standard ne suffit pas.

## Bon à savoir

- La recherche d'adresse utilise l'instance publique de Photon (photon.komoot.io), prévue pour un usage modéré. Pour un usage régulier,
  auto-hébergez-la et changez `PHOTON_URL` dans `app/build.gradle.kts`.
- Avec le rendu logiciel (`--soft`), la carte ne se redessine parfois qu'au premier geste : l'animation de cadrage semble ne pas avoir
  eu lieu. Ce défaut vient de l'émulateur, pas de l'application.
- Les vitesses qui servent à estimer la durée sont dans `profiles/bikes.json`.

## Versions

Une seule version pour l'application et le serveur, gérée par
[release-please](https://github.com/googleapis/release-please) d'après les commits de `main`. Ils suivent donc
[Conventional Commits](https://www.conventionalcommits.org/fr/), en français :
- `feat: …` pour une nouveauté, `fix: …` pour une correction : ils donnent une nouvelle version ;
- `docs:`, `test:`, `refactor:`, `chore:`, `ci:` : sans effet sur la version ;
- un changement incompatible se marque d'un `!` (`feat!: …`). Un réglage de profil est un `feat` ou un `fix`.

release-please tient à jour une demande de fusion avec la version et `CHANGELOG.md`, à ne pas modifier à la main.
La fusionner crée l'étiquette `v1.2.3`, publie l'image du serveur et joint l'APK signé à la version GitHub.

### Clé de signature de l'APK

- `task apk:key` crée la clé, une seule fois, dans `~/.config/bifurk/` (hors du dépôt). **Sauvegardez ses deux
  fichiers** : sans eux, plus aucune mise à jour ne s'installe par-dessus l'application.
- Pour la CI, deux secrets du dépôt GitHub : `APK_KEY` (`base64 -w0 ~/.config/bifurk/release.p12`) et
  `APK_KEY_PASSWORD` (contenu de `release.password`). S'ils manquent, seule la tâche `apk` échoue ; on peut la relancer.
- `task apk` compile le même APK en local, dans `build/apk/`. Pour essayer la version réduite sur l'émulateur :
  `scripts/release-apk.sh -Pbifurk.abi=x86_64`.
