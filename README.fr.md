# Nexora

[English](README.md)

Un accueil sobre et léger pour Android TV : tes applis, tes vidéos à reprendre, tes entrées HDMI. Sans publicité, sans compte, sans statistiques et sans service en arrière-plan. L'APK pèse environ 100 Ko.

## Fonctions

- **Menu à gauche** : Accueil, Chaînes (ouvre le direct de [Séance](https://github.com/nox-atlas/seance)), Applications, Recherche, Paramètres, puis tes entrées TV et HDMI. Un appui long sur une entrée la renomme.
- **Reprendre** : une grande image avec résumé, et des lignes de vidéos non terminées par catégorie : YouTube et, si Séance est installée, films, séries, direct et streaming. Un appui long en masque une.
- **Applis** : une seule ligne. Un appui long sur OK permet de déplacer, masquer ou désinstaller une appli, ou de lui donner une touche (1 à 9).
- **Aussi** : chaînes favorites et recommandations, Wi-Fi et paramètres Android à côté de l'heure, couleur d'accent tirée de l'image, effet de profondeur et écran de veille. Les animations peuvent être coupées.
- Français, anglais et arabe, avec un affichage de droite à gauche en arabe.

## Installation

Android TV 8 ou plus récent.

- **Avec F-Droid** (propose les mises à jour) : ajoute ce dépôt, commun avec Séance :
  `https://nox-atlas.github.io/seance/fdroid/repo?fingerprint=9A15E0437E1156695D478CC96E68B553828CAB6632FB873A2C129A531F002107`
- **À la main** : télécharge l'APK de la [dernière version](https://github.com/nox-atlas/nexora/releases/latest).

Ouvre ensuite Nexora, choisis « Paramètres » dans le menu à gauche, puis « Choisir l'accueil de la télé ». Garde ton ancien accueil installé tant que le résultat ne te convient pas.

Empreinte SHA-256 du certificat :

```
365b0f9e8a1b9f9d94faa276362a523d1deb2a0836c587e73ff863d6f4b052a4
```

## Autorisations et vie privée

| Autorisation | Raison |
|---|---|
| Lire les sources TV (demandée une fois, refus possible) | Vidéos YouTube à reprendre, images à la une |
| État du réseau | Icône Wi-Fi ou Ethernet |
| Internet | Vignettes YouTube et images à la une, en HTTPS seulement |
| Demander une désinstallation | « Désinstaller » dans le menu ; Android demande confirmation |

Les images viennent des serveurs choisis par YouTube et par tes applis, qui voient donc ton adresse IP. Nexora n'envoie rien d'autre.

Séance ne partage sa liste qu'avec les applis signées avec la même clé : une version compilée par toi n'affichera que YouTube.

## Limites connues

- Testé sur une seule télé (Android 14). Les entrées peuvent se comporter autrement sur d'autres marques.
- YouTube ne fournit pas d'images à la une : Nexora montre tes dernières vidéos non terminées.

## Compilation

Il faut JDK 17 et Android SDK 35.

```
./gradlew testDebugUnitTest assembleDebug
```

## Licence

[GPL-3.0-or-later](LICENSE). Nexora n'est affilié ni à Google, ni à YouTube, ni aux applis affichées.
