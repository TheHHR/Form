@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.thehhr.form.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.thehhr.form.FormStore
import com.thehhr.form.data.HealthLog
import com.thehhr.form.data.WorkoutLogic

/** Health: sleep and resting heart rate from Health Connect, as trends over the last weeks. Opened from Home's Health card. */
@Composable
fun HealthScreen(vm: FormStore, nav: Nav) {
    val health = vm.data.health
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val sleep = remember(health) { Recovery.sleepTrend(health) }
    val heart = remember(health) { Recovery.restingTrend(health) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { FormTopBar("Health", scroll, onBack = nav::pop) },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { SectionTitle("Sleep & recovery") }
            if (!vm.device.recoveryEnabled) item {
                Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Sleep and resting heart rate come from Health Connect (a watch, ring or phone that tracks sleep). " +
                            "Turn on Recovery in Settings to see them here.", style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = { nav.push(Route.Settings) }, shapes = ButtonDefaults.shapes()) { Text("Open Settings") }
                    }
                }
            }
            if (sleep.points.size >= 2) item { TrendCard(sleep) }
            if (heart.points.size >= 2) item { TrendCard(heart, lowerIsBetter = true) }
            if (vm.device.recoveryEnabled && sleep.points.size < 2 && heart.points.size < 2) item {
                EmptyNote("Charts appear after two nights synced from Health Connect.")
            }
        }
    }
}

/** Recovery numbers for Home and the Health screen (pure, tested). */
object Recovery {
    /** Hours slept per night (keyed by the wake-up date), the last [days] nights with data. */
    fun sleepTrend(h: HealthLog, days: Int = 30) = WorkoutLogic.Trend("Sleep", "h",
        h.recovery.toSortedMap().mapNotNull { (d, r) -> r.sleepMin?.takeIf { it > 0 }?.let { d to Math.round(it / 6.0) / 10.0 } }.takeLast(days))

    fun restingTrend(h: HealthLog, days: Int = 30) = WorkoutLogic.Trend("Resting heart rate", "bpm",
        h.recovery.toSortedMap().mapNotNull { (d, r) -> r.restingHr?.takeIf { it > 0 }?.let { d to it.toDouble() } }.takeLast(days))

    /** "7h 20m". */
    fun duration(min: Int) = "${min / 60}h ${"%02d".format(min % 60)}m"
}
