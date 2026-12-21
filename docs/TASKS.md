# Découpage en tâches

Chaque tâche donne lieu à un commit (ou à quelques commits cohérents), avec ses tests et la mise à
jour du README si besoin. ✅ = livrée.

Décisions prises le 2026-12-18 : un seul dépôt ; BRouter sur le VPS (Docker derrière Traefik), dans
Docker en local pour le développement ; mise à jour hebdomadaire des segments par cron ;
classification en deux axes sur le modèle de Géovélo.

Décisions prises le 2026-12-21 : pas d'API Geovelo (accès sous contrat, réponse sans tags par
tronçon) ; le serveur de routage est **privé** : seul celui qui connaît son adresse **et** sa clé
d'API peut l'utiliser (voir ARCHITECTURE §4, « Accès au serveur »).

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
- 1.3 **Saisie de 2 adresses** : `Geocoder` (Photon) avec autocomplétion, choix du départ et de l'arrivée, inversion des deux, marqueurs sur la carte.
- 1.4 **Moteur distant** : `RoutingEngine`, `RemoteBRouterEngine` (GeoJSON → points, altitudes et tags par tronçon), réglages URL et clé d'API (aucun serveur par défaut, clé jamais dans l'APK ni dans git, HTTPS obligatoire hors du poste local, message clair si la clé est refusée).
- 1.5 **Profils** : `profiles/catalog.json`, `bikes.json`, `safe.brf`, `short.brf`, `touristic.brf` (vélo de ville par défaut). Calcul des 3 variantes en parallèle.
- 1.6 **Classification** : valider avec vous les correspondances avec les tags OSM, puis `segment-classification.json` et `SegmentClassifier` (axe aménagement et axe surface), et le % sécurisé.
- 1.7 **Statistiques** : `ElevationAnalyzer` (D+ et D− lissés), `DurationModel`, `RouteStats`.
- 1.8 **Écran de comparaison** : les 3 tracés sur la carte, celui sélectionné mis en avant ; une carte par variante (durée, km, D+/D−, % sécurisé, mini barre de répartition) ; bascule de la coloration entre aménagement cyclable et type de voie, avec légende.
- Tests : classification (au moins 30 cas de tags), dénivelé (profils synthétiques), durée, conversion GeoJSON, ViewModel avec un faux moteur.

## Jalon 2 : compléter la planification
- 2.1 Étapes intermédiaires (ajout, suppression, réordonnancement), appui sur la carte et glisser-déposer, position actuelle.
- 2.2 Choix du type de vélo (ville, route, gravel/VTT, électrique), mémorisé.
- 2.3 Profil altimétrique interactif, synchronisé avec la carte, et coloration selon la pente.
- 2.4 Sauvegarde des trajets dans Room, liste des trajets, cache des résultats.

## Jalon 3 : export GPX
- 3.1 `GpxWriter` (trk + wpt, options rte et simplification), export par SAF et partage. Tests XSD.
- 3.2 **Test sur le Bryton S800** avec vous.

## Jalon 4 : hors-ligne de secours
- 4.1 Intégration de BRouter embarqué, `SegmentStore`, écran Régions (téléchargement d'une ou deux tuiles).
- 4.2 `RoutingEngineSelector` (serveur, ou embarqué en secours).

## Jalon 5 : déploiement sur le VPS
- 5.1 Labels Traefik : HTTPS, **toute requête sans clé valide refusée** (y compris `/brouter/profile`), limite de débit, aucun port publié ; cron hebdomadaire, `server/README.md` (générer et changer la clé).
  (Ce jalon peut être avancé dès que le jalon 1 fonctionne en local.)

## Jalon 6 : enregistrement GPS
- 6.1 `RecordingService` (premier plan), écriture par lots dans Room.
- 6.2 `GpsFilter`, statistiques, écrans, export GPX.

## Jalon 7 : import GPX
- 7.1 `GpxReader` tolérant, import par SAF.
- 7.2 Variante `IMPORTED`, recalage pour la classification, comparaison.

## Choix par défaut pour le jalon 1 (modifiables)
- Fond de carte : style vectoriel OpenFreeMap (gratuit, sans clé), configurable.
- Géocodage : instance publique de Photon pendant le développement, URL configurable (auto-hébergement possible plus tard).
- Préférences : DataStore. Injection de dépendances : Hilt.
