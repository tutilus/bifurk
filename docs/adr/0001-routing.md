# ADR 0001 : moteur de routage

- Statut : **proposé** (à valider)
- Date : 2026-12-18

## Contexte

Bifurk doit calculer hors-ligne, sur un téléphone Android (minSdk 26), plusieurs itinéraires vélo
(sécurisé, court, touristique) pour plusieurs types de vélo. Les critères doivent pouvoir évoluer
sans toucher au code (phase 2 : pente max, surfaces, poids par critère). Chaque tronçon doit garder
ses tags OSM pour la classification de sécurité, et chaque point son altitude pour le dénivelé.

Critères de choix, par ordre d'importance :
1. Calcul **embarqué et hors-ligne** sur Android, avec une mémoire limitée.
2. **Taille des données** pour la France, et téléchargement par région.
3. **Profils personnalisables** dans des fichiers texte, chargés au moment du calcul.
4. Accès aux **tags OSM** par tronçon et à l'**altitude** dans le résultat.
5. Licence compatible et maintenance active.

## Options

### A. BRouter (embarqué comme bibliothèque Java)
- Conçu pour Android et le vélo. Il tourne depuis des années dans l'app BRouter, et OsmAnd ou Locus l'utilisent.
- Données : fichiers `.rd5` découpés en tuiles de 5° × 5°, préparés par brouter.de (mis à jour
  chaque semaine). On ne télécharge que les tuiles utiles. Les fichiers sont très compacts, et
  l'**altitude (SRTM) est déjà incluse** dans les tuiles.
- Profils : fichiers `.brf` (un langage d'expressions sur les tags OSM). Ils sont **interprétés au
  moment du calcul**, sans pré-traitement du graphe : on change un profil, ou on surcharge
  une variable par requête (`profile:xxx=valeur`), sans rien recompiler ni réimporter.
- Résultat : le tracé avec l'altitude de chaque point, et des « messages » par tronçon qui
  contiennent les tags OSM (`WayTags`). C'est exactement ce dont la classification a besoin.
- Calcul : A* bidirectionnel sans pré-calcul (pas de Contraction Hierarchies). Plus lent qu'un
  moteur pré-calculé sur de très longues distances, mais suffisant pour du vélo (de quelques
  secondes à quelques dizaines de secondes pour plusieurs centaines de km sur un téléphone récent).
- Limite : seuls les tags déclarés dans `lookups.dat` sont présents dans les `.rd5`. Un tag absent
  (par exemple `lit`, à vérifier) demanderait de générer nos propres segments.
- Licence : MIT (à confirmer dans le fichier `LICENSE` du dépôt `abrensch/brouter` au moment
  d'ajouter la dépendance).

### B. GraphHopper (embarqué)
- Excellents « custom models » en JSON/YAML, très lisibles.
- Mais le support Android officiel a été **abandonné** : il faudrait maintenir un portage.
- Le graphe s'importe depuis un fichier PBF : pour la France, un graphe de plusieurs Go à
  pré-calculer sur un serveur (ou sur le poste) puis à distribuer. Si on veut des performances
  correctes (CH/LM), les profils doivent être connus **au moment de l'import**, ce qui va contre
  notre exigence de profils modifiables. Sans CH, la mémoire demandée est importante sur un téléphone.
- L'altitude doit être ajoutée à l'import (SRTM/CGIAR), ce qui fait grossir encore le graphe.
- Licence : Apache 2.0.

### C. Service en ligne (BRouter web, GraphHopper API, OSRM…)
- Exclu comme moteur principal : on perd le hors-ligne, et la position de l'utilisateur part vers
  un serveur. Ce reste une piste possible plus tard, seulement après un consentement explicite.
- **API Geovelo écartée (2026-12-21)** : clé obtenue sur contrat commercial, sans conditions
  publiques ; la réponse ne donne la répartition par type de voie qu'en distances totales, sans
  tags OSM par tronçon, ce qui empêche notre classification et la coloration du tracé.


### D. Hybride : BRouter sur un serveur, BRouter embarqué en secours (envisagé le 2026-12-18)
Il s'agit du **même moteur BRouter**, déployé à deux endroits avec les **mêmes fichiers `.brf`** :
- **En ligne** (mode normal, après consentement) : `brouter-server` (Java, image Docker) répond en
  HTTP. On lui envoie nos profils (`POST /brouter/profile`) ou on les déploie avec le serveur.
  La sortie GeoJSON contient l'altitude de chaque point et, dans `messages`, les tags OSM de chaque
  tronçon : notre code d'analyse reste **identique** quel que soit le mode.
  Avantages : pas de téléchargement de 810 Mo sur le téléphone, calcul rapide, et les données du
  serveur sont mises à jour sans rien faire côté application.
  Coûts : un serveur à héberger (environ 1 Go de disque pour les segments de la France, 1 Go de
  RAM : une petite machine suffit), et les coordonnées des étapes sont envoyées au serveur. Il faut
  donc un consentement, et de préférence un serveur à vous.
- **Hors-ligne limité** (secours en cas de déconnexion) :
  1. Niveau 1, sans rien télécharger de plus : les itinéraires déjà calculés sont gardés dans Room
     (tracé, statistiques, classification). On peut les consulter et les exporter en GPX sans
     réseau, et l'enregistrement GPS fonctionne toujours.
  2. Niveau 2, téléchargement optionnel : l'utilisateur récupère une ou deux tuiles `.rd5` de sa
     région (65 à 255 Mo par tuile), et l'application recalcule hors-ligne avec le moteur embarqué.
  3. Plus tard (phase 2, recalcul en route) : le serveur fabrique un petit fichier `.rd5` limité à
     un **couloir** de quelques km autour du parcours, à partir d'un extrait OSM et du « map creator ».
     C'est le « parcours léger » hors-ligne, mais il faut un vrai traitement côté serveur.

## Décision

> **Mise à jour du 2026-12-18** : l'option D (hybride) est acceptable pour le porteur du projet.
> Proposition : **garder BRouter**, avec deux implémentations de `RoutingEngine` :
> `RemoteBRouterEngine` (HTTP) et `EmbeddedBRouterEngine` (hors-ligne). Le mode par défaut et
> l'hébergement restent à décider (voir le §4 de l'architecture). Le texte ci-dessous décrit
> l'implémentation embarquée, qui reste nécessaire pour le secours hors-ligne.

**BRouter embarqué** (modules Java `brouter-core`, `brouter-mapaccess`, `brouter-expressions`,
`brouter-codec`, `brouter-util`), placé derrière une interface `RoutingEngine` du module
`:core:routing`. Rien d'autre dans l'application ne dépend de BRouter.

Intégration retenue : **bibliothèque embarquée** plutôt que l'appel au service AIDL de l'app BRouter
installée à côté. L'utilisateur n'a rien à installer en plus, nous contrôlons la version et les profils,
et nous accédons directement à `OsmTrack` et à ses `WayTags`.

Chargement : les modules BRouter ne sont pas publiés de façon fiable sur Maven Central. On les
intégrera soit comme **sous-module git compilé par Gradle** (`includeBuild`), soit en JAR
versionnés dans `third_party/`. Ce choix sera fait à la tâche B1, après un essai de compilation.

## Conséquences

- (+) Hors-ligne complet, données compactes, altitude disponible, profils modifiables à chaud.
- (+) Les tags par tronçon nous permettent une classification de sécurité indépendante du profil.
- (−) Le langage `.brf` est moins lisible que du JSON. Il faudra le documenter (`docs/profiles.md`)
  et fournir des profils commentés.
- (−) On dépend de l'infrastructure brouter.de pour les segments (sinon, il faut les générer
  nous-mêmes avec le « map creator » de BRouter depuis un extrait Geofabrik).
- (−) Les tags absents de `lookups.dat` ne sont pas disponibles sans segments personnalisés.
- L'interface `RoutingEngine` laisse la porte ouverte à un second moteur (GraphHopper, ou un
  service en ligne avec consentement) sans toucher à l'interface utilisateur.

## Taille des données (mesurée le 2026-12-18 sur brouter.de/brouter/segments4/)

La France métropolitaine tient sur **7 tuiles, environ 810 Mo** : `W5_N45` (65 Mo), `E0_N45`
(129 Mo), `E5_N45` (255 Mo), `W5_N40` (92 Mo), `E0_N40` (121 Mo), `E5_N40` (70 Mo), `E0_N50`
(79 Mo). Une région seule pèse de 65 à 255 Mo. Liste : `server/tiles-france.txt`.

Licence de BRouter vérifiée : **MIT** (fichier `LICENSE` du dépôt `abrensch/brouter`).

Tags disponibles dans `lookups.dat` (version 11.3), vérifiés : `highway`, `cycleway[:left/:right/:both]`,
`segregated`, `bicycle`, `bicycle_road`, `cyclestreet`, `oneway:bicycle`, `busway`, `maxspeed`,
`zone:maxspeed`, `surface`, `smoothness`, `tracktype`, `lit`, `estimated_traffic_class` (1 à 7),
`route_bicycle_*`. La sortie GeoJSON du serveur donne, pour chaque tronçon, `WayTags` (avec
`reversedirection=yes` si le tronçon est parcouru à contresens), la distance et l'altitude.
