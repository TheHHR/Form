package com.thehhr.form

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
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
import com.thehhr.form.data.RecoveryDay
import com.thehhr.form.data.WorkoutHeart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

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
    /** Blood pressure and weight for the Health page's Body section, asked with Recovery; each part works with its own grant. */
    val vitalsPermissions = setOf(
        HealthPermission.getReadPermission(BloodPressureRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
    )

    /** Blood pressure alone: weight read is also part of the sync switch, so "any vitals permission" said nothing about it. */
    val bpPermission = HealthPermission.getReadPermission(BloodPressureRecord::class)

    /** Steps alone (Home and the Health page count steps; active calories are a separate grant). */
    val stepsPermission = HealthPermission.getReadPermission(StepsRecord::class)
    /** Read-only, for the Recovery switch: sleep, resting heart rate, and heart rate inside finished workouts. */
    val recoveryPermissions = setOf(
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(RestingHeartRateRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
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

    /**
     * Recovery switch on: today's sleep and resting heart rate go to health.md. Runs on load and on resume. The first run
     * on a device also fills the last two weeks, so the Health charts aren't empty (once: without a sleep source it would
     * otherwise re-read two weeks on every resume).
     */
    fun syncRecovery(store: FormStore) {
        if (!store.device.recoveryEnabled || !available(store.app)) return
        store.launch {
            val today = LocalDate.now()
            val days = if (store.device.recoveryBackfilled) 1L else 14L
            for (i in 0 until days) {
                val d = today.minusDays(i)
                recovery(store.app, d)?.let { store.saveRecovery(d.toString(), it) }
            }
            store.device.recoveryBackfilled = true
            fillWorkoutHearts(store)
            // Blood pressure and weight: the last 30 days once, then the last two (a cuff or scale may sync late).
            if (granted(store.app).any { it in vitalsPermissions }) {
                val from = today.minusDays(if (store.device.vitalsBackfilled) 2L else 30L).atStartOfDay(ZoneId.systemDefault()).toInstant()
                val (bp, kg) = vitals(store.app, from, Instant.now())
                store.fillVitals(bp, kg)
                store.device.vitalsBackfilled = true
            }
        }
    }

    /** The latest blood pressure and weight (kg) per local date between [from] and [to]; a part without its grant is empty. */
    suspend fun vitals(ctx: Context, from: Instant, to: Instant): Pair<Map<String, com.thehhr.form.data.BloodPressure>, Map<String, Double>> =
        withContext(Dispatchers.IO) {
            val granted = granted(ctx)
            val zone = ZoneId.systemDefault()
            val range = TimeRangeFilter.between(from, to)
            // Sorted by time, so the day's latest reading wins in associate.
            val bp = if (HealthPermission.getReadPermission(BloodPressureRecord::class) !in granted) emptyMap() else runCatching {
                client(ctx).readRecords(ReadRecordsRequest(BloodPressureRecord::class, range)).records.sortedBy { it.time }.associate { r ->
                    r.time.atZone(zone).toLocalDate().toString() to com.thehhr.form.data.BloodPressure(
                        Math.round(r.systolic.inMillimetersOfMercury).toInt(), Math.round(r.diastolic.inMillimetersOfMercury).toInt())
                }
            }.getOrDefault(emptyMap())
            val kg = if (HealthPermission.getReadPermission(WeightRecord::class) !in granted) emptyMap() else runCatching {
                client(ctx).readRecords(ReadRecordsRequest(WeightRecord::class, range)).records.sortedBy { it.time }
                    .associate { r -> r.time.atZone(zone).toLocalDate().toString() to r.weight.inKilograms }
            }.getOrDefault(emptyMap())
            bp to kg
        }

    /**
     * Heart rate for the last two days' workouts that have none yet: a watch often syncs after Finish, so the read made
     * then came up empty. Runs with the recovery sync (app start and every return to the app).
     */
    private suspend fun fillWorkoutHearts(store: FormStore) {
        val today = LocalDate.now()
        for (day in listOf(today, today.minusDays(1))) {
            // Only the session windows matter here, not the burn, so any weight does.
            for (s in com.thehhr.form.data.WorkoutLogic.daySessions(store.data, day.toString(), 70.0)) {
                val start = s.start ?: continue
                val end = s.end ?: continue
                if (store.workout?.startedAt == start) continue // still running: a read now would be partial
                val key = com.thehhr.form.data.HealthLogic.workoutKey(start)
                // Re-read for six hours after a session (a watch syncs in parts); after that, a saved reading stays.
                val settled = System.currentTimeMillis() - end > 6 * 3_600_000L
                if ((key in store.data.health.workouts && settled) || end - start < 60_000) continue
                workoutHeart(store.app, start, end, store.data.profile.age)?.let { store.saveWorkoutHeart(key, it) }
            }
        }
    }

    /** Recovery switch on: heart rate inside a finished workout's window goes to health.md, keyed by its start time. */
    fun readWorkoutHeart(store: FormStore, w: ActiveWorkout, end: Long) {
        if (!store.device.recoveryEnabled || !available(store.app)) return
        val age = store.data.profile.age
        store.launch {
            val start = w.startedAt
            val heart = workoutHeart(store.app, start, maxOf(end, start + 60_000), age) ?: return@launch
            store.saveWorkoutHeart(com.thehhr.form.data.HealthLogic.workoutKey(start), heart)
        }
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

    /**
     * Last night's sleep (attributed to the wake-up date), resting heart rate for [date], all read-only. Each part is
     * null without its permission or data. Sleep runs from 18:00 the day before to 18:00 on [date] so a night is counted once.
     */
    suspend fun recovery(ctx: Context, date: LocalDate): RecoveryDay? = withContext(Dispatchers.IO) {
        val granted = granted(ctx)
        val zone = ZoneId.systemDefault()
        val from = date.minusDays(1).atTime(18, 0).atZone(zone).toInstant()
        val to = date.atTime(18, 0).atZone(zone).toInstant()
        val sleep = if (HealthPermission.getReadPermission(SleepSessionRecord::class) !in granted) null else runCatching {
            client(ctx).readRecords(ReadRecordsRequest(SleepSessionRecord::class, TimeRangeFilter.between(from, to))).records
                .maxByOrNull { it.endTime }
        }.getOrNull()
        val rhr = if (HealthPermission.getReadPermission(RestingHeartRateRecord::class) !in granted) null else runCatching {
            client(ctx).readRecords(ReadRecordsRequest(RestingHeartRateRecord::class, TimeRangeFilter.between(from, to))).records
                .lastOrNull()?.beatsPerMinute?.toInt()
        }.getOrNull()
        val clock = DateTimeFormatter.ofPattern("HH:mm")
        if (sleep == null && rhr == null) null else RecoveryDay(
            sleepMin = sleep?.let { java.time.Duration.between(it.startTime, it.endTime).toMinutes().toInt() },
            bedtime = sleep?.startTime?.atZone(zone)?.format(clock),
            wake = sleep?.endTime?.atZone(zone)?.format(clock),
            restingHr = rhr,
        )
    }

    /**
     * Average and peak heart rate inside one workout window, and minutes in each zone (counted from the record samples).
     * Zones use the 220-minus-age estimate. Null without permission or samples. Only the window is read, never the whole day.
     */
    suspend fun workoutHeart(ctx: Context, startMs: Long, endMs: Long, age: Double): WorkoutHeart? = withContext(Dispatchers.IO) {
        if (HealthPermission.getReadPermission(HeartRateRecord::class) !in granted(ctx)) return@withContext null
        runCatching {
            val samples = client(ctx).readRecords(ReadRecordsRequest(HeartRateRecord::class,
                TimeRangeFilter.between(Instant.ofEpochMilli(startMs), Instant.ofEpochMilli(endMs)))).records
                .flatMap { r -> r.samples.map { it.time.toEpochMilli() to it.beatsPerMinute.toInt() } }.sortedBy { it.first }
            if (samples.isEmpty()) return@runCatching null
            val max = (220 - age).coerceAtLeast(120.0)
            val zones = IntArray(5)
            // Each sample counts for the gap until the next one (capped at 2 min so a dropout doesn't count as time).
            samples.zipWithNext().forEach { (a, b) ->
                val pct = a.second / max
                val zone = when { pct >= 0.9 -> 4; pct >= 0.8 -> 3; pct >= 0.7 -> 2; pct >= 0.6 -> 1; pct >= 0.5 -> 0; else -> -1 }
                if (zone >= 0) zones[zone] += ((b.first - a.first).coerceAtMost(120_000L) / 60_000L).toInt()
            }
            WorkoutHeart(samples.map { it.second }.average().toInt(), samples.maxOf { it.second }, zones.toList())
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
