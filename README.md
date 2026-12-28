<h1 align="center">Ondine</h1>

<p align="center">
  Ta musique Navidrome sur Android, avec un égaliseur et l'écoute hors ligne.
</p>

<p align="center">
  <a href="../../releases/latest"><b>Télécharger l'app (ondine.apk)</b></a>
  · <a href="#mode-demploi">Mode d'emploi</a>
  · <a href="#en-cas-de-souci">En cas de souci</a>
</p>

<p align="center">
  <img src="docs/captures/accueil.png" width="24%" alt="Accueil : lecture au hasard et albums écoutés ou ajoutés récemment">
  <img src="docs/captures/lecteur.png" width="24%" alt="Lecteur plein écran avec la pochette, la barre de progression et les commandes">
  <img src="docs/captures/egaliseur.png" width="24%" alt="Égaliseur 10 bandes avec le préréglage Rock">
  <img src="docs/captures/bibliotheque.png" width="24%" alt="Bibliothèque : favoris, téléchargements et playlists">
</p>

Ondine lit la musique de ton propre serveur [Navidrome](https://www.navidrome.org). Il n'y a pas de compte à créer : l'app ne parle qu'à ton serveur.

## Ce qu'elle fait

- **Écouter** : lecture écran éteint, file d'attente retrouvée au redémarrage, lecture aléatoire et répétition.
- **Retrouver** : recherche par titre, album ou artiste, playlists et favoris synchronisés avec le serveur.
- **Organiser** : playlists à créer, renommer, réordonner et supprimer, enregistrées sur le serveur.
- **Régler le son** : égaliseur 10 bandes, 12 préréglages et autant de préréglages à toi que tu veux.
- **Diffuser** : lecture sur Chromecast, enceintes et téléviseurs compatibles Google Cast.
- **Emporter** : titres, albums et playlists téléchargés sur le téléphone.
- **Économiser les données** : qualité réglable séparément en Wi-Fi et en données mobiles.

## Mode d'emploi

### 1. Installer

Il faut Android 8 ou plus et un serveur Navidrome accessible depuis le téléphone.

1. Sur le téléphone, ouvre la [dernière version](../../releases/latest) et touche `ondine.apk`.
2. Ouvre le fichier téléchargé. Si Android le demande, autorise ton navigateur à installer des applications.

Pour mettre à jour, installe la nouvelle version par-dessus l'ancienne : tes réglages et tes téléchargements restent.

### 2. Se connecter

Entre l'adresse de ton serveur, ton identifiant et ton mot de passe Navidrome.

| Ton serveur | Ce que tu écris |
| --- | --- |
| Sur Internet, en HTTPS | `musique.exemple.fr` |
| À la maison, sur le même Wi-Fi | `192.168.1.20:4533` |
| Sur Internet, sans HTTPS | `http://musique.exemple.fr:4533` |

Sans HTTPS, la connexion n'est pas chiffrée : garde ce cas pour ton réseau local ou un VPN.

Le mot de passe n'est pas enregistré sur le téléphone. L'app garde à la place un jeton, qui donne accès au serveur tant que tu ne changes pas de mot de passe.

<p align="center"><img src="docs/captures/connexion.png" width="240" alt="Écran de connexion : adresse du serveur, identifiant et mot de passe"></p>

### 3. Écouter

- **Au fil de l'eau**, sur l'accueil, lance 100 titres au hasard.
- Touche un titre pour lancer l'album ou la playlist à partir de là.
- Touche **⋮** (ou appuie longuement sur un titre) pour le lire ensuite, l'ajouter à la file, à une playlist ou aux favoris.
- Touche le petit lecteur en bas pour l'ouvrir en grand. Fais-le glisser vers le bas pour le refermer.
- **File d'attente**, dans le lecteur, montre la suite et permet d'en retirer des titres.

<p align="center"><img src="docs/captures/album.png" width="240" alt="Page d'un album avec les boutons Écouter et Aléatoire et la liste des titres"></p>

### 4. Gérer tes playlists

- **Créer** : dans **Bibliothèque**, touche **Nouvelle playlist**.
- **Remplir** : passe par **⋮** à côté d'un titre, ou par l'icône d'ajout en haut d'un album pour l'ajouter en entier.
- **Modifier** : ouvre la playlist et touche le crayon. Tu peux la renommer, déplacer les titres par la poignée à gauche et en retirer avec la croix. Rien ne change avant **Enregistrer**.
- **Supprimer** : la corbeille, dans ce même écran. La playlist disparaît du serveur, mais pas ses titres.

Tu peux modifier seulement tes propres playlists, pas celles que d'autres partagent ni celles que le serveur calcule tout seul.

<p align="center"><img src="docs/captures/playlist.png" width="240" alt="Écran de modification d'une playlist : nom, poignées de déplacement et croix pour retirer un titre"></p>

### 5. Régler l'égaliseur

Ouvre-le depuis le lecteur ou l'icône en haut de l'accueil.

1. Choisis un préréglage : Neutre, Basses, Aigus, Rock, Pop, Électro, Hip-hop, Jazz, Classique, Acoustique, Voix ou Volume bas.
2. Fais glisser une bande pour l'ajuster. La courbe montre l'effet réel sur le son.
3. Touche **Enregistrer ce réglage** et donne-lui un nom. Il apparaît sous « Les tiens ».

Pour modifier un de tes préréglages, change les bandes puis enregistre sous le même nom. **Renommer** et **Supprimer** apparaissent quand il est sélectionné.

Laisse **Éviter la saturation** activé : le volume baisse un peu quand tu montes des bandes, ce qui évite un son déformé.

<p align="center"><img src="docs/captures/prereglage.png" width="240" alt="Fenêtre pour nommer et enregistrer un préréglage personnel"></p>

### 6. Écouter sans connexion

1. Dans un album ou une playlist, touche la flèche en haut à droite. Pour un seul titre, passe par **⋮**.
2. Retrouve tout dans **Bibliothèque › Téléchargés**.

Les titres sont enregistrés dans leur qualité d'origine et sont utilisés même quand tu es connecté, pour ne pas les recharger. La place occupée s'affiche dans les réglages. Se déconnecter du serveur efface les téléchargements du téléphone.

<p align="center"><img src="docs/captures/telecharges.png" width="240" alt="Liste des titres téléchargés sur le téléphone"></p>

### 7. Écouter sur un Chromecast

1. Connecte le téléphone au même Wi-Fi que le Chromecast.
2. Touche l'icône Cast, sur l'accueil ou dans le lecteur, puis choisis l'appareil.
3. Règle le volume dans cette même fenêtre. Pour revenir au téléphone, touche **Ce téléphone**.

La musique va directement de ton serveur au Chromecast, qui doit donc pouvoir le joindre :

- Écris une adresse IP (`192.168.1.20:4533`) ou un nom de domaine public. Un nom local comme `nas.local` ne marche généralement pas.
- Une adresse accessible seulement par le VPN du téléphone (Tailscale, WireGuard…) ne marche pas non plus.

L'égaliseur n'agit que sur le son du téléphone. Les formats que le Chromecast ne lit pas sont convertis en MP3 par le serveur. Pendant la diffusion, le Chromecast reçoit le jeton d'accès à ton serveur : utilise seulement un appareil de confiance.

## En cas de souci

| Problème | À essayer |
| --- | --- |
| « Serveur introuvable » ou « ne répond pas » | Ouvre l'adresse dans le navigateur du téléphone. Si elle ne s'affiche pas non plus, le problème vient du réseau ou du serveur. |
| « Connexion sécurisée impossible » | Ton serveur n'a pas de certificat HTTPS valide. Sur ton réseau local, écris l'adresse avec `http://`. |
| Le Chromecast se connecte mais ne joue rien | Il n'arrive pas à joindre ton serveur : vois [l'étape 7](#7-écouter-sur-un-chromecast). |
| Un titre ne se lit pas | Choisis une qualité MP3 dans les réglages : le serveur convertit le fichier. |
| Un nouvel album n'apparaît pas | Attends que Navidrome ait analysé le dossier, puis tire l'accueil vers le bas. |

## Pas encore disponible

- Chercher sur YouTube un titre absent de ta bibliothèque.
- Envoyer un fichier du téléphone vers le serveur.

<details>
<summary><b>Pour modifier l'app</b></summary>

Chaque changement du code sur `main` relance les tests, fabrique l'APK et publie une version. Avec Android Studio, ouvre le dossier et lance Run.

| Dossier | Contenu |
| --- | --- |
| `app/…/core` | Client Navidrome, égaliseur, téléchargements (testés, sans dépendance à Android) |
| `app/…/playback` | Lecture en arrière-plan et branchement de l'égaliseur |
| `app/…/data` | État partagé et réglages |
| `app/…/ui` | Écrans |
| `demo` | Serveur de démonstration et parcours automatique qui teste l'app et refait les captures |

### Faire ta propre version

Fais un fork, puis active les Actions dans l'onglet **Actions** de ton dépôt : il fabriquera ses propres APK.

- Change `applicationId` dans `app/build.gradle.kts` pour que ta version cohabite avec l'originale.
- Sans clé à toi, l'APK est signé avec une clé de test qui change à chaque fois : il faut désinstaller l'app avant chaque mise à jour.
- Pour des mises à jour normales, crée une clé PKCS12 d'alias `ondine` et ajoute un secret `ONDINE_CLE` au format `motdepasse:clé-en-base64` (mot de passe sans `:`).

</details>

---

## Licence

Le code est sous [licence MIT](LICENSE) : tu peux l'utiliser, le modifier et le redistribuer, à condition de garder la mention de licence. La police Bricolage Grotesque reste sous [licence OFL](docs/licences/BricolageGrotesque-OFL.txt).

Les artistes, albums et pochettes des captures sont inventés. Ondine est un projet indépendant, sans lien avec Navidrome.
