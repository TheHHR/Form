@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package com.thehhr.form.ui

import androidx.compose.animation.animateBounds
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.graphics.shapes.toPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.thehhr.form.data.Exercise
import com.thehhr.form.data.jsNum
import com.thehhr.form.data.jsNumber
import com.thehhr.form.data.jsTitle

/** Whether the APK bundles exercise videos (prod does, beta doesn't). Set once at start-up. */
object Media { var hasVideos = false }

fun assetUri(path: String) = "file:///android_asset/$path"

@Composable
fun ExerciseImage(exercise: Exercise?, modifier: Modifier = Modifier, animated: Boolean = false, size: Dp? = null) {
    val path = exercise?.image.orEmpty()
    // The catalog names the GIF ("videos/0001-x.gif"); the APK carries the same animation as MP4 ("anim/0001-x.mp4").
    val video = exercise?.gif?.takeIf { animated && Media.hasVideos && it.isNotEmpty() }
        ?.let { "anim/" + it.substringAfterLast('/').substringBeforeLast('.') + ".mp4" }
    val base = (if (size != null) modifier.size(size) else modifier).clip(MaterialTheme.shapes.medium)
    if (path.isEmpty() && video == null) {
        Box(base.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.FitnessCenter, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    // The exercise stills are drawn on white. The video stays invisible until its first frame is drawn, then covers the
    // still in one step (a fade, or dropping the still, flashed the white card between the two).
    Box(base.background(androidx.compose.ui.graphics.Color.White), contentAlignment = Alignment.Center) {
        // AsyncImage, not SubcomposeAsyncImage: a subcomposition per image made scrolling the workout and library lists heavy.
        var failed by remember(path) { mutableStateOf(false) }
        if (path.isNotEmpty()) AsyncImage(
            model = assetUri(path),
            contentDescription = exercise?.let { "Demonstration of ${it.name}" },
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
            onError = { failed = true },
        )
        if (failed) Icon(Icons.Rounded.FitnessCenter, null)
        if (video != null) androidx.compose.runtime.key(video) { LoopingVideo(video, Modifier.matchParentSize()) }
    }
}

/** Muted, looping MP4 from the APK assets on a TextureView (clips to Compose shapes, unlike SurfaceView). Square videos only. */
@Composable
private fun LoopingVideo(assetPath: String, modifier: Modifier) {
    var shown by remember { mutableStateOf(false) }
    androidx.compose.ui.viewinterop.AndroidView(
        modifier = modifier.graphicsLayer { alpha = if (shown) 1f else 0f },
        factory = { ctx ->
            android.view.TextureView(ctx).apply {
                isOpaque = false
                // The H.264 files decode white as #FDFDFD (limited range); scale by 255/253 so they sit on pure white.
                val lift = 255f / 253f
                setLayerPaint(android.graphics.Paint().apply {
                    colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setScale(lift, lift, lift, 1f) })
                })
                surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
                    var player: android.media.MediaPlayer? = null
                    var surface: android.view.Surface? = null
                    override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) {
                        val s = android.view.Surface(st).also { surface = it }
                        // A missing or broken file just leaves the still showing.
                        player = runCatching {
                            android.media.MediaPlayer().apply {
                                ctx.assets.openFd(assetPath).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                                setSurface(s); isLooping = true; setVolume(0f, 0f)
                                setOnInfoListener { _, what, _ -> if (what == android.media.MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) shown = true; false }
                                setOnPreparedListener { it.start() }
                                prepareAsync()
                            }
                        }.getOrNull()
                    }
                    override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture): Boolean {
                        player?.release(); player = null; surface?.release(); surface = null
                        return true
                    }
                    override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) {}
                    override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) {}
                }
            }
        },
    )
}

/**
 * Text that rolls to a new value: the new number slides in from below when [value] grows and from above when it
 * shrinks, clipped to its box like a counter. Same text, no motion.
 */
@Composable
fun RollingText(text: String, value: Double, modifier: Modifier = Modifier, style: TextStyle = androidx.compose.material3.LocalTextStyle.current,
                color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified) {
    val slide = MaterialTheme.motionScheme.fastSpatialSpec<androidx.compose.ui.unit.IntOffset>()
    val fade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    androidx.compose.animation.AnimatedContent(
        text to value, modifier.clipToBounds(), contentKey = { it.first }, label = "rolling",
        transitionSpec = {
            val dir = if (targetState.second >= initialState.second) 1 else -1
            ((androidx.compose.animation.slideInVertically(slide) { it * dir } + androidx.compose.animation.fadeIn(fade)) togetherWith
                (androidx.compose.animation.slideOutVertically(slide) { -it * dir } + androidx.compose.animation.fadeOut(fade)))
                .using(androidx.compose.animation.SizeTransform(clip = false))
        },
    ) { (t, _) -> Text(t, style = style, color = color) }
}

/** Collapsing expressive top app bar. Pair with `Modifier.nestedScroll(scroll.nestedScrollConnection)` on the Scaffold. */
@Composable
fun FormTopBar(
    title: String,
    scroll: TopAppBarScrollBehavior,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    // Single row: the title shares the line with back/actions, no tall empty header.
    val nav: @Composable () -> Unit = { if (onBack != null) IconButton(shapes = androidx.compose.material3.IconButtonDefaults.shapes(), onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }
    val colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer)
    val titleText: @Composable () -> Unit = { Text(title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLargeEmphasized) }
    if (subtitle != null) TopAppBar(title = titleText, subtitle = { Text(subtitle, maxLines = 1) }, navigationIcon = nav, actions = actions, scrollBehavior = scroll, colors = colors)
    else TopAppBar(title = titleText, navigationIcon = nav, actions = actions, scrollBehavior = scroll, colors = colors)
}

/** Single-choice connected button group (replaces segmented buttons in M3 Expressive). */
@Composable
fun <T> ChoiceGroup(
    options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    /** Optional hold action per option (with its accessibility label), e.g. hold a meal slot to skip it. */
    onLongPress: ((T) -> Unit)? = null, longPressLabel: String? = null,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { i, (value, label) ->
            ToggleButton(
                checked = selected == value,
                onCheckedChange = { onSelect(value) },
                enabled = enabled,
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton }
                    .then(if (onLongPress != null) Modifier.onHold(longPressLabel) { onLongPress(value) } else Modifier),
                // Tighter than the default so four options (e.g. meal slots) fit a 360 dp phone without truncating.
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
            ) { Text(label, maxLines = 1, softWrap = false) }
        }
    }
}

/** One row of a grouped (segmented) list: rounded group ends, small gaps between rows. */
@Composable
fun GroupedItem(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    supporting: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    /** Highlight one row (e.g. today) with its own container colour. */
    containerColor: androidx.compose.ui.graphics.Color? = null,
    headline: @Composable () -> Unit,
) {
    val shapes = ListItemDefaults.segmentedShapes(index, count)
    val m = modifier.padding(bottom = if (index < count - 1) ListItemDefaults.SegmentedGap else 0.dp)
    // Rows sit on surfaceContainer so the group reads as one block against the near-black background.
    val colors = when {
        containerColor != null -> ListItemDefaults.segmentedColors(containerColor = containerColor)
        LocalInSheet.current -> ListItemDefaults.segmentedColors()
        else -> ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    }
    if (onClick != null) SegmentedListItem(onClick = onClick, onLongClick = onLongClick, shapes = shapes, modifier = m, leadingContent = leading,
        supportingContent = supporting, trailingContent = trailing, colors = colors, content = headline)
    else SegmentedListItem(shapes = shapes, modifier = m, leadingContent = leading, supportingContent = supporting,
        trailingContent = trailing, colors = colors, content = headline)
}

/** − value + in one pill, label under the number. Tap the number to type in place (like [StepperField]). Buttons keep 48 dp touch targets. */
@Composable
fun Stepper(
    label: String,
    value: Double,
    step: Double,
    range: ClosedFloatingPointRange<Double>,
    onChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by remember { mutableStateOf(num(value)) }
    LaunchedEffect(value) { if (jsNumber(text) != value) text = num(value) }
    val focus = LocalFocusManager.current
    fun commit() {
        val n = jsNumber(text)
        if (n.isFinite() && n in range) { if (n != value) onChange(n) } else text = num(value)
    }
    Row(
        modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(onClick = { onChange((value - step).coerceIn(range)) }, enabled = value > range.start, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Remove, "Decrease $label")
        }
        Column(Modifier.weight(1f, fill = false).widthIn(min = 52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicTextField(
                value = text, onValueChange = { t -> text = t.take(6); jsNumber(text).takeIf { text.isNotBlank() && it.isFinite() && it in range && it != value }?.let(onChange) },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleMediumEmphasized.merge(TextStyle(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { commit(); focus.clearFocus() }),
                modifier = Modifier.widthIn(min = 52.dp, max = 72.dp).onFocusChanged { if (!it.isFocused) commit() }
                    .semantics { contentDescription = "$label ${num(value)}" },
            )
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { onChange((value + step).coerceIn(range)) }, enabled = value < range.endInclusive, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Add, "Increase $label")
        }
    }
}

/**
 * − value + in one pill for set rows and the log form: tap ± to nudge, or tap the number and type.
 * Typed text commits on IME done or focus loss; a ± tap while typing builds on the typed value.
 * The unit is announced to screen readers; callers show it visually in a column header.
 */
@Composable
fun StepperField(
    value: Double,
    unit: String,
    step: Double,
    range: ClosedFloatingPointRange<Double>,
    onCommit: (Double) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var text by remember { mutableStateOf(num(value)) }
    LaunchedEffect(value) { if (jsNumber(text) != value) text = num(value) }
    val focus = LocalFocusManager.current
    fun typedOr(fallback: Double) = jsNumber(text).takeIf { it.isFinite() && it in range } ?: fallback
    fun commit() {
        val n = jsNumber(text)
        if (n.isFinite() && n in range) { if (n != value) onCommit(n) } else text = num(value)
    }
    fun nudge(delta: Double) {
        val next = (typedOr(value) + delta).coerceIn(range)
        text = num(next)
        onCommit(next)
    }
    Row(
        modifier.height(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepButton(Icons.Rounded.Remove, "Decrease $unit", enabled && typedOr(value) > range.start) { nudge(-step) }
        BasicTextField(
            // Valid input saves as it's typed: tapping a button (e.g. "Add") right after typing doesn't take focus,
            // so waiting for Done / focus loss used to save the old number. Blank or out-of-range waits.
            value = text, onValueChange = { t -> text = t.take(6); jsNumber(text).takeIf { text.isNotBlank() && it.isFinite() && it in range && it != value }?.let(onCommit) },
            enabled = enabled, singleLine = true,
            textStyle = MaterialTheme.typography.titleMediumEmphasized.merge(TextStyle(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit(); focus.clearFocus() }),
            modifier = Modifier.weight(1f).onFocusChanged { if (!it.isFocused) commit() }.semantics { contentDescription = "$unit ${num(value)}" },
        )
        StepButton(Icons.Rounded.Add, "Increase $unit", enabled && typedOr(value) < range.endInclusive) { nudge(step) }
    }
}

/**
 * Protein / carbs / fat as three labelled full-width steppers (side by side, three pills left no room for "12.6").
 * [steps] are the ± increments for protein, carbs and fat.
 */
@Composable
fun MacroSteppers(p: Double, c: Double, f: Double, onP: (Double) -> Unit, onC: (Double) -> Unit, onF: (Double) -> Unit,
                  steps: List<Double> = listOf(5.0, 5.0, 1.0), max: Double = 1000.0) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Triple("Protein", p, onP), Triple("Carbs", c, onC), Triple("Fat", f, onF)).forEachIndexed { i, (label, v, on) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$label g", Modifier.width(80.dp).padding(start = 4.dp), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                StepperField(v, "$label grams", steps[i], 0.0..max, on, Modifier.weight(1f))
            }
        }
    }
}

/** Full-height (48 dp) tap target inside the stepper pill; 40 dp wide so two steppers fit a 360 dp phone. */
@Composable
private fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.width(40.dp).fillMaxHeight().clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = 4.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
fun EmptyNote(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.fillMaxWidth().padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

fun exTitle(e: Exercise?) = jsTitle(e?.name ?: "Unknown exercise")
fun num(v: Double) = jsNum(Math.round(v * 10) / 10.0)
fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** App-wide date style: "Tue, Aug 11", with ", 2025" only when it isn't the current year. */
fun displayDate(iso: String): String = runCatching {
    val d = java.time.LocalDate.parse(iso)
    val pattern = if (d.year == java.time.LocalDate.now().year) "EEE, MMM d" else "EEE, MMM d, yyyy"
    d.format(java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.ENGLISH))
}.getOrDefault(iso)

/**
 * Expressive filter pill: filled tonal, fully rounded, no outline; selected = accent fill with a check.
 * Same parameter order as FilterChip so call sites read the same.
 */
/** Set by [PillLookahead]: pills in it glide to their new place and size (rewrap, reorder, ✓ icon) instead of jumping. */
val LocalPillLookahead = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.ui.layout.LookaheadScope?> { null }

/** Wrap a row or flow of [Pill]s whose layout changes (key each pill by its value so it moves rather than relabels). */
@Composable
fun PillLookahead(content: @Composable () -> Unit) = androidx.compose.ui.layout.LookaheadScope {
    androidx.compose.runtime.CompositionLocalProvider(LocalPillLookahead provides this) { content() }
}

@Composable
fun Pill(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    /** Show "+" when off and "✓" when on, so toggling never changes the pill's width (pills around it stay put). */
    addIcon: Boolean = false,
) {
    // Colours fade (fast) instead of switching, for every pill.
    val fx = MaterialTheme.motionScheme.fastEffectsSpec<androidx.compose.ui.graphics.Color>()
    val container by androidx.compose.animation.animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh, fx, label = "pillBg")
    val ink by androidx.compose.animation.animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, fx, label = "pillInk")
    val iconInk by androidx.compose.animation.animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, fx, label = "pillIcon")
    androidx.compose.material3.FilterChip(
        selected = selected, onClick = onClick, label = label, enabled = enabled,
        modifier = LocalPillLookahead.current.let { scope -> if (scope != null) modifier.animateBounds(scope) else modifier }.height(32.dp),
        shape = CircleShape, border = null,
        leadingIcon = leadingIcon ?: when {
            addIcon -> ({ androidx.compose.animation.Crossfade(selected, animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(), label = "pillMark") { on ->
                Icon(if (on) Icons.Rounded.Check else Icons.Rounded.Add, null, Modifier.size(18.dp)) } })
            selected -> ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) })
            else -> null
        },
        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
            containerColor = container,
            labelColor = ink,
            iconColor = iconInk,
            selectedContainerColor = container,
            selectedLabelColor = ink,
            selectedLeadingIconColor = iconInk,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            disabledLabelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            disabledLeadingIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        ),
    )
}

/** Non-interactive tonal badge (exercise muscles, equipment, …). */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier, accent: Boolean = false) {
    androidx.compose.material3.Surface(modifier, shape = CircleShape, color = if (accent) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (accent) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer) {
        Text(text, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
    }
}

/** ‹ label › navigation for days/weeks/months, with Expressive tonal icon buttons. */
@Composable
fun PeriodNav(label: String, what: String, onPrev: () -> Unit, onNext: () -> Unit, nextEnabled: Boolean, onLabel: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.FilledTonalIconButton(onClick = onPrev, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous $what")
        }
        // The label crossfades with the day (it used to snap while everything below it rolled).
        val fade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        androidx.compose.animation.AnimatedContent(label,
            (if (onLabel != null) Modifier.weight(1f).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onLabel) else Modifier.weight(1f)),
            transitionSpec = { androidx.compose.animation.fadeIn(fade) togetherWith androidx.compose.animation.fadeOut(fade) }, label = "periodLabel",
        ) { l -> Text(l, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMediumEmphasized, textAlign = TextAlign.Center) }
        androidx.compose.material3.FilledTonalIconButton(onClick = onNext, enabled = nextEnabled, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next $what")
        }
    }
}

/** M3 date picker dialog limited to today and earlier. */
@Composable
fun PastDateDialog(initial: java.time.LocalDate, onDismiss: () -> Unit, onPick: (java.time.LocalDate) -> Unit) {
    val utc = java.time.ZoneOffset.UTC
    val todayUtc = java.time.LocalDate.now().atStartOfDay(utc).toInstant().toEpochMilli()
    val state = androidx.compose.material3.rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(utc).toInstant().toEpochMilli(),
        selectableDates = object : androidx.compose.material3.SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayUtc
        },
    )
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = {
                // DatePicker speaks UTC midnight; reading it in the local zone would shift west-of-UTC users a day back.
                state.selectedDateMillis?.let { onPick(java.time.Instant.ofEpochMilli(it).atZone(utc).toLocalDate()) } ?: onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") } },
    ) { androidx.compose.material3.DatePicker(state) }
}

/** M3 time picker dialog: clock dial, or type the time (toggle at the bottom left). [onSet] gets minutes after midnight. */
@Composable
fun TimeDialog(initialMinutes: Int, onDismiss: () -> Unit, onSet: (Int) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val state = androidx.compose.material3.rememberTimePickerState(initialMinutes / 60, initialMinutes % 60, android.text.format.DateFormat.is24HourFormat(ctx))
    var mode by remember { mutableStateOf(androidx.compose.material3.TimePickerDisplayMode.Picker) }
    androidx.compose.material3.TimePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { onSet(state.hour * 60 + state.minute) }) { Text("Set") } },
        title = { androidx.compose.material3.TimePickerDialogDefaults.Title(displayMode = mode) },
        dismissButton = { TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") } },
        modeToggleButton = {
            androidx.compose.material3.TimePickerDialogDefaults.DisplayModeToggle(onDisplayModeChange = {
                mode = if (mode == androidx.compose.material3.TimePickerDisplayMode.Picker) androidx.compose.material3.TimePickerDisplayMode.Input
                else androidx.compose.material3.TimePickerDisplayMode.Picker
            }, displayMode = mode)
        },
    ) {
        if (mode == androidx.compose.material3.TimePickerDisplayMode.Picker) androidx.compose.material3.TimePicker(state)
        else androidx.compose.material3.TimeInput(state)
    }
}

/** True inside a [FormSheet]: grouped rows switch to the sheet-friendly default colours (as the Activity level sheet). */
val LocalInSheet = androidx.compose.runtime.staticCompositionLocalOf { false }

/** The app's one bottom sheet: always fully expanded, same colours, motion and drag handle everywhere. */
@Composable
fun FormSheet(
    onDismissRequest: () -> Unit,
    /** Pass one to slide the sheet away from a button (hide(), then dismiss). */
    sheetState: androidx.compose.material3.SheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val dismiss by androidx.compose.runtime.rememberUpdatedState(onDismissRequest)
    val close = remember(sheetState) {
        var closing = false // the button stays live while the sheet slides away: a second tap must not log twice
        val run: (() -> Unit) -> Unit = { action ->
            if (!closing) { closing = true; action(); scope.launch { sheetState.hide() }.invokeOnCompletion { dismiss() } }
        }
        run
    }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) { androidx.compose.runtime.CompositionLocalProvider(LocalInSheet provides true, LocalSheetClose provides close) { content() } }
}

/**
 * Inside a [FormSheet]: runs the action once, slides the sheet down, then dismisses it. Buttons use this, since dropping
 * the sheet from composition cuts it off mid-screen.
 */
val LocalSheetClose = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit) -> Unit> { { it() } }

/**
 * Long-press that coexists with the element's own click: watches on the Initial pass without consuming, so the
 * button still presses normally. Adds an accessibility long-click action too.
 */
fun Modifier.onHold(label: String?, action: () -> Unit): Modifier = this
    .semantics { onLongClick(label) { action(); true } }
    .pointerInput(action) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                waitForUpOrCancellation(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            }
            if (up == null) action()
        }
    }

/**
 * A shape partway between two Material shapes ([progress] 0 = the first, 1 = the second): the M3 Expressive shape morph.
 * Clip with it while [progress] animates and the outline flows from one shape into the other.
 */
class MorphShape(private val morph: androidx.graphics.shapes.Morph, private val progress: Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                               density: androidx.compose.ui.unit.Density): androidx.compose.ui.graphics.Outline {
        val path = morph.toPath(progress.coerceIn(0f, 1f)).asComposePath()
        path.transform(androidx.compose.ui.graphics.Matrix().apply { scale(size.width, size.height) })
        return androidx.compose.ui.graphics.Outline.Generic(path)
    }
}

/** Circle to 9-sided cookie: what a picked swatch or day turns into. */
val CircleToCookie by lazy {
    androidx.graphics.shapes.Morph(androidx.compose.material3.MaterialShapes.Circle.normalized(), androidx.compose.material3.MaterialShapes.Cookie9Sided.normalized())
}

/** Badges, checks and FABs pop in and out with the theme's fast springs (scale and fade), never the generic defaults. */
@Composable
fun popIn() = androidx.compose.animation.scaleIn(MaterialTheme.motionScheme.fastSpatialSpec()) +
    androidx.compose.animation.fadeIn(MaterialTheme.motionScheme.fastEffectsSpec())

@Composable
fun popOut() = androidx.compose.animation.scaleOut(MaterialTheme.motionScheme.fastSpatialSpec()) +
    androidx.compose.animation.fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())

/** A progress value that glides to its new target with the theme's spatial spring (bars and rings fill, not jump). */
@Composable
fun eased(target: Float): Float =
    androidx.compose.animation.core.animateFloatAsState(target.coerceIn(0f, 1f), MaterialTheme.motionScheme.defaultSpatialSpec(), label = "progress").value
