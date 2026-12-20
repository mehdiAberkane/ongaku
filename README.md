# Ongaku

Lecteur de musique Android pour les fichiers audio stockés sur le téléphone. Aucun compte, aucune
publicité. Internet ne sert qu'à deux choses, vers une liste fermée d'adresses :
les mises à jour (releases du dépôt GitHub) et, seulement si tu actives le réglage et le demandes, la
recherche de pochettes (`musicbrainz.org`, `coverartarchive.org` et les serveurs d'`archive.org` où il
redirige), qui envoie le nom de l'album et son artiste.

Écrit en Kotlin avec Jetpack Compose (Material 3) et Media3 / ExoPlayer.

## Fonctionnalités

- **Bibliothèque** : morceaux, albums, artistes, ajouts récents, favoris et playlists. Un tag à plusieurs artistes (« A; B ») les range tous, comme Kanade : le morceau est sous chacun d'eux.
- **Recherche et tri** : recherche dans les titres, albums et artistes, puis dans les genres,
  années, compositeurs, dossiers et noms de fichiers, sans tenir compte des accents ni des
  majuscules ; les paroles se cherchent à la demande ; les dernières recherches sont proposées ; tri des titres (titre, artiste, album, date d'ajout, durée, écoutes)
  et des albums (nom, artiste, année), retenu d'un lancement à l'autre ; index par lettre pour
  parcourir vite les longues listes. Les pages d'artiste, de genre, de liste et les favoris se
  trient aussi, sans changer l'ordre enregistré d'une liste. Un bouton ramène au morceau en cours.
- **Sélection multiple** : appui long sur un morceau, puis lire la sélection, la mettre en favoris,
  l'ajouter à la file ou à une liste, la retirer de la liste ouverte. Un second appui long prend tout
  ce qui va du dernier choisi au morceau touché ; un bouton sélectionne toute la liste.
- **Bouton « précédent »** : un réglage (désactivé par défaut) lui fait toujours passer au morceau
  précédent, depuis l'application, la notification, le widget, la voiture ou un casque.
- **Pochettes manquantes** : réglage désactivé par défaut. À la demande (menu d'un album, ou Santé
  de la bibliothèque), cherche sur MusicBrainz et Cover Art Archive ; la pochette est montrée avant
  d'être gardée, dans le stockage d'Ongaku, jamais dans le fichier. Seuls le nom de l'album et son
  artiste sont envoyés.
- **Menu d'un morceau** : aller à son album ou à son artiste, voir les informations du fichier
  (format, débit, fréquence, durée, taille, emplacement, date d'ajout, écoutes), le partager avec
  une autre application par le partage d'Android (le fichier est prêté en lecture, Ongaku n'envoie rien).
- **Mettre un fichier à la corbeille** (Android 11 et plus) : depuis le menu d'un morceau ou une
  sélection. Android demande la confirmation et garde le fichier 30 jours dans sa corbeille ; le
  morceau quitte les favoris, les listes et la file.
- **Modifier les informations** : titre, artiste, artiste de l'album, album, genre, année et
  pochette, corrigés depuis le menu d'un morceau. Les corrections restent dans Ongaku (le fichier
  n'est pas modifié) et entrent dans la sauvegarde ; un bouton revient aux tags du fichier.
- **Lecture** : file d'attente, lecture aléatoire, répétition, fondu enchaîné réglable, pause quand
  les écouteurs sont débranchés, reprise de la dernière file au redémarrage.
- **Mix et file sans fin** : « Lancer un mix » (menu d'un morceau) enchaîne une cinquantaine de
  titres proches (artiste, genre, décennie, morceaux souvent écoutés à la suite), sans deux fois de
  suite le même artiste. La « file sans fin » (désactivée par défaut) ajoute des titres proches quand
  la file arrive au bout. Tout est calculé sur le téléphone, dans le filtre de la bibliothèque.
- **Normalisation du volume** (ReplayGain, désactivée par défaut) : un morceau trop fort est baissé
  d'après les étiquettes REPLAYGAIN_TRACK_GAIN et REPLAYGAIN_ALBUM_GAIN du fichier (FLAC, Ogg, MP3,
  M4A), en mode piste ou album, avec une préamplification réglable. Le volume d'Android ne sait que
  baisser : un morceau n'est jamais amplifié, donc jamais saturé. Sans étiquette, rien ne change ; les
  fichiers ne sont jamais modifiés. L'écran d'infos d'un morceau montre les gains lus.
- **Gestes** : balayer la pochette pour changer de morceau ou vers le bas pour fermer l'écran de
  lecture, deux appuis sur un bord pour reculer ou avancer de 10 secondes, balayer le mini-lecteur
  pour changer de morceau. Désactivables dans les réglages.
- **Minuteur de sommeil** : arrêt après 15, 30, 45, 60 minutes ou une durée libre, avec « Ajouter
  5 minutes », ou à la fin du morceau, de l'album ou de la file, réglé depuis l'écran de lecture ; le
  volume baisse sur la dernière minute (désactivable dans les réglages). Il survit à l'arrêt de
  l'application par Android.
- **Répétition d'un passage** : le bouton A-B de l'écran de lecture marque le début, puis la fin.
- **Sauter les silences** : pour les podcasts et livres audio (désactivé par défaut, dans les réglages).
- **Ordre aléatoire gardé** : après un redémarrage, « suivant » donne les mêmes morceaux.
- **Listes automatiques** : ajouts récents, Top, écoutés récemment, jamais écoutés, moins écoutés,
  redécouvertes (taille réglable) ; listes par règle (genre, années, durée, dossier,
  compositeur, note) qui se mettent à jour seules.
- **Notes** : de une à cinq étoiles par morceau, depuis son menu ; elles restent dans Ongaku, rien
  n'est écrit dans les fichiers.
- **Listes M3U** : export d'une playlist en `.m3u8` (chemins relatifs au fichier) et import d'un
  `.m3u` / `.m3u8` venu d'un autre lecteur ou d'un PC ; les morceaux sont retrouvés par chemin, puis
  par nom de fichier, et les introuvables sont énumérés.
- **Corbeille des listes** : une playlist supprimée peut être rétablie tout de suite (« Annuler »)
  ou depuis « Listes supprimées » pendant trente jours, puis elle est effacée.
- **Paysage et tablette** : bibliothèque à gauche et lecteur toujours visible à droite quand
  l'écran est assez large.
- **Android Auto** : favoris, listes, albums et, sous « Plus », artistes, ajouts récents, plus
  écoutés, genres, listes par règle et dossiers depuis la voiture ; recherche vocale ; « Joue … sur Ongaku » marche aussi avec l'Assistant.
- **Tuile et raccourcis** : une tuile « Ongaku » dans les réglages rapides (lecture et pause, reprend la
  dernière lecture si rien ne joue) ; appui long sur l'icône : reprendre, tout en aléatoire, favoris.
- **Notification** : boutons « favori » (cœur plein si le morceau en est un) et « lecture aléatoire »
  dans la notification et les commandes multimédias, en plus des commandes habituelles.
- **Podcasts et livres audio** : vitesse de 0,5× à 2× depuis le lecteur (avec ou sans correction de
  hauteur), boutons d'avance et de recul de 10 ou 30 secondes, et reprise des morceaux plus longs
  qu'un seuil réglable (5 à 30 minutes) là où on les a laissés.
- **Statistiques** : historique daté des écoutes, temps écouté par jour, semaine, mois et année,
  classements des morceaux, artistes et albums, bilan annuel. Tout reste sur le téléphone et
  entre dans la sauvegarde. Le **bilan d'écoute** d'un mois ou d'une année (temps écouté et
  comparaison avec la période précédente, tops, jour le plus actif, découvertes) s'enregistre en
  image par le sélecteur de fichiers d'Android.
- **Santé de la bibliothèque** (réglages) : listes en lecture seule des doublons probables (même
  titre et même artiste, durées proches, avec dossier, format et taille), des morceaux sans titre,
  artiste ou album selon Android, des albums sans pochette et des fichiers que le lecteur n'a pas
  pu lire. Une correction de tags dans Ongaku retire le morceau de la liste ; chaque ligne a le
  menu habituel (corriger les tags, mettre à la corbeille). Rien n'y est modifié.
- **Journal de débogage** (réglages, éteint par défaut) : quand un bug de lecture revient (un morceau
  qui repart du début…), on l'allume ; chaque changement de morceau, saut de position, pause ou
  erreur du lecteur y est noté avec sa cause, ainsi que les étapes du fondu et les commandes reçues
  (avec l'application qui les envoie). Le fichier reste dans le stockage privé, avec les titres
  écoutés, garde les 3 000 dernières lignes et ne part nulle part : on l'enregistre soi-même par le
  sélecteur de fichiers d'Android pour le faire analyser.
- **Genres et années** : onglets par genre (tag genre, Android 11 et plus) et par décennie ; albums
  en liste ou en grille de pochettes.
- **Dossiers** : un onglet qui suit l'arborescence du téléphone ; lecture d'un dossier avec ses
  sous-dossiers, ou de ses seuls fichiers.
- **Égaliseur** : bandes et préréglages du téléphone, amplification des basses, coupé par défaut ;
  accès à l'égaliseur du téléphone quand il en propose un. Les fichiers ne sont jamais modifiés.
- **Paroles hors ligne** : celles des tags (MP3, FLAC) ou d'un fichier `.lrc` posé à côté du
  morceau, dans un dossier choisi en lecture seule dans les réglages. Les paroles synchronisées
  suivent la lecture ; toucher une ligne y fait sauter.
- **Lecture automatique en Bluetooth** : la musique reprend quand un appareil choisi se connecte.
- **Écran de verrouillage** : écran de lecture affiché par-dessus le verrouillage, sans accès à la
  bibliothèque ni aux réglages. Son bouton « Déverrouiller » ouvre le déverrouillage d'Android
  (sur certains téléphones, l'empreinte ne marche pas tant que cet écran est affiché).
- **Widgets** : trois formats pour l'écran d'accueil (ligne, rectangle, carré).
- **Apparence** : couleurs du système, pastilles ou couleur personnalisée au sélecteur (teinte, saturation, luminosité, aperçu clair et sombre, couleur corrigée si le thème devenait illisible), noir pur pour écran OLED, images de
  fond (générale, par album ou par morceau ; celle d'un album lui sert aussi de vignette dans la liste des albums) avec flou et assombrissement, taille du texte, affichage compact.
- **Filtres** : extensions de fichier affichées, dossiers surveillés, durée minimale et maximale.
- **Sauvegarde complète** : une archive ZIP avec les playlists, favoris, notes, listes par règle,
  historique et compteurs d'écoute, réglages, apparence, filtres, égaliseur et images de fond.
  Les morceaux sont retrouvés par leurs tags, donc la sauvegarde fonctionne d'un téléphone à
  l'autre ; l'import ajoute sans rien effacer. Après le choix du fichier, un aperçu donne la date de
  la sauvegarde et le contenu de chaque partie (listes, favoris et notes, listes par règle, historique et
  compteurs, corrections de tags, images de fond, réglages), avec une case par partie et la liste
  des morceaux introuvables sur ce téléphone ; rien n'est écrit ni copié avant « Importer ». Les
  réglages, décochés au départ, remplacent ceux du téléphone, et seuls les réglages connus, du bon
  type et dans leurs bornes sont repris ; la lecture automatique Bluetooth et le lecteur sur
  l'écran de verrouillage ne le sont jamais. Les anciennes sauvegardes JSON s'importent encore.
- **Sauvegarde automatique** : chaque jour, semaine ou mois, dans un dossier choisi une fois
  (éventuellement synchronisé par une autre application) ; les N dernières sont gardées.

Les playlists, favoris et réglages restent dans le stockage privé de l'application : Ongaku n'écrit
jamais dans les fichiers audio. La seule exception est la mise à la corbeille, que vous demandez
et qu'Android vous fait confirmer.

## Prérequis

- Android 8.0 (API 26) ou plus récent.
- Pour compiler : JDK 17 ou plus récent et le SDK Android (API 37). Android Studio fournit les deux.

## Compiler et installer

Pour l'usage quotidien, installez la **version de publication** : le code est réduit et optimisé
par R8 et un profil de démarrage est fourni, ce qui la rend nettement plus fluide que la version
de débogage (défilement, ouverture de l'écran de lecture, démarrage).

```bash
./gradlew installRelease
```

L'APK est produit dans `app/build/outputs/apk/release/`. Pour le développement, la version de
débogage reste disponible avec `./gradlew installDebug`.

Sous Windows, utilisez `gradlew.bat` à la place de `./gradlew`.

### Clé de signature

La clé ne fait pas partie du dépôt. Créez-la une fois, hors du dépôt :

```bash
keytool -genkeypair -keystore ~/.android-signing/ongaku-release.jks -storetype PKCS12 \
  -alias ongaku -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Ongaku"
```

puis un fichier `keystore.properties` à la racine du projet (ignoré par Git) :

```properties
storeFile=/chemin/absolu/vers/ongaku-release.jks
storePassword=…
keyAlias=ongaku
keyPassword=…
```

Avec ce fichier, la version de publication **et** la version de débogage sont signées avec cette
clé : on peut passer de l'une à l'autre sur le téléphone sans désinstaller, donc sans perdre ses
listes ni ses réglages. Sans ce fichier, la version de publication est produite non signée.

Gardez une copie de la clé et de son mot de passe en lieu sûr : sans elle, une mise à jour
oblige à désinstaller l'application, ce qui efface les listes, les favoris et les réglages.

## Publier une version

Le numéro de version est dans `app/version.properties` (`versionName=1.2.3`, d'où
`versionCode = 10203`). Pour publier : augmenter ce numéro dans une pull request, puis, une fois
fusionnée, pousser le tag correspondant sur `main` :

```bash
git tag v1.2.3 && git push origin v1.2.3
```

Le workflow « Publication » (`.github/workflows/release.yml`) compile et signe l'APK, vérifie
l'empreinte du certificat, puis crée la release GitHub avec `ongaku-1.2.3.apk`, son fichier
`.sha256` et `ongaku-1.2.3.cdx.json`. Il refuse un tag qui ne correspond pas à `app/version.properties`.

`ongaku-1.2.3.cdx.json` est le SBOM (format CycloneDX) : la liste des bibliothèques livrées dans
l'APK, tirée du verrou `app/gradle.lockfile` (`releaseRuntimeClasspath`), avec l'empreinte SHA-256
de chaque `.aar` ou `.jar` vérifiée par Gradle (`gradle/verification-metadata.xml`). Le script
`tools/sbom.py` le produit, sans plugin Gradle ; la CI le construit à chaque pull request.

La clé de signature n'est que dans l'environnement GitHub protégé `release` (branche `main` et tags
`v*`), sous forme de secrets : `ONGAKU_KEYSTORE_BASE64` (le fichier `.jks` en base64),
`ONGAKU_STORE_PASSWORD`, `ONGAKU_KEY_ALIAS` et `ONGAKU_KEY_PASSWORD`.

Pour vérifier un APK téléchargé à la main :

```bash
sha256sum -c ongaku-1.2.3.apk.sha256
apksigner verify --print-certs ongaku-1.2.3.apk   # SHA-256 du certificat : bbdd4b01…a52ba30e
```

### Mises à jour dans l'application

Ongaku cherche la dernière release au lancement (au plus une fois par jour, désactivable dans les
réglages) et par le bouton « Rechercher une mise à jour ». Il télécharge l'APK en HTTPS depuis
GitHub seulement, et ne l'installe que si son empreinte est celle publiée, si c'est bien Ongaku,
en version plus récente et signé avec la même clé. Android fait confirmer chaque installation.

Pour essayer sans publier, la version de débogage accepte un faux serveur :
`./gradlew assembleDebug -PupdateApi=http://10.0.2.2:8000/latest` (adresse de l'ordinateur vue
depuis l'émulateur, seule adresse en clair autorisée, et seulement en débogage).

## Tests

```bash
./gradlew ktlintCheck lintDebug testDebugUnitTest
```

`./gradlew ktlintFormat` corrige le formatage du Kotlin (ktlint, réglé par `.editorconfig`) ; la CI
échoue sur du code mal formaté.

Les tests unitaires (`app/src/test`) couvrent la sauvegarde des listes, le stockage des données, le
filtre de la bibliothèque, le regroupement en albums et en artistes, et les décisions du fondu
enchaîné et du compteur d'écoutes. Ils tournent sur l'ordinateur, sans téléphone. La même
vérification, avec la compilation des deux versions, tourne sur GitHub Actions à chaque pull request.

## Permissions

| Permission | Usage |
| --- | --- |
| Accès à la musique (`READ_MEDIA_AUDIO`, ou `READ_EXTERNAL_STORAGE` avant Android 13) | Lire les fichiers audio du téléphone. |
| Service au premier plan, `WAKE_LOCK` | Continuer la lecture écran éteint. |
| Appareils à proximité (`BLUETOOTH_CONNECT`) | Lecture automatique quand un appareil Bluetooth choisi se connecte. Facultative. |
| Superposition (`SYSTEM_ALERT_WINDOW`) | Ouvrir l'écran de lecture sur le verrouillage depuis l'arrière-plan ; Ongaku ne dessine aucune superposition. Facultative, demandée seulement si l'option est activée. |
| Internet (`INTERNET`) | En HTTPS : mises à jour depuis GitHub, et recherche de pochettes à la demande (désactivée par défaut). |
| Installer des applications (`REQUEST_INSTALL_PACKAGES`) | Installer la mise à jour téléchargée, après confirmation. Facultative : sans elle, Ongaku propose la page de la release. |

## Structure

```
app/src/main/java/fr/devsecopsforce/ongaku/
├── data/       bibliothèque, playlists, réglages, sauvegarde
├── playback/   service de lecture, fondu enchaîné, reprise, Bluetooth
├── ui/         écrans Compose et ViewModels
└── widget/     widgets de l'écran d'accueil
```

## Licence

Domaine public, sous [The Unlicense](LICENSE).
