# Nexora

[English](README.md)

Un accueil sobre et léger pour Android TV : tes applis, tes vidéos à reprendre, tes entrées HDMI. Sans publicité, sans compte, sans statistiques et sans service en arrière-plan. L'APK pèse environ 70 Ko.

## Fonctions

- **Applis** : une seule ligne. Un appui long sur OK permet de déplacer, masquer ou désinstaller une appli, ou de lui donner une touche.
- **Reprendre** : tes vidéos YouTube non terminées et, si l'appli est installée, tes films, séries et chaînes de [Séance](https://github.com/nox-atlas/seance).
- **Accès directs** : entrées HDMI, TV, toutes les applis, Wi-Fi, paramètres Android. Les touches 1 à 9 ouvrent l'appli de ton choix.
- **Fond animé** : la couleur de l'appli sélectionnée et, si elle les fournit à Android TV, ses images à la une. L'animation s'arrête d'elle-même et peut être coupée.
- Français, anglais et arabe, avec un affichage de droite à gauche en arabe.

## Installation

Android TV 8 ou plus récent.

- **Avec F-Droid** (propose les mises à jour) : ajoute ce dépôt, commun avec Séance :
  `https://nox-atlas.github.io/seance/fdroid/repo?fingerprint=9A15E0437E1156695D478CC96E68B553828CAB6632FB873A2C129A531F002107`
- **À la main** : télécharge l'APK de la [dernière version](https://github.com/nox-atlas/nexora/releases/latest).

Ouvre ensuite Nexora, choisis « Nexora » sur la ligne du bas, puis « Choisir l'accueil de la télé ». Garde ton ancien accueil installé tant que le résultat ne te convient pas.

Empreinte SHA-256 du certificat :

```
365b0f9e8a1b9f9d94faa276362a523d1deb2a0836c587e73ff863d6f4b052a4
```

## Autorisations et vie privée

| Autorisation | Raison |
|---|---|
| Lire les sources TV (demandée une fois, refus possible) | Vidéos YouTube à reprendre, images à la une |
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
