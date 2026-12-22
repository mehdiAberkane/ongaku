# Ongaku, lecteur de musique Android

Lecteur de musique pour les fichiers audio stockés sur le téléphone (Kotlin, Jetpack Compose, Media3 / ExoPlayer). Dépôt public sur GitHub, branche `main`. Le `README.md` décrit les fonctionnalités, les permissions et la structure du code.

Les chemins et identifiants propres à la machine (dossier Todoom, ids des colonnes, SDK, JDK, téléphone de test) sont dans `CLAUDE.local.md`, ignoré par Git : ne jamais les recopier dans un fichier commité.

## Tickets (règle impérative)

Les tickets sont dans le tableau Todoom « Ongaku », lu et modifié par l'outil MCP todoom.

1. **On ne fait que les tickets de la colonne « À faire ».** Ne jamais toucher aux autres colonnes (« Backlog », « En cours » d'un autre travail, « A verifier », « Terminé ») ni aux cartes qu'elles contiennent, même si on le demande en passant : le signaler à l'utilisateur.
2. En commençant un ticket, le déplacer de « À faire » vers « En cours », avant de coder.
3. Développer sur une branche dédiée, commiter, ouvrir la pull request vers `main` sur GitHub (c'est la « MR » dont parle l'utilisateur), puis activer sa fusion automatique (`gh pr merge <n> --auto --squash`) : GitHub la fusionne dès que la CI est verte, jamais avant (contrôle obligatoire sur `main`).
4. Une fois fusionnée : revenir sur `main` et la mettre à jour (`git checkout main` puis `git pull`), puis déplacer le ticket de « En cours » vers « A verifier ». L'agent n'est pas prévenu de la fusion : il vérifie l'état de la pull request au message suivant de l'utilisateur.
5. « A verifier » → « Terminé » : **uniquement l'utilisateur**, qui teste lui-même.

Les seuls déplacements permis à l'agent : « À faire » → « En cours » → « A verifier ». Si la pull request ne couvre qu'une partie d'un ticket, le dire et ne pas le déplacer vers « A verifier ».

Ordre des tickets : toujours prendre la carte du haut de « À faire », telle que l'application Todoom l'affiche, puis descendre un par un. On l'obtient avec `next_card` (tableau Ongaku) ou `list_cards` sur « À faire », qui renvoient l'ordre d'affichage : ils appliquent le tri de la colonne (priorité, échéance, ordre manuel…) et suivent un changement de tri dans l'application. Ne jamais choisir par sujet ou par facilité, ni d'après le plus petit `order` des fichiers JSON.

Déplacer une carte : avec `move_card` de l'outil MCP todoom. Ne jamais calculer l'ordre à partir des fichiers JSON du Drive ni les écrire à la main.

## Principes de l'application

- **Lecture seule sur la musique** : Ongaku ne modifie, ne déplace et ne supprime jamais un fichier audio de lui-même. Seule exception (2026-12-02, choix de l'utilisateur) : la mise à la corbeille d'Android demandée par l'utilisateur, toujours par `MediaStore.createTrashRequest`, qui la fait confirmer par le système et garde le fichier 30 jours. Jamais de suppression définitive ni de permission d'écriture permanente. Playlists, favoris et réglages restent dans le stockage privé de l'application.
- **Identifiants de morceaux** : Android peut les redistribuer. Tout nouvel endroit qui enregistre un identifiant de morceau doit être recalé par `LibraryIdentity` (ajouter ses identifiants à `referenced` et leur appliquer `remap`), avec un test dans `LibraryIdentityTest`. Un identifiant négatif désigne un morceau introuvable gardé de côté.
- **Écriture de fichiers** : passer par `SafeFile.write` (tout-ou-rien), pas par `AtomicFile`.
- **Format de `ongaku.json`** : un nouveau champ est facultatif à la lecture (valeur par défaut s'il manque). Un changement de structure augmente `AppDataStore.VERSION` et ajoute son étape dans `migrate`, avec un test qui relit un fichier de l'ancienne version.
- **Internet : deux usages seulement** (choix de l'utilisateur, 2026-12-03 puis 2026-12-19) : les mises à jour (`AppUpdater`, adresses de GitHub) et la recherche de pochettes à la demande (`CoverSearch`, réglage désactivé par défaut : `musicbrainz.org`, `coverartarchive.org` et les serveurs d'`archive.org` où ce dernier redirige ; seuls le nom de l'album et son artiste partent). Toute connexion passe par `NetworkGate`, en HTTPS, chaque redirection vérifiée contre la liste de son usage (`NetworkRules`) ; un test échoue si du code ouvre une connexion ailleurs. Aucune autre fonction ne se sert du réseau. La sauvegarde vers Google Drive passe par le sélecteur de fichiers d'Android. Un APK n'est installé que si son SHA-256 est celui de la release, son paquet et sa clé ceux d'Ongaku, et sa version plus récente.
- **Numéro de version** : `app/version.properties`. Une publication = augmenter ce numéro dans une pull request, puis tag `vX.Y.Z` sur `main` (workflow `release.yml`, clé dans l'environnement GitHub `release`). La release porte l'APK, son `.sha256` et le SBOM CycloneDX (`tools/sbom.py`, tiré de `app/gradle.lockfile` et `gradle/verification-metadata.xml`).
- **Options d'apparence désactivables** : toute nouvelle option d'apparence peut être coupée dans les réglages.
- **Permissions facultatives** : une fonction qui demande une permission en plus (Bluetooth, superposition) doit rester utilisable sans elle et l'expliquer à l'utilisateur.
- Textes de l'interface en français.

## Compiler

```bash
./gradlew assembleRelease   # Windows : .\gradlew.bat assembleRelease (le .\ est obligatoire)
./gradlew assembleDebug
```

`JAVA_HOME` doit pointer vers un JDK 17 ou plus récent.

- Le téléphone de l'utilisateur tourne en **version de publication** : y réinstaller la publication après un test en débogage.
- Les deux versions sont signées avec la clé de `keystore.properties` (hors dépôt) : passer de l'une à l'autre ne demande pas de désinstaller. **Ne jamais désinstaller l'application du téléphone** : cela efface les listes, les favoris, les réglages et les widgets.
- Un plantage qui n'arrive qu'en publication vient en général de R8 : ajouter la règle dans `app/proguard-rules.pro`.

## Tests et intégration continue

```bash
./gradlew ktlintCheck lintDebug testDebugUnitTest createDebugUnitTestCoverageReport assembleDebug assembleRelease   # ce que lance la CI
```

- Tests unitaires dans `app/src/test` (JUnit 4, Robolectric pour `Uri`, `org.json` et `Context`). Toute logique pure modifiée ou ajoutée vient avec ses tests dans la même pull request.
- **Robolectric hors ligne** (ONG-75) : l'image d'Android qu'il charge (`android-all-instrumented`, API 24 fixée par `app/src/test/resources/robolectric.properties`, `robolectricAndroid` dans `gradle/libs.versions.toml`) est téléchargée par Gradle, verrouillée et vérifiée par empreinte comme les autres bibliothèques ; les tests tournent avec `robolectric.offline=true` et ne téléchargent rien. Si une montée de Robolectric réclame une autre image (tests en `IllegalArgumentException` dans `LocalDependencyResolver`), lire le nom attendu dans `DefaultSdkProvider` du jar de Robolectric (`<version Android>-robolectric-<révision>-i<N>`), changer `robolectricAndroid` (et le niveau d'API si Robolectric ne le prend plus en charge), puis régénérer le verrou et les empreintes ; la PR de Dependabot se refait ensuite par `@dependabot rebase`. Dependabot ignore cette image.
- Le fondu enchaîné et le compteur d'écoutes décident dans `CrossfadeRules` (sans lecteur, donc testable) ; `CrossfadeController` ne fait qu'appliquer. Garder cette séparation.
- Les API Media3 « instables » s'utilisent avec `@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)`, sinon le lint échoue.
- **Formatage** (ONG-72) : ktlint, réglé par `.editorconfig` (style `intellij_idea`, lignes de 140 caractères au plus). `./gradlew ktlintCheck` signale le code mal formaté (la CI le lance en premier et échoue) ; `./gradlew ktlintFormat` le corrige, à lancer avant de commiter. L'outil est le jar autonome `ktlint-cli` (`gradle/libs.versions.toml`), vérifié par empreinte comme le reste, sans plugin Gradle ; Dependabot le suit. Une règle qui s'oppose au style voulu se coupe dans `.editorconfig` avec sa raison (`ktlint_standard_<règle> = disabled`), pas sur place. Les fichiers sont LF dans le dépôt (CRLF dans la copie de travail sous Windows) : ktlint ne s'en préoccupe pas.
- **Lint bloquant** : tout avertissement fait échouer la CI (`warningsAsErrors`). Un avertissement se corrige ; sinon, il s'ignore à l'endroit précis (`tools:ignore`, `@SuppressLint`) avec un commentaire qui dit pourquoi. `app/lint.xml` ne coupe que les contrôles qui dépendent de la date (nouvelles versions disponibles), plus ce qui ne s'ignore pas dans le fichier lui-même (un dossier de ressources), chaque fois avec sa raison.
- **Couverture** : JaCoCo sur les tests unitaires (`createDebugUnitTestCoverageReport`) ; `tools/coverage.py` en écrit le résumé sur la page du job et fait échouer la CI sous le seuil des lignes (`--min` dans `ci.yml`). Le rapport complet (HTML et XML) est l'artefact `couverture` du job, gardé 14 jours ; en local, il est dans `app/build/reports/coverage/test/debug/`. Remonter le seuil quand la couverture progresse, ne jamais le baisser pour faire passer une PR.
- CI : `.github/workflows/ci.yml` (GitHub Actions) sur chaque pull request et sur `main` ; chaque jeudi, seul le job des vulnérabilités tourne, pour signaler une faille publiée pendant une période sans développement. Ne fusionner une pull request que si la CI est verte. Les actions sont épinglées par empreinte de commit, sur des versions publiées depuis au moins deux semaines.
- Avant de pousser, lancer la même commande en local.
- **Gradle en CI** : toujours par `bash tools/gradlew-ci.sh <arguments>` (ONG-78). Les dépôts Maven refusent parfois les runners GitHub (« 429 Too Many Requests » de Maven Central) ; le script affiche alors la cause en avertissement, attend une minute et relance une fois avec `--info`, dont les adresses et codes HTTP vont dans le résumé du job. Un échec de vérification des empreintes ou de tests n'est jamais relancé. Pas de portail Gradle dans `pluginManagement` : il sert pour le plugin Compose de Kotlin un autre POM que Maven Central, et Gradle s'y rabattait quand Maven Central refusait (échec de vérification). Un nouveau plugin doit donc venir de Google ou de Maven Central. Derrière `mavenCentral()`, un miroir exact de Maven Central tenu par Google (`maven-central.storage-download.googleapis.com`) sert de secours (ONG-79) : Maven Central répond parfois « introuvable » (404) aux runners GitHub pour un fichier qui existe, et Gradle passe alors au dépôt suivant. Mêmes octets, donc mêmes empreintes ; ne jamais ajouter un dépôt qui sert d'autres fichiers sous les mêmes noms.
- **Dépendances vérifiées** : Gradle contrôle l'empreinte de chaque bibliothèque téléchargée (`gradle/verification-metadata.xml`) et les versions livrées dans l'application sont verrouillées (`app/gradle.lockfile`). Après un ajout ou une mise à jour de dépendance : `./gradlew :app:dependencies --write-locks`, puis `./gradlew --write-verification-metadata sha256 ktlintCheck lintDebug testDebugUnitTest createDebugUnitTestCoverageReport assembleDebug assembleRelease` **avec un cache Gradle vide** (`GRADLE_USER_HOME` pointant vers un dossier neuf, supprimé ensuite) : avec le cache habituel, des fichiers de métadonnées déjà résolus ne sont pas retéléchargés, manquent dans le fichier, et la CI échoue. Sous Windows, l'empreinte de `aapt2` pour Linux (utilisée par la CI) n'est pas générée : la reprendre sur le dépôt Maven de Google et l'ajouter à la main.
- La CI cherche aussi les secrets dans tout l'historique (gitleaks) et les vulnérabilités connues des bibliothèques de `app/gradle.lockfile` (OSV-Scanner). Ces outils sont téléchargés depuis leurs publications officielles et vérifiés par empreinte.
- **Analyse statique de sécurité** : `.github/workflows/codeql.yml` (CodeQL, requêtes `security-extended`) sur chaque PR, sur `main` et chaque lundi. Kotlin ne s'analyse qu'en compilant (bibliothèques en cache, cache de compilation coupé par `--no-build-cache`) : CodeQL doit prendre en charge la version de Kotlin du projet (vérifier sa liste avant de monter Kotlin). Les alertes sont dans l'onglet Security ; une alerte se corrige, ou se ferme sur GitHub avec sa justification, jamais en silence.

## Mises à jour des dépendances (Dependabot)

`.github/dependabot.yml` propose les nouvelles versions publiées depuis au moins deux semaines (`cooldown`) : actions GitHub le lundi, bibliothèques Gradle le mercredi (deux jours différents, pour qu'une PR ne mette pas l'autre en retard sur `main`). Les versions mineures et correctives arrivent groupées en une PR par écosystème ; une version majeure a sa propre PR. Chaque PR est assignée à l'utilisateur.

Le workflow `.github/workflows/dependabot.yml` (choix de l'utilisateur, 2026-12-04) les traite seul :
- **PR Gradle** : il régénère `app/gradle.lockfile` et `gradle/verification-metadata.xml` sous Linux avec un cache vide, y ajoute l'empreinte de l'`aapt2` Windows (prise sur Google Maven, SHA-1 vérifiée), et pousse ces deux fichiers sur la branche de la PR.
- **Versions mineures et correctives** : il active la fusion automatique ; GitHub fusionne quand la CI est verte. Les tests unitaires servent de garde-fou.
- **Versions majeures** : rien d'automatique. L'agent crée une carte dans le Backlog quand il en voit une ; elle se traite comme un ticket, avec un essai sur l'émulateur pour AGP, Kotlin ou Compose.
- Le jeton `DEPENDABOT_PAT` (jeton à granularité fine limité à ce dépôt, droits Contents et Pull requests en écriture) sert à pousser, à fusionner et à commenter : un push fait avec le jeton par défaut ne relancerait pas la CI, et Dependabot n'obéit qu'à un compte qui a les droits d'écriture. Il est enregistré deux fois sous ce nom : en secret **Dependabot** (lu par `dependabot.yml`) et en secret **Actions** (lu par `dependabot-rebase.yml`). Il n'est jamais donné au job qui exécute Gradle. Quand il expire, le renouveler aux deux endroits ; sinon les PR Gradle restent rouges et les PR en retard ne sont plus remises à jour.
- **PR en retard sur `main`** (contrôles en mode strict) : à chaque push sur `main`, `.github/workflows/dependabot-rebase.yml` commente `@dependabot rebase` (branche avec ses seuls commits) ou `@dependabot recreate` (branche modifiée par le verrou poussé ou à la main) sur chaque PR de Dependabot en fusion automatique et en retard (ONG-76). Dependabot repousse, la CI repart, le verrou est régénéré et la PR se fusionne seule. Pas de `gh pr update-branch` : il fusionnerait deux verrous Gradle sans les régénérer. Une PR Gradle bloquée se répare à la main : `gh pr checkout <n>`, régénérer comme décrit plus haut, pousser.
- Dependabot ne suit pas gitleaks ni OSV-Scanner, téléchargés dans `ci.yml` : leurs versions et empreintes se mettent à jour à la main.

## Tester sur l'émulateur (d'abord)

Un appareil Android virtuel sert aux essais courants : il n'a aucune donnée de l'utilisateur, on peut tout y faire (accorder ou retirer des autorisations, remplir et vider les listes, lancer la lecture) sans sauvegarde ni restauration.

- Émulateur du SDK Android, image Android 16 « Google APIs » x86_64, accélérée par l'hyperviseur de Windows (WHPX). Docker ne convient pas : sous Windows, il n'offre pas l'accélération dont les images Android ont besoin.
- Créer l'appareil une fois : `sdkmanager emulator "system-images;android-36;google_apis;x86_64"` puis `avdmanager create avd -n ongaku_test -k "system-images;android-36;google_apis;x86_64" -d pixel_7`.
- Démarrer : `emulator -avd ongaku_test -no-snapshot-save -no-boot-anim`, attendre `getprop sys.boot_completed` = 1 (environ 3 minutes la première fois).
- Musique de test : `python tools/test-music.py <dossier>` (Python seul, aucune musique protégée : des notes douces avec de vrais tags), puis `adb -s emulator-5554 push <dossier>/. /sdcard/Music/` et `adb -s emulator-5554 shell content call --method scan_volume --uri content://media --arg external_primary`.
- Installer la version de débogage et accorder l'accès : `adb -s emulator-5554 shell pm grant fr.devsecopsforce.ongaku android.permission.READ_MEDIA_AUDIO`.
- Quand le téléphone est aussi branché, **toujours** préciser l'appareil (`adb -s`) : une commande sans `-s` échoue, et une commande vers le mauvais appareil toucherait aux vraies données.
- Garder le vrai téléphone pour ce que l'émulateur ne reproduit pas : Bluetooth et voiture, OnePlus (verrouillage, autorisations), performances sur une vraie bibliothèque.

## Tester sur le téléphone

- Tester sur le vrai téléphone de l'utilisateur, branché en USB (`adb`), et vérifier le résultat (état de la session média, capture d'écran) plutôt que de le supposer.
- Le téléphone est souvent verrouillé : vérifier `isKeyguardShowing` avant de toucher l'écran, et sinon demander à l'utilisateur de le déverrouiller.
- Les données de l'utilisateur sont réelles : sauvegarder les préférences touchées par un test (`run-as fr.devsecopsforce.ongaku`) et les remettre après ; ne jamais modifier ni supprimer `files/ongaku.json` (playlists, favoris).
- Remettre la lecture dans l'état où l'utilisateur l'a laissée (en pause, même file).
- Un widget `RemoteViews` n'accepte que certaines vues : pas de `<View>` simple (le widget plante), utiliser `FrameLayout`.

## Git

- Messages de commit en français, courts, à l'impératif ou descriptifs.
- Ne jamais commiter `local.properties`, `CLAUDE.local.md`, des clés de signature ou des APK.
