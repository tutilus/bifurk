# Architecture de Bifurk

Application Android (minSdk 26, targetSdk 35) en Kotlin et Jetpack Compose, en MVVM. Un serveur BRouter calcule les
tracés ; tout le reste (classification, dénivelé, durée, points d'intérêt, GPX) se fait **sur le téléphone**.

## 1. Vue d'ensemble

```
        écrans Compose (ui)  ←  StateFlow  ←  ViewModels
                                                  │
        ┌──────────────────────┬──────────────────┴───┐
   data (sources)       analysis (calculs)        gpx (export)
        │                      │                      │
        └──────────────────────┴── model ─────────────┘
        │
   Room · DataStore · fichiers · réseau (OkHttp)
```

### Dépôt

| Dossier | Contenu |
|---|---|
| `app/` | L'application, en un seul module Gradle |
| `profiles/` | Profils BRouter, variantes et vélos : source unique pour le serveur et l'application |
| `poi/` | Catégories et extraction des points d'intérêt |
| `server/` | BRouter en conteneur, mise à jour des données de routage |
| `scripts/`, `Taskfile.yml` | Commandes courantes |
| `docs/` | Ce document, les décisions d'architecture (`adr/`) et la charte graphique (`design/`) |

### Paquets de `fr.bifurk`

| Paquet | Rôle |
|---|---|
| `model` | Modèles du domaine |
| `analysis` | Classification, dénivelé, durée, ressemblance des tracés, bande autour du trajet |
| `gpx` | Écriture GPX et simplification du tracé |
| `data.routing` | Moteur de routage, cache, catalogue des profils |
| `data.db`, `data.trips` | Base Room, trajets enregistrés, trajet en cours |
| `data.settings` | Préférences, consentements, serveur (DataStore) |
| `data.geocoding`, `data.location`, `data.poi`, `data.export`, `data.net` | Recherche d'adresse, position, points d'intérêt, fichiers GPX, HTTP |
| `ui.planning`, `ui.map`, `ui.poi`, `ui.settings`, `ui.consent` | Écrans et carte |
| `ui.theme`, `ui.format` | Charte graphique, mise en forme des textes |

`model`, `analysis` et `gpx` ne dépendent pas d'Android, câblage Hilt mis à part : leurs tests n'ont pas besoin d'émulateur. Les sources de données
sont derrière des interfaces, remplacées par des versions factices dans les tests des ViewModels. Hilt fait le câblage.

## 2. Flux de calcul

```
points du trajet + vélo + consentement + serveur
  → PlanningViewModel     un changement annule le calcul en cours et en lance un autre
      pour chaque variante, en parallèle :
        ProfileCatalog.resolve(variante, vélo)  → profil et réglages
        CachingRoutingEngine.route()            → RoutedTrack, du cache ou du serveur
        RouteAnalyzer.analyze()                 → RouteStats
            SegmentClassifier   sécurité, type de voie, % sécurisé
            ElevationAnalyzer   D+, D−, profil lissé
            DurationModel       durée
  → StateFlow<PlanningUiState> → carte, fiche, profil
```

Chaque variante s'affiche dès qu'elle est prête. `RouteSimilarity` signale deux variantes presque identiques : 97 % de
chaque tracé à moins de 40 m de l'autre. Leurs répartitions peuvent différer : une petite route qui longe une voie verte
n'est pas un aménagement cyclable.

## 3. Données enregistrées

### Base Room (`bifurk.db`)

```
trip                            waypoint
─────────────────────────       ───────────────────────────
id            PK                trip_id      PK, FK → trip (CASCADE)
name                            position     PK, INT (0 = départ, le plus grand = arrivée)
bike_id       TEXT              title, detail TEXT
                                stay         TEXT ou NULL (`Stay` : camping, logement, bivouac)
created_at, updated_at          lat, lon     REAL
variant_id, distance_m, duration_s, ascent_m   (rappel de la variante choisie, ou NULL)
uid           TEXT, unique      (UUID, pour une future synchronisation)
journey_id    FK → journey (SET NULL), journey_rank INT   (voyage et place dedans, ou NULL)
imported      BOOL              (tracé venu d'un fichier, dans trip_track)
note          TEXT              (remarque, vide s'il n'y en a pas)
arrival       TEXT              (`StopKind` : pourquoi l'étape s'arrête là)
pinned        BOOL              (faux : historique, limité à 50)

trip_track
─────────────────────────
trip_id       PK, FK → trip (CASCADE)
track         BLOB (`TrackCodec`)

journey
─────────────────────────
id            PK
uid           TEXT, unique
name, archived, note, created_at, updated_at
km_per_day    INT ou NULL       (dernier découpage)

cached_route
─────────────────────────────────
key             PK   empreinte SHA-256 : serveur, profil et son contenu, réglages du vélo, points
track           BLOB (points, altitudes et tags par voie, compressés : `TrackCodec`)
computed_at, used_at
```

- Un tracé tient dans un **BLOB** plutôt qu'en une ligne par point : il peut dépasser 10 000 points et se lit toujours en entier.
- **Le cache est indépendant des trajets** : il sert aussi au trajet jamais enregistré. Il ne garde que la sortie du
  moteur ; l'analyse est refaite à la lecture, donc toujours conforme aux règles actuelles.
- `CachingRoutingEngine` : un résultat sert 7 jours, car les données du serveur changent chaque semaine. Plus ancien, il
  ne sert que si le serveur est injoignable, et la fiche l'indique avec sa date. Les 150 derniers résultats utilisés
  sont gardés. Le test du serveur dans les réglages passe outre (`@DirectEngine`).
- **Voyages** : `JourneyDao` renumérote les trajets à chaque déplacement. `MIGRATION_1_2` les ajoute sans toucher aux trajets.
- Le schéma est versionné dans `app/schemas/`. Pas de migration destructive : la base contient les trajets de l'utilisateur.

### Ailleurs

- **DataStore** : consentements, serveur et clé, vélo, affichage des points d'intérêt, et trajet en cours
  (`CurrentTripStore`), enregistré ou non, repris à l'ouverture.
- **Fichiers** : points d'intérêt de France ; tracé importé affiché, même non enregistré (`ImportStore`) ; GPX partagé, temporaire, dans le cache.

## 4. Routage

`RoutingEngine` n'a qu'une fonction, `route(RouteRequest): RoutedTrack`, annulable. Le choix de BRouter et les solutions
comparées sont dans l'[ADR 0001](adr/0001-routing.md) ; seul le moteur distant existe.

`RemoteBRouterEngine` interroge le serveur en HTTP et lit sa réponse GeoJSON : la géométrie donne les points et leur altitude,
chaque ligne de `messages` une `WaySpan` (tags OSM, longueur, sens de parcours). Chaque échec (`RoutingException`) a un
message prêt à afficher : clé refusée, serveur injoignable, trajet hors de la zone couverte…

### Accès au serveur

Le serveur n'est **pas public** : il ne répond qu'à qui connaît son adresse **et** sa clé.
- **Serveur** : BRouter n'expose aucun port. Un proxy termine le HTTPS, ne relie que `/brouter` et vérifie la clé
  (authentification HTTP Basic, utilisateur `bifurk`). La clé est commune à tous les utilisateurs : cela suffit pour le
  routage, où rien n'est stocké. Exemple complet dans `server/deploy/`, installation : [`server/README.md`](../server/README.md).
- **Application** : ni adresse ni clé par défaut, elles se saisissent dans les réglages. Sur l'émulateur, l'adresse locale
  est proposée si aucun serveur n'est réglé. La clé part dans un en-tête, jamais dans l'URL. HTTPS est obligatoire, sauf
  pour le serveur de développement (`10.0.2.2`, `127.0.0.1`, `localhost`).
- **Développement** : le serveur local n'écoute que sur `127.0.0.1` et n'exige pas de clé.

### Profils

Le serveur monte `profiles/` et le build le copie dans les assets (`syncProfiles`). Mode d'emploi :
[`profiles/README.md`](../profiles/README.md).
- `catalog.json` donne les variantes et les réglages de coût par vélo, `bikes.json` les vélos et leurs vitesses, et chaque
  `.brf` un profil BRouter paramétré par des variables. `ProfileCatalog` envoie les réglages du vélo à chaque requête
  (`profile:variable=valeur`) : pas besoin d'un fichier par couple variante-vélo.
- `RouteVariant` et `BikeType` sont des données, pas des énumérations : en ajouter ne demande **aucun code**.
- **safe** (« Sécurisée ») : pistes et voies vertes au coût idéal, puis bandes, vélorues et zones de rencontre, puis
  chemins et petites routes calmes. Forte pénalité sur le trafic estimé (4 et plus), au-delà de 50 km/h et sur
  `primary`/`secondary` sans aménagement ; `trunk` sans piste et `motorway` interdits. Le hors chaussée passe après
  tous les aménagements cyclables.
- **balanced** (« Optimisée ») : accepte rues et petites routes sans aménagement si le trajet raccourcit, évite le trafic et
  les routes à plus de 50 km/h.
- **short** (« Courte ») : coût proche de la distance ; accès interdits et contresens exclus ou très pénalisés.
- Les bandes et pistes sont lues **dans le sens de parcours**. `processUnusedTags` renvoie tous les tags OSM, dont la
  classification a besoin. Une seule passe de recherche (`pass2coefficient = -1`), pour la vitesse.

## 5. Classification des tronçons

Chaque tronçon reçoit **deux classes**, d'après ses tags OSM et indépendamment du profil de routage. Les règles sont dans
`app/src/main/assets/segment-classification.json`, **ordonnées : la première qui correspond gagne**.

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

- Le trafic est `estimated_traffic_class` (1 à 7), calculé par BRouter pour `tertiary`, `secondary` et `primary` ; les
  routes plus petites n'en ont pas. Un boulevard chargé limité à 30 est donc en « autres voies », et une petite route
  de campagne sans limitation indiquée en « faible circulation ».
- Les catégories comptées dans le « % sécurisé » sont un paramètre du fichier (`safeCategories`).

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

## 6. Dénivelé et durée

- **Altitude** : celle de BRouter (SRTM), pour chaque point.
- **Lissage** (`ElevationAnalyzer`) : profil rééchantillonné tous les 10 m, moyenne glissante sur 50 m, puis cumul avec
  **hystérésis** : une montée ou une descente ne compte qu'à partir de 5 m. À 3 m, il restait trop de bruit sur le plat.
- **Pente** : mesurée sur 100 m autour de chaque pas, puis classée par tranches de 3 % (`SlopeClass`). Les descentes sont
  dans la première : la coloration montre l'effort.
- **Durée** (`DurationModel`) : vitesse calculée à chaque pas selon la pente, d'après `bikes.json`. Ni les arrêts ni le
  revêtement ne sont comptés.

## 7. Carte et interface

- **Charte graphique** : aplats inspirés de la nature, sans ombre. Règles dans [`docs/design/`](design/README.md), thème
  dans `ui/theme/`.
- **Carte** : MapLibre Native, fond OpenFreeMap (`MAP_STYLE_URL`), gratuit et sans clé ; un fond uni sans consentement.
  L'attribution OpenStreetMap reste visible.
- **Tracé** : découpé en portions d'une seule couleur (`RouteSection`), communes à la carte et au profil : la légende vaut
  pour les deux.
- **Points du trajet** : `Stops` (immuable, 10 au plus) porte l'ordre et les rôles.
  - Un appui long sur la carte insère une étape là où elle allonge le moins.
  - Un appui long sur le tracé sélectionné, puis un glissement, tire une étape entre les deux points qui l'encadrent **le
    long du tracé** : à vol d'oiseau, l'ordre serait faux sur une boucle.
  - Les marqueurs se glissent (`MarkerDrag`) ; le calcul repart au lâcher.
  - Un point pris sur la carte est nommé par ses coordonnées : pas de géocodage inverse, qui enverrait
    sa position exacte.
- **Recherche d'adresse** : `PhotonGeocoder` interroge Photon (`PHOTON_URL`) à partir de 3 caractères, 300 ms après la
  dernière frappe. Les résultats sont orientés par le centre de la carte.
- **Position** : une demande ponctuelle au `LocationManager` du système, sans services Google.
- **Panneaux** : la carte d'abord. Un seul panneau est ouvert à la fois ; la saisie s'ouvre tant
  que le trajet est incomplet, puis se réduit.
  - Saisie : `WaypointPanel` ouvert, `WaypointRail` réduit (colonne d'icônes à gauche).
  - Résultat (`ResultSheet`), réduit : le trajet (« A → B → C », ou « A → … → C » faute de place), puis durée,
    distance, % sécurisé et répartition de la variante sélectionnée. Ouvert : onglets des variantes,
    chiffres, coloration en icônes (`RouteColoring`), profil et légende de la variante sélectionnée.
  - Les autres tracés restent en gris, à toucher pour les choisir. Le cadrage porte sur l'ensemble des
    tracés et sur l'écran, panneaux réduits : ouvrir un panneau ne rétrécit pas le trajet.
- **Voyage entier** : `TripRouter` retrouve le tracé d'un trajet enregistré sans l'afficher, pour l'export (`JourneyExporter`)
  et la carte (`JourneyMapScreen`). Un trajet impossible à calculer arrête l'export, mais pas la carte.
  - Une étape d'un voyage est un trajet enregistré : elle s'ouvre, s'exporte et se met en cache comme les autres.
  - `StagePlanner` découpe un tracé en étapes et, à l'inverse, retrouve les points du voyage à partir d'elles : un arrêt `AUTO`
    disparaît, un `VIA` reste un lieu de passage, un `FIXED` reste un arrêt. `JourneyDraftViewModel` s'en sert pour créer un voyage
    et pour le redécouper ; le parcours entier est calculé en une requête, et les chiffres d'une étape viennent de sa portion.
  - Une balade est un voyage dont l'arrivée est le départ (`Journey.loop`) : rien de plus n'est enregistré. `LoopFinder` essaie
    6 directions, avec 3 points sur un cercle puis 2 s'il manque des boucles : 18 à 39 calculs au plus, trois à la fois et sans passer
    par le cache. Il ralentit si le serveur limite le débit (429). Il garde les
    boucles les moins répétées, puis ramène les points tombés dans une impasse à son entrée.
  - `StopNamer` remplace un nom provisoire (« Arrêt au km 52 ») par la commune, avec un accord à part (`stopNames`). Un lieu choisi
    n'est jamais envoyé. `Stay.private` : logement et bivouac, absents d'un GPX sauf demande (`GpxOptions.stays`).
  - Un changement (`JourneyMapViewModel.change`) calcule d'abord les étapes touchées, puis les enregistre toutes, ou aucune.
  - Remplacer le trajet affiché ne demande rien : `PlanningViewModel.recordCurrent` le garde dans l'historique.
  - Le trajet affiché sur l'écran principal suit sa version enregistrée, sauf s'il a des changements en cours.
- **Import GPX** : `GpxReader` (SAX) refuse les DTD et limite les tailles, car le fichier vient d'ailleurs ; seules les adresses
  `content://` sont acceptées. `PlanningUiState.locked` : le tracé est seul affiché et ses points ne se modifient pas.
  `recalculate` en tire des étapes par `TrackSimplifier` ; le tracé devient la variante `IMPORTED`, à côté des autres.
  - Le manifeste accepte les types GPX, et les types vagues (XML, octet-stream) si l'adresse finit par `.gpx`, ou en partage.
- **Points d'intérêt** : `poi/build.py` produit un fichier pour toute la France, que `FilePoiStore` télécharge
  (`BuildConfig.POI_URL`) et lit une seule fois : les positions restent en mémoire, sous une forme
  compacte (environ 9 Mo) qu'Android peut reprendre s'il en manque. Une recherche parcourt tous les points.
  - `Corridor` range les segments du tracé dans une grille et donne, pour un point proche, sa distance au tracé et au départ.
  - `dryStretches` cherche les portions sans eau potable, départ et arrivée compris. Elle utilise `Corridor.passes`, qui
    rend tous les passages près d'un point : un aller-retour profite deux fois du même.
  - `PoiViewModel`, à part de `PlanningViewModel`, suit la variante sélectionnée, l'accord, les catégories et la distance.
  - `PoiLayers` laisse MapLibre regrouper les points jusqu'au zoom 13. Les couleurs restent neutres : seule l'icône
    distingue les catégories, pour ne pas concurrencer les tracés.
- **Profil altimétrique** : dessiné avec Compose Canvas. Un appui ou un glissement place un repère (`cursorM`, distance depuis
  le départ) sur le profil et sur la carte ; un appui sur le tracé sélectionné fait l'inverse. `TrackPath` convertit
  distance et position.
- **Commandes de la carte** (`MapControls`) : zoom, vue d'ensemble (qui remet le nord en haut) et barre d'échelle, dans la
  partie visible entre les panneaux.

## 8. Export GPX

- `GpxWriter` écrit du GPX 1.1 : une trace (`<trk>`) ou un itinéraire (`<rte>`), avec ou sans `<wpt>` pour le départ, les
  étapes et l'arrivée, et l'attribution OSM dans `<copyright>`.
- `TrackSimplifier` applique Douglas-Peucker jusqu'à un nombre de points donné ; l'option est proposée au-delà de 2 000 points.
- Les altitudes sont celles de BRouter, non lissées : le D+ recalculé par un compteur peut différer de celui de l'application.
- `GpxFiles` enregistre par le sélecteur d'Android, ou partage un fichier temporaire (`FileProvider`) : aucune permission
  de stockage.

## 9. Vie privée et permissions

Rien ne part sur le réseau sans accord. Il y a quatre consentements séparés, demandés au premier lancement et modifiables
dans les réglages :

| Consentement | Ce qui est envoyé |
|---|---|
| Fond de carte | La zone affichée, à OpenFreeMap |
| Recherche d'adresse | Le texte saisi et le centre de la carte (arrondi à 1 km environ), à Photon |
| Calcul d'itinéraire | Les points du trajet, au serveur choisi |
| Points d'intérêt | Rien du trajet : le fichier de toute la France est téléchargé depuis GitHub |

| Permission | Usage |
|---|---|
| `INTERNET` | Les quatre usages ci-dessus |
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` | « Ma position », demandée à ce moment-là |

- Ni Google Play Services, ni mesure d'audience, ni rapport de plantage.
- Tout est exclu des sauvegardes et des transferts Android (`data_extraction_rules.xml`) : les réglages contiennent la clé
  du serveur.

## 10. Tests et build

- **Tests unitaires** (`task test`) : JUnit 4, Robolectric pour ce qui touche à Android (base Room), MockWebServer pour le
  réseau. L'export GPX est validé contre le schéma XSD 1.1.
- **Environnement** : le flake Nix fournit JDK 17, le SDK Android et l'émulateur. Le SDK est en lecture seule ; Gradle
  utilise son `aapt2` (`GRADLE_OPTS`), car celui de Maven ne fonctionne pas sous NixOS.
- **Versions** des dépendances : `gradle/libs.versions.toml`.
- **CI** : à chaque version, tests, APK signé et image du serveur (`release.yml`) ; chaque semaine, points d'intérêt (`poi.yml`).

## 11. Dépendances

| Dépendance | Rôle | Licence |
|---|---|---|
| BRouter (serveur) | Routage | MIT |
| MapLibre Native Android | Carte | BSD-2-Clause |
| AndroidX (Compose, Lifecycle, Room, DataStore, Core) | Socle | Apache 2.0 |
| Hilt / Dagger | Injection | Apache 2.0 |
| kotlinx.coroutines, kotlinx.serialization | Asynchronisme, JSON | Apache 2.0 |
| OkHttp (et MockWebServer en test) | Réseau | Apache 2.0 |
| JUnit 4, Robolectric | Tests | EPL 1.0, MIT |
| gpx.xsd (Topografix) | Schéma de test | Libre d'usage |
| Atkinson Hyperlegible Next | Police | SIL OFL 1.1 |

Limites connues : voir le [guide d'utilisation](GUIDE.md#limites-connues).
