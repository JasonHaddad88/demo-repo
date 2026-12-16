package com.vortex.view

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.vortex.view.core.Folder
import com.vortex.view.core.Formats
import com.vortex.view.core.Names
import com.vortex.view.core.parseNumber
import com.vortex.view.media.Decoded
import com.vortex.view.media.VideoPlayback
import com.vortex.view.ui.ButtonKind
import com.vortex.view.ui.Icons
import com.vortex.view.ui.LocalVortex
import com.vortex.view.ui.MonoFont
import com.vortex.view.ui.PhotoStage
import com.vortex.view.ui.SectionHead
import com.vortex.view.ui.ThemePicker
import com.vortex.view.ui.VBadge
import com.vortex.view.ui.VLabel
import com.vortex.view.ui.VortexButton
import com.vortex.view.ui.VortexCard
import com.vortex.view.ui.VortexIconButton
import com.vortex.view.ui.VortexLogo
import com.vortex.view.ui.VortexMenu
import com.vortex.view.ui.VortexTheme
import com.vortex.view.ui.Wordmark
import com.vortex.view.ui.glassBar
import com.vortex.view.ui.vortexGround
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { VortexViewRoot(vm) }
    }

    override fun onStop() {
        super.onStop()
        vm.playback.pause() // a video never plays on with the app out of sight
    }
}

/** The app in the theme chosen in its theme picker. */
@Composable
fun VortexViewRoot(vm: MainViewModel) {
    VortexTheme(vm.palette) { VortexViewApp(vm) }
}

@Composable
fun VortexViewApp(vm: MainViewModel) {
    val v = LocalVortex.current
    val state = vm.state
    val snackbar = remember { SnackbarHostState() }
    var last by remember { mutableStateOf<Message?>(null) }
    LaunchedEffect(Unit) {
        // A newer message replaces the one showing, so a run of moves never queues up.
        vm.messages.collectLatest { message ->
            last = message
            val result = snackbar.showSnackbar(
                message.text,
                actionLabel = message.action?.label,
                duration = if (message.error) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                when (message.action) {
                    Action.UNDO -> vm.undo()
                    Action.NAME_ORDER -> vm.sortByName()
                    null -> {}
                }
            }
        }
    }

    val openFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) vm.openFolder(tree)
    }
    var targetSlot by remember { mutableStateOf<Int?>(null) }
    val pickTarget = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val slot = targetSlot
        targetSlot = null
        if (tree != null) vm.setTarget(tree, slot)
    }
    val chooseTarget: (Int?) -> Unit = { slot ->
        targetSlot = slot
        pickTarget.launch(vm.pickerStart())
    }
    var picking by remember { mutableStateOf(false) }
    if (picking) ThemePicker(vm.palette, onPick = vm::setTheme, onDismiss = { picking = false })
    var converting by remember { mutableStateOf(false) }
    val converted = state.current
    if (converting && converted != null) {
        ConvertPicker(
            name = converted.name,
            onPick = { extension ->
                converting = false
                vm.convert(extension)
            },
            onDismiss = { converting = false },
        )
    }
    var goingTo by remember { mutableStateOf(false) }
    if (goingTo && state.current != null) {
        GoToNumber(
            current = state.index + 1,
            total = state.photos.size,
            onGo = { position ->
                goingTo = false
                vm.goTo(position)
            },
            onDismiss = { goingTo = false },
        )
    }

    var chrome by remember { mutableStateOf(true) }
    var shown by remember { mutableStateOf<Decoded?>(null) }
    val current = state.current
    LaunchedEffect(current?.id) { shown = current?.let { vm.loader.cached(it) } }
    // The video you're on plays, from the start; anything else stops it.
    LaunchedEffect(current?.id) {
        if (current != null && current.isVideo) vm.playback.show(current, vm.muted) else vm.playback.stop()
    }

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val maxSide = with(density) {
        maxOf(configuration.screenWidthDp, configuration.screenHeightDp).dp.roundToPx()
    }.coerceIn(1024, 4096)

    // Warm up the photos either side, so the next swipe is instant.
    LaunchedEffect(current?.id, state.photos.size) {
        val around = listOfNotNull(
            state.photos.getOrNull(state.index + 1),
            state.photos.getOrNull(state.index - 1),
            state.photos.getOrNull(state.index + 2),
        )
        vm.loader.prefetch(around, maxSide)
    }

    SystemBars(light = v.light, hidden = !chrome && current != null)

    Box(Modifier.fillMaxSize().vortexGround(v).testTag("vortexview")) {
        when {
            state.folder == null -> Welcome(onOpen = { openFolder.launch(null) }, onTheme = { picking = true })
            current == null -> Finished(
                folder = state.folder,
                canUndo = state.canUndo,
                onUndo = vm::undo,
                onOpen = { openFolder.launch(vm.pickerStart()) },
            )
            else -> PhotoStage(
                photos = state.photos,
                index = state.index,
                loader = vm.loader,
                maxSide = maxSide,
                playback = vm.playback,
                onStep = vm::step,
                onTap = { chrome = !chrome },
                onLoaded = { shown = it },
            )
        }

        if (state.folder != null) {
            AnimatedVisibility(
                visible = chrome || current == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                TopBar(
                    state = state,
                    shown = shown,
                    onUndo = vm::undo,
                    onShuffle = vm::shuffle,
                    onNameOrder = vm::sortByName,
                    onNewest = vm::sortByNewest,
                    onOldest = vm::sortByOldest,
                    onOpen = { openFolder.launch(vm.pickerStart()) },
                    onReload = vm::reload,
                    onTheme = { picking = true },
                    onConvert = { converting = true },
                    onGoTo = { goingTo = true },
                )
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            SnackbarHost(snackbar) { data -> MessageCard(data, error = last?.error == true) }
            if (state.folder != null && current != null) {
                AnimatedVisibility(visible = chrome, enter = fadeIn(), exit = fadeOut()) {
                    Column {
                        if (current.isVideo) {
                            VideoBar(
                                playback = vm.playback,
                                knownLength = shown?.takeIf { it.isVideo }?.durationMs ?: -1L,
                                muted = vm.muted,
                                onMute = vm::toggleMute,
                            )
                        }
                        TargetPanel(
                            video = current.isVideo,
                            targets = state.targets,
                            sent = state.sent,
                            busy = state.busy,
                            onMove = vm::moveTo,
                            onChoose = chooseTarget,
                            onRemove = vm::removeTarget,
                        )
                    }
                }
            }
        }
    }
}

// -- screens ----------------------------------------------------------------

/** The first screen: the brand, what it does in four numbered steps, and the way in. */
@Composable
private fun Welcome(onOpen: () -> Unit, onTheme: () -> Unit) {
    val v = LocalVortex.current
    Column(Modifier.fillMaxSize()) {
        BrandBar(onTheme)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(16.dp),
        ) {
            SectionHead("Sort your photos and videos", Modifier.padding(start = 4.dp, top = 8.dp, bottom = 14.dp))
            VortexCard(Modifier.fillMaxWidth()) {
                Text(
                    "Go through a folder of photos and videos and move each one where it belongs, with one tap.",
                    color = v.text,
                    fontSize = 18.sp,
                    lineHeight = 26.sp,
                )
                Spacer(Modifier.height(18.dp))
                val steps = listOf(
                    "Open a folder",
                    "Choose the folders they go into",
                    "Tap a folder to move the photo or video there",
                    "Swipe to skip; see the newest or oldest first, or shuffle",
                )
                steps.forEachIndexed { i, step -> StepRow(i + 1, step, first = i == 0) }
                Spacer(Modifier.height(22.dp))
                VortexButton(
                    "Open a folder of photos",
                    onClick = onOpen,
                    kind = ButtonKind.PRIMARY,
                    icon = Icons.Folder,
                    lit = true,
                    big = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Camera photos are usually in DCIM › Camera.",
                    color = v.muted,
                    fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                VLabel("Theme", colour = v.muted)
                Spacer(Modifier.width(10.dp))
                VortexButton(v.name, onClick = onTheme, icon = Icons.Palette)
            }
        }
    }
}

/** One line of Tawla's lesson list: a mono number and a title; the first one lit. */
@Composable
private fun StepRow(number: Int, text: String, first: Boolean) {
    val v = LocalVortex.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .background(if (first) v.accentWash else Color.Transparent, shape)
            .border(1.dp, if (first) v.borderStrong else Color.Transparent, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("%02d".format(number), color = v.muted, fontFamily = MonoFont, fontSize = 12.sp)
        Spacer(Modifier.width(12.dp))
        Text(text, color = if (first) v.accent2 else v.subtle, fontSize = 15.sp)
    }
}

/** The glass bar with the logo and wordmark, as across the top of Tawla. */
@Composable
private fun BrandBar(onTheme: () -> Unit) {
    val v = LocalVortex.current
    Row(
        Modifier
            .fillMaxWidth()
            .glassBar(v)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VortexLogo(30.dp)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) { Wordmark() }
        VortexIconButton(Icons.Palette, "Theme: ${v.name}", onClick = onTheme)
    }
}

@Composable
private fun Finished(folder: Folder?, canUndo: Boolean, onUndo: () -> Unit, onOpen: () -> Unit) {
    val v = LocalVortex.current
    Box(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        VortexCard(Modifier.fillMaxWidth().widthIn(max = 480.dp)) {
            SectionHead(if (canUndo) "All done" else "No photos here")
            Spacer(Modifier.height(10.dp))
            Text(
                if (canUndo) "Nothing left in ${folder?.name.orEmpty()}." else "${folder?.name.orEmpty()} has no photos or videos in it.",
                color = v.text,
                fontSize = 17.sp,
            )
            Spacer(Modifier.height(20.dp))
            if (canUndo) {
                VortexButton("Put the last one back", onClick = onUndo, icon = Icons.Undo, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
            }
            VortexButton(
                "Open another folder",
                onClick = onOpen,
                kind = ButtonKind.PRIMARY,
                icon = Icons.Folder,
                lit = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// -- bars -------------------------------------------------------------------

@Composable
private fun TopBar(
    state: UiState,
    shown: Decoded?,
    onUndo: () -> Unit,
    onShuffle: () -> Unit,
    onNameOrder: () -> Unit,
    onNewest: () -> Unit,
    onOldest: () -> Unit,
    onOpen: () -> Unit,
    onReload: () -> Unit,
    onTheme: () -> Unit,
    onConvert: () -> Unit,
    onGoTo: () -> Unit,
) {
    val v = LocalVortex.current
    val current = state.current
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().glassBar(v)) {
        Row(
            Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VortexLogo(22.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    current?.name ?: state.folder?.name.orEmpty(),
                    color = v.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (current != null) {
                        // Mono, zero-padded, as Tawla prints its numbers.
                        val width = state.photos.size.toString().length
                        // Tap the number to go to another.
                        Text(
                            "%0${width}d / %d".format(state.index + 1, state.photos.size),
                            color = v.accent2,
                            fontFamily = MonoFont,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .testTag("position")
                                .clickable(role = Role.Button, onClickLabel = "Go to a number", onClick = onGoTo),
                        )
                        if (state.shuffled) {
                            Spacer(Modifier.width(6.dp))
                            VBadge("shuffled", v.accent)
                        }
                        if (state.newest || state.oldest) {
                            Spacer(Modifier.width(6.dp))
                            VBadge(if (state.newest) "newest" else "oldest", v.accent)
                        }
                    }
                    val details = buildList {
                        if (current != null && current.isVideo) add("video")
                        if (shown != null) add("${shown.width} × ${shown.height}")
                        if (shown != null && shown.isVideo && shown.durationMs >= 0) add(clock(shown.durationMs))
                        if (current != null && current.size >= 0) add(humanSize(current.size))
                    }
                    if (details.isNotEmpty()) {
                        Text(
                            "  " + details.joinToString(" · "),
                            color = v.muted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            // Lit up while the photos are shuffled; each tap deals a new order.
            VortexIconButton(
                Icons.Shuffle,
                if (state.shuffled) "Shuffle again" else "Shuffle the order",
                onClick = onShuffle,
                enabled = state.photos.size > 1,
                lit = state.shuffled,
            )
            VortexIconButton(
                Icons.Convert,
                "Convert to another format",
                onClick = onConvert,
                enabled = current != null && !current.isVideo,
            )
            VortexIconButton(Icons.Undo, "Undo the last move", onClick = onUndo, enabled = state.canUndo)
            Box {
                VortexIconButton(Icons.More, "More", onClick = { menu = true })
                VortexMenu(expanded = menu, onDismiss = { menu = false }) {
                    MenuItem("Open another folder…") { menu = false; onOpen() }
                    MenuItem("Read the folder again") { menu = false; onReload() }
                    if (current != null && state.photos.size > 1) {
                        MenuItem("Go to number…") { menu = false; onGoTo() }
                    }
                    if (!state.newest) {
                        MenuItem("Newest first (date added)") { menu = false; onNewest() }
                    }
                    if (!state.oldest) {
                        MenuItem("Oldest first (date added)") { menu = false; onOldest() }
                    }
                    if (state.shuffled || state.newest || state.oldest) {
                        MenuItem("Back to name order") { menu = false; onNameOrder() }
                    }
                    if (!state.shuffled) {
                        MenuItem("Shuffle the order") { menu = false; onShuffle() }
                    }
                    if (current != null && !current.isVideo) MenuItem("Convert to another format…") { menu = false; onConvert() }
                    MenuItem("Theme: ${v.name}…") { menu = false; onTheme() }
                }
            }
        }
        Progress(state)
    }
}

/**
 * How far through the folder you are, as a hairline in the brand gradient
 * under the bar; while slow work runs (a copy onto an SD card), it pulses.
 */
@Composable
private fun Progress(state: UiState) {
    val v = LocalVortex.current
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(state.busy) {
        slow = false
        if (state.busy) {
            delay(400)
            slow = true
        }
    }
    val total = state.photos.size
    val target = if (total == 0) 0f else (state.index + 1f) / total
    val fraction by animateFloatAsState(target, label = "progress")
    if (slow) {
        LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = v.accent, trackColor = v.border)
    } else {
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .drawBehind {
                    drawRect(v.border)
                    drawRect(
                        Brush.horizontalGradient(listOf(v.brand1, v.brand2)),
                        size = size.copy(width = size.width * fraction),
                    )
                },
        )
    }
}

@Composable
private fun MenuItem(text: String, onClick: () -> Unit) {
    val v = LocalVortex.current
    DropdownMenuItem(text = { Text(text, color = v.text, fontSize = 15.sp) }, onClick = onClick)
}

/**
 * The panel at the bottom: a big button for each folder photos go into. Tap
 * one and the photo on screen moves there.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TargetPanel(
    video: Boolean,
    targets: List<Folder>,
    sent: Map<String, Int>,
    busy: Boolean,
    onMove: (Int) -> Unit,
    onChoose: (Int?) -> Unit,
    onRemove: (Int) -> Unit,
) {
    val v = LocalVortex.current
    // Solid, not glass: the buttons must read clearly over any photo.
    Column(
        Modifier
            .fillMaxWidth()
            .background(v.bg)
            .background(v.surface2)
            .glassBar(v, lineAtBottom = false)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
    ) {
        if (targets.isEmpty()) {
            SectionHead("Where should photos go?", Modifier.padding(bottom = 12.dp))
            VortexButton(
                "Choose a folder to move photos into",
                onClick = { onChoose(null) },
                kind = ButtonKind.PRIMARY,
                icon = Icons.Folder,
                lit = true,
                big = true,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
                SectionHead(if (video) "Move video to" else "Move photo to", Modifier.weight(1f))
                if (targets.size < MAX_TARGETS) {
                    VortexButton("Add folder", onClick = { onChoose(null) }, icon = Icons.Add)
                }
            }
            // Every folder on screen at once: they wrap onto more rows rather than scroll away.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                targets.forEachIndexed { slot, folder ->
                    TargetButton(
                        folder = folder,
                        count = sent[folder.id] ?: 0,
                        first = slot == 0,
                        enabled = !busy,
                        onMove = { onMove(slot) },
                        onChange = { onChoose(slot) },
                        onRemove = { onRemove(slot) },
                    )
                }
            }
        }
    }
}

/** Tap to move the photo here; press and hold to change or remove the folder. */
@Composable
private fun TargetButton(
    folder: Folder,
    count: Int,
    first: Boolean,
    enabled: Boolean,
    onMove: () -> Unit,
    onChange: () -> Unit,
    onRemove: () -> Unit,
) {
    val v = LocalVortex.current
    var menu by remember { mutableStateOf(false) }
    Box {
        VortexButton(
            folder.name,
            onClick = onMove,
            onLongClick = { menu = true },
            kind = if (first) ButtonKind.PRIMARY else ButtonKind.SECONDARY,
            icon = Icons.MoveTo,
            lit = first,
            enabled = enabled,
            big = true,
            trailing = if (count > 0) ({ VBadge("$count", if (first) v.accent else v.accent2) }) else null,
        )
        VortexMenu(expanded = menu, onDismiss = { menu = false }) {
            MenuItem("Move it here") { menu = false; onMove() }
            MenuItem("Change folder…") { menu = false; onChange() }
            MenuItem("Remove from the list") { menu = false; onRemove() }
        }
    }
}

/**
 * Under a video: play and pause, where you are in it, a bar to drag to any
 * moment, and the sound on or off (remembered).
 */
@Composable
private fun VideoBar(playback: VideoPlayback, knownLength: Long, muted: Boolean, onMute: () -> Unit) {
    val v = LocalVortex.current
    LaunchedEffect(playback.playing) {
        while (playback.playing) {
            playback.refresh()
            delay(200)
        }
        playback.refresh()
    }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val length = if (playback.durationMs > 0) playback.durationMs else knownLength.coerceAtLeast(0)
    val at = dragging?.let { (it * length).toLong() } ?: playback.positionMs
    Column(
        Modifier
            .fillMaxWidth()
            .background(v.bg)
            .background(v.surface2)
            .padding(start = 8.dp, end = 8.dp, top = 4.dp)
            .testTag("video-bar"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VortexIconButton(
                if (playback.playing) Icons.Pause else Icons.Play,
                if (playback.playing) "Pause" else "Play",
                onClick = playback::toggle,
                lit = playback.playing,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "${clock(at)} / ${if (length > 0) clock(length) else "–:––"}",
                color = v.text,
                fontFamily = MonoFont,
                fontSize = 12.sp,
            )
            Slider(
                value = if (length > 0) (at.toFloat() / length).coerceIn(0f, 1f) else 0f,
                onValueChange = { dragging = it },
                onValueChangeFinished = {
                    dragging?.let { playback.seekTo((it * length).toLong()) }
                    dragging = null
                },
                enabled = length > 0,
                colors = SliderDefaults.colors(
                    thumbColor = v.accent2,
                    activeTrackColor = v.accent,
                    inactiveTrackColor = v.borderStrong,
                ),
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp).testTag("video-seek"),
            )
            VortexIconButton(
                if (muted) Icons.Muted else Icons.Sound,
                if (muted) "Sound off: tap for sound" else "Sound on: tap to mute",
                onClick = onMute,
            )
        }
        playback.error?.let { reason ->
            Text(
                "Can't play this video ($reason). You can still move it.",
                color = v.danger,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
            )
        }
    }
}

/** 1:05, or 1:02:05 for an hour or more. */
private fun clock(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    val hours = seconds / 3600
    val minutes = seconds % 3600 / 60
    val secs = seconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, secs) else "%d:%02d".format(minutes, secs)
}

/**
 * The formats the photo on screen can become, in the style of the theme
 * picker. The photo is replaced, not copied; Undo brings the original back.
 */
@Composable
private fun ConvertPicker(name: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val v = LocalVortex.current
    val own = Names.extension(name)
    Dialog(onDismissRequest = onDismiss) {
        VortexCard(
            Modifier.fillMaxWidth().background(v.bg.copy(alpha = 0.92f), RoundedCornerShape(12.dp)),
            padding = PaddingValues(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 12.dp),
        ) {
            SectionHead("Convert", Modifier.padding(start = 8.dp, bottom = 8.dp))
            Text(
                "Replaces $name with the same photo in another format. Undo puts the original back.",
                color = v.subtle,
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 10.dp),
            )
            Formats.targets.forEachIndexed { number, format ->
                val already = own == format.extension
                val renameOnly = !already && Formats.sameFormat(own, format.extension)
                val shape = RoundedCornerShape(8.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .alpha(if (already) 0.4f else 1f)
                        .clickable(enabled = !already, role = Role.Button) { onPick(format.extension) }
                        .border(1.dp, if (already) Color.Transparent else v.border, shape)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("%02d".format(number + 1), color = v.muted, fontFamily = MonoFont, fontSize = 12.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(format.label, color = v.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                already -> "It already is"
                                renameOnly -> "Only a rename: the same pixels, nothing lost"
                                format.extension == "png" -> "Lossless; keeps transparency"
                                format.extension == "jpg" -> "Smaller; opens anywhere"
                                else -> "Smaller still; keeps transparency"
                            },
                            color = v.muted,
                            fontSize = 12.sp,
                        )
                    }
                    VBadge(".${format.extension}", v.accent2)
                }
            }
            Spacer(Modifier.height(10.dp))
            VortexButton("Cancel", onClick = onDismiss, modifier = Modifier.align(Alignment.End))
        }
    }
}

/**
 * Asks for the number to go to, as on screen, from 1 to [total]: the number
 * keyboard comes up with the current one selected, so typing replaces it.
 * [onGo] gets the place, counted from 0.
 */
@Composable
private fun GoToNumber(current: Int, total: Int, onGo: (Int) -> Unit, onDismiss: () -> Unit) {
    val v = LocalVortex.current
    val start = current.toString()
    var field by remember { mutableStateOf(TextFieldValue(start, TextRange(0, start.length))) }
    val position = parseNumber(field.text, total)
    val wrong = position == null && field.text.isNotEmpty()
    val focus = remember { FocusRequester() }
    val go = { if (position != null) onGo(position) }
    Dialog(onDismissRequest = onDismiss) {
        // Here, inside the dialog: its window composes after the screen behind it, so only now is the field there to focus.
        LaunchedEffect(Unit) { focus.requestFocus() }
        VortexCard(
            Modifier.fillMaxWidth().background(v.bg.copy(alpha = 0.92f), RoundedCornerShape(12.dp)),
            padding = PaddingValues(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 12.dp),
        ) {
            SectionHead("Go to", Modifier.padding(bottom = 8.dp))
            Text(
                if (wrong) "That one isn't there: pick from 1 to $total" else "A number from 1 to $total",
                color = if (wrong) v.danger else v.subtle,
                fontSize = 13.sp,
                modifier = Modifier.padding(end = 8.dp, bottom = 12.dp),
            )
            BasicTextField(
                value = field,
                onValueChange = { typed ->
                    val digits = typed.text.filter { it in '0'..'9' }.take(9)
                    field = if (digits == typed.text) typed else TextFieldValue(digits, TextRange(digits.length))
                },
                singleLine = true,
                textStyle = TextStyle(color = v.text, fontFamily = MonoFont, fontSize = 22.sp),
                cursorBrush = SolidColor(v.accent2),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { go() }),
                modifier = Modifier
                    .padding(end = 8.dp)
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .testTag("go-to-number")
                    .border(1.dp, if (wrong) v.danger else v.accent2, RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.align(Alignment.End)) {
                VortexButton("Cancel", onClick = onDismiss)
                Spacer(Modifier.width(8.dp))
                VortexButton("Go", onClick = go, kind = ButtonKind.PRIMARY, enabled = position != null)
            }
        }
    }
}

/** The message after a move, as a Tawla card, its button an outlined Vortex one. */
@Composable
private fun MessageCard(data: SnackbarData, error: Boolean) {
    val v = LocalVortex.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .fillMaxWidth()
            .background(v.bg, shape)
            .background(v.surface2, shape)
            .border(1.dp, if (error) v.danger.copy(alpha = 0.6f) else v.borderStrong, shape)
            .padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            data.visuals.message,
            color = if (error) v.danger else v.text,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f).padding(vertical = 4.dp),
        )
        val action = data.visuals.actionLabel
        if (action != null) {
            Spacer(Modifier.width(10.dp))
            VortexButton(action, onClick = { data.performAction() }, kind = ButtonKind.PRIMARY)
        }
    }
}

// -- odds and ends ----------------------------------------------------------

/**
 * Status-bar icons dark on Nova (the one light theme) and light on the rest;
 * both bars hidden while the controls are.
 */
@Composable
private fun SystemBars(light: Boolean, hidden: Boolean) {
    val view = LocalView.current
    val activity = LocalContext.current.findActivity() ?: return
    SideEffect {
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.isAppearanceLightStatusBars = light
        controller.isAppearanceLightNavigationBars = light
    }
    DisposableEffect(hidden) {
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hidden) controller.hide(WindowInsetsCompat.Type.systemBars()) else controller.show(WindowInsetsCompat.Type.systemBars())
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

private fun Context.findActivity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

private fun humanSize(bytes: Long): String {
    var value = bytes.toDouble()
    for (unit in listOf("B", "KB", "MB", "GB")) {
        if (value < 1024 || unit == "GB") return if (unit == "B") "${value.toLong()} B" else "%.1f %s".format(value, unit)
        value /= 1024
    }
    return ""
}
