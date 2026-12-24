# Découpage en tâches

Chaque tâche donne lieu à un commit (ou à quelques commits cohérents), avec ses tests et la mise à
jour du README si besoin. ✅ = livrée.

Décisions prises le 2026-12-18 : un seul dépôt ; BRouter sur le VPS (Docker derrière Traefik), dans
Docker en local pour le développement ; mise à jour hebdomadaire des segments par cron ;
classification en deux axes sur le modèle de Géovélo.

Décisions prises le 2026-12-23 : un service privé sur le VPS, à côté de BRouter, synchronisera les trajets entre
téléphone et version Web ; **plusieurs utilisateurs**, trajets **publics ou privés**. Le téléphone reste autonome.
Ordre : jalon 5, puis 10, 11 et 12 ; le hors-ligne (jalon 4) passe après.

Décisions prises le 2026-12-21 : pas d'API Geovelo (accès sous contrat, réponse sans tags par
tronçon) ; le serveur de routage est **privé** : seul celui qui connaît son adresse **et** sa clé
d'API peut l'utiliser (voir ARCHITECTURE §4, « Accès au serveur »).

## Sujets à discuter (relevés le 2026-12-24, après l'essai de la 0.2.0 sur téléphone)
À préciser ensemble avant d'en faire des tâches :
1. **POI** : points d'eau et restaurants d'abord, sur la carte et jusque dans Bryton Active (jalon 8).
2. **Création d'un voyage** : sections, durées, distances, arrêts (jalon 10).
3. **Tirer un point du tracé** sur la carte : décidé, voir 2.7.
4. **Catalogue des voyages** : suite de l'échange (jalon 10).

## 0. Socle (avant toute fonctionnalité) ✅
- 0.1 `git init`, `.gitignore`, `flake.nix` + `flake.lock`, `.envrc`.
- 0.2 Vérifier `nix develop` (JAVA_HOME, ANDROID_HOME, ANDROID_SDK_ROOT).
- 0.3 Gradle Wrapper, `libs.versions.toml`, projet Compose vide. Vérifier que `./gradlew help`, `assembleDebug` et `test` passent.
- 0.4 README : section Prérequis.

## Jalon 1 : comparer des itinéraires entre deux adresses (premier cas d'usage)
> Saisir 2 adresses et voir sur la carte plusieurs trajets par niveau de sécurité, avec la durée, les
> km et le dénivelé. Les tracés sont colorés par type de voie et par aménagement cyclable. On choisit
> son trajet en comparant le temps, la distance et la sécurité.

- 1.1 ✅ **Serveur local** : `server/docker-compose.yml` (BRouter avec les segments d'une tuile de test, profils montés depuis `profiles/`), script `update-segments.sh`, accès depuis l'émulateur.
- 1.2 ✅ **Carte** : MapLibre, fond de carte de développement, attribution OSM, écran de consentement réseau.
- 1.3 ✅ **Saisie de 2 adresses** : `Geocoder` (Photon) avec autocomplétion, choix du départ et de l'arrivée, inversion des deux, marqueurs sur la carte.
- 1.4 ✅ **Moteur distant** : `RoutingEngine`, `RemoteBRouterEngine` (GeoJSON → points, altitudes et tags par tronçon), réglages URL et clé d'API (aucun serveur par défaut, clé jamais dans l'APK ni dans git, HTTPS obligatoire hors du poste local, message clair si la clé est refusée).
- 1.5 ✅ **Profils** : `profiles/catalog.json`, `bikes.json`, `safe.brf`, `short.brf`, `touristic.brf` (vélo de ville par défaut). Calcul des 3 variantes en parallèle.
- 1.6 ✅ **Classification** : correspondances avec les tags OSM, `segment-classification.json` et `SegmentClassifier` (axe aménagement et axe surface), le % sécurisé, et le tracé coloré par aménagement.
- 1.7 ✅ **Statistiques** : `ElevationAnalyzer` (D+ et D− lissés), `DurationModel`, `RouteStats`.
- 1.8 ✅ **Écran de comparaison** : les 3 tracés sur la carte, celui sélectionné mis en avant ; une carte par variante (durée, km, D+/D−, % sécurisé, mini barre de répartition) ; légende, bascule de la coloration entre aménagement cyclable et type de voie.
- Tests : classification (au moins 30 cas de tags), dénivelé (profils synthétiques), durée, conversion GeoJSON, ViewModel avec un faux moteur.

## Jalon 2 : compléter la planification
- 2.1 ✅ Étapes intermédiaires (ajout, suppression, réordonnancement), appui sur la carte et glisser-déposer, position actuelle.
- 2.2 ✅ Choix du type de vélo, mémorisé : musculaire ou électrique (simplifié le 2026-12-22 ; route et
  gravel/VTT pourront revenir dans `bikes.json` et `catalog.json`).
- 2.2 bis ✅ Classification refondue après l'essai Cercy-la-Tour – Decize : sécurité et type de voie.
- 2.3 ✅ Profil altimétrique interactif, synchronisé avec la carte, et coloration selon la pente.
- 2.4 ✅ Sauvegarde des trajets dans Room, liste des trajets, cache des résultats.

- 2.2 ter ✅ Variante « Optimisée » à la place de « Touristique » ; faible circulation comptée comme sûre.
- 2.5 ✅ Panneaux réductibles (maquette validée le 2026-12-23) : saisie en colonne d'icônes, résultat réduit à
  l'essentiel, carte cadrée sur l'écran.
- 2.6 ✅ Réglage de « Sécurisée » : sur Decize – Moulins – Bourbon-Lancy, elle était moins sûre (79 %)
  qu'« Optimisée » (85 %) ; elle passe à 97 %. Vingt trajets comparés, voir ARCHITECTURE §4.
- 2.7 ✅ **Tirer un point du tracé** : glisser le tracé pour y ajouter une étape et faire passer le trajet
  ailleurs.
  - Décidé le 2026-12-24 : le point devient une **étape de la liste**, pour pouvoir le supprimer.
  - L'étape s'insère entre les deux points qui encadrent l'endroit tiré **le long du tracé**, et non à vol d'oiseau
    comme `Stops.addFromMap` : sur une boucle, l'ordre serait faux.
  - Décidé le 2026-12-24 : **appui long** sur le tracé sélectionné, puis glissement ; recalcul au relâchement, message
    une fois les dix points atteints.
  - Pendant le geste, un pointillé relie le point à ses deux voisins ; de même en déplaçant un marqueur.
- Plus tard : variante « Touristique » (`touristic.brf` est prêt, à remettre dans `catalog.json`).

## Jalon 3 : export GPX
- 3.1 ✅ `GpxWriter` (trk + wpt, options rte et simplification), export par SAF et partage. Tests XSD.
- 3.2 **Test sur le Bryton S800** avec vous. Export et import dans Bryton Active réussis (2026-12-24) ; reste à
  vérifier sur le compteur : guidage, dénivelé, points de repère.
- 3.3 « Ouvrir avec… » dans l'export, pour passer le fichier directement à Bryton Active. Pas de connexion directe :
  aucune API publique trouvée chez Bryton (2026-12-23).

## Jalon 4 : hors-ligne de secours
- 4.1 Intégration de BRouter embarqué, `SegmentStore`, écran Régions (téléchargement d'une ou deux tuiles).
- 4.2 `RoutingEngineSelector` (serveur, ou embarqué en secours).

## Jalon 5 : déploiement sur le VPS (après l'application mobile, décidé le 2026-12-22)
- 5.1 ✅ Image du serveur (BRouter, profils, mise à jour des segments) publiée sur GHCR ; clé exigée, seul `/brouter`
  exposé, limite de débit ; création de clé et script de vérification.
- 5.2 **Installation sur le VPS** avec vous : quadlets dans le dépôt de configuration, puis mesure des temps de calcul.
- 5.3 **APK optimisé et signé** (demandé le 2026-12-24) : l'APK de développement pèse 63 Mo, dont 37 Mo de
  bibliothèques natives inutiles à un téléphone `arm64-v8a`.
  - Version release limitée à `arm64-v8a` (environ 26 Mo) ; `x86_64` reste dans la version de développement, pour l'émulateur.
  - Réduction du code et des ressources (`isMinifyEnabled`, `isShrinkResources`), règles ProGuard au besoin, et
    essai complet sur le téléphone : ce type d'erreur n'apparaît qu'à l'exécution.
  - Clé de signature hors de Git, avec une sauvegarde ; APK joint à chaque version par la CI.
  - Attention : passer de la version de développement à la version signée oblige à désinstaller l'application, ce
    qui efface les trajets. À faire avant d'en enregistrer beaucoup.

## Jalon 6 : enregistrement GPS
- 6.1 `RecordingService` (premier plan), écriture par lots dans Room.
- 6.2 `GpsFilter`, statistiques, écrans, export GPX.

## Jalon 7 : import GPX
- 7.1 `GpxReader` tolérant, import par SAF.
- 7.2 Variante `IMPORTED`, recalage pour la classification, comparaison.

## Jalon 8 : points d'intérêt le long du trajet (demandé le 2026-12-21, à préciser)
> Tenir compte des équipements utiles au voyage à vélo : points d'eau, campings, abris, toilettes,
> réparation vélo, hébergements, commerces… pour les afficher, alerter et choisir son trajet.

- 8.1 **Catalogue** `poi-categories.json` : catégorie → tags OSM (`amenity=drinking_water`,
  `amenity=water_point`, `tourism=camp_site`, `amenity=shelter`, `amenity=toilets`,
  `amenity=bicycle_repair_station`, `shop=bicycle`, `tourism=hostel|guest_house|alpine_hut`…),
  icône, couleur, catégories actives par défaut. Modifiable sans toucher au code.
- 8.2 **Données** : extraction hebdomadaire des POI de France sur le serveur (osmium sur l'extrait
  Geofabrik, même cron que les segments), et requête « POI dans un couloir de N m autour d'un
  tracé » derrière la même clé d'API. Hors-ligne : petit pack de POI par région, téléchargé avec
  les segments. Overpass public seulement en secours, avec consentement.
- 8.3 **Affichage** : POI du couloir sur la carte (filtrables par catégorie) et liste au fil du
  trajet, avec leur distance depuis le départ et leur repère sur le profil altimétrique.
- 8.4 **Alertes** sur la fiche de variante : « aucun point d'eau sur 32 km entre le km 18 et le
  km 50 », « pas de camping à moins de 5 km de l'arrivée ». Seuils réglables.
- 8.5 **Dans la recherche** : ajouter un POI comme étape (« camping le plus proche de
  l'arrivée »), puis, en phase 2, critère de coût (favoriser les trajets avec de l'eau
  régulièrement). À étudier : BRouter ne connaît pas les POI, il faudra soit insérer des étapes,
  soit comparer les variantes après calcul.
- 8.6 **Jusqu'au Bryton** (à discuter) : exporter les POI choisis en `<wpt>`, comme les étapes. Essai du 2026-12-24 : la
  trace s'importe très bien, mais le menu POI de Bryton Active reste **vide**, alors que l'export y met par défaut le
  départ, les étapes et l'arrivée (`<wpt>` avec un nom seulement). À essayer : `<type>` et `<sym>`, puis un fichier FIT
  (points de parcours).
- **Décidé le 2026-12-24** :
  - POI situés autour du trajet calculé : 1 km par défaut, distance réglable en mètres dans les réglages.
  - Zoom large : regroupés en zones avec leur nombre ; zoom proche : affichés un par un.
  - Un bouton pour les afficher ou les masquer.
  - Toucher un POI ouvre une petite fiche (nom, distance depuis le départ, détour) avec « Ajouter comme étape ».
  - D'abord les **points d'eau** et les **restaurants** (`amenity=restaurant`, à ajouter au catalogue 8.1).
- À trancher : cafés, boulangeries et commerces, horaires d'ouverture, fiabilité des points d'eau dans OSM.
- Point à vérifier : quels tags de nœuds BRouter garde dans ses segments (`lookups.dat`). Les POI
  n'y sont a priori pas, d'où la source séparée.

## Jalon 9 : exclure des types de voie (demandé le 2026-12-22, à préciser)
> Décocher les types de voie dont on ne veut pas (faible circulation, autres voies, hors chaussée, pavés,
> escaliers, bacs, **ponts**…), et recalculer les itinéraires sans eux.

- 9.1 **Réglages** : cases à cocher par type, mémorisées, avec les mêmes catégories et couleurs que la
  classification ; rappel sur la fiche des types exclus.
- 9.2 **Profils** : une variable par type dans chaque `.brf` (`avoid_other`, `avoid_bridges`…), envoyée à
  chaque requête comme les réglages de vélo. Rien à changer dans le moteur ni sur le serveur.
- 9.3 **Ponts** : envisageable, le tag `bridge` est dans les données de BRouter. À préciser : OSM marque
  aussi les petits ponts sur un ruisseau, sans indiquer de hauteur ; voir si la longueur du
  tronçon permet de ne viser que les grands.
- 9.4 **Exclusion impossible** : sans aucun pont, on ne traverse pas un fleuve. Prévoir une très forte
  pénalité plutôt qu'une interdiction, et signaler sur la fiche ce qui n'a pas pu être évité
  (« 1 pont inévitable au km 12 »).
- Dépend du type de vélo (2.2) pour l'écran de réglages. Peut être avancé après le jalon 2.

## Jalon 10 : voyages (idée du 2026-12-23, à réfléchir)
> Regrouper les trajets enregistrés par « Voyage », pour séparer les trajets réguliers (travail, courses)
> des voyages de plusieurs jours, que l'on archive une fois terminés.

- **Regrouper** : un trajet appartient à un voyage ou à aucun (trajet régulier). Ordre des trajets dans le
  voyage, par exemple une étape par jour.
- **Au niveau du voyage** : durée totale (et sans doute distance et dénivelé), télécharger tous les GPX,
  archiver.
- **Page de création d'un voyage** (demandée le 2026-12-24, à discuter) : découper un parcours en **sections** selon une
  durée et une distance, et placer les arrêts en tenant compte des campings, zones de bivouac, points d'eau, etc.
  - À trancher : l'application propose-t-elle le découpage, ou l'utilisateur place-t-il les arrêts ? Objectif par jour
    en km, en heures ou en dénivelé ? Une section est-elle un trajet enregistré ou une partie d'un long trajet ?
    Que faire sans camping à proximité ?
  - Bivouac : les règles changent selon les lieux et OSM les renseigne peu ; indiquer la source, sans rien garantir.
  - Dépend des POI (jalon 8, au moins 8.1 à 8.3), à faire avant.
- **Plus tard** : définir des balades.
- **Balade** : une boucle (départ et arrivée au même endroit).
- **Catalogue** des balades et des voyages, avec leurs métadonnées : description, secteur… (liste à définir, échange à
  poursuivre).
- À trancher : un trajet peut-il servir dans plusieurs voyages ? Que deviennent ses trajets quand on
  supprime un voyage ? Le catalogue est-il personnel ou partagé ?
- Dépend de l'export GPX (jalon 3) pour le téléchargement groupé.

- À faire avec ce jalon, pour préparer le 11 : identifiants uniques (UUID) des trajets et voyages à la place des
  numéros locaux, date de modification et trace des suppressions, avec une migration Room testée.

## Jalon 11 : comptes et synchronisation (décidé le 2026-12-23, à préciser)
> Retrouver ses trajets et voyages sur tous ses appareils, et ne plus les perdre avec le téléphone.

- 11.1 **Service** en Kotlin à côté de BRouter, derrière Traefik, avec sa base et ses sauvegardes. Il reprend
  `model`, `analysis` et `gpx`, à sortir dans un module Kotlin/JVM commun.
- 11.2 **Comptes** : ceux d'Authelia et LLDAP, déjà en place sur le VPS (OIDC), plutôt que des comptes propres à
  Bifurk. Ils remplaceront la clé commune de BRouter ; un accès se retire sans toucher aux autres.
- 11.3 **Synchronisation** depuis l'application, avec un consentement à part : la copie locale reste utilisable
  sans réseau.
- 11.4 **Visibilité** : tout est privé dans un premier temps. Plus tard, un trajet ou voyage pourra être public,
  c'est-à-dire visible des autres comptes (décidé le 2026-12-23).
- À trancher : peut-on copier ou modifier le trajet public d'un autre ? Que faire si deux appareils modifient le même trajet ?
- Attention : un trajet public peut révéler un domicile (départ ou arrivée).

## Jalon 12 : version Web (décidé le 2026-12-23, à préciser)
> Préparer ses voyages sur grand écran et tenir le catalogue à jour.

- 12.1 Connexion, liste des trajets et voyages, carte (MapLibre GL JS).
- 12.2 Création et organisation des voyages, catalogue de balades.
- 12.3 Planification complète, avec les mêmes variantes et les mêmes chiffres que sur le téléphone.
- Dépend des jalons 10 et 11.

## Choix par défaut pour le jalon 1 (modifiables)
- Fond de carte : style vectoriel OpenFreeMap (gratuit, sans clé), configurable.
- Géocodage : instance publique de Photon pendant le développement, URL configurable (auto-hébergement possible plus tard).
- Préférences : DataStore. Injection de dépendances : Hilt.
