# Mes parcours

Traqueur GPS Android privé pour activités de plein air : enregistrement de parcours,
carte OSM, statistiques en direct, import/export GPX & KML, fusion de parcours.

Application personnelle (dédiée « à mon père Thierry »), sans compte ni serveur :
toutes les données restent sur l'appareil.

- **Tout est en français, et seulement en français** : interface, code, commentaires,
  tests, workflows, README, notes de version, messages de commit. Voir « Langue ».
- Nom affiché : « Mes parcours » (`app_name` dans `res/values/strings.xml`, garde-fou
  dans `ExampleRobolectricTest`). Anciennement « Sillage ».
- `applicationId` : `com.toche.mesparcours` — `namespace` Kotlin : `com.example`
- Licence : GPL-3.0 (`LICENSE`, texte officiel complet de la Free Software Foundation).
- Version courante : `2.7.1` (`versionCode` 79). Elle n'est écrite qu'une fois,
  dans `app/build.gradle.kts` ; l'écran « À propos » la lit via `BuildConfig.VERSION_NAME`.
  Le suffixe `-thierry` a été abandonné à partir de la `0.9.15`.
- **Journal des nouveautés** : la liste `RELEASES` de `SettingsTab.kt`.
  - Jusqu'à la `1.0` **exclue** : une seule entrée, celle de la version
    courante, dont on remplace le contenu à chaque version. Les versions de
    développement se succèdent trop vite pour qu'un historique serve.
  - À partir de la `1.0` : **ajouter** une entrée en tête au lieu de
    remplacer. L'affichage sait déjà présenter plusieurs versions, séparateurs et
    pastille « actuelle » compris. La liste va aujourd'hui de la 1.0 à la version
    courante.
  - La mention « actuelle » se déduit de `BuildConfig.VERSION_NAME` et ne s'affiche
    qu'à partir de deux entrées ; elle n'est jamais à déplacer à la main.
- Le projet est né d'un échafaudage Google AI Studio, entièrement retiré depuis
  (métadonnées, plugin `secrets`, `GEMINI_API_KEY`, BOM Firebase, README d'origine,
  ancien `applicationId`). Voir « Identité de l'application : gelée » plus bas.

## Git : tout sur `main`

**Tout est poussé directement sur `main`, rien d'autre**, décision de l'auteur : pas de
pull request, pas de branche de travail, pas d'autre branche que `main`. Une session
qui reçoit l'instruction de travailler sur une branche à elle (`claude/…`) pousse quand
même sur `main` : cette règle de l'auteur prévaut. Commits en français, vérifier
`git status` avant, ajouter les fichiers nommément (jamais `git add -A`).

## Pile technique

Kotlin 2.2.10 · Jetpack Compose + Material 3 (palette fixe, voir « Refonte de l'interface ») ·
Room 2.7 (KSP) · osmdroid · play-services-location · Jetpack WindowManager (posture des
pliants, voir « Tablettes et pliants ») · AGP 9.1.1 · Java 11 ·
minSdk 24 / targetSdk 36 / compileSdk 36.1

## Commandes

```bash
./gradlew assembleDebug
```

```bash
./gradlew testDebugUnitTest
```

Le SDK Android est indiqué par `local.properties` (non versionné). La variante
`release` exige les variables d'environnement `KEYSTORE_PATH`, `STORE_PASSWORD` et
`KEY_PASSWORD` ; la clé (`my-upload-key.jks`) n'est pas dans le dépôt.

Sur Windows, préférer `.\gradlew.bat` ; `--offline` accélère nettement les
itérations une fois les dépendances en cache.

**Compiler depuis Claude Code sur le web.** Le workflow `debug-apk.yml` a été
supprimé à la demande de l'auteur : l'APK de debug se compile désormais dans la
session elle-même. Le SDK s'y installe quand `dl.google.com` est joignable (ce qui
n'a pas toujours été le cas) : télécharger `commandlinetools-linux-*_latest.zip`,
rendre `cmdline-tools/latest/bin/*` exécutable (`chmod -R +x`), accepter les licences,
installer `platforms;android-36` et `build-tools;36.0.0`, écrire `sdk.dir=…` dans
`local.properties` (ignoré par git), puis `./gradlew assembleDebug --no-daemon`.
Maven Central répond parfois 429 : relancer avec une pause, Gradle garde en cache ce
qu'il a déjà obtenu. Sur un conteneur neuf (cache vide), les 429 ne cessent pas : passer
par le miroir de Google (`maven-central.storage-download.googleapis.com/maven2/`) avec un
script d'initialisation hors dépôt (`-I miroir.gradle`) qui remplace l'adresse de
`repo.maven.apache.org` dans les dépôts des réglages et des projets, et donne aux tâches
`Test` la propriété `robolectric.dependency.repo.url` (Robolectric télécharge lui-même
ses fichiers Android). Les empreintes vérifiées restent les mêmes. **Les dépendances sont vérifiées** (`gradle/verification-metadata.xml`) :
ajouter ou monter une dépendance impose de régénérer ce fichier, mode d'emploi en tête. Les publications restent faites par `release.yml`.

Plus aucun APK n'est versé au dépôt : les deux qui restaient sous
`app/build/outputs/apk/` (2.0.1, dernier passage de l'ancien workflow) ont été retirés
après l'audit de la 2.4, et `app/.gitignore` écarte tout `app/build`. Ils restent dans
l'historique git.

**Le build type `debug` porte son propre `applicationId`** (suffixe `.debug`, donc
`com.toche.mesparcours.debug`) **et son propre `versionName`** (suffixe `-debug`,
donc par exemple `0.9.16-debug`). Deux conséquences voulues :

- Un APK de debug s'installe **à côté** de la version release, jamais par-dessus :
  Android les traite comme deux applications distinctes. Plus besoin de désinstaller
  la release pour essayer un debug, ni l'inverse.
- L'écran « À propos » d'un APK de debug affiche sans ambiguïté qu'il n'est pas la
  version release, même une fois installé.

**Attention à la clé de debug de l'APK compilé dans une session web.** `debug.keystore`
n'étant pas versionné, un conteneur neuf n'en a pas et AGP en fabrique un **par conteneur**.
Deux APK de debug issus de deux conteneurs ne portent donc pas la même signature, et
aucun ne porte celle de la machine de l'auteur : les installer l'un par-dessus
l'autre échoue avec « package signatures do not match », et il faut désinstaller —
donc perdre les parcours enregistrés **du debug** (la release, application distincte,
n'est jamais concernée). Un tel APK sert à essayer une version, pas à mettre à jour
une installation existante. Verser un `debug.keystore` fixe au dépôt lèverait la
limite (une clé de debug n'est pas un secret), au prix de la règle actuelle qui le
garde dehors.

## Carte du code

```
MainActivity ──> MainScreen ──> 4 onglets : MapTab · HistoryTab · ToolsTab · SettingsTab
                     └────────> DetailView (recouvre les onglets quand un parcours est ouvert)

TrackViewModel (unique, créé par TrackViewModel.Factory)
     │
     ▼
TrackRepository (singleton) ◄──── TrackingService (service de premier plan GPS)
     │                       ◄──── BootReceiver (reprise après redémarrage/crash)
     ▼
AppDatabase / TrackDao  ──  entités Track + TrackPoint
```

- `data/` — modèles, `TrackDao`, `AppDatabase`, `TrackRepository`
- `service/TrackingService` — acquisition GPS, accumulateurs de statistiques, notification
- `ui/component/MapViewContainer` — pont osmdroid ↔ Compose
- `util/` — `DebugLog` (journal de débogage), `Importer`, `Exporter`, `MediaStoreExporter`, `AutoBackupManager`,
  `SolarTimes`, `TunnelDetector`, `Altitude`, `ElevationAccumulator`, `FormatUtils`,
  `KmlColor`, préférences de style

## Couleur d'un parcours

**La couleur appartient au parcours, pas à la catégorie** (depuis la `0.13.0`). Elle
est enregistrée dans `Track.displayColor` et se choisit en appuyant sur la pastille
colorée du parcours, dans l'historique. Les trois couleurs par catégorie qui vivaient
en préférences, l'appui long sur les onglets et l'interrupteur global « garder les
couleurs des fichiers » ont tous disparu avec ce changement.

`TrackStylePreferences.resolveTrackColor` est le seul endroit qui tranche, dans cet
ordre :

1. `displayColor` — le choix explicite de l'utilisateur pour ce parcours ;
2. `sourceColor` — la couleur que portait son fichier ;
3. la couleur par défaut de sa catégorie (`defaultColorFor`).

Le choix explicite passe **devant** la couleur du fichier, et c'est voulu : sans cela,
choisir une couleur franche sur un KML coloré ne changerait rien à l'écran, la pastille
se cochant sans effet visible. Symétriquement, « couleur d'origine » se dit en remettant
`displayColor` à null — d'où le choix d'une colonne nullable plutôt qu'un drapeau à part.

`displayColor` prime aussi sur `TrackPoint.segmentColor` au dessin : une couleur
demandée à la main vaut pour le parcours entier, tronçons compris.

**Mode sélection de l'historique**, demandé par le père de l'auteur (« un bouton pour
sélectionner toutes les traces et supprimer tout ce qui est sélectionné ») : bouton
« Sélectionner » au-dessus de la liste, ou appui long sur un parcours. Les cartes
portent alors une case, « Tout sélectionner » vise la catégorie affichée (changer
d'onglet vide la sélection), et une barre remplace le bouton d'import (en haut, sur le
titre, dans une fenêtre basse : voir « Fenêtre basse ») : afficher ou
masquer sur la carte (`TrackDao.setShownOnMap`, par paquets de 500 identifiants),
fusionner (même règle que l'outil : le plus ancien accueille), exporter, supprimer
(confirmé ; le parcours en cours d'enregistrement est refusé, comme à l'unité). Retour
quitte le mode. Cinq actions : chacune prend un cinquième de la barre (tient sur
l'écran extérieur du Fold, 344 dp).

**Exporter la sélection** (2.7), demandé par l'auteur. Un parcours : GPX ou
KML, même chemin que la fiche (`saveGPXToUri` / `saveKMLToUri`). Plusieurs : la feuille
ajoute « Un fichier ZIP » (`CreateDocument("application/zip")`, nom
`Mes_parcours_aaaa-mm-jj.zip`) ou « Fichiers séparés » (dossier choisi par
`OpenDocumentTree`, un fichier créé par parcours via `DocumentsContract.createDocument`,
type `application/octet-stream` pour que le fournisseur garde le nom ; pas de
`androidx.documentfile`, donc pas de dépendance à vérifier). `TrackViewModel.exportTracks`
passe chaque parcours par `writeTrack`, comme la fiche : tous les points relus en base
(invariant 3), un parcours à la fois. Noms par `exportFileNames` : nom nettoyé comme à
l'export d'une fiche, numéroté « (2) », « (3) »… s'il revient (sans casse). Un échec
efface l'archive inachevée, ou dans un dossier le seul fichier en cours. Pendant l'export,
la barre de sélection en montre l'avancement (« Export 2 / 3… 33 % », vague de
`WaveProgress`, `TrackViewModel.selectionExport`) ; la sélection reste en place.
Un export à la fois : celui d'une fiche et celui de la sélection se refusent l'un l'autre
(`selection_export_busy`), **avant** d'ouvrir le sélecteur, qui crée aussitôt le fichier.
Le choix en attente du sélecteur est gardé par identifiants (`rememberSaveable`) : il
survit à la recréation de l'activité ; si les parcours ne se retrouvent plus, le fichier
vide créé est effacé (`selection_export_lost`). « Réessayer » n'agit que tant que l'écran
qui l'a proposé, historique ou fiche, est affiché (ses lanceurs seraient désinscrits, d'où
un plantage). Un export raté n'est jamais laissé tronqué sous un nom normal, celui d'un seul
parcours compris (`deleteUnfinished`) ; mais tant que l'écriture n'a pas commencé, un fichier
qui n'est pas vide est gardé : ce peut être un ancien export. `ExportSelectionTest` (13,
échecs compris) verrouille, avec un fournisseur de documents factice ; captures
`historique_export_selection`, `historique_export_en_cours`.

**Un parcours importé arrive affiché sur la carte** (l'œil ouvert), à la demande de
l'auteur, et **seulement les imports** : un enregistrement arrive masqué, une fusion et
les outils suivent leurs règles (voir « Découper un parcours »). L'œil est ouvert par la
mise à jour finale d'`importTrackFromUri`, jamais sur la ligne réservée : la carte
relirait le tracé à chaque lot écrit pendant l'import. `InterfaceRegressionTest`
verrouille.

**La corbeille**, demandée par le père de l'auteur après une suppression regrettée :
supprimer un parcours (à l'unité, en mode sélection, ou l'original qu'un outil remplace)
le **met à la corbeille** (`Track.deletedAt`, migration 10→11) au lieu de l'effacer. Il
quitte l'historique et la carte, mais garde ses points ; un bouton « Corbeille (n) »,
au-dessus de la liste (même quand l'onglet n'a plus aucun parcours) et seulement quand elle n'est pas vide, ouvre une feuille où
chaque parcours se restaure. D'abord sans bouton pour la vider, à sa demande ;
l'auteur a ensuite ajouté « Vider la corbeille » (`TrackRepository.emptyTrash`), au bas
de la feuille, derrière un avertissement dont le bouton reste grisé trois secondes
(« Vider (3) », « (2) »… : le temps de lire que rien ne sera récupérable). Sinon, c'est
le temps qui la vide. `TrackRepository.purgeTrash`, appelé au démarrage depuis
`TrackApplication`, efface pour de bon (points compris) ce qui y a passé plus de
30 jours (`Track.TRASH_RETENTION_MS`).

**La corbeille a une borne de place** (`TrackRepository.enforceTrashLimit`,
`trashPointLimit` : 5 millions de points, environ 500 Mo). Le père de l'auteur, à force
de découper un gros KML Google Earth, a eu 217 parcours en corbeille et **54 Go** de
stockage, téléphone plein : chaque outil copie tout le parcours et met l'original, points
compris, à la corbeille (une coupe = ~250 Mo de plus sur ce fichier). Au-delà de la borne,
les plus anciennement supprimés partent pour de bon ; le plus récent est toujours gardé.
Appelée après chaque mise à la corbeille (`TrackViewModel.trimTrash`) et au démarrage.
Choix de l'auteur, parmi : ne garder que la dernière version, ne plus passer les outils
par la corbeille, ne rien changer.

**Effacer ne suffisait pas à libérer la place**, deux défauts que corrige
`eraseForGood` (vidage, expiration, borne) : un seul `DELETE` géant en transaction
écrivait autant dans le journal WAL qu'il effaçait, et échouait téléphone plein — l'échec
n'était même pas rattrapé ; et SQLite garde les pages libérées dans son fichier, qui ne
rétrécit jamais sans `VACUUM`. Désormais : effacement par paquets de 20 000 points
(`deletePointChunk`), puis `compactDatabase` (`VACUUM` + `wal_checkpoint(TRUNCATE)`)
dès que plus de 16 Mo sont libres, jamais pendant un enregistrement, et aussi au
démarrage. `TrashTest` vérifie sur une vraie base sur disque que le fichier rétrécit.

**La trace « impossible à supprimer »** (2.3.15), trouvée dans le journal de débogage du
père de l'auteur : effacer son fichier de 2,9 millions de points prend environ 13 s, et la
trace restait affichée dans la corbeille tout ce temps, sans signe d'activité. Il la
croyait indélébile et quittait l'application quelques secondes après « Vider » — Android
pouvait alors l'arrêter en plein effacement. Désormais, à la demande de l'auteur, le
vidage **affiche son avancement en pour cent** (`TrackRepository.trashEraseProgress`,
compté en points effacés, barre et texte dans la feuille, « Vidage… n % » à la place de
« Corbeille (n) ») et les traces ne disparaissent **qu'une fois vraiment effacées**,
marquées « Effacement en cours… », sans « Restaurer ». `eraseForGood` commence par
`markForErase` (`deletedAt = 0`) : un effacement interrompu est repris par la purge du
démarrage, 0 précédant toute date d'expiration. `TrashTest` et la capture
`historique_corbeille_vidage` verrouillent.

Restent des effacements immédiats, voulus : les
parcours absorbés par une fusion (leurs points sont recopiés dans le plus ancien), la
ligne d'un import ou d'un nettoyage qui échoue. **Toute nouvelle requête qui liste des
parcours doit exclure `deletedAt IS NOT NULL`**, comme `getAllTracks` et
`getSelectedImportedTracksFlow`. `TrashTest` verrouille.

**L'épaisseur du trait appartient elle aussi au parcours** (`Track.displayWidthDp`,
migration 8→9), à la demande de l'auteur : elle se règle dans la même feuille que la
couleur (« Apparence du tracé », pastille du parcours dans l'historique), et le réglage
général a quitté les Paramètres. À null, le parcours garde l'épaisseur générale d'avant
(`pref_track_thickness_dp`, que plus aucun écran n'écrit) : rien ne change à l'écran à
la mise à jour, sans reprise à écrire. Cette valeur générale sert aussi à la trace en
cours d'enregistrement. `TrackStylePreferences.resolveThicknessDp` tranche ; chaque
tracé superposé est dessiné à sa propre épaisseur, **les plus épais d'abord**, donc
en dessous : des parcours refaits sur le même chemin se superposent, et un trait
épais dessiné en dernier recouvrait les fins. Le découpage la transmet
aux morceaux, comme la couleur.

**La reprise des couleurs existantes est obligatoire.** La migration 7→8 ne peut pas
remplir `displayColor` elle-même : la valeur à écrire vivait dans les préférences, que
le SQL d'une migration ne sait pas lire. `TrackRepository.backfillDisplayColors`, appelé
au démarrage depuis `TrackApplication` et gardé par une préférence, écrit donc à chaque
parcours existant la couleur qu'il affichait avant la mise à jour. Sans elle, tout
l'historique d'un utilisateur ayant réglé ses couleurs changerait d'apparence sans qu'il
ait rien demandé. Elle tient en un seul `UPDATE … WHERE displayColor IS NULL`, donc
rejouable et sans charger un parcours en mémoire.

## Couleurs lues dans les fichiers importés

Un KML porte la couleur de chaque tracé, que l'application conserve (voir l'ordre de
résolution ci-dessus).

Trois pièges, chacun visible à l'écran s'il n'était pas traité :

- **KML note ses couleurs en AABBGGRR**, Android attend ARGB. Recopier la valeur
  échange le rouge et le bleu. `KmlColor.parse` convertit, `KmlColorTest` verrouille.
- **La couleur appartient au point, pas au parcours** (`TrackPoint.segmentColor`). Un
  export Google Earth réunit couramment des dizaines de voyages dans un seul fichier :
  une couleur par parcours les peindrait tous pareil.
- **Le style se résout, il ne se devine pas.** Un `<Placemark>` renvoie à un `<Style>`
  par identifiant, éventuellement via un `<StyleMap>` qui distingue l'apparence au
  repos de celle au survol. Prendre le premier `<LineStyle>` venu ramène parfois la
  couleur de survol, que l'utilisateur ne voit jamais. `KmlStyleTable` fait la
  résolution, avec une profondeur bornée contre les renvois circulaires.

Le répertoire des styles est relevé par une **première lecture du fichier**, avant les
points : un style déclaré après le trajet qui l'utilise arriverait sinon trop tard,
les points étant déjà écrits en base. Cette passe ignore les `<coordinates>`, son
empreinte reste donc de quelques dizaines d'entrées quelle que soit la taille du
fichier.

Un tracé sans couleur — tous les GPX, et les KML sans style de ligne — retombe sur
la couleur de la palette. Sans ce repli il serait dessiné en noir, donc invisible sur
le fond de carte sombre. Une couleur totalement transparente est refusée pour la même
raison.

Corollaire à l'affichage : `buildSegmentsFromPoints` coupe aussi sur **changement de
couleur**, une polyligne osmdroid n'en portant qu'une.

**L'export KML écrit ces couleurs** (`Exporter.KmlWriter`), résolues comme au dessin :
`displayColor` du parcours, sinon `segmentColor` du point, sinon couleur du fichier ou
de la catégorie ; épaisseur dans le même ordre : `displayWidthDp` du parcours, sinon
celle du tracé d'origine (`TrackPlacemark.width`), sinon l'épaisseur générale
(`getThicknessDp`, celle de l'écran — c'était 5 d'office, le père de l'auteur voulait 2). Il écrivait tout en rouge
d'office : le père de l'auteur, qui avait colorié chaque pays d'un voyage, a retrouvé
un fichier d'une seule couleur après un découpage. Coordonnées sur une ligne, séparées d'une espace, nombres au
plus court (`coordinate` : « 0 » plutôt que « 0.0 », jamais de « 1.0E-4 ») : un point
par ligne indenté faisait ressortir à 108 Mo un fichier Google Earth de 71 Mo. Un `<Style>` vaut pour tout un
Placemark : chaque changement de couleur en ouvre un nouveau, style écrit dedans
(écriture en flux), et un parcours d'une seule couleur reste une seule entrée.
`KmlColor.format` écrit l'AABBGGRR.

**Un KML importé ressort rangé comme il est entré.** Le père de l'auteur, juste après :
« il faut qu'il garde l'épaisseur des traits, le nom de chaque tracé et les sous-dossiers,
je veux tout pareil qu'avant » — son fichier « Mes traces » (dossiers France, Étranger,
À refaire… ; tracés Belgique, Luxembourg…) ressortait en une liste plate de « Mes
traces ». À l'import, chaque `<Placemark>` devient une ligne `TrackPlacemark` (table
`placemarks`, migration 11→12 : nom, chemin des `<Folder>` joint par `\u001F`,
couleur, épaisseur `<width>` en ligne ou résolue par `KmlStyleTable.resolveWidth`) et
ses points portent son identifiant (`TrackPoint.placemarkId`, nullable). Les recopies
SQL (`copyPointRangeInto`) emportent la colonne ; nettoyage et
prolongement aussi. L'export (`KmlWriter`, carte `placemarks` lue par
`TrackDao.getPlacemarksForTrack`) rouvre un Placemark à chaque changement de tracé,
ouvre et referme les `<Folder>` au fil de l'eau, et n'écrit plus la mention « Parcours
enregistré avec Mes parcours » pour un parcours importé. Les lignes orphelines sont
retirées après une purge de la corbeille (`deleteOrphanPlacemarks`). **Limite :** un
fichier importé avant la 2.3.2 n'a pas cette structure ; il faut le réimporter.
`KmlRoundTripTest` vérifie l'aller-retour complet (dossiers imbriqués, styles partagés
et `<StyleMap>`, couleurs, épaisseurs, ruptures, multi-géométries).

**Deux tracés à la racine et un dossier coupé en deux** (après la 2.6.2). Le père de
l'auteur : un second dossier « France » dans son fichier réexporté, deux traces bleue et
verte qu'il ne s'expliquait pas, et les traces des Ardennes d'avant la lettre H
« disparues » (elles étaient dans l'autre dossier « France »). Rien n'était perdu : les
tracés « Haybes » et « Houldizy » sortaient à la racine sous le nom du fichier, ce qui
refermait France / Ardennes avant eux et le rouvrait après. La base n'avait plus que 703
lignes `placemarks` pour 705 tracés importés. Cause, lue dans le journal au millième de
seconde : il supprime l'ancienne version de « Mes traces » puis importe la nouvelle trois
secondes plus tard ; l'effacement de l'ancienne (`eraseForGood`, 27 s pour 2,9 millions
de points) s'est fini **pendant l'import**, et son ménage (`deleteOrphanPlacemarks`) a
emporté les deux tracés déjà enregistrés par l'import mais dont les points attendaient
encore dans le lot de mille en cours. Désormais un verrou (`placemarkWrites`) est tenu
par tout l'import ; le ménage le prend s'il est libre, sinon il est remis au prochain
effacement. `TrashTest` reproduit la scène (échoue sur l'ancien code). **Un parcours déjà
abîmé le reste** (les noms et dossiers perdus ne sont plus en base) : réimporter un
fichier sain.

**Plus jamais deux fois le même dossier à l'export.** L'auteur, ensuite : « il faut
arrêter de créer un nouveau dossier France à chaque fois ». L'export écrivait les points
dans l'ordre de la base : un tracé rangé ailleurs (point sans tracé d'origine, branche,
morceau d'un autre fichier fusionné) refermait les dossiers et les rouvrait après lui.
`KmlWriter.plan` (seconde moitié de la première passe, `survey`) range désormais l'export
en arbre : chaque dossier sort **une seule fois**, à la place de son premier tracé, et
tout ce qui le rejoint plus loin est écrit dedans ; un tracé coupé en plusieurs morceaux
(plusieurs plages d'identifiants, `Run`) reste un seul Placemark, en multi-géométrie.
`writeKml` relit alors les points par plages (`forEachPoint(…, range)`) ; un fichier déjà
rangé ressort dans l'ordre naturel, d'une seule lecture (`plan` renvoie null). Des points
sans tracé d'origine (un enregistrement) ne sont jamais regroupés : chaque changement de
couleur y reste une entrée, à sa place. Le fichier
« Après » du père, qui avait deux « France » et deux « France / Ardennes », ressort avec
un seul de chaque, sans rien perdre. `KmlExportTest` verrouille.

**Multi-géométrie ou ligne simple, comme à l'origine** (après la 2.3.18). Le père de
l'auteur, après un découpage réexporté vers son PC : chaque tracé ressortait en
« multi-géométrie » dans Google Earth, qui ne le laisse plus modifier comme un tracé
ordinaire — il veut « tout pareil où que je sois, après modification ». L'export
enveloppait tout Placemark dans un `<MultiGeometry>`, faute de savoir en flux combien de
lignes suivraient. Désormais l'import retient si le tracé en était une
(`TrackPlacemark.multiGeometry`, migration 12→13, null pour un fichier importé avant), et
`Exporter.writeKml` relit les points deux fois : une première passe
(`KmlWriter.survey`) compte les lignes de chaque Placemark, la seconde écrit
`<MultiGeometry>` seulement s'il y en a plusieurs ou si l'original en était une. Un tracé
simple coupé au milieu devient forcément une multi-géométrie (deux lignes, un nom). Un
parcours enregistré d'un seul tronçon sort lui aussi en ligne simple. **Tout export KML
passe par `writeKml`** : un `KmlWriter` sans première passe retombe sur l'ancienne
enveloppe systématique.

**Seules les coordonnées d'un `<Placemark>` sont importées** (après la 2.3.18). Le père
de l'auteur, après une coupe réexportée : trois tracés « Mes traces » bleus, inconnus,
rangés à la racine, et son dossier « France » coupé en deux. Le journal a montré que la
coupe gardait bien le tracé d'origine de ses bornes : la cause était à l'import. Une
image superposée de Google Earth (`<GroundOverlay>`) porte ses quatre coins dans un
`<coordinates>` (`<gx:LatLonQuad>`) hors de tout Placemark ; importés comme un tracé sans
`placemarkId`, ils ressortaient sous le nom du fichier, couleur par défaut, et l'export
devait refermer puis rouvrir le dossier qui les entourait. Les deux lectures (styles et
points) les ignorent désormais. Un fichier déjà importé garde ces points : le réimporter.
Les images superposées ne ressortent donc pas de l'application ; l'application ne sait
pas les afficher.

**Un saut de plus de 100 km ouvre un tronçon** (2.6.5, `PointSink.isJump`). Un fichier dont
le GPS se coupe puis repart à des centaines de kilomètres reliait les deux points d'un
trait et gonflait la distance. À l'import, deux points voisins à plus de 100 km ne sont
plus reliés : le second ouvre un tronçon (rupture, sans trait ni distance à travers le
trou) et garde sa place, rien n'est perdu. Exception pour un fichier à heures fiables
(GPX) : un écart d'au moins une minute à 300 m/s au plus (un vol échantillonné rarement)
reste continu. Le KML n'a pas d'heures — l'import en fabrique une par seconde —, donc seule
la distance compte. Les fichiers déjà importés ne changent pas : il faut les réimporter.
`KmlRoundTripTest` verrouille.

`TrackRepository` est la **source de vérité** de l'état en direct (`isTracking`,
`livePoints`, `liveStats`, `gpsStatus`…). Le service écrit, l'interface lit.

## Outils

`ui/screen/ToolsTab.kt` centralise les opérations qui portent sur un ou plusieurs
parcours déjà enregistrés. Chaque outil suit le même gabarit : une carte de sélection
de parcours (`SelectedTrackCard` et sa feuille `TrackPickerSheet` pour un seul,
`MergeTrackRow` pour plusieurs), un ou deux réglages, un bouton de confirmation.

- **Fusionner des traces** — voir l'invariant 5 : la fusion se fait dans SQLite,
  aucun point ne transite par la mémoire. Un bouton « Tout sélectionner » coche
  toute la liste.
- **Découper un parcours** — l'inverse de la fusion, décrit ci-dessous ; ou en
  retirer une portion choisie sur la carte.
- **Nettoyer un parcours** — retirer les points immobiles, décrit ci-dessous.
- **Prolonger un parcours** — dessiner sur la carte la partie manquante, décrit
  ci-dessous.

**« Supprimer les points immobiles » avait été retiré** avant la 1.0, à la demande de
l'auteur ; il est revenu après la 2.1.0 sous le nom « Nettoyer », à sa demande
aussi : son père oublie parfois d'arrêter l'enregistrement et se retrouve avec des
milliers de points au même endroit. **La conversion CSV**, retirée en 1.1, n'est pas
revenue (voir « Poids mort »).

### Découper un parcours

`TrackRepository.splitTrack` sépare un parcours en plusieurs, selon `SplitMode` :

- `SEGMENT_BREAKS` — à chaque `TrackPoint.isDiscontinuous`. C'est le mode qui traite
  le cas courant du fichier importé réunissant des dizaines de voyages, chacun dans
  son propre `<coordinates>`.
- `TIME_GAP` — dès qu'un intervalle dépasse un seuil choisi. **Sans effet sur un GPX
  sans `<time>` ni sur un KML** : l'import leur donne un horodatage synthétique
  régulier, il n'y a donc aucun trou à trouver. Le découpage le signale au lieu
  d'échouer, et l'écran prévient d'avance (`split_gap_note`). C'est le seul des deux que
  l'interface propose encore, voir « Retirer une portion choisie sur la carte ».

Quatre points structurent l'implémentation, et chacun a sa raison :

1. **Une seule lecture, hors transaction.** Le parcours est relu page par page pour
   repérer les coupures ; seule la page courante est en mémoire, donc un parcours de
   plusieurs millions de points passe. Cette lecture est longue : la tenir dans une
   transaction bloquerait la base en écriture pendant toute sa durée. Les bornes
   relevées sont des **identifiants de points**, ce qui rend la suite indépendante de
   ce qui a été lu.
2. **Les statistiques sont cumulées pendant cette même passe**, par
   `TrackStatsAccumulator`. Sans cela il faudrait relire chaque morceau après
   l'avoir créé — soit deux fois le parcours — ou reprendre les statistiques du
   parent, ce qui donnerait à chaque morceau la distance du trajet entier.
3. **L'écriture tient dans une transaction unique** : création des parcours, puis
   `copyPointRangeInto` qui laisse SQLite recopier chaque tranche (invariant 5, même
   `ORDER BY id` indispensable). Une interruption ne laisse jamais un découpage à
   moitié fait.
4. **`clearFirstPointDiscontinuity` sur chaque morceau.** Le premier point d'une
   tranche est précisément celui qui ouvrait un nouveau tronçon ; dans son parcours
   neuf, il ne fait qu'ouvrir le tracé. Garder la marque ferait dessiner un tronçon
   vide avant lui.

Le parcours d'origine n'est **jamais modifié**, et n'est supprimé que si l'utilisateur
coche la case — les morceaux contiennent alors exactement les mêmes points. Chacun
hérite de la provenance (`isImported`, `isMerged`) et de l'apparence (`sourceColor`,
`displayColor`) du parent, et de `isSelectedForMap` **seulement si l'original
disparaît** (`source.isSelectedForMap && deleteSource`), règle commune à tous les outils
qui remplacent un parcours : à la demande du père de l'auteur, le tracé affiché le
reste après une modification ; l'original gardé reste seul affiché, sans doublon.

Découper en un seul morceau ne ferait qu'un doublon : c'est refusé, avec un message
qui dit lequel des deux modes n'a rien trouvé.

### Nettoyer un parcours

`TrackRepository.removeStationaryPoints` crée une copie où **le gribouillis du GPS
resté sur place devient un point, et où tout le reste garde sa forme exacte**. La
détection vit dans `util/StopCollapser`, dont l'en-tête raconte le détail.

**Deux versions ont échoué avant celle-ci, sur les captures du père de l'auteur :**

- **2.2** — écarter les points à moins de 1 à 10 m du dernier point gardé. Sous un
  toit, le GPS saute plus loin que ça : le gribouillis restait, en zigzags.
- **2.2.1** — réduire à un point tout cercle de 30 m tenu cinq minutes. Une marche
  lente, un aller-retour dans une impasse, tenaient dans le cercle et étaient avalés :
  le tracé perdait sa forme. Et le point unique gardait l'heure d'arrivée, si bien que
  le point suivant venait des minutes plus tard : `buildSegmentsFromPoints` coupe le
  trait au-delà de quinze secondes entre voisins, d'où **un trou** dans le tracé.

**Le critère actuel est local et prudent.** Chaque point est jugé sur ±30 s autour de
lui : immobile si la fenêtre tient dans 6 m, ou si elle tient dans 30 m avec un
chemin parcouru d'au moins quatre fois son diamètre (beaucoup de chemin pour peu
d'étendue : la signature du bruit ; une marche, même avec un demi-tour, avance).
Rayon au 80ᵉ centile autour de la médiane, contre les sauts aberrants. Quand le
parcours porte des vitesses GPS (Doppler, fiables à l'arrêt), une vitesse au-dessus
de 0,4 m/s interdit de juger immobile : c'est ce qui protège la marche lente. Une
fenêtre immobile absorbe ses voisins proches, à 10 m au plus.

**Un arrêt devient deux points confondus**, l'arrivée et le départ : la coupure de
l'affichage tombe entre eux, invisible. Un arrêt qui termine le parcours ne garde que
l'arrivée, pour que la durée s'y arrête. Durée minimale réglable (30 s à 10 min,
1 min par défaut) ; réduire même un court arrêt ne change pas la forme.

Les ruptures de tronçon ne sont jamais traversées. Le résultat hérite de la
provenance et de l'apparence du parent, et de `isSelectedForMap` seulement si l'original
disparaît (posé à la fin, une fois la copie complète) ; l'original
n'est supprimé que si la case est cochée. Statistiques cumulées pendant la lecture
par `TrackStatsAccumulator`, sur les seuls points gardés.

**Pas de `copyPointRangeInto` ici** : les points gardés ne forment pas une tranche.
Ils passent par la mémoire une page à la fois et sont écrits au fur et à mesure, une
écriture courte par page, comme l'import — une transaction autour de toute la copie
verrouillerait la base pendant un enregistrement. L'atomicité est rétablie comme à
l'import : la ligne neuve porte `Track.IMPORT_PLACEHOLDER_START_TIME` jusqu'à la fin
(cachée de l'historique), un échec la supprime (`NonCancellable`), et
`cleanupInterruptedImports` rattrape celle d'un processus tué.

Deux refus : aucun arrêt, et moins de deux points restants. `CleanTrackTest`
verrouille le tout, dont le cas rapporté (marche lente avec demi-tour, puis
enregistrement oublié) et l'absence de trou visible.

### Retirer une portion choisie sur la carte

Mode de « Découper » demandé par le père de l'auteur : « Sur la carte ». C'est le mode
ouvert d'office (« Supprimer l'original » coché avec lui), le premier des deux ; **« Par
tronçon » a été retiré de l'interface** à la demande de l'auteur (`SplitMode.SEGMENT_BREAKS`
reste dans le dépôt, testé, mais plus aucun écran ne le propose), « Par pause » demeure.
Le tracé y garde ses couleurs, résolues comme sur la carte principale (`colorOf` de
`PortionPickerMap` : `displayColor`, sinon `segmentColor`, sinon la couleur du
parcours) ; la portion rouge porte un liseré blanc pour rester visible sur un tracé
déjà rouge.
Le parcours s'affiche sur une carte dédiée (`ui/component/PortionPickerMap`, et non
`MapViewContainer`, qui reconstruit ses calques d'elle-même), zoomable jusqu'au niveau
21, comme la carte principale (`MAX_MAP_ZOOM`, une seule constante pour toutes les cartes). On touche le début, puis la fin : deux boutons « Début hh:mm » / « Fin hh:mm » disent
quelle borne le prochain appui pose (il passe tout seul de l'une à l'autre) et permettent
d'en reprendre une ; « Annuler le point » rend la borne qu'un appui vient de remplacer
(pile des appuis), sans quitter la carte — le père de l'auteur devait ressortir de l'outil
et perdait son zoom. **Toutes les cartes sont synchronisées**, à la demande de l'auteur
(« si je suis à Paris sur la carte principale, l'outil s'ouvre sur Paris, au même
zoom ») : les cartes des outils s'ouvrent sur `TrackViewModel.mapCamera` (les
préférences `pref_last_lat` / `pref_last_lng` / `pref_last_zoom` de la carte
principale) et y écrivent leur position après chaque geste (`initialCamera`,
`onCameraChange` de `PortionPickerMap`) ; la carte principale, recréée au retour sur
son onglet, repart de là. Changer de parcours dans l'outil ne recadre pas. Corollaire :
`persistMapStateThrottled` rattrape désormais la dernière position d'un geste
(`persistLast`), sans quoi l'outil s'ouvrait là où était la carte au milieu du geste. Un repère rond marque chaque borne, la portion est en rouge. **Plus
de double curseur** : le père de l'auteur le trouvait impossible à manier au doigt sur
300 m de tracé, et il se cachait derrière le bouton d'action. La carte vit dans un écran
qui défile : elle se réserve chaque geste commencé sur elle
(`requestDisallowInterceptTouchEvent`).

**Recherche d'un lieu** (`ui/component/MapSearchBar`), en haut des cartes des outils :
on tape une ville, la carte s'y rend (zoom 13) et republie sa zone. `Geocoder` d'Android :
seul le texte tapé part vers le service du téléphone, jamais la position. Pas de champ affiché sur la carte
principale, ni sur celle de la fiche détail, qui ne se manipule pas. La carte principale
a la même recherche **derrière un bouton déployable** (demandé par l'auteur) : une petite
flèche (40 dp) au-dessus de Recentrer déploie une liste (pour l'instant la seule loupe,
48 dp, qui grossit en apparaissant : `PoppingRoundButton`, jamais `AnimatedVisibility`,
qui tranchait son ombre) qui ouvre `PlaceSearchDialog` ; le lieu trouvé coupe le suivi et la carte s'y rend
(`GoToRequest`, effet de `MapViewContainer` qui republie la zone visible). `searchPlace`
(`MapSearchBar.kt`) porte le `Geocoder` pour les deux.

**Le détail suit le zoom.** Un aperçu fixe (3 000 points au plus) coupait les virages en
lignes droites dès qu'on zoomait. `TrackRepository.getPickerPoints` relit donc les points
de la zone visible (signalée par la carte 250 ms après chaque geste) : tous les points
tant qu'il y en a moins de 4 000, sinon à pas régulier, dans une zone qui **déborde
l'écran d'une moitié de chaque côté**, avec le **voisin hors zone de chaque passage**
(`getPointBefore`) et, si elle ne contient aucun point, élargie jusqu'à en trouver :
zoomé au milieu d'un long segment de Google Earth, le trait disparaissait ; l'aperçu entier
(`getPreviewPoints`) ne sert qu'à cadrer la carte à l'ouverture, et de repli quand la zone
contient plus de 40 000 points. **Aucun trait ne relie deux points que rien ne relie** :
le point qui suit une sortie de zone (identifiants non contigus), un trou de plus de
15 s ou une rupture ouvre un tronçon, et la carte dessine un tracé par tronçon.
**Les bornes tombent là où l'on a touché** (`util/PortionBound`), et non plus sur le
point le plus proche : sur un tracé dessiné dans Google Earth, deux points sont souvent
à des centaines de mètres, et le père de l'auteur trouvait que « ça ne coupe pas
exactement là où j'ai mis les points ». La carte repère le segment affiché le plus
proche (`tapRange`, élargi d'un voisin de chaque côté, l'affichage pouvant être à pas
régulier) ; `TrackRepository.findPortionBound` relit les **vrais** points de cet
intervalle et y projette l'appui — et cherche aussi les vrais points autour de l'appui
(avec leurs voisins), la plus proche des deux l'emportant : sur un affichage pas encore
rechargé après un zoom, la borne « atterrissait ailleurs ». Un appui à plus de 40 dp du
tracé ne pose rien et ne fait pas passer à l'autre borne. Une borne est soit un point existant (`isVertex`, à
moins d'un mètre), soit un point fabriqué entre deux identifiants, à une fraction
donnée. Jamais d'indices : elles survivent au rechargement du détail. `measurePortion`
additionne la distance de borne à borne, page par page.

`TrackRepository.cutPortion` retire ce qui est entre les deux bornes et **crée un seul
parcours** : ce qui précède la portion, jusqu'à la borne de début comprise, puis ce qui
la suit, depuis la borne de fin (un point fabriqué y est inséré au besoin, apparence du
point qui suit pour la borne de fin). Une borne posée sur le tout premier ou le tout
dernier point ne laisse rien de ce côté. Le père de
l'auteur avait obtenu trois fichiers (l'original, l'avant, l'après) et veut « une seule
trace ». Le premier point de la suite est marqué rupture de tronçon : aucun trait n'est
dessiné à travers le trou, et la distance à vol d'oiseau n'est pas comptée (ce
point est marqué `isDiscontinuous` avant d'être compté par `TrackStatsAccumulator` et
écrit en base). Une portion au début ou à la fin ne laisse aucune
rupture. Même lecture unique, mêmes statistiques au passage, même transaction finale que
le découpage. **Dans ce mode, l'original est supprimé d'office** (le commutateur « Supprimer
l'original » est coché à l'entrée du mode, et reste là pour le garder) : sinon l'historique
garde deux parcours là où l'on en voulait un. Refusé s'il reste moins de deux points.
`CutPortionTest` verrouille.

**Deux appuis sur deux traces différentes** (après la 2.6.2). L'auteur : « les deux
suppriment ce qu'il y a entre les deux points, mais ça reste deux traces différentes… un
peu de logique ». Couper « tout ce qui est entre les deux bornes » suivait l'ordre du
fichier, et emportait au passage toutes les traces rangées entre elles. `TrackRepository.planCut`
trace désormais la coupe en **morceaux** (`CutPiece` : bornes basse et haute, chacune
facultative, dans les limites d'une ligne) : même tracé d'origine, un seul morceau comme
avant ; deux tracés, on cherche la jonction — la paire de bouts (un de chaque ligne
touchée) la plus proche — et l'on retire de chaque appui jusqu'à ce bout. Les traces
rangées entre elles ne sont pas touchées, et chaque trace reste à part. `cutPortion`
(liste de morceaux) écrit tout en une lecture et une transaction ; une borne posée sur le
premier ou le dernier point d'une ligne ne laisse pas de point seul. La carte de l'outil
dessine chaque morceau en rouge, `measurePortion` additionne leurs longueurs.

### Supprimer un morceau d'un appui prolongé sur la carte

Demandé par le père de l'auteur : « une fonction supprimer un morceau de trace
directement sur la carte en faisant un appui prolongé » — la carte principale, onglet
Carte. `MapViewContainer` reconnaît l'appui long (`trackLongPressDetector`, un
`GestureDetector` branché sur le même écouteur de toucher, qui ne consomme rien ; un
second doigt annule) sur un tracé superposé dessiné, à 28 dp près, en projetant l'appui
sur le segment le plus proche (`PortionBound.nearest`) et en comparant en mètres —
indépendant de l'orientation de la carte. « Un morceau » est un **tronçon** : d'une
rupture (`isDiscontinuous`) à la suivante, donc un tracé KML d'origine (un pays) ou ce
qui sépare deux pauses. `TrackRepository.findSegment` le retrouve et le nomme (nom du
`TrackPlacemark`, sinon sa longueur) pour le dialogue de confirmation ;
`removeSegment` passe par `cutPortion` avec pour bornes les points qui l'encadrent :
parcours neuf du même nom, **gardé affiché sur la carte** si l'original l'était,
original à la corbeille. Le seul tronçon d'un parcours est refusé
(`err_segment_only`). `CutPortionTest` verrouille.

### Prolonger un parcours

Demandé par le père de l'auteur : « si j'ai arrêté ma trace trop tôt, créer des points
manuellement sur la carte pour compléter la partie qui manque, comme dans Earth ».
`ExtendTrackTool` reprend la carte de « Sur la carte » (`PortionPickerMap`, avec
`onTapGeo` : l'appui renvoie l'endroit touché, et `sketch`, le tracé dessiné en
pointillés). **Plus de choix « Au début » / « À la fin »**, retirés à la demande de l'auteur : un
premier appui choisit le point de départ n'importe où sur le tracé, bout ou milieu
(`findPortionBound`, repère rond). « Afficher d'autres traces » (le même choix, et le même bouton, au même endroit — sous la carte du parcours — dans « Découper > Sur la carte ») ouvre une liste à cocher :
ces parcours sont dessinés en fond, fins et en transparence (`backgroundTracks`), pour se
repérer ; les appuis les ignorent et seul le parcours choisi est prolongé. Le choix est
gardé tant que l'application vit (`TrackViewModel.extendBackgroundIds`).
Puis chaque appui ajoute un point relié au précédent ; « Annuler
le point » et « Tout effacer » (qui, sans rien de dessiné, libère le point choisi).
Depuis un point qui n'est pas un bout, `extendFromPoint` ajoute une **branche** : un
tronçon neuf qui part d'une copie du point choisi (rupture comprise). **Elle reste dans
sa trace** (après la 2.6.2) : placée juste après le dernier point du même tracé
d'origine (`getLastPointOfPlacemark`), heures resserrées avant le tracé suivant
(`fitBetween`) ; sur un parcours enregistré, en fin de parcours comme avant. Elle partait
au bout du fichier, où l'export la rangeait comme un second tracé du même nom. Un tracé
qui a une branche ressort en multi-géométrie (deux lignes, un nom) : **accepté par
l'auteur** (« c'est d'accord pour la multigéométrie »).

**Un bout, c'est le bout d'un tronçon, pas seulement du parcours** (après la 2.5). Le
père de l'auteur : « l'outil prolonger ne prolonge pas mais crée une nouvelle portion
quand j'ouvre Earth ». Deux causes, reproduites sur un export KML avant correction :
prolonger le bout de « Belgique » au milieu de son fichier « Mes traces » faisait une
branche, ressortie en **second tracé « Belgique »** au bout du fichier ; et viser au doigt
le bout d'un tracé tombait le plus souvent un peu avant lui, sur le dernier segment —
encore une branche, ressortie en **multi-géométrie**. Désormais l'appui passe par
`findExtendAnchor`, qui rabat la borne sur le premier ou le dernier point de son tronçon
quand l'appui tombe à moins de la tolérance d'un appui (40 dp) de ce bout ; et
`extendTrack` (paramètre `anchorId`) **insère le prolongement à sa place** : juste après
le dernier point du tronçon, ou juste avant le premier (qui passe alors sa marque de
rupture au premier point ajouté), en recopiant le parcours de part et d'autre
(`copyPointRangeChunked` en deux plages). Au milieu du parcours, les heures du
prolongement sont resserrées dans l'intervalle qui le sépare du tronçon voisin
(`fitBetween`) : le temps ne recule jamais, les vitesses portées par les points restent
celles de l'allure. Les tronçons se trouvent par `TrackDao.getNextBreakId` et
`getSegmentOpening`. `ExtendTrackTest` verrouille (export KML compris : pas de second
tracé, pas de multi-géométrie).

`util/TrackExtender` fabrique les points : lignes droites d'un appui à l'autre, à
l'allure moyenne du parcours (1,2 m/s à défaut), **redécoupées toutes les 5 s au plus**
— sans quoi deux appuis éloignés seraient séparés de plusieurs minutes et
`buildSegmentsFromPoints` couperait le trait au-delà de quinze secondes. Altitude et
couleur de tronçon : celles du bout raccordé. `TrackRepository.extendTrack` écrit la
copie comme le découpage (statistiques en une lecture, transaction unique,
`copyPointRangeInto` à côté des points fabriqués) ; prolongé par le début, l'ancien
premier point perd sa marque de rupture (`clearFirstPointAfterDiscontinuity`), sinon
le raccord serait coupé. Comme pour le retrait d'une portion, l'original est supprimé
d'office (case décochable) et le résultat garde son nom. `ExtendTrackTest` verrouille.

### Le garde-fou des outils

Demandé par l'auteur après la 2.6.2 : « que ça touche uniquement à ce qu'on voit sur la
carte, que ça ne change pas l'arborescence du fichier ou l'ordre » ; puis, plutôt qu'un
refus : « quand il a fini la modification, un message s'affiche en le prévenant que
telle et telle chose vont être modifiées, et il a le choix entre annuler ou procéder
quand même ». Après la coupe sur la carte, le retrait d'un tronçon (appui long), le
prolongement et le nettoyage, `TrackViewModel.guardToolResult` compare le résultat à
l'original, tracé d'origine par tracé d'origine (`TrackRepository.traceSummary` : un
`GROUP BY placemarkId`, `TrackDao.countPointsByPlacemark`). `util/TraceGuard` (pur,
`TraceGuardTest`) relève ce qui change **hors des tracés visés** : un tracé qui disparaît,
apparaît, gagne ou perd des points, ou change de place dans le fichier exporté (même
arbre que `KmlWriter.plan`, plus longue suite commune). Le nettoyage vise tous les
tracés : seuls leur présence et leur ordre comptent. Rien à signaler : rien ne
s'affiche. Sinon `StructureWarningDialog` (`MainScreen`, capture `outils_garde_fou`)
liste les changements (huit au plus, « … et n autres ») ; « Annuler », ou fermer le
dialogue, remet tout comme avant (`undoToolResult` : original sorti de la corbeille et
remis sur la carte s'il y était, résultat effacé pour de bon), « Appliquer quand même »
garde le résultat. Un parcours enregistré (sans tracé d'origine) n'a pas de garde-fou.
La fusion et le découpage, qui changent la structure par nature, non plus. Avec les
corrections ci-dessus, aucun outil ne devrait plus le déclencher : il est là pour ce
qu'on n'a pas prévu. `CutPortionTest` vérifie le signalement et l'annulation.

### `TrackStatsAccumulator`

`util/TrackStats.kt` porte **le seul calcul de statistiques du projet**.
`TrackRepository.calculateStatsFromPoints` n'en est plus qu'une enveloppe pour une
liste déjà en mémoire. Ne pas réintroduire un second calcul pour les flux : deux
implémentations parallèles finiraient par diverger, et le même parcours afficherait
alors des chiffres différents selon le chemin emprunté. `SplitTrackTest` compare les
deux voies sur les mêmes points, précisément pour verrouiller ce point.

Le premier point reçu n'apporte ni distance ni vitesse — il n'a pas de précédent avec
quoi les mesurer — mais il ouvre l'altitude de référence. C'est ce que faisait déjà la
boucle d'origine en démarrant à l'indice 1.

## Journal de débogage

Demandé par l'auteur pour « trouver quand mon père rencontre des problèmes », puis
précisé : « il faut que ce journal note **TOUT** ce qui se passe dans l'appli ». Le père
l'exporte (Paramètres → Application → « Journal de débogage » → Partager ou
Enregistrer), l'auteur le transmet à Claude, qui l'analyse.

`util/DebugLog` : fichiers tournants de 5 Mo dans `filesDir/logs` (interne, jamais
exposé), **50 Mo au plus** (`MAX_TOTAL_BYTES`, les plus anciens effacés, taille comptée
en octets ; 200 Mo dans la 2.3.12, ramenés à 50 Mo à la demande de l'auteur), écriture sur un fil unique qui vide par paquets, plantage écrit **avant** la
mort du processus (`installCrashHandler`). Ligne : `date heure.ms niveau [fil] étiquette : message`,
pile d'appels complète sous chaque erreur. L'archive (`buildExport`, `filesDir/log_export`,
seul sous-dossier ajouté au `FileProvider`) contient `etat.txt` (appareil, mémoire, place
libre, puis `TrackRepository.debugSnapshot` : chaque parcours avec ses points, corbeille
comprise, taille de la base, du WAL, des pages libres, du cache de tuiles, tous les
réglages), `logcat.txt` (ce qu'Android et les bibliothèques ont écrit pour ce processus)
et tous les fichiers `journal-*.txt`, dans l'ordre de leur nom.

Ce qui est noté, sans qu'un écran ait à y penser :

- **Chaque toucher** (`ui/component/TouchLog`, `Modifier.logTouches`) : appui, appui long,
  glissement, geste à plusieurs doigts, avec **l'élément touché**, retrouvé dans l'arbre
  sémantique de Compose (libellé, icône, `testTag`, état coché, valeur d'un curseur, texte
  d'un champ). Posé à la racine de `MainActivity` et dans `MpDialog` / `MpSheet`, qui sont
  des fenêtres à part. Un nouveau bouton est couvert d'office ; un nouveau dialogue qui
  n'emprunte ni `MpDialog` ni `MpSheet` doit recevoir `logTouches` lui-même.
  **`logTouches` est un `Modifier.composed`** : la vue dont il lit l'arbre doit être celle
  de la fenêtre où il s'applique. Jusqu'à la 2.3.18 il la lisait à sa création, donc
  dans l'écran derrière un dialogue : chaque appui dans un `MpDialog` était décrit par
  l'élément de l'écran au même endroit (« Afficher » noté « Laisser masqués »), au
  point de faire croire, à la lecture du journal, qu'un bouton faisait l'inverse de ce
  qu'il dit. Les lignes `Toucher (dialogue …)` des journaux antérieurs sont donc à
  lire avec la ligne `Action` qui suit, seule fiable.
- **Les messages affichés** (`AppMessenger.show` : « Message affiché », « Erreur
  affichée ») et **toute la chaîne de mise à jour** (étiquette « Mise à jour » :
  recherche, manifeste refusé et pourquoi, téléchargement abandonné et pourquoi,
  installateur ouvert), muettes jusqu'à la 2.3.18.
- **Le téléphone lui-même** (`util/SystemWatch`, étiquette « Système », demandé par
  l'auteur : « très très très verbeux ») : au démarrage, **pourquoi le processus
  précédent s'est arrêté** (`ApplicationExitInfo`, Android 11+ : manque de mémoire, gel
  avec les piles des fils, plantage natif, arrêt forcé, mise à jour) ; un **chien de
  garde du fil principal** qui note sa pile s'il ne répond plus depuis deux secondes
  (« Fil principal : BLOQUÉ ») ; GPS coupé ou rallumé, économie d'énergie, Doze, écran,
  déverrouillage, chargeur, batterie par 5 %, mode avion, heure, fuseau, langue, réseau
  (Wi-Fi ou données, Internet joignable ou non), température ; **autorisations et
  restrictions** (« Autorisations », à chaque retour au premier plan si elles ont changé :
  localisation précise, approximative, « Toujours », notifications, optimisation de la
  batterie, arrière-plan restreint, compartiment de veille). Rien de cela sous
  Robolectric. **Satellites** pendant que le GPS tourne (`GnssWatch`, « Satellites » :
  visibles, utilisés, signal moyen, toutes les 30 s, et la première position).
  **Images lentes** (`MainActivity.watchSlowFrames`, « Images » : plus de 250 ms, avec la
  part de mise en page, de dessin et d'envoi). Résumé de chaque import (points, tracés,
  durée) et de chaque export. Les erreurs avalées sans trace (tâches de démarrage,
  nettoyages après échec, géoïde, sauvegarde, notification de reprise) sont notées.
  **Pas de requêtes SQL** : un import en écrit des millions, le journal de 50 Mo n'en
  garderait rien d'autre.
- Onglets, fiche détail, outil ouvert, page des paramètres, dialogues et feuilles ouverts
  et fermés ; touches (retour) ; cycle de vie des activités ; alertes mémoire ; chaque
  réglage modifié ; un état des lieux toutes les cinq minutes.
- Chaque action du `TrackViewModel` (paramètres, « terminé », échec avec la pile), chaque
  appel de fonction de `TrackRepository`, du `TrackingService` (positions écartées et
  leur raison comprises), de l'import, de la sauvegarde, du `BootReceiver` — insérés par
  script en tête de chaque fonction, à tenir pour toute fonction nouvelle.
- Cartes : chaque zoom, chaque reconstruction des calques avec sa durée et ses volumes
  (carte principale, carte des outils, rechargements de la zone visible) — de quoi
  trancher un « ça rame » sans deviner.
- Tous les anciens `printStackTrace()` et `Log.e` passent par le journal.

**Le journal contient des positions** : voulu (les défauts sont souvent sur la carte), et
c'est pourquoi il reste interne tant que l'utilisateur ne l'envoie pas lui-même.
Volume mesuré à l'estime : une dizaine de lignes par seconde en enregistrement, environ
5 Mo par heure — le journal garde donc une dizaine d'heures d'enregistrement, davantage
d'usage ordinaire : exporter le jour même d'un problème. `DebugLogTest` (borne, rotation, pile, archive, effacement) et
`TouchLogTest` (élément touché identifié) verrouillent.

**Pour analyser un journal** : lire d'abord `etat.txt` (version, place, parcours), puis
chercher ` E [` (erreurs) et `PLANTAGE`, puis remonter les lignes `Toucher` et `Action`
qui précèdent pour retrouver le geste exact ; les lignes `Carte` / `Outils` donnent les
durées de dessin. Le code correspondant est celui du commit de la version indiquée.

## Le voile noir des transitions : corrigé en 0.16

Rapporté ainsi : « quand j'ouvre un parcours, l'animation d'ouverture fait un effet
noir bizarre, et c'est pareil quand je fais retour ».

**La cause.** Le `Box` qui contient l'`AnimatedContent` de `MainScreen` n'avait aucun
fond. Or la transition superposait un glissement **et un fondu** : à mi-course, les
deux écrans étaient à demi transparents en même temps, et l'on voyait donc au travers
jusqu'au fond de la fenêtre — celui de `Theme.DeviceDefault`, sombre.

**Le correctif**, en deux parties qui se complètent :

- un **fond opaque** sur le conteneur, pour qu'il n'y ait plus rien à apercevoir
  derrière ;
- **le fondu retiré** des deux branches à glissement. Deux écrans opaques qui
  glissent l'un sur l'autre ne laissent jamais rien paraître entre eux : l'écran
  sortant recule d'un cinquième de largeur quand l'entrant en parcourt une entière,
  si bien qu'ils se recouvrent d'un bout à l'autre du mouvement. Le fondu ne rendait
  pas la transition plus douce, il la rendait translucide.

Le fondu reste sur la troisième branche — le passage direct d'un parcours à un autre,
sans glissement — où il est le seul mouvement possible ; le fond opaque lui sert
désormais de toile.

## L'ombre tranchée des cartes de l'historique : corrigé en 0.17

Rapporté ainsi : « pendant l'animation d'affichage des parcours, l'ombre en bas elle
est dégueulasse », puis deux fois encore après deux correctifs qui n'y changeaient
rien.

**La cause, mesurée et non devinée.** `AnimatedVisibility` **rogne son contenu à ses
propres bornes** dès qu'une transition le déplace. L'entrée était
`slideInVertically { it / 6 }` : le contenu descendu d'un sixième de sa hauteur était
donc tranché net en bas, coin arrondi et ombre compris, pendant toute l'animation.

**Le correctif** : le glissement sort d'`AnimatedVisibility`, qui disparaît. Il est
piloté à la main par un `Animatable` appliqué en `graphicsLayer` — lequel ne rogne
rien, `clip` valant `false` par défaut. L'opacité y reste **binaire** (0 avant le tour
de la carte, 1 ensuite) : à zéro rien n'est dessiné, il n'y a donc aucune ombre à
trancher.

**Comment la cause a enfin été trouvée.** L'auteur a joint un enregistrement d'écran.
Les images en ont été extraites et la colonne de pixels traversant la carte relevée
une par une : pendant l'animation, la carte s'arrêtait sur un bord franc avec la
couleur du fond immédiatement en dessous — pas un pixel d'ombre — puis le dégradé
réapparaissait d'un coup à la dernière image. Le conteneur rognait, il ne s'agissait
pas d'un tampon hors écran.

**Les deux fondus retirés avant cela l'ont été pour une autre raison, et ils le
restent.** Une opacité *intermédiaire* fait composer l'élément hors écran dans un
tampon **aux dimensions exactes de la carte** : ce qui débordait — donc l'ombre — s'y
retrouve tranché. Il y en avait deux : celui de l'`enter` d'`AnimatedVisibility`, et
celui qu'**`animateItem()` applique de lui-même** — ses paramètres `fadeInSpec` et
`fadeOutSpec` valent un ressort par défaut, pas `null`, ce que son nom ne laisse pas
deviner. D'où l'appel `animateItem(fadeInSpec = null, fadeOutSpec = null)`, à garder.

**Ne réintroduire ni fondu progressif ni transition d'`AnimatedVisibility`** sur un
élément qui porte une ombre sans lui retirer d'abord son élévation : ce sont deux
mécaniques distinctes, et chacune suffit à trancher l'ombre.

**Leçon de méthode, et c'est la deuxième fois que le projet la paie** (voir « Le zoom
sautait à l'appui sur "localiser" »). Deux correctifs ont été poussés en affirmant
tenir la cause, sur la seule foi d'un mécanisme plausible. Ils étaient justes en
eux-mêmes — les fondus tranchent bien l'ombre — mais ce n'était pas ce qui se voyait à
l'écran. Trois minutes à extraire les images de la vidéo ont donné la réponse que deux
compilations n'avaient pas donnée. **Devant un défaut visuel, regarder les pixels
avant de raisonner sur le mécanisme.**

## Invariants à ne pas casser

Ces points ont chacun corrigé un bug réel ; les commentaires du code expliquent
pourquoi. À relire avant d'y toucher.

1. **Singletons à double vérification** (`AppDatabase`, `TrackRepository`). Deux
   instances = deux jeux de `StateFlow` et de suivis d'invalidation Room : le
   service alimente l'une pendant que l'écran observe l'autre, et l'interface cesse
   silencieusement de se mettre à jour.
2. **Toutes les migrations Room sont obligatoires.** Retirer l'une des migrations
   déclarées — `MIGRATION_4_5` (index de fenêtre de vue), `MIGRATION_5_6`
   (`Track.sourceColor`), `MIGRATION_6_7` (`TrackPoint.segmentColor`), `MIGRATION_7_8`
   (`Track.displayColor`), `MIGRATION_8_9` (`Track.displayWidthDp`), `MIGRATION_9_10`
   (`Track.isPaused`), `MIGRATION_10_11` (`Track.deletedAt`, la corbeille), `MIGRATION_11_12` (table
   `placemarks` et `TrackPoint.placemarkId`), `MIGRATION_12_13` (`TrackPlacemark.multiGeometry`) — rendrait la base illisible pour tout utilisateur venant
   d'une version antérieure. Toute nouvelle version de schéma doit venir avec la sienne.
   Deux garde-fous, depuis la `0.11.2`, là où l'invariant ne tenait qu'à la vigilance :
   la base n'est plus construite avec `fallbackToDestructiveMigration()` mais avec
   `fallbackToDestructiveMigrationOnDowngrade()` — une migration oubliée fait
   désormais échouer l'ouverture au lieu d'effacer l'historique sans un mot ; et
   `MigrationChainTest` vérifie que les migrations déclarées forment bien une chaîne
   continue de la plus ancienne version rattrapable jusqu'à `DATABASE_VERSION`.
   La version du schéma est une constante à part (`DATABASE_VERSION`) et non un
   nombre écrit dans l'annotation : c'est ce qui la rend lisible par le test.
   `exportSchema = true` fait écrire par Room le schéma de chaque version dans
   `app/schemas/` (chemin fixé par `room.schemaLocation` dans `app/build.gradle.kts`,
   sans quoi la compilation échoue). Ces fichiers **sont à verser au dépôt** : ils
   apparaissent après la première compilation et sont ce dont aurait besoin un futur
   test de migration réel, qui ouvre une base d'ancienne version et y applique les
   migrations.
   Sur `track_points`, préférer une colonne **nullable et sans valeur par défaut** :
   SQLite se contente alors de modifier le schéma, là où une valeur par défaut
   réécrirait toutes les lignes — plusieurs millions sur une trace importée.
3. **Affichage par fenêtre de vue.** `getDisplayPoints()` renvoie une silhouette
   sous-échantillonnée + le détail de la zone visible. Ces points servent
   **uniquement à dessiner**. Ne jamais exporter depuis eux : l'export passe par
   `forEachPoint()`, qui relit 100 % des points page par page.
   Corollaire : **tout déplacement programmatique de la carte doit republier la zone
   visible.** osmdroid ne produit d'événement de défilement exploitable que pour les
   gestes de l'utilisateur ; un `controller.animateTo()` laissait donc le ViewModel
   sur l'ancienne zone, et la partie nouvellement visible d'un tracé dense restait
   réduite à sa silhouette jusqu'à ce qu'on fasse glisser la carte à la main. Pendant
   le suivi automatique, la republication est périodique et non accrochée au
   recentrage : les positions arrivent environ une fois par seconde et annuleraient un
   effet qui en dépendrait avant la fin de l'animation.
   Second corollaire : **aucun trait ne relie deux points que rien ne relie**, sur la carte
   principale comme sur celle des outils. Entre la silhouette et le détail, la carte tirait
   des traits droits à travers l'écran (voir « Les traits droits du gros KML ») ;
   `TrackRepository.withRealLines` ne garde un trait entre deux points non voisins que s'il
   reste hors de la zone, et y dessine les vrais segments.
4. **Import et export en flux.** `Importer.PointSink` et `Exporter.GpxWriter` /
   `KmlWriter` ne gardent jamais plus d'un lot en mémoire — une trace de plusieurs
   millions de points doit passer. Le KML est parsé en SAX, pas en `XmlPullParser`
   (qui reconstruirait tout le bloc `<coordinates>` en mémoire).
   **L'analyseur SAX est durci** (`newSaxParser`) : un fichier importé vient de
   l'extérieur et ne doit pas pouvoir déclarer d'entités XML. Sans cela, quelques
   kilo-octets d'entités imbriquées suffisent à saturer la mémoire. Les drapeaux sont
   posés au mieux — une implémentation qui n'en connaîtrait pas un ne doit pas
   empêcher tout import.
5. **La fusion se fait dans SQLite** (`INSERT … SELECT`), aucun point ne transite
   par la mémoire. Le `ORDER BY id` de `copyPointRangeInto` est indispensable : sans
   lui, le planificateur peut recopier dans l'ordre des latitudes.
6. **`lastLocation == null` ⇒ nouveau tronçon.** C'est le seul mécanisme de
   discontinuité (démarrage, sortie de pause, reprise). Ne jamais l'initialiser
   avec le dernier point d'une trace reprise : cela ajouterait la distance à vol
   d'oiseau entre l'ancien tronçon et le point de reprise.
7. **Traitement des points GPS sérialisé** sur `pointExecutor` (un seul thread).
   `LocationResult` livre plusieurs positions d'un coup ; en parallèle, les
   accumulateurs partagés se corrompent.
8. **La simulation GPS ne doit jamais s'activer en release.** Dans
   `TrackingService`, elle est gardée par `BuildConfig.DEBUG` — sinon l'application
   enregistrerait un trajet inventé que l'utilisateur croirait réel.
9. **Ne jamais appeler `isSystemInDarkTheme()` ailleurs que dans `NightMode.kt`.**
   Le thème sombre peut être piloté par le capteur de luminosité, pas seulement par
   le réglage d'Android. `MyApplicationTheme` résout l'état une fois et le publie
   via `LocalIsDarkTheme` : c'est ce que doit lire tout ce qui échappe à Material,
   le filtre de tuiles de la carte en particulier.

## Mode nuit

`ui/theme/NightMode.kt` décide du thème sombre, selon `pref_night_mode_source` :

- `system` — le réglage d'Android (comportement par défaut).
- `solar` — les heures réelles du soleil, plus une bascule temporaire dans les
  tunnels (`pref_night_mode_tunnel`, active par défaut).

Deux briques pures, sans dépendance Android, donc directement testables :

**`util/SolarTimes`** calcule le lever et le coucher du soleil (équation du lever du
soleil, formulation NOAA) à moins de deux minutes des heures publiées. Ce calcul
remplace délibérément un appel à un service météo : il fonctionne hors ligne — en
tunnel, en montagne — n'exige aucune clé d'API et ne transmet la position de
l'utilisateur à personne. Les cas polaires (`PolarDay` / `PolarNight`) doivent rester
traités explicitement : sans eux, `acos` renvoie `NaN`.

La position vient de `pref_last_lat` / `pref_last_lng`, déjà écrits par le ViewModel
à chaque déplacement de carte. Le GPS n'est pas allumé pour choisir une couleur de
fond : un degré de longitude ne décale les heures que de quatre minutes, une
précision de quelques dizaines de kilomètres suffit largement.

**`util/TunnelDetector`** distingue un tunnel d'un intérieur. Un seuil absolu — ce
qu'utilisait la version précédente — confond « il fait sombre » et « je suis à
l'intérieur en pleine journée » : un salon éclairé tourne autour de 150 lux et
faisait basculer l'application en sombre en plein jour. Le critère retenu cumule
donc trois conditions à l'entrée : obscurité absolue (≤ 20 lux), effondrement
relatif à la luminosité ambiante des instants précédents (≤ 8 %), et persistance
pendant une seconde.

La référence ambiante est **gelée tant que l'on est à l'intérieur**. Sans ce gel,
elle rejoindrait le niveau du parking où l'on stationne, l'effondrement relatif
disparaîtrait et l'affichage repasserait au clair dans le noir. Corollaire heureux :
la tombée de la nuit, lente, est suivie par la référence et n'est jamais prise pour
un tunnel — c'est le calcul solaire qui la traite.

Le capteur n'est écouté que de jour (la nuit, le thème est déjà sombre) et l'écoute
est liée au cycle de vie.

## Altitude

`Location.getAltitude()` renvoie une hauteur au-dessus de l'**ellipsoïde WGS84**,
alors que toute altitude lue sur une carte ou un panneau se réfère au **géoïde**, le
niveau moyen des mers. L'écart — de 45 à 50 m sur la France métropolitaine — est un
biais systématique, pas du bruit. Afficher la valeur brute rendait l'altitude
constamment trop haute d'une cinquantaine de mètres.

`util/Altitude.kt` regroupe toute la chaîne :

- **`AltitudeResolver`** écarte les relevés sans altitude (`getAltitude()` renvoie
  `0.0` dans ce cas, ce qui était enregistré comme une altitude réelle), convertit
  vers le niveau de la mer via `AltitudeConverter` — modèle de géoïde embarqué dans
  Android 14+, hors ligne — et rejette les altitudes dont l'incertitude verticale
  dépasse 20 m. `resolve()` fait des entrées-sorties : **jamais sur le thread
  principal**. En deçà d'Android 14, il ne renvoie rien : mieux vaut afficher « — »
  qu'une valeur fausse de 50 m. C'est le seul endroit où brancher un géoïde embarqué
  si l'on veut couvrir les versions antérieures.
- **`AltitudeSmoother`** enchaîne une médiane glissante — qui écarte une aberration
  isolée au lieu de la moyenner — puis une moyenne exponentielle.

`util/ElevationAccumulator.kt` cumule le dénivelé **par rapport à une altitude de
référence** qui ne se déplace qu'au-delà de 3 m. Le critère précédent, un seuil de
0,80 m entre points consécutifs, se trompait deux fois : il ratait les montées
régulières (à 1 Hz sur une pente de 10 %, l'altitude ne progresse que de 0,14 m par
seconde, donc rien n'était compté) et gonflait le dénivelé à l'arrêt, où le bruit
franchit le seuil dans un sens puis dans l'autre.

L'altitude **enregistrée** est celle qui a été convertie et lissée : les fichiers GPX
exportés portent donc une balise `<ele>` au-dessus du niveau de la mer, comme le veut
le format. L'affichage lit `TrackRepository.currentAltitude`, un flux séparé de
`currentUserLocation` parce que `TrackPoint.altitude` n'est pas nullable et ne peut
pas distinguer « inconnue » de « nulle ».

La rupture de tronçon du dénivelé se raccroche au **même signal que la discontinuité
du tracé** (`lastLocation == null`, invariant 6), et non à un drapeau écrit depuis le
thread principal.

## Thème sombre de la carte

Les tuiles Mapnik sont assombries par `DARK_TILES_COLOR_FILTER` dans
`MapViewContainer` : **inversion, puis rotation des teintes de 180°**. On obtient les
couleurs de Mapnik assombries — vert foncé pour le gazon, bleu profond pour l'eau,
fond sombre à la place du papier crème, libellés clairs donc lisibles.

Deux approches ont précédé celle-ci, et chacune a échoué pour une raison différente
qu'il faut garder en tête avant d'y retoucher :

- `TilesOverlay.INVERT_COLORS`, une inversion nue. Inverser retourne la teinte autant
  que la clarté : les forêts devenaient magenta et l'eau brune.
- Désaturer puis inverser. La dominante disparaissait, mais toute couleur avec elle :
  la carte devenait un dégradé de gris, sans le repère immédiat du vert et du bleu.

La rotation de teinte d'un demi-tour après l'inversion remet les teintes à leur place
et ne laisse inversée que la clarté. Chaque ligne de `HUE_ROTATE_180_MATRIX` somme
à 1, ce qui garantit que les gris — routes, libellés — ne prennent pas de dominante.

Limite connue : le blanc pur ressort en noir pur, plus sombre que le fond (`#13100A`).
Les petites routes blanches de Mapnik sont donc peu contrastées. C'était déjà le cas
avec les deux approches précédentes ; corriger demanderait de comprimer la plage de
sortie, au prix du contraste général.

La vue satellite n'est jamais filtrée : une photo aérienne n'a pas de fond clair à
inverser, et l'assombrir la rendrait illisible.

## Conventions

- **Tout en français** : interface, commentaires, noms de tests, workflows,
  documentation, messages de commit, notes de version. Aucune autre langue. Les
  commentaires expliquent *pourquoi*, pas *quoi* — souvent le bug qu'ils préviennent.
  Garder ce registre.
- **Aucun texte visible écrit dans le code** : il vit dans `res/values/strings.xml`.
- Compose partout, pas de XML de layout. Pas de bibliothèque de navigation : la
  navigation est un `when` sur une `String` d'onglet dans `MainScreen`.
- Préférences via `android.preference.PreferenceManager` (déprécié mais uniforme
  dans tout le projet — ne pas migrer à moitié).
- `testTag` posés sur les éléments d'interface pour les tests Compose.
- **Écran des réglages** : un groupe par sujet (`GroupLabel` + `SettingsGroup`, lignes
  séparées de 2 dp dans un bloc aux coins de 28 dp), une ligne par réglage
  (`SettingsRow`, `GroupItem`), et jamais deux réglages sans lien sur la même ligne.
  Un réglage de plus ne doit coûter qu'une ligne, pas un bloc recopié. L'ordre des
  groupes suit la fréquence d'usage, du plus courant au plus rare.
- **Messages à l'utilisateur** : `LocalAppMessenger.current.show(…)`, pas de `Toast`,
  dans tout ce qui est Compose. Seul `AutoBackupManager`, hors composition, garde le
  sien.

## Refonte de l'interface

L'auteur a fourni une maquette complète (export HTML interactif : « Mes parcours »,
« Écrans », « Système de design ») : 57 états d'écran, chacun en clair et en sombre,
dans un style Material 3 Expressive. **Elle n'est pas versée au dépôt** ; une session
qui reprend le chantier sans elle doit la redemander à l'auteur.

**La refonte est appliquée à toute l'application.** Prévue d'abord par étapes, un APK
à chacune, elle a finalement été faite d'un bloc à la demande de l'auteur (« fais
tout, tu me donneras l'application de début à la fin »), après un premier APK de la
seule étape de base qui ne ressemblait pas assez à la maquette. Choix de l'auteur qui
tiennent toujours :

1. **Palette fixe**, plus de couleur dynamique (Material You) sur Android 12+. Mêmes
   couleurs quel que soit le fond d'écran.
2. Ne pas reprendre les numéros de version 2.x de la maquette, ni ses cartes
   dessinées : la carte reste OpenStreetMap et son filtre sombre (voir « Thème sombre
   de la carte »).

**Où est quoi :**

- `ui/theme/` — couleurs (`Color.kt`), `Theme.kt` (formes, `LocalRecordingColor`),
  polices et échelle typographique (`Type.kt`, dont `StatXlTextStyle` et
  `QuoteFontFamily`).
- `ui/component/Expressive.kt` — les briques partagées : formes `CookieShape` et
  `SunShape` (relevées point par point sur la maquette), `ShapeBadge`, `TrackTile`,
  `MpSwitch`, boutons, `MpDialog`, `MpSheet`, `WaveProgress`, et les messages en bas
  d'écran (`AppMessenger` / `LocalAppMessenger` / `AppMessageHost`) qui remplacent les
  `Toast` d'Android dans l'interface Compose.
- `ui/component/PageTransitions.kt` — retour prédictif des pages empilées
  (`rememberPredictiveTransition`) et carte de l'historique qui s'ouvre en fiche
  (`trackContainer`), voir « Finitions » plus bas.
- `res/drawable/splash_icone_animee.xml`, `res/values-v31/themes.xml`,
  `res/values-night-v31/themes.xml` et `leaveSplashScreen` (`MainActivity.kt`) — l'écran de démarrage
  animé d'Android 12 et plus, voir « Écran de démarrage animé » plus bas.
- `ui/component/FloatingDock.kt` — le dock flottant, qui a remplacé la pilule de la
  refonte (`MainNavigationBar`, retirée) d'après un cahier des charges fourni par
  l'auteur : pilule de 64 dp à 28 dp au-dessus de la barre système, onglet actif élargi à 128 dp avec son libellé, écrasement au changement
  d'onglet, montée et descente animées. Tailles, ressorts et durées sont ceux du
  cahier des charges, à ne pas retoucher à l'œil. Adaptations : **pas de bouton rond de tête**,
  « Carte » est un onglet comme les autres, qui se marque et affiche son libellé
  (à la demande de l'auteur ; la grille et la croix du modèle n'avaient rien à ouvrir ni
  à fermer ici, et quatre onglets plus ce bouton dépasseraient 360 dp), Material Icons
  au lieu de la police Material Symbols. **Cet onglet s'appelait « Enregistrer »** jusqu'après
  la 2.6 ; renommé « Carte » partout à la demande de l'auteur : texte du dock (`nav_map`),
  code (`MapTab`, clé d'onglet `carte`, `tab_button_map`, carte `main_map`), captures
  (`carte_*`), documentation. Icône d'enregistrement gardée. Un onglet restauré sous l'ancien
  nom revient à la carte (`MainScreen`). Restent « Enregistrer » au sens d'enregistrer : les
  boutons qui enregistrent un fichier, `TrackingService`, `isTracking`, et la note de version
  de la 2.3.17, qui décrit l'application d'alors. **Il ne disparaît jamais**, à la demande de l'auteur
  (le cahier des charges le cachait dans les outils et les réglages) : posé hors de la
  transition de `MainScreen`, il reste sur la fiche d'un parcours (un onglet touché la
  referme), dans un outil ouvert et dans les pages de réglages, qui s'arrêtent
  au-dessus de lui (`Modifier.aboveDock`). **Chaque page porte cette marge elle-même**
  (`ToolsTab`, `SettingsTab`, la fiche dans `MainScreen`) : posée de l'extérieur selon
  l'état « outil ouvert », elle changeait un tour trop tard, en pleine animation (voir
  « Relecture « bugs, interface et animations » d'après la 2.5 »). Les onglets réservent
  `DockReservedHeight` (128 dp, barre système en plus) sous leur contenu qui défile.
  **L'icône d'un onglet glisse, elle ne saute plus** (repéré par l'auteur après la 2.6,
  « un léger et rapide bug d'animation au changement de page », filmé image par image) :
  le libellé entrait et sortait de la rangée d'un coup (`labelAlpha > 0.01`). L'onglet
  quitté gardait son icône plaquée à gauche pendant qu'il rétrécissait, puis la recentrait
  en une image (14 dp) à la disparition du libellé, vers 200 ms ; l'onglet ouvert la
  jetait à gauche à la première image. `DockTab` est désormais un `Layout` : le libellé
  reste composé (invisible, et hors de la sémantique sur un onglet réduit, pour TalkBack
  et les tests), et l'ensemble icône + libellé est centré sur une largeur qui s'ouvre
  avec l'onglet (`TAB_CLOSED` → `TAB_OPEN`). Au repos, rien ne change au pixel près ;
  ressorts et durées n'ont pas bougé. Reste, conséquence des fondus du cahier des charges
  (non retouchés) : à mi-chemin du fondu des couleurs (vers 80 ms), icône et bulle passent
  par des teintes proches et le contenu des deux onglets pâlit un instant.
- Chaque écran a été refait dans son fichier : `HistoryTab`, `DetailView`,
  `ToolsTab`, `SettingsTab` (avec les pages « Nouveautés » et « À propos »),
  `UpdatePrompt` (étapes en feuilles du bas), `WelcomeScreen` (trois pages),
  `MapTab` et les calques de `MapViewContainer` (repères aux couleurs du thème,
  bandeau des tracés masqués, dialogue « Forcer l'affichage »).

**Animations ajoutées après la 2.3.18**, à la demande de l'auteur, là où un écran
changeait d'un coup :

- **Changement d'onglet** (`MainScreen`) : fondu enchaîné, le nouvel onglet glisse un
  peu du côté de son bouton dans le dock (`TAB_ORDER`). Le fondu porte sur l'onglet
  entier, donc ne tranche aucune ombre.
- **Outil ouvert / fermé, pages « Nouveautés » et « À propos »** : glissement de page
  empilée (`pushTransition`, `Expressive.kt`), comme la fiche d'un parcours, sur fond
  opaque, sans fondu.
- **Bouton d'import ↔ barre de sélection** (`HistoryTab`) : l'un descend, l'autre monte
  (`SlideUpPresence` : translation seule, ni fondu ni rognage, pour garder les ombres).
- **Barre de progression de l'import** : le bouton « Importer » devient une carte
  « Import en cours… n % » avec la vague de `WaveProgress`, puis redevient bouton
  (`animateContentSize` à l'intérieur de la surface, jamais sur elle : il rogne, donc
  trancherait l'ombre). Avancement mesuré en octets lus (`Importer.ProgressInputStream`,
  première lecture du KML = 10 %), porté par `TrackRepository.importProgress` pour
  survivre à un changement d'onglet ; bouton désactivé pendant l'import. Taille du
  fichier inconnue : barre indéterminée. Captures `historique_import`.
- **Barre de progression des outils et de l'export** : `TrackRepository.operationProgress`
  (`beginOperation`, `OperationProgress` : lecture des points pour la première moitié,
  écriture pour la seconde ; le nettoyage, qui écrit en lisant, fait toute la barre ; la
  fusion, toute en recopie, aussi). La recopie SQL est découpée en tranches d'identifiants
  successives (`copyPointRangeChunked`, `copyChunkIds` = 30 000, 3 dans les tests des
  outils pour qu'ils passent par plusieurs tranches) : même résultat, ordre des
  identifiants gardé (invariant 5). L'écran d'attente des outils (`BusyState`) montre la
  vague qui se remplit et le pourcentage ; la fiche d'un parcours remplace ses boutons
  par « Export en cours… n % » (`TrackViewModel.exportingTrackId`). Captures
  `outils_attente`, `detail_export_en_cours`.
- Petites : coche de sélection qui « éclot » (ressort), bouton « Corbeille » qui se
  déplie et dont l'icône secoue à chaque parcours qui y entre, halo qui pulse autour
  de la pastille d'enregistrement du dock (seulement pendant un enregistrement vu d'un
  autre onglet).
- **Motifs décoratifs** (`AnimatedMotif`, `Expressive.kt`), demandés par l'auteur
  « dans toute l'app » : les grandes formes pâles des coins de carte (version installée
  dans « Nouveautés », dédicace d'« À propos ») tournent lentement et respirent
  (±7 %), deux motifs d'une même carte en sens contraires et à des rythmes différents.
  Valeurs lues dans `graphicsLayer` (ni recomposition ni mise en page à chaque image),
  transparence portée par la couleur (un `alpha` de couche composerait hors écran),
  immobiles et identiques à la maquette à l'instant zéro, donc sur les captures.
  **Tout nouveau motif de ce genre passe par lui.** Pour regarder le mouvement :
  horloge des tests arrêtée **avant** que la page ne compose le motif (avec l'horloge
  automatique, les tests coupent les animations infinies), puis une image par seconde ;
  à 3 s d'écart, le cookie a tourné d'un lobe pile et paraît immobile.
- **Puis ajoutés ailleurs**, à sa demande (« là où ça fait sens ») : un soleil dans le
  coin de la carte « Distance / Durée » d'une fiche, un cookie dans celui de la carte
  « Version disponible » des réglages, et des **halos** — une forme pâle, plus grande et
  d'une autre forme, qui tourne derrière un badge — sur les trois états vides de
  l'historique et derrière le cookie de l'attente des outils. Tous passent par
  `BackgroundMotif`, qui pose le motif sans le compter dans la taille de la boîte : une
  carte moins haute que son motif garde sa hauteur, un halo ne pousse pas le texte. Le
  badge carré de « Fusionnés » a un soleil plus grand (258 dp) : il dépassait des creux
  d'un cookie.
- **Icônes du menu des outils** (`ToolBadge`, `ToolsTab.kt`), à sa demande aussi : la
  forme de chaque badge tourne lentement, icône droite (souffle réduit à ±3 %, un badge
  plein montrant tout son bord), sauf le carré arrondi de « Découper », qui se balance
  de ±7° (`sway` d'`AnimatedMotif`) : un carré qui tourne paraît grossir à chaque quart
  de tour. Et chaque icône joue le geste de son outil (`ToolGesture`) : bond de la
  fusion, deux coups de ciseaux, balai qui pivote autour de la main, tracé qui s'étire.
  Un outil toutes les 2 s, de haut en bas, chacun une fois toutes les 8 s ; le premier
  attend la fin du changement d'onglet (600 ms). Au repos le reste du temps, et à
  l'instant zéro (captures).
- **Pas de motif sur « Carte »**, ni sur un écran qui reste affiché des heures :
  un motif fait redessiner la fenêtre à chaque image tant qu'il est visible, et
  l'écran ne s'éteint jamais dans l'application (`FLAG_KEEP_SCREEN_ON`). Compose 1.7,
  celui du projet, n'offre aucun moyen de réduire la cadence d'une animation (vérifié :
  aucune classe de cadence dans `ui-android` 1.7.0). Pas de motif non plus sur les cartes d'alerte ou de blocage (parcours sans
  point, localisation refusée) : elles doivent rester sobres.

Avec le halo du dock, ces motifs sont les seules horloges d'animation permanentes
ajoutées, et seulement tant qu'ils sont à l'écran (Compose les suspend en
arrière-plan).

**Finitions « que ça fasse vraiment quali »**, choisies par l'auteur parmi une liste
(retours haptiques, profil d'altitude au doigt, récapitulatif de fin de sortie et cône de
cap écartés ou remis à plus tard ; une nouvelle icône d'application refusée ; l'écran de
démarrage animé est venu juste après, avec l'icône actuelle, voir plus bas) :

- **Boutons et cartes qui s'enfoncent à l'appui** (`pressScale`, `PressDepth`,
  `pressClickable`, `Expressive.kt`) : l'élément rétrécit tant qu'on appuie, puis revient
  avec un léger rebond ; un appui bref va au bout de l'enfoncement avant de revenir.
  Profondeur selon la taille : bouton rond 0,88, bouton 0,94, carte 0,97, ligne de liste
  0,985 (5 % d'une carte pleine largeur, c'est déjà 18 dp). **`pressScale` se pose en tête
  de chaîne**, avant `clip` et `background` (sinon seul le contenu rétrécit), et **le même
  `MutableInteractionSource`** va au `clickable` (`pressClickable`), au `Surface` ou au
  `Button`. Posé sur les boutons partagés (`MpFilledButton`, `MpTextButton`) et sur chaque
  élément cliquable des écrans, sauf le dock (ses propres animations). Mise à l'échelle par
  `placeWithLayer` : rien n'est rogné ni remis en page. Effet de bord connu, **sans
  conséquence au doigt** : une source explicite crée l'ondulation dès l'affichage, si bien
  que Robolectric, qui simule des entrées de survol, peut laisser une carte grisée à 8 %
  (l'état « survolé » de Material, qu'une souris ou un stylet montrent pour de vrai).
- **Chiffres qui défilent** (`RollingNumberText`, `Expressive.kt`) : distance, durée et les
  quatre cartes d'une fiche, en compteur à rouleaux, une fois à l'ouverture et en cascade.
  Les rouleaux sont **dessinés par-dessus le texte réel**, dont seuls les chiffres sont
  transparents pendant le défilement : mise en page et aspect final identiques à un `Text`.
  Exige des chiffres tabulaires (`tnum`, déjà sur `StatXlTextStyle` et `headlineSmall`).
  Départ après la mise en place de la fiche (`rollStart` : 180 ms, 400 ms quand elle naît de
  sa carte).
- **Passage jour/nuit en fondu** (`MyApplicationTheme`) : juste avant la bascule, l'écran
  est dessiné dans une image (dessin logiciel de la vue), le nouveau thème s'applique
  dessous et l'image s'estompe en 500 ms. Tout passe en fondu, carte et filtre des tuiles
  compris, pour une seule recomposition : animer les 36 couleurs ferait recomposer toute
  l'application à chaque image. Dialogues et feuilles, fenêtres à part, basculent d'un
  coup. **Le dessin logiciel échoue pendant une transition partagée** (« drawRenderNode ») :
  rattrapé, la bascule se fait alors sans fondu.
- **La carte de l'historique s'ouvre en fiche** (`trackContainer`, `PageTransitions.kt`) :
  transformation de conteneur — la carte s'agrandit jusqu'à la fiche (380 ms), et la fiche
  s'y referme au retour. Seulement pour une fiche ouverte depuis sa carte
  (`onOpenFromCard`), tant que l'historique est l'onglet dessous et que le parcours existe
  (`LocalContainerTrack`, calculé dans `MainScreen`) ; sinon la fiche glisse comme avant
  (ouverte depuis un outil, la fin d'un enregistrement, un import ; refermée vers un autre
  onglet par le dock ; parcours supprimé). Les deux côtés sont mis à l'échelle
  (`ScaleToBounds`, en largeur, collés en haut), jamais remis en page à chaque image (la
  fiche porte une carte osmdroid) ; la carte passe au-dessus et s'efface seule, la fiche
  restant opaque, sans quoi la liste se voit à travers à mi-course. Au retour d'une fiche,
  la liste ne rejoue plus son entrée en cascade (`LocalHistoryEntrance`) : la carte doit
  être en place pour accueillir la fiche.
- **Retour prédictif** (`rememberPredictiveTransition`, Android 14 et plus ;
  `android:enableOnBackInvokedCallback="true"` dans le manifeste) : la fiche, les outils et
  les pages « Nouveautés » / « À propos » suivent le doigt pendant le geste de retour ;
  lâchée, la transition va à son terme depuis là ; abandonnée, la page revient. Ce sont
  leurs `BackHandler` qui ont été remplacés : **plus aucun `BackHandler` ne doit être actif
  sous ces pages**, il priverait le geste de son avancement. Pour la fiche née de sa carte,
  la transition n'est pas rembobinée (`seekWithGesture`) : rembobiner une transition
  partagée faisait sauter la fiche vers sa carte deux ou trois images (Compose 1.7, mesuré).
  La fiche rétrécit alors sous le doigt, coins arrondis, l'historique visible derrière
  (`predictiveBackScale`), puis rentre dans sa carte ou reprend sa taille. La page qu'on
  referme passe désormais **au-dessus** de celle qu'elle découvre
  (`targetContentZIndex = -1f` dans `pushTransition` et `MainScreen`) : c'est elle qui s'en
  va. **Journal** : avec le retour prédictif, Android 13 et plus ne transmet plus la
  touche retour (`MainActivity.onKeyUp` ne la voit plus) ; chaque geste est noté par
  `rememberPredictiveTransition` (« Retour (…) : geste commencé / validé à n % /
  abandonné à n % »).

**Photographier ces transitions en test.** Le dessin logiciel (`view.draw(Canvas)`) échoue
dès qu'une transition partagée est en cours : passer par la copie de pixels matérielle de
Robolectric (`System.setProperty("robolectric.pixelCopyRenderMode", "hardware")`, puis
`PixelCopy.request` sur la fenêtre et vider la file principale). Le geste de retour se
simule par `onBackPressedDispatcher.dispatchOnBackStarted` / `dispatchOnBackProgressed` /
`dispatchOnBackCancelled` (ou `onBackPressed` pour le mener à terme), horloge des tests
arrêtée. `MainScreen` entier tourne sous Robolectric une fois l'accueil marqué comme passé
(`OnboardingPreferences.setCompleted`).

**Écran de démarrage animé** (Android 12 et plus), demandé par l'auteur « en gardant
l'icône actuelle » : **l'icône de l'application ne change pas**, refusé par l'auteur
(« pour l'icône de l'application on la change pas »), ne pas la reproposer.

- `splash_icone_animee` (vecteur animé, 240 dp, repère de 108) reprend **les tracés
  exacts** de `ic_launcher_background` et `ic_launcher_foreground` : le tracé rouge se
  dessine du départ au point de position (`trimPathEnd`, 80 à 730 ms), le point de départ
  apparaît (0 à 260 ms), le point bleu surgit quand le tracé l'atteint (560 à 880 ms) et
  lance une onde qui s'efface (600 à 1 000 ms). 1 000 ms en tout, le plafond du système.
  **La dernière image est l'icône**, vérifiée au pixel près ; si l'icône change un jour,
  ce fichier doit la suivre.
- `values-v31/themes.xml` et `values-night-v31/themes.xml` : fond de l'application
  (`LightSurface`, `DarkSurface`), fond d'icône à l'ardoise de l'icône (#0F172A), dont le
  système fait un cercle de 160 dp — soit un rayon de 36 dans le repère de 108, la zone
  visible d'une icône adaptative. En sombre, ce disque ressort peu sur le fond, comme
  l'icône sur un fond d'écran sombre : gardé tel quel. Avant Android 12, ces attributs
  n'existent pas et rien ne change (`values/themes.xml`).
- **Au lancement, Android pose d'un coup la valeur de départ de chaque animation, délai
  compris** (côté logiciel par `AnimatorSet`, côté `RenderThread` par la remise à zéro du
  jeu d'animations natif). Toute valeur de départ doit donc être invisible ou égale au
  dessin statique : l'onde partait d'un petit cercle à 0,9 d'opacité, affiché dès la
  première image, 600 ms avant son tour ; elle part désormais de l'échelle 0.
- **La sortie** (`leaveSplashScreen`, dans `MainActivity.kt`, branchée par
  `setOnExitAnimationListener`) : l'application est souvent prête avant la fin de
  l'animation, et le système coupait l'icône net. On attend sa fin (`iconAnimationStart`,
  pris par `Instant.now()` côté système, + `iconAnimationDuration`, 1,2 s au plus), puis
  l'icône grossit de 15 % pendant que l'écran s'efface sur l'application (280 ms). Une fois
  cet écouteur posé, le système ne retire plus l'écran de lui-même : `remove()` est
  garanti, même en cas d'erreur. Journal : « Démarrage » (« Écran de démarrage : sortie
  dans n ms »).
- **Effacer l'icône animée, piège lu dans le code d'Android 14** : transmise par le
  système, elle est une `SurfaceView`, qui ne suit pas d'elle-même l'opacité de ses
  parents. `SplashScreenView.setAlpha` la lui transmet, **en la multipliant à chaque
  appel** (opacité de l'icône × la nouvelle) : l'icône s'effaçait bien avant le fond. Et
  `animate()` contourne `setAlpha` : l'icône restait opaque jusqu'au bout. D'où un seul
  `ValueAnimator` qui passe par `splash.alpha`, puis redonne à l'icône la même opacité.
  `SplashScreenTest` verrouille les deux défauts (ses tests échouent sur l'ancien code),
  avec une vraie `SplashScreenView` : Robolectric exécute le code d'Android.

**Filmer une icône animée en test** : un `AnimatedVectorDrawable` dessiné dans un `Canvas`
logiciel bascule sur l'animateur du fil principal. Poser
`ShadowChoreographer.setPaused(true)` et `setFrameDelay(Duration.ofMillis(16))` avant
`start()` : sans cela, Robolectric avance l'horloge d'image en image tout seul, et
l'animation entière se joue pendant le premier `idleFor` (l'horloge passait de 115 à
1 120 ms pour un pas de 16 ms). Puis **avancer par pas de 16 ms** : `idleFor` porte d'abord
l'horloge au bout du pas, puis ne joue qu'une image, datée de la fin — un seul pas de
450 ms ne donnait que la première image, et l'animation semblait figée.

**Écarts volontaires à la maquette**, pour ne rien promettre que l'application ne
fait pas :

- **Fusion** : la maquette dit que les originaux restent ; en réalité la fusion les
  réunit dans le plus ancien (invariant 5, `mergeAndSaveTracks`). Les textes disent
  ce qui se passe vraiment.
- **Export** : la maquette écrit directement dans Téléchargements ; l'application
  garde le sélecteur de fichier d'Android.
- **Mise à jour** : pas de taille d'APK (inconnue avant téléchargement).
  « Continuer en arrière-plan » range la feuille, le téléchargement se poursuit tant
  que l'application reste ouverte, et la feuille revient d'elle-même à l'étape
  suivante — pas de téléchargement hors de l'application.
- **Tunnel** : la ligne « Sombre dans les tunnels » n'apparaît qu'en mode solaire,
  seul mode où elle agit.
- **Onglet Carte : disposition et tailles d'avant.** L'auteur a gardé le dessin
  de la maquette (couleurs, polices, formes, ombres), mais voulu retrouver **la
  place et la taille** des éléments d'avant. Un bandeau de statistiques d'une seule
  rangée en haut (vitesse et altitude, puis distance, vitesse et altitude pendant
  un enregistrement — **pas de durée**, à la demande de l'auteur ; point d'état du GPS à droite ; alertes de signal qui le
  recouvrent un instant), le bandeau des tracés masqués juste en dessous. **Pas de
  bouton de fond de carte sur cet écran**, à la demande de l'auteur : le choix se fait
  uniquement dans les Paramètres (la maquette en proposait un, retiré). En bas à droite, des boutons ronds en colonne aux tailles
  d'avant : Recentrer (56 dp, toujours visible, plein quand le suivi est actif), puis
  Pause/Reprendre (56 dp) et le bouton principal (72 dp : Démarrer, Nouveau parcours
  pendant le choix, Arrêter pendant l'enregistrement) ; pendant le choix, Annuler
  (48 dp) et Reprendre une trace (56 dp) au-dessus. **Ne pas revenir à la carte
  géante ni au bouton centré de la maquette.** Quand la hauteur manque, ou en paysage,
  la colonne se dédouble ou se pose à côté du dock (voir « Fenêtre basse »).
- **Alertes de signal GPS : déployées depuis le point du GPS.** À la demande de
  l'auteur, l'alerte « Signal GPS trouvé / perdu » naît du petit point d'état de la
  carte de statistiques, grandit en cercle jusqu'à couvrir le bloc, puis s'y replie
  (`circularReveal` dans `MapTab`, un découpage au dessin). L'alerte ne porte pas
  d'ombre : rien à trancher (voir « L'ombre tranchée »).
- **Point de position : bleu**, pas la couleur du thème (`POSITION_DOT_BLUE` dans
  `MapViewContainer`, #1A73E8 — le bleu de Google Maps d'avant la refonte). Demandé
  par l'auteur : c'est ce que l'œil cherche d'abord sur la carte. Les repères de
  départ et d'arrivée, eux, restent aux couleurs du thème.
- **Tracés masqués** : « Laisser masqués » remplace « Masquer les tracés » dans le bandeau
  des tracés masqués — les tracés le sont déjà, le bouton range seulement le bandeau.

**Nouveautés de la maquette déjà faites** : profil d'altitude dans la fiche détail,
accueil en trois pages, dates dans le journal des nouveautés (dates de publication
GitHub, champ `date` de `Release`), prochaine bascule jour/nuit sous « Lever et
coucher du soleil ». **Faites dans la 2.6.5** : la pastille « Nouveau » sur un parcours importé pas encore
ouvert (`TrackViewModel.newTrackIds`, `pref_new_track_ids`, `NewTag` ; elle disparaît à
l'ouverture de la fiche) et le bouton « Pause » / « Reprendre » de la notification
d'enregistrement (`TrackingService.buildNotification`, `ACTION_PAUSE` / `ACTION_RESUME`).
**Les autres idées de la maquette sont abandonnées**, à la demande de l'auteur : aperçu
des morceaux avant un découpage, date d'une mise à jour ignorée, badge « SIMULATION »,
cône de cap sous le point de position. Ne pas les reproposer. L'icône d'application de la
maquette est écartée : l'icône actuelle reste (voir « Écran de démarrage animé »).

**Polices** : Bricolage Grotesque (titres, chiffres) et Figtree (interface), fichiers
variables officiels de Google Fonts dans `res/font`, licence SIL OFL 1.1 (textes dans
`licenses/`). Bricolage est utilisée avec ses axes de largeur et de taille optique,
qu'Android n'applique qu'à partir de l'API 26 : sur Android 7, la police s'affiche
dans son instance par défaut, ni resserrée ni graissée.

**Regarder les pixels sans téléphone.** Lancer les tests avec
`-Proborazzi.test.record=true` (dans la session, depuis la suppression de
`debug-apk.yml`) : les images sont écrites dans `app/src/test/screenshots/refonte/`,
à ne pas verser au dépôt. `ScreensScreenshotTest` peuple une base en mémoire comme la
maquette et photographie chaque écran et ses états principaux (feuilles et dialogues
compris, par `captureScreenRoboImage`). Robolectric y dessine l'interface Compose
réelle — polices, couleurs, mise en page — de quoi la confronter à la maquette avant
même d'installer l'APK. C'est l'application directe de la leçon de « L'ombre
tranchée » : regarder avant de raisonner. Limites : pas de tuiles de carte (pas de
réseau) et ombres peu fidèles.

## Fenêtre basse : écran partagé et paysage

Rapporté par l'auteur après la 2.6, captures d'un écran partagé à l'appui (environ
411 × 413 dp) : les boutons de l'onglet Carte montaient sur la carte de statistiques, le
bouton d'import de l'historique couvrait le premier parcours, menu ⋮ compris, l'écran
vide de l'historique s'écrasait (sa colonne, plus haute que sa place, réduisait titre,
phrase et bouton à une hauteur nulle ; seul le halo restait, posé sur les catégories),
la carte « Sans localisation » passait sous le dock avec son bouton, et la fin des
feuilles était hors d'atteinte (« Apparence du tracé » : l'épaisseur et « Appliquer »).
Un téléphone en paysage (914 × 411 dp) avait les mêmes défauts. Corrigé à sa demande,
**sans rien changer sur un téléphone en portrait** (captures Pixel 8 comparées au pixel
près, avant et après). Il a refusé de rapprocher le dock du bas dans une fenêtre basse :
**le dock garde sa marge de 28 dp, ne pas le reproposer.**

- **Les feuilles défilent** (`MpSheet`, `scrollable = true` par défaut). Une feuille qui
  porte déjà sa liste défilante et un bouton fixe en bas (`TrackPickerSheet`,
  `ResumeTrackPickerSheet`) passe `scrollable = false` : une liste sans borne qui défile
  dans une colonne qui défile fait planter Compose ; une liste bornée
  (`heightIn(max = …)`) peut rester dans une feuille qui défile.
- **Carte** : `MapButtonsLayout` (`MapTab`) pose les boutons de bas en haut,
  en colonnes de droite à gauche, jamais au-dessus du bas de la carte de statistiques ni
  du bandeau des tracés masqués (`onZoomBannerBottom` de `MapViewContainer`). Le bouton
  principal reste en bas à droite, toutes les tailles restent celles d'avant ; sur un
  téléphone en portrait, une seule colonne, comme avant. Le bouton du bas de chaque
  colonne est centré sur la ligne du bouton principal — pour le groupe des outils de la
  carte, **sa flèche** (`MAP_TOOLS_ID`) : le groupe réserve au-dessus d'elle la place de
  la loupe (déplier ne change ni les colonnes ni la flèche sous le doigt), et centré en
  entier il faisait descendre la flèche sur le dock.
- **À côté du dock quand la largeur le permet** (paysage, tablette), à la demande de
  l'auteur : les boutons de l'onglet Carte et le bouton d'import se posent à droite du dock,
  centrés sur lui. `FloatingDock.kt` expose `DockWidth` (306 dp), `DockHeight`,
  `DockBottomMargin` et `spaceBesideDock`. La place se compte entre les barres de
  navigation, comme le dock ; pour l'import, le trou de l'appareil photo de ce côté
  compte aussi (`importRoomBesideDock`), et son libellé est mesuré à la taille de police
  du téléphone (`importFabWidth`).
- **« Sans localisation »** : la carte défile et peut remonter au-dessus du dock ; sous
  700 dp de haut (`PERMISSION_CARD_ROOMY_HEIGHT`), elle remonte et réduit son dessin.
- **Historique sous 600 dp de haut** (`SHORT_HISTORY_HEIGHT`) : l'en-tête (titre,
  catégories, rangée de la sélection) défile avec la liste, dont il est le premier
  élément (clé `entete`). La marge de 16 dp est donc celle de chaque carte
  (`StaggeredHistoryCard`), plus celle de la liste. L'import y devient une pastille ronde
  de 48 dp dans le titre (`ImportPill` : anneau et pourcentage pendant un import), sauf
  s'il tient à côté du dock (`ImportPlace`). La barre de la sélection s'y pose en haut, sur
  le titre qui s'agrandit pour elle (`SlideUpPresence(fromTop = true)`), au lieu de couvrir
  la rangée de la sélection et le premier parcours.
- **L'écran vide n'est montré en grand que s'il tient**, halo compris
  (`fullEmptyStateHeight` mesure le titre et la phrase) ; sinon `CompactEmptyState` :
  forme de 56 dp sans halo, titre à côté, phrase, bouton. Dans 411 × 413 dp, le bouton
  tient au-dessus du dock. Vaut aussi pour un petit téléphone en portrait.
- **Les côtés de l'écran** : en paysage, la barre de navigation à trois boutons et le
  trou de l'appareil photo se mettent sur le côté ; l'historique s'en écarte
  (`SideInsets`). Les autres onglets ne le font pas encore.
- **La fiche d'un parcours**, corrigée seulement avec « Tablettes et pliants » : en écran
  partagé, sa carte de 340 dp repoussait tout le tiroir des chiffres sous les boutons ;
  en paysage, elle se met désormais à côté des chiffres.

`FenetreBasseTest` verrouille : onze tests en écran partagé et en paysage, dont dix
échouent sur le code d'avant (celui de la fiche, sur le code d'avant « Tablettes et
pliants ») ; le onzième vérifie qu'un Pixel 8 en portrait garde la disposition d'avant. **Deux pièges de mesure** : l'étiquette `bottom_nav_bar` est posée
sous la marge intérieure de 8 dp du dock (le test l'élargit), et `boundsInRoot` rogne un
élément à ses parents — l'écran vide écrasé y paraissait en place ; le test mesure
`positionInRoot` et la taille.

**Photographier ces tailles** : remplacer le temps d'un essai les `qualifiers` de
`ScreensScreenshotTest` par `w411dp-h413dp-normal-notlong-notround-any-port-420dpi-keyshidden-nonav`
(écran partagé) ou `w914dp-h411dp-normal-long-notround-any-land-420dpi-keyshidden-nonav`
(paysage). Cinq ou six de ses tests échouent alors sans qu'il y ait de défaut : ils
touchent un élément caché derrière le dock à cette taille (outils, troisième parcours).

## Tablettes et pliants

Demandé par l'auteur après la 2.6 : « travailler l'interface aux tablettes, mais aussi aux
téléphones pliants (Galaxy Fold et Fold Ultra, mais aussi les Flip) ». L'application a
d'abord été photographiée sur sept profils — écran extérieur du Fold (344 × 882 dp), Fold
ouvert (690 × 829 dp) et ouvert à l'horizontale (829 × 690 dp), couvercle du Flip
(360 × 374 dp) et Flip ouvert (411 × 1006 dp), tablette (800 × 1280 dp) dans les deux
sens — et recréée en plein usage : sept défauts, tous corrigés à sa demande. **Rien ne
change sur un téléphone en portrait** (captures Pixel 8 comparées au pixel près, avant et
après). Pas proposé : une barre de navigation latérale à la place du dock sur grand écran.
**Le dock reste**, mêmes tailles et même marge partout.

1. **Plier, déplier, partager l'écran ne recrée plus l'activité.** Passer de l'écran
   extérieur du Fold à l'écran intérieur change la taille **et la plus petite largeur** de
   l'écran ; `configChanges` ne déclarait que `orientation|screenSize`, si bien qu'Android
   recréait l'activité : retour sur la carte, fiche et outil refermés, points posés sur
   la carte d'un outil perdus. `smallestScreenSize|screenLayout` s'y ajoutent, et Compose
   suit la nouvelle taille de lui-même. Pour les recréations qui restent (thème d'Android
   changé, processus tué en arrière-plan puis rouvert…), l'onglet, la fiche ouverte,
   l'outil ouvert et ses parcours choisis sont en `rememberSaveable` (`MainScreen`,
   `ToolsTab` ; `IdSetSaver` pour la sélection de la fusion). Ce qui est posé sur la carte
   d'un outil (bornes, points dessinés) n'y survit pas.
2. **Chiffres rognés dans les cartes de l'historique** sur l'écran extérieur du Fold : le
   dénivelé s'arrêtait à « 38 » pour « 386 m ». Distance, durée et dénivelé sont dans un
   `FlowRow` : ce qui ne tient pas passe à la ligne.
3. **« Reprendre la trace » coupé en « Reprendre la »** sur le couvercle du Flip et dans la
   fiche à deux colonnes : `BottomAction` mesure son libellé (`rememberTextMeasurer`) et
   prend son `shortText` (« Reprendre ») s'il ne tient pas. Un téléphone garde le libellé
   entier.
4. **Largeur de lecture** (`ui/component/AdaptiveLayout.kt`) : au-delà de 720 dp
   (`ReadableWidth`), historique, outils, réglages (« Nouveautés » et « À propos »
   compris) et accueil se resserrent au milieu — `Modifier.readableWidth()`, posé après le
   `verticalScroll` pour que la page défile sur toute la largeur ; la liste de
   l'historique par une marge (`readableInset`), son en-tête défilant avec elle. Le
   bandeau des statistiques de l'onglet Carte s'arrête à 600 dp (`StatsPanelMaxWidth`), le
   bandeau des tracés masqués aussi, aligné sous lui. Vaut pour une tablette, le Fold
   ouvert à l'horizontale et un téléphone couché (environ 900 dp) ; pas pour un téléphone
   en portrait ni pour le Fold ouvert à la verticale (690 dp).
5. **La fiche à l'horizontale** (`DetailView`, dès 600 dp de large et plus large que
   haute) : la carte à gauche sur toute la hauteur, le tiroir des chiffres à droite (45 %
   de la largeur, de 360 à 520 dp), qui la recouvre de 32 dp comme il la recouvre par le
   haut à la verticale, ses boutons en bas. Empilée, la carte prend 38 % de la hauteur, de
   340 à 520 dp (un téléphone garde ses 340 dp, une tablette à la verticale l'agrandit ;
   une fenêtre très basse la réduit, voir plus bas), et le tiroir se resserre à 720 dp. **La carte osmdroid est rognée à ses bords**
   (`clipToBounds` sur l'`AndroidView` de `MapViewContainer`) : elle dessine des tuiles
   entières, qui débordaient sous le dock sur la capture de la fiche à l'horizontale et
   sous la charnière en mode Flex.
6. **Liste et fiche côte à côte** (`MainScreen`, onglet Historique, écran d'au moins 840 dp
   de large et 600 dp de haut : une tablette à l'horizontale, pas un téléphone couché, trop
   bas) : la liste garde 400 dp (`HISTORY_PANE_WIDTH`), la fiche du parcours touché s'ouvre
   à droite dans un volet aux coins arrondis (`HistoryDetailPane`), sous la barre d'état et
   au-dessus du dock ; un autre parcours la remplace en fondu, et sans parcours le volet
   invite à en choisir un. Retour, ou la flèche de la fiche, referme le volet sans quitter
   l'historique. Ni transformation de la carte en fiche (`containerFor` reste nul), ni
   retour prédictif dans le volet. Tourner la tablette garde la fiche ouverte : en
   portrait, elle recouvre les onglets comme sur un téléphone. Une fiche ouverte ailleurs
   (outil, fin d'un enregistrement) recouvre toujours les onglets.
7. **Mode Flex** (Galaxy Flip ou Fold posé à moitié plié, charnière à l'horizontale) :
   l'onglet Carte met la carte sur la moitié haute, la carte de statistiques et les boutons sur
   la moitié basse, celle qu'on touche sans faire basculer l'écran. La posture vient de
   Jetpack WindowManager (`androidx.window` 1.5.1, `MainActivity.foldPostures` : un
   `FoldingFeature` à moitié plié et horizontal), publiée par `LocalFoldPosture`
   (`ui/component/FoldPosture.kt`) avec la charnière en pixels de la fenêtre, que
   `MapTab` ramène dans son propre repère. Seulement si la moitié haute fait au moins
   160 dp (`TABLETOP_MIN_MAP_HEIGHT`). Un téléphone ordinaire, ou un système sans les
   extensions de fenêtre, reste « à plat », sans erreur. Journal : étiquette « Pliant »
   (« Posé à moitié plié : charnière de … à … px », « À plat »). La fiche et les outils
   ne suivent pas la charnière. **Nouvelle dépendance, donc vérifiée** : ses empreintes
   sont dans `verification-metadata.xml`, recoupées avec celles de dl.google.com.

**Trouvé en vérifiant, hors des sept points : la fiche dans une fenêtre très basse.** Sur
le couvercle du Flip (282 dp de page au-dessus du dock), comme déjà en écran partagé, la
carte de 340 dp repoussait tout le tiroir des chiffres sous les boutons : la fiche ne
montrait que la carte et « Reprendre » / « Exporter », sans rien à faire défiler. La carte
cède désormais la place (`DRAWER_MIN_VISIBLE`) : le tiroir montre au moins 120 dp
au-dessus des boutons, la carte garde au moins 112 dp. Seule une page de moins de 516 dp
est concernée ; celle d'un téléphone actuel en portrait dépasse 600 dp.

`PliageTest` (4) et `TablettesPliantsTest` (9) verrouillent, avec le test de la fiche de
`FenetreBasseTest` ; tous échouent sur le code d'avant, sauf celui qui vérifie qu'un
téléphone garde « Reprendre la trace » entier.
Déplier se simule par `Robolectric.buildActivity`, `RuntimeEnvironment.setQualifiers` puis
`configurationChange()`, qui respecte les `configChanges` du manifeste ; une recréation
par `ActivityScenario.recreate()` ; la posture en fournissant
`LocalFoldPosture provides FoldPosture.Tabletop(…)`, sans l'outillage de test de
WindowManager. `ScreensScreenshotTest` photographie les volets de la tablette
(`tablette_deux_volets`), la fiche du Fold à l'horizontale (`detail_fold_horizontal`) et le
mode Flex du Flip (`carte_mode_flex`) et du Fold tenu à l'horizontale
(`carte_mode_flex_fold`), chacun avec son propre `@Config`.

**Photographier ces tailles**, comme pour la fenêtre basse, en remplaçant les `qualifiers`
de `ScreensScreenshotTest` : `w344dp-h882dp-normal-long-notround-any-port-420dpi-keyshidden-nonav`
(écran extérieur du Fold), `w690dp-h829dp-large-notlong-notround-any-port-420dpi-keyshidden-nonav`
(Fold ouvert ; `w829dp-h690dp-large-notlong-notround-any-land-…` à l'horizontale),
`w360dp-h374dp-normal-notlong-notround-any-port-xhdpi-keyshidden-nonav` (couvercle du Flip),
`w411dp-h1006dp-normal-long-notround-any-port-420dpi-keyshidden-nonav` (Flip ouvert),
`w800dp-h1280dp-xlarge-notlong-notround-any-port-xhdpi-keyshidden-nonav` (tablette ;
`w1280dp-h800dp-xlarge-notlong-notround-any-land-…` à l'horizontale). Comme en fenêtre
basse, quelques tests y échouent sans défaut : ils touchent un élément caché sous le dock
ou hors de l'écran (Fold à l'horizontale : la carte « Prolonger » du menu des outils ;
couvercle du Flip : « Nettoyer » et « Prolonger », le menu du troisième parcours, les
boutons de la feuille « Apparence du tracé »).

## La carte suit sans à-coups (après la 2.6)

Rapporté par le père de l'auteur : « quand il se déplace, la carte se déplace de façon
saccadée ; Waze, c'est fluide ». Filmé image par image avant toute correction, à 50 km/h au
zoom 17 (positions lues sur la carte et ses repères, voir plus bas) : quatre défauts qui
s'additionnaient.

1. **La carte avançait par bonds d'une seconde.** Chaque position relançait
   `controller.animateTo` : une animation d'osmdroid d'une seconde (`animationSpeedDefault`),
   avec l'interpolateur par défaut d'un `ValueAnimator` (accélère puis freine). Partie
   arrêtée, la carte s'arrêtait de nouveau juste avant la position suivante. Deux fois par
   position en enregistrement : la position, puis le même point écrit en base une image plus
   tard. Et osmdroid n'arrête pas l'animation en cours quand on en lance une autre (lu dans
   son code : il appelle `onAnimationCancel` sur le nouvel écouteur, l'ancien `ValueAnimator`
   continue) : les deux déplaçaient la carte à chaque image. Ce n'est pas un rejet silencieux
   de l'appel, comme le supposait la 0.11.
2. **Le point bleu sautait** d'environ 17 px à chaque position (34 px au zoom 18), puis la
   carte le rattrapait.
3. **Le mode Direction pivotait d'un bloc**, une dizaine de degrés une fois par seconde
   dans un virage (`map.mapOrientation` posé dans le bloc `update`).
4. **Chaque image de ces animations republiait la zone visible** (`onScroll` →
   `reportViewport`, 222 fois en 14 s) : le ViewModel relisait les tracés affichés toutes les
   demi-secondes (`sample`) et, pour un gros tracé (plus de 60 000 points, comme le KML Google
   Earth du père), la carte les reconstruisait à chaque fois sur le fil principal. Le filtre
   du sondage du suivi (`AUTO_FOLLOW_RELOAD_FRACTION`) était ainsi contourné. En plus, chaque
   position reconstruisait tous les calques, trace en direct recopiée en entier comprise (le
   défaut relevé dans « Rapidité et batterie de la 1.3 »).

**Le correctif** (`ui/component/PositionGlide.kt`, `glideFrame` dans `MapViewContainer`) :

- **Une boucle d'images** (`withFrameNanos`, réveillée par un canal à chaque position,
  endormie dès que plus rien ne bouge : pas d'horloge permanente) fait glisser **en ligne
  droite et à vitesse constante** la position affichée vers la dernière position reçue, en
  1,25 fois l'intervalle moyen entre deux positions (`GLIDE_STRETCH`). À allure régulière,
  chaque glissement relaie le précédent à la même vitesse, sans s'arrêter. Le point bleu (un
  seul `Marker`, gardé d'une reconstruction à l'autre) et, en mode focus, la caméra
  (`setExpectedCenter`) suivent cette position : le point reste au centre et la carte défile
  dessous. Le cap glisse de même, par l'arc le plus court. Prix : un peu plus d'une position
  de retard, qui ne se voit pas puisque carte et point bougent ensemble ; jamais plus loin
  que la dernière position reçue (rien n'est deviné, aucun dépassement à l'arrêt). Au-delà de
  300 m (tunnel, reprise), la position est posée sans glisser ; une position déjà atteinte
  (téléphone posé) n'anime rien.
- **La trace en direct s'arrête au point bleu** (`liveTrail`) : elle va jusqu'à
  l'avant-dernière position, et un bout (`liveTail`) la relie au point, image après image.
  Sans cela elle dépasserait le point de plusieurs dizaines de mètres en voiture. Pas de bout
  en pause ni juste après une reprise (`pausedSinceLastPoint` ; `MapTab` passe
  `isPaused`), ni vers un point qui ouvre un tronçon : la règle des tronçons est commune
  (`startsNewSegment`, aussi dans `buildSegmentsFromPoints`).
- **Une position ne reconstruit plus les calques.** La trace en direct reçoit ses nouveaux
  points au bout de sa dernière polyligne (`extendLiveTrail`, `Polyline.addPoint`) ; tout
  n'est refait que si la trace est remplacée, raccourcie ou restylée. Les repères ne
  recopient plus toute la trace en `GeoPoint` pour en lire les deux bouts.
- **Les déplacements du suivi ne republient plus la zone** (`programmaticMove`) : le sondage
  du suivi s'en charge quand on s'est assez déplacé, au changement de zoom ou après 30° de
  rotation (`AUTO_FOLLOW_RELOAD_TURN_DEGREES`). Un geste au doigt la republie toujours.
- **« Localiser »** : la caméra rejoint le point bleu en 500 ms (`CATCH_UP_NANOS`, accélère
  puis freine), puis s'y accroche ; au-delà de trois écrans, elle y saute. Le rattrapage est
  demandé dans le bloc `update`, dans la même image que l'activation du suivi : laissé à
  l'effet du recentrage, qui ne tourne qu'après, l'image d'entre-deux posait la caméra sur le
  point d'un coup (trouvé par le test). Toucher la carte coupe le suivi aussitôt
  (`MapState.following`), sans attendre la recomposition.
- **Plus aucun `animateTo` pendant le suivi** : il se battrait avec la boucle d'images. Les
  centrages initiaux, hors suivi, le gardent.

Mesuré après correction, même scène : point bleu à moins de 1 px du centre, rotation de
0,1° par image, aucune reconstruction des calques, zone publiée 0 à 2 fois au lieu de 222.
`SuiviCarteTest` (9) verrouille, dont six tests qui échouent sur le code d'avant ;
`PositionGlideTest` (8) le glissement lui-même. osmdroid pose la carte au pixel près : à
faible vitesse elle avance d'un pixel toutes les quelques images, régulièrement.

**Reste à voir sur le téléphone.** Une reconstruction des tracés affichés (14 à 29 ms sur
ordinateur pour 44 000 points, donc plusieurs fois plus sur un téléphone) a encore lieu
toutes les vingt à trente secondes en roulant, quand un gros tracé est à l'écran. Si ça
accroche encore, demander le journal de débogage (lignes « Carte : calques redessinés … » et
« Images ») avant de toucher au code ; la marche suivante serait de construire ces
polylignes hors du fil principal.

**Filmer le suivi en test** : `createAndroidComposeRule`, `waitForIdle` une fois la carte
posée, **puis seulement** `mainClock.autoAdvance = false`, `ShadowChoreographer.setPaused(true)`
et `setFrameDelay(16 ms)` : arrêter les images avant `setContent` bloque `waitForIdle` pour
toujours (la mise en page attend une image qui ne vient pas). Avancer ensuite
`mainClock.advanceTimeBy(16)` **et** `shadowOf(mainLooper).idleFor(16 ms)` à chaque image :
le premier fait tourner les effets et la boucle d'images de Compose, le second les animations
d'osmdroid (l'ancien suivi). `GraphicsMode.LEGACY` suffit pour lire positions et repères,
900 images en quelques secondes ; `NATIVE` et `decorView.draw(Canvas)` pour de vraies
images. Mesurer en coordonnées, pas en pixels de `toPixels` : la carte avance de moins d'un
pixel par image.

## Les traits droits du gros KML (2.7)

Rapporté par l'auteur, vidéo de son père à l'appui : sur « Mes traces » (1,55 million de
points, 607 tracés), au zoom fort, des traits verts droits traversaient les immeubles,
apparaissaient ou disparaissaient selon le zoom. Vu image par image : absents au zoom large,
ils naissaient en zoomant, toujours de la couleur du tracé voisin.

**La cause.** Au-delà de 60 000 points, `getDisplayPoints` réunit la silhouette (un point sur
`pointCount / 4 000`, soit environ 388 ici, plus les ruptures) et le détail de la zone
(l'écran élargi de 60 % de chaque côté). `buildSegmentsFromPoints` reliait tout ce qui se
suit par identifiant : là où le tracé sortait de la zone, son dernier point était relié au
point suivant de la silhouette, des centaines de points plus loin ; deux points de la
silhouette hors zone tiraient de même une corde à travers l'écran, là où le tracé ne passe
pas. Et un long segment dessiné dans Google Earth, qui traverse l'écran sans y poser un point,
n'était pas dessiné du tout (« ça disparaît »). La carte des outils (`getPickerPoints`) avait
déjà la parade ; pas la carte principale, ni celle de la fiche. Agrandir la marge
(`VIEWPORT_MARGIN`) éloignait les traits du bord sans les supprimer.

**Le correctif** (`TrackRepository.withRealLines`, appelé par `getDisplayPoints` dès que la
zone ne couvre pas l'essentiel du parcours) : entre deux points affichés non voisins, le trait
droit n'est gardé que s'il ne touche pas la zone et que rien n'y passe entre les deux (hors
écran, il garde le tracé continu pendant un glissement, avant le rechargement) ; deux points
de la zone à un pas de détail l'un de l'autre restent reliés (zone de plus de 40 000 points).
Sinon, les vrais points d'entre les deux sont relus là où le tracé peut toucher la zone, et
seuls leurs segments qui la touchent sont dessinés (géométrie en projection de Mercator,
`ZoneBox`, découpage de Liang et Barsky) : le vrai trait qui sort de la zone, le long segment
qui la traverse. Le dernier point du parcours est toujours ajouté (`TrackPointMeta.maxId`).
Les coupures sont posées sur des copies (`isDiscontinuous`), jamais en base.

- **Où relire** : `PointBuckets`, l'emprise de chaque tranche non vide de 32 identifiants
  (`TrackDao.getBucketBounds`), gardée jusqu'à la prochaine modification : 48 000 tranches,
  1,5 Mo pour 1,55 million de points. Un segment parti d'une tranche finit sur le premier
  point de la tranche non vide suivante : il tient dans l'union de leurs deux emprises. On ne
  relit que les tranches dont cette union touche la zone, quelques dizaines de points autour
  de chaque passage. **Tranche non vide suivante, et non k + 1** : un lot entier d'un autre
  parcours glissé entre deux points laissait des tranches vides, et le segment qui les enjambe
  était coupé en plein écran. **Seules les tranches non vides sont gardées** : leur nombre
  suit celui des points, pas l'écart des identifiants, qu'un parcours repris après des
  centaines de coupes porte à des centaines de millions (des tableaux pleins demandaient
  alors des centaines de Mo, donc un plantage).
- **Le calcul des emprises se fait en arrière-plan, un à la fois et bloc par bloc** (2 000
  tranches par lecture, trous d'identifiants sautés par `getNextPointId`). D'un seul coup, le
  regroupement de SQLite triait toute la trace en mémoire : environ 120 Mo pour 1,55 million
  de points, contre 19 Mo par blocs, à durée égale (mesuré sur une base de même taille hors
  téléphone, environ cinq fois la lecture de la silhouette). Il ne retarde pas l'apparition des
  tracés : en attendant, seuls les traits qui touchent la zone sont relus (au plus 2 000
  points chacun) ; une fois les emprises prêtes, `pointBoundsRevision` fait recharger la carte
  et la fiche (ajouté aux `combine` de `TrackViewModel`). Un échec est noté au journal et ne
  fait jamais planter. Une trace en cours d'enregistrement n'a pas d'emprises.
- **Bornes** : au plus 40 000 points relus et 800 lectures par rechargement ; au-delà, un trait
  qui touche la zone est coupé, un trait hors zone est gardé.
- **Identifiants qui sautent** : un import fait pendant un enregistrement entrecoupe les
  identifiants des deux parcours. Deux points relus successivement sont de vrais voisins, que
  leurs identifiants se suivent ou non ; la première version du correctif s'y trompait, et
  coupait de vrais segments.
- **Ce qui reste** : un vrai segment qui ne fait que frôler la zone dans sa marge, hors de
  l'écran, peut manquer ; il n'est pas visible.
- Journal : « Carte » (« trace #n : k traits droits coupés, m points relus » ; « emprises de
  n tranches calculées en t ms »).

`ZoneVisibleTest` (5) verrouille sur la géométrie elle-même : aucun trait dessiné qui touche la
zone sans relier deux vrais voisins, tout vrai segment qui touche l'écran dessiné — boucles
serrées, long segment seul, long segment au fond d'un virage, identifiants entrecoupés (un
point, cent cinquante, puis un trou de deux milliards), zone très dense. Quatre de ses tests
échouent sur le code d'avant (195 traits faux au premier). Le correctif a été relu deux fois
par des relecteurs indépendants, qui ont trouvé les deux pièges des identifiants et celui de
la mémoire.

## État actuel

- `assembleDebug` et `testDebugUnitTest` passent.
- 364 tests unitaires en 38 suites : `ScreensScreenshotTest` (50, captures seules —
  voir « Refonte de l'interface »), `InterfaceRegressionTest` (7), `FenetreBasseTest` (11),
  `PliageTest` (4), `TablettesPliantsTest` (9), `ExportSelectionTest` (13), `SuiviCarteTest` (9), `PositionGlideTest` (8), `ZoneVisibleTest` (5),
  `SplashScreenTest` (2), `Iso8601Test` (16), `UpdateManifestTest` (16),
  `CleanTrackTest` (15), `SplitTrackTest` (14), `CutPortionTest` (26), `ExtendTrackTest` (9), `TraceGuardTest` (8), `TrashTest` (12), `DebugLogTest` (5), `TouchLogTest` (2), `BearingTest` (10),
  `SolarTimesTest` (9), `KmlColorTest` (8), `AltitudeSmootherTest` (7), `KmlExportTest` (19), `KmlRoundTripTest` (8),
  `RecordingGuardsTest` (7), `KmlStyleTableTest` (8), `TrackSegmentsTest` (7),
  `CoordinateTokenizerTest` (6), `DarkTilesColorFilterTest` (6),
  `DesignSystemScreenshotTest` (6, captures seules), `ElevationAccumulatorTest` (6),
  `TunnelDetectorTest` (6), `MergeTracksTest` (5), `MigrationChainTest` (3), plus deux
  tests d'échafaudage hérités (`ExampleUnitTest`, `ExampleRobolectricTest`).
  **Chaque suite tourne dans sa propre JVM** (`forkEvery = 1`, `app/build.gradle.kts`) :
  `testDebugUnitTest` les lance toutes d'un coup, en 4 min 30 environ, exactement comme la
  publication. Avant, les suites partageaient une JVM et se gênaient. En local, conflit de
  bibliothèques natives (`FileSystemAlreadyExistsException` dans les suites de la base) ;
  sur le serveur, **la publication de la 2.6.1 a échoué** : `PliageTest` lance la vraie
  `MainActivity`, hors de l'environnement de test de Compose, et quand une suite d'un autre
  réglage de Robolectric (`RecordingGuardsTest`, SDK 36) passait entre elle et
  `ScreensScreenshotTest`, l'écran d'accueil ne devenait plus jamais inactif pour Compose
  (`AppNotIdleException` à son `setContent`, 60 s par capture). Trouvé en coupant par moitiés
  les suites qui la précèdent ; reproduit, puis corrigé, en lançant tout d'un coup en local.
  Ce décompte s'était mis à mentir : il annonçait 72 tests pour 11 suites alors que le
  dépôt en portait 80 pour 15, `KmlExportTest` n'y ayant jamais été ajouté. À tenir à
  jour en même temps que les tests eux-mêmes.
- Sous git depuis le premier commit de l'état `0.9.8-thierry`, branche `main`.

## Où en est le projet

### Ce qui est en place

- Le dépôt existe et il est **public** : `https://github.com/ToftMalone/Mes-parcours`,
  branche par défaut `main`. Sa visibilité n'est pas un détail — `update.json` est
  téléchargé sans jeton, et un dépôt privé répondait 404, ce qui rendait toute la
  recherche de mise à jour inopérante en silence.
- **Le trousseau de signature existe** et les quatre secrets du dépôt sont renseignés.
  `assembleRelease` produit donc un APK signé, en local comme en intégration continue.
- **La chaîne de publication sert à chaque version** depuis la `v0.9.9-thierry` :
  `update.json` répond à l'URL attendue, et une application installée détecte les
  versions suivantes toute seule.

### En attente d'une action de l'auteur

- Rien ne bloque plus la chaîne de publication.
- **La 1.0 est publiée**, sans attendre le mois de retours d'usage initialement
  prévu sur la 0.15 : l'auteur a tranché. Le découpage et les deux convertisseurs
  CSV (ajoutés en 0.14 et 0.15) avaient déjà été confirmés fonctionnels sur le
  terrain ; les versions suivantes (rognage, écran de bienvenue, notification de
  mise à jour en tâche de fond) partent directement en 1.0, sans un tour
  supplémentaire en version de développement.

### Relecture de la 2.0.3 : enregistrement, pause, import

Relecture « bugs, failles, choses non optimales », à la demande de l'auteur. Huit
points corrigés.
Journal des nouveautés volontairement réduit à « Correction de bugs » et
« Optimisation de l'utilisation de la batterie », à sa demande.

1. **Le parcours en cours ne se fusionne ni ne se supprime plus.** La fusion le
   proposait, l'historique et la fiche détail offraient « Supprimer » : la ligne
   disparaissait sous le service, qui continuait d'y écrire, et chaque point suivant
   était refusé en silence par la clé étrangère. `TrackRepository.isBeingRecorded`
   tranche ; `deleteTrack` renvoie false et `mergeAndSaveTracks` lève, en plus des
   écrans qui n'offrent plus l'action.
2. **La pause est mémorisée en base** (`Track.isPaused`, migration 9→10). Elle ne
   vivait que dans le service : un processus tué pendant une pause, ou un téléphone
   redémarré, reprenait l'enregistrement tout seul. `ACTION_RESTORE` (BootReceiver)
   et la relance `START_STICKY` relisent l'état en base ; une pause reçue par un
   service tout juste recréé (`hasSession` faux) est écrite sur le parcours resté
   ouvert, puis le service s'arrête. `persistPauseState` relit `isPaused` sous un
   verrou, pour qu'une écriture ancienne ne passe jamais après une plus récente.
3. **La vitesse moyenne se prolonge après une reprise** : `ResumeState` porte la
   somme et le nombre de vitesses retenues, que le service remettait à zéro.
4. **L'export ouvre la destination en mode « wt »** : en « w », certains
   fournisseurs de documents ne vident pas le fichier, et écraser un export plus
   long laissait sa fin derrière le nouveau contenu.
5. **Plus de reprise en arrière-plan sans l'autorisation « Toujours »**
   (`RecordingRecovery`). Depuis Android 14, `startForeground` d'un service de
   localisation lancé en arrière-plan lève une exception sans elle ; elle était
   attrapée, mais Android tuait ensuite l'application faute de premier plan. On
   prévient à la place par une notification, et le parcours attend en pause.
6. **Pause, reprise, arrêt et chronomètre passent tous par le thread principal**
   (`TrackingService.applyState`). Le chronomètre était démarré depuis le thread des
   points après la préparation d'une reprise : une pause demandée pendant cette
   préparation passait avant, et il tournait pendant la pause.
7. **En pause et application quittée, le GPS passe en mode économe** (précision
   réduite, une position toutes les dix secondes) au lieu de la pleine précision à
   1 Hz. Écran ouvert, la précision reste pleine pour le point bleu. L'alerte de
   perte de signal ignore désormais les pauses.
8. **L'import n'est plus une seule transaction**, qui verrouillait la base en
   écriture et figeait un enregistrement en cours jusqu'à la fin de l'import. Une
   transaction par lot ; la ligne réservée porte `startTime =
   Track.IMPORT_PLACEHOLDER_START_TIME`, qui la cache de l'historique, un échec la
   supprime, et `cleanupInterruptedImports` (au démarrage) rattrape celle d'un import
   tué avec l'application.

### Audit du 0.11.2

Une relecture complète du code a produit une liste de trente-deux points, dont
vingt-deux ont été traités dans cette version (voir le journal des nouveautés et
« Poids mort »). Les dix restants ont été écartés par l'auteur, sciemment :

- **La vue satellite passe par les serveurs de tuiles de Google** (`mt0-3.google.com`,
  `MapViewContainer`). La préférence porte encore le nom `usgs_sat`, hérité d'une
  imagerie publique qui n'est plus celle utilisée. Deux conséquences : c'est un usage
  hors conditions d'utilisation, coupable d'être coupé sans préavis, et la zone
  consultée part chez Google — ce que la promesse « rien ne quitte l'appareil » ne
  laisse pas attendre.
- Le cache de tuiles osmdroid est dans `externalCacheDir` : lisible par une autre
  application sur Android 9 et antérieur. **Corrigé après la 2.3.17** (stockage interne).
- Le filtre anti-dérive `dist > 1.0` écarte les intervalles de moins d'un mètre : à
  1 Hz, la marche lente (moins de 3,6 km/h) est structurellement sous-comptée.
- `FLAG_KEEP_SCREEN_ON` est posé sans condition dans `MainActivity` : l'écran ne
  s'éteint jamais tant que l'application est ouverte, même hors enregistrement.
  **Voulu, pas un défaut** — confirmé par l'auteur lors de la relecture batterie de
  la 1.2 : ne pas le limiter à l'enregistrement est un choix assumé, pas un oubli.
- L'export vers Téléchargements est inopérant sur Android 9 et antérieur :
  `MediaStoreExporter` emprunte alors le stockage public sans que
  `WRITE_EXTERNAL_STORAGE` soit déclarée. Échec silencieux.
- Le tracé en diagonale (voir ci-dessous) reste non corrigé, à la demande de l'auteur.

### Audit de sécurité d'avant la 1.0

Relecture complète orientée sécurité : manifeste, chaîne de mise à jour, import et
export, stockage, requêtes en base, workflows d'intégration continue. Neuf points
relevés, **six corrigés**, trois laissés tels quels et documentés ci-dessous.

Rien de grave n'a été trouvé, et l'essentiel était déjà en place — à ne pas défaire :
analyseur XML durci contre les entités (invariant 4), requêtes Room toutes
paramétrées, échappement XML à l'export, noms de fichiers d'export nettoyés, trafic
en clair refusé par défaut, `PendingIntent` tous immuables, service et FileProvider
non exportés, et des workflows qui passent leurs entrées par l'environnement plutôt
que de les interpoler dans un shell.

**Corrigés :**

1. **Les préférences partaient dans la sauvegarde cloud.** `backup_rules.xml` et
   `data_extraction_rules.xml` excluaient la base et le stockage externe, mais pas le
   domaine `sharedpref` — où `pref_last_lat` / `pref_last_lng` conservent la dernière
   position de carte affichée, réécrite à chaque déplacement, donc en pratique le
   domicile. Exclure l'historique sans exclure les préférences laissait partir le
   point le plus parlant de tous. Les deux fichiers excluent désormais `sharedpref`.
2. **L'APK de mise à jour était déposé sur le stockage externe.** L'empreinte est
   vérifiée pendant l'écriture, mais plusieurs secondes s'écoulent avant que
   l'utilisateur n'appuie sur « Installer » : sur Android 9 et antérieur, que l'on
   couvre encore, toute application ayant la permission de stockage pouvait remplacer
   le fichier dans cet intervalle. Android refuse bien un APK signé d'une autre clé
   **portant le même nom de paquet** — mais un APK au nom de paquet différent
   s'installerait, validé de confiance par un utilisateur en pleine mise à jour.
   `UpdateDownloader` écrit maintenant dans `filesDir`, inaccessible aux autres
   applications sur toutes les versions, et `file_paths.xml` expose ce chemin par
   `files-path` au lieu d'`external-files-path`.
3. **L'empreinte SHA-256 est devenue obligatoire.** Voir « Mise à jour de
   l'application » pour le raisonnement.
4. **L'adresse de l'APK est contrainte à GitHub**, et plus seulement à HTTPS. La
   vérification porte sur l'hôte analysé, jamais sur le texte de l'adresse :
   `https://github.com.exemple.test/` commence bien par « https://github.com ».
5. **La lecture du manifeste est bornée** à 65 536 caractères. Sans plafond, une
   réponse anormale faisait grossir la mémoire jusqu'au plantage, pour une requête
   que l'utilisateur n'a même pas demandée.
6. **Le journal de diagnostic d'`EnvironmentUtils` est gardé par `BuildConfig.DEBUG`.**
   Il détaillait la marque, le modèle et l'empreinte de l'appareil en version
   distribuée, où ils ne servent personne.

**Écartés, sciemment :**

- **Le récepteur de démarrage est exporté sans protection.** C'est obligatoire pour
  recevoir `BOOT_COMPLETED` ; on ne peut donc pas le fermer. Une application tierce
  peut lui adresser une intention explicite en imitant l'action, mais il ne fait
  quelque chose que s'il existe déjà un enregistrement interrompu à reprendre : ni
  fuite, ni démarrage d'enregistrement à froid.
- **Le cache de tuiles est dans `externalCacheDir`** — déjà relevé par l'audit du
  0.11.2. Lisible par une autre application sur Android 9 et antérieur, ce qui
  trahit les zones consultées. **Corrigé après la 2.3.17.**
- **La sauvegarde automatique écrit dans `Download/Mes parcours/`.** C'est la
  fonctionnalité voulue, pas un défaut ; sur Android 9 et antérieur, toute
  application ayant la permission de lecture accède donc à l'intégralité des
  trajets. Arbitrage entre des fichiers faciles à récupérer et des fichiers confinés.

Reste aussi la vue satellite servie par Google, déjà arbitrée dans l'audit du 0.11.2 :
c'est le seul endroit où la promesse « rien ne quitte l'appareil » est prise en défaut.

### Audit de sécurité de la 1.1

Seconde relecture orientée sécurité, à la demande de l'auteur. **Rien de grave :** le
durcissement d'avant la 1.0 tient, et l'essentiel de ce qui suit relève du garde-fou
plutôt que de la faille. Quatre points corrigés.

**Une supposition vérifiée plutôt que reconduite.** Le commentaire de `newSaxParser`
affirmait que le chemin GPX n'a rien à durcir, kXML2 ignorant la déclaration de type
de document. C'est exact, et la source d'AOSP le confirme : `readEntityDeclaration`
ne range une entité dans `documentEntities` que si `FEATURE_PROCESS_DOCDECL` est
actif — faux par défaut, jamais activé ici — et les entités externes sont mappées sur
la chaîne vide. Ni « billion laughs » ni XXE par le GPX. **Ne pas activer ce drapeau**,
c'est lui seul qui tient la garantie.

**Corrigés :**

1. **`parseGPX` accumulait le texte sans borne.** `textBuffer.append(parser.text)`
   n'avait aucun plafond et n'était vidé qu'au `START_TAG` suivant : un `<desc>` de
   plusieurs dizaines de mégaoctets était recopié entier. Le chemin KML, lui, borne
   chacun de ses tampons — c'était une asymétrie, pas un choix. Désormais tronqué à
   [MAX_GPX_TEXT_LENGTH], et lu par `getTextCharacters` plutôt que `parser.text`, qui
   fabriquait d'abord une copie complète. **Le tampon interne de kXML2 reste le
   plancher** : il accumule le nœud de texte quoi qu'on fasse, et seul un passage du
   GPX en SAX — comme le KML — le supprimerait. Le correctif divise la dépense par
   trois environ, il ne la borne pas.
2. **`MediaStoreExporter` n'assainissait pas le nom de fichier.** La branche Android 9
   et antérieur faisait `File(targetDir, fileName)` sans rien vérifier : un séparateur
   de chemin dans le nom sortait du dossier visé. Non exploitable en l'état — le seul
   appelant restant compose son nom à partir d'une date — mais le garde-fou qu'assurait
   `safeFileName` avait disparu avec le partage, et la conversion CSV, qui dérivait ce
   nom du fichier choisi, venait d'être retirée. `sanitizeFileName` le tient maintenant
   au seul endroit qui ouvre le fichier.
3. **Les APK de mise à jour partaient dans la sauvegarde.** Ni `backup_rules.xml` ni
   `data_extraction_rules.xml` n'excluaient le domaine `file`, et `clearDownloads`
   n'était appelé qu'à la découverte d'une version plus récente : une vingtaine de Mio
   restaient sur le disque entre deux publications, et dans la sauvegarde avec le
   reste. Pas un problème de confidentialité — un APK est public et retéléchargeable —
   mais de quoi épuiser le quota de sauvegarde et la faire échouer en silence. Le
   dossier est exclu des deux voies, et le ménage se fait à chaque lancement, sur
   `Dispatchers.IO` (il se faisait jusque-là sur le thread principal).
4. **Interpolation shell dans les workflows.** `${{ }}` est remplacé avant que le
   shell ne voie la ligne : `debug-apk.yml` et l'étape de publication de `release.yml`
   composaient ainsi des commandes à partir du `versionName`. Exploiter cela demande
   déjà un accès en écriture au dépôt, mais c'était la seule entorse à la règle que le
   reste des workflows applique. Toutes ces valeurs passent désormais par
   l'environnement.

**Relevés sans suite, faute d'enjeu réel :** `isMinifyEnabled = false` en release (pas
d'obfuscation, choix assumé) ; la base Room non chiffrée au repos, protégée par le bac
à sable et le chiffrement de l'appareil — SQLCipher n'aurait de sens que contre une
extraction physique sur appareil déverrouillé ; et le `versionName` du manifeste de
mise à jour, affiché sans borne de longueur, qui ne devient trompeur que si le compte
GitHub lui-même est compromis — cas où la clé de signature reste, elle, hors d'atteinte.

### Audit de sécurité de la 1.3

Troisième relecture orientée sécurité, à la demande de l'auteur : code de
l'application, workflows, historique git complet. **Rien de grave**, le durcissement
des deux audits précédents tient. Trois points corrigés, un laissé de côté par l'auteur, deux
relevés pour mémoire.

**Vérifié sain** : aucun secret dans l'historique git (aucun trousseau n'y a jamais
été versionné, `GEMINI_API_KEY` n'y a jamais porté de valeur réelle) ; requêtes Room
toutes statiques ou paramétrées ; seuls le lanceur et `BootReceiver` exportés, aucun
lien profond ; tout le trafic en HTTPS.

**Corrigés :**

1. **Les actions des workflows étaient désignées par étiquette** (`@v4`). Une
   étiquette se déplace : son auteur, ou qui lui vole son compte, peut la faire
   pointer sur un autre code — c'est arrivé en 2025 à `tj-actions/changed-files`.
   L'enjeu est la clé de signature : `setup-gradle` injecte son propre code dans le
   Gradle qui signe l'APK avec le mot de passe du trousseau, et qui détient la clé
   peut publier une mise à jour que l'application installera comme légitime. Toutes
   les actions sont désormais épinglées par identifiant de commit, la version lisible
   en commentaire ; les commits retenus sont ceux sur lesquels pointaient les
   étiquettes `v4` au moment du changement, le comportement est donc inchangé. La
   marche à suivre pour monter de version est en tête de chaque workflow. **Ne pas
   revenir à une étiquette.**
2. **L'APK de mise à jour pouvait venir de n'importe quel dépôt GitHub, et n'importe
   quel paquet était présenté à l'installateur.** Deux manques qui se cumulaient.
   `isTrustedApkUrl` ne regardait que l'hôte, or n'importe qui peut publier un APK
   sur `github.com` ; il contraint maintenant le chemin au préfixe des publications
   de ce dépôt. Et l'empreinte SHA-256, qui vient du même `update.json` que
   l'adresse, écarte un fichier abîmé mais pas un fichier substitué : ce qui protège,
   c'est la signature, qu'Android n'oppose qu'**à un même nom de paquet**. Un APK au
   nom différent s'installait comme une seconde application, validée de confiance par
   un utilisateur en pleine mise à jour. `UpdateDownloader.isExpectedApk` exige donc
   le nom de paquet de la release (`BuildConfig.UPDATE_PACKAGE_NAME`, qui reste
   celui de la release dans le build de debug) et le `versionCode` annoncé.
   Le certificat n'est volontairement **pas** comparé par l'application : une fois le
   nom de paquet garanti, Android le fait lui-même, et le refaire exposait au risque
   — invérifiable sans appareil — qu'une version d'Android ne rende pas la signature
   d'une archive non installée, ce qui ferait refuser toutes les mises à jour.
   Ces contrôles ne protègent que les versions qui les portent : la 1.3 déjà
   installée accepte encore l'ancienne règle jusqu'à sa mise à jour.
3. **Le découpeur des `<coordinates>` KML accumulait sans borne.** Le jeton en cours
   grandissait jusqu'au prochain blanc : un bloc de plusieurs centaines de
   mégaoctets sans espace saturait la mémoire, dès la première lecture (celle qui
   relève les styles). C'était l'asymétrie qu'avait corrigée l'audit de la 1.1 pour
   le texte GPX, restée ouverte ici. Le jeton est plafonné
   (`MAX_COORDINATE_TOKEN_LENGTH`, 128 caractères, là où un point réel en fait
   quelques dizaines) et, s'il déborde, **écarté plutôt que tronqué** : un point
   coupé serait lu comme un autre point, ailleurs. `CoordinateTokenizerTest` verrouille
   les deux côtés de la borne. Le plancher restant est celui d'Expat, qui garde en
   mémoire une balise ouvrante entière avec ses attributs — comme kXML2 pour le GPX.

**Non retenu par l'auteur à l'époque, corrigé après l'audit de la 2.4**
(`isValidCoordinate`, `saneAltitude` : le point impossible est écarté, le reste du
fichier importé) **:** l'import acceptait `NaN`, `Infinity` et des coordonnées hors
plage — `toDoubleOrNull` de Kotlin reconnaît ces deux mots, vérifié. Une latitude
`NaN` fait échouer l'import (SQLite l'écrit `NULL` dans une colonne `NOT NULL`) ;
`Infinity` ou une latitude de 1000 passent, et donnent des statistiques absurdes, voire
une carte qui déraille. Un fichier piégé ne nuit donc qu'à son propre import.

**Relevés pour mémoire :**

- Un APK de debug est débogable : avec le débogage USB activé, `run-as` lit sa base.
  À réserver aux essais ; la release pour l'usage quotidien. (Celui qui était versé
  sur `main` a été retiré après l'audit de la 2.4.)
- ~~`gradle-wrapper.properties` ne porte pas de `distributionSha256Sum`~~ : corrigé
  après la 2.3.17 (voir « Relecture « failles et bugs » d'après la 2.3.17 »).

### Relecture « bugs et failles » de la 2.3.15

À la demande de l'auteur. Quatre points corrigés :

1. **Le journal de débogage partait dans la sauvegarde Google.** `files/logs` et
   `files/log_export` (positions, gestes) n'étaient exclus ni de `backup_rules.xml` ni de
   `data_extraction_rules.xml`, ajoutés en 2.3.12 sans que ces règles suivent. Exclus
   désormais des deux voies, cloud et transfert d'appareil. **Toute donnée nouvelle
   écrite sous `filesDir` doit y être examinée.**
2. **Une traduction anglais / allemand était arrivée par erreur dans les 2.3.14 et
   2.3.15** (`values-en`, `values-de`, `util/AppLocale`, `locales_config.xml`) : des
   fichiers présents dans le dossier de travail, embarqués par un `git add -A` dans un
   commit sans rapport. Retirée, à la demande de l'auteur (voir « Langue »). **Vérifier
   `git status` avant chaque commit, ne jamais verser à l'aveugle.**
3. **Restaurer une trace en cours d'effacement** la faisait revenir dans l'historique
   pendant que ses points partaient : `restoreFromTrash` ne vise plus que `deletedAt > 0`.
4. `checkForAndRestoreActiveTrack` relisait `_currentTrackId` après l'avoir testé, avec
   un `!!` qu'un arrêt sur un autre fil pouvait faire planter.

### Relecture « failles et bugs » d'après la 2.3.17

À la demande de l'auteur (« trouver 10 failles de sécurité et plusieurs bugs »). Dix
failles relevées, dont huit nouvelles, toutes corrigées (les 8, 9 et 10 dans un
second temps, à la demande de l'auteur). Quatre bugs, tous corrigés.

**Failles corrigées :**

1. **Table des styles KML sans borne** (`KmlStyleTable`) : un fichier piégé de
   millions de `<Style id="…">` saturait la mémoire dès la première lecture. Plafond
   de 10 000 styles, identifiants de plus de 256 caractères écartés.
2. **Dossiers KML imbriqués sans borne** : le chemin des dossiers est recopié dans
   chaque tracé (`folderPath`) ; des dizaines de milliers de dossiers imbriqués
   faisaient écrire des mégaoctets par tracé, jusqu'à remplir le téléphone. Au-delà de
   `MAX_KML_DEPTH` (64) niveaux de balises, l'import est refusé.
3. **Téléchargement de mise à jour sans borne de taille** (`UpdateDownloader`) :
   l'empreinte n'étant vérifiée qu'à la fin, tout ce qu'envoyait le serveur était
   d'abord écrit. Refus au-delà de 200 Mo, et si la place libre restante tomberait
   sous 100 Mo.
4. **Le jeton GitHub (droit d'écriture) restait dans `.git/config`** pendant tout le
   travail de publication, lisible par les tests, Gradle et ses extensions, à côté de
   la clé de signature. `persist-credentials: false` sur `actions/checkout`.
5. **Le journal notait le texte tapé** dans les champs (`TouchLog` : lieu cherché,
   nom saisi). Seule la longueur est notée désormais.
6. **Sauvegardes visibles à moitié écrites** (`MediaStoreExporter`) : sans
   `IS_PENDING`, un fichier en cours d'écriture était visible des autres applications,
   et un échec laissait dans Téléchargements un fichier tronqué au nom d'une
   sauvegarde normale. Fichier caché pendant l'écriture, effacé en cas d'échec.
7. **Export XML cassable par un nom** : voir le bug 3 ci-dessous, qui est aussi un
   moyen de rendre une sauvegarde illisible.

**Corrigées dans un second temps :**

8. **Le workflow de publication avait `contents: write` du début à la fin**, tests
   compris. `release.yml` est désormais coupé en deux travaux : `compiler` (lecture
   seule : tests, compilation signée, `update.json`, transmis par un artefact) et
   `publier` (écriture, aucun code du dépôt exécuté : il récupère l'artefact et appelle
   `gh release create`, avec `GH_REPO` faute de dépôt cloné). Une dépendance
   compromise n'a donc plus qu'un jeton en lecture, et ne peut plus remplacer
   `update.json`. **Non essayé avant la première publication qui l'emprunte** : une
   publication ne se simule pas. Si elle échoue au travail `publier`, l'APK est intact
   dans l'artefact, et relancer ce seul travail suffit.

9. **Vérification des dépendances Gradle** (`gradle/verification-metadata.xml`) :
   l'empreinte SHA-256 de chaque bibliothèque, extension et outil d'Android, que
   Gradle exige désormais — une archive altérée sur Maven ne s'exécute plus dans le
   travail qui détient la clé de signature. Vérifié : une empreinte faussée fait
   échouer la compilation. **Toute dépendance ajoutée ou montée de version impose de
   régénérer ce fichier** (mode d'emploi en tête du fichier), sinon « Dependency
   verification failed ». Sources et javadoc sont exemptées (téléchargées par l'IDE,
   jamais exécutées). Si Android Studio refuse de synchroniser sur un poste, c'est
   qu'il résout une configuration que la session n'a pas vue : régénérer depuis ce
   poste, relire le diff, verser.
10. Les deux points laissés ouverts par les audits précédents :
    `distributionSha256Sum` dans `gradle-wrapper.properties` (empreinte officielle de
    services.gradle.org, vérifiée par un téléchargement à neuf ; à changer avec
    `distributionUrl`), et **le cache de tuiles passé dans le stockage interne**
    (`OsmConfig.tileCacheDir`, `cacheDir/osmdroid`), l'ancien dossier externe étant
    effacé au démarrage, hors du fil principal. Les tuiles déjà gardées sont donc
    retéléchargées une fois.

**Bugs corrigés :**

1. **La distance était comptée en double** quand Android livrait plusieurs positions
   d'un coup (le défaut « `insertPoint` suspend » relevé à la 2.0.3) : l'écriture en
   base suspendait la coroutine, la position suivante lisait encore l'ancienne
   `lastLocation` et comptait A→B puis A→C. `lastLocation` est désormais avancée
   **avant** `insertPoint`. Non couvert par un test : `TrackingService` ne tourne pas
   sous Robolectric.
2. **Le GPX exporté écrivait « 5.0E-4 »** sous le millième (latitude, longitude,
   altitude, vitesse), que le schéma GPX refuse : tout point à moins de 70 m du méridien
   de Greenwich, qui traverse la France, rendait le fichier illisible ailleurs. Même
   écriture que le KML (`Exporter.coordinate`).
3. **Un caractère interdit par XML dans un nom** (caractère de contrôle collé au
   renommage, moitié de paire de substitution) rendait tout le fichier exporté
   illisible. `escapeXml` les retire.
4. **Une sauvegarde automatique interrompue** laissait un fichier tronqué (faille 6).

`KmlExportTest`, `KmlStyleTableTest` et `KmlRoundTripTest` verrouillent les points 1, 2,
et les bugs 2 et 3.

### Failles de l'application elle-même, après la 2.3.17

À la demande de l'auteur, une passe limitée au code de l'application (pas au dépôt ni
à la publication). Trois corrigées, trois relevées et laissées en l'état.

**Corrigées :**

1. **Fausses lignes dans le journal de débogage.** Le journal mêle des textes venus de
   dehors (nom d'un fichier importé, intention reçue par `BootReceiver`). Un retour à la
   ligne y fabriquait une ligne complète — une fausse « PLANTAGE », datée et étiquetée
   comme les vraies — alors que c'est sur ce journal que se fonde le diagnostic.
   `DebugLog.oneLine` tient chaque message sur une ligne (« ⏎ » pour un retour, « � »
   pour un autre caractère de contrôle) et le borne à 8 000 caractères.
2. **Le journal remplissable par une autre application.** `BootReceiver`, exporté par
   nécessité, notait toute intention reçue avant d'en vérifier l'action : n'importe
   quelle application pouvait l'appeler en boucle et chasser l'historique réel des
   50 Mo. Seules les deux actions protégées, que le système seul peut émettre, sont
   notées.
3. **Nom de fichier importé sans borne ni filtre.** Le nom vient du fournisseur de
   documents, qui peut en proposer un de plusieurs mégaoctets, recopié en base et
   affiché partout ; les caractères d'inversion du sens d'écriture (U+202E…) faisaient
   lire à l'écran autre chose que le nom réel, jusque dans « Supprimer « … » ? ».
   `cleanImportedName` (nom du fichier et `<name>` du GPX ou du KML) : une ligne,
   sans contrôle ni inversion, 512 caractères au plus. Les noms des tracés et dossiers
   KML ne passent pas par là : ils ressortent à l'export tels qu'ils sont entrés.

`DebugLogTest` et `KmlRoundTripTest` verrouillent.

4. **Une mise à jour pouvait installer l'application de n'importe qui** sur un
   téléphone sans la release (un APK de debug seul). Android ne compare la signature
   qu'à celle d'une application déjà en place : faute de release, l'APK téléchargé
   s'installait comme application neuve, signé de n'importe quelle clé. Il suffisait
   donc de prendre la main sur le compte GitHub — **sans voler la clé de signature** —
   pour faire installer son application à la place de « Mes parcours ».
   `UpdateDownloader.isExpectedApk` exige désormais que la release soit installée
   (`<queries>` sur `updatePackageName` pour qu'un APK de debug la voie). Sur un
   téléphone qui n'a que le debug, la mise à jour est refusée après téléchargement.

**Le vrai chemin de piratage, hors du code : le compte GitHub.** Qui le tient peut
pousser un workflow qui lit les secrets de signature, signer sa propre application et
la publier comme mise à jour : le téléphone la proposerait, Android l'accepterait (même
clé), et elle hériterait de tout, localisation « Toujours » comprise. Aucune ligne de
l'application ne peut l'empêcher. Défenses, par ordre d'efficacité : double
authentification (clé physique ou application, pas de SMS) sur le compte GitHub ;
secrets de signature déplacés dans un environnement GitHub protégé (approbation
obligatoire, publication limitée à `main` et aux tags `v*`) — ce qui arrête aussi un
workflow poussé par erreur ou par une session d'assistant détournée, pas un voleur du
compte ; en dernier recours, une seconde signature d'`update.json` par une clé gardée
hors de GitHub, que l'application vérifierait — au prix d'une étape manuelle à chaque
publication.

**Relevées, laissées en l'état** (refusées par l'auteur) :

- **Détournement de toucher (« tapjacking »), Android 7 à 11.** Une application qui
  dessine par-dessus les autres peut faire appuyer sur « Vider la corbeille » ou
  « Installer » en croyant appuyer sur autre chose ; Android 12 et suivants bloquent
  cela d'eux-mêmes. Le remède, `filterTouchesWhenObscured`, refuse aussi tout appui
  quand un filtre d'écran, une bulle de discussion ou un outil d'accessibilité est
  affiché : l'application deviendrait inutilisable pour qui en a un. À ne poser, si
  l'auteur le veut, que sur les boutons irréversibles.
- **Notification d'enregistrement visible sur l'écran verrouillé** (`VISIBILITY_PUBLIC`)
  : distance et durée, pas de position. Pratique en marche ; dit seulement à qui tient
  le téléphone verrouillé qu'un enregistrement est en cours.
- **Pas de `FLAG_SECURE`** : la carte (et donc le domicile) apparaît dans l'aperçu des
  applications récentes et sur les captures d'écran. Le poser interdirait aussi les
  captures dont l'auteur et son père se servent pour signaler les défauts.

### Audit de la 2.4

À la demande de l'auteur (« failles de sécurité, bugs ou autre »), sur le code ajouté
depuis la relecture d'après la 2.3.17 puis sur le manifeste, les règles de sauvegarde,
la mise à jour, la publication et le dépôt. **Rien qui permette de pirater le
téléphone** ; les surfaces déjà durcies tiennent (aucun composant exporté de plus,
`PendingIntent` immuables, aucun secret versionné, pas de SQL composé). Quatre défauts
corrigés, trois relevés.

**Corrigés :**

1. **Faux « Fil principal : BLOQUÉ » dans le journal** (introduit en 2.4). Le chien de
   garde mesure en `uptimeMillis`, qui continue de courir quand Android gèle le
   processus en arrière-plan : à chaque dégel, il notait un blocage de plusieurs
   minutes qui n'avait jamais eu lieu. Il ignore désormais un tour où sa propre pause a
   duré bien plus que demandé. **Dans un journal de la 2.4, un « BLOQUÉ » dont la pile
   est au repos (`nativePollOnce`) juste après un retour au premier plan est ce faux
   positif.**
2. **Amplification à l'import d'un KML** : la borne de profondeur (64) limitait la
   taille du chemin de dossiers recopié dans chaque tracé, pas le nombre de tracés — un
   fichier de 60 Mo en écrivait encore des dizaines de gigaoctets. Cumul des noms et
   chemins borné à `MAX_PLACEMARK_META_CHARS` (32 millions de caractères), import refusé
   au-delà. `KmlRoundTripTest` verrouille.
3. **Deux imports en même temps** : le bouton flottant était désactivé pendant un
   import, pas celui de l'état vide de l'onglet « Importés » — vide, justement, tant que
   l'import n'a pas fini.
4. Le journal d'un téléchargement de mise à jour incomplet annonçait toujours
   « 0 octets » (taille lue après l'effacement du fichier).

**Relevés, à trancher par l'auteur :**

- **Les épingles et les polygones de Google Earth sont importés comme des tracés.** Tout
  `<coordinates>` d'un `<Placemark>` est pris : une épingle (`<Point>`) devient un
  tronçon d'un seul point, qui ressort à l'export en `<LineString>` d'une coordonnée —
  ni épingle ni tracé ; un `<Polygon>` devient une ligne. Les garder tels quels
  demanderait de retenir le type de géométrie par tracé (migration) ; les ignorer les
  ferait disparaître du fichier réexporté, comme les images superposées. **Laissé tel quel, choix de l'auteur** (« ne rien changer ») :
  ne pas le reproposer sans signalement de son père.
- **`main` n'a aucune règle de protection visible** (aucun « ruleset »), et tout ce qui
  peut y pousser peut déclencher `release.yml`, donc publier une mise à jour signée —
  une session d'assistant comprise. C'est le chemin déjà décrit (« le compte GitHub ») ;
  l'environnement protégé avec approbation reste la parade. **Laissé tel quel, choix de
  l'auteur** (« actuellement je m'en fous, ça reste comme ça ») : ne pas le reproposer
  sans raison nouvelle.
- osmdroid, archivé par ses auteurs fin 2024, ne reçoit plus de correctifs. Le
  remplaçant naturel serait MapLibre Native ; chantier lourd (`MapViewContainer`,
  `PortionPickerMap`, filtre sombre, cache de tuiles), non décidé.

**Corrigés dans un second temps, à la demande de l'auteur :**

- Les deux APK de la 2.0.1 versés sous `app/build/outputs/apk/` (dont une **release
  signée**, sans les correctifs de sécurité faits depuis) sont retirés du dépôt.
- **Coordonnées impossibles à l'import** (`NaN`, `Infinity`, latitude hors de ±90,
  longitude hors de ±180) : le point est écarté, le reste importé ; une altitude
  illisible ou démesurée vaut zéro, une vitesse GPX non finie aussi. Le découpeur KML
  filtre lui-même, donc le comptage de la première lecture et l'écriture de la seconde
  écartent les mêmes points. `KmlRoundTripTest` verrouille (KML et GPX).

### Relecture « bugs, interface et animations » d'après la 2.5

À la demande de l'auteur (« refaire un tour pour détecter des bugs, ou des problèmes
d'interface et d'animation »). Chaque défaut a d'abord été **reproduit** (test jetable,
images extraites image par image avec l'horloge des tests arrêtée), puis corrigé, puis
vérifié de la même façon. Huit corrections ; `InterfaceRegressionTest` verrouille les
trois qui se testent (ses tests échouent sur l'ancien code).

1. **La fiche d'un parcours montrait d'abord le parcours regardé avant**, et sa carte
   restait centrée dessus. `selectedTrack` et `selectedTrackPoints` sont partagés par
   toutes les fiches. Une fiche quittée par le dock ne vidait pas la sélection : la
   suivante (ouverte depuis l'historique, un outil ou l'arrêt d'un enregistrement)
   lisait à sa première image le nom, les chiffres et les points de l'autre parcours —
   et sa carte, qui ne se centre qu'une fois, s'y centrait pour de bon. `DetailView` ne prend plus
   que ce qui concerne son `trackId` (`rememberShownFor`) et le garde en se refermant :
   elle glissait jusque-là en retombant sur le squelette de chargement, la sélection
   étant vidée au début de l'animation. Le dock vide aussi la sélection, comme le bouton
   retour.
2. **Revenir d'une fiche remettait l'historique à zéro** : catégorie « Enregistrés »,
   liste en haut. La fiche recouvre les onglets en les retirant de la composition, et
   `rememberSaveable` ne garde rien de ce qui en sort. `MainScreen` enveloppe les onglets
   dans un `SaveableStateHolder` (`tabStates`) : chaque onglet retrouve son état, au
   retour d'une fiche comme d'un autre onglet (catégorie et défilement de l'historique,
   défilement des réglages). Les outils, eux, se referment toujours.
3. **Les cartes de l'historique restaient invisibles après un défilement** : l'entrée
   échelonnée (`StaggeredHistoryCard`) se jouait à la première composition de chaque
   carte, donc aussi en défilant, avec un retard qui croît avec le rang — jusqu'à
   360 ms de liste vide, puis les cartes remontaient. Elle ne vaut plus que pour les
   cartes composées dans les deux premières images d'une liste ou d'une catégorie
   (`EntranceOrder`), rangées dans leur ordre d'arrivée.
4. **Un outil qui se refermait plongeait derrière le dock** : sa marge au-dessus du dock
   (`aboveDock`) était posée par `MainScreen` selon `toolOpen`, que l'outil ne signale
   qu'après coup ; elle disparaissait donc au début de l'animation de sortie, et le
   bouton d'action descendait de 92 dp pendant que l'outil glissait. Même défaut pour
   les pages « Nouveautés » et « À propos ». Chaque page porte désormais sa marge.
5. **Les messages masquaient les boutons** : dans l'historique, 168 dp (d'avant le dock)
   posaient le message sur le bouton d'import, dont seul le bas dépassait ; sur une fiche
   ou dans un outil, il cachait les boutons d'action. Placés au-dessus d'eux
   (`AppMessageHost`, `bottomPadding` de `MainScreen`).
6. **La loupe de la carte principale tranchait son ombre** en apparaissant
   (`AnimatedVisibility`, fondu et dépliement) : `PoppingRoundButton`, comme les autres
   boutons ronds qui apparaissent.
7. **Découper > Sur la carte annonçait des morceaux** : champ « Nom de base » et aperçu
   « nom (1) », « nom (2) »… alors que retirer une portion ne laisse qu'un parcours, qui
   porte ce nom tel quel. Libellé « Nom du résultat », sans aperçu, dans ce mode.
8. **Le profil d'altitude annonçait sa propre distance** au bout de son axe, mesurée sur
   les seuls points affichés et sans le filtrage des statistiques : la même fiche portait
   deux distances. L'axe finit sur celle du parcours (celle du profil pour un
   enregistrement en cours, dont la distance n'est écrite qu'à la fin).

**Relevés, laissés en l'état** (à trancher par l'auteur) :

- **Corrigés après la 2.6.3** : la fin d'un import n'ouvre plus la fiche si l'utilisateur
  a quitté l'historique entre-temps (`stillOnHistory`, `HistoryTab`) ; la fiche du
  parcours en cours d'enregistrement relit ses points toutes les 5 s
  (`TrackViewModel.liveDetailTick`, `LIVE_DETAIL_REFRESH_MS`).
- Le renommage et l'apparence réécrivent toute la ligne du parcours depuis la copie de
  l'écran. **L'œil, lui, est corrigé dans un second temps, à la demande de l'auteur** :
  deux appuis très rapprochés passaient la même copie, pas encore rafraîchie, et
  affichaient le parcours au lieu de le remettre comme avant. La base bascule elle-même
  la valeur qu'elle tient (`TrackDao.toggleShownOnMap`, `NOT isSelectedForMap`), sans
  réécrire le reste de la ligne. `InterfaceRegressionTest` verrouille.
- Dans les outils, avec d'autres traces en fond, `BackgroundTrack` (une data class qui
  porte une fonction) n'est jamais égal à lui-même d'une recomposition à l'autre : la
  carte de l'outil se redessine entièrement à chaque frappe dans le champ du nom. Sans
  effet visible mesuré.

### Audit batterie de la 1.2

Relecture ciblée consommation, à la demande de l'auteur. Deux points corrigés, un
écarté sciemment.

**Corrigés :**

1. **Une animation infinie tournait pour rien dans `MapViewContainer`.**
   `TrackHiddenPulse` (`pulseAlpha`) animait en boucle tant que la carte était
   composée — donc l'essentiel du temps où l'application est ouverte — pour une
   valeur qui n'était **lue nulle part**, ni dans ce fichier ni ailleurs. Une
   horloge d'animation active empêche le CPU de se reposer entre deux frames ; ici,
   pour rien. Supprimée avec ses imports devenus orphelins
   (`rememberInfiniteTransition`, `animateFloat`, `infiniteRepeatable`, `tween` non
   qualifié, `RepeatMode`, `LinearEasing`) — `Spring`/`spring` restent, utilisés par
   ailleurs dans le fichier.
2. **La notification d'enregistrement se réécrivait environ une fois par seconde**,
   y compris écran éteint. Le dédoublonnage par texte identique (voir « Notification
   en tâche de fond ») évitait déjà les doublons stricts, mais la durée affichée
   change chaque seconde : l'essentiel des appels à `notify()` passait quand même.
   `TrackingService.updateStatsNotification` consulte désormais
   `PowerManager.isInteractive` : écran allumé, comportement inchangé (dédoublonné
   par contenu) ; écran éteint, au plus un appel par minute
   (`SCREEN_OFF_NOTIFY_INTERVAL_MS`). Le retour à l'écran allumé republie
   **immédiatement**, sans attendre la fin de la fenêtre — vérifié par simulation
   (voir plus bas). `lastNotificationText` n'est délibérément pas mis à jour dans la
   branche bloquée : la comparaison de texte, bon marché, continue de s'exécuter à
   chaque tick ; seul l'appel à `notify()`, le coûteux, est retenu.
   **Après la 2.6.1, écran allumé aussi** : à la demande de l'auteur, la notification
   n'est plus republiée qu'une fois toutes les 15 secondes
   (`SCREEN_ON_NOTIFY_INTERVAL_MS`) ; la durée qu'elle affiche avance donc par pas de
   15 s. Une pause ou une reprise passe tout de suite (`force`).

**Écarté, sciemment :** `FLAG_KEEP_SCREEN_ON` posé sans condition dans
`MainActivity` (relevé par l'audit du 0.11.2). Confirmé par l'auteur : voulu, pas un
défaut — voir la note ajoutée directement dans cette section.

**Non vérifiable en session web** : les deux correctifs touchent respectivement
Compose (`MapViewContainer`) et un service Android (`TrackingService`), aucun des
deux testable par les suites unitaires existantes ni compilable sans SDK Android
disponible ici (voir « Commandes »). La logique de cadence de la notification a été
vérifiée séparément par une simulation Java indépendante d'Android (écran allumé :
comportement inchangé ; écran éteint dix minutes : au plus une poignée d'appels ;
retour à l'écran allumé : republication immédiate) — la transcription elle-même, pas
une preuve de compilation. Un APK debug reste la seule vérification qui vaille avant
publication.

### Rapidité et batterie de la 1.3 : le point bleu refabriqué à chaque point GPS

Relecture ciblée « rapidité et batterie », à la demande de l'auteur. Un point corrigé,
un second identifié mais laissé pour une prochaine passe.

**Corrigé :** `createBlueDotIcon` (bitmap, canvas, trois cercles dessinés) était
appelée à chaque exécution de `drawMarkers` — donc environ une fois par seconde
pendant tout un enregistrement, puisqu'un nouveau point GPS invalide le cache des
polylignes qui déclenche `rebuildMapOverlays`. Rien dans cette icône ne dépend de
l'état courant : le résultat est strictement identique d'un appel à l'autre. Mise en
cache dans `MapState` (`blueDotIcon`, construite au premier besoin puis réutilisée),
comme le sont déjà les polylignes.

**Identifié, non corrigé — la piste la plus payante des deux.** `state.points`
(alimenté par `TrackViewModel.livePoints`, voir « Arbitré, avant la 1.0 » :
`_livePoints.value = _livePoints.value + point`, sans borne pendant un
enregistrement) change de référence à chaque point GPS. Comme `cachedPointsPolylines`
est invalidé dès que `state.points != points`, **le tracé en cours est intégralement
recalculé et recopié dans un `Polyline` neuf à chaque seconde** :
`buildSegmentsFromPoints` repasse sur la totalité des points depuis le début, et
`setPoints()` recopie tout. Le coût par appel grandit avec la durée déjà écoulée de
l'enregistrement — quadratique sur une sortie entière, comme le coût déjà accepté
pour `_livePoints` lui-même, mais ici dans la couche carte plutôt que dans le
repository, et donc potentiellement visible à l'écran (à-coups) sur une trace déjà
longue, pas seulement coûteux en batterie.

Corriger cela sans toucher à `_livePoints` (choix de l'auteur, non remis en cause) :
étendre le `Polyline` du tronçon en cours avec le seul point nouveau plutôt que de
reconstruire tous les segments à partir de zéro. Plus délicat que la mise en cache de
l'icône — il faut traiter correctement le cas où le nouveau point ouvre un tronçon
(`isDiscontinuous`), qui doit démarrer un `Polyline` séparé plutôt que prolonger
l'existant. Laissé pour une prochaine passe, à la demande explicite de l'auteur de ne
traiter que l'icône pour l'instant. **Corrigé après la 2.6**, avec la carte qui avançait par
à-coups : la trace en direct s'allonge sur place (`extendLiveTrail`), une nouvelle
polyligne à chaque rupture, et `_livePoints` n'a pas changé (voir « La carte suit sans
à-coups »).

**Non vérifiable en session web**, pour la même raison que l'audit batterie ci-dessus :
Compose, aucun SDK Android disponible ici. Un APK debug reste la vérification qui
vaille avant publication.

### Le mode focus zoomait tout seul : corrigé en 0.12.0

Rapporté ainsi : « quand je mets le mode focus parfois ça zoom ou dézoom tout seul ».

**La cause** : le `LaunchedEffect(recenterTrigger, isAutoFollowActive)` de
`MapViewContainer` qui recentre la caméra et réinitialise le zoom à
`pref_default_zoom` avait pour garde `recenterTrigger > 0 || isAutoFollowActive`.
`recenterTrigger` ne fait qu'augmenter (jamais remis à zéro) : dès le premier appui
sur le bouton de recentrage dans une session, `recenterTrigger > 0` reste vrai pour
toujours. Or `LaunchedEffect` réexécute tout son corps à **chaque changement** de
l'une ou l'autre de ses clés — y compris quand `isAutoFollowActive` passe de `true`
à `false`. Un simple toucher de l'écran pour désengager le mode focus (l'invariant
existant : tout toucher appelle `onAutoFollowChanged(false)`) déclenchait donc, lui
aussi, ce recentrage-rezoom — juste après, voire pendant, le geste manuel de
l'utilisateur. La carte semblait alors annuler son propre zoom ou son propre
recentrage tout seule.

**Le correctif** : la garde ne porte plus que sur la valeur actuelle de
`isAutoFollowActive`. `recenterTrigger` reste dans les clés (pour forcer une
nouvelle exécution quand on retape sur le bouton alors que le mode focus est déjà
actif, cas où sa valeur seule ne changerait pas), mais ne fait plus partie de la
condition d'exécution. Le recentrage-rezoom ne se déclenche donc plus que lorsque le
mode focus est effectivement actif — jamais au moment où il vient de s'éteindre.

**Ce correctif n'a pas suffi**, l'essai sur le terrain l'a montré : la vraie cause
était ailleurs, et celle-ci n'en était qu'une aggravation. Voir la section suivante.

### La cause réelle du zoom intempestif : le contrôleur multi-touch, recréé sans cesse

Symptôme inchangé après le correctif ci-dessus : « ça zoom ou dézoom tout seul »,
y compris **après** avoir lâché l'écran, et seulement en mode focus.

`MapViewContainer` appelait `map.setMultiTouchControls(isInteractivityEnabled)` dans
le bloc `update` de l'`AndroidView`, donc à **chaque recomposition**. Or, dans
osmdroid, ce n'est pas un réglage idempotent :

```java
public void setMultiTouchControls(final boolean on) {
    mMultiTouchController = on ? new MultiTouchController<Object>(this, false) : null;
}
```

Chaque appel **jette le contrôleur en cours et en fabrique un neuf**. Pendant un
enregistrement en mode focus, chaque position GPS change `points` et
`currentUserLocation`, donc recompose : le contrôleur était remplacé une à deux fois
par seconde, forcément au milieu d'un pincement, qui dure plus longtemps que ça.

Pourquoi c'est le zoom qui trinque : osmdroid pilote le **vrai** niveau de zoom
pendant un pincement, relativement au zoom relevé à l'ouverture du geste —
`setMultiTouchScale(échelle)` fait `setZoomLevel(log2(échelle) + mStartAnimationZoom)`.
Et il ne remet le point d'ancrage à null que dans le `selectObject` de **fin** de
geste. Un contrôleur remplacé en cours de route ne reçoit jamais cette fin :
`mMultiTouchScaleCurrentPoint` reste renseigné pour toujours, et `getProjection()`
continue d'y recaler chaque projection (`adjustOffsets`) à chaque image dessinée.
D'où un déréglage qui **survit au geste** et se voit tout seul, sans que l'on touche
l'écran.

Le mode focus aggravait encore : `getDraggableObjectAtPoint` renvoie `null` tant que
`isAnimating()` est vrai, et `animateTo` est relancé à chaque position GPS pour une
animation d'une seconde — les pincements y étaient donc souvent refusés puis
raccrochés à contretemps, sur une référence de zoom périmée.

Le correctif tient en une garde : n'appeler `setMultiTouchControls` que lorsque la
valeur change réellement (`MapState.appliedMultiTouch`, volontairement nullable pour
distinguer « jamais appelé » de « appelé avec false »). C'est la discipline que le
fichier appliquait déjà juste au-dessus à la source de tuiles et à `mapOrientation` ;
elle avait seulement été oubliée ici.

**À retenir pour tout le bloc `update`** : il s'exécute à chaque recomposition, donc
plusieurs fois par seconde pendant un enregistrement. Tout ce qu'on y appelle doit
être soit idempotent et gratuit, soit gardé par une comparaison. Un setter qui
*alloue* quelque chose n'a rien à y faire sans garde.

Ce correctif est réel et gardé — mais **ce n'était toujours pas le défaut rapporté**.
Voir la section suivante.

### Le zoom sautait à l'appui sur « localiser » : la vraie cause, enfin

Précision décisive de l'auteur, après deux diagnostics à côté : « quand j'appuie sur
le bouton localiser pour passer en focus, ça zoome tout seul ou dézoome — **au moment
où je clique** ». Pas pendant un pincement, pas pendant le trajet : à l'appui.

Le recentrage faisait simplement, en plus de centrer la carte :

```kotlin
val zoomLevelToSet = prefs.getFloat("pref_default_zoom", 16.5f).toDouble()
mapView.controller.setZoom(zoomLevelToSet)
```

Deux erreurs superposées :

- **`pref_default_zoom` n'est pas un réglage**, malgré son nom. Aucun écran ne l'écrit ; il
  est alimenté par `TrackViewModel.lastMapZoom`, donc par le dernier zoom mémorisé de
  la carte. Or `persistMapStateThrottled` bornait alors cette mémorisation à une fois par
  seconde **sans rattrapage de la dernière valeur** (ajouté depuis, `persistLast`) : le zoom
  final d'un geste n'était quasiment jamais celui qui finissait en préférence, c'était un
  zoom relevé au milieu du
  geste précédent. Le bouton y ramenait la carte, d'où un saut en avant ou en arrière
  sans rapport avec quoi que ce soit de visible.
- **Même exacte, cette valeur n'avait pas à s'imposer.** « Localiser » veut dire
  « centre-toi sur moi », pas « change mon échelle ». Recentrer et rezoomer sont deux
  actions distinctes ; une seule était demandée.

Le zoom courant est désormais conservé. Seule exception gardée : si la carte est
dézoomée au point que les tracés ne sont plus dessinés (`ZOOM_THRESHOLD`), on
rapproche — sans quoi « localiser » laisserait l'utilisateur centré sur lui-même mais
à l'échelle d'un pays.

**Leçon de méthode, celle qui vaut le plus ici.** Trois versions ont visé à côté sur
ce seul défaut, et les deux premières ont été poussées en affirmant « c'est la vraie
cause ». Les deux correctifs sont justes en eux-mêmes et sont conservés — mais ils
répondaient à un symptôme que l'auteur n'avait jamais décrit. La formulation initiale
(« parfois ça zoom ou dézoom tout seul ») avait été lue comme « à un moment
imprévisible », alors qu'elle voulait dire « sans que je le demande ». **Demander
quand exactement le défaut se produit coûte une question ; le deviner a coûté trois
compilations et deux diagnostics faux.**

### Le mode 3D pivotait sans arrêt : corrigé en 0.11.6

**Les modes « 2D » et « 3D » s'appellent « Nord » et « Direction »** depuis l'après-2.5.1,
à la demande de l'auteur : la carte ne passe jamais en relief, elle tourne ou non. Seuls
les libellés ont changé (`map_mode_2d`, `map_mode_3d`) : les valeurs de `pref_map_mode`
(`2d`, `3d`, `auto`) restent, pour que chaque téléphone garde son réglage. Ne pas les
renommer sans reprise.

Mesuré sur une vidéo d'un trajet réel : la carte basculait d'environ 100°, revenait,
et recommençait deux à trois fois par seconde — trente-quatre changements de sens en
quatorze secondes.

**La cause n'était pas le bruit du GPS**, contrairement à ce que cette section
supposait. `computeCurrentBearing` se rabattait sur les points du tracé affiché dès
que la position GPS n'avait pas changé depuis le passage précédent. Or l'écran était
consulté **avec l'enregistrement en pause** : `livePoints` ne bouge plus dans ce cas
et conserve indéfiniment le cap qu'on avait au moment de la pause. La carte alternait
donc entre le cap réel et ce cap fossilisé, à la cadence des recompositions.

Le repli sur le tracé ne vaut désormais que **faute de position connue**. Quand une
position existe mais n'a pas assez bougé, la fonction renvoie null et l'appelant garde
le dernier cap : mieux vaut conserver le précédent qu'en inventer un autre.

Le lissage recommandé ici a été ajouté dans la foulée (`smoothedBearing`,
`BEARING_SMOOTHING`) : l'orientation se rapproche de la cible sur **l'arc le plus
court**, ce qui supprime le tour complet au passage par le nord et remplace les
à-coups par une rotation continue. `BearingTest` verrouille les deux points.

Leçon à garder : ce défaut a été rendu visible par le passage à `sample` en 0.11.5,
qui fait réévaluer l'affichage deux fois par seconde au lieu d'une fois par position
GPS. Le piège était là depuis toujours ; il ne se déclenchait simplement pas assez
souvent pour se voir.

### Chargement des tracés pendant le suivi automatique : la cause, trouvée en 0.11.5

**Symptôme exact, tel que rapporté** : en voiture, mode focus actif, les points déjà
à l'écran au moment de l'activation restent corrects, mais tout ce que l'on découvre
en avançant s'affiche en **grandes lignes droites** — la silhouette sous-échantillonnée
au lieu du détail. Toucher la carte, zoomer ou dézoomer remet tout d'aplomb.

**La cause.** `onScroll` republie la zone visible, et le ViewModel la filtrait avec
`debounce`, qui n'émet qu'après un silence. Or osmdroid notifie `onScroll` **à chaque
image de ses animations** : `MapController.onAnimationUpdate` appelle `setMapCenter`
une soixantaine de fois par seconde, ce qui descend dans `MapView.scrollTo`, qui
prévient les écouteurs — le commentaire d'osmdroid le dit lui-même. En suivi
automatique, `animateTo` est relancé à chaque position GPS pour une animation d'une
seconde : les animations s'enchaînent sans interruption, le silence n'arrive jamais,
et `debounce` n'émet plus rien du tout. Aucun rechargement n'était déclenché tant que
le mode restait actif. Un geste coupe le suivi (`setOnTouchListener` →
`onAutoFollowChanged(false)`), les animations cessent, le silence passe, tout se
recharge d'un coup.

`sample` remplace `debounce` : il émet la zone la plus récente à intervalle régulier
tant qu'il en arrive, et laisse passer la dernière une fois le flux tari. Un flux
continu ne peut plus l'affamer. **Ne jamais remettre `debounce` sur ce flux** : la
source peut être continue par construction.

Depuis l'après-2.6, le suivi ne passe plus par `animateTo` et ses déplacements ne
republient plus la zone (voir « La carte suit sans à-coups ») : c'est le sondage du suivi
qui la republie. `sample` reste juste pour une carte lancée au doigt, qu'osmdroid anime
de la même façon.

Corollaire traité en même temps : `onScroll` faisait aussi mémoriser la position de
carte à chaque image, soit quatre écritures de préférences par image et plus de deux
cents accès disque par seconde. Borné à une fois par seconde (`MAP_STATE_PERSIST_MS`).

**Trois versions ont visé à côté avant celle-ci**, et il vaut la peine de savoir
pourquoi pour ne pas y revenir :

- **0.11** supposait que la caméra prenait du retard sur la position et que la zone
  publiée n'était donc pas la bonne (`reportAutoFollowViewport`). Juste en soi, gardé,
  sans effet sur ce défaut.
- **0.11.3** a remplacé `flatMapLatest` par `conflate` (une lecture commencée n'est
  plus annulée) et espacé les republications du sondage. Deux améliorations réelles,
  mais qui portaient sur la boucle de sondage alors que le déluge venait de
  `onScroll`. Essayé sur le terrain : aucun changement.
- **0.11.4** a mis en cache les points des traces sous `fullLoadLimit`
  (`fullPointsCache`), qui étaient relues intégralement à chaque republication. Gain
  réel de performance, mais ne pouvait pas débloquer un rechargement qui n'était
  jamais déclenché.

Ces trois versions restent utiles, aucune n'est à défaire. La leçon est ailleurs :
le défaut n'était pas dans le circuit de chargement, mais dans le filtre placé à son
entrée. Ce qui suit décrit les deux premières tentatives, conservées pour mémoire.

### Ce que les 0.11.3 et 0.11.4 avaient corrigé au passage

Symptôme : en voiture, mode focus actif, les tracés affichés en superposition cessent
de se charger au fil du déplacement, jusqu'à ce qu'un glissement ou un zoom manuel
remette tout à jour d'un coup.

**La 0.11 s'était trompée de cause.** Elle avait supposé que la caméra prenait du
retard sur la position (`animateTo` rejeté en cours d'animation) et que la zone
republiée n'était donc pas la bonne ; `reportAutoFollowViewport` reconstruit depuis
la position GPS plutôt que depuis `map.boundingBox`. C'est juste en soi, et c'est
gardé — mais ce n'était pas ce qui cassait l'affichage.

Les deux vraies causes, trouvées en 0.11.3 :

1. **`flatMapLatest` annulait la lecture en cours.** `selectedImportedPoints` et
   `selectedTrackPoints` relancent une lecture à chaque nouvelle zone, et
   `flatMapLatest` annule la précédente. Hors suivi, les zones n'arrivent qu'aux
   gestes de l'utilisateur : sans conséquence. En mode focus, elles arrivaient toutes
   les secondes (`AUTO_FOLLOW_VIEWPORT_POLL_MS`), si bien que toute lecture dépassant
   la seconde était annulée avant d'avoir rien produit, repartait de zéro, et se
   faisait annuler de nouveau — indéfiniment. D'où le symptôme exact : un geste manuel
   coupe le suivi (`setOnTouchListener` → `onAutoFollowChanged(false)`), donc les
   republications, donc la lecture aboutit enfin et tout apparaît d'un coup.
   Corrigé par `conflate()` : une lecture commencée va toujours à son terme, les zones
   arrivées entre-temps s'écrasent, et la plus récente est traitée ensuite.
2. **La zone était republiée à chaque seconde pour rien.** Le sondage envoyait la
   position à chaque tour, alors que la zone publiée déborde l'écran de
   `VIEWPORT_MARGIN` : tant qu'on s'est déplacé de moins que cette marge, l'écran est
   déjà couvert. Pire, `getDisplayPoints` relit intégralement les traces de moins de
   `fullLoadLimit` points — une relecture qui ne dépend même pas de la zone. Le
   sondage ne republie désormais qu'au-delà de `AUTO_FOLLOW_RELOAD_FRACTION` de la
   largeur d'écran parcourue, ou sur changement de zoom (à conserver : sans ce
   second cas, un zoom avant resterait sur la silhouette grossière).

Ces deux points étaient l'un des « leviers » laissés en arbitrage plus bas ; ils n'y
figurent donc plus.

**Troisième cause, trouvée en 0.11.4 après un essai sur le terrain** qui rapportait
« du mieux, mais ça bugue encore ». La branche `pointCount <= fullLoadLimit` de
`getDisplayPoints` était la seule à ne rien mettre en cache : une trace de moins de
60 000 points était relue intégralement en base à chaque republication de la zone,
alors que son résultat ne dépend pas du cadrage. En suivi automatique, cela revenait
à redemander des dizaines de milliers de lignes par trace affichée, et à reconstruire
autant d'objets, pour un résultat identique au précédent. `fullPointsCache` corrige
cela ; renvoyer la même instance rend en prime immédiate la comparaison de
`MapViewContainer`, qui repassait sur chaque point pour conclure que rien n'avait
changé. Toute écriture sur les points d'une trace passe déjà par
`invalidatePointCaches`, le cache ne peut donc pas rester périmé.

Ce qui reste possible si le défaut persiste : les traces **au-dessus** de
`fullLoadLimit` refont à chaque republication un `countPointsInBounds` puis un
`getDetailPointsInBounds`, ces deux-là dépendant réellement de la zone ; et
`MapViewContainer` invalide ses polylignes en bloc, si bien qu'une seule trace dense
qui bouge fait reconstruire celles de toutes les autres sur le thread principal. Un
cache de polylignes par trace serait la marche suivante.

### En attente d'arbitrage

- **`VIEWPORT_MARGIN` à 0,60 : voulu, décidé par l'auteur.** Une marge plus petite laissait
  des tracés tirer des traits droits sur la carte (la silhouette au lieu du détail) au
  bord de l'écran, ce qu'il ne veut pas. Ne pas la réduire. L'effet indirect connu — la
  zone élargie sert aussi à `coversMostOfTrack`, donc l'affichage se rabat plus tôt sur la
  seule silhouette — est accepté. Les traits droits qui restaient malgré elle avaient une
  autre cause, corrigée dans la 2.7 (voir « Les traits droits du gros KML ») : la marge n'y est pour rien.
- **Réglés après la 2.6.3** : le dénivelé d'un import passe par `ElevationAccumulator`
  comme celui d'un enregistrement (les parcours déjà importés gardent leur ancien
  chiffre) ; le support impérial (`FormatUtils.isMetric`, que plus aucun écran n'écrivait)
  est retiré, tout est en kilomètres et en mètres.
- **Sauts de distance** : réglés dans la 2.6.5 (voir « Un saut de plus de 100 km ouvre un tronçon »).

## Poids mort : traité

Le ménage a été fait. Ce qui a été retiré, et qui ne doit pas revenir par
inadvertance :

- Dépendances déclarées et jamais appelées, vestiges d'une sauvegarde Drive
  abandonnée : `retrofit`, `converter-moshi`, `moshi-kotlin` (+ son processeur KSP),
  `okhttp`, `logging-interceptor`, `credentials`, `credentials-play-services-auth`,
  `googleid`. Elles voyageaient dans chaque APK installé sans qu'une ligne de code
  les touche.
  `work-runtime-ktx` avait subi le même sort, pour la même raison — elle est revenue
  depuis avec `UpdateCheckWorker` (voir « Notification en tâche de fond »), un
  appelant réel cette fois.
- Code mort : `Exporter.exportToGPX` / `exportToKML` (variantes en mémoire, que les
  writers incrémentaux remplacent), `MediaStoreExporter.saveToLocalDownloads`,
  `TrackRepository.insertPoints`, `getPointsForTrackFlow`,
  `getSelectedImportedPointsFlow` et leurs requêtes DAO,
  `AutoBackupPreferences.isDestLocal` / `setDestLocal`.
- Deuxième passe, `0.11.2`, après un audit de tout le code source :
  - **Le partage d'un parcours en entier.** `shareGPX` / `shareKML` n'avaient plus
    aucun appelant — le bouton avait disparu de l'interface, pas le code : avec eux
    sont partis `shareTrack`, `shareCachedFile`, `safeFileName`, le dossier
    `cacheDir/exports` et son entrée `<cache-path>` dans `file_paths.xml`. Ce dernier
    point n'est pas cosmétique : tout chemin déclaré là est exposable via le
    `FileProvider`, et un chemin sans usage est une surface offerte pour rien.
  - Trois composables jamais appelés de `TrackingTab` (devenu `MapTab`) : `SportRadarBackground`,
    `StatColumn`, `GpsStatusSquare` (environ 270 lignes).
  - `UpdatePrompt.findUpdate`, écrite pour une recherche manuelle qui n'a jamais existé.
  - **L'allure** : `LiveStats.paceMinPerKm` était calculée en trois endroits et
    `FormatUtils.formatPace` n'était appelée nulle part. Aucun écran ne l'affichait.
  - `TrackRepository.getPointsForTrack` et `setLivePoints`, sans appelant.
  - 55 imports inutilisés, surtout dans `TrackingTab` (devenu `MapTab`) et `HistoryTab`.
  - `OsmConfig.init` était appelé deux fois, dans `TrackApplication` puis dans
    `MainActivity` ; le second appel ne faisait rien (garde `isInitialized`).
- Asset jamais chargé : `france_boundary.geojson`.
- La simulation GPS de `MainScreen` n'était pas gardée par `BuildConfig.DEBUG`,
  contrairement à celle de `TrackingService` : sur un appareil réel dont la détection
  heuristique d'émulateur se déclenchait à tort, ou simplement sans fournisseur de
  position actif, un point bleu fictif tournait dans Paris. Corrigé — l'invariant 8
  vaut pour les deux.

- Troisième passe, avant la 1.0, à la demande de l'auteur : **l'outil « Supprimer
  les points immobiles »**. Sont partis avec lui `TrackRepository.removeStationaryPoints`,
  `TrackViewModel.removeStationaryPoints`, les composables `RemoveStationaryPointsTool`
  et `SingleTrackRow` (dont il était le seul appelant), `formatThreshold`, l'entrée
  `Tool.REMOVE_STATIONARY` et `RemoveStationaryPointsTest`. `statsRecomputeLimit`
  reste, `loadResumeState` s'en sert toujours ; `calculateStatsFromPoints` ne sert plus
  qu'aux tests, qui comparent les deux voies de calcul.

- Quatrième passe, en 1.1, à la demande de l'auteur : **la conversion CSV**, les
  deux sens. Sont partis avec elle `util/CsvConverter.kt` et `CsvConverterTest`,
  `TrackRepository.convertGpxKmlToCsv` / `convertCsvToGpxKml`,
  `TrackViewModel.convertGpxKmlToCsv` / `convertCsvToGpxKml`, le composable
  `CsvConversionTool` et le `FormatCheckboxRow` propre à `ToolsTab.kt` (dont il
  était le seul appelant — celui de `SettingsTab.kt` est une brique distincte,
  jamais concernée), et l'entrée `Tool.CSV_CONVERT`. `MediaStoreExporter
  .saveToLocalDownloadsStreaming` reste : la sauvegarde automatique s'en sert
  toujours.

- Cinquième passe, après la 2.3, à la demande de l'auteur : **l'outil « Rogner »**.
  « Découper » > « Sur la carte » fait la même chose en mieux : retirer le début ou
  la fin d'un parcours, c'est y choisir une portion qui touche l'un des bouts (aucune
  rupture n'est laissée, voir « Retirer une portion choisie sur la carte »). Sont
  partis avec lui `TrackRepository.trimTrack`, `TrackViewModel.trimTrack`,
  `TrackDao.getFirstPointTimestamp` / `getLastPointTimestamp`, le composable
  `TrimTrackTool` (et `TrimSliderCard`, `trimWarning`), l'entrée `Tool.TRIM`, les
  textes `trim_*` et `TrimTrackTest`. `err_clean_too_few` reprend le message de
  « moins de deux points restants », que le rognage partageait.

- Sixième passe, dans la 2.7.1, à la demande de l'auteur (« fais du ménage ») : les
  imports inutilisés, sept couleurs d'échafaudage (`colors.xml`),
  `TrackDao.copyPointsInto` (la fusion passe par `copyPointRangeInto`) et `getPointsByIds`,
  `measurePortion` à deux bornes, `FormatUtils.formatElevation`, le nom et l'activité
  passés au démarrage d'un enregistrement et ignorés, `proguard-rules.pro`, le test
  instrumenté d'échafaudage et ses dépendances, `ui-tooling`, l'extension Gradle `foojay`.
  Le journal ne porte plus de numéros de ligne écrits en dur (quatorze, tous faux) : la
  pile jointe donne le vrai.

`Track.isMerged` n'est plus du poids mort : la colonne porte de nouveau l'onglet
« Fusionnés » de l'historique.

### Classé sans suite : l'épaisseur qui « changeait sur les autres parcours »

Rapporté par le père de l'auteur après la 2.1.0 : en changeant l'épaisseur d'un
parcours, la valeur aurait changé dans la feuille « Apparence du tracé » d'autres
parcours, sans rapport entre eux. Jamais reproduit :
`ScreensScreenshotTest.epaisseur_propre_a_chaque_parcours` rejoue le geste (A épaissi,
B affiné, A rouvert, C ouvert) et passe, et la logique de la feuille n'avait pas bougé
depuis la 2.0.2. Après la 2.2, il a confirmé que **ça ne le fait plus**. Cause jamais
établie ; la 2.2 n'a touché que l'ordre de dessin sur la carte (traits épais dessous),
qui ne concerne pas la feuille. Piste la plus probable : les parcours sans épaisseur
propre affichent tous l'épaisseur générale, donc la même valeur. Le test reste, pour
qu'une vraie régression se voie. Si le défaut revient : demander un enregistrement
d'écran du geste exact avant de toucher au code.

### Arbitré, avant la 1.0

- **`TrackRepository._livePoints` grandit sans borne pendant un enregistrement**, et
  chaque point recopie toute la liste (`_livePoints.value + point`). Le coût est donc
  quadratique sur la durée, et la liste finit par tenir plusieurs mégaoctets. Le
  plafond existe déjà pour la reprise (`liveTailLimit`, 20 000 points) ; l'appliquer
  ici bornerait le coût, au prix du début du tracé qui disparaîtrait de l'écran sur un
  enregistrement de plus de cinq heures. **Laissé tel quel, à la demande de
  l'auteur** : le coût reste hypothétique (peu d'enregistrements dépassent cinq
  heures), l'effet du correctif serait lui bien visible.

### Reste à arbitrer

- Les entrées de `libs.versions.toml` correspondant aux dépendances retirées sont
  restées : inertes à la compilation, elles documentent ce qui a existé.

## Langue

**L'application n'existe qu'en français**, quelle que soit la langue du téléphone, et
le dépôt est entièrement en français. C'est le choix de l'auteur, après un aller-retour :
la 2.1.0 avait traduit l'application en onze langues (anglais par défaut) et passé le
dépôt en anglais ; tout a été remis en français juste après, à sa demande (« je ne veux
plus de trace d'une autre langue »). Ne pas réintroduire de traduction.

Ce qui reste de ce passage, parce que c'est utile en soi :

- **Les textes vivent dans `res/values/strings.xml`**, en français, un seul dossier
  `values`. Compose : `stringResource(R.string.…)` ; hors composition :
  `context.getString`. Arguments **positionnels** (`%1$s`), et `%%` pour un pour-cent
  littéral dans une chaîne qui a des arguments.
- **Le dépôt n'a pas de `Context`** : ses erreurs sont des `UserFacingArgumentException` /
  `UserFacingStateException` (`util/UserFacing.kt`) qui portent l'identifiant de la chaîne ;
  l'écran la résout à l'affichage (`Throwable.userMessage`).
- **Jamais de libellé comme état** : le GPS est l'énumération `GpsStatus` (c'était
  « Signal trouvé » comparé au caractère près). Un `testTag` ne se dérive pas non plus
  d'un libellé (`history_category_IMPORTED`).
- **Dates et nombres à la française** : `FormatUtils` utilise `Locale.FRANCE` et
  l'heure sur 24 heures, sans regarder la langue du téléphone — « 4,4 km/h » même sur un
  téléphone réglé en anglais. Les libellés de la vue satellite sont demandés en français.
- Retirés : les dossiers `values-xx`, `locales_config.xml` et `android:localeConfig`,
  le champ `notesI18n` de `update.json` (et l'entrée `notes_i18n` de `release.yml`).
  Le `update.json` de la 2.1.0, déjà publié, porte encore `notesI18n` : sans effet,
  l'application ne le lit plus.

## Écran de bienvenue

`ui/screen/WelcomeScreen.kt`, montré une seule fois, au tout premier lancement :
brève présentation de l'application, puis les autorisations demandées (localisation,
notifications à partir d'Android 13), chacune expliquée en une phrase avant d'être
sollicitée. La permission de localisation « tout le temps » n'y est pas demandée :
`MainScreen` l'enchaîne juste après, avec le dialogue de justification qui existait
déjà avant cet écran.

`util/OnboardingPreferences` porte l'unique préférence qui décide de l'afficher
(`pref_onboarding_completed`). Elle se pose à l'appui sur « Commencer », que la
permission demandée à ce moment-là soit accordée ou refusée — le choix de
l'utilisateur suffit à clore l'accueil, il pourra toujours l'accorder plus tard
depuis l'onglet Carte.

**Reprise obligatoire, comme pour les couleurs par parcours** (voir
`TrackRepository.backfillDisplayColors`) : sans elle, un utilisateur qui a déjà
répondu aux demandes d'autorisation et enregistré des parcours verrait apparaître cet
écran une fois de trop, à la mise à jour qui l'introduit.
`OnboardingPreferences.backfillIfAlreadyUsed`, appelée par `TrackApplication` avant
tout accès à la base, se fie à deux indices : la permission de localisation déjà
accordée, ou le fichier de base déjà présent sur le disque. Ce second indice doit
être vérifié **avant** d'ouvrir la base — l'ouvrir la crée si elle n'existait pas
encore, ce qui fausserait la détection.

`MainScreen` distingue, à l'aide d'une valeur figée à la composition
(`onboardingWasAlreadyCompletedAtStart`), un utilisateur qui avait déjà passé
l'accueil lors d'un lancement précédent — pour qui la redemande automatique de
permission au démarrage continue de valoir, comme avant l'ajout de cet écran — d'un
utilisateur qui vient tout juste de le refermer. Sans cette distinction, refuser la
permission dans l'écran de bienvenue déclenchait aussitôt une seconde demande
identique, sans explication cette fois : le même effet keyé sur l'état mutable se
redéclenchait dès que celui-ci passait à vrai.

## Mise à jour de l'application

L'application se met à jour depuis **GitHub Releases**, sans magasin d'applications.

`util/update/AppUpdate.kt` lit un fichier `update.json` joint à chaque publication,
via l'URL `https://github.com/OWNER/REPO/releases/latest/download/update.json`. Cette
forme d'URL est stable : GitHub la redirige toujours vers la publication la plus
récente, ce qui évite l'API GitHub, ses quotas et son jeton.

```json
{
  "versionCode": 9,
  "versionName": "0.9.9-thierry",
  "apkUrl": "https://github.com/…/releases/download/v0.9.9-thierry/mes-parcours.apk",
  "notes": ["Première nouveauté", "Deuxième nouveauté"]
}
```

- La comparaison porte sur **`versionCode`**, un entier. Comparer « 0.9.10 » et
  « 0.9.9 » comme des chaînes conclurait l'inverse.
- `apkUrl` **doit être en HTTPS et servie par `github.com`** : ce fichier va être
  installé — c'est le seul endroit du projet où une adresse lue ailleurs décide de ce
  qui s'exécutera sur l'appareil. Exiger HTTPS authentifie le transport ; contraindre
  l'hôte fait qu'un manifeste altéré ne peut pas rediriger l'installation ailleurs.
  La vérification porte sur **l'hôte analysé**, jamais sur le texte de l'adresse :
  `https://github.com.exemple.test/` commence bien par « https://github.com » sans
  être GitHub. `UpdateManifest.parse` rejette le reste.
  **Le chemin est contraint aussi**, depuis l'audit de sécurité de la 1.3 : seules les
  pièces jointes des publications de ce dépôt (`/ToftMalone/Mes-parcours/releases/download/`)
  sont acceptées, sans encodage ni segment `..` qui permettrait de sortir du préfixe
  une fois l'adresse résolue par le serveur.
- Tant que `UpdateConfig.GITHUB_OWNER` ou `GITHUB_REPO` est vide, **aucune requête
  n'est émise** et l'application se comporte comme avant.
- Un échec de recherche est silencieux : ne pas joindre GitHub ne concerne pas
  l'utilisateur.
- `util/update/UpdateDownloader` télécharge dans un `.part` renommé à la fin, pour ne
  jamais présenter un APK tronqué à l'installateur, et vérifie la taille annoncée.
- **`sha256` : l'empreinte de l'APK, vérifiée pendant l'écriture.** Le contrôle de
  taille ne suffit pas : `contentLength` vaut -1 quand le serveur répond en découpage
  par blocs, et un téléchargement interrompu passe alors inaperçu. `release.yml` la
  calcule au moment de la publication.
  Le champ est **obligatoire depuis l'audit d'avant la 1.0**, absent comme malformé :
  un manifeste sans empreinte exploitable ne donne plus lieu à aucune proposition.
  Il était facultatif pour que les publications antérieures à son introduction
  restent installables — ménagement sans objet, l'application ne consultant jamais
  que `releases/latest`, dont toute publication produite par `release.yml` porte une
  empreinte. Proposer une mise à jour que l'on ne saura pas vérifier est pire que ne
  rien proposer.
- **L'APK est téléchargé dans le stockage interne** (`filesDir/updates`), et exposé à
  l'installateur par le FileProvider. Le stockage externe restait modifiable par une
  autre application entre la vérification de l'empreinte et l'appui sur « Installer » :
  voir « Audit de sécurité d'avant la 1.0 », point 2.
- **L'APK doit porter le nom de paquet de la release et le `versionCode` annoncé**,
  vérifiés après téléchargement (`UpdateDownloader.isExpectedApk`) ; sinon il est
  supprimé sans être présenté. C'est ce qui rend la signature opposable : Android
  refuse une autre clé pour un même nom de paquet, mais installerait un nom différent
  comme une seconde application. Voir « Audit de sécurité de la 1.3 », point 2.
- L'installation silencieuse est impossible pour une application ordinaire : le
  système affiche toujours son écran de confirmation.

Ignorer le bandeau (« Plus tard ») ne fait pas disparaître la mise à jour : un badge
rouge sur l'onglet « Paramètres » et une carte en tête de cet écran restent, avec un
bouton qui rouvre le même bandeau. `MainScreen` conserve la mise à jour détectée
(`onUpdateAvailable`, appelé une fois par `UpdatePrompt`) et un compteur
`updateReopenTrigger` incrémenté par ce bouton ; `UpdatePrompt` le lit pour rouvrir
son dialogue sur la mise à jour déjà connue, sans reconsulter le réseau ni redémarrer
l'application.

### Notification en tâche de fond

`UpdatePrompt` ne consulte le réseau qu'à l'ouverture de l'application : une mise à
jour publiée pendant qu'elle reste fermée plusieurs jours ne se voyait qu'au
lancement suivant, s'il y en avait un. `util/update/UpdateCheckWorker` comble ce
manque par une notification, sans en payer le prix en batterie.

- **Toutes les trois heures** (`UpdateCheckWorker.CHECK_INTERVAL_HOURS`), via une
  tâche `WorkManager` périodique (`PeriodicWorkRequestBuilder`), programmée par
  `TrackApplication.onCreate` et reprise à chaque démarrage sans effet si elle l'est
  déjà (`ExistingPeriodicWorkPolicy.KEEP` — la remplacer à chaque lancement
  reviendrait, sur une application ouverte plusieurs fois par jour, à ne jamais
  laisser le premier délai s'écouler). WorkManager bat lui-même ce rappel dans une
  fenêtre large et le regroupe avec les tâches d'autres applications : c'est ce qui
  le distingue d'un minuteur maison, et ce qui répond au principal souci d'une
  vérification périodique — vider la batterie.
  `Constraints.setRequiresBatteryNotLow(true)` renonce même à ce battement quand
  l'appareil est déjà en réserve.
  Revers de `KEEP` : changer cette cadence entre deux versions ne la modifie pas
  toute seule pour une installation qui l'avait déjà programmée avec l'ancienne —
  la tâche existante n'est jamais remplacée. Sans conséquence tant que l'application
  n'a pas encore été publiée avec une cadence antérieure.
- **Une seule notification par version.** `UpdateCheckPreferences` retient le
  `versionCode` déjà notifié ; sans cette mémoire, la même mise à jour ignorée
  serait re-signalée à chaque passage tant qu'elle reste la plus récente publiée.
- Réutilise directement `UpdateChecker.fetchLatest` et `UpdateManifest` :
  aucune règle de sécurité ou de validation dupliquée, la même adresse, la même
  empreinte obligatoire, la même contrainte d'hôte GitHub.
- WorkManager avait été retiré du projet (voir « Poids mort ») faute d'appelant ; il
  est revenu pour cet unique usage, dont c'est exactement le rôle : une tâche
  périodique qui survit au redémarrage de l'application et respecte les contraintes
  système plutôt que de les contourner.
- **`UpdateCheckWorker.schedule` est protégé par `runCatching`.** `TrackApplication`
  l'appelle à chaque démarrage, y compris dans les tests Robolectric — qui
  instancient cette même application sans passer par l'initialiseur automatique de
  WorkManager. Sans cette protection, `WorkManager.getInstance` y levait une
  `IllegalStateException` qui faisait échouer, d'un coup, les 70 tests qui
  démarrent l'application (tout ce qui utilise `RobolectricTestRunner`, même des
  calculs purs sans rapport avec les mises à jour) — trouvé à la compilation de la
  première version publiée avec cette tâche.

## Publier une version

**Ne publier que sur demande explicite de l'auteur** (« publie », « publie la
2.0.x »…). Une demande de corrections, même accompagnée des notes de version à
afficher, n'est **pas** une demande de publication : la 2.0.3 a été publiée ainsi par
déduction, sans que l'auteur l'ait demandé. Corriger, compiler, pousser et fournir
l'APK de debug, puis attendre son feu vert.

`.github/workflows/release.yml` fait tout : tests, compilation signée, `update.json`,
publication GitHub. Deux façons de le déclencher, pour un résultat identique.

**Par un tag annoté**, depuis un poste de développement :

```bash
git tag -a v0.9.9-thierry -m "Titre" -m "Première nouveauté" -m "Deuxième"
git push origin v0.9.9-thierry
```

Le corps du tag devient les notes affichées dans la boîte de dialogue de mise à jour,
une puce par ligne. Le workflow **refuse de publier** si le tag ne correspond pas au
`versionName` de `app/build.gradle.kts` : sans ce garde-fou, on publierait une version
que personne ne pourrait installer par-dessus la précédente.

**À la main** (onglet Actions → « Publier une version » → Run workflow), en saisissant
les notes, une par ligne, **en français**. Le tag est alors déduit du `versionName` et créé par la
publication elle-même.

**Présentation des notes**, à la demande de l'auteur, sur le modèle des publications
d'All Radio Tools (après la 2.6.2) : titre « Mes parcours v2.6.2 », sections
`### ✨ Nouveautés`, `### 🐛 Corrections`, `### 🧰 Autres` (seulement celles qui ont des
lignes), une puce `*` par ligne commençant par un émoji, sous-puces pour une ligne
indentée. Dans les notes saisies, une ligne qui ne contient que « Nouveautés »,
« Corrections » ou « Autres » ouvre la section ; sans aucune, tout va sous
« Nouveautés ». Les lignes de section ne vont pas dans `update.json`. Exemple :

```
Autres
🔋 Consommation de la batterie améliorée
```

Cette seconde voie n'est pas un confort : **créer un tag exige des droits d'écriture
sur les références qu'une session Claude Code sur le web n'a pas.** Elle peut pousser
du code sur une branche, mais `git push origin <tag>` lui revient en HTTP 403. Sans ce
déclenchement manuel, publier exigerait une machine de développement sous la main — ce
qui vide de son sens la possibilité de développer depuis le web.

Le garde-fou tag ↔ `versionName` n'a rien à vérifier sur cette voie, le tag étant
déduit de la version. Il est remplacé par un refus de republier une version déjà
publiée, qui joue le même rôle : forcer l'incrément avant de repartir.

**Si la publication échoue**, elle n'a rien publié et se relance une fois corrigée (le refus
ne vaut que pour une version déjà publiée). Le journal du travail `compiler`
(`gh api repos/<dépôt>/actions/jobs/<id>/logs`) nomme les tests tombés ; l'artefact
`rapports-de-test` donne leur pile. Avant de relancer, reproduire en local avec
`testDebugUnitTest` lancé d'un coup, comme le serveur, et non suite par suite.

### Secrets du dépôt à renseigner

| Secret | Contenu |
| --- | --- |
| `KEYSTORE_BASE64` | Le trousseau `.jks` encodé en base64 |
| `STORE_PASSWORD` | Mot de passe du trousseau |
| `KEY_PASSWORD` | Mot de passe de la clé |
| `KEY_ALIAS` | Alias de la clé (`upload` par défaut) |

```bash
base64 -w 0 my-upload-key.jks > keystore.base64.txt
```

### Compiler une version signée en local

Créer à la racine un fichier `keystore.properties`, **jamais versionné** :

```properties
storeFile=C:/chemin/vers/my-upload-key.jks
storePassword=…
keyAlias=upload
keyPassword=…
```

`app/build.gradle.kts` le lit en priorité, puis retombe sur les variables
d'environnement — c'est cette seconde voie qu'emprunte l'intégration continue. Aucun
mot de passe n'apparaît donc jamais dans le code ni dans l'historique git.

### Créer le trousseau, une fois pour toutes

```bash
keytool -genkeypair -v -keystore my-upload-key.jks -keyalg RSA -keysize 4096 -validity 10000 -alias upload
```

**À sauvegarder ailleurs que sur la machine de développement.** Le perdre rend toute
mise à jour ultérieure impossible à installer : il faudrait repartir d'une
désinstallation, donc de la perte des parcours des utilisateurs.

## Identité de l'application : gelée

Le projet est passé aux **mises à jour sur place**, qui conservent les parcours de
l'utilisateur. Trois points en découlent, et ils ne sont plus négociables :

1. **`applicationId = "com.toche.mesparcours"` est définitif pour la release.** Le
   changer ferait échouer toutes les mises à jour : Android installerait une seconde
   application à côté, et la base de la première deviendrait inaccessible. (Il a
   successivement valu `com.aistudio.mytracks.eaddfb`, hérité de l'échafaudage AI
   Studio, puis `com.toche.sillage` — c'est terminé.) Le build type `debug`, lui,
   porte volontairement un `applicationIdSuffix` différent : voir « Commandes »
   plus haut pour la raison (installation côte à côte avec la release, jamais une
   mise à jour l'une de l'autre).
2. **La clé de signature est définitive.** Un APK signé par une autre clé est refusé
   avec « package signatures do not match » et impose une désinstallation. Les
   versions distribuées doivent donc toutes être signées avec la clé de `release`,
   jamais avec `debug.keystore`.
3. **Chaque changement de schéma Room exige sa migration** (invariant 2). C'était
   théorique tant qu'on désinstallait à chaque fois ; c'est désormais vital : sans elle,
   la base refuse de s'ouvrir et les parcours deviennent inaccessibles.

Rien ne référence l'`applicationId` en dur : le manifeste passe par
`${applicationId}.fileprovider` et le code Kotlin par `context.packageName`.

Le `namespace` et le paquet Kotlin `com.example` restent, eux, ceux de
l'échafaudage. Sans effet à l'exécution, mais les renommer toucherait chaque
fichier source ainsi que les constantes d'action de `TrackingService`
(`"com.example.service.action.START"`, etc.).
