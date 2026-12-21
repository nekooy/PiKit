package pi.kit.mob.ui.chat

import androidx.compose.animation.core.animate
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.lazy.layout.LazyLayout
import androidx.compose.foundation.lazy.layout.LazyLayoutItemProvider
import androidx.compose.foundation.lazy.layout.LazyLayoutMeasurePolicy
import androidx.compose.foundation.scrollableArea
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Remeasurement
import androidx.compose.ui.layout.RemeasurementModifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.getScrollViewportLength
import androidx.compose.ui.semantics.indexForKey
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.scrollToIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import pi.kit.mob.ui.TranscriptCard
import pi.kit.mob.ui.answerRowIndex
import top.yukonga.miuix.kmp.glass.GlassMotion

// The last assistant text in an answer is below any step narrations. Let Compose
// propagate the position through the card, padding and reasoning panel in this pass.
private val AnswerTextTop = HorizontalAlignmentLine { a, b -> maxOf(a, b) }

internal fun Modifier.answerTextTop(): Modifier = layout { measurable, constraints ->
    val text = measurable.measure(constraints)
    layout(text.width, text.height, mapOf(AnswerTextTop to 0)) { text.placeRelative(0, 0) }
}

internal data class AnswerOrigin(val key: String, val top: Int)

/** The first readable card's offset from the fixed header, independent of the composer. */
internal data class ReadingAnchor(
    val index: Int,
    val key: Any,
    val topFromHeader: Int,
    val answer: AnswerOrigin? = null,
) {
    // A completed turn inserts its summary *above* the answer (75 px on the AVD).
    // Pin the same prose when reading it, not a different reply or a tool above it.
    fun resolve(current: AnswerOrigin?): Int =
        if (answer != null && current?.key == answer.key) topFromHeader + answer.top - current.top
        else topFromHeader
}

internal data class TranscriptMetrics(
    val anchor: ReadingAnchor,
    val older: Boolean,
    val newer: Boolean,
    val viewport: Int,
    val scrollPosition: Float,
    val distanceToTail: Int?,
)

/** Only the metrics survive a frame. A session must never retain its page's placeables. */
internal class TranscriptFrame<T>(
    val rows: List<T>,
    val firstTop: Int,
    val consumed: Int,
    val metrics: TranscriptMetrics,
)

/**
 * Chronological, with a single (possibly empty) status item after the cards. A null anchor
 * follows the tail, but the first card still wins: a short transcript starts at the header
 * and unused space stays below it. Otherwise start at the *top* of a known card: pinning
 * its bottom moved a line already being read by 352 px as that same answer grew (§7.3).
 * Fill into the chrome for glass, but clamp scrolling at the unobscured reading edges.
 * Each item is requested at most once. The same policy runs against pixel fixtures on JVM.
 */
internal fun <T> measureTranscript(
    count: Int,
    height: Int,
    header: Int,
    edge: Int,
    anchor: ReadingAnchor?,
    scroll: Int,
    key: (Int) -> Any,
    indexOf: (Any) -> Int,
    measure: (Int) -> T,
    size: (T) -> Int,
    answerOrigin: (Int, T) -> AnswerOrigin? = { _, _ -> null },
): TranscriptFrame<T> {
    val last = count - 1
    val origin = when {
        anchor == null -> last
        anchor.index in 0..last && key(anchor.index) == anchor.key -> anchor.index
        else -> indexOf(anchor.key).takeIf { it in 0..last } ?: anchor.index.coerceIn(0, last)
    }
    val rows = ArrayDeque<T>()
    val pivot = measure(origin)
    rows.add(pivot)
    var first = origin
    val pivotAnswer = if (anchor?.answer != null) answerOrigin(origin, pivot) else null
    // A reading anchor stays at the fixed header while the keyboard hides more below.
    // Only following uses the moving tail edge, and the header clamp can still hold it.
    val pivotTop = if (anchor == null) edge - size(pivot) else header + anchor.resolve(pivotAnswer)
    var top = pivotTop - scroll
    var bottom = top + size(pivot)
    var correction = 0

    fun hasOlder() = first > 0 || top < header

    fun fillAbove() {
        while (first > 0 && (top > 0 || first == last)) {
            val row = measure(--first)
            rows.addFirst(row)
            top -= size(row)
        }
        // Reaching the first card wins over a tail anchor. This applies on both
        // fills: closing the IME or folding a tall answer can uncover the start.
        if (first == 0 && top > header) {
            val gap = top - header
            correction -= gap
            bottom -= gap
            top = header
        }
    }

    fillAbove()
    // Measure the status with the last card even when the reply spans many screens.
    // This makes the remaining travel exact without measuring an off-screen answer.
    while (first + rows.size < count && (bottom < height || first + rows.size == last)) {
        val row = measure(first + rows.size)
        rows.addLast(row)
        bottom += size(row)
    }
    val atEnd = first + rows.size == count
    if (atEnd && bottom < edge && hasOlder()) {
        // Fill only from earlier content. Spare room belongs below a short chat.
        correction += edge - bottom
        top += edge - bottom
        bottom = edge
        fillAbove()
    }

    // Prefer the card at the first readable line, never the transient status slot.
    var i = 0
    var y = top
    while (i < rows.lastIndex && first + i < last - 1 && y + size(rows[i]) <= header) {
        y += size(rows[i++])
    }
    val older = hasOlder()
    val newer = !atEnd || bottom > edge
    val fraction = ((header - y).toFloat() / size(rows[i]).coerceAtLeast(1)).coerceIn(0f, 1f)
    val answer = if (first + i == origin && pivotAnswer != null) pivotAnswer else answerOrigin(first + i, rows[i])
    val metrics = TranscriptMetrics(
        anchor = ReadingAnchor(first + i, key(first + i), y - header, answer?.takeIf { y + it.top <= header }),
        older = older,
        newer = newer,
        viewport = (edge - header).coerceAtLeast(0),
        scrollPosition = if (older) first + i + fraction else 0f,
        distanceToTail = if (atEnd) (bottom - edge).coerceAtLeast(0) else null,
    )
    // A resize or a collapse can clamp more than the requested delta. Only return
    // the finger's share to nested scroll, never movement caused by the layout.
    val consumed = if (older || newer) {
        (scroll - correction).coerceIn(minOf(0, scroll), maxOf(0, scroll))
    } else {
        0
    }
    return TranscriptFrame(rows, top, consumed, metrics)
}

/** One per conversation. Only input and explicit navigation write scroll deltas. */
internal class TranscriptScrollState {
    val follow = FollowTailController(FollowTailState())
    private var metrics by mutableStateOf<TranscriptMetrics?>(null)
    private var anchor: ReadingAnchor? = null
    private var pending = 0
    private var fraction = 0f
    private var preparingJump = false
    private var glide by mutableStateOf<Int?>(null)
    private var remeasurement: Remeasurement? = null

    val hasNewer: Boolean get() = metrics?.newer == true
    val viewport: Int get() = metrics?.viewport ?: 0
    val position: Float get() = metrics?.scrollPosition ?: 0f
    val measurementHandle = object : RemeasurementModifier {
        override fun onRemeasurementAvailable(remeasurement: Remeasurement) {
            this@TranscriptScrollState.remeasurement = remeasurement
        }
    }

    fun detach() {
        remeasurement = null
    }

    private val input = ScrollableState { delta ->
        val layout = remeasurement ?: return@ScrollableState 0f
        if (delta > 0 && !hasNewer || delta < 0 && metrics?.older != true) return@ScrollableState 0f
        val exact = delta + fraction
        pending = exact.roundToInt()
        fraction = exact - pending
        if (pending == 0) return@ScrollableState delta
        layout.forceRemeasure()
        val remainder = pending
        pending = 0
        if (remainder != 0) fraction = 0f
        follow.onScroll(FollowScrollEvent(scrolling = true, atBottom = !hasNewer))
        (delta - remainder).coerceIn(minOf(0f, delta), maxOf(0f, delta))
    }

    val scrollable = object : ScrollableState by input {
        override val canScrollForward: Boolean get() = hasNewer
        override val canScrollBackward: Boolean get() = metrics?.older == true

        override suspend fun scroll(scrollPriority: MutatePriority, block: suspend ScrollScope.() -> Unit) {
            input.scroll(scrollPriority) {
                try {
                    block()
                } finally {
                    follow.onScroll(FollowScrollEvent(scrolling = false, atBottom = !hasNewer))
                }
            }
        }
    }

    fun <T> measure(
        items: LazyLayoutItemProvider,
        height: Int,
        header: Int,
        edge: Int,
        frozen: Boolean,
        measure: (Int) -> T,
        size: (T) -> Int,
        answerOrigin: (Int, T) -> AnswerOrigin?,
    ): TranscriptFrame<T> {
        val remaining = glide
        val frame = measureTranscript(
            count = items.itemCount,
            height = if (preparingJump) maxOf(height, edge + jumpWindow) else height,
            header = header,
            edge = edge,
            anchor = if (remaining != null || (follow.follows && !frozen)) null else anchor,
            scroll = if (remaining != null) -remaining else pending,
            key = items::getKey,
            indexOf = items::getIndex,
            measure = measure,
            size = size,
            answerOrigin = answerOrigin,
        )
        anchor = frame.metrics.anchor
        if (remaining == null) pending -= frame.consumed
        metrics = frame.metrics
        return frame
    }

    /** A short-lived disclosure that still fits may resume once it has stopped resizing. */
    suspend fun resumeWhenSettled() {
        snapshotFlow {
            if (!follow.follows && !input.isScrollInProgress && !hasNewer) metrics else null
        }.collectLatest { rest ->
            if (rest != null) {
                delay(FOLLOW_RESUME_MILLIS)
                if (!input.isScrollInProgress && !hasNewer && metrics == rest) follow.enable()
            }
        }
    }

    suspend fun showItem(index: Int, key: Any) = input.scroll {
        follow.stop()
        fraction = 0f
        anchor = ReadingAnchor(index, key, topFromHeader = 0)
        remeasurement?.forceRemeasure()
    }

    // At most two reading windows. On a long jump skip the unseen middle *before*
    // the glide, not at its end. Probing only on tap keeps ordinary drags lazy.
    private val jumpWindow: Int get() = viewport * 2

    suspend fun showLatest(animate: Boolean) = input.scroll {
        fraction = 0f
        if (animate && hasNewer) {
            if (metrics?.distanceToTail == null) {
                preparingJump = true
                try {
                    remeasurement?.forceRemeasure()
                } finally {
                    preparingJump = false
                }
            }
            val travel = minOf(metrics?.distanceToTail ?: jumpWindow, jumpWindow)
            // The scroll mutex hands ownership straight to a drag that interrupts the
            // glide. Each layout leaves a real reading anchor there for the next delta.
            try {
                animate(travel.toFloat(), 0f, animationSpec = GlassMotion.springOf(damping = 1f, response = 0.36f)) { px, _ ->
                    glide = px.roundToInt().coerceAtLeast(0)
                }
            } finally {
                glide = null
            }
        }
        follow.enable()
    }
}

private const val FOLLOW_RESUME_MILLIS = 120L

private class TranscriptItems(
    val cards: List<TranscriptCard>,
    val status: @Composable () -> Unit,
    val card: @Composable (Int, TranscriptCard) -> Unit,
) : LazyLayoutItemProvider {
    override val itemCount: Int get() = cards.size + 1
    override fun getKey(index: Int): Any = cards.getOrNull(index)?.key ?: "transcript-status"
    override fun getIndex(key: Any): Int =
        if (key == "transcript-status") cards.size else cards.indexOfFirst { it.key == key }

    override fun getContentType(index: Int): Any? = cards.getOrNull(index)?.let { it is TranscriptCard.Prompt }

    @Composable
    override fun Item(index: Int, key: Any) {
        if (index == cards.size) Column { status() } else card(index, cards[index])
    }
}

/** LazyLayout owns recycling and saveable item state; scrollableArea owns drag, fling and overscroll. */
@Composable
internal fun TranscriptLayout(
    state: TranscriptScrollState,
    cards: List<TranscriptCard>,
    frozen: Boolean,
    modifier: Modifier,
    contentPadding: PaddingValues,
    status: @Composable () -> Unit,
    card: @Composable (Int, TranscriptCard) -> Unit,
) {
    val items = remember(cards, status, card) { TranscriptItems(cards, status, card) }
    val scope = rememberCoroutineScope()
    DisposableEffect(state) { onDispose { state.detach() } }
    LaunchedEffect(state, frozen) { if (!frozen) state.resumeWhenSettled() }
    LazyLayout(
        itemProvider = { items },
        modifier = modifier
            .then(state.measurementHandle)
            .semantics {
                isTraversalGroup = true
                collectionInfo = CollectionInfo(rowCount = cards.size, columnCount = 1)
                indexForKey { items.getIndex(it) }
                verticalScrollAxisRange = ScrollAxisRange(
                    value = { state.position },
                    maxValue = { if (state.hasNewer) items.itemCount.toFloat() else state.position },
                )
                getScrollViewportLength { state.viewport.toFloat() }
                scrollToIndex { index ->
                    if (index !in cards.indices) return@scrollToIndex false
                    scope.launch { state.showItem(index, items.getKey(index)) }
                    true
                }
            }
            .scrollableArea(state.scrollable, Orientation.Vertical),
        measurePolicy = LazyLayoutMeasurePolicy { constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val start = contentPadding.calculateStartPadding(layoutDirection).roundToPx()
            val end = contentPadding.calculateEndPadding(layoutDirection).roundToPx()
            val row = Constraints(maxWidth = (width - start - end).coerceAtLeast(0))
            val frame = state.measure(
                items = items,
                height = height,
                header = contentPadding.calculateTopPadding().roundToPx(),
                edge = height - contentPadding.calculateBottomPadding().roundToPx(),
                frozen = frozen,
                measure = { compose(it).single().measure(row) },
                size = { it.height },
                answerOrigin = origin@{ index, placeable ->
                    val answer = cards.getOrNull(index) as? TranscriptCard.Answer ?: return@origin null
                    val text = answer.rows.getOrNull(answerRowIndex(answer.rows)) ?: return@origin null
                    val top = placeable[AnswerTextTop]
                    if (top == AlignmentLine.Unspecified) null else AnswerOrigin(text.key, top)
                },
            )
            layout(width, height) {
                var y = frame.firstTop
                withMotionFrameOfReferencePlacement {
                    for (placeable in frame.rows) {
                        placeable.placeRelativeWithLayer(start, y)
                        y += placeable.height
                    }
                }
            }
        },
    )
}
