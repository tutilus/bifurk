# Changelog

## [0.6.0](https://github.com/tutilus/bifurk/compare/v0.5.0...v0.6.0) (2027-01-01)


### Nouveautés

* **logo:** remplace le signe par un vélo dont le cadre bifurque ([31f21f8](https://github.com/tutilus/bifurk/commit/31f21f835c1b9f7bca50f154674970debe42afab))

## [0.5.0](https://github.com/tutilus/bifurk/compare/v0.4.0...v0.5.0) (2026-12-28)


### Nouveautés

* **export:** catégories des points d'intérêt reconnues par Bryton Active (tâche 8.6) ([f066278](https://github.com/tutilus/bifurk/commit/f0662780ff9f362c0f5b736ffeb2a25c14b0193b))
* **export:** exporte tout un voyage, un GPX numéroté par trajet (jalon 10) ([f4c5396](https://github.com/tutilus/bifurk/commit/f4c539677ec6a9327ca6e92a2250bef309ca2bb8))
* **import:** ouvre un fichier GPX, depuis Bifurk ou une autre application (jalon 7) ([da6f431](https://github.com/tutilus/bifurk/commit/da6f431d906a59c88d6049604c6d86192e6e381a))
* **poi:** alerte sur les longues portions sans eau potable (tâche 8.4) ([0d3dd6b](https://github.com/tutilus/bifurk/commit/0d3dd6b65742bdf6a41785dabbe984066362ef7a))
* **poi:** campings, et alerte s'il n'y en a pas près de l'arrivée (tâche 8.4) ([16befde](https://github.com/tutilus/bifurk/commit/16befdee04002b93b24f0c2085aa86945a859bd7))
* **poi:** liste au fil du trajet, repères sur le profil et export GPX (tâches 8.3 et 8.6) ([2e13cfe](https://github.com/tutilus/bifurk/commit/2e13cfe886838207531131509674a92a20848535))
* **trajets:** onglets Carte, Trajets et Voyages, et historique des 50 derniers trajets ([706ceca](https://github.com/tutilus/bifurk/commit/706cecacdbb4dfddf316b0669b4a7c5ec52ca148))
* **trajets:** voyages, pour regrouper et ordonner des trajets (jalon 10) ([71e381d](https://github.com/tutilus/bifurk/commit/71e381d10c950c4f48d25e70ee9c6df96d10b067))
* **voyages:** balades en boucle, d'après une distance ou des lieux de passage (jalon 10) ([0b9b563](https://github.com/tutilus/bifurk/commit/0b9b5637b687815c7cc4dc87e87fc9119148c94d))
* **voyages:** choisit où dormir, camping proche, lieu réservé ou bivouac, absents des GPX sauf demande pour les deux derniers ([706ceca](https://github.com/tutilus/bifurk/commit/706cecacdbb4dfddf316b0669b4a7c5ec52ca148))
* **voyages:** crée un voyage de A à B et le découpe en étapes (jalon 10) ([706ceca](https://github.com/tutilus/bifurk/commit/706cecacdbb4dfddf316b0669b4a7c5ec52ca148))
* **voyages:** nomme les arrêts d'après leur commune, avec un accord à part, et renomme étapes et arrêts ([706ceca](https://github.com/tutilus/bifurk/commit/706cecacdbb4dfddf316b0669b4a7c5ec52ca148))


### Performances

* **poi:** lit le fichier des points d'intérêt une seule fois ([c169bfd](https://github.com/tutilus/bifurk/commit/c169bfd5580ffd5e7b7e0cce6a19ec0c27e77aa4))

## [0.4.0](https://github.com/tutilus/bifurk/compare/v0.3.0...v0.4.0) (2026-12-26)


### Nouveautés

* **poi:** points d'eau, restaurants, boulangeries et cafés autour du trajet (tâches 8.1 à 8.3) ([7ce7d5c](https://github.com/tutilus/bifurk/commit/7ce7d5c56ec1c719345c09398a3d3feb9cf983ab))
* **poi:** toilettes publiques, et 500 m autour du trajet par défaut ([898c507](https://github.com/tutilus/bifurk/commit/898c50779a3251bb5f42b3c672d1105cf091d898))


### Corrections

* **recherche:** arrondit à 1 km la position envoyée à Photon, et le dit dans l'accord ([f691194](https://github.com/tutilus/bifurk/commit/f69119465d07f1f91726a919eea60f7b20b6c179))

## [0.3.0](https://github.com/tutilus/bifurk/compare/v0.2.0...v0.3.0) (2026-12-25)


### Nouveautés

* **app:** APK optimisé et signé, joint à chaque version (tâche 5.3) ([ea397f9](https://github.com/tutilus/bifurk/commit/ea397f96858efa34af38c7e28bc1e87b09a529b2))
* **carte:** relie le point déplacé à ses voisins par un pointillé ([af064da](https://github.com/tutilus/bifurk/commit/af064dafa1a7be9080dbe8e63341e1e2dea43dd9))
* **carte:** tire une étape du tracé par un appui long (tâche 2.7) ([94c7b75](https://github.com/tutilus/bifurk/commit/94c7b75754ac5322aa83e855cc33923192e3b3dd))
* **ui:** ouvre le détail en touchant le bandeau du trajet ([7d9e2eb](https://github.com/tutilus/bifurk/commit/7d9e2ebf8282dce665f5dfad87da2db20ed34f01))


### Corrections

* **settings:** retire le bouton « Serveur local », qui effaçait l'adresse du serveur ([322b93d](https://github.com/tutilus/bifurk/commit/322b93d551afe317abea7a47320ae93d6c190c0a))

## [0.2.0](https://github.com/tutilus/bifurk/compare/v0.1.0...v0.2.0) (2026-12-23)


### Nouveautés

* **export:** enregistre et partage un trajet en GPX (tâche 3.1) ([7aff248](https://github.com/tutilus/bifurk/commit/7aff24839a9f52bd747c6f9b5c29dda6d7bccb82))
* **server:** image autonome pour Podman (tâche 5.1) ([5bdee5c](https://github.com/tutilus/bifurk/commit/5bdee5c50e98fd367ebf6e254372b5780142f4f6))
* **server:** publie l'image du serveur à chaque version ([b922f35](https://github.com/tutilus/bifurk/commit/b922f356b6de09862c898669633c148c3c15021b))
