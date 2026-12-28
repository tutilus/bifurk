<h1 align="center">Bifurk</h1>

<p align="center">
  <img src="docs/design/logo/bifurk-icon.svg" alt="Logo de Bifurk : un chemin qui bifurque" width="128">
</p>

Application Android de planification d'itinéraires à vélo : plusieurs variantes (sécurisée,
optimisée, courte) comparées par durée, distance, dénivelé et part de voies cyclables, avec export GPX.

Documentation : [architecture](docs/ARCHITECTURE.md) · [ADR routage](docs/adr/0001-routing.md) ·
[charte graphique](docs/design/README.md).

## Installer sur un téléphone

Sans ordinateur ni adb, sur un téléphone `arm64` (Android 8 ou plus récent) :
1. Sur le téléphone, ouvrir la [dernière version](https://github.com/tutilus/bifurk/releases/latest) et
   télécharger `bifurk-x.y.z.apk`.
2. Ouvrir le fichier et autoriser le navigateur à installer des applications, si Android le demande.

Mise à jour : installer le nouvel APK par-dessus l'ancien ; les trajets et les réglages sont conservés. L'application
[Obtainium](https://github.com/ImranR98/Obtainium) peut signaler les nouvelles versions à partir de l'adresse du dépôt.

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

L'application n'a aucun serveur par défaut. Dans les réglages (icône aux trois curseurs),
saisissez l'adresse de votre serveur BRouter (HTTPS obligatoire) et sa clé, puis « Enregistrer et
tester ». Sur l'émulateur, l'adresse du serveur Docker local (`http://10.0.2.2:17777`, sans clé) est déjà
remplie tant qu'aucun serveur n'est enregistré ; un téléphone ne la propose jamais.

Le serveur doit avoir les profils de Bifurk ([`profiles/`](profiles/README.md)) : un serveur BRouter
standard ne suffit pas.

## Saisir un trajet

- Toucher le départ ou l'arrivée : recherche d'adresse, « Ma position » ou « Choisir sur la carte ».
- Le chevron réduit la saisie en colonne d'icônes ; toucher les points la rouvre.
- Bouton + pour ajouter une étape, ou appui long sur la carte. Dix points au plus.
- Appui long sur le tracé sélectionné, puis glisser : tire une nouvelle étape, pour faire passer le trajet ailleurs.
- Avec au moins une étape : croix pour retirer un point, poignée pour changer l'ordre.
- Glisser un marqueur sur la carte pour le déplacer.
- Type de vélo (musculaire ou électrique) : mémorisé, il change la durée et l'importance des montées.

« Ma position » demande l'autorisation de localisation d'Android. La position n'est envoyée qu'à votre
serveur de routage, comme point du trajet.

## Trajets et voyages

Trois onglets, en bas de l'écran : **Carte**, **Trajets** et **Voyages**.

- **Trajets** : un trajet y arrive seul quand vous l'exportez ou passez à un autre. L'historique garde les 50 derniers, sur ce
  téléphone ; le menu ⋮ de l'onglet l'efface. L'épingle conserve un trajet aussi longtemps que vous le voulez.
- Sur la carte, ouvrez le détail du trajet pour le conserver, le mettre à jour ou « Continuer en voyage » : il devient la
  première étape d'un nouveau voyage. « Nouveau trajet » (la croix de la saisie) vide la carte.
- **Voyages** : « Créer un voyage » le fait en trois temps.
  1. Les points : départ, arrivée et, si vous voulez, des lieux de passage (30 points au plus).
  2. Le chemin : comparez les variantes, puis tirez le tracé (appui long) pour passer ailleurs.
  3. Les étapes : choisissez les kilomètres par jour. Une étape les dépasse de 25 % au plus, et s'arrête de préférence à un lieu de
     passage tout proche. Glissez un arrêt pour le déplacer ; le cadenas le fixe. « Créer sans découper » saute ce temps.
- La page d'un voyage montre ses étapes numérotées et leurs chiffres. « Annuler » défait le dernier changement.
  - Toucher une étape sur la carte l'ouvre comme un trajet habituel ; « Enregistrer » garde les changements, raccorde les étapes
    voisines et revient au voyage. Dans la liste, un appui la met en avant.
  - Glisser un arrêt le long du tracé coupe ailleurs ; à l'écart, il y fait passer le parcours. Le toucher permet de le fixer ou de
    réunir les deux étapes.
  - Appui long sur le tracé : couper l'étape à cet endroit, ou glisser pour passer ailleurs.
  - Menu ⋮ : « Redécouper… » garde les arrêts fixes et les lieux de passage ; « Prolonger… » ajoute une étape, nouvelle ou déjà
    enregistrée. Une étape importée d'un fichier ne se coupe pas, et empêche de redécouper.
- **Où dormir** : touchez un arrêt, sur la page du voyage ou pendant le découpage. Vous choisissez un camping parmi les plus proches
  (15 km au plus), l'adresse d'un lieu réservé, ou un bivouac sur la carte. Le parcours y passe et l'arrêt devient fixe. Bifurk ne
  sait pas si un bivouac est permis. Les logements et les bivouacs ne sont ajoutés aux GPX que si vous le demandez ; le tracé, lui,
  y mène toujours.
- **Noms** : une étape et un arrêt se renomment. Avec votre accord, les arrêts prennent le nom de leur commune : leur position,
  arrondie à 1 km, est alors envoyée à Photon.
- « Mettre dans un voyage… », dans le menu ⋮ d'un trajet, l'ajoute à un voyage existant. Un trajet appartient à un seul voyage.
- « Remarque… », dans le menu ⋮ d'un voyage ou d'un trajet : un texte libre, gardé sur le téléphone et absent des fichiers GPX.
- « Exporter en GPX », dans le menu ⋮ d'un voyage : un fichier par trajet, numérotés dans l'ordre (« Loire 01 – Tonnerre –
  Cravant.gpx »), à enregistrer dans un dossier ou à partager ensemble. Les trajets jamais calculés le sont à ce moment-là.
- Un voyage terminé s'archive. En le supprimant, vous choisissez de garder ou non ses trajets.
- Le trajet en cours est retrouvé à la réouverture de l'application, même sans l'enregistrer.
- Un trajet déjà calculé s'affiche sans interroger le serveur pendant 7 jours. Si le serveur est
  injoignable, un calcul plus ancien est repris, avec sa date.
- Tout reste sur le téléphone, hors des sauvegardes Android : désinstaller l'application efface les trajets.

## Points d'intérêt

- Bouton à l'épingle, à droite de la carte : affiche ou masque les points d'eau, restaurants, boulangeries, cafés,
  toilettes publiques et campings autour de la variante sélectionnée.
- De loin, ils sont regroupés en zones avec leur nombre ; toucher une zone zoome dessus.
- Toucher un point ouvre sa fiche : distance depuis le départ, distance au tracé (à vol d'oiseau), horaires s'ils sont
  connus, et « Ajouter comme étape ».
- « Points d'intérêt au fil du trajet », dans le détail, les liste dans l'ordre ; en toucher un le montre sur la carte. Les
  traits sous le profil altimétrique indiquent où ils se trouvent.
- Une goutte signale de l'eau potable ; un robinet, un point d'eau dont la potabilité n'est pas indiquée.
- Réglages : catégories affichées et distance autour du trajet (500 m par défaut).
- **Alerte sur l'eau** : le résultat signale les portions de 30 km ou plus sans eau potable (seuil réglable, 0 pour ne
  plus être prévenu). Elle marche aussi quand les points sont masqués, une fois le fichier téléchargé. Les robinets à la
  potabilité inconnue ne comptent pas.
- **Alerte sur les campings** : le détail signale l'absence de camping à moins de 5 km de l'arrivée (réglable, 0 pour ne
  plus être prévenu), pour un trajet de 50 km ou plus qui ne revient pas à son départ.
- La première fois, l'application demande votre accord pour télécharger le fichier de toute la France (environ 2,6 Mo),
  qui sert ensuite hors ligne et se met à jour au plus une fois par semaine. Le trajet n'est jamais envoyé.

Données et publication : [`poi/`](poi/README.md).

## Lire le profil altimétrique

- Le profil est dans le détail de la variante sélectionnée : toucher le bandeau du résultat, ou le glisser vers le haut.
- Toucher le profil ou y glisser le doigt : distance, altitude et pente, avec le repère sur la carte.
- Toucher le tracé sélectionné sur la carte place le même repère ; toucher ailleurs l'efface.
- « Pente » colore le tracé par tranches de 3 % en montée ; les descentes comptent comme faciles.

## Exporter en GPX

- Bouton « Exporter en GPX », en bas du détail de la variante sélectionnée : enregistrer dans un dossier au
  choix, ou partager avec une autre application.
- « Trace » par défaut ; « Itinéraire » si le compteur ne lit pas la trace. Le départ, les étapes et l'arrivée sont
  ajoutés comme points de repère, sauf si vous décochez la case.
- « Ajouter les points d'intérêt affichés » exporte aussi, comme points de repère, ceux que montre la carte : réglez les
  catégories et la distance pour en limiter le nombre. Bryton Active les montre dans son
  menu POI : une coche pour les étapes, une goutte pour l'eau, une fourchette pour manger, un groupe de personnes pour les toilettes et les campings.
- Au-delà de 2 000 points, l'export propose d'alléger le tracé.
- Les fichiers suivent le schéma GPX 1.1. L'import dans Bryton Active fonctionne ; la lecture sur le
  compteur S800 n'est pas garantie.

## Importer un GPX

- « Importer un fichier GPX » dans le menu ⋮ de l'onglet « Trajets », ou depuis une autre application : ouvrir ou partager le fichier avec Bifurk.
- Le tracé s'affiche tel quel, sans calcul ni réseau, avec sa distance, son profil altimétrique et les points d'intérêt
  autour. Un GPX ne contient pas les types de voie : ni cyclabilité, ni part sécurisée. Il s'enregistre comme un trajet.
- « Recalculer avec Bifurk », dans le détail, garde jusqu'à dix points du tracé et calcule les variantes entre eux. Le tracé
  importé reste proposé à côté, sous le nom « Importé », pour comparer.
- D'un fichier à plusieurs tracés, seul le premier est lu. Les points de repère ne sont pas importés, sauf comme nom du
  départ et de l'arrivée.

## Limites connues

- En thème sombre, le fond de carte reste clair (style OpenFreeMap « liberty ») : les tracés, prévus
  pour un fond sombre, y sont moins contrastés.
- La durée est estimée d'après la pente et des vitesses moyennes (`profiles/bikes.json`), sans les
  arrêts aux feux. Le dénivelé vient d'altitudes SRTM lissées : comptez une marge de quelques
  dizaines de mètres, surtout en ville et près des ponts.
- La classification dépend des tags OSM et du trafic estimé par BRouter, qui n'est pas mesuré sur place.
- Les points d'intérêt valent ce que vaut OpenStreetMap : certains manquent ou ont fermé, et deux tiers des restaurants
  n'ont pas d'horaires. Sans fond de carte, les zones n'affichent pas leur nombre.
- La recherche d'adresse utilise l'instance publique de Photon (photon.komoot.io), prévue pour un
  usage modéré. Pour un usage régulier, auto-hébergez-la et changez `PHOTON_URL` dans
  `app/build.gradle.kts`.
- Sur l'émulateur avec rendu logiciel (`-gpu swiftshader_indirect`), la carte ne se redessine
  parfois qu'au premier geste : l'animation de cadrage semble ne pas avoir eu lieu. Ce défaut
  vient de l'émulateur, pas de l'application.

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

## Attribution

Police : Atkinson Hyperlegible Next, © The Atkinson Hyperlegible Next Project Authors, sous licence
SIL Open Font License 1.1 (`app/src/main/assets/licenses/`).

Code sous [licence MIT](LICENSE).

Données cartographiques © les contributeurs d'[OpenStreetMap](https://www.openstreetmap.org/copyright),
disponibles sous licence ODbL.
