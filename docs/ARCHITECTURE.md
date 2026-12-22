# Architecture de Bifurk

> Document de conception de la phase 1. Les éléments marqués **[À VALIDER]** attendent une décision.

## 1. Vue d'ensemble

Application Android (minSdk 26, targetSdk/compileSdk 35), en Kotlin, avec Jetpack Compose et
une architecture MVVM + Repository. Tout le calcul (routage, classification, dénivelé, GPX) se
fait **sur l'appareil**. Le réseau ne sert qu'à trois choses, chacune soumise à un consentement
explicite (voir §9) :
1. les tuiles de la carte ;
2. le téléchargement des segments de routage BRouter ;
3. la recherche d'adresse (géocodage).

```
┌───────────────────────── :app ─────────────────────────┐
│  Compose UI · Navigation · Thème · Injection (Hilt)    │
│  feature/planner  feature/recording  feature/regions   │
│  feature/library (trajets, import GPX)  settings       │
└───────────────┬────────────────────────────────────────┘
                │ ViewModels → UseCases / Repositories
┌───────────────▼──────────┐  ┌──────────────────────────┐
│ :core:data               │  │ :core:routing (Android)  │
│ Room, DataStore,         │  │ RoutingEngine (interface)│
│ Repositories,            │  │ BRouterEngine            │
│ gestion des segments     │  │ ProfileCatalog (assets)  │
└───────────────┬──────────┘  └────────────┬─────────────┘
                │                          │
┌───────────────▼──────────────────────────▼─────────────┐
│ :core:analysis (Kotlin/JVM pur, sans Android)          │
│ SegmentClassifier · ElevationAnalyzer · DurationModel  │
│ RouteStats · GpsFilter                                 │
├────────────────────────────────────────────────────────┤
│ :core:gpx (Kotlin/JVM pur)  GpxWriter · GpxReader      │
├────────────────────────────────────────────────────────┤
│ :core:model (Kotlin/JVM pur)  modèles du domaine       │
└────────────────────────────────────────────────────────┘
```

Les modules en **Kotlin/JVM pur** (`model`, `analysis`, `gpx`) se testent avec `./gradlew test`,
sans émulateur. Toute la logique métier qui doit être testée unitairement s'y trouve.

## 2. Organisation du dépôt (dépôt unique)

```
bifurk/
├── flake.nix, flake.lock, .envrc   environnement Nix
├── app/, core/…                     application Android (Gradle)
├── profiles/                        profils BRouter : source unique pour le serveur et l'app
├── server/                          BRouter en Docker, mise à jour des segments, déploiement
└── docs/
```

## 2 bis. Modules Gradle

| Module | Type | Contenu |
|---|---|---|
| `:app` | Android app | Activity, navigation Compose, écrans, ViewModels, câblage Hilt, service d'enregistrement |
| `:core:model` | JVM | `LatLon`, `Waypoint`, `BikeType`, `RouteVariant`, `TrackPoint`, `Segment`, `SafetyCategory`, `RouteStats`… |
| `:core:analysis` | JVM | Classification des tronçons (aménagement, surface), dénivelé et lissage, estimation de la durée, filtrage GPS, statistiques |
| `:core:gpx` | JVM | Export GPX 1.1 (XmlSerializer ou StAX), import GPX (parseur tolérant) |
| `:core:routing` | Android lib | Interface `RoutingEngine`, implémentation BRouter, catalogue de profils, conversion `OsmTrack` → `RoutedTrack` |
| `:core:data` | Android lib | Base Room, DAO, repositories, DataStore pour les préférences, gestion des segments (`SegmentStore`) |

Les écrans restent dans `:app` (dans des paquets `feature.*`) au début. On les sortira en modules
seulement si le temps de compilation l'exige.

## 3. Modèle du domaine et schéma Room

### Entités Room

```
trip                        waypoint
─────────────────────       ───────────────────────────
id            PK            id           PK
name                        trip_id      FK → trip (CASCADE)
bike_type     TEXT          position     INT   (ordre : 0 = départ, n = arrivée)
created_at, updated_at      lat, lon     REAL
                            label        TEXT  (adresse ou nom)
                            source       TEXT  (SEARCH | MAP_TAP | GPS | GPX)

computed_route                          route_class_share
─────────────────────────────────       ──────────────────────────
id              PK                      route_id   FK → computed_route (CASCADE)
trip_id         FK → trip (CASCADE)     axis TEXT (CYCLING|SURFACE), class TEXT
variant         TEXT (SAFE|SHORT|TOURISTIC|IMPORTED|…)  distance_m REAL
bike_type       TEXT
profile_id      TEXT  (ex. "safe/city")
profile_hash    TEXT  (pour savoir si le résultat est périmé)
waypoints_hash  TEXT
segments_version TEXT (date des .rd5 utilisés)
distance_m, ascent_m, descent_m, duration_s, safe_ratio
geometry        BLOB  (points lat/lon/ele, encodés : polyline6 + altitudes)
segments        BLOB  (tronçons : début, fin, catégorie, type de route, surface)
computed_at

recording                               recording_point
─────────────────────────────           ─────────────────────────────
id PK, name, bike_type                  recording_id FK (CASCADE), seq INT
started_at, ended_at                    time, lat, lon, ele, accuracy, speed
distance_m, moving_time_s, ascent_m…    kept BOOLEAN (résultat du filtre)

routing_region
─────────────────────────────
tile_name PK (ex. "E0_N45"), file_size, downloaded_at, remote_date, sha/etag
```

- Les tracés sont stockés en **BLOB compact** plutôt qu'en une ligne par point : un itinéraire
  peut contenir plus de 10 000 points, et on le lit toujours en entier.
- Un trajet importé depuis un GPX devient un `computed_route` de variante `IMPORTED`, ce qui
  permet de le comparer aux autres variantes avec le même code.
- **Préférences** : le plan prévoit Room. Je propose plutôt **DataStore (Preferences)** pour les
  réglages simples (type de vélo par défaut, consentements, unités), qui est l'outil prévu pour
  ça sur Android, et Room pour les données structurées. **[À VALIDER]**
- Phase 2 : une table `cost_preset` (poids par critère) et une colonne `constraints` (JSON) sur
  `trip` suffiront. Le schéma ne bloque pas cette évolution. Les migrations Room seront exportées
  (`exportSchema = true`) et testées.

## 4. Routage

### Interface

```kotlin
interface RoutingEngine {
    suspend fun route(request: RouteRequest): RouteResult   // annulable (coroutines)
    fun missingTiles(waypoints: List<LatLon>): Set<TileId>
}
data class RouteRequest(val waypoints: List<LatLon>, val profile: ProfileRef,
                        val overrides: Map<String, String> = emptyMap())
data class RoutedTrack(val points: List<TrackPoint>,      // lat, lon, ele
                       val ways: List<WaySpan>)           // intervalle de points + tags OSM
```

Implémenté (tâche 1.4) : `route()` seulement ; `missingTiles` viendra avec le moteur embarqué.
`RemoteBRouterEngine` lit la sortie GeoJSON : la géométrie donne les points et leur altitude, et
chaque ligne de `messages` donne une `WaySpan` (tags OSM, longueur, point de fin).

Deux implémentations (voir l'ADR 0001, option D) :
- `RemoteBRouterEngine` : appelle un `brouter-server` en HTTP (GeoJSON), avec un consentement et une URL configurable ;
- `EmbeddedBRouterEngine` : utilise les tuiles `.rd5` téléchargées, hors-ligne.

Un `RoutingEngineSelector` choisit le moteur : le serveur si le réseau est disponible et le
consentement donné, l'embarqué si les tuiles sont présentes, et une erreur explicite sinon. Le
dépôt contiendra un dossier `server/` (`docker-compose.yml`, script de téléchargement des
segments, profils partagés avec l'application via un lien symbolique ou une copie au build).

Le moteur ne connaît que la notion de profil. Les variantes (sécurisé, court, touristique) et
les types de vélo sont traduits en profils par le `ProfileCatalog`. Les 3 variantes sont calculées
**en parallèle** (une coroutine par variante) et s'affichent au fur et
à mesure qu'elles arrivent.

### Accès au serveur (décidé le 2026-12-21)

Le serveur de routage n'est **pas public** : il ne répond qu'à qui connaît son adresse **et** sa
clé d'API.
- Côté serveur : BRouter n'expose aucun port ; Traefik termine le HTTPS et rejette toute requête
  sans clé valide, sur toutes les routes (`/brouter`, `/brouter/profile`…), avec une limite de
  débit. Mécanisme retenu (tâche 1.4) : **authentification HTTP Basic**, utilisateur `bifurk`, la
  clé comme mot de passe. Traefik la vérifie nativement (middleware `basicAuth`, empreinte
  htpasswd) et répond 401, que l'application distingue d'une panne.
  La clé vient d'un fichier `.env` non versionné.
- Côté application : aucune adresse de serveur ni clé par défaut. L'utilisateur saisit l'URL et la
  clé dans les réglages (DataStore, exclu des sauvegardes et transferts Android :
  `data_extraction_rules.xml`). Bouton « Enregistrer et tester » ; en version de développement,
  un bouton remplit l'adresse du serveur local (`http://10.0.2.2:17777`). La clé est envoyée dans un
  en-tête, jamais dans l'URL, et n'apparaît pas dans les journaux. Le HTTP en clair n'est accepté
  que pour le serveur de développement (`10.0.2.2`, `127.0.0.1`). Une clé refusée (401/403)
  donne un message explicite, distinct d'une erreur réseau.
- En développement, le serveur local n'écoute que sur `127.0.0.1` et n'exige pas de clé.

### Profils configurables

Ils se trouvent dans `profiles/`, à la racine du dépôt : le serveur monte ce dossier, et le build
Android le copie dans les assets (tâche `syncProfiles`). Mode d'emploi : `profiles/README.md`.

```
profiles/
  catalog.json            # variantes (ordre, libellé, fichier .brf) et réglages de coût par vélo
  bikes.json              # types de vélo, vélo par défaut, vitesses et effet de la pente (durée)
  safe.brf                # un profil BRouter par variante, paramétré par des variables
  short.brf
  touristic.brf
```

Chaque `.brf` déclare ses variables avec `assign … # %var% | description` ; `ProfileCatalog` réunit
les réglages du vélo et les envoie à chaque requête (`profile:var=valeur`). On obtient ainsi
l'équivalent d'**un profil par couple (variante, vélo)** sans écrire 12 fichiers presque identiques.
Ajouter une variante (rapide, VTT) revient à ajouter un `.brf` et une entrée JSON, **sans toucher au
code** : `RouteVariant` et `BikeType` sont des données, pas des énumérations. Une version future
pourra aussi charger des profils depuis le stockage de l'application.

Contenu des profils (tâche 1.5), dont les règles d'accès viennent de `trekking.brf` :
- **safe** : pistes et voies vertes au coût idéal, puis bandes cyclables, vélorues et zones de
  rencontre, puis rues lentes sans aménagement ;
  forte pénalité sur `primary`/`secondary` sans aménagement et sur le trafic estimé ;
  `trunk` sans piste et `motorway` interdits.
- **short** : coût proche de la distance ; les accès interdits et les contresens restent exclus ou
  très pénalisés.
- **touristic** : itinéraires balisés (`route_bicycle_icn/ncn/rcn`), voies vertes, proximité de l'eau
  ou de la forêt (`estimated_river_class`, `estimated_forest_class`, présents dans les segments
  de brouter.de), et pénalité sur le trafic.
- Les bandes et pistes sont lues **dans le sens de parcours** (`cycleway:left/right`).
- `processUnusedTags` renvoie tous les tags OSM, dont la classification a besoin (§5).
- Une seule passe de recherche (`pass2coefficient = -1`), pour la vitesse ; détail dans les fichiers.

### Segments (données de routage)

- `SegmentStore` télécharge les `.rd5` depuis `https://brouter.de/brouter/segments4/` (l'URL est
  configurable) **après consentement**, dans `filesDir/segments4/`.
- L'écran « Régions » montre une grille de tuiles sur la carte, avec la taille, la date et un
  bouton de mise à jour.
- Avant un calcul, `missingTiles()` vérifie que les tuiles nécessaires sont présentes. Si ce n'est
  pas le cas, l'application propose de les télécharger.

## 5. Classification des tronçons (deux axes, sur le modèle de Géovélo)

Chaque tronçon reçoit **deux classes indépendantes**, calculées à partir de ses tags OSM (fournis
par BRouter dans `WaySpan.tags`). La classification ne dépend pas du profil de routage : le même
classifieur sert pour les itinéraires calculés et importés. Les règles sont dans
`app/src/main/assets/segment-classification.json`, un fichier embarqué et remplaçable.
Pour chaque axe, les règles sont **ordonnées et la première qui correspond gagne**.

### Axe 1 : aménagement cyclable (sert au « % sécurisé »)

Correspondance avec les tags OSM (catégories validées le 2026-12-18, « voie lente » ajoutée le 2026-12-22) :

| Catégorie | Règles OSM proposées |
|---|---|
| **Piste cyclable** | `highway=cycleway` (sauf si `foot=designated` sans `segregated=yes`) ; `cycleway[:left/:right/:both]=track` ; `highway=path\|footway` avec `bicycle=designated` et `segregated=yes` |
| **Voie dédiée** | `cycleway*=lane` (bande cyclable) ; double-sens cyclable (`cycleway*=opposite*`, ou `oneway=yes` avec `oneway:bicycle=no`), **seulement dans le sens à contresens** |
| **Voie cyclable partagée** | Voie verte : `highway=path\|footway\|track` avec `bicycle=designated`, ou `cycleway` avec `foot=designated`, non séparée ; vélorue (`bicycle_road=yes` / `cyclestreet=yes`) ; couloir bus-vélo (`cycleway*=share_busway`, ou `busway*=lane` avec vélos autorisés) ; `highway=living_street` (zone de rencontre) ; `highway=pedestrian` avec `bicycle=yes\|designated` ; `cycleway*=shared_lane` (vélos représentés au sol) |
| **Hors chaussée** | Sans voitures ni aménagement cyclable : `highway=path\|track\|footway\|bridleway\|pedestrian\|steps` (chemins, trottoirs, aires piétonnes) |
| **Voie lente** | Rues et routes sans aménagement : routes à 50 km/h ou moins (zone 30 comprise), rues sans limitation indiquée en agglomération, `residential` et `service` |
| **Autres voies** | Uniquement les routes sans aménagement à plus de 50 km/h : `maxspeed` > 50, ou aucune limitation indiquée hors agglomération (80 km/h par défaut) |

- **% sécurisé** = distance en (piste + voie dédiée + voie partagée + hors chaussée) / distance totale. C'est la
  définition « % de voies cyclables », élargie au hors chaussée. La fiche affiche aussi le détail des six catégories.
  La liste des catégories comptées est un paramètre (`safeCategories`) du fichier de configuration.
- Décidé le 2026-12-18 : le double-sens cyclable est une voie dédiée ; la vélorue et le couloir
  bus-vélo sont des voies partagées.
- **Double-sens cyclable, sens normal** : dans le sens de circulation des voitures, la rue n'a pas
  d'aménagement. Le tronçon est donc classé par les autres règles. BRouter indique le sens de
  parcours par `reversedirection=yes`.
- Décidé le 2026-12-22 : une rue en **zone 30** sans aménagement ne compte pas dans le « % sécurisé ».
  Avec toutes les routes sans aménagement à 50 km/h ou moins, elle forme la catégorie « voie lente »,
  affichée à part et avec sa propre couleur.
- Précisé le 2026-12-22 : « autres voies » ne contient que les routes sans marquage à plus de 50 km/h.
  Sans `maxspeed`, l'agglomération est reconnue par `estimated_town_class` (BRouter) : sur nos trajets
  de test, 97 % ou plus des routes ainsi repérées et de vitesse connue sont à 50 ou moins.
- Décidé le 2026-12-22 : les chemins et trottoirs forment la catégorie « **hors chaussée** ». Elle compte
  dans le « % sécurisé », mais `safe.brf` la fait passer après tous les aménagements cyclables. Un
  trottoir interdit aux vélos garde la forte pénalité « vélo poussé ».
- « Voie lente » est une catégorie de tronçon, pas une variante d'itinéraire.
- Une **bande cyclable** compte comme sécurisée, quelle que soit la vitesse de la route.
- Le **niveau de trafic** (type de route, trafic estimé) ne sert pas à cet axe. Il reste un
  critère de **coût** dans les profils de routage, pour éviter les grands axes.

### Axe 2 : type de voie (surface), affiné plus tard

Première version simple, à affiner ensuite :

| Type | Règles OSM proposées |
|---|---|
| **Route** | Revêtement (`surface=asphalt\|paved\|concrete\|paving_stones…`, ou pas de surface et `highway` routier ou `cycleway`) |
| **Chemin** | `highway=path\|track\|footway\|bridleway` avec un revêtement compacté ou correct (`compacted`, `fine_gravel`, `tracktype=grade1/2`) |
| **Voie en terre ou abîmée** | `surface=ground\|dirt\|earth\|mud\|grass\|sand\|gravel\|pebblestone\|unpaved`, `tracktype=grade3-5`, `smoothness=bad` ou pire |
| **Autres** | Pavés (`sett`, `cobblestone`), escaliers, bacs, surface inconnue sur un chemin… |

Cet axe alimente une seconde barre de répartition et une coloration alternative du tracé. Plus
tard, il servira aux critères de surface de la phase 2 (éviter les pavés, préférer l'asphalte).

### Format des règles

Une règle s'applique si toutes les conditions de `all`, au moins une de `any` et aucune de `none` sont
remplies. Une condition teste un tag : `in` (liste de valeurs), `min` ou `max` (nombre) ou `present`.

```json
{ "category": "OTHER", "name": "route à plus de 50 km/h", "all": [{ "tag": "travel:maxspeed", "min": 51 }] }
```

`SegmentClassifier` ajoute aux tags OSM des tags calculés **dans le sens de parcours** :
`travel:cycleway` et `travel:busway` (aménagements qui servent ce sens), `travel:contraflow` (double-sens
cyclable pris à contresens) et `travel:maxspeed`.

### Données importées

Une trace GPX importée n'a pas de tags. On la recale par un routage BRouter de point en point
avec le profil « court ». Le résultat est approximatif (voir les limites).

## 6. Dénivelé, altimétrie et durée

- **Source** : l'altitude de chaque point vient de BRouter (SRTM intégré dans les `.rd5`). Pour un
  GPX importé sans `<ele>`, on la complète par le routage de suivi (voir §5), sans fichier SRTM à
  part en phase 1. L'interface `ElevationProvider` permettra d'ajouter un lecteur SRTM `.hgt` plus tard.
- **Lissage** : (1) on rééchantillonne le profil à pas constant (10 m) ; (2) on applique une
  moyenne glissante sur environ 50 m ; (3) on cumule avec une **hystérésis** : on ne compte une
  montée ou une descente que lorsqu'elle dépasse un seuil (5 m par défaut, paramètre
  d'`ElevationAnalyzer` ; 3 m laissait passer trop de bruit sur les trajets plats). Les tests
  utilisent des profils synthétiques (plat bruité, montée régulière, dents de scie).
- **Durée** : `DurationModel` lit `bikes.json` (vitesse sur le plat, vitesse minimale en montée,
  vitesse maximale en descente, ainsi qu'un coefficient pour l'assistance électrique) et calcule la
  vitesse par pas de 10 m selon la pente, à partir d'une table pente → facteur de vitesse. Les arrêts
  (feux, pauses) et le revêtement ne sont pas pris en compte.
  Simple, testable et réglable sans toucher au code.
- **Graphique** : un composant Compose Canvas dessine le profil (distance en abscisse, altitude en
  ordonnée, remplissage coloré selon la pente). Un appui ou un glissement sur le graphe envoie un
  `selectedDistance` au ViewModel, qui place un marqueur sur la carte (et inversement).

## 7. Carte et interface

- **Charte graphique** (validée le 2026-12-21) : aplats inspirés de la nature, sans ombre ; jetons et
  règles dans [`docs/design/`](design/README.md), thème Compose dans `ui/theme/`.
- **MapLibre Native Android**. Le tracé est une `LineLayer` dont la couleur dépend d'une propriété
  `cycling`, `surface` ou `grade` (expression `match`/`interpolate`). Les variantes non sélectionnées sont
  grisées et restent sélectionnables d'un appui.
- **Tuiles [À VALIDER]** : les serveurs `tile.openstreetmap.org` ont une
  [politique d'usage](https://operations.osmfoundation.org/policies/tiles/) qui déconseille un usage
  intensif par une application et interdit le préchargement. Pour du développement ou un usage
  personnel, c'est acceptable. Au-delà, il vaut mieux des tuiles vectorielles d'un fournisseur qui
  l'autorise (par exemple OpenFreeMap, gratuit et sans clé, ou MapTiler, avec une clé) ou
  auto-hébergées. Le style est un fichier JSON configurable. L'attribution « © OpenStreetMap
  contributors » (ODbL) reste toujours visible.
- **Saisie** : barre d'étapes en haut (départ, étapes, arrivée) que l'on réordonne par
  glisser-déposer et supprime par glissement. Bouton « Choisir sur la carte », qui passe la carte
  dans un mode visible (bandeau et réticule central, puis validation). Appui long pour ajouter une
  étape. Les marqueurs se déplacent par glisser-déposer, ce qui relance le calcul après 500 ms.
- **Saisie, telle que réalisée** (tâche 2.1) : `Stops` (immuable, 10 points au plus) porte l'ordre et les
  rôles. Une étape s'ajoute par le bouton ou par un appui long (insérée là où elle allonge le moins),
  se retire par une croix et se déplace par sa poignée. Les marqueurs se glissent (`MarkerDrag`) et
  le calcul repart au lâcher. Un point pris sur la carte est nommé par ses coordonnées : pas de
  géocodage inverse, le consentement ne couvrant que le texte saisi.
- **Position actuelle** : `SystemLocationSource`, une demande ponctuelle à `LocationManager`, avec
  l'autorisation Android demandée à l'appui sur « Ma position ».
- **Géocodage** (tâche 1.3) : il n'existe pas de géocodage hors-ligne léger. `PhotonGeocoder`
  interroge Photon (komoot, données OSM) **en ligne, après consentement**, derrière l'interface
  `Geocoder`. L'URL est dans `BuildConfig.PHOTON_URL` (instance publique pendant le développement,
  auto-hébergeable). Autocomplétion à partir de 3 caractères, 300 ms après la dernière frappe,
  résultats orientés par le centre de la carte. Repli prévu : appui sur la carte (jalon 2).
- **Comparaison** (tâche 1.8) : les trois tracés sur la carte, les non sélectionnés en gris, à toucher pour
  les choisir ; une ligne par variante dans la fiche (durée, distance, D+/D−, % sécurisé, barre de
  répartition), puis la légende de la variante sélectionnée et le choix de coloration
  (`RouteColoring` : aménagement ou type de voie). La carte est cadrée sur l'ensemble des tracés.

## 8. Flux de calcul

```
Waypoints + BikeType
  → TripRepository.save()
  → PlanRoutesUseCase
      ├─ SegmentStore.missingTiles() ──(manquantes)→ proposer le téléchargement
      └─ pour chaque variante, en parallèle :
           ProfileCatalog.resolve(variant, bike) → ProfileRef + overrides
           RoutingEngine.route()                 → RoutedTrack (points + tags)
           SegmentClassifier.classify(ways)      → segments(aménagement, surface)
           ElevationAnalyzer.analyze(points)     → D+, D−, profil lissé
           DurationModel.estimate(points, bike)  → durée
           RouteStats.aggregate()                → % sécurisé, répartition
           RouteRepository.save(ComputedRoute)   (cache : waypoints_hash + profile_hash)
  → StateFlow<PlannerUiState> → carte, onglets, graphiques
```

Export : `ComputedRoute` → `GpxWriter` → `ACTION_CREATE_DOCUMENT` (SAF) ou partage
(`FileProvider`). Il n'y a ni permission de stockage ni réseau.

## 9. Vie privée et permissions

| Permission | Usage |
|---|---|
| `INTERNET` | Tuiles, segments, géocodage (chacun avec un consentement à part, révocable dans les réglages) |
| `ACCESS_FINE_LOCATION` / `COARSE` | Position actuelle, enregistrement |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION` | Service d'enregistrement (API 34+) |
| `POST_NOTIFICATIONS` | Notification de l'enregistrement en cours (API 33+) |

- La localisation utilise le **`LocationManager` du système**, sans Google Play Services : pas de
  dépendance propriétaire, et l'application fonctionne sur les ROM sans GMS.
- Pas d'analytics, pas de rapports de plantage envoyés à un serveur.
- L'écran de premier lancement explique les trois usages réseau, et l'utilisateur les active
  séparément.

## 10. Enregistrement GPS

- `RecordingService`, un service de premier plan de type `location`, avec une notification et une
  action d'arrêt. Les points sont écrits dans Room par lots, pour ne rien perdre si le processus
  est tué.
- Filtre (`GpsFilter`, dans `:core:analysis`, testé) : rejet si la précision dépasse 25 m, rejet
  si la vitesse implicite est aberrante (plus de 25 m/s), distance minimale de 3 m entre deux
  points, détection des arrêts (pour calculer le temps en mouvement). Un lissage de Kalman pourra
  venir plus tard.
- Statistiques : distance, temps total et en mouvement, vitesses moyenne et maximale, D+/D−
  (même analyseur que pour les itinéraires). Export GPX en `<trk>` avec `<time>`.

## 11. GPX

- **Export** : GPX 1.1, avec `creator="Bifurk"`, les `<metadata>`, un `<wpt>` par étape, un
  `<trk><trkseg>` avec `<ele>`, et optionnellement un `<rte>` (paramètre). Le Bryton S800 accepte
  des « routes » GPX ou FIT via Bryton Active. **Quelle structure il préfère (trk ou rte, gestion des
  wpt, nombre maximal de points) reste à tester sur un vrai appareil**. Le writer propose donc des
  options (`trk` seul, `trk+wpt`, `rte`, simplification Douglas-Peucker jusqu'à N points).
- **Tests** : validation contre `gpx.xsd` 1.1 (dans les ressources de test,
  `javax.xml.validation`), aller-retour export → import, caractères spéciaux.
- **Import** : on lit `trk`/`rte`/`wpt` de façon tolérante (GPX 1.0 et 1.1). Le résultat devient
  une variante `IMPORTED`, comparée aux variantes calculées.

## 12. Tests

| Module | Outils | Exemples |
|---|---|---|
| `:core:analysis` | JUnit 5, Kotest assertions | règles de classification, cas limites, D+/D− sur profils synthétiques, filtre GPS |
| `:core:gpx` | JUnit 5 + validation XSD | export valide, aller-retour, fichiers réels d'autres applications |
| `:core:routing` | JUnit 5 (JVM) + petit `.rd5` de test | résolution de profils, conversion `OsmTrack` → `RoutedTrack` |
| `:core:data` | Robolectric ou tests instrumentés | DAO, migrations Room |
| `:app` | Compose UI tests (quelques-uns) | ViewModel du planificateur avec un faux `RoutingEngine` |

Commandes : `./gradlew test` (JVM), `./gradlew connectedAndroidTest` (émulateur).

## 13. Environnement et build

- Flake Nix : JDK 17, SDK Android (platform 35, build-tools 35.0.0, emulator), adb, git, déclarés
  via `androidenv.composeAndroidPackages` (`allowUnfree` et l'acceptation de la licence SDK sont
  nécessaires). Le `shellHook` vérifie `JAVA_HOME`, `ANDROID_HOME` et `ANDROID_SDK_ROOT`.
- Build avec `./gradlew` uniquement. Les versions sont centralisées dans
  `gradle/libs.versions.toml`.
- AGP doit lire le SDK en lecture seule depuis le store Nix. Il faudra peut-être définir
  `android.aapt2FromMavenOverride` avec l'`aapt2` du SDK Nix, ce qui est un piège classique sous
  NixOS. On le vérifiera à la tâche 0.

## 14. Dépendances envisagées (à valider)

| Dépendance | Rôle | Licence |
|---|---|---|
| BRouter (core, mapaccess, expressions, codec, util) | Routage | MIT (à confirmer) |
| MapLibre Native Android | Carte | BSD-2-Clause |
| AndroidX (Compose, Lifecycle, Navigation, Room, DataStore, Core) | Socle | Apache 2.0 |
| Hilt / Dagger | Injection | Apache 2.0 |
| kotlinx.coroutines, kotlinx.serialization | Asynchronisme, JSON | Apache 2.0 |
| OkHttp 4.12 (+ MockWebServer en test) | Géocodage, puis routage distant et segments | Apache 2.0 |
| JUnit 5, Kotest assertions, Robolectric (tests) | Tests | EPL 2.0 / Apache 2.0 / MIT |
| gpx.xsd (Topografix) | Schéma de test | Libre d'usage |
| Atkinson Hyperlegible Next (police variable, embarquée) | Typographie de la charte | SIL OFL 1.1 |

Pas de Google Play Services. Les graphiques (barre de répartition, profil) sont dessinés en Compose
Canvas, donc sans bibliothèque de graphiques.

## 15. Limites connues (phase 1)

- Le géocodage demande le réseau.
- La classification dépend de la qualité du tagging OSM et des tags conservés par BRouter.
- Le « % sécurisé » d'une trace importée est approximatif (recalage par routage).
- Pas de tuiles hors-ligne en phase 1 : le calcul fonctionne hors-ligne, mais le fond de carte peut
  être vide sans réseau. MapLibre permet des régions hors-ligne si le fournisseur de tuiles le permet.
