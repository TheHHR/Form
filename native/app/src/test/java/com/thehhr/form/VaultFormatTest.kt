package com.thehhr.form

import com.thehhr.form.data.Catalog
import com.thehhr.form.data.VaultData
import com.thehhr.form.data.VaultFormat
import com.thehhr.form.data.jsNum
import com.thehhr.form.data.jsTitle
import com.thehhr.form.data.jsonQuote
import com.thehhr.form.data.vaultDateHeading
import com.thehhr.form.data.parseVaultDateHeading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The native writers must produce exactly what the web app (www/app.js) produces.
 * Expected files in vault-web-out/ come from `node tools/web-vault-roundtrip.js` run on vault/.
 */
class VaultFormatTest {
    private val catalog = Catalog.parse(File("../../www/data/exercises.js").readText())
    private val format = VaultFormat(catalog)
    private fun fixture(name: String) = javaClass.getResource("/vault/$name.md")!!.readText()
    private fun web(name: String) = javaClass.getResource("/vault-web-out/$name.md")!!.readText()

    private fun load(): VaultData {
        val cfg = format.parseConfig(fixture("config"))
        val customs = catalog.registerCustoms(cfg.customExercises)
        val base = VaultData(
            routines = format.parseRoutines(fixture("routines")),
            customExercises = customs,
        )
        return format.applyConfig(cfg, base)
    }

    @Test fun routinesMatchWeb() {
        assertEquals(web("routines"), format.writeRoutines(load().routines))
    }

    @Test fun mealsMatchWeb() {
        assertEquals(web("meals"), format.writeMeals(format.parseMeals(fixture("meals"))))
    }

    @Test fun trainingLogsMatchWeb() {
        val d = load()
        assertEquals(web("training_logs"), format.writeTrainingLogs(format.parseTrainingLogs(fixture("training_logs")), d.prefs.units))
    }

    @Test fun diaryMatchesWeb() {
        assertEquals(web("nutrition_diary"), format.writeNutritionDiary(format.parseNutritionDiary(fixture("nutrition_diary"))))
    }

    @Test fun configMatchesWeb() {
        assertEquals(web("config"), format.writeConfig(load()))
    }

    @Test fun writersAreStable() {
        val d = load()
        val routines = format.writeRoutines(d.routines)
        assertEquals(routines, format.writeRoutines(format.parseRoutines(routines)))
        val logs = format.writeTrainingLogs(format.parseTrainingLogs(fixture("training_logs")), d.prefs.units)
        assertEquals(logs, format.writeTrainingLogs(format.parseTrainingLogs(logs), d.prefs.units))
        val diary = format.writeNutritionDiary(format.parseNutritionDiary(fixture("nutrition_diary")))
        assertEquals(diary, format.writeNutritionDiary(format.parseNutritionDiary(diary)))
    }

    // ---- deliberate fixes over the web app

    @Test fun hiddenEquipmentRoundTrips() {
        val d = load().let { it.copy(prefs = it.prefs.copy(hiddenEquipment = listOf("barbell", "cable"))) }
        val text = format.writeConfig(d)
        val back = format.applyConfig(format.parseConfig(text), VaultData(routines = d.routines))
        assertEquals(listOf("barbell", "cable"), back.prefs.hiddenEquipment)
        assertEquals(text, format.writeConfig(back.copy(customExercises = d.customExercises, exerciseTags = d.exerciseTags, liked = d.liked)))
    }

    @Test fun mealsWithoutIdGetDistinctIds() {
        val text = "## Mon, Jan 5, 2026\n- A 10 kcal · **1p · 1c · 1f**\n- B 20 kcal · **2p · 2c · 2f**\n"
        val meals = format.parseNutritionDiary(text).values.single().meals
        assertEquals(2, meals.size)
        assertNotEquals(meals[0].id, meals[1].id)
        assertTrue(meals.none { it.id == "0" })
    }

    @Test fun unknownDiaryCategoryIsKept() {
        val text = "## Mon, Jan 5, 2026\n### Pre-workout\n- Banana 100 kcal · **1p · 25c · 0f**\n\t- id: 5\n"
        val out = format.writeNutritionDiary(format.parseNutritionDiary(text))
        assertTrue(out, out.contains("### Pre-Workout\n- Banana 100 kcal"))
    }

    @Test fun routineRepsAbove60Survive() {
        val text = "## R\n- id: r1\n0025 3 * 80\n"
        assertEquals(80, format.parseRoutines(text).single().items.single().reps)
    }

    @Test fun timedLogWeightsSurvive() {
        val text = "## Mon, Jan 5, 2026\n- exercise: \"x\"\n\t- exerciseId: #0405\n\t- int: 2\n\t- dur(sec): 30, 40\n\t- weight(kg): 10, 12.5\n\t- id: 1767600000001\n"
        val log = format.parseTrainingLogs(text).single()
        assertEquals(listOf(10.0, 12.5), log.setWeights)
        assertTrue(format.writeTrainingLogs(listOf(log), com.thehhr.form.data.Units()).contains("weight(kg): 10, 12.5"))
    }

    @Test fun sessionRoutineRoundTrips() {
        val text = "## Mon, Jan 5, 2026\n- exercise: \"x\"\n\t- exerciseId: #0025\n\t- sets: 3\n\t- reps: 8, 8, 8\n\t- routine: Push | B\n\t- id: 1767600000000-aw-0025\n"
        val log = format.parseTrainingLogs(text).single()
        assertEquals("Push | B", log.routine)
        val out = format.writeTrainingLogs(listOf(log), com.thehhr.form.data.Units())
        assertTrue(out.contains("routine: Push / B")) // "|" is the line separator elsewhere in the vault
        assertEquals("Push / B", format.parseTrainingLogs(out).single().routine)
        // Logs without it (hand-logged, older files) stay without it.
        assertTrue(!format.writeTrainingLogs(listOf(log.copy(routine = null)), com.thehhr.form.data.Units()).contains("routine:"))
    }

    @Test fun healthRoundTripsAndKeepsSectionsItDoesNotKnow() {
        // "Allergies" and "Vaccines" stand in for sections a newer Form writes: an older build rewriting the file must keep them.
        val text = "# Health\n\n## Allergies\n\n### Peanuts\n- id: a1\n- severity: high\n\n## Recovery\n\n### 2026-12-03\n" +
            "- sleep 7h 20m · bed 23:40 · wake 07:00\n- resting hr 54 bpm\n\n## Vaccines\n\n- tetanus 2026-11-20\n"
        val h = format.parseHealth(text)
        assertEquals(440, h.recovery["2026-12-03"]?.sleepMin)
        assertEquals(54, h.recovery["2026-12-03"]?.restingHr)
        val out = format.writeHealth(h)
        assertTrue(out.contains("## Allergies\n\n### Peanuts\n- id: a1\n- severity: high"))
        assertTrue(out.contains("## Vaccines\n- tetanus 2026-11-20"))
        assertEquals(out, format.writeHealth(format.parseHealth(out))) // stable on a second pass
        assertEquals(h.recovery, format.parseHealth(out).recovery)
    }

    @Test fun cycleStartsRoundTrip() {
        val h = format.parseHealth("## Cycle\n\n- period starts 2026-11-20\n- period starts 2026-10-23\n- period starts not-a-date\n")
        assertEquals(listOf("2026-10-23", "2026-11-20"), h.periodStarts)
        assertEquals(h, format.parseHealth(format.writeHealth(h)))
    }

    @Test fun healthEntriesRoundTripInThe4130Format() {
        // Lines as 4.1.30 wrote them, plus a pulse and a note with odd characters.
        val text = "# Health\n\n## Body\n\n- 2026-12-05 · weight 74.2 · waist 82 · bodyfat 18.5\n\n## Check-ins\n\n" +
            "- 2026-12-05 · mood 4 · energy 2 · note slept badly, coffee x2\n\n## Blood pressure\n\n- 2026-12-05 · 128/82 mmHg · pulse 61\n" +
            "- 2026-12-04 · 118/76 mmHg\n\n## Symptoms\n\n- 2026-12-03 · id s1 · Knee · severity 2 · resolved · note sore after squats\n"
        val h = format.parseHealth(text)
        assertEquals(74.2, h.body["2026-12-05"]?.weight)
        assertEquals(null, h.body["2026-12-05"]?.chest)
        assertEquals(18.5, h.body["2026-12-05"]?.bodyFat)
        assertEquals(com.thehhr.form.data.CheckIn(4, 2, "slept badly, coffee x2"), h.checkins["2026-12-05"])
        assertEquals(com.thehhr.form.data.BloodPressure(128, 82, 61), h.bloodPressure["2026-12-05"])
        assertEquals(com.thehhr.form.data.BloodPressure(118, 76), h.bloodPressure["2026-12-04"])
        assertEquals(com.thehhr.form.data.Symptom("s1", "2026-12-03", "Knee", 2, null, "sore after squats", true), h.symptoms.single())
        val out = format.writeHealth(h)
        assertEquals(h.copy(extra = emptyList()), format.parseHealth(out).copy(extra = emptyList()))
        assertTrue(h.extra.isEmpty())
        // A "·" typed in a note or area can't split the line into fake fields.
        val odd = h.copy(symptoms = listOf(h.symptoms.single().copy(area = "Lower · back", note = "worse · mornings")))
        assertEquals("Lower - back", format.parseHealth(format.writeHealth(odd)).symptoms.single().area)
        assertEquals("worse - mornings", format.parseHealth(format.writeHealth(odd)).symptoms.single().note)
    }

    @Test fun medicationsAndHabitsRoundTrip() {
        // The medication block as 4.1.30 wrote it (no "since"), doses, and habits with their log.
        val text = "# Health\n\n## Medication\n\n### Vitamin D\n- id: med-1\n- dose: 1000 IU\n- times: 20:00, 08:00\n\n" +
            "## Doses\n\n- 2026-12-05 · 08:00 · med-1 · taken\n- 2026-12-05 · 20:00 · med-1 · skipped\n\n" +
            "## Habits\n\n### Stretch\n- id: h1\n\n### Read\n\n## Habit log\n\n- 2026-12-05 · h1 · read\n"
        val h = format.parseHealth(text)
        assertEquals(listOf(com.thehhr.form.data.Medication("med-1", "Vitamin D", "1000 IU", listOf("08:00", "20:00"))), h.medications)
        assertEquals(listOf(true, false), h.doses.map { it.taken })
        assertEquals(listOf("h1" to "Stretch", "read" to "Read"), h.habits.map { it.id to it.name }) // no id line: one from the name
        assertEquals(setOf("h1", "read"), h.habitDays["2026-12-05"])
        val withSince = h.copy(medications = h.medications.map { it.copy(since = "2026-12-01") })
        val out = format.writeHealth(withSince)
        assertEquals(withSince, format.parseHealth(out))
        assertEquals(out, format.writeHealth(format.parseHealth(out)))
    }

    @Test fun enteredStepsAndSleepRoundTrip() {
        val text = "## Entered\n\n- 2026-12-05 · steps 8200 · sleep 7h 20m · bed 23:40 · wake 07:00\n- 2026-12-06 · steps 4100\n- 2026-12-07 · nothing here\n" +
            "- 2026-12-08 · rhr 52 · burned 640\n"
        val h = format.parseHealth(text)
        assertEquals(com.thehhr.form.data.ManualDay(8200, 440, "23:40", "07:00"), h.manual["2026-12-05"])
        assertEquals(com.thehhr.form.data.ManualDay(steps = 4100), h.manual["2026-12-06"])
        assertEquals(null, h.manual["2026-12-07"])
        assertEquals(com.thehhr.form.data.ManualDay(restingHr = 52, kcalBurned = 640), h.manual["2026-12-08"])
        assertEquals(h, format.parseHealth(format.writeHealth(h)))
    }

    @Test fun medicationScheduleKeysRoundTrip() {
        val meds = listOf(
            com.thehhr.form.data.Medication("m1", "Iron", "1 tablet", listOf("08:00"), "2026-12-01", days = listOf(1, 3, 5), stock = 24, perDose = 2),
            com.thehhr.form.data.Medication("m2", "Ibuprofen", "400 mg", asNeeded = true, stock = 10),
        )
        val h = com.thehhr.form.data.HealthLog(medications = meds)
        val out = format.writeHealth(h)
        assertTrue(out.contains("- days: Mon, Wed, Fri"))
        assertTrue(out.contains("- as needed: yes"))
        assertEquals(meds, format.parseHealth(out).medications)
    }

    @Test fun goalsRoundTrip() {
        val h = com.thehhr.form.data.HealthLog(stepGoal = 10_000, sleepGoalMin = 450)
        val out = format.writeHealth(h)
        assertTrue(out.contains("## Goals\n\n- steps 10000\n- sleep 7h 30m"))
        assertEquals(h, format.parseHealth(out))
        assertEquals(com.thehhr.form.data.HealthLog(), format.parseHealth(format.writeHealth(com.thehhr.form.data.HealthLog()))) // none written when unset
    }

    @Test fun fastsRoundTrip() {
        val h = com.thehhr.form.data.HealthLog(fasts = listOf(com.thehhr.form.data.Fast("2026-12-05 20:00", "2026-12-06 12:10"),
            com.thehhr.form.data.Fast("2026-12-06 20:00")), fastGoalH = 18)
        val out = format.writeHealth(h)
        assertTrue(out.contains("- goal 18h\n- 2026-12-05 20:00 → 2026-12-06 12:10\n- 2026-12-06 20:00 →"))
        assertEquals(h, format.parseHealth(out))
    }

    @Test fun impossibleTimesAreDroppedNotFatal() {
        // Hand-edited nonsense: the reminder and fasting code parse these times while the vault loads.
        val text = "## Medication\n\n### Iron\n- id: m1\n- times: 25:00, 08:00\n\n## Fasting\n\n- 2026-12-05 99:99 →\n- 2026-12-06 20:00 → 2026-13-40 10:00\n\n" +
            "## Entered\n\n- 2026-12-05 · sleep 7h 0m · bed 24:30 · wake 07:00\n"
        val h = format.parseHealth(text)
        assertEquals(listOf("08:00"), h.medications.single().times)
        assertEquals(listOf(com.thehhr.form.data.Fast("2026-12-06 20:00")), h.fasts) // a bad start drops the fast; a bad end leaves it open
        assertEquals(null, h.manual["2026-12-05"]?.bedtime)
        assertEquals("07:00", h.manual["2026-12-05"]?.wake)
    }

    @Test fun customIdRegexIsAnchored() {
        val e = catalog.normalizeCustom(mapOf("name" to "X", "category" to "back", "id" to "c-1\" onfocus=\"x"))!!
        assertTrue(e.id.matches(Regex("^\\d{5}$")))
    }

    // ---- JS formatting helpers

    @Test fun jsHelpers() {
        assertEquals("75", jsNum(75.0))
        assertEquals("62.5", jsNum(62.5))
        assertEquals("0.0005", jsNum(0.0005))
        assertEquals("-300", jsNum(-300.0))
        assertEquals("Barbell Bench Press", jsTitle("barbell bench press"))
        assertEquals("3/4 Sit-Up", jsTitle("3/4 sit-up"))
        assertEquals("\"a \\\"b\\\"\"", jsonQuote("a \"b\""))
        assertEquals("Mon, Jan 5, 2026", vaultDateHeading("2026-01-05"))
        assertEquals("2026-01-05", parseVaultDateHeading("Mon, Jan 5, 2026"))
    }

    /** Importing exported routines again (supersets renumbered to ss11, ss12 on export) adds nothing; a changed one is new. */
    @Test fun reimportAddsNoDuplicates() {
        val existing = format.parseRoutines(fixture("routines"))
        val exported = format.parseRoutines(format.writeRoutines(existing))
        assertEquals(0, format.newRoutines(existing, exported).size)
        val changed = exported.first().let { it.copy(items = it.items.map { i -> i.copy(sets = i.sets + 1) }) }
        assertEquals(1, format.newRoutines(existing, listOf(changed)).size)
    }
}
