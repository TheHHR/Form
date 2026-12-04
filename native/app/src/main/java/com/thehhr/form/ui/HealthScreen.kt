@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.thehhr.form.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.thehhr.form.FormStore
import com.thehhr.form.data.BloodPressure
import com.thehhr.form.data.DoseLog
import com.thehhr.form.data.HealthFlags
import com.thehhr.form.data.Medication
import com.thehhr.form.data.Symptom
import com.thehhr.form.data.WeeklyReport
import com.thehhr.form.data.today
import java.time.LocalDate

/**
 * Progress card for Phase 4: blood pressure and resting heart rate flags, the weekly report,
 * medication doses, symptoms and (when on) cycle. Hidden details stay in health.md.
 */
@Composable
fun HealthCard(vm: FormStore) {
    val health = vm.data.health
    val date = LocalDate.parse(today())
    val bpByDate = health.bloodPressure.mapValues { it.value.systolic.toDouble() }
    val bpNow = health.bloodPressure[today()]
    val bpFlag = bpNow != null && HealthFlags.outOfRange(bpNow.systolic.toDouble(), HealthFlags.window(bpByDate, date))
    val rhrByDate = health.recovery.mapNotNull { (d, r) -> r.restingHr?.let { d to it.toDouble() } }.toMap()
    val rhrNow = health.recovery[today()]?.restingHr
    val rhrFlag = rhrNow != null && HealthFlags.outOfRange(rhrNow.toDouble(), HealthFlags.window(rhrByDate, date))
    val openSymptoms = health.symptoms.filter { !it.resolved }
    val report = health.reports.maxByOrNull { it.weekStart }

    var sheet by remember { mutableStateOf<String?>(null) }

    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Health", style = MaterialTheme.typography.titleMediumEmphasized)
            if (bpNow != null) {
                Text("Blood pressure ${bpNow.systolic}/${bpNow.diastolic} mmHg" + if (bpFlag) " · above your usual range" else "",
                    style = MaterialTheme.typography.bodyMedium)
            }
            if (rhrNow != null) {
                Text("Resting heart rate $rhrNow bpm" + if (rhrFlag) " · outside your usual range" else "",
                    style = MaterialTheme.typography.bodyMedium)
            }
            if (bpFlag || rhrFlag) {
                Text("Wellness note only, not a diagnosis. If you feel unwell or readings stay high, talk to a clinician.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (openSymptoms.isNotEmpty()) {
                Text("Open symptoms: " + openSymptoms.joinToString(" · ") { "${it.area} (${it.severity}/3)" },
                    style = MaterialTheme.typography.bodyMedium)
            }
            report?.let { r ->
                Text("Week of ${r.weekStart}", style = MaterialTheme.typography.labelLargeEmphasized)
                r.lines.take(4).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { sheet = "bp" }, shapes = ButtonDefaults.shapes()) { Text("Blood pressure") }
                FilledTonalButton(onClick = { sheet = "symptom" }, shapes = ButtonDefaults.shapes()) { Text("Symptom") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { sheet = "meds" }, shapes = ButtonDefaults.shapes()) { Text("Medication") }
                if (vm.device.cycleEnabled) FilledTonalButton(onClick = { vm.logPeriodStart(today()) }, shapes = ButtonDefaults.shapes()) { Text("Period started") }
                FilledTonalButton(onClick = { sheet = "report" }, shapes = ButtonDefaults.shapes()) { Text("Weekly report") }
            }
        }
    }
    when (sheet) {
        "bp" -> BloodPressureSheet(vm) { sheet = null }
        "symptom" -> SymptomSheet(vm) { sheet = null }
        "meds" -> MedicationSheet(vm) { sheet = null }
        "report" -> WeeklyReportSheet(vm) { sheet = null }
    }
}

@Composable
private fun BloodPressureSheet(vm: FormStore, onClose: () -> Unit) {
    var sys by remember { mutableStateOf("") }
    var dia by remember { mutableStateOf("") }
    val s = sys.toIntOrNull()?.takeIf { it in 60..250 }
    val d = dia.toIntOrNull()?.takeIf { it in 30..150 }
    FormSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Blood pressure", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text("Enter today's reading in mmHg. Form only compares it with your own recent readings.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(sys, { sys = it.take(3) }, Modifier.fillMaxWidth(), label = { Text("Systolic (top)") }, singleLine = true)
            OutlinedTextField(dia, { dia = it.take(3) }, Modifier.fillMaxWidth(), label = { Text("Diastolic (bottom)") }, singleLine = true)
            Button(onClick = {
                if (s != null && d != null) { vm.saveBloodPressure(today(), BloodPressure(s, d)); onClose() }
            }, enabled = s != null && d != null, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Save") }
            TextButton(onClick = onClose, Modifier.fillMaxWidth()) { Text("Cancel") }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SymptomSheet(vm: FormStore, onClose: () -> Unit) {
    var area by remember { mutableStateOf("") }
    var severity by remember { mutableStateOf(0) }
    var note by remember { mutableStateOf("") }
    FormSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Log a symptom", style = MaterialTheme.typography.headlineSmallEmphasized)
            OutlinedTextField(area, { area = it.take(30) }, Modifier.fillMaxWidth(), label = { Text("Where (e.g. left knee)") }, singleLine = true)
            Text("Severity", style = MaterialTheme.typography.labelLargeEmphasized)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..3).forEach { n ->
                    if (severity == n) Button(onClick = { severity = 0 }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) { Text("$n") }
                    else FilledTonalButton(onClick = { severity = n }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) { Text("$n") }
                }
            }
            OutlinedTextField(note, { note = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Note (optional)") }, minLines = 2)
            Button(onClick = {
                vm.saveSymptom(Symptom(id = "", date = today(), area = area.trim(), severity = severity, note = note))
                onClose()
            }, enabled = area.isNotBlank() && severity > 0, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Save") }
            TextButton(onClick = onClose, Modifier.fillMaxWidth()) { Text("Cancel") }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Add a medication with times, and mark today's doses taken or skipped. */
@Composable
private fun MedicationSheet(vm: FormStore, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var dose by remember { mutableStateOf("") }
    var times by remember { mutableStateOf("") }
    val parsedTimes = times.split(",").map { it.trim() }.filter { Regex("^\\d{1,2}:\\d{2}$").matches(it) }
    FormSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Medication", style = MaterialTheme.typography.headlineSmallEmphasized)
            vm.data.health.medications.forEach { m ->
                Text("${m.name} · ${m.dose} · ${m.times.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    m.times.forEach { t ->
                        val taken = vm.data.health.doses.any { it.date == today() && it.medId == m.id && it.time == t && it.taken }
                        FilledTonalButton(onClick = { vm.logDose(DoseLog(today(), m.id, t, !taken)) }, shapes = ButtonDefaults.shapes()) {
                            Text("$t " + if (taken) "taken" else "log")
                        }
                    }
                }
                TextButton(onClick = { vm.deleteMedication(m.id) }) { Text("Remove ${m.name}") }
            }
            OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("New medication") }, singleLine = true)
            OutlinedTextField(dose, { dose = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Dose (e.g. 10 mg)") }, singleLine = true)
            OutlinedTextField(times, { times = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Times (e.g. 08:00, 20:00)") }, singleLine = true)
            Button(onClick = {
                vm.saveMedication(Medication(id = "", name = name, dose = dose, times = parsedTimes))
                name = ""; dose = ""; times = ""
            }, enabled = name.isNotBlank() && parsedTimes.isNotEmpty(), modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Add") }
            Text("Reminders for these times are not sent yet. Doses are only recorded here.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onClose, Modifier.fillMaxWidth()) { Text("Done") }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun WeeklyReportSheet(vm: FormStore, onClose: () -> Unit) {
    val start = LocalDate.parse(today()).minusDays(((LocalDate.parse(today()).dayOfWeek.value - 1)).toLong()).toString()
    val lines = remember(start) { weeklySummary(vm, start) }
    FormSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Week of $start", style = MaterialTheme.typography.headlineSmallEmphasized)
            lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Button(onClick = { vm.saveWeeklyReport(WeeklyReport(start, lines)); onClose() },
                modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Save to health.md") }
            TextButton(onClick = onClose, Modifier.fillMaxWidth()) { Text("Close") }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Plain-text summary from logged data. No AI call, so it works offline and is checkable. */
private fun weeklySummary(vm: FormStore, weekStart: String): List<String> {
    val start = LocalDate.parse(weekStart)
    val days = (0L..6L).map { start.plusDays(it).toString() }.toSet()
    val h = vm.data.health
    val out = mutableListOf<String>()
    val sleep = days.mapNotNull { h.recovery[it]?.sleepMin }
    if (sleep.isNotEmpty()) out += "Sleep average ${sleep.average().toInt() / 60}h ${sleep.average().toInt() % 60}m over ${sleep.size} nights"
    val rhr = days.mapNotNull { h.recovery[it]?.restingHr }
    if (rhr.isNotEmpty()) out += "Resting heart rate average ${rhr.average().toInt()} bpm"
    val bp = days.mapNotNull { h.bloodPressure[it] }
    if (bp.isNotEmpty()) out += "Blood pressure average ${bp.map { it.systolic }.average().toInt()}/${bp.map { it.diastolic }.average().toInt()} mmHg over ${bp.size} readings"
    val mood = days.mapNotNull { h.checkins[it]?.mood }
    val energy = days.mapNotNull { h.checkins[it]?.energy }
    if (mood.isNotEmpty()) out += "Mood average ${"%.1f".format(mood.average())}/5, energy ${"%.1f".format(energy.average())}/5"
    val weights = days.mapNotNull { h.body[it]?.weight }
    if (weights.isNotEmpty()) out += "Weight ${num(weights.last())} logged this week"
    val missed = h.doses.count { it.date in days && !it.taken }
    val taken = h.doses.count { it.date in days && it.taken }
    if (taken + missed > 0) out += "Doses taken $taken, skipped $missed"
    val open = h.symptoms.count { it.date in days && !it.resolved }
    if (open > 0) out += "$open symptom${if (open == 1) "" else "s"} logged, not yet resolved"
    if (out.isEmpty()) out += "Nothing logged this week yet"
    return out
}
