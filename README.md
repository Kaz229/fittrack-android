# Repfuel

**Version 1.5.0** — les nouveautés de chaque version sont dans [CHANGELOG.md](CHANGELOG.md).

> Anciennement **FitTrack**. Le nom change, pas l'app : l'identifiant interne
> (`com.kaz229.fittrack`) reste le même, donc la mise à jour garde toutes tes données.

Application Android pour **suivre ses séances de salle** et **tracker ses calories et ses macros**.
Pas de compte, pas de serveur, pas de publicité : tout est stocké sur le téléphone.

Deux exceptions au « tout local » :

- **Open Food Facts** : quand tu scannes un code-barres, ce code-barres est envoyé à
  [Open Food Facts](https://world.openfoodfacts.org) pour récupérer les valeurs nutritionnelles du
  produit. Le produit reçu est mis en cache localement pour rester consultable hors ligne.
- **Kazis**, uniquement si tu le configures : les repas dictés à ton assistant personnel sont
  récupérés depuis ton serveur, sur ton réseau privé, et tes séances, séries et repas y sont
  sauvegardés. C'est la seule copie de tes charges hors du téléphone.
- **Health Connect**, uniquement si tu l'actives : tes séances et ton journal alimentaire sont
  partagés avec le magasin de santé d'Android, qui les garde sur l'appareil et ne les transmet
  qu'aux applications que tu autorises explicitement.

Rien d'autre ne sort du téléphone, et les deux restent facultatifs.

## Fonctionnalités

- **Séance de salle** : on démarre une séance, on ajoute des exercices depuis un catalogue de
  **1324 exercices**, et pour chacun ses séries (répétitions × kilos). Volume total calculé en direct.
  À la clôture, la durée saisie donne l'estimation des calories brûlées.
- **Catalogue d'exercices** : recherche insensible aux accents, filtres par groupe musculaire et
  par matériel, consignes détaillées **en français**, muscles ciblés et secondaires.
- **Progression** : chaque fiche d'exercice affiche ton **record personnel** et tout l'historique
  de tes séries sur cet exercice.
- **Cardio / sport** : tapis, rameur, foot… une activité et une durée suffisent.
- **Séance oubliée** : au bout de 10 minutes sans nouvelle série, l'app demande si tu es
  toujours là — une séance laissée ouverte fausse sa durée et ses calories.
- **Séances venues d'ailleurs** : celles enregistrées dans une autre application (Lyfta, une
  montre) sont reprises depuis Health Connect. Quand la même séance arrive deux fois — Lyfta
  la relaie sur Strava, qui l'écrit à son tour — seule celle de l'application où elle a été
  saisie est gardée.
- **Tapis connecté** : l'app se connecte en Bluetooth à un tapis compatible FTMS (la norme
  « Fitness Machine », parlée par la plupart des tapis récents, FitShow compris) et enregistre la
  séance seconde par seconde : vitesse, distance, inclinaison, cardio. On y gagne ce que l'appli
  du fabricant ne transmet pas : **l'allure**, kilomètre par kilomètre, la meilleure minute et la
  courbe de vitesse. Les calories suivent la vitesse et la pente réelles (équations ACSM). Le
  tapis se **pilote** aussi depuis l'app : marche, pause, arrêt, vitesse, inclinaison. Rien ne
  quitte le téléphone : la liaison est directe, sans serveur.
- **Repas au code-barres** : on scanne le produit, l'app récupère ses valeurs nutritionnelles chez
  Open Food Facts, on saisit la quantité en grammes et l'apport est calculé au prorata —
  calories, protéines, glucides, lipides.
- **Recherche par nom** : « sky » retrouve le skyr mangé il y a deux jours, à réinscrire en un
  tap, puis propose les produits d'Open Food Facts. L'historique passe devant : on remange
  surtout les mêmes choses, et il répond sans réseau.
- **Historique des repas** : les flèches de l'onglet Repas remontent les jours passés, et la date
  ouvre un calendrier. Un aliment d'un jour passé se remange aujourd'hui en un tap.
- **Saisie libre** : pour la cuisine maison ou un produit absent de la base, avec macros optionnelles.
- **Accueil** : bilan calorique du jour (ingéré / brûlé / net), macros face aux objectifs, volume
  soulevé, progression vers l'objectif, historique des 7 derniers jours.
- **Profil** : objectif calorique et macros **calculés** à partir de quelques questions
  (pas quotidiens, séances, intensités, rythme de perte visé) ; poids repris de Health Connect.

### Estimation des calories brûlées

Formule MET (Compendium of Physical Activities), la même que celle des trackers grand public :

```
kcal = MET × 3,5 × poids(kg) ÷ 200 × durée(min)
```

La musculation compte pour un MET de 5,0 ; chaque activité cardio a le sien (course 9,8 ·
corde à sauter 11,0 · rameur 7,0…). C'est une estimation, pas une mesure médicale.

## Stack technique

| | |
|---|---|
| Langage | Kotlin 2.0 |
| UI | Jetpack Compose + Material 3, palette « bento » (clair / sombre au choix) |
| Navigation | Navigation Compose (4 onglets + écrans de détail) |
| Base de données | Room (SQLite) |
| Préférences | DataStore |
| Catalogue | JSON embarqué dans les assets, chargé en mémoire au lancement |
| Scan | CameraX + ML Kit (barcode-scanning groupé, fonctionne sans Play Services) |
| Nutrition | API Open Food Facts v2 en lecture, `HttpURLConnection`, cache Room |
| Santé | Health Connect (écriture séances, calories et nutrition ; lecture du poids et des séances) |
| Rappels | WorkManager |
| Repas dictés | file récupérée sur le serveur Kazis (réseau privé, jeton partagé) |
| Build | Gradle 8.11 + AGP 8.7, `minSdk 26`, `targetSdk 35` |

Architecture : `data` (entités Room, DAO, catalogue, repository) → `ui` (ViewModel exposant des
`StateFlow`) → écrans Compose sans état. Le `RepfuelRepository` est la seule porte d'entrée vers
les données : c'est le seul fichier à changer le jour où le stockage évolue.

## Démarrer

Prérequis : [Android Studio](https://developer.android.com/studio) (version récente) et un JDK 17.

```bash
git clone https://github.com/Kaz229/repfuel-android.git
cd repfuel-android
./gradlew assembleDebug              # génère app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest          # tests unitaires (calculs, parsing des réponses OFF)
./gradlew connectedDebugAndroidTest  # tests sur appareil : journal alimentaire de bout en bout
```

Les tests instrumentés interrogent réellement Open Food Facts. Sans connexion, ils n'échouent pas
mais tracent leur abandon dans logcat (`FoodJournalTest`).

Dans Android Studio : `File > Open`, sélectionner le dossier, puis **Run** sur un émulateur ou un
téléphone en mode développeur.

L'APK de debug est aussi produit par la CI GitHub Actions à chaque push
(onglet *Actions* → artefact `repfuel-debug-apk`).

### Version à installer sur le téléphone

`./gradlew assembleRelease` produit `app/build/outputs/apk/release/app-release.apk`, signé avec la
clé personnelle du projet. Cette clé et ses mots de passe vivent à la racine du dépôt, **hors git** ;
sans eux la version finale n'est pas signée. Toutes les versions doivent porter la même clé, sinon
Android refuse de les installer par-dessus : en garder une copie à l'abri.

## Structure

```
app/src/main/
├── assets/exercises.json          # catalogue des 1324 exercices (FR)
└── java/com/kaz229/fittrack/
    ├── MainActivity.kt
    ├── data/
    │   ├── Model.kt               # Session, ExerciseSet, Meal, bilans
    │   ├── Nutrition.kt           # FoodProduct, portions, macros et objectifs
    │   ├── OpenFoodFacts.kt       # client de lecture de l'API + parsing
    │   ├── HealthConnect.kt       # export des séances et repas, lecture du poids
    │   ├── Kazis.kt               # repas dictés, sauvegarde et restauration
    │   ├── SessionReminder.kt     # rappel quand une séance reste ouverte
    │   ├── Exercise.kt            # exercice du catalogue + libellés FR
    │   ├── ExerciseCatalog.kt     # chargement, recherche, filtres
    │   ├── Activities.kt          # activités cardio (MET) et calcul des calories
    │   ├── treadmill/             # tapis connecté
    │   │   ├── Ftms.kt            # protocole FTMS : décodage des trames, commandes (Kotlin pur)
    │   │   ├── PaceAnalysis.kt    # enregistrement, allure, kilomètres, calories ACSM (Kotlin pur)
    │   │   └── TreadmillBle.kt    # liaison Bluetooth : recherche, connexion, file GATT
    │   ├── Daos.kt                # requêtes Room
    │   ├── RepfuelDatabase.kt
    │   ├── UserPreferences.kt     # poids + objectif (DataStore)
    │   └── RepfuelRepository.kt  # toute la logique métier
    └── ui/
        ├── RepfuelApp.kt         # navigation et onglets
        ├── RepfuelViewModel.kt
        ├── TreadmillViewModel.kt  # séance sur tapis : enregistrement et pilotage
        ├── Format.kt              # affichage des poids, volumes et dates
        ├── theme/Theme.kt
        └── screens/               # Accueil, Séances, Séance, Exercices, Fiche, Repas, Scan, Profil
```

## Données des exercices

Le catalogue provient de [hasaneyldrm/exercises-dataset](https://github.com/hasaneyldrm/exercises-dataset),
dont **les données** (noms, groupes musculaires, matériel, consignes multilingues) sont publiées
sous licence MIT. `assets/exercises.json` en est un extrait : identifiant, nom, groupe musculaire,
matériel, muscles ciblés et consignes en français.

Les **images et GIFs** de ce jeu de données appartiennent à [Gym visual](https://gymvisual.com/) et
ne sont pas redistribuables sans licence propre : ils ne sont donc **pas** embarqués ici.

Les **photos** viennent de [free-exercise-db](https://github.com/yuhonas/free-exercise-db), dans le
domaine public (Unlicense) : deux photos par exercice, position de départ et d'arrivée, réduites
à 360 px en WebP dans `assets/photos/` (environ 5 Mo). Les deux catalogues ne nomment pas les
exercices de la même façon : un exercice n'a de photo que si les noms concordent sans ambiguïté
(même matériel, mêmes mots discriminants comme « incline », « one arm » ou « seated »), soit 378
exercices sur 1 324, dont les plus courants. Le champ `photo` d'`exercises.json` donne le préfixe
des fichiers.

## Données nutritionnelles

Les produits scannés viennent d'[Open Food Facts](https://world.openfoodfacts.org), base
alimentaire ouverte et collaborative. Ses données sont publiées sous licence
[ODbL](https://opendatacommons.org/licenses/odbl/) ; elles sont renseignées par des contributeurs
et peuvent être incomplètes ou erronées.

L'API est utilisée en lecture seule, sans authentification, avec un User-Agent identifiant l'app
comme sa politique d'usage l'exige. Elle limite les lectures à **15 requêtes par minute et par IP** :
le cache local des produits déjà scannés sert autant à respecter cette limite qu'à fonctionner
hors ligne.

## Idées pour la suite

- Modèles de séances récurrentes (Push / Pull / Legs) à charger en un tap.
- Chronomètre de repos entre les séries.
- Graphiques de progression par exercice et courbe de poids.
- Réutiliser un produit déjà scanné sans rescanner (liste des aliments récents).
- Typage des séries (échauffement, échec, drop-set) pour un volume plus juste.
- Export / import CSV.
