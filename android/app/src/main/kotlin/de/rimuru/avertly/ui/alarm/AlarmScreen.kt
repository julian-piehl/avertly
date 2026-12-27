package de.rimuru.avertly.ui.alarm

import android.content.res.Configuration
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.rimuru.avertly.R
import de.rimuru.avertly.alarm.acknowledgedLine
import de.rimuru.avertly.alarm.delayHint
import de.rimuru.avertly.data.protocol.Alarm
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.ui.alarms.runningFor
import de.rimuru.avertly.ui.common.AlarmScreenColors
import de.rimuru.avertly.ui.common.ConfirmSheet
import de.rimuru.avertly.ui.common.alarmIcon
import de.rimuru.avertly.ui.common.alarmPalette
import de.rimuru.avertly.ui.common.levelIcon
import de.rimuru.avertly.ui.theme.AvertlyTheme
import io.github.timoptr.mdiicons.rememberImageVector
import java.util.Date
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * How the alarm screen lays out in a window of this size, by Material's window size classes: it
 * follows the window, so it changes when a foldable opens or the app runs in split screen.
 */
enum class AlarmLayout {
    /** A flip phone's outer screen: no icon, the alarm scrolling above the actions. */
    SMALL,
    /** Phones in portrait, open foldables: the alarm above, the actions below. */
    COLUMN,
    /** Tablets in portrait: [COLUMN] with a larger icon and type. */
    LARGE_COLUMN,
    /** Little height, phones in landscape: the alarm left without its icon, the actions right. */
    SIDE,
    /** Tablets in landscape: [SIDE] with the icon. */
    LARGE_SIDE,
}

fun alarmLayout(width: Dp, height: Dp): AlarmLayout =
    when {
        height < 480.dp -> if (width < 480.dp) AlarmLayout.SMALL else AlarmLayout.SIDE
        width > height && width >= 840.dp -> AlarmLayout.LARGE_SIDE
        width >= 600.dp && height >= 960.dp -> AlarmLayout.LARGE_COLUMN
        else -> AlarmLayout.COLUMN
    }

/** The actions are never wider: the slider asks the same thumb movement on every screen. */
private val ACTIONS_WIDTH = 360.dp
/** Lines and the slider don't stretch across a tablet. */
private val CONTENT_WIDTH = 560.dp
/** Below this height a phone's icon is small. */
private val LOW = 700.dp
/** Over the background once acknowledged: darker, while text keeps its contrast. */
private const val RING_WHITE = 0.6f

/**
 * Room beside each page for the scrollbar, taken from the page's margin, so the text is as wide as
 * the actions.
 */
private val GUTTER = 12.dp

/** Side by side: at most this wide, centered, and the gap between the alarm and the actions. */
private val SIDE_WIDTH = 1040.dp
private val SIDE_GAP = 48.dp

private val ACKNOWLEDGED_DIM = Color.Black.copy(alpha = 0.28f)

/**
 * All active alarms as pages, the most important first. Acknowledge applies to the shown alarm
 * only, so each is seen before it is acknowledged; with several, a row above leads to the others.
 * Ending for everyone asks first. Its look and layouts:
 * docs/technical/app/alarming.md#alarm-screen.
 */
@Composable
fun AlarmScreen(
    pages: List<AlarmEntry>,
    request: AlarmRequest?,
    onDisplayed: (String) -> Unit,
    onAcknowledge: (String) -> Unit,
    onEnd: (String) -> Unit,
    onClose: () -> Unit,
) {
    if (pages.isEmpty()) return
    val initial = pages.indexOfFirst { it.alarmId == request?.alarmId }.coerceAtLeast(0)
    // The page count and the keys read the same state, so the pager never sees one newer than the
    // other
    val latest by rememberUpdatedState(pages)
    val pager = rememberPagerState(initialPage = initial) { latest.size }
    val snackbar = remember { SnackbarHostState() }
    val newAlarm = stringResource(R.string.alarm_new)
    var confirmEnd by rememberSaveable { mutableStateOf<String?>(null) }

    // A new alarm of the same or a higher level comes to the front; one that was there before
    // and is first again because another ended does not
    val scope = rememberCoroutineScope()
    val ids = pages.map { it.alarmId }
    var known by remember { mutableStateOf(ids.toSet()) }
    LaunchedEffect(ids) {
        val first = pages.first()
        val isNew = first.alarmId !in known
        known = known + ids
        if (isNew && !first.acknowledged) {
            // Not cancelled by the next change of the list
            scope.launch { snackbar.showSnackbar(newAlarm) }
            pager.animateScrollToPage(0)
        }
    }
    // A notification tap while the screen is open: its alarm, and the question to end it
    LaunchedEffect(request) {
        val index = pages.indexOfFirst { it.alarmId == request?.alarmId }
        if (index >= 0) {
            pager.scrollToPage(index)
            if (request?.confirmEnd == true && pages[index].canEnd)
                confirmEnd = pages[index].alarmId
        }
    }
    val current = pages.getOrNull(pager.currentPage) ?: pages.first()
    LaunchedEffect(current.alarmId) { onDisplayed(current.alarmId) }
    val colors = alarmPalette(current.content).screen
    // Where each page's icon is: the glow behind it is drawn under everything, so nothing clips it
    val anchors = remember { mutableStateMapOf<String, Offset>() }
    // One clock for every moving part; read only while drawing, so it never recomposes
    val motion = alarmMotionTime(current.acknowledged)

    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(colors.top, colors.bottom)))
            .drawBehind {
                val center = anchors[current.alarmId] ?: Offset(size.width / 2, size.height / 3)
                // Breathes while the alarm waits: weaker and a little smaller, then full
                val breath = motion?.let { AlarmMotion.breath(it.value) } ?: 1f
                val radius =
                    minOf(size.width, size.height) * 0.6f * (0.96f + (breath - 0.75f) * 0.32f)
                drawCircle(
                    Brush.radialGradient(
                        listOf(
                            colors.glow.copy(alpha = 0.53f * breath),
                            colors.glow.copy(alpha = 0f),
                        ),
                        center,
                        radius,
                    ),
                    radius,
                    center,
                )
            }
    ) {
        if (current.acknowledged) Box(Modifier.fillMaxSize().background(ACKNOWLEDGED_DIM))
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            BoxWithConstraints(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                val layout = alarmLayout(maxWidth, maxHeight)
                val lowIcon = layout == AlarmLayout.COLUMN && maxHeight < LOW
                val page: @Composable (Int) -> Unit = { index ->
                    val entry = latest[index]
                    AlarmPage(entry, layout, lowIcon, motion.takeUnless { entry.acknowledged }) {
                        anchors[entry.alarmId] = it
                    }
                }
                val actions: @Composable (Modifier) -> Unit = { modifier ->
                    Actions(
                        current,
                        colors,
                        { onAcknowledge(current.alarmId) },
                        { confirmEnd = current.alarmId },
                        onClose,
                        if (layout == AlarmLayout.SMALL) 16.dp else 24.dp,
                        motion,
                        modifier,
                    )
                }
                val scope = rememberCoroutineScope()
                val position: @Composable () -> Unit = {
                    if (pages.size > 1)
                        Position(pager.currentPage, pages.size, colors) {
                            scope.launch { pager.animateScrollToPage(it) }
                        }
                }
                when (layout) {
                    AlarmLayout.SIDE,
                    AlarmLayout.LARGE_SIDE -> {
                        val large = layout == AlarmLayout.LARGE_SIDE
                        val margin = if (large) 96.dp else 48.dp
                        // The pages slide in from the screen's edge, beyond the margin
                        val edge = margin + ((maxWidth - SIDE_WIDTH) / 2).coerceAtLeast(0.dp)
                        Row(
                            Modifier.align(Alignment.Center)
                                .widthIn(max = SIDE_WIDTH)
                                .fillMaxSize()
                                .padding(
                                    horizontal = margin,
                                    vertical = if (large) 64.dp else 24.dp,
                                ),
                            horizontalArrangement = Arrangement.spacedBy(SIDE_GAP),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                position()
                                // To the edge on the left, halfway to the actions on the right
                                HorizontalPager(
                                    pager,
                                    Modifier.weight(1f).bleed(start = edge, end = SIDE_GAP / 2),
                                    key = { latest[it].alarmId },
                                ) {
                                    Box(
                                        Modifier.fillMaxSize()
                                            .padding(
                                                start = edge - GUTTER,
                                                end = SIDE_GAP / 2 - GUTTER,
                                            )
                                    ) {
                                        page(it)
                                    }
                                }
                            }
                            actions(Modifier.width(ACTIONS_WIDTH))
                        }
                    }
                    else -> {
                        val small = layout == AlarmLayout.SMALL
                        val margin = if (small) 16.dp else 24.dp
                        val column = Modifier.widthIn(max = CONTENT_WIDTH + margin * 2)
                        Column(
                            Modifier.fillMaxSize()
                                .padding(top = 16.dp, bottom = if (small) 16.dp else 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(column.padding(horizontal = margin)) { position() }
                            // As wide as the screen, so the pages slide in from its edges; each
                            // keeps the margin inside, less the scrollbar's room
                            // Keyed, so the shown alarm stays shown when others end or arrive
                            HorizontalPager(
                                pager,
                                Modifier.weight(1f).fillMaxWidth(),
                                key = { latest[it].alarmId },
                            ) {
                                Box(
                                    Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    Box(
                                        column.fillMaxHeight().padding(horizontal = margin - GUTTER)
                                    ) {
                                        page(it)
                                    }
                                }
                            }
                            Spacer(Modifier.height(if (small) 8.dp else 24.dp))
                            actions(column.padding(horizontal = margin))
                        }
                    }
                }
            }
        }
        SnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing),
        )
    }

    confirmEnd
        ?.let { id -> pages.find { it.alarmId == id } }
        ?.let { entry ->
            ConfirmSheet(
                stringResource(R.string.alarm_end_confirm, entry.content.title),
                stringResource(R.string.alarm_end_confirm_text),
                stringResource(R.string.alarm_end),
                { confirmEnd = null },
                destructive = true,
            ) {
                confirmEnd = null
                onEnd(entry.alarmId)
            }
        }
}

/**
 * With several alarms: which one this is, and buttons to the one before and after, each only where
 * there is one. Moving on acknowledges nothing; swiping works too.
 */
@Composable
private fun Position(index: Int, count: Int, colors: AlarmScreenColors, onGo: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (index > 0)
                TextButton(onClick = { onGo(index - 1) }, colors = navigation) {
                    Icon(painterResource(R.drawable.ic_chevron_left), null)
                    Text(stringResource(R.string.alarm_previous))
                }
        }
        Text(
            stringResource(R.string.alarm_position, index + 1, count),
            style = MaterialTheme.typography.labelLarge,
            color = colors.text,
        )
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            if (index < count - 1)
                TextButton(onClick = { onGo(index + 1) }, colors = navigation) {
                    Text(stringResource(R.string.alarm_next))
                    Icon(painterResource(R.drawable.ic_chevron_right), null)
                }
        }
    }
}

private val navigation
    @Composable get() = ButtonDefaults.textButtonColors(contentColor = Color.White)

/** One alarm: its level line on top, the rest scrolling when it does not fit. */
@Composable
private fun AlarmPage(
    entry: AlarmEntry,
    layout: AlarmLayout,
    lowIcon: Boolean,
    motion: State<Long>?,
    onAnchor: (Offset) -> Unit,
) {
    val colors = alarmPalette(entry.content).screen
    val side = layout == AlarmLayout.SIDE || layout == AlarmLayout.LARGE_SIDE
    val small = layout == AlarmLayout.SMALL
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = if (side) Alignment.Start else Alignment.CenterHorizontally,
    ) {
        Text(
            levelLine(entry),
            style =
                (if (small) MaterialTheme.typography.labelLarge
                    else MaterialTheme.typography.bodyLarge)
                    .copy(fontWeight = FontWeight.Medium),
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = GUTTER),
        )
        Spacer(Modifier.height(if (small) 8.dp else 16.dp))
        Scrolling(Modifier.weight(1f), side) { crowded ->
            val iconSize =
                when (layout) {
                    AlarmLayout.SMALL,
                    AlarmLayout.SIDE -> null
                    AlarmLayout.LARGE_COLUMN -> if (crowded) 64.dp else 160.dp
                    AlarmLayout.LARGE_SIDE -> 128.dp
                    AlarmLayout.COLUMN -> if (crowded || lowIcon) 64.dp else 128.dp
                }
            val anchor = Modifier.onGloballyPositioned { onAnchor(it.boundsInRoot().center) }
            // An emergency sends rings from its icon: it needs you now
            val rings = motion.takeIf { entry.level == Level.EMERGENCY }
            if (iconSize != null) AlarmIcon(entry.content, colors, iconSize, rings, anchor)
            AlarmTexts(entry, colors, layout, if (iconSize == null) anchor else Modifier)
        }
    }
}

/** "Emergency · Fire": the level, and the alarm type once its details are known. */
@Composable
private fun levelLine(entry: AlarmEntry): String {
    val level =
        stringResource(
            if (entry.level == Level.EMERGENCY) R.string.alarm_level_emergency
            else R.string.alarm_level_alert
        )
    return listOfNotNull(level, entry.details?.alarmTypeName).joinToString(" · ")
}

/**
 * The part of an alarm that may not fit: it scrolls, and says so, since nothing may be overlooked.
 * The text fades out at the lower edge, a scrollbar shows how much is left, and a button below
 * scrolls on; [content] learns once it is `crowded`, to shrink the icon first.
 */
@Composable
private fun Scrolling(
    modifier: Modifier,
    side: Boolean,
    content: @Composable (crowded: Boolean) -> Unit,
) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    // Once it overflowed, the icon stays small: growing again would only overflow again. The
    // first value is a placeholder until the content was measured
    var crowded by remember { mutableStateOf(false) }
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.maxValue }.first { it in 1 until Int.MAX_VALUE }
        crowded = true
    }
    val more = scroll.canScrollForward
    val alignment = if (side) Alignment.Start else Alignment.CenterHorizontally
    Column(modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val viewport = maxHeight
            val scrolls = scroll.maxValue in 1 until Int.MAX_VALUE
            Column(
                Modifier.fillMaxSize()
                    .then(if (more) Modifier.fadeOut() else Modifier)
                    .verticalScroll(scroll)
                    // The scrollbar's room, always kept: if it came only with scrolling, the text
                    // would wrap anew and might then fit, and the screen would flip between both
                    .padding(horizontal = GUTTER)
            ) {
                Column(
                    Modifier.fillMaxWidth().heightIn(min = viewport),
                    verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
                    horizontalAlignment = alignment,
                ) {
                    content(crowded)
                }
            }
            if (scrolls) Scrollbar(scroll, Modifier.align(Alignment.TopEnd).fillMaxHeight())
        }
        if (more) {
            val step = with(LocalDensity.current) { 200.dp.toPx() }
            IconButton(
                onClick = { scope.launch { scroll.animateScrollBy(step) } },
                modifier = Modifier.align(Alignment.CenterHorizontally).size(48.dp),
            ) {
                Box(
                    Modifier.size(40.dp).background(Color.White.copy(alpha = 0.16f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_expand_more),
                        stringResource(R.string.alarm_show_more),
                    )
                }
            }
        }
    }
}

/** Wider than its place by [start] and [end], reaching into the margin around it. */
private fun Modifier.bleed(start: Dp, end: Dp) = layout { measurable, constraints ->
    val before = start.roundToPx()
    val extra = before + end.roundToPx()
    val placeable =
        measurable.measure(
            constraints.copy(
                minWidth = constraints.minWidth + extra,
                maxWidth = constraints.maxWidth + extra,
            )
        )
    layout(placeable.width - extra, placeable.height) { placeable.placeRelative(-before, 0) }
}

/** The content fades out towards its lower edge. */
private fun Modifier.fadeOut() = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(
                listOf(Color.Black, Color.Transparent),
                // At most a third, so little height still shows enough to read
                startY = size.height - minOf(64.dp.toPx(), size.height / 3),
                endY = size.height,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

/** How much of [scroll] is left, as a thin bar. */
@Composable
private fun Scrollbar(scroll: ScrollState, modifier: Modifier) {
    Box(
        modifier.width(4.dp).drawBehind {
            val corner = CornerRadius(size.width / 2)
            drawRoundRect(Color.White.copy(alpha = 0.14f), cornerRadius = corner)
            val length = size.height * size.height / (size.height + scroll.maxValue)
            val top = (size.height - length) * scroll.value / scroll.maxValue.coerceAtLeast(1)
            drawRoundRect(
                Color.White.copy(alpha = 0.6f),
                topLeft = Offset(0f, top),
                size = Size(size.width, length),
                cornerRadius = corner,
            )
        }
    )
}

/** The alarm's icon in a circle of its color, with a soft halo and, while [rings] runs, rings. */
@Composable
private fun AlarmIcon(
    content: AlarmContent,
    colors: AlarmScreenColors,
    size: Dp,
    rings: State<Long>?,
    modifier: Modifier = Modifier,
) {
    val halo = if (size > 64.dp) 12.dp else 8.dp
    Box(
        modifier.padding(halo).size(size).drawBehind {
            val edge = this.size.minDimension / 2 + halo.toPx()
            if (rings != null)
                for (index in 0..1) {
                    val (scale, alpha) = AlarmMotion.ring(rings.value, index) ?: continue
                    drawCircle(
                        Color.White.copy(alpha = RING_WHITE * alpha),
                        radius = edge * scale,
                        style = Stroke(2.dp.toPx()),
                    )
                }
            drawCircle(
                Color.White.copy(alpha = 0.14f),
                radius = this.size.minDimension / 2 + halo.toPx(),
            )
            drawCircle(colors.circle)
        },
        contentAlignment = Alignment.Center,
    ) {
        val icon = alarmIcon(content.icon)
        val iconModifier = Modifier.size(size / 2)
        if (icon != null)
            Icon(icon.rememberImageVector(), null, iconModifier, tint = colors.onCircle)
        else
            Icon(
                painterResource(levelIcon(content.level)),
                null,
                iconModifier,
                tint = colors.onCircle,
            )
    }
}

/** Title, text and time; a long text reads better start-aligned and a little smaller. */
@Composable
private fun AlarmTexts(
    entry: AlarmEntry,
    colors: AlarmScreenColors,
    layout: AlarmLayout,
    modifier: Modifier,
) {
    val type = MaterialTheme.typography
    val side = layout == AlarmLayout.SIDE || layout == AlarmLayout.LARGE_SIDE
    val align = if (side) TextAlign.Start else TextAlign.Center
    // Long texts get a smaller style, decided by measuring before the layout: switching after it
    // would show the screen once in the wrong style, until the next frame
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        fun moreThanTwoLines(text: String, style: TextStyle) =
            measurer.measure(text, style, constraints = Constraints(maxWidth = width)).lineCount > 2
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = if (side) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            val title =
                when (layout) {
                    AlarmLayout.SMALL -> type.headlineSmall
                    AlarmLayout.LARGE_COLUMN -> type.displayMedium
                    else ->
                        type.displaySmall.takeUnless {
                            moreThanTwoLines(
                                entry.content.title,
                                it.copy(fontWeight = FontWeight.Bold),
                            )
                        } ?: type.headlineMedium
                }
            Text(
                entry.content.title,
                style = title.copy(fontWeight = FontWeight.Bold),
                textAlign = align,
                modifier = Modifier.fillMaxWidth(),
            )
            entry.content.text?.let { text ->
                val regular =
                    when (layout) {
                        AlarmLayout.SMALL -> type.bodyLarge
                        AlarmLayout.LARGE_COLUMN -> type.headlineSmall
                        else -> type.titleLarge
                    }
                val longText = moreThanTwoLines(text, regular)
                val style =
                    if (longText && layout != AlarmLayout.SMALL)
                        TextStyle(fontSize = 18.sp, lineHeight = 28.sp)
                    else regular
                Text(
                    text,
                    style = style,
                    color = colors.text,
                    textAlign = if (longText) TextAlign.Start else align,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
            val context = LocalContext.current
            Text(
                stringResource(
                    R.string.alarm_since,
                    DateFormat.getTimeFormat(context).format(Date(entry.startedAt * 1000)),
                    runningFor(entry.startedAt),
                ),
                style = if (layout == AlarmLayout.SMALL) type.bodyMedium else type.bodyLarge,
                color = colors.text,
                textAlign = align,
            )
            delayHint(entry.delaySeconds)?.let { (hint, amount) ->
                Text(
                    stringResource(hint, amount),
                    style = type.bodyLarge,
                    color = colors.text,
                    textAlign = align,
                )
            }
        }
    }
}

/** The slider, or who acknowledged and Close; ending for everyone below where allowed. */
@Composable
private fun Actions(
    entry: AlarmEntry,
    colors: AlarmScreenColors,
    onAcknowledge: () -> Unit,
    onEnd: () -> Unit,
    onClose: () -> Unit,
    gap: Dp,
    motion: State<Long>?,
    modifier: Modifier,
) {
    Column(
        modifier.widthIn(max = ACTIONS_WIDTH).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (entry.acknowledged) 16.dp else gap),
    ) {
        // A slider, not a button: safe against touches while taking the device out of a pocket
        if (!entry.acknowledged) {
            SlideToConfirm(
                // Short, so it fits beside the thumb in every language; the thumb's arrow and its
                // nudge show that it slides
                stringResource(R.string.alarm_acknowledge),
                onAcknowledge,
                trackColor = colors.track,
                contentColor = colors.thumb,
                arrowColor = Color.White,
                // Shows everyone that it slides, while the alarm waits
                nudge = { motion?.let { AlarmMotion.nudge(it.value).dp } ?: 0.dp },
            )
        } else {
            LocalResources.current.acknowledgedLine(entry)?.let {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement =
                        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_check), null, tint = colors.text)
                    Text(it, style = MaterialTheme.typography.bodyLarge, color = colors.text)
                }
            }
            Button(
                onClick = onClose,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.track,
                        contentColor = colors.thumb,
                    ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
            ) {
                Text(
                    stringResource(R.string.alarm_close),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                )
            }
        }
        if (entry.canEnd) {
            OutlinedButton(
                onClick = onEnd,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
                // The error color can vanish on the alarm's color, e.g. on red or black
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.alarm_end), textAlign = TextAlign.Center)
            }
        }
    }
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(widthDp = 844, heightDp = 390)
@Preview(widthDp = 800, heightDp = 1280)
@Preview(widthDp = 340, heightDp = 340)
@Composable
private fun AlarmScreenPreview() {
    val fire =
        AlarmContent(
            "fire",
            "type",
            Level.EMERGENCY,
            "Smoke in the kitchen",
            text = "Kitchen smoke detector",
            started = 0,
            icon = "mdi:fire",
        )
    val details =
        Alarm(
            "fire",
            "type",
            Level.EMERGENCY,
            "Smoke in the kitchen",
            started = 0,
            ended = null,
            canEnd = true,
            acknowledged = false,
            alarmTypeName = "Fire",
            acknowledgedBy = listOf("Anna"),
            acknowledgedOn = emptyList(),
            acknowledgedElsewhere = false,
        )
    AvertlyTheme {
        AlarmScreen(
            pages =
                listOf(AlarmEntry(fire, receivedAt = 300, delaySeconds = 300, details = details)),
            request = null,
            onDisplayed = {},
            onAcknowledge = {},
            onEnd = {},
            onClose = {},
        )
    }
}
