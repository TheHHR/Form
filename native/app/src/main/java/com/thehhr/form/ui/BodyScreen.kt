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
import com.thehhr.form.data.BodyDay
import com.thehhr.form.data.CheckIn
import com.thehhr.form.data.jsNumber
import com.thehhr.form.data.today

/** Progress card: latest check-in and body measurements, with a Log button that opens [BodyLogSheet]. */
@Composable
fun BodyCard(vm: FormStore) {
    var open by remember { mutableStateOf(false) }
    val health = vm.data.health
    val bodyDate = health.body.keys.maxOrNull()
    val body = bodyDate?.let { health.body[it] }
    val moodEntry = health.checkins.maxByOrNull { it.key }
    val unit = vm.data.prefs.units.weight
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Body & mood", Modifier.weight(1f), style = MaterialTheme.typography.titleMediumEmphasized)
                Button(onClick = { open = true }, shapes = ButtonDefaults.shapes()) { Text("Log") }
            }
            if (body != null || moodEntry != null) {
                body?.let { b ->
                    Text(listOfNotNull(
                        b.weight?.let { "Weight ${num(it)} $unit" },
                        b.waist?.let { "Waist ${num(it)} cm" },
                        b.bodyFat?.let { "Body fat ${num(it)}%" },
                    ).joinToString(" · ").ifEmpty { "Measurements on ${displayDate(bodyDate!!)}" }, style = MaterialTheme.typography.bodyMedium)
                }
                moodEntry?.let { (d, c) ->
                    Text("Mood ${c.mood}/5 · Energy ${c.energy}/5 · ${displayDate(d)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (open) BodyLogSheet(vm, onClose = { open = false })
}

/** One sheet for today's measurements and check-in. Empty fields are left out, so you log only what you measured. */
@Composable
fun BodyLogSheet(vm: FormStore, onClose: () -> Unit) {
    val unit = vm.data.prefs.units.weight
    var weight by remember { mutableStateOf("") }
    var waist by remember { mutableStateOf("") }
    var chest by remember { mutableStateOf("") }
    var arms by remember { mutableStateOf("") }
    var bodyFat by remember { mutableStateOf("") }
    var mood by remember { mutableStateOf(0) }
    var energy by remember { mutableStateOf(0) }
    var note by remember { mutableStateOf("") }
    fun parsed(s: String) = jsNumber(s).takeIf { s.isNotBlank() && it.isFinite() && it > 0 }
    FormSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Log today", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text("Fill in what you measured. Blank fields are not saved.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(weight, { weight = it.take(6) }, Modifier.fillMaxWidth(), label = { Text("Weight ($unit)") }, singleLine = true)
            OutlinedTextField(waist, { waist = it.take(6) }, Modifier.fillMaxWidth(), label = { Text("Waist (cm)") }, singleLine = true)
            OutlinedTextField(chest, { chest = it.take(6) }, Modifier.fillMaxWidth(), label = { Text("Chest (cm)") }, singleLine = true)
            OutlinedTextField(arms, { arms = it.take(6) }, Modifier.fillMaxWidth(), label = { Text("Arms (cm)") }, singleLine = true)
            OutlinedTextField(bodyFat, { bodyFat = it.take(5) }, Modifier.fillMaxWidth(), label = { Text("Body fat (%)") }, singleLine = true)
            Text("Mood", style = MaterialTheme.typography.labelLargeEmphasized)
            ScaleRow(mood) { mood = it }
            Text("Energy", style = MaterialTheme.typography.labelLargeEmphasized)
            ScaleRow(energy) { energy = it }
            OutlinedTextField(note, { note = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Note (optional)") }, minLines = 2)
            Spacer(Modifier.height(4.dp))
            val hasAnything = listOf(parsed(weight), parsed(waist), parsed(chest), parsed(arms), parsed(bodyFat)).any { it != null } || mood > 0 || energy > 0
            Button(onClick = {
                val date = today()
                if (listOf(parsed(weight), parsed(waist), parsed(chest), parsed(arms), parsed(bodyFat)).any { it != null })
                    vm.saveBody(date, BodyDay(parsed(weight), parsed(waist), parsed(chest), parsed(arms), parsed(bodyFat)))
                if (mood > 0 && energy > 0) vm.saveCheckIn(date, CheckIn(mood, energy, note.trim()))
                onClose()
            }, enabled = hasAnything, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) { Text("Save") }
            TextButton(onClick = onClose, Modifier.fillMaxWidth()) { Text("Cancel") }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** 1 to 5 buttons; tap the selected one again to clear it. */
@Composable
private fun ScaleRow(value: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (1..5).forEach { n ->
            if (value == n) Button(onClick = { onChange(0) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) { Text("$n") }
            else androidx.compose.material3.FilledTonalButton(onClick = { onChange(n) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) { Text("$n") }
        }
    }
}
