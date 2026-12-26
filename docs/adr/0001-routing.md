# ADR 0001 : moteur de routage

- Statut : **accepté**
- Date : 2026-12-18, mis à jour le 2026-12-26

## Contexte

Bifurk calcule plusieurs itinéraires à vélo entre les mêmes points, selon des critères qui doivent pouvoir évoluer sans
toucher au code. Chaque tronçon doit garder ses tags OSM, pour la classification, et chaque point son altitude, pour le
dénivelé.

Critères de choix :
1. **Profils personnalisables** dans des fichiers texte, chargés au moment du calcul.
2. Accès aux **tags OSM** par tronçon et à l'**altitude** dans le résultat.
3. **Taille des données** pour la France, et possibilité d'un calcul sur le téléphone.
4. Maîtrise des données envoyées : les points d'un trajet sont personnels.
5. Licence compatible et maintenance active.

## Options

### A. BRouter embarqué sur le téléphone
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
  demanderait de générer nos propres segments.
- Licence : MIT.

### B. GraphHopper embarqué
- Excellents « custom models » en JSON/YAML, très lisibles.
- Mais le support Android officiel a été **abandonné** : il faudrait maintenir un portage.
- Le graphe s'importe depuis un fichier PBF : pour la France, un graphe de plusieurs Go à
  pré-calculer sur un serveur (ou sur le poste) puis à distribuer. Si on veut des performances
  correctes (CH/LM), les profils doivent être connus **au moment de l'import**, ce qui va contre
  notre exigence de profils modifiables. Sans CH, la mémoire demandée est importante sur un téléphone.
- L'altitude doit être ajoutée à l'import (SRTM/CGIAR), ce qui fait grossir encore le graphe.
- Licence : Apache 2.0.

### C. Service en ligne d'un tiers (BRouter web, GraphHopper API, Geovelo…)
- Les points du trajet partent chez un tiers, et les profils ne sont pas les nôtres.
- **API Geovelo** : clé obtenue sur contrat commercial. La réponse ne donne la répartition par type de voie qu'en
  distances totales, sans tags OSM par tronçon : ni classification, ni coloration du tracé.

### D. BRouter sur un serveur choisi par l'utilisateur
- Même moteur et mêmes profils que l'option A, interrogés en HTTP. La sortie GeoJSON contient l'altitude de chaque point et
  les tags OSM de chaque tronçon.
- Rien à télécharger sur le téléphone, et les données du serveur se mettent à jour sans toucher à l'application.
- Demande un petit serveur (environ 1 Go de RAM et 2 Go de disque pour la France) et une connexion.

## Décision

**Option D** : un serveur BRouter privé, avec les profils de Bifurk (`profiles/`), interrogé par `RemoteBRouterEngine` après
consentement. L'application ne propose aucun serveur par défaut. Rien d'autre ne dépend de BRouter : le reste du code
ne connaît que l'interface `RoutingEngine`.

## Conséquences

- (+) Profils modifiables sans mettre à jour l'application, et application légère.
- (+) Les tags par tronçon permettent une classification indépendante du profil.
- (+) `RoutingEngine` permet d'ajouter un autre moteur sans toucher à l'interface utilisateur. BRouter peut aussi tourner sur
  Android, avec les mêmes profils.
- (−) Sans réseau, seuls les trajets déjà calculés s'affichent, grâce au cache.
- (−) Il faut héberger un serveur et le protéger (voir [l'architecture](../ARCHITECTURE.md#4-routage)).
- (−) Le langage `.brf` est moins lisible que du JSON : les profils sont commentés et décrits dans
  [`profiles/README.md`](../../profiles/README.md).
- (−) Les données viennent de brouter.de. Un tag absent de `lookups.dat` demanderait de générer nos propres segments.

## Taille des données (mesurée le 2026-12-18 sur brouter.de/brouter/segments4/)

La France métropolitaine tient sur **7 tuiles, environ 810 Mo** : `W5_N45` (65 Mo), `E0_N45`
(129 Mo), `E5_N45` (255 Mo), `W5_N40` (92 Mo), `E0_N40` (121 Mo), `E5_N40` (70 Mo), `E0_N50`
(79 Mo). Une région seule pèse de 65 à 255 Mo. Liste : `server/tiles-france.txt`.

Tags disponibles dans `lookups.dat` (version 11.3), vérifiés : `highway`, `cycleway[:left/:right/:both]`,
`segregated`, `bicycle`, `bicycle_road`, `cyclestreet`, `oneway:bicycle`, `busway`, `maxspeed`,
`zone:maxspeed`, `surface`, `smoothness`, `tracktype`, `lit`, `estimated_traffic_class` (1 à 7),
`route_bicycle_*`. La sortie GeoJSON du serveur donne, pour chaque tronçon, `WayTags` (avec
`reversedirection=yes` si le tronçon est parcouru à contresens), la distance et l'altitude.
