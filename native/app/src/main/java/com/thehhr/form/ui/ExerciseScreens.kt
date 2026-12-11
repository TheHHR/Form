@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.thehhr.form.ui

import androidx.compose.ui.layout.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.thehhr.form.FormStore
import com.thehhr.form.data.Exercise
import com.thehhr.form.data.ProgressLog
import com.thehhr.form.data.WorkoutLogic
import com.thehhr.form.data.jsTitle

/** Lower-cased text an exercise is searched by (name, muscles, equipment, tags). Built once per exercise, not per keystroke. */
fun searchText(e: Exercise, tags: List<String>) =
    (listOf(e.name, e.category, e.target, e.equipment, e.muscleGroup) + e.secondary + tags).joinToString(" ").lowercase()

/** The web app's search: every token must match; "curls" also matches "curl". `#0025` searches ids. Takes [searchText]. */
fun matcher(query: String): (Exercise, String) -> Boolean {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return { _, _ -> true }
    if (q.startsWith("#")) { val id = q.drop(1).trim(); return { e, _ -> e.id.startsWith(id) } }
    val tokens = q.split(Regex("\\s+"))
    return { _, hay -> tokens.all { t -> hay.contains(t) || (t.length >= 3 && t.endsWith("s") && hay.contains(t.dropLast(1))) } }
}

@Composable
fun LikeButton(liked: Boolean, onToggle: () -> Unit) {
    IconToggleButton(shapes = androidx.compose.material3.IconButtonDefaults.toggleableShapes(), checked = liked, onCheckedChange = { onToggle() }) {
        Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (liked) "Unlike" else "Like",
            tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun LibraryScreen(vm: FormStore, nav: Nav, pick: Pick?, f: LibraryFilters) {
    var query by f::query
    var category by f::category
    var likedOnly by f::likedOnly
    var loggedOnly by f::loggedOnly
    var target by f::target
    var equipment by f::equipment
    var tag by f::tag
    var creating by remember { mutableStateOf(false) }
    // Adding to a routine: tap to select several, then Save (FAB) adds them in tap order.
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    val d = vm.data
    val logged = remember(d.logs) { d.logs.map { it.exerciseId }.toSet() }
    val tags = vm.allTags
    // Typing updates the field at once; the 1,300-exercise filter runs once typing pauses.
    var searched by remember { mutableStateOf(query) }
    LaunchedEffect(query) { if (query.isNotBlank()) kotlinx.coroutines.delay(250); searched = query }
    val hay = remember(d.customExercises, d.exerciseTags) { vm.catalog.all.associate { it.id to searchText(it, d.exerciseTags[it.id].orEmpty()) } }
    val match = remember(searched) { matcher(searched) }
    val hidden = d.prefs.hiddenEquipment
    // Each filter row is checked against all the *other* filters, so a pill that would empty the list can be dimmed.
    fun passes(e: com.thehhr.form.data.Exercise, skip: String = "") = e.equipment !in hidden &&
        (skip == "category" || category.isEmpty() || e.category == category) && (skip == "target" || target.isEmpty() || e.target == target) &&
            (skip == "equipment" || equipment.isEmpty() || e.equipment == equipment) &&
            (skip == "liked" || !likedOnly || e.id in d.liked) && (skip == "logged" || !loggedOnly || e.id in logged) &&
            (skip == "tag" || tag.isEmpty() || d.exerciseTags[e.id].orEmpty().any { it.equals(tag, true) }) &&
            match(e, hay[e.id].orEmpty())
    val filterKeys = arrayOf<Any>(searched, hidden, hay, category, target, equipment, likedOnly, loggedOnly, tag, d.liked, logged, d.customExercises, d.exerciseTags)
    val list = remember(*filterKeys) { vm.catalog.all.filter { passes(it) }.sortedBy { it.name.lowercase() } }
    val open = remember(*filterKeys) {
        fun values(skip: String, f: (com.thehhr.form.data.Exercise) -> Iterable<String>) = vm.catalog.all.filter { passes(it, skip) }.flatMap(f).toSet()
        mapOf(
            "category" to values("category") { listOf(it.category) }, "target" to values("target") { listOf(it.target) },
            "equipment" to values("equipment") { listOf(it.equipment) },
            "tag" to values("tag") { d.exerciseTags[it.id].orEmpty().map(String::lowercase) },
            "liked" to values("liked") { e -> listOfNotNull("y".takeIf { e.id in d.liked }) },
            "logged" to values("logged") { e -> listOfNotNull("y".takeIf { e.id in logged }) },
        )
    }
    fun has(row: String, v: String) = v.lowercase() in open.getValue(row) || v in open.getValue(row)
    // Exercises already in the routine / session: shown greyed with a check, not added twice.
    val already: Set<String> = when (pick) {
        is Pick.ToRoutine -> d.routines.firstOrNull { it.id == pick.routineId }?.items?.map { it.exerciseId }?.toSet().orEmpty()
        Pick.Extra, is Pick.Replace -> vm.workout?.let { w -> d.routines.firstOrNull { it.id == w.routineId }?.let { r ->
            com.thehhr.form.data.WorkoutLogic.entries(w, r).map { it.item.exerciseId }.toSet() } }.orEmpty()
        null -> emptySet()
    }
    val title = when (pick) {
        is Pick.ToRoutine -> "Add to ${d.routines.firstOrNull { it.id == pick.routineId }?.name ?: "routine"}"
        Pick.Extra -> "Add to workout"
        is Pick.Replace -> "Replace exercise"
        null -> "Exercises"
    }
    fun choose(e: com.thehhr.form.data.Exercise) {
        when (pick) {
            is Pick.ToRoutine -> picked = if (e.id in picked) picked - e.id else picked + e.id
            Pick.Extra -> { vm.addExtra(e.id); nav.pop() }
            is Pick.Replace -> { vm.replaceExercise(pick.fromId, e.id); nav.pop() }
            null -> nav.push(Route.Detail(e.id))
        }
    }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            FormTopBar(title, scroll, subtitle = (pick as? Pick.Replace)?.let { exTitle(vm.exercise(it.fromId)) } ?: "${list.size} exercises", onBack = nav::pop) {
                IconButton(shapes = androidx.compose.material3.IconButtonDefaults.shapes(), onClick = { creating = true }) { Icon(Icons.Rounded.Add, "Create custom exercise") }
            }
        },
        floatingActionButton = {
            if (pick is Pick.ToRoutine) androidx.compose.material3.ExtendedFloatingActionButton(
                onClick = {
                    picked.forEach { vm.addToRoutine(pick.routineId, it) }
                    if (picked.isNotEmpty()) vm.message = "Added ${picked.size} exercise${if (picked.size == 1) "" else "s"}"
                    nav.pop()
                },
                icon = { Icon(Icons.Rounded.Check, null) },
                text = { Text(if (picked.isEmpty()) "Save" else "Save ${picked.size}") },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, if (pick is Pick.ToRoutine) 96.dp else 24.dp)) {
            item {
                // The M3 search bar (docked: it stays in the list; results are the list below it), with the keyboard's Search key.
                val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                androidx.compose.material3.DockedSearchBar(
                    inputField = {
                        androidx.compose.material3.SearchBarDefaults.InputField(
                            query = query, onQueryChange = { query = it }, onSearch = { keyboard?.hide() },
                            expanded = false, onExpandedChange = {},
                            placeholder = { Text("Search name, muscle or tag", maxLines = 1) },
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            trailingIcon = if (query.isNotEmpty()) ({ IconButton(shapes = androidx.compose.material3.IconButtonDefaults.shapes(), onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear search") } }) else null,
                        )
                    },
                    expanded = false, onExpandedChange = {}, modifier = Modifier.fillMaxWidth(),
                ) {}
            }
            item {
                // Three scrollable rows like the original app: toggles + category, muscle, equipment (+ tags when any exist).
                // The selected pill leads its row so the active filter is always visible.
                val muscles = remember { vm.catalog.builtIn.map { it.target }.distinct().sorted() }
                Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillRow {
                        val likedOk = likedOnly || has("liked", "y")
                        val loggedOk = loggedOnly || has("logged", "y")
                        val liked = @Composable {
                            if (d.liked.isNotEmpty()) Pill(likedOnly, { likedOnly = !likedOnly }, { Text("Liked") },
                                leadingIcon = { Icon(Icons.Rounded.Favorite, null, Modifier.size(18.dp)) }, enabled = likedOk)
                        }
                        val loggedPill = @Composable { if (d.logs.isNotEmpty()) Pill(loggedOnly, { loggedOnly = !loggedOnly }, { Text("Logged") }, enabled = loggedOk) }
                        // Toggles lead the row while they still narrow the list; as dead ends they trail it like the other pills.
                        if (likedOk) key("liked") { liked() }
                        if (loggedOk) key("logged") { loggedPill() }
                        selectedFirst(Exercise.CATEGORIES, category) { has("category", it) }.forEach { c -> key(c) {
                            Pill(category == c, { category = if (category == c) "" else c }, { Text(jsTitle(c)) }, enabled = category == c || has("category", c))
                        } }
                        if (!likedOk) key("liked") { liked() }
                        if (!loggedOk) key("logged") { loggedPill() }
                    }
                    PillRow {
                        selectedFirst(muscles, target) { has("target", it) }.forEach { m -> key(m) {
                            Pill(target == m, { target = if (target == m) "" else m }, { Text(jsTitle(m)) }, enabled = target == m || has("target", m))
                        } }
                    }
                    PillRow {
                        selectedFirst(vm.catalog.equipmentOptions - hidden.toSet(), equipment) { has("equipment", it) }.forEach { q -> key(q) {
                            Pill(equipment == q, { equipment = if (equipment == q) "" else q }, { Text(jsTitle(q)) }, enabled = equipment == q || has("equipment", q))
                        } }
                    }
                    if (tags.isNotEmpty()) PillRow {
                        selectedFirst(tags, tag) { has("tag", it) }.forEach { t -> key(t.lowercase()) {
                            val on = tag.equals(t, true)
                            Pill(on, { tag = if (on) "" else t }, { Text("#$t") }, enabled = on || has("tag", t))
                        } }
                    }
                }
            }
            if (list.isEmpty()) item { EmptyNote("No exercises match") }
            itemsIndexed(list, key = { _, e -> e.id }) { i, e ->
                val added = e.id in already
                GroupedItem(
                    i, list.size, modifier = Modifier.animateItem().alpha(if (added) 0.5f else 1f)
                        .semantics { if (added) stateDescription = if (pick is Pick.ToRoutine) "Already in routine" else "Already in workout" },
                    onClick = { if (added) vm.message = "${exTitle(e)} is already ${if (pick is Pick.ToRoutine) "in this routine" else "in this workout"}" else choose(e) },
                    leading = { ExerciseImage(e, size = 56.dp) },
                    supporting = { Text(if (added) "Added" else jsTitle("${e.target} · ${e.equipment}") + if (e.custom) " · custom" else "") },
                    trailing = {
                        if (added) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                        else if (pick is Pick.ToRoutine) androidx.compose.material3.Checkbox(e.id in picked, null)
                        else LikeButton(e.id in d.liked) { vm.toggleLike(e.id) }
                    },
                ) { Text(exTitle(e), style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
    if (creating) CustomExerciseDialog(vm, null) { created ->
        creating = false
        if (created != null) { if (pick != null) choose(created) else nav.push(Route.Detail(created.id)) }
    }
}

/** Create (existing == null) or edit a custom exercise; the web app's custom-exercise form. */
@Composable
fun CustomExerciseDialog(vm: FormStore, existing: Exercise?, onDone: (Exercise?) -> Unit) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var category by remember { mutableStateOf(existing?.category ?: "chest") }
    var equipment by remember { mutableStateOf(existing?.equipment ?: "body weight") }
    var target by remember { mutableStateOf(existing?.target?.takeIf { it != existing.category }.orEmpty()) }
    var description by remember { mutableStateOf(existing?.description.orEmpty()) }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        icon = { Icon(if (existing == null) Icons.Rounded.Add else Icons.Rounded.Edit, null) },
        title = { Text(if (existing == null) "New exercise" else "Edit exercise") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
                MenuField("Body part", jsTitle(category), Exercise.CATEGORIES.map { it to jsTitle(it) }) { category = it }
                MenuField("Equipment", jsTitle(equipment), vm.catalog.equipmentOptions.map { it to jsTitle(it) }) { equipment = it }
                val muscles = remember { listOf("" to "Same as body part") + vm.catalog.builtIn.map { it.target }.distinct().sorted().map { it to jsTitle(it) } }
                MenuField("Target muscle", if (target.isEmpty()) "Same as body part" else jsTitle(target), muscles) { target = it }
                androidx.compose.material3.OutlinedTextField(description, { description = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("Notes (optional)") }, minLines = 2)
            }
        },
        confirmButton = {
            TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), enabled = name.isNotBlank(), onClick = {
                if (existing == null) vm.addCustomExercise(name, category, equipment, target, description)?.let(onDone)
                else if (vm.updateCustomExercise(existing.id, name, category, equipment, target, description)) onDone(vm.exercise(existing.id))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { onDone(null) }) { Text("Cancel") } },
    )
}

/** Read-only text field that opens a menu of options. */
@Composable
fun MenuField(label: String, value: String, options: List<Pair<String, String>>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    androidx.compose.material3.ExposedDropdownMenuBox(open, { open = it }) {
        androidx.compose.material3.OutlinedTextField(value, {}, Modifier.fillMaxWidth().menuAnchor(androidx.compose.material3.ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            readOnly = true, singleLine = true, label = { Text(label) },
            trailingIcon = { androidx.compose.material3.ExposedDropdownMenuDefaults.TrailingIcon(open) })
        DropdownMenu(open, { open = false }, Modifier.exposedDropdownSize()) {
            options.forEach { (v, l) -> DropdownMenuItem(text = { Text(l) }, onClick = { onPick(v); open = false }) }
        }
    }
}

@Composable
fun LogRow(vm: FormStore, log: ProgressLog, index: Int, count: Int, showName: Boolean = true, onClick: (() -> Unit)? = null) {
    var confirm by remember { mutableStateOf(false) }
    GroupedItem(
        index, count, onClick = onClick,
        leading = if (showName) ({ ExerciseImage(vm.exercise(log.exerciseId), size = 56.dp) }) else null,
        supporting = { Text(WorkoutLogic.formatLog(log, vm.data.prefs.units) + if (log.notes.isNotEmpty()) " · ${log.notes}" else "") },
        trailing = { IconButton(shapes = androidx.compose.material3.IconButtonDefaults.shapes(), onClick = { confirm = true }) { Icon(Icons.Rounded.Delete, "Delete log") } },
    ) { Text(if (showName) exTitle(vm.exercise(log.exerciseId)) else displayDate(log.date), style = MaterialTheme.typography.titleMedium) }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        icon = { Icon(Icons.Rounded.Delete, null) },
        title = { Text("Delete this log?") },
        confirmButton = { TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { confirm = false; vm.deleteLog(log.id) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete") } },
        dismissButton = { TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { confirm = false }) { Text("Cancel") } },
    )
}


/** One horizontally scrolling row of pills. */
@Composable
private fun PillRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) = PillLookahead {
    // Bleed past the list's 16 dp side padding so pills scroll in from the screen edge.
    Row(
        Modifier.layout { m, c ->
            val bleed = 16.dp.roundToPx()
            val p = m.measure(c.copy(maxWidth = c.maxWidth + bleed * 2, minWidth = 0))
            layout(c.maxWidth, p.height) { p.place(-bleed, 0) }
        }.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), content = content,
    )
}

/** Selected pill first, then the ones that still have results, then the dead ends (dimmed by the caller). */
private fun selectedFirst(options: List<String>, selected: String, available: (String) -> Boolean): List<String> {
    val rest = options.filterNot { it.equals(selected, true) }.partition(available)
    return (if (selected.isEmpty()) emptyList() else listOf(selected)) + rest.first + rest.second
}
