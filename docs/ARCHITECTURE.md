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

Réalisé (tâche 2.4) : `trip`, `waypoint` et `cached_route`, base `bifurk.db`. Les autres tables viendront
avec leurs jalons.

```
trip                            waypoint
─────────────────────────       ───────────────────────────
id            PK                trip_id      PK, FK → trip (CASCADE)
name                            position     PK, INT (0 = départ, n = arrivée)
bike_id       TEXT              title, detail TEXT
created_at, updated_at          lat, lon     REAL
variant_id, distance_m, duration_s, ascent_m   (rappel de la variante choisie, ou NULL)

cached_route
─────────────────────────────────
key             PK   empreinte SHA-256 : serveur, profil et son contenu, réglages du vélo, points
track           BLOB (points, altitudes et tags par voie, compressés : `TrackCodec`)
computed_at, used_at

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
- **Le cache est indépendant des trajets** : il sert aussi au trajet jamais enregistré. Il ne garde que
  la sortie du moteur ; classification, dénivelé et durée sont refaits à la lecture, donc toujours
  conformes aux règles actuelles. Un trajet GPX importé (jalon 7) aura sa propre table.
- `CachingRoutingEngine` : un résultat sert 7 jours (les segments changent chaque semaine). Plus ancien,
  il ne sert que si le serveur est injoignable, et la fiche l'indique avec sa date. Les 150 derniers
  résultats utilisés sont gardés. Le test du serveur dans les réglages passe outre (`@DirectEngine`).
- **Trajet en cours** : dans DataStore (`CurrentTripStore`), enregistré ou non, avec ses points vides ;
  il est repris à l'ouverture de l'application.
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
  `data_extraction_rules.xml`). Bouton « Enregistrer et tester ». Sur
  l'émulateur, l'adresse locale (`http://10.0.2.2:17777`) est proposée si aucun serveur n'est réglé. La clé est envoyée dans un
  en-tête, jamais dans l'URL, et n'apparaît pas dans les journaux. Le HTTP en clair n'est accepté
  que pour le serveur de développement (`10.0.2.2`, `127.0.0.1`). Une clé refusée (401/403)
  donne un message explicite, distinct d'une erreur réseau.
- Réalisé (tâche 5.1) : une image autonome (`ghcr.io/tutilus/bifurk-brouter`), lancée sur le VPS par un quadlet
  Podman du dépôt de configuration. Seul le chemin `/brouter` est relié ; la limite de débit passe avant la clé.
  Publication et vérification : `server/README.md`.
- Suite (décidé le 2026-12-23) : plusieurs utilisateurs. La clé commune suffit pour le routage, où rien n'est
  stocké ; le service de synchronisation (jalon 11) apportera les comptes.
- En développement, le serveur local n'écoute que sur `127.0.0.1` et n'exige pas de clé.

### Profils configurables

Ils se trouvent dans `profiles/`, à la racine du dépôt : le serveur monte ce dossier, et le build
Android le copie dans les assets (tâche `syncProfiles`). Mode d'emploi : `profiles/README.md`.

```
profiles/
  catalog.json            # variantes (ordre, libellé, fichier .brf) et réglages de coût par vélo
  bikes.json              # types de vélo, vélo par défaut, vitesses et effet de la pente (durée)
  safe.brf                # un profil BRouter par variante, paramétré par des variables
  balanced.brf
  short.brf
  touristic.brf           # hors catalogue pour l'instant
```

Chaque `.brf` déclare ses variables avec `assign … # %var% | description` ; `ProfileCatalog` réunit
les réglages du vélo et les envoie à chaque requête (`profile:var=valeur`). On obtient ainsi
l'équivalent d'**un profil par couple (variante, vélo)** sans écrire 12 fichiers presque identiques.
Ajouter une variante (rapide, VTT) revient à ajouter un `.brf` et une entrée JSON, **sans toucher au
code** : `RouteVariant` et `BikeType` sont des données, pas des énumérations. Une version future
pourra aussi charger des profils depuis le stockage de l'application.

Contenu des profils (tâche 1.5), dont les règles d'accès viennent de `trekking.brf` :
- **safe** : pistes et voies vertes au coût idéal, puis bandes cyclables, vélorues et zones de
  rencontre, puis chemins et rues ou petites routes calmes ; forte pénalité sur le trafic estimé (4 et
  plus), au-delà de 50 km/h et sur `primary`/`secondary` sans aménagement ;
  `trunk` sans piste et `motorway` interdits.
  Réglage du 2026-12-23 : les petites routes calmes coûtaient presque autant que les routes circulées, et la
  vitesse n'était pas prise en compte. Sur quatorze trajets (environ 500 km), les « autres voies » passent
  de 33 à 14 km pour 0,6 % de distance en plus, à part d'aménagements cyclables presque égale (51 % contre
  53 %) ; six autres trajets, gardés pour vérifier, ne changent pas (98 % sûrs).
- **short** : coût proche de la distance ; les accès interdits et les contresens restent exclus ou
  très pénalisés.
- **balanced** (« Optimisée », 2026-12-22) : équilibre entre les deux ; accepte rues et petites routes
  sans aménagement si le trajet raccourcit, évite le trafic et les routes à plus de 50 km/h.
- **touristic** (hors catalogue depuis le 2026-12-22, gardé pour plus tard : sécurité et agrément
  maximaux, au détriment de la distance) : itinéraires balisés (`route_bicycle_icn/ncn/rcn`), voies vertes, proximité de l'eau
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

## 5. Classification des tronçons (deux axes)

Refondue le 2026-12-22 après un essai réel (Cercy-la-Tour – Decize) comparé à geovelo.app : le premier
axe mélangeait la sécurité et le type d'aménagement, et une même véloroute changeait de catégorie
selon la façon dont OSM note l'accès des piétons.

Chaque tronçon reçoit **deux classes**, d'après ses tags OSM (`WaySpan.tags`), indépendamment du
profil de routage. Les règles sont dans `app/src/main/assets/segment-classification.json`, un fichier
embarqué et remplaçable. Elles sont **ordonnées et la première qui correspond gagne**.

### Type de voie

| Type | Règles OSM |
|---|---|
| **Voie verte** | `highway=cycleway` ouverte aux piétons (`foot=yes\|designated\|permissive`), ou chemin `bicycle=designated`, sans séparation |
| **Piste cyclable** | `highway=cycleway` sans piétons ou `segregated=yes` ; `cycleway*=track` |
| **Bande cyclable** | `cycleway*=lane` ; double-sens cyclable, à contresens seulement |
| **Voie partagée** | Vélorue, zone de rencontre, couloir bus-vélo, vélos représentés au sol, aire piétonne ouverte aux vélos |
| **Chemin** | `path\|track\|bridleway` sans désignation cyclable |
| **Voie piétonne** | Trottoir, aire piétonne, escaliers |
| **Route** | Tout le reste |

### Sécurité (affichée « Cyclabilité »)

| Catégorie | Règle | « % sécurisé » |
|---|---|---|
| **Voies cyclables** | Voie verte, piste, bande (quelle que soit la vitesse de la route) ou voie partagée | oui |
| **Hors chaussée** | Chemin ou voie piétonne | oui |
| **Faible circulation** | Sans aménagement, pas plus de 50 km/h connus, et : `residential`, `service`, `unclassified`, ou trafic estimé de 1 à 3 | oui |
| **Autres voies** | Plus de 50 km/h, ou trafic estimé de 4 à 7 | non |

- Le trafic est `estimated_traffic_class` (1 à 7), calculé par BRouter pour `tertiary`, `secondary` et
  `primary` ; les routes plus petites n'en ont pas. Un boulevard chargé limité à 30 est donc en « autres
  voies », et une petite route de campagne sans limitation indiquée en « faible circulation ».
- Les catégories comptées dans le « % sécurisé » sont un paramètre (`safeCategories`). La faible
  circulation y est depuis l'essai Cercy-la-Tour – Bourbon-Lancy (2026-12-22) : sur un tracé de même
  longueur, geovelo.app annonce 80 %, nos voies cyclables et petites routes calmes font 79 %.
- `safe.brf` fait passer le hors chaussée après tous les aménagements cyclables. Un trottoir interdit
  aux vélos garde la forte pénalité « vélo poussé ».
- Ces catégories qualifient des tronçons ; ce ne sont pas des variantes d'itinéraire.

**Variantes presque identiques** (`RouteSimilarity`) : si 97 % de chaque tracé passe à moins de 40 m de
l'autre, la fiche le signale. Les répartitions peuvent quand même différer : une petite route qui
longe la voie verte à 26 m n'est pas un aménagement cyclable.

### Format des règles

Une règle s'applique si toutes les conditions de `all`, au moins une de `any` et aucune de `none` sont
remplies. Une condition teste un tag : `in` (liste de valeurs), `min` ou `max` (nombre) ou `present`.

```json
{ "category": "OTHER", "name": "route à plus de 50 km/h", "all": [{ "tag": "travel:maxspeed", "min": 51 }] }
```

`SegmentClassifier` ajoute aux tags OSM des tags calculés **dans le sens de parcours** :
`travel:cycleway` et `travel:busway` (aménagements qui servent ce sens), `travel:contraflow` (double-sens
cyclable pris à contresens) et `travel:maxspeed`. Les règles de sécurité lisent aussi `way:type`, le type
de voie déjà trouvé.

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
  ordonnée). Il est rempli aux couleurs du tracé de la carte (`RouteSection`), quelle que soit la
  coloration choisie : la légende vaut pour les deux. Un appui ou un glissement place un repère
  (`cursorM`, distance depuis le départ) sur le profil et sur la carte ; un appui sur le tracé
  sélectionné fait l'inverse, un appui ailleurs l'efface. `TrackPath` convertit distance et position.
- **Pente** : mesurée sur 100 m autour de chaque pas du profil lissé, puis classée par tranches de 3 %
  (`SlopeClass`). Les descentes sont dans la première tranche : la coloration montre l'effort.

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
- **Panneaux** (tâche 2.5) : la carte d'abord. Un seul panneau est ouvert à la fois ; la saisie s'ouvre tant
  que le trajet est incomplet, puis se réduit.
  - Saisie : `WaypointPanel` ouvert, `WaypointRail` réduit (colonne d'icônes à gauche).
  - Résultat (`ResultSheet`), réduit : le trajet (« A → B → C », ou « A → … → C » faute de place), puis durée,
    distance, % sécurisé et répartition de la variante sélectionnée. Ouvert : onglets des variantes,
    chiffres, coloration en icônes (`RouteColoring`), profil et légende de la variante sélectionnée.
  - Les autres tracés restent en gris, à toucher pour les choisir. Le cadrage porte sur l'ensemble des
    tracés et sur l'écran, panneaux réduits : ouvrir un panneau ne rétrécit pas le trajet.
- **Points d'intérêt** (jalon 8) : `poi/build.py` produit un fichier pour toute la France, que `FilePoiStore` télécharge
  (`BuildConfig.POI_URL`) et relit au fil de l'eau à chaque recherche, sans le garder en mémoire.
  - `Corridor` range les segments du tracé dans une grille et donne, pour un point proche, sa distance au tracé et au départ.
  - `PoiViewModel`, à part de `PlanningViewModel`, suit la variante sélectionnée, l'accord, les catégories et la distance.
  - `PoiLayers` laisse MapLibre regrouper les points jusqu'au zoom 13. Les couleurs restent neutres : seule l'icône
    distingue les catégories, pour ne pas concurrencer les tracés.
- **Commandes de la carte** (`MapControls`) : zoom, vue d'ensemble (qui remet le nord en haut) et barre
  d'échelle, dans la partie visible entre les panneaux ; gestes habituels à deux doigts.

## 8. Flux de calcul

```
Waypoints + BikeType
  → CurrentTripStore.save()   (trajet en cours ; TripStore quand l'utilisateur enregistre)
  → PlanRoutesUseCase
      ├─ SegmentStore.missingTiles() ──(manquantes)→ proposer le téléchargement
      └─ pour chaque variante, en parallèle :
           ProfileCatalog.resolve(variant, bike) → ProfileRef + overrides
           CachingRoutingEngine.route()          → RoutedTrack (points + tags), du cache ou du serveur
           SegmentClassifier.classify(ways)      → segments(aménagement, surface)
           ElevationAnalyzer.analyze(points)     → D+, D−, profil lissé
           DurationModel.estimate(points, bike)  → durée
           RouteStats.aggregate()                → % sécurisé, répartition
  → StateFlow<PlannerUiState> → carte, onglets, graphiques
```

Export : `ComputedRoute` → `GpxWriter` → `ACTION_CREATE_DOCUMENT` (SAF) ou partage
(`FileProvider`). Il n'y a ni permission de stockage ni réseau.

## 9. Vie privée et permissions

| Permission | Usage |
|---|---|
| `INTERNET` | Tuiles, segments, géocodage, points d'intérêt (chacun avec un consentement à part, révocable dans les réglages) |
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
- **Réalisé** (tâche 3.1) : paquet `fr.bifurk.gpx`, sans dépendance à Android. `GpxWriter` écrit une trace ou un
  itinéraire, avec ou sans `<wpt>`, et l'attribution OSM dans `<copyright>`. `TrackSimplifier` applique
  Douglas-Peucker jusqu'à un nombre de points donné ; l'option n'est proposée qu'au-delà de 2 000 points, valeur
  provisoire en attendant l'essai sur le Bryton (3.2). Les altitudes sont celles de BRouter, non lissées : le D+
  recalculé par un compteur peut différer de celui de l'application.
  `GpxFiles` enregistre par le sélecteur d'Android, ou partage un fichier temporaire du cache (`FileProvider`).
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
- Commandes courantes dans `Taskfile.yml` (go-task, fourni par le flake) ; build avec `./gradlew` uniquement. Les versions sont centralisées dans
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
