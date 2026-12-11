package com.thehhr.form.data

import kotlin.math.max
import kotlin.math.min

data class SetRow(
    val reps: Int = 10,
    val weight: Double? = null,
    /** Seconds for sec-unit items, minutes for min-unit items. */
    val duration: Double = 0.0,
    val distance: Double = 0.0,
    val done: Boolean = false,
)

data class Rest(
    val endsAt: Long,
    val total: Int,
    /** "sets" or "exercise". */
    val type: String,
    val exerciseId: String?,
    val warmup: Boolean = false,
    /** Millis left while paused; null when running. */
    val pausedRemaining: Long? = null,
    /** Set timer (type "set"): which row of [exerciseId] completes when it ends. */
    val setIndex: Int? = null,
)

data class ActiveWorkout(
    val date: String,
    val routineId: String,
    val routineName: String,
    val startedAt: Long,
    val paused: Boolean = false,
    val pausedAt: Long? = null,
    val pausedAccum: Long = 0,
    val sets: Map<String, List<SetRow>> = emptyMap(),
    val skipped: Set<String> = emptySet(),
    val extras: List<RoutineItem> = emptyList(),
    /** Original exercise id -> replacement id. */
    val replacements: Map<String, String> = emptyMap(),
    val jumpTo: String? = null,
    val rest: Rest? = null,
    /** When rest was skipped: the set clock counts up from here (after a finished rest it counts from rest.endsAt). */
    val setClockFrom: Long? = null,
) {
    val token: String get() = startedAt.toString()

    fun elapsedMs(now: Long = System.currentTimeMillis()): Long =
        max(0, now - startedAt - pausedAccum - if (paused && pausedAt != null) now - pausedAt else 0)

    fun rows(id: String) = sets[id] ?: emptyList()
    fun complete(id: String) = rows(id).let { it.isNotEmpty() && it.all(SetRow::done) }
}

/** A finished session as the summary screen shows it: frozen time, exercises done of all, and the logs it saved. */
data class WorkoutSummary(val name: String, val elapsedMs: Long, val done: Int, val total: Int, val logs: List<ProgressLog>)

/** Pure workout rules, ported from www/app.js (awSessionEntries, seedAwSets, syncAwLog, awRestDecision...). */
object WorkoutLogic {
    /**
     * Lower bound for a routine's length in whole minutes: rest between sets and exercises (when rest is on, a superset
     * resting once per round) plus the time of timed sets. Lifting time itself is unknown, so the UI says "Over N mins".
     */
    fun minMinutes(routine: Routine, prefs: Prefs): Int {
        val groups = routine.items.withIndex().groupBy { it.value.superset ?: "#${it.index}" }.values
        val rest = if (!prefs.restEnabled) 0.0 else
            groups.sumOf { g -> (g.maxOf { it.value.sets } - 1).coerceAtLeast(0) * prefs.restBetweenSets } +
                (groups.size - 1).coerceAtLeast(0) * prefs.restBetweenExercises
        val work = routine.items.filter { it.timed }.sumOf { it.sets * it.reps * (if (it.unitOrDefault == "min") 60.0 else 1.0) }
        return ((rest + work) / 60).toInt()
    }


    data class Entry(val item: RoutineItem, val added: Boolean)

    fun entries(s: ActiveWorkout, routine: Routine): List<Entry> {
        fun eff(item: RoutineItem) = s.replacements[item.exerciseId]?.let { item.copy(exerciseId = it) } ?: item
        val out = routine.items.map { Entry(eff(it), false) }.toMutableList()
        val seen = out.map { it.item.exerciseId }.toMutableSet()
        for (extra in s.extras) {
            val item = eff(extra)
            if (seen.add(item.exerciseId)) out += Entry(item, true)
        }
        return out
    }

    /** The routine as this session runs it (replacements + extras applied). */
    fun sessionRoutine(s: ActiveWorkout, routine: Routine) = routine.copy(items = entries(s, routine).map { it.item })

    private fun sorted(logs: List<ProgressLog>) = logs.sortedWith(compareByDescending<ProgressLog> { it.date }.thenByDescending { it.createdAt })

    private fun trackedWeight(log: ProgressLog) =
        log.setWeights?.any { it > 0 } == true || (log.setDurations == null && log.setDistances == null && (log.weight ?: 0.0) > 0)

    fun lastWeight(logs: List<ProgressLog>, id: String, includeTimed: Boolean = false): Double {
        val latest = sorted(logs.filter { it.exerciseId == id && (includeTimed || !it.timed) && trackedWeight(it) }).firstOrNull() ?: return 0.0
        val value = latest.setWeights?.filter { it > 0 }?.lastOrNull() ?: latest.weight ?: 0.0
        return round1(value).coerceIn(0.0, Limits.WEIGHT)
    }

    fun lastDistance(logs: List<ProgressLog>, id: String): Double? {
        for (log in sorted(logs.filter { it.exerciseId == id && it.timed })) {
            val v = log.setDistances?.lastOrNull() ?: continue
            if (v > 0) return round1(v.coerceIn(0.0, Limits.DISTANCE))
        }
        return null
    }

    fun seed(item: RoutineItem, logs: List<ProgressLog>): List<SetRow> {
        val count = item.sets.coerceIn(1, Limits.SETS)
        if (item.timed) {
            val sec = item.unitOrDefault == "sec"
            val unitLog = sorted(logs.filter { it.exerciseId == item.exerciseId && it.timed && it.durUnit == (if (sec) "sec" else "min") }).firstOrNull()
            val last = unitLog?.setDurations?.lastOrNull()
            val duration = when {
                last == null -> item.reps.toDouble()
                sec -> jsRound(last.coerceIn(0.0, 1.0) * 60).toDouble()
                else -> jsRound(last).toDouble().coerceIn(0.0, 60.0)
            }
            val dist = if (item.distance) lastDistance(logs, item.exerciseId) ?: 0.0 else 0.0
            val weight = if (item.weighted) lastWeight(logs, item.exerciseId, true) else null
            return List(count) { SetRow(duration = duration, distance = dist, weight = weight) }
        }
        val weight = if (item.weighted) lastWeight(logs, item.exerciseId) else null
        return List(count) { SetRow(reps = item.reps, weight = weight) }
    }

    fun start(routine: Routine, logs: List<ProgressLog>, now: Long = System.currentTimeMillis()) = ActiveWorkout(
        date = today(), routineId = routine.id, routineName = routine.name, startedAt = now,
        sets = routine.items.associate { it.exerciseId to seed(it, logs) },
    )

    /** Keeps `sets` in step with the session items (after add/replace/remove). */
    fun syncSets(s: ActiveWorkout, routine: Routine, logs: List<ProgressLog>): ActiveWorkout {
        val items = entries(s, routine).map { it.item }
        val ids = items.map { it.exerciseId }.toSet()
        val sets = items.associate { it.exerciseId to (s.sets[it.exerciseId] ?: seed(it, logs)) }
        val jump = s.jumpTo?.takeIf { it in ids && !(sets[it]?.let { r -> r.isNotEmpty() && r.all(SetRow::done) } ?: false) && it !in s.skipped }
        return s.copy(sets = sets, skipped = s.skipped.filter { it in ids }.toSet(), jumpTo = jump)
    }


    /**
     * Sets row [index] to [row] and copies whatever value changed (reps, weight, time, distance) to the later sets
     * that aren't done yet, so editing set 1 sets up the rest. Done sets and the done flag itself are never copied.
     */
    fun carryForward(rows: List<SetRow>, index: Int, row: SetRow): List<SetRow> {
        val before = rows.getOrNull(index) ?: return rows
        return rows.mapIndexed { i, r ->
            when {
                i == index -> row
                i < index || r.done -> r
                else -> r.copy(
                    reps = if (row.reps != before.reps) row.reps else r.reps,
                    weight = if (row.weight != before.weight) row.weight else r.weight,
                    duration = if (row.duration != before.duration) row.duration else r.duration,
                    distance = if (row.distance != before.distance) row.distance else r.distance,
                )
            }
        }
    }
    fun awLogId(s: ActiveWorkout, exerciseId: String) = "${s.token}-aw-$exerciseId"

    /** Rewrites this session's log for one exercise from its checked sets (syncAwLog). */
    fun syncLog(logs: List<ProgressLog>, s: ActiveWorkout, item: RoutineItem): List<ProgressLog> {
        val id = awLogId(s, item.exerciseId)
        val rest = logs.filter { !(it.sessionId == s.token && it.exerciseId == item.exerciseId) && it.id != id }
        val checked = s.rows(item.exerciseId).filter { it.done }.take(Limits.SETS)
        if (checked.isEmpty()) return rest
        val weights = checked.map { round1((it.weight ?: 0.0).coerceIn(0.0, Limits.WEIGHT)) }
        val tracked = weights.filter { it > 0 }
        val now = System.currentTimeMillis()
        if (item.timed) {
            val sec = item.unitOrDefault == "sec"
            val durs = checked.map { r -> val raw = r.duration.coerceIn(0.0, Limits.DURATION); round4(if (sec) raw / 60 else raw).coerceIn(0.0, Limits.DURATION) }
            val dists = if (item.distance) checked.map { round1(it.distance.coerceIn(0.0, Limits.DISTANCE)) } else emptyList()
            val hasDur = durs.any { it > 0 }
            val hasDist = dists.any { it > 0 }
            if (!hasDur && !hasDist) return rest
            return rest + ProgressLog(
                id = id, exerciseId = item.exerciseId, date = s.date, intervals = checked.size,
                weight = tracked.lastOrNull(), durUnit = if (sec) "sec" else "min",
                setDurations = durs.takeIf { hasDur }, setDistances = dists.takeIf { hasDist },
                setWeights = weights.takeIf { tracked.isNotEmpty() }, createdAt = now, sessionId = s.token, routine = s.routineName,
            )
        }
        val reps = checked.map { it.reps.coerceIn(1, Limits.REPS) }
        return rest + ProgressLog(
            id = id, exerciseId = item.exerciseId, date = s.date, sets = checked.size, reps = reps.first(),
            weight = tracked.lastOrNull(), setReps = reps, setWeights = weights, createdAt = now, sessionId = s.token, routine = s.routineName,
        )
    }

    /** What [s] saves when finished: the same logs [syncLog] writes for its non-skipped exercises, so the numbers match Progress. */
    fun summary(s: ActiveWorkout, routine: Routine, now: Long = System.currentTimeMillis()): WorkoutSummary {
        val items = entries(s, routine).map { it.item }.filter { it.exerciseId !in s.skipped }
        val logs = items.fold(emptyList<ProgressLog>()) { acc, item -> syncLog(acc, s, item) }
        return WorkoutSummary(s.routineName, s.elapsedMs(now), items.count { s.complete(it.exerciseId) }, items.size, logs)
    }

    /** Removes every log this session wrote (discard). */
    fun discardLogs(logs: List<ProgressLog>, s: ActiveWorkout) =
        logs.filter { it.sessionId != s.token && !it.id.startsWith("${s.token}-aw-") }

    /** The exercise whose next set is up: the jump target, else the first not-done, not-skipped one. */
    fun nextTarget(s: ActiveWorkout, routine: Routine): RoutineItem? {
        val items = entries(s, routine).map { it.item }
        val jump = s.jumpTo?.takeIf { it !in s.skipped && !s.complete(it) }
        return items.firstOrNull { it.exerciseId == jump } ?: items.firstOrNull { it.exerciseId !in s.skipped && !s.complete(it.exerciseId) }
    }

    enum class RestKind { BETWEEN_SETS, BETWEEN_EXERCISES, NONE }

    fun restDecision(s: ActiveWorkout, routine: Routine, item: RoutineItem): RestKind {
        val items = entries(s, routine).map { it.item }
        val myPending = s.rows(item.exerciseId).any { !it.done }
        fun nextUp() = items.any { it.exerciseId != item.exerciseId && it.exerciseId !in s.skipped && !s.complete(it.exerciseId) }
        val partner = item.superset?.let { tok -> items.firstOrNull { it !== item && it.exerciseId != item.exerciseId && it.superset == tok } }
        if (partner == null || partner.exerciseId in s.skipped || s.complete(partner.exerciseId)) {
            if (myPending) return RestKind.BETWEEN_SETS
            return if (nextUp()) RestKind.BETWEEN_EXERCISES else RestKind.NONE
        }
        val firstIsMe = items.indexOfFirst { it.exerciseId == item.exerciseId } < items.indexOfFirst { it.exerciseId == partner.exerciseId }
        if (firstIsMe) {
            if (s.rows(partner.exerciseId).any { !it.done }) return RestKind.NONE
            if (myPending) return RestKind.BETWEEN_SETS
            return if (nextUp()) RestKind.BETWEEN_EXERCISES else RestKind.NONE
        }
        if (myPending || s.rows(partner.exerciseId).any { !it.done }) return RestKind.BETWEEN_SETS
        return if (nextUp()) RestKind.BETWEEN_EXERCISES else RestKind.NONE
    }

    fun record(logs: List<ProgressLog>, id: String): Double? =
        logs.filter { it.exerciseId == id && !it.timed }
            .flatMap { l -> l.setWeights?.filter { it > 0 }?.takeIf { it.isNotEmpty() } ?: listOfNotNull(l.weight?.takeIf { it > 0 }) }
            .maxOrNull()

    /** One exercise over time: a value per training day, oldest first, with what it measures and its unit. */
    data class Trend(val label: String, val unit: String, val points: List<Pair<String, Double>>)

    /**
     * Per-exercise progress: the heaviest set each day for weighted lifts, the most reps in a set for body-weight ones,
     * and total distance (else time, in minutes) for timed ones. Null when the exercise has no logs.
     */
    fun trend(logs: List<ProgressLog>, id: String, units: Units): Trend? {
        val mine = logs.filter { it.exerciseId == id }.takeIf { it.isNotEmpty() } ?: return null
        val days = mine.groupBy { it.date }.toSortedMap()
        fun weights(l: ProgressLog) = l.setWeights?.filter { it > 0 }?.takeIf { it.isNotEmpty() } ?: listOfNotNull(l.weight?.takeIf { it > 0 })
        fun series(label: String, unit: String, value: (List<ProgressLog>) -> Double?) =
            Trend(label, unit, days.mapNotNull { (d, l) -> value(l)?.takeIf { it > 0 }?.let { d to it } })
        val strength = mine.filter { !it.timed }
        return when {
            strength.any { weights(it).isNotEmpty() } -> series("Heaviest set", units.weight) { l -> l.filter { !it.timed }.flatMap(::weights).maxOrNull() }
            strength.size * 2 >= mine.size -> series("Most reps in a set", "reps") { l ->
                l.filter { !it.timed }.flatMap { it.setReps ?: listOfNotNull(it.reps) }.maxOrNull()?.toDouble()
            }
            mine.any { it.setDistances != null } -> series("Distance", units.distance) { l -> l.sumOf { it.setDistances?.sum() ?: 0.0 } }
            else -> series("Time", "min") { l -> l.sumOf { it.setDurations?.sum() ?: 0.0 } }
        }
    }

    fun formatLog(log: ProgressLog, units: Units): String {
        fun range(values: List<Double>, suffix: String): String {
            val lo = values.min(); val hi = values.max()
            return if (lo == hi) "${jsNum(lo)}$suffix" else "${jsNum(lo)}-${jsNum(hi)}$suffix"
        }
        if (log.timed) {
            val parts = mutableListOf<String>()
            val intervals = log.intervals ?: max(log.setDurations?.size ?: 0, log.setDistances?.size ?: 0)
            if (intervals > 0) parts += "$intervals ${if (intervals == 1) "interval" else "intervals"}"
            val dur = log.setDurations?.sum() ?: 0.0
            if (dur > 0) parts += if (log.durUnit == "sec" || dur < 1) "${jsRound(dur * 60)} sec" else "${jsRound(dur)} min"
            val dist = round1(log.setDistances?.sum() ?: 0.0)
            if (dist > 0) parts += "${jsNum(dist)} ${units.distance}"
            val w = log.setWeights?.filter { it > 0 }.orEmpty()
            if (w.isNotEmpty()) parts += range(w, " ${units.weight}")
            return parts.joinToString(" · ")
        }
        val w = log.setWeights?.filter { it > 0 }?.takeIf { it.isNotEmpty() } ?: listOfNotNull(log.weight?.takeIf { it > 0 })
        val wt = if (w.isNotEmpty()) " × ${range(w, " ${units.weight}")}" else ""
        val reps = log.setReps?.takeIf { it.isNotEmpty() }?.map { it.toDouble() }
        val sets = "${log.sets} set${if (log.sets == 1) "" else "s"}"
        return if (reps != null) "$sets × ${range(reps, " reps")}$wt" else "$sets × ${log.reps} reps$wt"
    }

    /** Training volume (kg·reps) of a strength log. */
    fun volume(log: ProgressLog): Double {
        if (log.timed) return 0.0
        val reps = log.setReps ?: List(log.sets ?: 0) { log.reps ?: 0 }
        val ws = log.setWeights
        return reps.indices.sumOf { i -> reps[i] * (ws?.getOrNull(i) ?: log.weight ?: 0.0) }
    }

    fun clampWeight(v: Double) = min(Limits.WEIGHT, max(0.0, v))

    /** Pausing freezes a running countdown. A rest that already ended is only the set clock now, and is left alone. */
    fun pause(w: ActiveWorkout, now: Long): ActiveWorkout = if (w.paused) w else w.copy(paused = true, pausedAt = now,
        rest = w.rest?.let { r -> if (r.pausedRemaining == null && r.endsAt > now) r.copy(pausedRemaining = r.endsAt - now) else r })

    /**
     * Resuming restarts a frozen countdown. A rest that had ended before the pause stays ended and becomes the set clock:
     * it used to come back as a 0-second rest (a flash of "Rest", the end beep again, the set clock back at 0).
     * The up-counting set clock leaves the pause out.
     */
    fun resume(w: ActiveWorkout, now: Long): ActiveWorkout {
        if (!w.paused) return w
        val at = w.pausedAt ?: now
        val gap = (now - at).coerceAtLeast(0)
        fun shift(t: Long) = min(t, at) + gap // started during the pause: counts from the resume
        val r = w.rest
        val frozen = r?.pausedRemaining?.takeIf { it > 0 }
        val ended = r != null && r.type != "set" && frozen == null
        return w.copy(
            paused = false, pausedAt = null, pausedAccum = w.pausedAccum + gap,
            rest = when {
                r == null || ended -> null
                frozen != null -> r.copy(endsAt = now + frozen, pausedRemaining = null)
                else -> r.copy(pausedRemaining = null) // an expired set timer: it completes on its own
            },
            setClockFrom = if (ended) shift(r!!.endsAt) else w.setClockFrom?.let(::shift),
        )
    }

    /** While paused nothing counts down: a rest started then (a set checked, +30 s) waits, frozen, for Resume. */
    fun holdIfPaused(w: ActiveWorkout, now: Long): ActiveWorkout {
        val r = w.rest
        return if (w.paused && r != null && r.pausedRemaining == null && r.endsAt > now) w.copy(rest = r.copy(pausedRemaining = r.endsAt - now)) else w
    }

    /** One session of a day's training. [start]/[end] (ms) are null for sets logged outside a live workout. */
    data class DaySession(val name: String, val minutes: Int, val sets: Int, val kcal: Double, val start: Long?, val end: Long?)

    /**
     * Net MET of a lifting session, rests included: the Compendium's resistance training (multiple exercises, 8–15 reps)
     * is 3.5, minus the 1 MET of rest the day's total already holds. 4.0 read as vigorous lifting for the whole session
     * and made the burn too high.
     */
    private const val LIFT_NET_MET = 2.5

    /**
     * Minutes a session's burn counts: its span, but at most 3 a set plus 10 of warm-up, so a workout left running
     * (paused, tucked away, or finished late) isn't burning the whole time. The span itself still shows as its length.
     */
    fun burnMinutes(spanMin: Int, sets: Int) = minOf(spanMin, sets * 3 + 10)

    /**
     * The day's training grouped by session, for the Home activity card. The name is the routine the session logged;
     * older logs don't keep it, so for them it's the routine sharing most of the exercises (at least half; a tie goes to
     * the routine scheduled that weekday, then to the closest fit), else "Workout". A live session runs from its token (start
     * time) to its last logged set; sets logged by hand count 2 min each.
     */
    fun daySessions(data: VaultData, date: String, kg: Double): List<DaySession> {
        val scheduled = runCatching { data.schedule[java.time.LocalDate.parse(date).dayOfWeek.value % 7] }.getOrNull()
        return data.logs.filter { it.date == date }.groupBy { it.sessionId }.map { (session, logs) ->
            val ids = logs.map { it.exerciseId }.toSet()
            fun overlap(r: Routine) = r.items.count { it.exerciseId in ids }
            // Ties go to that weekday's scheduled routine, then to the one with the fewest exercises the session didn't do.
            val guess = data.routines.maxWithOrNull(compareBy<Routine>(::overlap).thenBy { it.id == scheduled }.thenByDescending { r -> r.items.size - overlap(r) })
                ?.takeIf { overlap(it) * 2 >= ids.size }
            val sets = logs.sumOf { if (it.timed) it.intervals ?: 0 else it.sets ?: 0 }
            val start = session?.toLongOrNull()
            val end = start?.let { logs.maxOf { l -> l.createdAt } }
            val span = if (start != null && end != null) end - start else -1
            // shortcut: pauses count as training time (not stored per session); fine for an estimate.
            val minutes = if (span in 60_000..4 * 3_600_000) (span / 60_000).toInt() else (sets * 2).coerceAtLeast(1)
            DaySession(logs.firstNotNullOfOrNull { it.routine } ?: guess?.name ?: "Workout", minutes, sets, LIFT_NET_MET * kg * burnMinutes(minutes, sets) / 60.0,
                start?.takeIf { span >= 0 }, end?.takeIf { span >= 0 })
        }.sortedBy { it.start ?: Long.MAX_VALUE }
    }
}
