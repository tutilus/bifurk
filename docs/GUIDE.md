# Guide d'utilisation

Pour installer Bifurk et faire un premier trajet, commencez par la [présentation](../README.md).

- [Tracer un trajet](#tracer-un-trajet)
- [Comparer les variantes](#comparer-les-variantes)
- [Retrouver ses trajets](#retrouver-ses-trajets)
- [Préparer un voyage](#préparer-un-voyage)
- [Faire une balade](#faire-une-balade)
- [Choisir où dormir](#choisir-où-dormir)
- [Points d'intérêt](#points-dintérêt)
- [Exporter en GPX](#exporter-en-gpx)
- [Importer un GPX](#importer-un-gpx)
- [Hors connexion](#hors-connexion)
- [Limites connues](#limites-connues)

L'écran a trois onglets : **Carte** pour le trajet en cours, **Trajets** pour les précédents, **Voyages** pour ceux de plusieurs jours et les balades.

## Tracer un trajet

- Touchez le départ ou l'arrivée : recherche d'adresse, « Ma position » ou « Choisir sur la carte ». Android demande votre accord pour
  la position ; elle n'est envoyée qu'à votre serveur de calcul, comme point du trajet.
- Pour passer par un autre lieu, au choix : le bouton +, un appui long sur la carte, ou un appui long sur le tracé que vous glissez
  ensuite. Un trajet a dix points au plus.
- Glissez un marqueur pour le déplacer. Dans la saisie, la croix retire un point et la poignée change l'ordre.
- Le chevron réduit la saisie en colonne d'icônes ; touchez les points pour la rouvrir.
- L'icône au vélo choisit entre vélo musculaire et électrique : cela change la durée et l'importance donnée aux montées.
- « Nouveau trajet », la croix de la colonne, vide la carte.

## Comparer les variantes

- **Sécurisée** cherche les voies les plus sûres, **Courte** le chemin le plus direct, **Optimisée** un compromis.
- Touchez une variante grisée sur la carte, ou ouvrez le détail en touchant le bandeau du résultat.
- Le tracé se colore selon la **cyclabilité**, le **type de voie** ou la **pente** (par tranches de 3 % en montée ; les descentes comptent
  comme faciles).
- Glissez le doigt sur le profil altimétrique : il donne la distance, l'altitude et la pente, avec un repère sur la carte. Toucher le
  tracé place le même repère ; toucher ailleurs l'efface.

## Retrouver ses trajets

- Un trajet arrive seul dans l'onglet **Trajets** quand vous l'exportez ou passez à un autre. L'historique garde les 50 derniers.
- L'épingle conserve un trajet aussi longtemps que vous le voulez. Sur la carte, « Conserver » est dans le détail.
- Le menu ⋮ d'un trajet permet de le renommer, d'y ajouter une remarque, de le supprimer ou de le mettre dans un voyage. Un trajet
  n'appartient qu'à un seul voyage.
- Le menu ⋮ de l'onglet importe un fichier GPX et efface l'historique, sans toucher aux trajets conservés.
- Le trajet en cours est retrouvé à la réouverture de l'application.

## Préparer un voyage

« Créer un voyage ou une balade », dans l'onglet **Voyages**, se fait en trois temps. Vous pouvez aussi partir d'un trajet existant : « Continuer en
voyage » en fait la première étape.

1. **Les points** : départ, arrivée et, si vous voulez, des lieux de passage. Trente points au plus.
2. **Le chemin** : comparez les variantes, puis tirez le tracé (appui long) pour passer ailleurs. « Créer sans découper » s'arrête là.
3. **Les étapes** : réglez les kilomètres par jour. Une étape les dépasse de 25 % au plus, et s'arrête de préférence à un lieu de passage
   tout proche. Le cadenas fixe un arrêt : il ne bouge plus quand vous changez les kilomètres.

Sur la page du voyage, chaque étape porte un numéro et ses chiffres. « Annuler » défait le dernier changement.

| Pour… | Faites… |
|---|---|
| Ouvrir une étape | Touchez-la sur la carte. « Enregistrer » garde vos changements et raccorde les étapes voisines. |
| Mettre une étape en avant | Touchez-la dans la liste. |
| Finir une étape ailleurs | Glissez l'arrêt le long du tracé. |
| Faire passer le parcours par un autre lieu | Glissez l'arrêt à l'écart du tracé, ou tirez le tracé. |
| Couper une étape en deux | Appuyez longuement sur le tracé. |
| Réunir deux étapes, fixer ou renommer un arrêt | Touchez l'arrêt. |
| Changer les kilomètres par jour | Menu ⋮, « Redécouper… ». Les arrêts fixes et les lieux de passage restent. |
| Aller plus loin | Menu ⋮, « Prolonger… », avec une nouvelle étape ou un trajet enregistré. |
| Noter quelque chose | Menu ⋮ du voyage ou de l'étape, « Remarque… ». |

« Nommer les arrêts » remplace « Arrêt au km 52 » par le nom de la commune. Bifurk vous demande d'abord votre accord, car la position des
arrêts est alors envoyée au service Photon, à 1 km près. Les lieux que vous avez choisis ne sont pas envoyés.

Une étape importée d'un fichier GPX ne se coupe pas, et empêche de redécouper le voyage.

Un voyage terminé s'archive depuis la liste. En le supprimant, vous choisissez de garder ou non ses étapes comme trajets.

## Faire une balade

Une balade revient à son départ. Touchez « Créer un voyage ou une balade », choisissez « Balade », puis donnez le départ.

- **Avec une distance** : « Proposer des boucles » en cherche jusqu'à trois, dans des directions différentes et à 20 % près au plus.
  Chacune indique la part du parcours faite deux fois. Touchez-en une pour la voir, puis « Ajuster cette boucle ».
- **Avec des lieux** : « Passer par… » trace la boucle par les endroits que vous choisissez. Avec un seul lieu, le retour reprend
  souvent le même chemin : ajoutez-en un second, ou tirez le tracé.

Vous pouvez ensuite tirer le tracé pour passer ailleurs. « Créer la balade » la garde en une journée, « Découper en plusieurs jours » la
découpe comme un voyage. Déplacer le départ déplace aussi l'arrivée.

Bifurk ne trouve pas toujours : au bord de la mer ou au fond d'une vallée, essayez une autre distance ou choisissez les lieux.

## Choisir où dormir

Touchez un arrêt, sur la page du voyage ou pendant le découpage, puis choisissez :

- un **camping**, parmi les plus proches (15 km au plus) ;
- un **lieu réservé**, par son adresse ;
- un **bivouac**, sur la carte. Bifurk ne sait pas s'il y est permis : vérifiez les règles du lieu.

Le parcours passe alors par ce lieu, et l'arrêt devient fixe.

Un lieu réservé ou un bivouac dit où vous dormez : il n'est ajouté à un fichier GPX que si vous le demandez. Le tracé, lui, y mène
toujours ; pensez-y avant de partager le fichier.

## Points d'intérêt

- Bouton au repère, à droite de la carte : affiche ou masque les points d'eau, restaurants, boulangeries, cafés,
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

## Exporter en GPX

**Un trajet**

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

**Un voyage** : menu ⋮ du voyage dans la liste, « Exporter en GPX ». Vous obtenez un fichier par étape, numérotés dans l'ordre (« Loire
01 – Tonnerre – Cravant.gpx »), à enregistrer dans un dossier ou à partager ensemble. Les remarques n'y figurent pas.

## Importer un GPX

- « Importer un fichier GPX » dans le menu ⋮ de l'onglet « Trajets », ou depuis une autre application : ouvrir ou partager le fichier avec Bifurk.
- Le tracé s'affiche tel quel, sans calcul ni réseau, avec sa distance, son profil altimétrique et les points d'intérêt
  autour. Un GPX ne contient pas les types de voie : ni cyclabilité, ni part sécurisée. Il s'enregistre comme un trajet.
- « Recalculer avec Bifurk », dans le détail, garde jusqu'à dix points du tracé et calcule les variantes entre eux. Le tracé
  importé reste proposé à côté, sous le nom « Importé », pour comparer.
- D'un fichier à plusieurs tracés, seul le premier est lu. Les points de repère ne sont pas importés, sauf comme nom du
  départ et de l'arrivée.

## Hors connexion

- Un trajet déjà calculé s'affiche sans interroger le serveur pendant 7 jours. Si le serveur est injoignable, un calcul plus ancien est
  repris, avec sa date.
- Un tracé importé et les points d'intérêt, une fois téléchargés, ne demandent aucun réseau.
- Le fond de carte et la recherche d'adresse ont besoin d'internet.

## Limites connues

- En thème sombre, le fond de carte reste clair : les tracés, prévus
  pour un fond sombre, y sont moins contrastés.
- La durée est estimée d'après la pente et des vitesses moyennes, sans les
  arrêts aux feux. Le dénivelé vient d'altitudes SRTM lissées : comptez une marge de quelques
  dizaines de mètres, surtout en ville et près des ponts.
- La classification dépend des informations d'OpenStreetMap et du trafic estimé par BRouter, qui n'est pas mesuré sur place.
- Les points d'intérêt valent ce que vaut OpenStreetMap : certains manquent ou ont fermé, et deux tiers des restaurants
  n'ont pas d'horaires. Sans fond de carte, les zones n'affichent pas leur nombre.
