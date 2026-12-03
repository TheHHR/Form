package com.thehhr.form

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import com.thehhr.form.data.ActiveWorkout
import com.thehhr.form.data.MealEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Optional Health Connect sync (off by default): writes finished workouts and logged meals, reads the
 * latest body weight. Records carry our ids as clientRecordId, so re-writes update instead of duplicating.
 * shortcut: deleting a training log in Form doesn't remove the session from Health Connect; add if testers ask.
 */
object HealthSync {
    val permissions = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(NutritionRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
    )
    /** Read-only, for filling the profile (onboarding / Settings import). */
    val profilePermissions = setOf(
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getReadPermission(HeightRecord::class),
    )
    /** Read-only, for the day's activity on Fuel. Kept apart: [permissions] gates the sync switch with containsAll. */
    val activityPermissions = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
    )

    /**
     * A null field means no data, or no permission for it (Samsung Health may share steps but not active calories).
     * [during] is the active calories inside each workout window, keyed by the window's start (ms).
     */
    data class Activity(val steps: Long?, val activeKcal: Double?, val during: Map<Long, Double> = emptyMap())

    /** What the activity switch asks for: the two reads, plus background reads (for the widget) where Health Connect has them. */
    fun activityRequest(ctx: Context): Set<String> = activityPermissions + listOfNotNull(
        HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND.takeIf {
            runCatching { client(ctx).features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE }.getOrDefault(false)
        },
    )

    /**
     * Total kcal burned and each session's burn. Health Connect's active calories, where Form's estimate stands in for a
     * workout a watch measured lower or not at all; the watch's figure inside a workout is replaced, never added.
     */
    fun burned(sessions: List<com.thehhr.form.data.WorkoutLogic.DaySession>, a: Activity?): Pair<Double, List<Double>> {
        val during = a?.during.orEmpty()
        val measured = sessions.map { s -> s.start?.let { during[it] } ?: 0.0 }
        val burns = sessions.mapIndexed { i, s -> maxOf(s.kcal, measured[i]) }
        return ((a?.activeKcal ?: 0.0) - measured.sum()).coerceAtLeast(0.0) + burns.sum() to burns
    }

    /** Today's last good read, without asking Health Connect (the widget's first frame). */
    fun cached(ctx: Context): Activity? = cache(ctx, LocalDate.now(), null)

    /** Today's last successful read: the widget falls back to it when Health Connect refuses a background read. */
    private fun cache(ctx: Context, date: LocalDate, a: Activity?): Activity? {
        val prefs = ctx.getSharedPreferences("form_health_cache", Context.MODE_PRIVATE)
        if (a != null) {
            if (date == LocalDate.now()) prefs.edit().putString("activity_cache", org.json.JSONObject().apply {
                put("date", date.toString()); a.steps?.let { put("steps", it) }; a.activeKcal?.let { put("kcal", it) }
                put("during", org.json.JSONObject().apply { a.during.forEach { (k, v) -> put(k.toString(), v) } })
            }.toString()).apply()
            return a
        }
        return runCatching {
            val o = org.json.JSONObject(prefs.getString("activity_cache", null) ?: return null)
            if (o.getString("date") != date.toString()) return null
            val d = o.getJSONObject("during")
            Activity(if (o.has("steps")) o.getLong("steps") else null, if (o.has("kcal")) o.getDouble("kcal") else null,
                d.keys().asSequence().associate { it.toLong() to d.getDouble(it) })
        }.getOrNull()
    }

    fun available(ctx: Context) = HealthConnectClient.getSdkStatus(ctx) == HealthConnectClient.SDK_AVAILABLE
    fun permissionContract() = PermissionController.createRequestPermissionResultContract()
    private fun client(ctx: Context) = HealthConnectClient.getOrCreate(ctx)

    suspend fun granted(ctx: Context): Set<String> =
        if (!available(ctx)) emptySet() else runCatching { client(ctx).permissionController.getGrantedPermissions() }.getOrDefault(emptySet())

    private fun run(store: FormStore, block: suspend (HealthConnectClient) -> Unit) {
        if (!store.device.healthEnabled || !available(store.app)) return
        store.launch { withContext(Dispatchers.IO) { runCatching { block(client(store.app)) } } }
    }

    fun writeWorkout(store: FormStore, w: ActiveWorkout, end: Long) = run(store) { c ->
        val start = Instant.ofEpochMilli(w.startedAt)
        val stop = Instant.ofEpochMilli(maxOf(end, w.startedAt + 60_000))
        c.insertRecords(listOf(ExerciseSessionRecord(
            startTime = start, startZoneOffset = null, endTime = stop, endZoneOffset = null,
            metadata = Metadata.manualEntry(clientRecordId = "form-session-${w.token}"),
            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
            title = w.routineName,
        )))
    }

    /** Diary entries have no time of day: today's use "now", past days a fixed time per meal slot. */
    fun mealTime(date: String, category: String, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Instant {
        val d = LocalDate.parse(date)
        if (d == LocalDate.now(zone)) return now
        val t = when (category) { "Breakfast" -> LocalTime.of(8, 0); "Lunch" -> LocalTime.of(13, 0); "Dinner" -> LocalTime.of(19, 0); else -> LocalTime.of(16, 0) }
        return d.atTime(t).atZone(zone).toInstant()
    }

    fun writeMeal(store: FormStore, date: String, m: MealEntry) = run(store) { c ->
        val start = mealTime(date, m.category)
        c.insertRecords(listOf(NutritionRecord(
            startTime = start, startZoneOffset = null, endTime = start.plusSeconds(60), endZoneOffset = null,
            metadata = Metadata.manualEntry(clientRecordId = "form-meal-${m.id}"),
            name = m.name,
            energy = Energy.kilocalories(m.cals.coerceIn(0.0, 100000.0)),
            protein = Mass.grams(m.p.coerceIn(0.0, 100000.0)),
            totalCarbohydrate = Mass.grams(m.c.coerceIn(0.0, 100000.0)),
            totalFat = Mass.grams(m.f.coerceIn(0.0, 100000.0)),
            mealType = when (m.category) {
                "Breakfast" -> MealType.MEAL_TYPE_BREAKFAST; "Lunch" -> MealType.MEAL_TYPE_LUNCH
                "Dinner" -> MealType.MEAL_TYPE_DINNER; "Snacks" -> MealType.MEAL_TYPE_SNACK; else -> MealType.MEAL_TYPE_UNKNOWN
            },
        )))
    }

    fun deleteMeal(store: FormStore, id: String) = run(store) { c ->
        c.deleteRecords(NutritionRecord::class, recordIdsList = emptyList(), clientRecordIdsList = listOf("form-meal-$id"))
    }

    /**
     * Steps and active calories on [date], merged across apps by Health Connect, plus the active calories inside each
     * of [workouts] (start to end, ms) so a watch's workout burn isn't counted twice; null if nothing is readable.
     */
    suspend fun activity(ctx: Context, date: LocalDate, workouts: List<Pair<Long, Long>> = emptyList()): Activity? = withContext(Dispatchers.IO) {
        val granted = granted(ctx)
        val metrics = buildSet {
            if (HealthPermission.getReadPermission(StepsRecord::class) in granted) add(StepsRecord.COUNT_TOTAL)
            if (HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class) in granted) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
        }
        if (metrics.isEmpty()) return@withContext null
        val read = runCatching {
            val c = client(ctx)
            val kcal = ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL
            val r = c.aggregate(AggregateRequest(metrics, TimeRangeFilter.between(date.atStartOfDay(), date.plusDays(1).atStartOfDay())))
            val during = if (kcal !in metrics) emptyMap() else workouts.filter { (s, e) -> e > s }.mapNotNull { (s, e) ->
                c.aggregate(AggregateRequest(setOf(kcal), TimeRangeFilter.between(Instant.ofEpochMilli(s), Instant.ofEpochMilli(e))))[kcal]?.inKilocalories?.let { s to it }
            }.toMap()
            Activity(r[StepsRecord.COUNT_TOTAL], r[kcal]?.inKilocalories, during)
        }.getOrNull()
        cache(ctx, date, read)
    }

    /** Latest body weight in kg, or null. */
    suspend fun latestWeightKg(ctx: Context): Double? = withContext(Dispatchers.IO) {
        runCatching {
            client(ctx).readRecords(ReadRecordsRequest(WeightRecord::class, TimeRangeFilter.before(Instant.now()), ascendingOrder = false, pageSize = 1))
                .records.firstOrNull()?.weight?.inKilograms
        }.getOrNull()
    }

    /** Latest height in metres, or null. */
    suspend fun latestHeightM(ctx: Context): Double? = withContext(Dispatchers.IO) {
        runCatching {
            client(ctx).readRecords(ReadRecordsRequest(HeightRecord::class, TimeRangeFilter.before(Instant.now()), ascendingOrder = false, pageSize = 1))
                .records.firstOrNull()?.height?.inMeters
        }.getOrNull()
    }

    /**
     * Fills current weight and height from Health Connect, only where permission was granted and a value exists.
     * Overwrites the two profile fields in place (no new records), in the profile's display units. Returns what was set.
     */
    suspend fun importProfile(store: FormStore): String {
        val ctx = store.app
        if (!available(ctx)) return "Health Connect isn't available"
        val granted = granted(ctx)
        val kg = if (HealthPermission.getReadPermission(WeightRecord::class) in granted) latestWeightKg(ctx)?.takeIf { it in 20.0..400.0 } else null
        val m = if (HealthPermission.getReadPermission(HeightRecord::class) in granted) latestHeightM(ctx)?.takeIf { it in 0.9..2.6 } else null
        if (kg == null && m == null) return if (granted.none { it in profilePermissions }) "Health Connect access not granted" else "No weight or height found in Health Connect"
        val units = store.data.prefs.units
        var p = store.data.profile
        val parts = mutableListOf<String>()
        if (kg != null) {
            val w = Math.round((if (units.weight == "lb") kg * com.thehhr.form.data.Fuel.LB_PER_KG else kg) * 10) / 10.0
            p = p.copy(currentWeight = w); parts += "weight ${com.thehhr.form.ui.num(w)} ${units.weight}"
        }
        if (m != null) {
            // heightCm holds inches when the height unit is ft/in (the web app stores display units).
            val h = if (units.height == "ftin") Math.round(m * 100 / 2.54 * 10) / 10.0 else Math.round(m * 1000) / 10.0
            p = p.copy(heightCm = h); parts += if (units.height == "ftin") "height ${(h / 12).toInt()}′${Math.round(h % 12)}″" else "height ${com.thehhr.form.ui.num(h)} cm"
        }
        store.setProfile(p)
        return "Imported " + parts.joinToString(" and ") + " from Health Connect"
    }
}
