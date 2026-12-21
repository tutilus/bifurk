Projet : Bifurk, une application Android (uniquement) de planification d'itinéraires à vélo, inspirée de Géovelo, avec enregistrement de trajets et export GPX (compteur Bryton S800).

## Objectif principal (phase 1)
Permettre à l'utilisateur de créer un trajet avec une ou plusieurs étapes, et de proposer automatiquement plusieurs versions de l'itinéraire optimisées selon le type de vélo et ses préférences :
- Version sécurisée : privilégie les aménagements cyclables, voies vertes, rues apaisées et routes à faible trafic.
- Version courte : distance minimale.
- Version touristique : privilégie les routes panoramiques, les voies vertes, les sites et les routes à faible trafic, quitte à allonger le parcours.
- Possibilité d'ajouter d'autres profils plus tard (rapide, gravel/VTT, etc.).

Pour chaque version, afficher :
- la distance totale, le dénivelé positif et négatif, la durée estimée (selon le type de vélo) ;
- le pourcentage du parcours sécurisé ;
- la répartition du parcours par type de route (barre ou camembert) ;
- le profil altimétrique ;
- la carte avec le tracé coloré selon le type de route ou la pente.

## Saisie du trajet
- Définition des points de départ, d'étapes et d'arrivée par :
  - recherche d'adresse ;
  - tap sur la carte, avec déplacement des points par glisser-déposer ;
  - position actuelle.
- Ajout, suppression et réordonnancement des étapes.
- Choix du type de vélo : ville, route, gravel/VTT, vélo électrique (le profil de routage et les vitesses moyennes changent selon le type). Le type est un paramètre de premier niveau, mémorisé dans les préférences.

## Calcul des itinéraires
- Moteur de routage : évaluer BRouter (hors-ligne, profils cyclables, données de routage par tuiles) en priorité, et GraphHopper en alternative. Choisir dans un ADR (docs/adr/0001-routing.md), en tenant compte du hors-ligne, de la taille des données pour la France et de la facilité à définir des profils personnalisés.
- Les profils de routage doivent être configurables : un profil par version (sécurisé, court, touristique) et par type de vélo, dans des fichiers séparés, pour pouvoir ajouter des critères plus tard sans toucher au code.
- Utiliser les tags OpenStreetMap (highway, cycleway, surface, maxspeed, bicycle, lit, etc.) pour classer chaque portion de tracé.

## Classification de la sécurité
Définir une table de classification des tronçons, par exemple :
1. Piste ou bande cyclable séparée, voie verte, chemin dédié vélo ;
2. Rue apaisée (zone 30, zone de rencontre, rue cyclable) ;
3. Route à faible trafic (vitesse faible, peu de véhicules) ;
4. Route partagée avec trafic important ;
5. Route à fort trafic ou voie rapide : pénalisée ou exclue selon le profil.

Calculer le pourcentage du parcours par catégorie (en distance). Le « % sécurisé » correspond à la somme des catégories 1 et 2, ou à une formule clairement documentée. Mettre cette classification dans un fichier de configuration pour pouvoir l'ajuster facilement.

## Dénivelé et altimétrie
- Calculer le dénivelé positif et négatif à partir des altitudes du tracé, avec un lissage pour éviter le bruit des données.
- Afficher le profil altimétrique interactif : survol d'un point sur le profil qui le montre sur la carte.
- Prévoir l'usage d'un fichier d'altitude (SRTM ou données de BRouter) si l'altitude manque.

## Carte et interaction
- Carte MapLibre GL Android avec tuiles OpenStreetMap (attribution ODbL visible).
- Affichage de plusieurs versions d'itinéraire en même temps, avec sélection par onglet ou par carte.
- Mode « sélection sur la carte » clair et simple.

## Export et enregistrement
- Export GPX 1.1 de chaque version (trace avec altitudes, waypoints pour les étapes), compatible avec le Bryton S800 (à vérifier sur un fichier réel).
- Enregistrement GPS d'un trajet réel : service de premier plan, filtrage du bruit, stats, export GPX. Cette fonction est en phase 1 mais après la planification.
- Import GPX pour charger un itinéraire existant et le comparer aux versions calculées.

## Contraintes techniques
- Android uniquement, minSdk 26, Kotlin, Jetpack Compose, MVVM avec Repository.
- Room pour les voyages, étapes, itinéraires calculés et préférences.
- Fonctionnement hors-ligne prioritaire pour le calcul et l'export (les données de routage sont téléchargées par région).
- Aucune donnée envoyée à un serveur sans consentement explicite.

## Phase 2 (à prévoir dans l'architecture, pas à implémenter maintenant)
- Points d'intérêt le long du trajet (points d'eau, campings, abris, réparation vélo…) : affichage, alertes (« pas d'eau sur 30 km ») et prise en compte dans la recherche (ajout comme étape, puis critère de coût). Détail dans docs/TASKS.md, jalon 8.
- Recherche avancée avec critères fins : dénivelé maximal ou minimal, pente maximale, surface (éviter les pavés, préférer l'asphalte), éviter certaines routes, distance cible, temps cible.
- Fonction de coût configurable (poids par critère) pour que l'utilisateur ajuste lui-même l'équilibre entre sécurité, distance et dénivelé.
- Adaptation du trajet en cours de route (recalcul d'un tronçon), retenu pour plus tard.
- Intégration plus poussée avec le Bryton S800 (à étudier).

## Démarche attendue
1. Rédige d'abord docs/ARCHITECTURE.md : modules, schéma Room, moteur de routage et profils, classification de sécurité, flux de calcul, et un ADR pour le moteur de routage.
2. Propose un découpage en tâches et attends ma validation avant de coder.
3. Implémente par étapes courtes, avec un commit par étape cohérente :
   a. Carte et saisie de points ;
   b. Calcul d'un itinéraire simple avec le moteur choisi ;
   c. Profils (sécurisé, court, touristique) et comparaison ;
   d. Classification de sécurité, pourcentage et répartition ;
   e. Dénivelé et profil altimétrique ;
   f. Export GPX ;
   g. Enregistrement GPS ;
   h. Import GPX.
4. Pour chaque étape, ajoute des tests unitaires (classification, calcul de dénivelé, export GPX validé par XSD) et explique comment les lancer.
5. Maintiens un README avec installation, permissions, téléchargement des données de routage, limites connues et attribution OSM.

## Points à me signaler
- Le format GPX exact accepté par le Bryton S800 (trace, parcours, waypoints) : à tester avec un fichier réel.
- La taille des données de routage pour la région voulue, et l'espace de stockage nécessaire sur le téléphone.
- Les hypothèses de classification de sécurité, à valider avec moi avant de les figer.
- Toute dépendance nouvelle et sa licence.

## Environnement de développement (Nix)
- L'environnement est géré par un flake Nix (flake.nix + flake.lock, versionnés dans git). Il fournit : JDK 17, Android SDK (platform 35, build-tools 35.0.0, emulator), adb et git.
- Lancement : `nix develop` ou, avec direnv, un `.envrc` contenant `use flake` (et nix-direnv si disponible).
- Le SDK Android est entièrement déclaré dans flake.nix. Ne pas tenter d'installer des paquets SDK avec sdkmanager dans le shell, car le store Nix est en lecture seule : pour ajouter un composant, modifier composeAndroidPackages et régénérer le lock.
- Le build passe par le Gradle Wrapper du projet (./gradlew), pas par un Gradle installé via Nix, pour garder les versions alignées avec celles du projet.
- Variables attendues dans le shell : JAVA_HOME, ANDROID_HOME, ANDROID_SDK_ROOT. Vérifier leur présence au démarrage.
- Ne jamais committer local.properties ni les fichiers générés par Gradle : ajouter-les au .gitignore.
- Les flakes ne voient que les fichiers suivis par git : après avoir créé un fichier Nix, faire `git add` avant `nix develop`.
- Si Android Studio est utilisé en plus, le pointer vers le SDK défini par ANDROID_HOME plutôt que d'installer un autre SDK.
- Ajouter dans le README une section « Prérequis » : installer Nix (avec flakes activés), puis `nix develop`, puis `./gradlew assembleDebug`.
- Première étape de développement : vérifier que `nix develop` fonctionne, que `./gradlew help` s'exécute, et qu'un projet Compose vide compile. Ne commencer les fonctionnalités qu'après ce point.

