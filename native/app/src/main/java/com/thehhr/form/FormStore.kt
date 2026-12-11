package com.thehhr.form

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.thehhr.form.data.ActiveWorkout
import com.thehhr.form.data.Catalog
import com.thehhr.form.data.DayLog
import com.thehhr.form.data.Defaults
import com.thehhr.form.data.DeviceStore
import com.thehhr.form.data.Exercise
import com.thehhr.form.data.Meal
import com.thehhr.form.data.MealEntry
import com.thehhr.form.data.Prefs
import com.thehhr.form.data.Profile
import com.thehhr.form.data.RecoveryDay
import com.thehhr.form.data.BodyDay
import com.thehhr.form.data.CheckIn
import com.thehhr.form.data.BloodPressure
import com.thehhr.form.data.Symptom
import com.thehhr.form.data.Medication
import com.thehhr.form.data.DoseLog
import com.thehhr.form.data.Habit
import com.thehhr.form.data.ManualDay
import com.thehhr.form.data.Fast
import com.thehhr.form.data.HealthLogic
import com.thehhr.form.data.WorkoutHeart
import com.thehhr.form.data.WorkoutSummary
import com.thehhr.form.data.ProgressLog
import com.thehhr.form.data.Rest
import com.thehhr.form.data.Routine
import com.thehhr.form.data.RoutineItem
import com.thehhr.form.data.SafVault
import com.thehhr.form.data.SetRow
import com.thehhr.form.data.VaultData
import com.thehhr.form.data.VaultFormat
import com.thehhr.form.data.WorkoutLogic
import com.thehhr.form.data.today
import com.thehhr.form.data.SKIPPED
import com.thehhr.form.data.isSkipPlaceholder
import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class VaultFile(val fileName: String) {
    Routines("routines.md"), Meals("meals.md"), TrainingLogs("training_logs.md"),
    NutritionDiary("nutrition_diary.md"), Config("config.md"), Health("health.md"),
}

sealed interface Status {
    data object Loading : Status
    data object NeedsFolder : Status
    data object Ready : Status
    data class Error(val message: String) : Status
}

/**
 * App state and the single vault writer. One instance per process (see [get]): the UI, notification
 * actions, reminders, the tile and the widget all share it, so there is never a second writer on the folder.
 * All mutations run on the main thread.
 */
class FormStore private constructor(val app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val vault = SafVault(app)
    val device = DeviceStore(app)
    lateinit var catalog: Catalog; private set
    lateinit var format: VaultFormat; private set

    var status by mutableStateOf<Status>(Status.Loading); private set
    /** Welcome finished (or not needed: the picked folder already had Form data). Drives welcome vs. tabs. */
    var onboarded by mutableStateOf(device.onboarded); private set
    fun finishOnboarding() { device.onboarded = true; onboarded = true }
    var data by mutableStateOf(VaultData()); private set
    // Restored straight away so rest +30s / skip from the notification work before the vault loads.
    var workout by mutableStateOf(device.loadWorkout()?.takeIf { System.currentTimeMillis() - it.startedAt < 18 * 3600_000L }); private set
    /** Back on the running workout tucks it away (the clock keeps running) and shows the tabs; a button brings it back. */
    var workoutHidden by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    /** An Undo for one [message] text (the snackbar shows Undo only while that text is up). Set with [say]. */
    var undo: Pair<String, () -> Unit>? = null
    fun say(text: String, undoAction: (() -> Unit)? = null) { undo = undoAction?.let { text to it }; message = text }
    /** The finished-workout screen; set by the Finish buttons, cleared by Done or back. */
    var finished by mutableStateOf<WorkoutSummary?>(null)
    /** Where an outside entry point (notification, shortcut, tile, widget) wants the UI to go: a tab name, or "library". */
    var pendingDestination by mutableStateOf<String?>(null)
    /** Pushed screens above the tabs. Lives with the store (not the composition) so recreation keeps them. */
    val nav = com.thehhr.form.ui.Nav()
    var themeMode by mutableStateOf(device.themeMode); private set
    var dynamicColor by mutableStateOf(device.dynamicColor); private set
    fun updateTheme(mode: String = themeMode, dynamic: Boolean = dynamicColor) {
        themeMode = mode; dynamicColor = dynamic; device.themeMode = mode; device.dynamicColor = dynamic
        syncOutside() // widget and the workout notification follow the new colours now, not at the next set
    }
    val folderName: String get() = vault.folderName()
    var floatingNav by mutableStateOf(device.floatingNav); private set
    fun useFloatingNav(on: Boolean) { floatingNav = on; device.floatingNav = on }
    /** The AI button shows only once a provider and key are set. */
    var aiReady by mutableStateOf(device.aiConfig.configured); private set
    fun saveAiConfig(c: com.thehhr.form.data.AiConfig) { device.aiConfig = c; aiReady = c.configured }

    /** Completes once the first load attempt ends (check [status] for the result). */
    private val ready = CompletableDeferred<Unit>()

    /** For receivers/tiles: waits for the vault, runs [block] on main, then writes immediately. */
    suspend fun <T> whenReady(timeoutMs: Long = 8_000, block: FormStore.() -> T): T? {
        withTimeoutOrNull(timeoutMs) { ready.await() } ?: return null
        if (status != Status.Ready) return null
        val r = withContext(Dispatchers.Main.immediate) { block() }
        flushNow()
        return r
    }

    fun launch(block: suspend CoroutineScope.() -> Unit) = scope.launch(block = block)

    companion object {
        @Volatile private var instance: FormStore? = null
        fun get(context: Context): FormStore = instance ?: synchronized(this) {
            instance ?: FormStore(context.applicationContext as Application).also { instance = it }
        }
    }

    /** What we last read from / wrote to each file; used to skip no-op writes and detect outside edits. */
    private val onDisk = mutableMapOf<VaultFile, String?>()
    private val pending = mutableMapOf<VaultFile, String>()
    private val backedUp = mutableSetOf<VaultFile>()
    private val writeLock = Mutex()
    private var flushJob: Job? = null

    init {
        scope.launch {
            catalog = withContext(Dispatchers.IO) {
                Catalog.parse(app.assets.open("data/exercises.js").bufferedReader().readText())
            }
            format = VaultFormat(catalog)
            if (vault.hasGrant()) load() else status = Status.NeedsFolder
            ready.complete(Unit)
            Reminders.schedule(app, device)
        }
    }

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var syncQueued = false

    /**
     * Everything outside the app UI that mirrors state: ongoing workout notification + rest alarm, home widget.
     * One store action can change state several times (logging a set: the set, the training log, the rest), so the
     * sync is queued once and runs after the action, not after every step (it rebuilt the notification 3× per set).
     */
    private fun syncOutside() {
        if (syncQueued) return
        syncQueued = true
        mainHandler.post { syncQueued = false; syncOutsideNow() }
    }

    private fun syncOutsideNow() {
        RestNotifier.sync(app, this)
        FormWidget.updateAll(app)
        // One reminder switch everywhere: config.md's workout-reminder (shared with the web app) drives it; the device
        // copy only lets the boot receiver re-arm without loading the vault.
        if (status == Status.Ready && device.reminderEnabled != data.prefs.workoutReminder) {
            device.reminderEnabled = data.prefs.workoutReminder
            Reminders.schedule(app, device)
        }
        if (workout != null) Reminders.cancel(app)
        WorkoutTile.refresh(app)
        if (status == Status.Ready) FormCalendar.sync(this) // not before load: an empty schedule would clear the calendar
    }

    fun exercise(id: String): Exercise? = catalog.byId(id)

    // ------------------------------------------------------------------ vault I/O

    /** Onboarding "skip": keep the vault in Documents/Form without picking a folder. */
    fun useLocalFolder() {
        scope.launch {
            flushNow()
            vault.useLocal()
            onDisk.clear(); backedUp.clear()
            load()
        }
    }

    fun onFolderPicked(uri: Uri) {
        scope.launch {
            flushNow()
            runCatching { vault.adopt(uri) }.onFailure { status = Status.Error("Couldn't get access: ${it.message}"); return@launch }
            onDisk.clear(); backedUp.clear()
            load()
        }
    }

    private suspend fun load() {
        status = Status.Loading
        try {
            val texts = withContext(Dispatchers.IO) { VaultFile.entries.associateWith { vault.read(it.fileName) } }
            if (texts.values.all { it == null }) {
                withContext(Dispatchers.IO) { vault.claimLocal() }
                data = VaultData(routines = Defaults.routines, meals = Defaults.meals)
                catalog.setCustoms(emptyList())
                VaultFile.entries.forEach { onDisk[it] = null; save(it) }
                message = "Created a new vault in ${vault.folderName()}"
            } else {
                data = parse(texts)
                onDisk.putAll(texts)
                if (!onboarded) finishOnboarding() // existing data: its settings are already set up, skip the setup pages
                val missing = texts.filterValues { it == null }.keys - VaultFile.Health // health.md is created on first write
                if (missing.isNotEmpty()) message = "Missing: ${missing.joinToString { it.fileName }}. Check your vault folder."
            }
            status = Status.Ready
            if (device.healthImportPending) { device.healthImportPending = false; scope.launch { message = HealthSync.importProfile(this@FormStore) } }
            device.lastAccent = data.prefs.accent
            HealthSync.syncRecovery(this)
            MedReminders.schedule(app, this)
            Fasting.schedule(app, this)
            putWorkout(workout?.takeIf { w -> data.routines.any { it.id == w.routineId } && recent(w) })
            completeExpiredSetTimer()
        } catch (e: Exception) {
            status = when (e.message) {
                "permission_lost" -> Status.NeedsFolder
                SafVault.LOCAL_TAKEN -> Status.Error("Documents/Form already has Form files from an earlier install, which Android won't let " +
                    "this install open directly. Tap Pick folder and choose Documents/Form to open them.")
                else -> Status.Error(e.message ?: "Vault load failed")
            }
        }
    }

    /** fix: the web app dropped a workout once the date changed (23:40 -> 00:10 lost it). Keep it for 18 h. */
    private fun recent(w: ActiveWorkout) = System.currentTimeMillis() - w.startedAt < 18 * 3600_000L

    private fun parse(texts: Map<VaultFile, String?>): VaultData {
        val cfg = format.parseConfig(texts[VaultFile.Config])
        val customs = catalog.registerCustoms(cfg.customExercises)
        val meals = format.parseMeals(texts[VaultFile.Meals])
        val base = VaultData(
            routines = format.parseRoutines(texts[VaultFile.Routines]),
            logs = format.parseTrainingLogs(texts[VaultFile.TrainingLogs]),
            meals = meals,
            history = format.parseNutritionDiary(texts[VaultFile.NutritionDiary]),
            health = format.parseHealth(texts[VaultFile.Health]),
            customExercises = customs,
        )
        return format.applyConfig(cfg, base)
    }

    private fun serialize(file: VaultFile, d: VaultData): String = when (file) {
        VaultFile.Routines -> format.writeRoutines(d.routines)
        VaultFile.Meals -> format.writeMeals(d.meals)
        VaultFile.TrainingLogs -> format.writeTrainingLogs(d.logs, d.prefs.units)
        VaultFile.NutritionDiary -> format.writeNutritionDiary(d.history)
        VaultFile.Health -> format.writeHealth(d.health)
        VaultFile.Config -> format.writeConfig(d)
    }

    private fun save(vararg files: VaultFile) {
        for (f in files) {
            val text = serialize(f, data)
            if (text == onDisk[f] && f !in pending) continue
            pending[f] = text
        }
        if (flushJob?.isActive != true) flushJob = scope.launch { delay(300); flushNow() }
    }

    /** Writes the latest content of every pending file. A save that arrives mid-write is picked up by the loop. */
    suspend fun flushNow() = writeLock.withLock {
        while (pending.isNotEmpty()) {
            val (file, text) = pending.entries.first()
            pending.remove(file)
            try {
                withContext(Dispatchers.IO) {
                    if (file !in backedUp) { onDisk[file]?.let { vault.backup(file.fileName, it) }; backedUp += file }
                    vault.write(file.fileName, text)
                }
                onDisk[file] = text
            } catch (e: Exception) {
                pending.putIfAbsent(file, text)
                message = "Couldn't save ${file.fileName}: ${e.message}"
                if (e.message == "permission_lost") status = Status.NeedsFolder
                return@withLock
            }
        }
    }

    fun onPause() { scope.launch { flushNow() } }

    /** Picks up edits made outside the app (another device syncing the folder, a text editor). */
    fun onResume() {
        // Re-arm both reminders: "Alarms & reminders" may have been turned on in system settings meanwhile.
        if (status == Status.Ready) { completeExpiredSetTimer(); HealthSync.syncRecovery(this); Reminders.schedule(app, device); MedReminders.schedule(app, this) }
        if (status != Status.Ready || pending.isNotEmpty()) return
        scope.launch {
            val texts = runCatching { withContext(Dispatchers.IO) { VaultFile.entries.associateWith { vault.read(it.fileName) } } }.getOrNull() ?: return@launch
            if (pending.isEmpty() && texts.any { (f, t) -> t != null && t != onDisk[f] }) {
                data = parse(texts); onDisk.putAll(texts)
                message = "Vault reloaded (changed outside the app)"
                syncOutside()
            }
        }
    }

    private fun update(vararg files: VaultFile, transform: (VaultData) -> VaultData) {
        data = transform(data)
        save(*files)
        syncOutside()
    }

    // ------------------------------------------------------------------ exercises

    fun toggleLike(id: String) = update(VaultFile.Config) { it.copy(liked = if (id in it.liked) it.liked - id else it.liked + id) }

    fun addCustomExercise(name: String, category: String, equipment: String, target: String, description: String): Exercise? {
        if (data.customExercises.any { it.name.equals(name.trim(), true) }) { message = "An exercise with that name exists"; return null }
        val e = catalog.normalizeCustom(mapOf("name" to name, "category" to category, "equipment" to equipment, "target" to target, "description" to description)) ?: return null
        val list = data.customExercises + e
        catalog.setCustoms(list)
        update(VaultFile.Config) { it.copy(customExercises = list) }
        return e
    }


    /** Edits a custom exercise in place (same id, so logs and routines keep pointing at it). */
    fun updateCustomExercise(id: String, name: String, category: String, equipment: String, target: String, description: String): Boolean {
        if (data.customExercises.any { it.id != id && it.name.equals(name.trim(), true) }) { message = "An exercise with that name exists"; return false }
        val e = catalog.normalizeCustom(mapOf("id" to id, "name" to name, "category" to category, "equipment" to equipment, "target" to target, "description" to description),
            taken = data.customExercises.map { it.id }.toSet() - id) ?: return false
        val list = data.customExercises.map { if (it.id == id) e else it }
        catalog.setCustoms(list)
        update(VaultFile.Config) { it.copy(customExercises = list) }
        return true
    }

    /** Removes a custom exercise, its tags, like and routine slots. Past logs stay (as the web app). */
    fun deleteCustomExercise(id: String) {
        val list = data.customExercises.filter { it.id != id }
        catalog.setCustoms(list)
        update(VaultFile.Config, VaultFile.Routines) { d ->
            d.copy(customExercises = list, exerciseTags = d.exerciseTags - id, liked = d.liked - id,
                routines = d.routines.map { r -> r.copy(items = r.items.filter { it.exerciseId != id }) })
        }
    }

    /** Tags for one exercise, cleaned like the web app (no , | #, 24 chars, 12 per exercise, no case-duplicates). */
    fun setTags(id: String, tags: List<String>) {
        val clean = tags.map { VaultFormat.sanitizeTagName(it) }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(com.thehhr.form.data.Limits.TAGS_PER_EXERCISE)
        update(VaultFile.Config) { d -> d.copy(exerciseTags = if (clean.isEmpty()) d.exerciseTags - id else d.exerciseTags + (id to clean)) }
    }

    /** Every tag in use, first spelling wins. */
    val allTags: List<String> get() = data.exerciseTags.values.flatten().distinctBy { it.lowercase() }.sortedBy { it.lowercase() }
    // ------------------------------------------------------------------ routines & schedule

    fun saveRoutine(r: Routine) = update(VaultFile.Routines, VaultFile.Config) { d ->
        val clean = format.sanitizeSupersets(r.copy(name = r.name.trim().take(40).ifEmpty { "Routine" }))
        d.copy(routines = if (d.routines.any { it.id == r.id }) d.routines.map { if (it.id == r.id) clean else it } else d.routines + clean)
    }

    fun newRoutine(name: String): Routine {
        val r = Routine(id = "r-${System.currentTimeMillis()}", name = name.trim().take(40).ifEmpty { "Routine" })
        saveRoutine(r)
        return r
    }

    fun deleteRoutine(id: String) {
        if (workout?.routineId == id) discardWorkout()
        update(VaultFile.Routines, VaultFile.Config) { d ->
            d.copy(routines = d.routines.filter { it.id != id }, schedule = d.schedule.filterValues { it != id })
        }
    }

    fun addToRoutine(routineId: String, exerciseId: String) = update(VaultFile.Routines) { d ->
        d.copy(routines = d.routines.map { r ->
            if (r.id != routineId || r.items.any { it.exerciseId == exerciseId }) r
            else r.copy(items = r.items + RoutineItem(exerciseId, timed = exercise(exerciseId)?.timedCardio == true,
                reps = if (exercise(exerciseId)?.timedCardio == true) 30 else 10))
        })
    }

    fun setSchedule(day: Int, routineId: String?) = update(VaultFile.Config) { d ->
        d.copy(schedule = if (routineId == null) d.schedule - day else d.schedule + (day to routineId))
    }

    fun loadDefaultRoutines() = update(VaultFile.Routines) { d ->
        d.copy(routines = d.routines + Defaults.routines.filter { def -> d.routines.none { it.id == def.id } })
    }


    /** Pasted routines.md text. Add keeps what's there (fresh ids, so nothing collides); Replace swaps the list. */
    fun importRoutines(text: String, replace: Boolean): Int {
        val parsed = format.parseRoutines(text).filter { it.items.isNotEmpty() || it.name.isNotBlank() }
        if (parsed.isEmpty()) { message = "Nothing to import. Paste routines in Form's format."; return 0 }
        val stamp = System.currentTimeMillis()
        var added = parsed.size
        if (replace) {
            // Web endStaleActiveWorkout: a workout whose routine is gone ends; its checked sets stay logged (finish, not discard).
            workout?.let { w -> if (parsed.none { it.id == w.routineId }) finishWorkout() }
            update(VaultFile.Routines, VaultFile.Config) { d ->
                val ids = parsed.map { it.id }.toSet()
                d.copy(routines = parsed, schedule = d.schedule.filterValues { it in ids })
            }
        } else update(VaultFile.Routines) { d ->
            // Exact duplicates (same name and exercises) are skipped, so importing the same text twice adds nothing.
            val fresh = format.newRoutines(d.routines, parsed).also { added = it.size }
            d.copy(routines = d.routines + fresh.mapIndexed { i, r -> format.sanitizeSupersets(r.copy(id = "r-$stamp-$i")) })
        }
        message = if (replace) "${parsed.size} routine${if (parsed.size == 1) "" else "s"} imported" else if (added == 0) "Already in your routines" else "$added routine${if (added == 1) "" else "s"} added"
        return parsed.size
    }

    fun routinesText(ids: Set<String>) = format.writeRoutines(data.routines.filter { it.id in ids })
    // ------------------------------------------------------------------ logs

    fun addLog(log: ProgressLog) = update(VaultFile.TrainingLogs) { it.copy(logs = it.logs + log) }
    fun deleteLog(id: String) = update(VaultFile.TrainingLogs) { it.copy(logs = it.logs.filter { l -> l.id != id }) }

    /** Rewrites a manual log (keeps id, creation time and session). A log the running workout owns is edited in the workout. */
    fun updateLog(log: ProgressLog): Boolean {
        val w = workout
        if (w != null && (log.sessionId == w.token || log.id.startsWith("${w.token}-aw-"))) { message = "Edit this one in the active workout"; return false }
        update(VaultFile.TrainingLogs) { d -> d.copy(logs = d.logs.map { if (it.id == log.id) log.copy(createdAt = it.createdAt, sessionId = it.sessionId, routine = it.routine) else it }) }
        return true
    }

    // ------------------------------------------------------------------ meals & diary

    fun saveMeal(m: Meal) = update(VaultFile.Meals) { d ->
        d.copy(meals = if (d.meals.any { it.id == m.id }) d.meals.map { if (it.id == m.id) m else it } else d.meals + m)
    }
    fun deleteMeal(id: String) = update(VaultFile.Meals) { d -> d.copy(meals = d.meals.filter { it.id != id }) }
    fun loadDefaultMeals() = update(VaultFile.Meals) { d -> d.copy(meals = d.meals + Defaults.meals.filter { def -> d.meals.none { it.id == def.id } }) }

    /** Pasted meals.md text; Add gives fresh ids, Replace swaps the library. */
    fun importMeals(text: String, replace: Boolean): Int {
        val parsed = format.parseMeals(text)
        if (parsed.isEmpty()) { message = "Nothing to import. Paste meals in Form's format."; return 0 }
        val stamp = System.currentTimeMillis()
        var added = parsed.size
        update(VaultFile.Meals) { d ->
            val fresh = parsed.filter { p -> d.meals.none { it.copy(id = p.id, liked = p.liked) == p } }.also { if (!replace) added = it.size }
            d.copy(meals = if (replace) parsed else d.meals + fresh.mapIndexed { i, m -> m.copy(id = "custom_${stamp}_$i") })
        }
        message = if (replace) "${parsed.size} meal${if (parsed.size == 1) "" else "s"} imported" else if (added == 0) "Already in your meals" else "$added meal${if (added == 1) "" else "s"} added"
        return parsed.size
    }

    fun mealsText(ids: Set<String>) = format.writeMeals(data.meals.filter { it.id in ids })

    /** The web app's skipMealEntry: a zero "Skipped" entry for the slot (once). A real meal later replaces it, see [logMeal]. */
    fun skipMeal(date: String, slot: String) {
        val meals = data.history[date]?.meals.orEmpty().filter { it.category == slot }
        if (meals.any { it.name == SKIPPED }) return
        // A slot with food in it was eaten, not skipped: ignore the hold (a message would sit hidden under the Log meal sheet).
        if (meals.isNotEmpty()) return
        editDay(date) { it.copy(meals = it.meals + MealEntry(newMealEntryId(), SKIPPED, 0.0, 0.0, 0.0, 0.0, slot)) }
        message = "$slot skipped"
    }

    private fun editDay(date: String, f: (DayLog) -> DayLog) = update(VaultFile.NutritionDiary) { d ->
        d.copy(history = d.history + (date to f(d.history[date] ?: DayLog())))
    }
    fun logMeal(date: String, entry: MealEntry) {
        // A real meal replaces a "Skipped" placeholder for the same slot (web addMeal).
        editDay(date) { d -> d.copy(meals = d.meals.filterNot { it.isSkipPlaceholder && it.category == entry.category } + entry) }
        HealthSync.writeMeal(this, date, entry)
    }
    fun deleteMealEntry(date: String, id: String) {
        val entry = data.history[date]?.meals?.firstOrNull { it.id == id }
        editDay(date) { it.copy(meals = it.meals.filter { m -> m.id != id }) }
        HealthSync.deleteMeal(this, id)
        // One tap removes it, so the snackbar offers it back.
        // A "Skipped" row comes back as a skip, not as a 0 kcal meal written to Health Connect.
        if (entry != null) say(if (entry.isSkipPlaceholder) "${entry.category} no longer skipped" else "Removed ${entry.name}") {
            if (entry.isSkipPlaceholder) skipMeal(date, entry.category) else logMeal(date, entry)
        }
    }
    fun addWater(date: String, ml: Double) = editDay(date) { it.copy(water = (it.water + ml).coerceIn(0.0, 50000.0)) }
    fun newMealEntryId() = format.freshMealId()

    // ------------------------------------------------------------------ health (health.md)

    /** Stores what Health Connect said for one day or workout; null fields keep what was there. */
    fun saveRecovery(date: String, r: RecoveryDay) = update(VaultFile.Health) { d ->
        val cur = d.health.recovery[date] ?: RecoveryDay()
        val merged = RecoveryDay(r.sleepMin ?: cur.sleepMin, r.bedtime ?: cur.bedtime, r.wake ?: cur.wake, r.restingHr ?: cur.restingHr)
        d.copy(health = d.health.copy(recovery = d.health.recovery + (date to merged)))
    }
    fun saveWorkoutHeart(key: String, w: WorkoutHeart) = update(VaultFile.Health) { d ->
        d.copy(health = d.health.copy(workouts = d.health.workouts + (key to w)))
    }

    /** One date's measurements (all fields; nulls were not measured). Today's weight also becomes the profile weight. */
    fun saveBody(date: String, b: BodyDay) = update(VaultFile.Health, VaultFile.Config) { d ->
        val empty = listOfNotNull(b.weight, b.waist, b.chest, b.arms, b.bodyFat).isEmpty()
        val health = d.health.copy(body = if (empty) d.health.body - date else d.health.body + (date to b))
        val weight = b.weight?.takeIf { date == todayKey }
        d.copy(health = health, profile = if (weight != null) d.profile.copy(currentWeight = weight) else d.profile)
    }

    fun saveCheckIn(date: String, c: CheckIn) = update(VaultFile.Health) { d ->
        d.copy(health = d.health.copy(checkins = d.health.checkins + (date to c.copy(note = c.note.trim().take(200)))))
    }

    fun saveBloodPressure(date: String, bp: BloodPressure) = update(VaultFile.Health) { d ->
        d.copy(health = d.health.copy(bloodPressure = d.health.bloodPressure + (date to bp)))
    }

    /** Adds a symptom (empty id) or replaces the one with the same id. */
    fun saveSymptom(s: Symptom) = update(VaultFile.Health) { d ->
        val clean = s.copy(id = s.id.ifEmpty { "s${System.currentTimeMillis()}" }, area = s.area.trim().take(30).ifEmpty { "Other" }, note = s.note.trim().take(200))
        val list = d.health.symptoms
        d.copy(health = d.health.copy(symptoms = if (list.any { it.id == clean.id }) list.map { if (it.id == clean.id) clean else it } else list + clean))
    }

    fun deleteSymptom(id: String) = update(VaultFile.Health) { d ->
        d.copy(health = d.health.copy(symptoms = d.health.symptoms.filter { it.id != id }))
    }

    /** Adds a medication (empty id: it starts today) or replaces the one with the same id. */
    fun saveMedication(m: Medication) {
        update(VaultFile.Health) { d ->
            val clean = m.copy(id = m.id.ifEmpty { "m${System.currentTimeMillis()}" }, name = m.name.trim().take(40).ifEmpty { "Medication" },
                dose = m.dose.trim().take(40), times = m.times.distinct().sorted(), since = m.since ?: todayKey)
            val list = d.health.medications
            d.copy(health = d.health.copy(medications = if (list.any { it.id == clean.id }) list.map { if (it.id == clean.id) clean else it } else list + clean))
        }
        MedReminders.schedule(app, this)
    }

    /** Removes the medication from the schedule; its logged doses stay as history. */
    fun deleteMedication(id: String) {
        update(VaultFile.Health) { d -> d.copy(health = d.health.copy(medications = d.health.medications.filter { it.id != id })) }
        MedReminders.schedule(app, this)
    }

    /** Marks one dose taken or skipped; null clears it back to due. */
    fun logDose(date: String, medId: String, time: String, taken: Boolean?) {
        update(VaultFile.Health) { d ->
            val was = d.health.doses.lastOrNull { it.date == date && it.medId == medId && it.time == time }?.taken == true
            val kept = d.health.doses.filterNot { it.date == date && it.medId == medId && it.time == time }
            // The pill count follows the taken / not-taken change (a repeat or a skip leaves it alone).
            val meds = d.health.medications.map { m -> if (m.id == medId) m.copy(stock = HealthLogic.stockAfter(m, was, taken == true)) else m }
            d.copy(health = d.health.copy(doses = if (taken == null) kept else kept + DoseLog(date, medId, time, taken), medications = meds))
        }
        MedReminders.schedule(app, this) // a dose ticked off before its time needs no reminder
        // Its reminder is already up: clear it once every dose at that time is ticked off.
        if (taken != null && MedReminders.open(this, date, time).isEmpty()) MedReminders.cancel(app, date, time)
    }

    /** An as-needed medication taken now (logged at the current time on [date]). */
    fun takeAsNeeded(date: String, medId: String) {
        val now = java.time.LocalTime.now()
        logDose(date, medId, "%02d:%02d".format(now.hour, now.minute), true)
    }

    /** Takes back the latest as-needed dose logged on [date]. */
    fun undoAsNeeded(date: String, medId: String) {
        val last = data.health.doses.filter { it.date == date && it.medId == medId && it.taken }.maxByOrNull { it.time } ?: return
        logDose(date, medId, last.time, null)
    }

    fun saveHabit(h: Habit) = update(VaultFile.Health) { d ->
        val clean = h.copy(id = h.id.ifEmpty { "h${System.currentTimeMillis()}" }, name = h.name.trim().take(40).ifEmpty { "Habit" })
        val list = d.health.habits
        d.copy(health = d.health.copy(habits = if (list.any { it.id == clean.id }) list.map { if (it.id == clean.id) clean else it } else list + clean))
    }

    /** Removes the habit and its ticks. */
    fun deleteHabit(id: String) = update(VaultFile.Health) { d ->
        d.copy(health = d.health.copy(habits = d.health.habits.filter { it.id != id },
            habitDays = d.health.habitDays.mapValues { it.value - id }.filterValues { it.isNotEmpty() }))
    }

    /** Steps or sleep entered by hand for [date]; a null field goes back to Health Connect's value. */
    fun saveManual(date: String, change: (ManualDay) -> ManualDay) = update(VaultFile.Health) { d ->
        val next = change(d.health.manual[date] ?: ManualDay())
        d.copy(health = d.health.copy(manual = if (next.isEmpty) d.health.manual - date else d.health.manual + (date to next)))
    }

    // ------------------------------------------------------------------ progress photos (vault "photos" folder)

    suspend fun photos(): List<Pair<String, android.net.Uri>> =
        withContext(Dispatchers.IO) { runCatching { vault.photos() }.getOrDefault(emptyList()) }

    /** Saves [jpeg] as a progress photo named by the time; false (with a message) when the folder refused it. */
    suspend fun addPhoto(jpeg: ByteArray): Boolean {
        val name = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss"))
        val ok = withContext(Dispatchers.IO) { runCatching { vault.addPhoto(name, jpeg) }.isSuccess }
        if (!ok) message = "Couldn't save the photo to your Form folder"
        return ok
    }

    suspend fun deletePhoto(uri: android.net.Uri): Boolean = withContext(Dispatchers.IO) { runCatching { vault.deletePhoto(uri) }.isSuccess }

    /** Starts a fast now (one at a time); its goal alarm is set. */
    fun startFast() {
        if (HealthLogic.ongoingFast(data.health) != null) return
        val now = HealthLogic.stampOf(java.time.LocalDateTime.now())
        update(VaultFile.Health) { d -> d.copy(health = d.health.copy(fasts = (d.health.fasts + Fast(now)).takeLast(90))) }
        Fasting.schedule(app, this)
    }

    /** Ends the running fast now. */
    fun endFast() {
        val f = HealthLogic.ongoingFast(data.health) ?: return
        val now = HealthLogic.stampOf(java.time.LocalDateTime.now())
        update(VaultFile.Health) { d -> d.copy(health = d.health.copy(fasts = d.health.fasts.map { if (it.start == f.start) it.copy(end = now) else it })) }
        Fasting.schedule(app, this)
    }

    fun deleteFast(start: String) {
        update(VaultFile.Health) { d -> d.copy(health = d.health.copy(fasts = d.health.fasts.filter { it.start != start })) }
        Fasting.schedule(app, this)
    }

    fun setFastGoal(hours: Int) {
        update(VaultFile.Health) { d -> d.copy(health = d.health.copy(fastGoalH = hours)) }
        Fasting.schedule(app, this)
    }

    /** Daily step and sleep goals (null: back to the default). */
    fun saveGoals(steps: Int?, sleepMin: Int?) = update(VaultFile.Health) { d -> d.copy(health = d.health.copy(stepGoal = steps, sleepGoalMin = sleepMin)) }

    /**
     * Health Connect's blood pressure and weight (kg) by date, saved only for dates with nothing logged here: an entry made
     * in Form is never replaced, and a date already filled isn't read twice.
     */
    fun fillVitals(bp: Map<String, BloodPressure>, kg: Map<String, Double>) {
        val h = data.health
        val newBp = bp.filterKeys { it !in h.bloodPressure }
        val unit = data.prefs.units.weight
        val newW = kg.filterKeys { h.body[it]?.weight == null }.mapValues { (_, v) -> HealthLogic.weightIn(unit, v) }
        if (newBp.isEmpty() && newW.isEmpty()) return
        update(VaultFile.Health) { d ->
            d.copy(health = d.health.copy(bloodPressure = d.health.bloodPressure + newBp,
                body = d.health.body + newW.mapValues { (date, w) -> (d.health.body[date] ?: BodyDay()).copy(weight = w) }))
        }
    }

    fun logPeriodStart(date: String) = update(VaultFile.Health) { d ->
        d.copy(health = d.health.copy(periodStarts = (d.health.periodStarts + date).distinct().sorted()))
    }

    fun deletePeriodStart(date: String) {
        update(VaultFile.Health) { d -> d.copy(health = d.health.copy(periodStarts = d.health.periodStarts - date)) }
        say("Removed a period start") { logPeriodStart(date) }
    }

    fun toggleHabit(date: String, id: String) = update(VaultFile.Health) { d ->
        val done = d.health.habitDays[date].orEmpty()
        val next = if (id in done) done - id else done + id
        d.copy(health = d.health.copy(habitDays = if (next.isEmpty()) d.health.habitDays - date else d.health.habitDays + (date to next)))
    }


    // ------------------------------------------------------------------ settings

    fun setProfile(p: Profile) = update(VaultFile.Config) { it.copy(profile = p) }
    fun setPrefs(p: Prefs) {
        val unitsChanged = p.units != data.prefs.units
        update(VaultFile.Config) { it.copy(prefs = p) }
        device.lastAccent = p.accent
        if (unitsChanged) save(VaultFile.TrainingLogs)
    }
    val unitsLocked: Boolean get() = data.logs.isNotEmpty()

    // ------------------------------------------------------------------ active workout

    private fun routineOf(w: ActiveWorkout) = data.routines.firstOrNull { it.id == w.routineId }

    private fun putWorkout(w: ActiveWorkout?) {
        val held = w?.let { WorkoutLogic.holdIfPaused(it, System.currentTimeMillis()) }
        workout = held; device.saveWorkout(held); syncOutside()
        if (held == null) workoutHidden = false
    }

    /** Exercises already celebrated this session, so a PR buzzes once, not on every heavier set. */
    private val celebrated = mutableSetOf<String>()

    /** A set heavier than every earlier log (this session's own log excluded) is a PR. First-ever logs aren't. */
    private fun checkPr(w: ActiveWorkout, exerciseId: String, row: SetRow) {
        val weight = row.weight ?: return
        if (weight <= 0) return
        val key = "${w.token}-$exerciseId"
        if (key in celebrated) return
        val before = WorkoutLogic.record(data.logs.filter { it.id != WorkoutLogic.awLogId(w, exerciseId) }, exerciseId) ?: return
        if (weight > before) {
            celebrated += key
            Haptics.pr(app)
            message = "New PR: ${com.thehhr.form.ui.num(weight)} ${data.prefs.units.weight} · ${com.thehhr.form.ui.exTitle(exercise(exerciseId))}"
        }
    }

    fun startWorkout(routine: Routine) {
        if (workout != null || routine.items.isEmpty()) return
        finished = null // a summary left open (app sent elsewhere by a shortcut) must not pop up over the new workout
        workoutHidden = false
        val w = WorkoutLogic.start(routine, data.logs)
        // 10-minute warm-up countdown, as in the web app
        putWorkout(w.copy(rest = Rest(System.currentTimeMillis() + 600_000, 600, "sets", routine.items.first().exerciseId, warmup = true)))
    }

    private fun editWorkout(f: (ActiveWorkout, Routine) -> ActiveWorkout) {
        val w = workout ?: return
        val r = routineOf(w) ?: return
        putWorkout(WorkoutLogic.syncSets(f(w, r), r, data.logs))
    }

    private fun syncLog(exerciseId: String) {
        val w = workout ?: return
        val r = routineOf(w) ?: return
        val item = WorkoutLogic.entries(w, r).firstOrNull { it.item.exerciseId == exerciseId }?.item ?: return
        update(VaultFile.TrainingLogs) { it.copy(logs = WorkoutLogic.syncLog(it.logs, w, item)) }
    }

    fun updateRow(exerciseId: String, index: Int, row: SetRow) {
        val before = workout?.rows(exerciseId)?.getOrNull(index) ?: return
        editWorkout { w, _ -> w.copy(sets = w.sets + (exerciseId to WorkoutLogic.carryForward(w.rows(exerciseId), index, row))) }
        if (before.done || row.done) syncLog(exerciseId)
        if (!before.done && row.done) {
            workout?.let { checkPr(it, exerciseId, row) }
            afterSetDone(exerciseId)
        }
    }

    fun toggleRow(exerciseId: String, index: Int) {
        val row = workout?.rows(exerciseId)?.getOrNull(index) ?: return
        updateRow(exerciseId, index, row.copy(done = !row.done))
    }

    /** Big "log next set" action: checks the next pending set of the active exercise. */
    fun logNextSet() {
        val w = workout ?: return
        val r = routineOf(w) ?: return
        val target = WorkoutLogic.nextTarget(w, r) ?: run { message = "All done!"; return }
        val index = w.rows(target.exerciseId).indexOfFirst { !it.done }
        if (index >= 0) toggleRow(target.exerciseId, index)
    }

    private fun afterSetDone(exerciseId: String) {
        val w = workout ?: return
        val r = routineOf(w) ?: return
        val session = WorkoutLogic.sessionRoutine(w, r)
        val item = session.items.firstOrNull { it.exerciseId == exerciseId } ?: return
        var next = w
        if (w.complete(exerciseId)) { Haptics.exerciseDone(app); if (w.jumpTo == exerciseId) next = next.copy(jumpTo = null) }
        val p = data.prefs
        next = if (!p.restEnabled) next.copy(rest = null) else when (WorkoutLogic.restDecision(next, r, item)) {
            WorkoutLogic.RestKind.BETWEEN_SETS -> next.copy(rest = rest(p.restBetweenSets.toInt(), "sets", exerciseId))
            WorkoutLogic.RestKind.BETWEEN_EXERCISES -> next.copy(rest = rest(p.restBetweenExercises.toInt(), "exercise", exerciseId))
            WorkoutLogic.RestKind.NONE -> next.copy(rest = null)
        }
        putWorkout(next.copy(setClockFrom = null)) // a logged set ends the set clock
        if (WorkoutLogic.nextTarget(next, r) == null) message = "All done!"
    }

    private fun rest(seconds: Int, type: String, exerciseId: String) = Rest(System.currentTimeMillis() + seconds * 1000L, seconds, type, exerciseId)

    fun addSet(exerciseId: String) = editWorkout { w, _ ->
        val rows = w.rows(exerciseId)
        if (rows.size >= 20) w else w.copy(sets = w.sets + (exerciseId to rows + (rows.lastOrNull()?.copy(done = false) ?: SetRow())))
    }

    /** fix: removes the last *pending* set; the web app removed the last row even if it was already logged. */
    fun removeSet(exerciseId: String) = editWorkout { w, _ ->
        val rows = w.rows(exerciseId)
        val idx = rows.indexOfLast { !it.done }
        if (idx < 0 || rows.size <= 1) w else w.copy(sets = w.sets + (exerciseId to rows.filterIndexed { i, _ -> i != idx }))
    }

    fun toggleSkip(exerciseId: String) {
        editWorkout { w, r ->
            val next = w.copy(skipped = if (exerciseId in w.skipped) w.skipped - exerciseId else w.skipped + exerciseId)
            // Skipping the last open exercise stops the rest / set clocks, same as logging its last set.
            if (WorkoutLogic.nextTarget(next, r) == null) next.copy(rest = null, setClockFrom = null, jumpTo = null) else next
        }
        val w = workout ?: return
        if (exerciseId in w.skipped && routineOf(w)?.let { WorkoutLogic.nextTarget(w, it) } == null) message = "All done!"
    }

    fun jumpTo(exerciseId: String) = editWorkout { w, _ -> w.copy(jumpTo = if (w.jumpTo == exerciseId) null else exerciseId) }

    /** Notification action: skips whichever exercise is up now. */
    fun skipCurrentExercise() {
        val w = workout ?: return
        val r = routineOf(w) ?: return
        WorkoutLogic.nextTarget(w, r)?.let { if (it.exerciseId !in w.skipped) toggleSkip(it.exerciseId) }
    }

    fun addExtra(exerciseId: String) {
        val ex = exercise(exerciseId) ?: return
        editWorkout { w, _ -> w.copy(extras = w.extras + RoutineItem(exerciseId, timed = ex.timedCardio, reps = if (ex.timedCardio) 30 else 10)) }
    }

    /** fix: replacing also drops the replaced exercise's logs from this session (the web app left them behind). */
    fun replaceExercise(fromId: String, toId: String) {
        val w = workout ?: return
        val r = routineOf(w) ?: return
        val original = r.items.firstOrNull { (w.replacements[it.exerciseId] ?: it.exerciseId) == fromId }?.exerciseId ?: fromId
        update(VaultFile.TrainingLogs) { d -> d.copy(logs = d.logs.filter { it.id != WorkoutLogic.awLogId(w, fromId) }) }
        editWorkout { s, _ ->
            val extras = s.extras.map { if (it.exerciseId == fromId) it.copy(exerciseId = toId) else it }
            val reps = if (r.items.any { it.exerciseId == original }) s.replacements + (original to toId) else s.replacements
            s.copy(replacements = reps, extras = extras, sets = s.sets - fromId)
        }
    }

    fun togglePause() {
        val w = workout ?: return
        val now = System.currentTimeMillis()
        putWorkout(if (w.paused) WorkoutLogic.resume(w, now) else WorkoutLogic.pause(w, now))
    }

    /** Adds time to the running rest / set countdown; with none running (set clock counting up), starts a short rest. */
    fun extendRest(seconds: Int) {
        val w = workout ?: return
        val r = w.rest
        val now = System.currentTimeMillis()
        // Paused: the time goes on the frozen remainder (adding it to endsAt was lost on resume).
        if (r?.pausedRemaining != null) {
            putWorkout(w.copy(rest = r.copy(pausedRemaining = r.pausedRemaining + seconds * 1000L, total = r.total + seconds)))
            return
        }
        if (r != null && r.endsAt > now) {
            putWorkout(w.copy(rest = r.copy(endsAt = maxOf(r.endsAt, now) + seconds * 1000L, total = r.total + seconds)))
            return
        }
        val id = r?.exerciseId ?: routineOf(w)?.let { WorkoutLogic.nextTarget(w, it)?.exerciseId } ?: return
        putWorkout(w.copy(rest = rest(seconds, "sets", id), setClockFrom = null))
    }

    // Skipping rest starts the set clock (counts up until the next set is logged).
    fun skipRest() { workout?.let { putWorkout(it.copy(rest = null, setClockFrom = if (it.rest?.type == "set") null else System.currentTimeMillis())) } }

    /** Starts a countdown for a timed set; when it ends the set is checked (see [completeSetTimer]). */
    fun startSetTimer(exerciseId: String, index: Int) {
        val w = workout ?: return
        val r = routineOf(w) ?: return
        val item = WorkoutLogic.entries(w, r).firstOrNull { it.item.exerciseId == exerciseId }?.item ?: return
        val row = w.rows(exerciseId).getOrNull(index)?.takeIf { !it.done } ?: return
        val seconds = (if (item.unitOrDefault == "min") row.duration * 60 else row.duration).toInt()
        if (seconds <= 0) { message = "Set a duration first"; return }
        if (w.paused) { message = "Resume the workout first"; return }
        putWorkout(w.copy(rest = Rest(System.currentTimeMillis() + seconds * 1000L, seconds, "set", exerciseId, setIndex = index)))
    }

    /**
     * Checks the set a set-timer was counting. Idempotent and never un-checks: the in-app cue and the
     * background alarm can both fire. [endsAt] (when given) must match the running timer.
     */
    fun completeSetTimer(endsAt: Long? = null) {
        val w = workout ?: return
        val rest = w.rest?.takeIf { it.type == "set" && (endsAt == null || it.endsAt == endsAt) } ?: return
        val ex = rest.exerciseId ?: return
        val idx = rest.setIndex ?: return
        val row = w.rows(ex).getOrNull(idx)
        if (row == null || row.done) { putWorkout(w.copy(rest = null)); return }
        putWorkout(w.copy(rest = null))
        updateRow(ex, idx, row.copy(done = true)) // logs the set and starts the normal rest
    }

    /** A set timer that ran out while nothing was listening (inexact alarm, app killed) completes now. */
    fun completeExpiredSetTimer() {
        val rest = workout?.rest ?: return
        if (rest.type == "set" && rest.pausedRemaining == null && rest.endsAt <= System.currentTimeMillis()) completeSetTimer(rest.endsAt)
    }

    /** Ends the workout, keeping its checked sets. Returns what it saved (null when its routine is gone). */
    fun finishWorkout(): WorkoutSummary? {
        val w = workout ?: return null
        val r = routineOf(w)
        val summary = r?.let { WorkoutLogic.summary(w, it) }
        if (r != null && summary != null) {
            val items = WorkoutLogic.entries(w, r).map { it.item }.filter { it.exerciseId !in w.skipped }
            update(VaultFile.TrainingLogs) { d -> d.copy(logs = items.fold(d.logs) { acc, item -> WorkoutLogic.syncLog(acc, w, item) }) }
            if (summary.done > 0) { HealthSync.writeWorkout(this, w, System.currentTimeMillis()); HealthSync.readWorkoutHeart(this, w, System.currentTimeMillis()); Haptics.workoutDone(app) }
        }
        putWorkout(null)
        return summary
    }

    /** Shortcut / reminder action. */
    fun startToday(): Boolean {
        if (workout != null) return true
        val r = todaysRoutine() ?: return false
        startWorkout(r)
        return true
    }

    fun discardWorkout() {
        val w = workout ?: return
        update(VaultFile.TrainingLogs) { d -> d.copy(logs = WorkoutLogic.discardLogs(d.logs, w)) }
        putWorkout(null)
    }

    fun todaysRoutine(): Routine? {
        val dow = java.time.LocalDate.now().dayOfWeek.value % 7
        return data.schedule[dow]?.let { id -> data.routines.firstOrNull { it.id == id } }
    }

    val todayKey: String get() = today()
}
