package pi.kit.mob.ui.kit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import top.yukonga.miuix.kmp.anim.SinOutEasing
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.glassShadow
import top.yukonga.miuix.kmp.glass.glassSurface
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import kotlin.math.roundToInt

internal val LocalPiMenuInteractive = staticCompositionLocalOf { true }

/**
 * The kit's own glass menu.
 *
 * Context menus pop out of their row's end edge in Miuix's `GlassPopup` shape;
 * composer menus and glass icon buttons morph from the control. A glass icon button's menu is the button
 * becoming the menu: the button is hidden for the whole transform and the panel's first
 * frame *is* that button — a copy of its glyph, reported through
 * [Modifier.piGlassMenuAnchorContent], grows into the panel and fades as the rows arrive,
 * and the panel's surface starts at the button's own surface. That surface is the panel's
 * glass at both ends because the button samples a backdrop of its own — its bar's, or the
 * ground its call site records — so neither end of the transform swaps one surface for
 * another. The button is hidden only because the panel's first frame is it: a second copy
 * left under the glass showed through as a ghost, and a copy left beside the growing frame
 * read as a pill standing next to its own menu.
 *
 * The panel's shadow is not part of that glass body. A glass control draws none, so the
 * collapsed endpoint cannot carry the panel's `Regular` halo: the glass body keeps alpha
 * 1 — its endpoints match a `shadow = null` control — while the shadow is a separate
 * layer whose opacity is [anchoredMenuShadowAlpha], 0 at the button and 1 at the settled
 * panel. Miuix's own `GlassTransformPopup` gates its shadow the same way when the anchor
 * surface has no shadow.
 */
@Composable
internal fun BoxScope.PiAnchoredMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchor: PiMenuAnchor,
    placement: PiPopupPlacement,
    backdrop: Backdrop?,
    sizing: GlassPopupSizing,
    below: Float = 0f,
    anchorContent: (@Composable () -> Unit)? = null,
    /** Called once the exit animation has finished and the panel is no longer drawn. */
    onDismissed: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val trigger = anchor.bounds
    val morph = placement != PiPopupPlacement.Auto
    val open = show && if (morph) !trigger.isEmpty else trigger != Rect.Zero
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = open
    val transition = rememberTransition(visibility, label = "anchoredMenu")
    // Active covers the exit as well: the button stays hidden until its copy has shrunk
    // back onto it, and the copy is what the reader sees hand the control back.
    val active = open || visibility.currentState || !visibility.isIdle
    if (anchorContent != null) {
        SideEffect { anchor.contentHidden = active }
        DisposableEffect(anchor) { onDispose { anchor.contentHidden = false } }
    }
    val dismissed by rememberUpdatedState(onDismissed)
    var wasActive by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (active) {
            wasActive = true
        } else if (wasActive) {
            wasActive = false
            dismissed()
        }
    }
    if (!active) return

    val opacity = transition.animateFloat({
        if (morph) GlassMotion.transformIconMaterial(targetState) else popupFadeSpec(targetState)
    }, label = "opacity") { if (it) 1f else 0f }
    val geometry = if (morph) {
        transition.animateFloat({ GlassMotion.transformBounds(targetState) }, label = "bounds") { if (it) 1f else 0f }
    } else null
    val center = if (morph) {
        transition.animateFloat({ GlassMotion.transformCenter(targetState) }, label = "center") { if (it) 1f else 0f }
    } else null
    // A point or row context menu is a surface that pops out of the row it belongs
    // to: its material grows from 86% of its settled rectangle on the library's
    // `scaleIn` spring — the one spring meant for "a surface appearing with a scale" —
    // so it overshoots a little and settles, while the rows fade in on the 80ms
    // `fadeIn` ramp. The panel keeps its settled size and moves the last 8dp from the
    // anchor.
    //
    // Dismissal is a clock, not a spring. The old exit ran `popupExit` while the
    // surface's alpha was multiplied by four, so the panel vanished in the first
    // ~37ms and an invisible shell kept shrinking for another two hundred: read at
    // 10x animation scale, the menu sat almost still for 1.4s and then blinked out in
    // four frames. The exit now runs the same 140ms sine-out clock as its fade and its
    // travel, so the surface, its rows and its scale leave together and the control
    // underneath is usable the frame dismissal starts.
    val pop = if (morph) {
        null
    } else {
        transition.animateFloat({
            if (targetState) {
                GlassMotion.scaleIn()
            } else {
                tween(CONTEXT_MENU_EXIT_MS, easing = SinOutEasing)
            }
        }, label = "pop") { if (it) 1f else 0f }
    }
    val rows = if (morph) {
        transition.animateFloat({ popupFadeSpec(targetState) }, label = "rows") { if (it) 1f else 0f }
    } else opacity
    val dismiss by rememberUpdatedState(onDismissRequest)
    BackHandler(enabled = open) { dismiss() }

    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val insets = WindowInsets.displayCutout.union(WindowInsets.statusBars)
        .union(WindowInsets.navigationBars).union(WindowInsets.captionBar)
    val window = LocalWindowInfo.current.containerSize
    val safeWindow = Rect(
        left = insets.getLeft(density, direction).toFloat(),
        top = insets.getTop(density).toFloat(),
        right = (window.width - insets.getRight(density, direction)).toFloat(),
        bottom = (window.height - insets.getBottom(density)).toFloat(),
    )
    var origin by remember { mutableStateOf(Offset.Zero) }
    // The settled rectangle, written during the panel's measure and read by the glyph
    // copy's layer. Not snapshot state: a write during measure must not invalidate that
    // same pass; the copy's layer re-runs because it also reads the animation states.
    val travel = remember { TransformTravel() }
    val settleTrigger = if (placement == PiPopupPlacement.FromAnchor) {
        menuSettleTrigger(trigger, below)
    } else {
        trigger
    }
    val copyRect = anchor.contentBounds.takeUnless { it.isEmpty } ?: trigger
    // One silhouette for the whole transition. The morph path starts as the trigger
    // itself, whose own surface already has the control's corner; the context path
    // fades the settled 24dp panel in over its 6dp rise.
    val shape = remember { GlassShape(PiCorner.popup) }
    val visuals = GlassPopupDefaults.visuals()
    // The glass body of an icon-button morph is the control at both endpoints and keeps
    // alpha 1 throughout; the panel shadow is detached from it and gated separately.
    val anchorMorph = anchorContent != null
    val surfaceVisuals = if (anchorMorph) remember(visuals) { visuals.copy(shadow = null) } else visuals
    val material = glassSurface(backdrop, surfaceVisuals)
    val shadowOutsets = remember(visuals.shadow) {
        val radius = visuals.shadow?.let { it.radius + maxOf(kotlin.math.abs(it.offsetX), kotlin.math.abs(it.offsetY)) } ?: 0f
        LayerOutsets((radius / GlassDefaults.SourceDensity).dp)
    }

    Box(Modifier.matchParentSize().zIndex(if (open) 1f else 0f)) {
        if (open) {
            Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { dismiss() } })
        }
        Layout(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { origin = it.positionInWindow() },
            content = {
                val scroll = rememberScrollState()
                val menuRows: @Composable () -> Unit = {
                    CompositionLocalProvider(LocalPiMenuInteractive provides open) {
                        Column(
                            Modifier
                                .width(IntrinsicSize.Max)
                                .then(if (open) Modifier.verticalScroll(scroll) else Modifier.retainedMenuScroll(scroll))
                                .padding(vertical = GlassPopupDefaults.ContentPaddingVertical),
                            content = content,
                        )
                    }
                }
                val input = if (open) Modifier.pointerInput(Unit) {
                    awaitPointerEventScope { while (true) awaitPointerEvent() }
                } else Modifier
                // Two children in both modes: the glass surface and the rows. The
                // layout below measures each against the animated frame rather than
                // letting a full-window host carry a whole-panel alpha.
                if (anchorMorph && visuals.shadow != null) {
                    val shadow = visuals.shadow
                    val boundsProgress = geometry
                    val centreProgress = center
                    Box {
                        Box(
                            Modifier
                                .matchParentSize()
                                .graphicsLayer {
                                    alpha = anchoredMenuShadowAlpha(
                                        boundsProgress?.value ?: 0f,
                                        centreProgress?.value ?: 0f,
                                    )
                                    outsets = shadowOutsets
                                }
                                .glassShadow(shape, shadow),
                        )
                        // The outer Box's default measure gives its children a zero
                        // minimum: a draw-only Box without matchParentSize collapses to
                        // 0×0 and the panel draws as its shadow alone (the Files sort
                        // menu and the terminal roster did).
                        Box(Modifier.matchParentSize().then(input).then(material(shape)))
                    }
                } else {
                    Box(input.then(material(shape)))
                }
                menuRows()
            },
        ) { children, constraints ->
            val safe = safeWindow.intersect(Rect(origin, Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())))
            val margin = sizing.safeMargin.toPx()
            val gap = 8.dp.toPx()
            val maxWidth = menuMaxWidth(sizing, safe, margin)
            val maxHeight = menuMaxHeight(placement, trigger, settleTrigger, safe, margin, gap, sizing)
            if (maxWidth <= 0 || maxHeight <= 0) {
                return@Layout layout(constraints.maxWidth, constraints.maxHeight) {}
            }
            val rowConstraints = Constraints(
                minWidth = sizing.minWidth.roundToPx().coerceAtMost(maxWidth),
                maxWidth = maxWidth,
                maxHeight = maxHeight,
            )
            if (geometry == null || center == null) {
                val foreground = children[1].measure(rowConstraints)
                val size = Size(foreground.width.toFloat(), foreground.height.toFloat())
                // A context menu's settled rectangle also carries which horizontal edge
                // stays put while the panel unfolds: the end edge for an LTR menu, and
                // `alignTop` for the vertical one.
                val contextPlacement = contextMenuPlacement(trigger, size, safe, margin, direction)
                val settled = contextPlacement.bounds
                // The context menu grows from 86% to its settled rectangle on a spring
                // that overshoots, and travels the last 8dp from the anchor. The surface
                // reaches full opacity in about 20ms (`fadeIn` is 80ms linear, multiplied
                // here so the panel is opaque while it is still moving), and the rows are
                // never blurred: a menu's text is the one thing a reader has to read on
                // its first frame.
                val reveal = pop?.value ?: 1f
                val frame = popupRevealBounds(settled, trigger, safe, CONTEXT_MENU_REVEAL_TRAVEL.toPx(), reveal)
                val grow = (CONTEXT_MENU_REVEAL_SCALE + (1f - CONTEXT_MENU_REVEAL_SCALE) * reveal).coerceAtLeast(0f)
                val originX = if (direction == LayoutDirection.Ltr) 1f else 0f
                val originY = if (contextPlacement.alignTop) 0f else 1f
                val background = children[0].measure(
                    Constraints.fixed(
                        frame.width.roundToInt().coerceAtLeast(0),
                        frame.height.roundToInt().coerceAtLeast(0),
                    ),
                )
                return@Layout layout(constraints.maxWidth, constraints.maxHeight) {
                    val localLeft = frame.left - origin.x
                    val localTop = frame.top - origin.y
                    val left = localLeft.roundToInt()
                    val top = localTop.roundToInt()
                    background.placeWithLayer(left, top) {
                        // The surface reaches full opacity in a fifth of the opening
                        // fade so it is an object from the first frames; on the way out
                        // it uses the fade itself, which is what keeps the closing
                        // silhouette visible for the whole 140ms instead of blinking
                        // out at 37ms.
                        alpha = if (transition.targetState) {
                            (opacity.value * 4f).coerceIn(0f, 1f)
                        } else {
                            opacity.value
                        }
                        outsets = shadowOutsets
                        translationX = localLeft - left
                        translationY = localTop - top
                        transformOrigin = TransformOrigin(originX, originY)
                        scaleX = grow
                        scaleY = grow
                    }
                    // Both layers carry the same scale about the same corner, so the
                    // rows' own clip (in their unscaled space) lands on the surface's
                    // silhouette exactly; nothing here needs a frame-sized node.
                    foreground.placeWithLayer(left, top) {
                        alpha = opacity.value.coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(originX, originY)
                        scaleX = grow
                        scaleY = grow
                        clip = true
                        this.shape = shape
                    }
                }
            }
            // The morph: the rows keep the settled panel's size and are scaled into the
            // frame, which is the panel's silhouette on this frame.
            val foreground = children[1].measure(rowConstraints)
            val size = Size(foreground.width.toFloat(), foreground.height.toFloat())
            val settled = settledMenuBounds(
                placement = placement,
                trigger = trigger,
                settleTrigger = settleTrigger,
                size = size,
                safe = safe,
                margin = margin,
                gap = gap,
                direction = direction,
            )
            travel.centerX = settled.center.x
            travel.centerY = settled.center.y
            travel.width = size.width
            val frame = popupMorphBounds(trigger, settled, geometry.value, center.value)
            val scale = if (size.width > 0f) frame.width / size.width else 1f
            val background = children[0].measure(
                Constraints.fixed(
                    frame.width.roundToInt().coerceAtLeast(0),
                    frame.height.roundToInt().coerceAtLeast(0),
                ),
            )
            layout(constraints.maxWidth, constraints.maxHeight) {
                val localLeft = frame.left - origin.x
                val localTop = frame.top - origin.y
                val left = localLeft.roundToInt()
                val top = localTop.roundToInt()
                background.placeWithLayer(left, top) {
                    // A glass button's morph keeps its glass body at 1 at both endpoints
                    // (the panel's shadow has its own layer); an ordinary morph fades.
                    alpha = if (anchorContent != null) 1f else opacity.value.coerceIn(0f, 1f)
                    outsets = shadowOutsets
                    translationX = localLeft - left
                    translationY = localTop - top
                }
                foreground.placeWithLayer(left, top) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                    val fraction = rows.value.coerceIn(0f, 1f)
                    alpha = fraction
                    // The clip is the **frame**, written in the rows' own unscaled space: a
                    // layer scales its clip with it, so the settled panel's own outline
                    // (which is what `clip = true` with the panel's shape gave) is the
                    // settled height scaled by the width's share of the travel — taller than
                    // the frame on every frame before the last, and the rows past the
                    // panel's bottom edge are drawn on the page below it. Measured on the
                    // emulator with the model menu, where `deepseek-chat` sat under the
                    // panel's bottom edge for the whole opening.
                    clip = true
                    this.shape = frameClip(frame, scale)
                }
            }
        }
        // The button's glyph, handed over to the panel: it starts exactly on the button
        // (scale 1, no offset, no blur), grows to the settled panel's width and centre,
        // and fades as the rows arrive. The whole button is hidden for as long as this
        // exists, and the panel's first frame is that button, so the reader sees one
        // object becoming the menu rather than a second icon beside it.
        val glyph = anchorContent
        if (glyph != null && geometry != null && center != null) {
            Layout(
                modifier = Modifier.fillMaxSize(),
                content = {
                    Box(
                        Modifier.graphicsLayer {
                            val motion = anchorCopyMotion(
                                trigger = trigger,
                                settledCenter = travel.center,
                                settledWidth = travel.width,
                                sizeProgress = geometry.value,
                                centerProgress = center.value,
                            )
                            translationX = motion.translation.x
                            translationY = motion.translation.y
                            scaleX = motion.scale
                            scaleY = motion.scale
                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                            val fraction = opacity.value.coerceIn(0f, 1f)
                            alpha = 1f - fraction
                            val blur = GlassMotion.TRANSFORM_BLUR_PX * fraction
                            renderEffect = if (blur > 0.5f) BlurEffect(blur, blur, TileMode.Decal) else null
                        },
                    ) { glyph() }
                },
            ) { children, constraints ->
                val placeable = children[0].measure(
                    Constraints.fixed(
                        width = copyRect.width.roundToInt().coerceAtLeast(0),
                        height = copyRect.height.roundToInt().coerceAtLeast(0),
                    ),
                )
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(
                        (copyRect.left - origin.x).roundToInt(),
                        (copyRect.top - origin.y).roundToInt(),
                    )
                }
            }
        }
    }
}

/**
 * The popup fade: the library's 80ms `fadeIn` on the way in, and the menu's shared
 * 140ms sine-out clock on the way out. The exit used to be the library's 150ms
 * `fadeOut` while the surface was multiplied by four, which made the two ends
 * disagree; one clock now carries the surface, its rows and its travel.
 */
private fun popupFadeSpec(entering: Boolean) =
    if (entering) GlassMotion.fadeIn() else tween(CONTEXT_MENU_EXIT_MS, easing = SinOutEasing)

/**
 * How long a context menu takes to collapse back into its anchor.
 *
 * 140ms is long enough to see the surface leave and short enough that the row a finger
 * tapped answers on the next frame. It is the same clock as the fade and the 8dp
 * travel, so nothing outlives the silhouette.
 */
private const val CONTEXT_MENU_EXIT_MS = 140

/**
 * The first frame of a context menu, as a share of its settled rectangle.
 *
 * 86% is small enough to read as a surface unfolding out of the row, and far from the
 * 15% capsule Miuix's `GlassPopup` starts at, which at a press point is a thumbnail of
 * text rather than a panel. The `scaleIn` spring carries it a little past 1 and back.
 */
private const val CONTEXT_MENU_REVEAL_SCALE = 0.86f

/** How far a context menu travels from its anchor while it unfolds. */
private val CONTEXT_MENU_REVEAL_TRAVEL = 8.dp

/**
 * The frame as a clip in the rows' own unscaled space.
 *
 * The rows' layer is scaled by [scale] about its top-left corner, so a rectangle `frame.height
 * / scale` tall with corners `PiCorner.popup / scale` wide *is* the frame once the layer is
 * drawn: the same silhouette the glass under it is measured at. The outline is built here, in
 * the layer block, from the frame this frame's placement computed — a clip built during measure
 * is recorded once into the layer it clips (AGENTS.md, *Things that will waste your time*).
 */
private fun frameClip(frame: Rect, scale: Float): Shape = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val height = (frame.height / scale).coerceIn(0f, size.height)
        val radius = with(density) { PiCorner.popup.toPx() } / scale
        return Outline.Rounded(RoundRect(Rect(0f, 0f, size.width, height), CornerRadius(radius)))
    }
}

/** Geometry written during measurement and read by the glyph copy's layer. */
private class TransformTravel {
    var centerX: Float = 0f
    var centerY: Float = 0f
    var width: Float = 0f

    val center: Offset get() = Offset(centerX, centerY)
}

/** The glyph copy's offset from, and growth over, the button it starts as. */
internal data class AnchorCopyMotion(val translation: Offset, val scale: Float)

/**
 * How far the button's glyph has travelled into the panel, and how much it has grown.
 *
 * The collapsed endpoint is the button and the expanded one is the settled panel, so at
 * progress 0 the copy is the button itself and at 1 it spans the panel. The intermediate
 * frames are what make the menu look like the button unfolding rather than a panel fading
 * in over it.
 */
internal fun anchorCopyMotion(
    trigger: Rect,
    settledCenter: Offset,
    settledWidth: Float,
    sizeProgress: Float,
    centerProgress: Float,
): AnchorCopyMotion {
    val growth = sizeProgress.coerceIn(0f, 1f)
    val travel = centerProgress.coerceIn(0f, 1f)
    val width = trigger.width + (settledWidth - trigger.width) * growth
    val scale = if (trigger.width > 0f) (width / trigger.width).coerceAtLeast(0f) else 1f
    return AnchorCopyMotion(
        translation = Offset(
            (settledCenter.x - trigger.center.x) * travel,
            (settledCenter.y - trigger.center.y) * travel,
        ),
        scale = scale,
    )
}

/**
 * Opacity of the panel's own shadow during the button-to-menu morph.
 *
 * The control is a glass control and carries no shadow; the settled menu is a panel and
 * carries the library's `Regular` shadow. The shadow therefore belongs to the emerging
 * panel, not to either end: 0 at the button (0, 0), 1 at the settled panel (1, 1).
 * `max` follows the further of the two springs — a frame that has the settled width but
 * not the settled centre is already a panel, not the button — and the clamp absorbs the
 * springs' overshoot, so an interrupted reverse continues from what is on screen.
 */
internal fun anchoredMenuShadowAlpha(sizeProgress: Float, centerProgress: Float): Float =
    maxOf(sizeProgress, centerProgress).coerceIn(0f, 1f)

/** Keep the visible scroll offset on exit without retaining the scroll gesture node. */
private fun Modifier.retainedMenuScroll(scroll: ScrollState): Modifier = clearAndSetSemantics {}.layout { measurable, constraints ->
    val rows = measurable.measure(constraints.copy(maxHeight = Constraints.Infinity))
    val height = rows.height.coerceAtMost(constraints.maxHeight)
    layout(rows.width, height) {
        rows.placeRelative(0, -scroll.value.coerceAtMost(rows.height - height))
    }
}

internal fun upwardMenuMaxHeight(trigger: Rect, safe: Rect, margin: Float, gap: Float): Int =
    (minOf(trigger.top - gap, safe.bottom - margin) - safe.top - margin).toInt().coerceAtLeast(0)

/** The widest the panel may be: its own cap, or the safe area minus a margin on each side. */
internal fun Density.menuMaxWidth(sizing: GlassPopupSizing, safe: Rect, margin: Float): Int =
    minOf(sizing.maxWidth.roundToPx(), (safe.width - margin * 2).toInt())

/**
 * The tallest the panel's rows may be: its own cap, or the room on the side it opens to.
 *
 * `below` is a bar's measured bottom in window coordinates, carried by [settleTrigger]. A bar
 * button's menu hangs from the bar rather than overlapping its subtitle; the morph still starts
 * at the button, only the settled rectangle moves down.
 */
internal fun Density.menuMaxHeight(
    placement: PiPopupPlacement,
    trigger: Rect,
    settleTrigger: Rect,
    safe: Rect,
    margin: Float,
    gap: Float,
    sizing: GlassPopupSizing,
): Int {
    val available = when (placement) {
        PiPopupPlacement.Above -> upwardMenuMaxHeight(trigger, safe, margin, gap)
        PiPopupPlacement.Auto ->
            (safe.bottom - margin - maxOf(safe.top, minOf(safe.top + margin, trigger.top))).toInt()
        PiPopupPlacement.FromAnchor ->
            (safe.bottom - margin - maxOf(safe.top, minOf(safe.top + margin, settleTrigger.top))).toInt()
    }
    return minOf(sizing.maxHeight.roundToPx(), available)
}

/** Where a panel of [size] settles for its placement, in window coordinates. */
internal fun settledMenuBounds(
    placement: PiPopupPlacement,
    trigger: Rect,
    settleTrigger: Rect,
    size: Size,
    safe: Rect,
    margin: Float,
    gap: Float,
    direction: LayoutDirection,
): Rect = when (placement) {
    PiPopupPlacement.Above -> placeUpwardMenu(trigger, size, safe, margin, gap, direction)
    PiPopupPlacement.Auto, PiPopupPlacement.FromAnchor ->
        placeContextMenu(settleTrigger, size, safe, margin, direction)
}

internal fun placeUpwardMenu(
    trigger: Rect,
    size: Size,
    safe: Rect,
    margin: Float,
    gap: Float,
    direction: LayoutDirection,
): Rect {
    val wantedLeft = if (direction == LayoutDirection.Ltr) trigger.left else trigger.right - size.width
    val left = clampedMenuLeft(wantedLeft, size, safe, margin)
    val bottom = minOf(trigger.top - gap, safe.bottom - margin)
    return Rect(left, bottom - size.height, left + size.width, bottom)
}

/** A context menu's settled rectangle, and which corner it unfolds from. */
internal data class ContextMenuPlacement(val bounds: Rect, val alignTop: Boolean)

internal fun contextMenuPlacement(
    trigger: Rect,
    size: Size,
    safe: Rect,
    margin: Float,
    direction: LayoutDirection,
): ContextMenuPlacement {
    val left = endAlignedMenuLeft(trigger, size, safe, margin, direction)
    val minTop = maxOf(safe.top, minOf(safe.top + margin, trigger.top))
    val below = safe.bottom - margin - trigger.top
    val above = trigger.bottom - minTop
    val alignTop = size.height <= below || below >= above
    val wantedTop = if (alignTop) trigger.top else trigger.bottom - size.height
    val top = wantedTop.coerceIn(minTop, (safe.bottom - margin - size.height).coerceAtLeast(minTop))
    return ContextMenuPlacement(Rect(Offset(left, top), size), alignTop)
}

internal fun placeContextMenu(
    trigger: Rect,
    size: Size,
    safe: Rect,
    margin: Float,
    direction: LayoutDirection,
): Rect = contextMenuPlacement(trigger, size, safe, margin, direction).bounds

/**
 * The frame a point or row context menu occupies at [progress].
 *
 * The panel keeps its settled size and rises the last [travel] px from the anchor,
 * so a menu below the finger starts slightly above its place and settles down, and
 * one above it starts slightly below and rises. The 6dp move is small on purpose:
 * it is the direction cue, not a size ramp. A `GlassPopup`-style capsule grow was
 * measured first — its first frame is a 15%-wide thumbnail of the rows under a 40px
 * blur at a press point — and it read as a broken preview, not as the menu.
 */
internal fun popupRevealBounds(
    settled: Rect,
    trigger: Rect,
    safe: Rect,
    travel: Float,
    progress: Float,
): Rect {
    val towardTrigger = if (settled.center.y < trigger.center.y) travel else -travel
    val top = (settled.top + towardTrigger * (1f - progress.coerceIn(0f, 1f)))
        .coerceIn(safe.top, (safe.bottom - settled.height).coerceAtLeast(safe.top))
    return settled.translate(0f, top - settled.top)
}

/**
 * The trigger rectangle a menu's settled placement is computed from.
 *
 * [below] is a bar's measured bottom in window coordinates. A menu opened from a control
 * in the bar settles below the bar rather than over its subtitle; the morph still starts
 * at the real button, which is why this rectangle is only used for the settled endpoint.
 */
internal fun menuSettleTrigger(trigger: Rect, below: Float): Rect =
    if (below > trigger.top) trigger.copy(top = below, bottom = below) else trigger

private fun endAlignedMenuLeft(trigger: Rect, size: Size, safe: Rect, margin: Float, direction: LayoutDirection): Float =
    clampedMenuLeft(if (direction == LayoutDirection.Ltr) trigger.right - size.width else trigger.left, size, safe, margin)

private fun clampedMenuLeft(wanted: Float, size: Size, safe: Rect, margin: Float): Float {
    val minLeft = safe.left + margin
    return wanted.coerceIn(minLeft, (safe.right - margin - size.width).coerceAtLeast(minLeft))
}

internal fun popupMorphBounds(trigger: Rect, settled: Rect, sizeProgress: Float, centerProgress: Float): Rect {
    val width = lerp(trigger.width, settled.width, sizeProgress).coerceAtLeast(0f)
    val height = lerp(trigger.height, settled.height, sizeProgress).coerceAtLeast(0f)
    val centerX = lerp(trigger.center.x, settled.center.x, centerProgress)
    val centerY = lerp(trigger.center.y, settled.center.y, centerProgress)
    return Rect(Offset(centerX - width / 2, centerY - height / 2), Size(width, height))
}
