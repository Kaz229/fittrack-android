# Journal des versions

Numérotation `MAJEUR.MINEUR.CORRECTIF`. Le numéro vit dans `app/build.gradle.kts`
(`versionName`), et `versionCode` s'incrémente de un à chaque version publiée.

## Non publié

### Nouveautés
- Les **noms des 1 324 exercices sont en français** (« Tirage vertical à la poulie », « Curl incliné aux haltères »…). Le nom anglais d'origine reste indexé : chercher « pulldown » ou « tirage » trouve le même exercice, avec ou sans accents.

## 1.6.0 (2026-12-15)

### Nouveautés
- Le catalogue d'exercices s'affiche **en grille**, photos en grand. Un bouton repasse en liste, et le choix est retenu.
- **Tes exercices habituels en tête** : les plus pratiqués d'abord, avec le nombre de séances (« 16× »), puis ceux qui ont une photo. Vrai aussi dans le choix d'un exercice pendant une séance.
- Chaque **partie du corps a sa silhouette** : la zone travaillée ressort en couleur (le dos se reconnaît à sa colonne, le cardio à son cœur). Les exercices sans photo l'affichent à la place.
- Recherche et filtres défilent avec les exercices, pour laisser la place aux cartes.

## 1.5.0 (2026-12-15)

### Nouveautés
- Les exercices ont enfin des **photos** : une vignette dans le catalogue, et sur la fiche la position de départ et celle d'arrivée en alternance. Elles viennent de [free-exercise-db](https://github.com/yuhonas/free-exercise-db), dans le domaine public, et sont embarquées dans l'app : aucune connexion nécessaire. 378 exercices sur 1 324 en ont, dont les plus courants ; les autres gardent un pictogramme, faute de photo libre dont le nom corresponde sans ambiguïté.

### Corrections
- La recherche d'exercices ne fige plus la saisie : le filtrage des 1 324 exercices se fait hors du fil principal, sur un index sans accents calculé une seule fois.

## 1.4.1 (2026-12-15)

### Corrections
- L'icône porte désormais un **haltère** à la place de la jauge : en petit, sur l'écran d'accueil ou dans une notification, la jauge ne se lisait plus que comme un trait courbe.

## 1.4.0 (2026-12-15)

### Nouveautés
- **FitTrack devient Repfuel** : « reps » pour l'entraînement, « fuel » pour ce qu'on mange. Nouveau nom, nouvelle icône, même app : l'identifiant interne ne change pas, la mise à jour garde toutes les données, et la sauvegarde Kazis continue de fonctionner sans rien régler.

## 1.3.0 (2026-12-14)

### Nouveautés
- **Chronomètre de repos** : il démarre à chaque série ajoutée, collé en bas de la séance. ±15 s ou « Passer » ; la durée réglée devient celle des repos suivants (90 s au départ). Le décompte s'affiche aussi dans les notifications, et le téléphone **vibre à la fin même écran éteint**.
- **Courbe de progression** sur la fiche de chaque exercice : la meilleure valeur de chaque séance, en charge max ou en 1RM estimé (formule d'Epley), avec le gain depuis la première séance.
- **Volume par semaine** en tête des séances, sur 12 semaines, comparé à la moyenne des semaines d'avant. Tant que la semaine en cours est vide, la carte parle de la précédente.

## 1.2.0 (2026-12-01)

### Nouveautés
- **Historique des repas** : l'onglet Repas remonte les jours passés (flèches ‹ ›, ou calendrier en touchant la date). Le journal, les calories et les macros s'affichent pour le jour choisi.
- Un aliment d'un jour passé se **remange aujourd'hui** en un tap (↻), au même moment de la journée.
- **Tapis connecté** : connexion Bluetooth directe à un tapis FTMS, enregistrement de la séance seconde par seconde (vitesse, distance, inclinaison, cardio), sans passer par l'appli du fabricant ni par Health Connect, qui n'en reçoivent qu'un résumé.
- **Analyse d'allure** d'une séance sur tapis : allure moyenne, meilleure minute, kilomètre par kilomètre et courbe de vitesse.
- **Pilotage du tapis** depuis l'app : marche, pause, arrêt, vitesse (± 0,5 km/h et raccourcis 4 · 6 · 8 · 10) et inclinaison. Chaque consigne est bornée à ce que le tapis déclare accepter.
- Calories d'une séance sur tapis calculées d'après la vitesse et l'inclinaison réelles (équations ACSM), et non plus un MET fixe.
- Écran de diagnostic : les trames brutes reçues du tapis, à copier.

### Corrections
- L'icône de l'onglet Exercices se retourne dans les langues écrites de droite à gauche, et la compilation ne remonte plus d'avertissement (merci à Doomguy-BFG9000, #15).

## 1.1.1 (2026-11-02)

### Corrections
- Les macros proposées étaient intenables en cas de surpoids : rapportées au poids total, protéines et lipides mangeaient presque tout l'objectif et ne laissaient qu'une cinquantaine de grammes de glucides. Les protéines suivent maintenant un poids de référence plafonné — la masse grasse n'a pas de besoin protéique — et les lipides sont une part des calories, non un montant par kilo. Pour 126 kg à 2 353 kcal : 186 g de protéines, 237 g de glucides et 73 g de lipides, contre 277 / 57 / 113 avant.

## 1.1.0 (2026-11-02)

### Nouveautés
- Une ligne du journal se **déplace d'un repas à l'autre** sans la ressaisir.
- **Calcul des besoins** à partir d'un questionnaire : taille, âge, sexe, pas quotidiens, séances de salle et sorties cardio avec leurs intensités, objectif. L'objectif calorique et les macros s'en déduisent et s'appliquent d'un bouton.
- Pour une perte, le rythme hebdomadaire visé se choisit. L'app dit la perte **réellement atteignable** : quand le rythme demandé passerait sous le minimum vital, la cible est bornée et l'écart annoncé.
- Le **poids est repris de Health Connect** à chaque lancement — celui qu'écrit la balance.

### Corrections
- Plus de bandeau en haut des onglets : la barre épouse le fond.
- Les champs numériques du questionnaire gardaient mal le curseur ; « 180 » pouvait s'afficher « 801 ».

## 1.0.0 (2026-11-02)

Première version complète : l'application couvre désormais la salle et la nutrition
de bout en bout, et ses données ne vivent plus uniquement sur le téléphone.

### Salle
- Séances de musculation : exercices pris dans un catalogue de 1324 entrées, séries en
  répétitions × kilos, volume calculé en direct, record personnel et historique par exercice.
- Cardio et sport : une activité, une durée, calories estimées par la formule MET.
- Rappel au bout de dix minutes sans nouvelle série : une séance laissée ouverte fausse sa
  durée et ses calories.
- Les séances enregistrées dans une autre application (Lyfta, une montre) sont reprises via
  Health Connect. Quand la même séance arrive deux fois — Lyfta la relaie sur Strava, qui
  l'écrit à son tour — seule celle de l'application où elle a été saisie est gardée.

### Nutrition
- Calories **et macros** : protéines, glucides, lipides, avec leurs objectifs journaliers.
- Scan du code-barres (CameraX et ML Kit), valeurs nutritionnelles reprises d'Open Food Facts
  et mises en cache pour rester consultables hors ligne.
- Saisie du code au clavier quand la caméra ne peut pas lire l'étiquette, avec vérification de
  la clé de contrôle avant toute requête.
- Recherche par nom : les aliments déjà enregistrés passent devant — « sky » retrouve le skyr
  d'avant-hier, qui se réinscrit en un tap — puis viennent les produits d'Open Food Facts.
- Saisie libre pour la cuisine maison, macros optionnelles.

### Échanges
- **Health Connect** : écriture des séances, des calories brûlées et de la nutrition ; lecture
  du poids et des séances venues d'ailleurs.
- **Kazis** : les repas dictés à l'assistant (Telegram ou MCP) arrivent dans le journal, et
  séances, séries et repas sont sauvegardés sur le serveur personnel — la seule copie des
  charges hors du téléphone. Restauration sur une installation neuve.

### Apparence
- Direction « bento » : un seul accent vif pour les calories, trois teintes sourdes pour les
  macros, contrastes au-dessus du seuil AA dans les deux thèmes.
- Thème clair ou sombre au choix, ou celui du système.

### Ce que la version ne fait pas encore
- Pas de modèles de séances récurrentes, pas de chronomètre de repos, pas de graphiques de
  progression par exercice.
- Pas d'illustrations d'exercices : les médias du jeu de données d'origine ne sont pas
  redistribuables.
- L'APK est signé avec la clé de debug ; une version release signée reste à produire.
