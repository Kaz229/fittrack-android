package com.kaz229.fittrack.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kaz229.fittrack.data.DailySummary
import com.kaz229.fittrack.data.Exercise
import com.kaz229.fittrack.data.ExerciseBlock
import com.kaz229.fittrack.data.ExerciseCatalog
import com.kaz229.fittrack.data.ExerciseSet
import com.kaz229.fittrack.data.RepfuelRepository
import com.kaz229.fittrack.data.FoodLookup
import com.kaz229.fittrack.data.FoodProduct
import com.kaz229.fittrack.data.FoodSearch
import com.kaz229.fittrack.data.HealthConnectAvailability
import com.kaz229.fittrack.data.KazisBackup
import com.kaz229.fittrack.data.KazisFetch
import com.kaz229.fittrack.data.KazisRestore
import com.kaz229.fittrack.data.KazisSettings
import com.kaz229.fittrack.data.Labels
import com.kaz229.fittrack.data.MacroGoals
import com.kaz229.fittrack.data.MacroTotals
import com.kaz229.fittrack.data.Needs
import com.kaz229.fittrack.data.NeedsProfile
import com.kaz229.fittrack.data.computeNeeds
import com.kaz229.fittrack.data.Meal
import com.kaz229.fittrack.data.MealType
import com.kaz229.fittrack.data.CatalogLayout
import com.kaz229.fittrack.data.RestTimer
import com.kaz229.fittrack.data.Session
import com.kaz229.fittrack.data.WeekVolume
import com.kaz229.fittrack.data.ThemeChoice
import com.kaz229.fittrack.data.SyncResult
import com.kaz229.fittrack.data.UserProfile
import com.kaz229.fittrack.data.treadmill.PaceAnalysis
import com.kaz229.fittrack.data.treadmill.PaceAnalyzer
import com.kaz229.fittrack.data.treadmill.PacePoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Ce que l'écran « Exercices » affiche : la liste filtrée et les filtres disponibles. */
data class CatalogState(
    val exercises: List<Exercise> = emptyList(),
    val bodyParts: List<String> = emptyList(),
    val equipments: List<String> = emptyList(),
    val query: String = "",
    val bodyPart: String? = null,
    val equipment: String? = null,
    val loading: Boolean = true,
    /** Nombre de séances par exercice déjà pratiqué. */
    val usage: Map<String, Int> = emptyMap(),
    val layout: CatalogLayout = CatalogLayout.GRID,
)

/** Ce que l'écran de recherche d'aliments affiche. */
data class FoodSearchState(
    val query: String = "",
    val searching: Boolean = false,
    val history: List<Meal> = emptyList(),
    val products: List<FoodProduct> = emptyList(),
) {
    val isEmpty: Boolean get() = history.isEmpty() && products.isEmpty()
}

/** Ce que l'écran « repas dictés » doit afficher. */
data class KazisState(
    val settings: KazisSettings = KazisSettings(),
    val fetching: Boolean = false,
    val lastResult: KazisFetch? = null,
    val backingUp: Boolean = false,
    val lastBackupEpochSecond: Long? = null,
    val lastBackupResult: KazisBackup? = null,
    val restoring: Boolean = false,
    val lastRestoreResult: KazisRestore? = null,
)

/** Ce que l'écran Health Connect doit afficher. */
data class HealthState(
    val availability: HealthConnectAvailability = HealthConnectAvailability.UNSUPPORTED,
    val permissionsGranted: Boolean = false,
    val syncing: Boolean = false,
    val lastSyncEpochSecond: Long? = null,
    val lastResult: SyncResult? = null,
)

/** Pourquoi un code-barres scanné n'a rien donné. */
enum class ScanError { NOT_FOUND, NO_NUTRITION, NETWORK }

/**
 * État de l'écran de scan. Tant que [product] est null et qu'aucune [error] n'est
 * remontée, la caméra reste active et cherche un code-barres.
 */
data class ScanState(
    val searching: Boolean = false,
    val barcode: String? = null,
    val product: FoodProduct? = null,
    val fromCache: Boolean = false,
    val error: ScanError? = null,
) {
    /** La caméra doit s'arrêter dès qu'un code a été capté, succès ou échec. */
    val cameraActive: Boolean get() = !searching && product == null && error == null
}

/** La fiche d'un exercice : sa description et ce que l'utilisateur y a déjà fait. */
data class ExerciseDetail(
    val exercise: Exercise,
    val history: List<ExerciseSet>,
    val bestSet: ExerciseSet?,
)

@OptIn(ExperimentalCoroutinesApi::class)
class RepfuelViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = RepfuelRepository.get(application)
    private val today: LocalDate = LocalDate.now()

    /** « Dimanche 2 novembre », pour l'en-tête de l'accueil. */
    val todayLabel: String = today
        .format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH))
        .replaceFirstChar { it.uppercase() }

    // --- Catalogue d'exercices ----------------------------------------------

    private val allExercises = MutableStateFlow<List<Exercise>>(emptyList())
    private val query = MutableStateFlow("")
    private val bodyPartFilter = MutableStateFlow<String?>(null)
    private val equipmentFilter = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch { allExercises.value = repository.exercises.all() }
    }

    /** Filtrer 1324 exercices à chaque lettre se fait hors du fil principal, pour ne pas figer la saisie. */
    private val usage = repository.exerciseUsage()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val catalogLayout = repository.catalogLayout
        .stateIn(viewModelScope, SharingStarted.Eagerly, CatalogLayout.GRID)

    private val filteredExercises = combine(
        allExercises,
        query,
        bodyPartFilter,
        equipmentFilter,
        usage,
    ) { exercises, text, bodyPart, equipment, counts ->
        ExerciseCatalog.rank(ExerciseCatalog.filter(exercises, text, bodyPart, equipment), counts)
    }.flowOn(Dispatchers.Default)

    private val catalogExtras = combine(filteredExercises, usage, catalogLayout) { list, counts, layout ->
        Triple(list, counts, layout)
    }

    // Le texte saisi vient directement de [query], jamais du résultat filtré : sinon le
    // champ attendrait le filtrage et le curseur sauterait.
    val catalog: StateFlow<CatalogState> = combine(
        allExercises,
        query,
        bodyPartFilter,
        equipmentFilter,
        catalogExtras,
    ) { exercises, text, bodyPart, equipment, (filtered, counts, layout) ->
        CatalogState(
            exercises = filtered,
            usage = counts,
            layout = layout,
            bodyParts = exercises.map { it.bodyPart }.distinct().sortedBy(Labels::bodyPart),
            equipments = exercises.map { it.equipment }.distinct().sortedBy(Labels::equipment),
            query = text,
            bodyPart = bodyPart,
            equipment = equipment,
            loading = exercises.isEmpty(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CatalogState())

    /** Index des exercices par identifiant, pour afficher les séries sans reparcourir la liste. */
    val exercisesById: StateFlow<Map<String, Exercise>> = allExercises
        .map { list -> list.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun setCatalogLayout(layout: CatalogLayout) = viewModelScope.launch {
        repository.setCatalogLayout(layout)
    }

    fun onQueryChange(value: String) { query.value = value }

    fun onBodyPartFilter(value: String?) { bodyPartFilter.value = value }

    fun onEquipmentFilter(value: String?) { equipmentFilter.value = value }

    // --- Fiche exercice ------------------------------------------------------

    private val selectedExerciseId = MutableStateFlow<String?>(null)

    val exerciseDetail: StateFlow<ExerciseDetail?> = combine(
        selectedExerciseId,
        allExercises,
    ) { id, exercises -> exercises.firstOrNull { it.id == id } }
        .flatMapLatest { exercise ->
            if (exercise == null) {
                flowOf(null)
            } else {
                combine(
                    repository.exerciseHistory(exercise.id),
                    repository.exerciseBestSet(exercise.id),
                ) { history, best -> ExerciseDetail(exercise, history, best) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun selectExercise(exerciseId: String) { selectedExerciseId.value = exerciseId }

    // --- Séance ouverte ------------------------------------------------------

    private val openSessionId = MutableStateFlow<Long?>(null)

    val openSession: StateFlow<Session?> = openSessionId
        .flatMapLatest { id -> if (id == null) flowOf(null) else repository.session(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val openSessionBlocks: StateFlow<List<ExerciseBlock>> = openSessionId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.sessionBlocks(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** L'analyse d'allure d'une séance sur tapis connecté, null pour les autres séances. */
    val openSessionPace: StateFlow<PaceAnalysis?> = openSessionId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.treadmillSamples(id) }
        .map { samples ->
            PaceAnalyzer.analyze(
                samples.map {
                    PacePoint(it.second, it.speedKmh, it.distanceM, it.inclinePercent, it.heartRate)
                },
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun openSession(sessionId: Long) { openSessionId.value = sessionId }

    /** Crée une séance salle puis rappelle [onCreated] avec son identifiant, pour naviguer. */
    fun startGymSession(onCreated: (Long) -> Unit) = viewModelScope.launch {
        val id = repository.startGymSession(today)
        openSessionId.value = id
        onCreated(id)
    }

    fun addSet(exerciseId: String, reps: Int, weightKg: Double) = viewModelScope.launch {
        openSessionId.value?.let { repository.addSet(it, exerciseId, reps, weightKg) }
        // Une série posée, le repos commence
        setRest(RestTimer.start(restSeconds.value, System.currentTimeMillis()))
    }

    fun deleteSet(set: ExerciseSet) = viewModelScope.launch { repository.deleteSet(set) }

    fun finishGymSession(durationMinutes: Int, note: String) = viewModelScope.launch {
        openSessionId.value?.let { repository.finishGymSession(it, durationMinutes, note) }
        skipRest()
    }

    // --- Repos entre deux séries ---------------------------------------------

    private val _restTimer = MutableStateFlow<RestTimer?>(null)
    val restTimer: StateFlow<RestTimer?> = _restTimer

    private val restSeconds: StateFlow<Int> = repository.restSeconds
        .stateIn(viewModelScope, SharingStarted.Eagerly, RestTimer.DEFAULT_SECONDS)

    private fun setRest(timer: RestTimer?) {
        _restTimer.value = timer
        repository.scheduleRestAlarm(timer)
    }

    /** ±15 s. La durée ainsi réglée devient celle des repos suivants. */
    fun adjustRest(deltaSeconds: Int) {
        val current = _restTimer.value ?: return
        val adjusted = current.adjusted(deltaSeconds, System.currentTimeMillis())
        setRest(adjusted)
        adjusted?.let { timer -> viewModelScope.launch { repository.setRestSeconds(timer.totalSeconds) } }
    }

    fun skipRest() = setRest(null)

    /**
     * Le décompte affiché est arrivé à zéro. On n'annule pas l'alarme : c'est elle qui
     * fait vibrer, et elle peut partir quelques millisecondes après l'écran.
     */
    fun onRestOver() { _restTimer.value = null }

    // --- Progression ---------------------------------------------------------

    val weeklyVolume: StateFlow<List<WeekVolume>> = repository.weeklyVolume(today, weeks = 12)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // --- Scan d'un code-barres alimentaire -----------------------------------

    private val _scan = MutableStateFlow(ScanState())
    val scan: StateFlow<ScanState> = _scan

    /**
     * Appelé par l'analyseur d'images à chaque code-barres reconnu. La caméra en
     * envoie plusieurs par seconde : on ignore tout ce qui arrive dès qu'une
     * recherche est lancée, sinon on épuiserait le quota d'Open Food Facts.
     */
    fun onBarcodeScanned(barcode: String) {
        if (!_scan.value.cameraActive) return
        _scan.value = ScanState(searching = true, barcode = barcode)
        viewModelScope.launch {
            _scan.value = when (val result = repository.lookupFood(barcode, today)) {
                is FoodLookup.Found -> ScanState(
                    barcode = barcode,
                    product = result.product,
                    fromCache = result.fromCache,
                )
                FoodLookup.NotFound -> ScanState(barcode = barcode, error = ScanError.NOT_FOUND)
                FoodLookup.NoNutrition ->
                    ScanState(barcode = barcode, error = ScanError.NO_NUTRITION)
                FoodLookup.NetworkError -> ScanState(barcode = barcode, error = ScanError.NETWORK)
            }
        }
    }

    /** Remet la caméra en recherche : nouveau scan, ou abandon de l'écran. */
    fun resetScan() { _scan.value = ScanState() }

    /** Enregistre la portion pesée du produit scanné, puis libère l'écran de scan. */
    fun addScannedFood(grams: Double, mealType: MealType) = viewModelScope.launch {
        val product = _scan.value.product ?: return@launch
        repository.addFoodMeal(product, grams, mealType, today)
        _scan.value = ScanState()
    }

    // --- Recherche d'aliments ------------------------------------------------

    private val foodQuery = MutableStateFlow("")
    private val foodSearching = MutableStateFlow(false)
    private val foodResults = MutableStateFlow(FoodSearch())

    val foodSearch: StateFlow<FoodSearchState> = combine(
        foodQuery,
        foodSearching,
        foodResults,
    ) { query, searching, results ->
        FoodSearchState(query, searching, results.history, results.products)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FoodSearchState())

    private var searchJob: Job? = null

    fun onFoodQueryChange(value: String) {
        foodQuery.value = value
        searchJob?.cancel()
        if (value.trim().length < 2) {
            foodResults.value = FoodSearch()
            foodSearching.value = false
            return
        }
        searchJob = viewModelScope.launch {
            // Laisser finir la frappe : sans cela, chaque lettre partirait en requête
            delay(350)
            foodSearching.value = true
            foodResults.value = repository.searchFoods(value)
            foodSearching.value = false
        }
    }

    fun repeatMeal(meal: Meal, mealType: MealType) = viewModelScope.launch {
        repository.repeatMeal(meal, mealType, today)
    }

    /** Un produit choisi dans la recherche rejoint l'écran de pesée, comme après un scan. */
    fun selectSearchedProduct(product: FoodProduct) {
        _scan.value = ScanState(barcode = product.barcode, product = product, fromCache = true)
    }

    // --- Repas dictés à Kazis ------------------------------------------------

    private val kazisFetching = MutableStateFlow(false)
    private val kazisResult = MutableStateFlow<KazisFetch?>(null)

    private val backingUp = MutableStateFlow(false)
    private val backupResult = MutableStateFlow<KazisBackup?>(null)
    private val restoring = MutableStateFlow(false)
    private val restoreResult = MutableStateFlow<KazisRestore?>(null)

    val kazis: StateFlow<KazisState> = combine(
        repository.kazisSettings,
        kazisFetching,
        kazisResult,
        combine(backingUp, restoring, restoreResult) { saving, loading, restored ->
            Triple(saving, loading, restored)
        },
        combine(repository.lastKazisBackup, backupResult) { last, result -> last to result },
    ) { settings, fetching, result, progress, backup ->
        KazisState(
            settings = settings,
            fetching = fetching,
            lastResult = result,
            backingUp = progress.first,
            lastBackupEpochSecond = backup.first,
            lastBackupResult = backup.second,
            restoring = progress.second,
            lastRestoreResult = progress.third,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KazisState())

    init {
        viewModelScope.launch {
            // Au lancement : ce qui a été dicté pendant qu'on n'avait pas l'app sous la
            // main, puis la sauvegarde de ce que le téléphone est seul à détenir.
            repository.fetchKazisMeals(today)
            repository.backupToKazis()
            // La balance écrit dans Health Connect : le poids du profil doit suivre
            repository.refreshWeightFromHealth()
        }
    }

    fun restoreFromKazis() = viewModelScope.launch {
        restoring.value = true
        restoreResult.value = repository.restoreFromKazis()
        restoring.value = false
    }

    fun backupToKazis() = viewModelScope.launch {
        backingUp.value = true
        backupResult.value = repository.backupToKazis()
        backingUp.value = false
    }

    fun saveKazisSettings(settings: KazisSettings) = viewModelScope.launch {
        repository.setKazisSettings(settings)
        kazisResult.value = null
    }

    fun fetchKazisMeals() = viewModelScope.launch {
        kazisFetching.value = true
        kazisResult.value = repository.fetchKazisMeals(today)
        kazisFetching.value = false
    }

    // --- Health Connect ------------------------------------------------------

    private val healthSyncing = MutableStateFlow(false)
    private val healthPermissions = MutableStateFlow(false)
    private val healthResult = MutableStateFlow<SyncResult?>(null)

    val health: StateFlow<HealthState> = combine(
        healthSyncing,
        healthPermissions,
        healthResult,
        repository.lastHealthSync,
    ) { syncing, granted, result, lastSync ->
        HealthState(
            availability = repository.healthConnectAvailability(),
            permissionsGranted = granted,
            syncing = syncing,
            lastSyncEpochSecond = lastSync,
            lastResult = result,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HealthState())

    /** À rappeler au retour de l'écran d'autorisations, qui ne renvoie pas de résultat fiable. */
    fun refreshHealthPermissions() = viewModelScope.launch {
        healthPermissions.value = repository.healthConnectPermissionsGranted()
    }

    fun syncHealthConnect() = viewModelScope.launch {
        healthSyncing.value = true
        healthResult.value = repository.syncHealthConnect(today)
        healthPermissions.value = repository.healthConnectPermissionsGranted()
        healthSyncing.value = false
    }

    /** Reprend dans le profil le poids relu depuis Health Connect. */
    fun applyWeightFromHealth(weightKg: Double) = viewModelScope.launch {
        repository.setWeight(weightKg)
        healthResult.value = null
    }

    // --- Séances, repas, bilans ---------------------------------------------

    val needsProfile: StateFlow<NeedsProfile> = repository.needsProfile
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NeedsProfile())

    /** Les besoins recalculés à chaque réponse, pour que l'écran montre l'effet tout de suite. */
    val needs: StateFlow<Needs?> = combine(
        repository.needsProfile,
        repository.profile,
    ) { answers, profile -> computeNeeds(answers, profile.weightKg) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setNeedsProfile(value: NeedsProfile) = viewModelScope.launch {
        repository.setNeedsProfile(value)
    }

    fun applyComputedNeeds() = viewModelScope.launch {
        needs.value?.let { repository.applyComputedNeeds(it) }
    }

    /** Relit le poids écrit par la balance dans Health Connect. */
    fun refreshWeightFromHealth() = viewModelScope.launch { repository.refreshWeightFromHealth() }

    val theme: StateFlow<ThemeChoice> = repository.theme
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeChoice.SYSTEM)

    fun setTheme(choice: ThemeChoice) = viewModelScope.launch { repository.setTheme(choice) }

    val profile: StateFlow<UserProfile> = repository.profile
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserProfile())

    val todaySummary: StateFlow<DailySummary> = repository.summaryForDay(today)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            DailySummary(today.toEpochDay(), 0, 0),
        )

    val lastWeek: StateFlow<List<DailySummary>> = repository.recentSummaries(today, days = 7)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val todayVolume: StateFlow<Double> = repository.volumeForDay(today)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0.0)

    val todaySetCount: StateFlow<Int> = repository.setCountForDay(today)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val sessions: StateFlow<List<Session>> = repository.allSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val todayMeals: StateFlow<List<Meal>> = repository.mealsForDay(today)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val todayMacros: StateFlow<MacroTotals> = repository.macrosForDay(today)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MacroTotals())

    // --- Journal : le jour consulté ------------------------------------------

    /** Le jour affiché dans l'onglet Repas : aujourd'hui par défaut, jamais dans le futur. */
    private val _mealsDay = MutableStateFlow(today)
    val mealsDay: StateFlow<LocalDate> = _mealsDay

    val dayMeals: StateFlow<List<Meal>> = _mealsDay
        .flatMapLatest { repository.mealsForDay(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val dayMacros: StateFlow<MacroTotals> = _mealsDay
        .flatMapLatest { repository.macrosForDay(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MacroTotals())

    val todayDate: LocalDate get() = today

    fun showMealsDay(date: LocalDate) {
        _mealsDay.value = minOf(date, today)
    }

    /** Réinscrit aujourd'hui, au même moment de la journée, un aliment d'un jour passé. */
    fun repeatMealToday(meal: Meal) = repeatMeal(meal, MealType.byId(meal.mealType))

    fun addCardioSession(activityId: String, durationMinutes: Int, note: String) =
        viewModelScope.launch {
            repository.addCardioSession(activityId, durationMinutes, note, today)
        }

    fun deleteSession(session: Session) = viewModelScope.launch {
        repository.deleteSession(session)
    }

    fun addMeal(
        name: String,
        calories: Int,
        mealType: MealType,
        proteinG: Double = 0.0,
        carbsG: Double = 0.0,
        fatG: Double = 0.0,
    ) = viewModelScope.launch {
        repository.addMeal(name, calories, mealType, proteinG, carbsG, fatG, today)
    }

    fun deleteMeal(meal: Meal) = viewModelScope.launch { repository.deleteMeal(meal) }

    fun moveMeal(meal: Meal, mealType: MealType) = viewModelScope.launch {
        repository.moveMeal(meal, mealType)
    }

    fun setWeight(weightKg: Double) = viewModelScope.launch { repository.setWeight(weightKg) }

    fun setDailyCalorieGoal(goal: Int) = viewModelScope.launch {
        repository.setDailyCalorieGoal(goal)
    }

    fun setMacroGoals(goals: MacroGoals) = viewModelScope.launch {
        repository.setMacroGoals(goals)
    }
}
