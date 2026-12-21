package pi.kit.mob.ui.kit

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import pi.kit.mob.data.AccentColor
import pi.kit.mob.data.PiSettings
import pi.kit.mob.data.ThemeMode
import top.yukonga.miuix.kmp.basic.TextFieldColors
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/**
 * The interface's theme: the library's palette, one page step deeper, the reader's
 * light/dark choice, and one hue of their own.
 *
 * ## What the accent moves, and what it leaves alone
 *
 * A `ThemeColor` seed used to go into a `ThemeController` as its `keyColor`, and the
 * library's material-colour engine derived all hundred and forty roles from it. That
 * was the wrong thing to own: a seeded tonal-spot scheme paints the neutrals as
 * tinted greys and the containers at tones tuned for Material's screens, so a page
 * was no longer drawn in the colours its components were designed for.
 *
 * The accent is back, with a narrower job. [accentRoles] derives only the roles the
 * accent owns — the primary pair and its containers, the disabled fills, the
 * tertiary container that draws *live*, and the slider's key points — at the
 * library's own lightness and saturation weights, and every neutral, error and
 * surface role stays exactly what `lightColorScheme()` / `darkColorScheme()` said.
 * [AccentColor.BLUE] is the default and is not derived at all: the library's blue is
 * returned whole, so a reader who never opens the swatches sees the palette the
 * rewrite settled on.
 *
 * The derivation keeps the library's hue and saturation weights and caps the accent
 * fill's relative luminance at the library's own light/dark blue, because HSL
 * lightness alone made teal, green and amber brighter than the blue they replace.
 * [accentRoles] in `AccentPalette.kt` owns that rule and the white `onPrimary` it
 * makes legible on every filled control.
 *
 * ## The light scheme's neutral steps
 *
 * The light scheme gives the page, history drawer and cards separate roles so the
 * drawer can sit a step above the page without dragging every card with it: the page
 * behind everything is [LIGHT_PAGE] (`#EEEEEE`), the history drawer and the ground it
 * shares with the shrinking chat card are [LIGHT_DRAWER] (`#F4F4F4`), and answer and
 * settings cards remain [LIGHT_CARD] (`#F7F7F7`). Floating controls take
 * [surfaceContainerHighest] — overridden to white here — as their opaque fallback, so a
 * chip, capsule or jump button is the brightest group. The library's light palette
 * cannot express that by itself: `surfaceContainerHighest` is `#E8E8E8`, a grey, while
 * `surfaceContainer` and `background` are both pure white. The dark scheme already has
 * its two groups — `#242424` for the cards and history ground, `#2D2D2D` for the
 * floating controls — so it is untouched.
 *
 * ## Mode
 *
 * [ThemeMode] is the controller's `isDark` override over `ColorSchemeMode.System`,
 * rather than a choice between three modes: `System` already means "follow the
 * platform", and an override of `null`/`false`/`true` says the same thing about the
 * other two without a second code path to keep in step. One controller, one
 * authority for light/dark, which is what keeps a dialog's own window — a second
 * window with its own composition — from disagreeing with the page behind it.
 */
@Composable
fun PiKitMiuixTheme(
    settings: PiSettings,
    content: @Composable () -> Unit,
) {
    val mode = when (settings.themeMode) {
        ThemeMode.SYSTEM -> null
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val lightColors = remember(settings.accentColor) { appLightScheme(settings.accentColor) }
    val darkColors = remember(settings.accentColor) { appDarkScheme(settings.accentColor) }
    val controller = remember(mode, lightColors, darkColors) {
        ThemeController(
            colorSchemeMode = ColorSchemeMode.System,
            lightColors = lightColors,
            darkColors = darkColors,
            isDark = mode,
        )
    }

    // `enableEdgeToEdge()` makes the app responsible for its own bar icons, and
    // which colour they have to be is a property of the theme rather than of a
    // page. Read from the same resolved dark state the palette uses, so a dialog's
    // separate window cannot disagree with the page behind it.
    val dark = when (settings.themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    // A page whose own bottom edge is dark in both schemes — the terminal is the one —
    // needs the light navigation-bar icons even in the light theme, or the handle is
    // drawn in the app's dark ink on the shell's black. The flag is a preference rather
    // than an imperative call into the window controller so that the theme stays the
    // one owner of that controller: a page raises it while it is composed, and the
    // `SideEffect` below combines it with the palette's own answer on every pass,
    // including a pass caused by a theme change while the page is still on screen.
    val darkBars = remember { mutableStateOf(false) }
    val lightStatusBars = remember { mutableStateOf(false) }
    val barsForPage = darkBars.value
    val lightStatusForPage = lightStatusBars.value
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val bars = WindowCompat.getInsetsController(window, view)
            bars.isAppearanceLightStatusBars = !dark && !lightStatusForPage
            bars.isAppearanceLightNavigationBars = !dark && !barsForPage
        }
    }

    CompositionLocalProvider(
        LocalDarkNavigationBars provides darkBars,
        LocalLightStatusBars provides lightStatusBars,
    ) {
        // The haptics are provided by the theme rather than by a page, because a window
        // dialog is a second composition: a value the page provided would be missing in
        // exactly the window whose buttons need it. See `PiHaptics.kt`.
        PiHapticHost {
            MiuixTheme(controller = controller, content = content)
        }
    }
}

/**
 * The light scheme: the library's roles, the app's two surface groups, and the accent.
 *
 * The surface roles are applied *after* the accent so a hue can never move the page,
 * drawer, card or control steps — those neutral separations are the one thing the
 * accent is not allowed to touch.
 */
private fun appLightScheme(accent: AccentColor): Colors =
    lightColorScheme()
        .withAccent(accent, dark = false)
        .copy(
            surface = LIGHT_PAGE,
            background = LIGHT_DRAWER,
            surfaceContainer = LIGHT_CARD,
            surfaceContainerHighest = Color.White,
            secondaryContainer = LIGHT_FIELD,
            // The library's own #F0F0F0 was this app's page when the palette was first
            // overridden, so every filled secondary control — a group's "new
            // configuration", a form's Cancel, the fetch beside Add — drew its label on
            // a rectangle of its own page and disappeared. See `LIGHT_CONTROL`.
            secondaryVariant = LIGHT_CONTROL,
            disabledSecondaryVariant = LIGHT_CONTROL,
        )

/**
 * The dark scheme: the library's, with the accent's roles when one was chosen.
 *
 * The dark palette already has the two surface groups (the page and cards share
 * `#242424`, the floating controls are `#2D2D2D`), so there is nothing to override.
 */
private fun appDarkScheme(accent: AccentColor): Colors =
    darkColorScheme().withAccent(accent, dark = true)

/**
 * Replaces the roles the accent owns and nothing else.
 *
 * [AccentColor.BLUE] returns the scheme unchanged: the library's blue *is* the
 * default accent, and deriving a near-copy of it would move the app's default
 * appearance for no answer the reader asked for.
 */
private fun Colors.withAccent(accent: AccentColor, dark: Boolean): Colors {
    if (accent == AccentColor.BLUE) return this
    val roles = accentRoles(accent.seed, dark, primary.luminance())
    return copy(
        primary = roles.primary,
        onPrimary = roles.onPrimary,
        primaryVariant = roles.primaryVariant,
        onPrimaryVariant = roles.onPrimaryVariant,
        disabledPrimary = roles.disabledPrimary,
        disabledOnPrimary = roles.disabledOnPrimary,
        disabledPrimaryButton = roles.disabledPrimaryButton,
        disabledOnPrimaryButton = roles.disabledOnPrimaryButton,
        disabledPrimarySlider = roles.disabledPrimarySlider,
        primaryContainer = roles.primaryContainer,
        onPrimaryContainer = roles.onPrimaryContainer,
        tertiaryContainer = roles.tertiaryContainer,
        onTertiaryContainer = roles.onTertiaryContainer,
        tertiaryContainerVariant = roles.tertiaryContainer,
        sliderKeyPoint = roles.sliderKeyPoint,
        sliderKeyPointForeground = roles.sliderKeyPointForeground,
    )
}

/**
 * Whether the page on screen paints its own navigation strip dark, so the theme can
 * choose light bar icons.
 *
 * Held by the theme rather than written by a page into the window controller: the
 * controller is one object for the window, and two owners of it — the theme and every
 * page — cannot both be right after a theme change. A page creates its effect:
 * [DarkNavigationBar].
 */
private val LocalDarkNavigationBars = staticCompositionLocalOf { mutableStateOf(false) }

/**
 * The status-bar twin of [LocalDarkNavigationBars], for the setup field.
 *
 * The setup screen is the one full-screen surface that is near-black in both schemes
 * and is returned before the root Scaffold: in the light theme the theme's own answer
 * is dark status-bar ink, which disappears on `SETUP_BACKGROUND`. The flag is raised
 * by [LightStatusBar] for as long as that screen is composed.
 */
private val LocalLightStatusBars = staticCompositionLocalOf { mutableStateOf(false) }

/**
 * Takes the light navigation-bar icons for as long as this page is composed.
 *
 * The terminal page is the only caller: its shell, its key bar and its banner are black
 * in both schemes, and the key bar paints the navigation strip black as its own bottom
 * padding (see `ExtraKeysRow`), so the gesture handle has to be light there even in the
 * light theme. On leaving, the theme's own answer is applied again by the same
 * `SideEffect` that read the flag.
 */
@Composable
fun DarkNavigationBar() {
    val dark = LocalDarkNavigationBars.current
    DisposableEffect(dark) {
        dark.value = true
        onDispose { dark.value = false }
    }
}

/**
 * Takes the light status-bar icons for the dark setup surface.
 *
 * The setup screen is dark in both themes and sits above the page Scaffold, so it has
 * no page to set the polarity for it. Pair it with [DarkNavigationBar] when the same
 * screen paints its own bottom edge dark; the two flags are independent because the
 * terminal needs only the navigation half.
 */
@Composable
fun LightStatusBar() {
    val light = LocalLightStatusBars.current
    DisposableEffect(light) {
        light.value = true
        onDispose { light.value = false }
    }
}

/**
 * The two states the palette has no role for, named once.
 *
 * Miuix's scheme is a *component* palette: every role in it answers "what colour is
 * this control", and the two questions this app keeps asking are not about
 * controls — *is this still running* and *did this fail*. Both are drawn from roles
 * the library does own, so nothing here invents a colour:
 *
 * - **Live** is the tertiary pair — a pale wash of the accent with the accent's own
 *   ink. It used to be the `secondary` pair, which is a grey in the library's own
 *   scheme (a live pill on it was grey on grey); the accent derivation fills the
 *   tertiary container, so "in progress" is a quieter neighbour of the reader's own
 *   hue rather than a second colour. Under the default accent it is the library's
 *   pale blue.
 * - **Error** is the scheme's error pair, re-exported so a call site says *danger*
 *   rather than naming a role.
 * - **Inset** is the fill a *quotation* sits in — a code span, a fenced block, a
 *   chip on the reader's own card — and it is the one role in this object that is
 *   a wash rather than a pair, for the reason its own KDoc gives.
 */
/**
 * The material a floating control is drawn from: OS4 glass over the page's backdrop.
 *
 * Miuix 0.9.5-rc01's `miuix-glass` makes a real backdrop blur possible: [rememberPiBackdrop]
 * records the page's own drawing into a `LayerBackdrop`, and [glassPanel] samples it
 * behind a shape — the page's cards and text show through the material rather than a
 * flat colour pretending to be one. [LocalPiBackdrop] carries that layer down to the
 * controls; a page that never provides one (a control outside a page) gets the
 * opaque fallback instead.
 *
 * ## The fallback is still a fill, and why
 *
 * `isRuntimeShaderSupported()` is false below API 33 and on a device whose GPU cannot
 * run the blur shader. The material then falls back to [fill], the role that was the
 * whole of the old design: `surfaceContainerHighest`, white in the light scheme and
 * `#2D2D2D` in the dark one. That is the same neutral ramp the cards use, so a fallback
 * control is still a step above the page rather than a tint of it.
 *
 * ## A tint was rejected, again
 *
 * The old design tried white at 80/90/100% in light and 14/20/24% in dark; the light
 * control ended opaque while the dark one stayed translucent, and a row scrolling
 * underneath showed through the capsule. The glass panel has the same rule: its body
 * is the blurred *backdrop*, not a wash of the surface colour, and its fallback is
 * opaque. A translucent fill would be neither.
 *
 * ## The material is the one the bar's buttons use
 *
 * `glassPanel` with no `material` draws the blurred backdrop alone. Over a page with
 * text and cards that is a legible piece of glass, but over an empty page it is the
 * page colour: the conversation header's leading `GlassIconButton` and its trailing
 * `PiGlass.panel` were then two different materials, measured at rgb(239) and
 * rgb(230) on the light scheme. [material] is now passed to both kinds of control —
 * `GlassTopAppBar`'s buttons, every `GlassIconButton` on the chat page, and
 * `PiGlass.panel` — so every capsule, chip and field is cut from one body. On the
 * former rgb(240) page `puredThinGlass` measured rgb(230), i.e. darker than the page
 * and reading as a hole; the popup material at 28dp was chosen over it. With the
 * page now at rgb(238) the popup material still renders the controls at rgb(249), an
 * eleven-step lift, and the glass geometry and stroke are unchanged.
 */
object PiGlass {

    /** The fill used when the device has no backdrop renderer. */
    @Composable
    fun fill(): Color = MiuixTheme.colorScheme.surfaceContainerHighest

    /**
     * The body every PiKit glass control is cut from.
     *
     * Miuix's `puredThinGlass` is tuned for a bar over a page with text under it: its two
     * white layers move a flat light page by only a few RGB steps, and an empty
     * conversation — the one screen with nothing scrolling under the header or composer —
     * therefore drew its capsules and chips as the page itself. The popup material is the
     * library's own stronger mix (60% white in both colour layers) for a control that has
     * to stand as an object without text behind it; the blur is reduced from the popup's
     * 60dp to [FLOATING_BLUR_RADIUS] because these controls are small and sit over a
     * live transcript, where 60dp of blur is spread and expensive without becoming more
     * legible.
     */
    @Composable
    fun material(): GlassMaterial {
        val dark = MiuixTheme.colorScheme.background.luminance() < DARK_BASE_LUMINANCE
        return remember(dark) {
            GlassMaterials.popupViewGlass(dark).copy(blurRadius = FLOATING_BLUR_RADIUS)
        }
    }

    /**
     * A shape cut from the page's glass.
     *
     * The fallback is the old opaque fill clipped to [shape], so every call site keeps a
     * visible control on hardware without the shader. The stroke is the OS4 bloom edge
     * at the small radius, picked for the theme the same way Miuix's own buttons do. No
     * shadow is drawn: a glass control is the page's own blurred body behind a bloom
     * stroke, and the stroke is the whole edge (§13).
     */
    @Composable
    fun panel(
        shape: Shape,
        alpha: Float = 1f,
        /**
         * The recording to sample. Defaults to the page's own body layer; the toast
         * passes [PiSceneBackdrop.current] because it floats above the page that owns
         * the body.
         */
        backdrop: Backdrop? = LocalPiBackdrop.current,
    ): Modifier {
        val dark = MiuixTheme.colorScheme.background.luminance() < DARK_BASE_LUMINANCE
        return Modifier.glassPanel(
            backdrop = backdrop,
            shape = shape.toGlassShape(),
            alpha = alpha,
            material = material(),
            // The material supplies the body, so the bar's refraction pass is not a
            // second one: GlassIconButton draws through `glass(shading = false)`.
            shading = false,
            stroke = GlassEdgeStrokes.forTheme(
                isDark = dark,
                light = GlassEdgeStrokes.SmallLight,
                dark = GlassEdgeStrokes.SmallDark,
            ),
            // **No shadow.** A glass control is the page's own blurred body behind a
            // bloom stroke, and a drop shadow under it reads as a grey smudge around the
            // object rather than as depth: the bar's `Regular` pill shadow (5% black,
            // 64 units, 2 below) haloes a 44dp disc, and the small floating one this
            // panel used to pass (4%, 10 units) put the same smudge under every chip
            // and capsule. Every glass button in the app — the bar's, the chat header's,
            // the composer's chips and send disc, the drawer's discs and mode switch —
            // therefore states `null`, and so does every surface cut from this panel.
            shadow = null,
            fallback = Modifier.clip(shape).background(fill()),
        )
    }
}

/** The same surface as [PiGlass.panel], in a modifier chain. */
@Composable
fun Modifier.piGlass(
    shape: Shape,
    alpha: Float = 1f,
    backdrop: Backdrop? = LocalPiBackdrop.current,
): Modifier =
    this.then(PiGlass.panel(shape, alpha, backdrop))

/**
 * The backdrop a page's glass controls sample.
 *
 * `null` outside a page that provides one, or on a device without runtime shaders;
 * [PiGlass.panel] reads that as "draw the opaque fallback".
 */
val LocalPiBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * The page's **scene** recording, published upward for the one floating control that
 * lives above every page: the toast.
 *
 * A page's body layer only contains the body; the toast hangs over the composer, so
 * the ground it must blur includes the chrome as well. `PiPopupHostProvider` already
 * records that whole scene for menus — this object is a relay, not a second layer.
 * Pages attach and detach their recording as they enter and leave; the last attached
 * layer wins, and removing it falls back to the page or drawer underneath.
 */
@Stable
class PiSceneBackdrop {
    private val layers = mutableListOf<PiBackdrop>()

    var current: PiBackdrop? by mutableStateOf(null)
        private set

    /**
     * Raised while a toast is asking this scene to be its glass ground. Read in the
     * popup host's draw phase, so a toast opening without a menu still records the
     * scene once instead of sampling an empty layer.
     */
    internal var toastVisible: Boolean by mutableStateOf(false)

    internal fun attach(layer: PiBackdrop) {
        layers.remove(layer)
        layers.add(layer)
        current = layer
    }

    internal fun detach(layer: PiBackdrop) {
        layers.remove(layer)
        current = layers.lastOrNull()
    }
}

/** The scene layer a toast samples, provided once at the root. */
val LocalPiSceneBackdrop = staticCompositionLocalOf<PiSceneBackdrop?> { null }

/**
 * Whether this composition draws on a glass panel rather than on a page card.
 *
 * [PiSheet] and [PiCustomDialog] raise it around their content when they take the glass
 * path. A neutral filled control cannot ask the scheme for its fill there: the light
 * scheme's `secondaryVariant` (`#E6E6E6`, rgb 230) is *lighter* than the sheet body
 * (measured around rgb 235) and only five steps from it, so a secondary button reads as
 * a word with no rectangle under it. [PiTone.control] is the fill that keeps the control
 * shape on glass. The flag is separate from [LocalPiBackdrop] because a page body
 * provides that backdrop too — a button on a page card must keep `secondaryVariant`.
 */
val LocalPiGlassSurface = staticCompositionLocalOf { false }

/**
 * Records this subtree into a backdrop the page's glass controls can sample.
 *
 * The layer is created only when the device supports the shader: `rememberLayerBackdrop`
 * allocates a render target and keeps a copy of every frame, which is not a cost to pay
 * on hardware whose `glassPanel` would ignore it. The base surface is drawn first so a
 * page that does not paint its own background still gives the glass the page colour
 * rather than transparent black.
 */
@Composable
fun rememberPiBackdrop(base: Color = MiuixTheme.colorScheme.surface): LayerBackdrop? {
    if (!isRuntimeShaderSupported()) return null
    return rememberLayerBackdrop {
        drawRect(base)
        drawContent()
    }
}

/** The glass renderer's equivalent of a Compose [Shape]. */
private fun Shape.toGlassShape(): GlassShape = when (this) {
    is GlassShape -> this
    is RoundedCornerShape -> GlassShape(topStart, topEnd, bottomEnd, bottomStart)
    else -> GlassShape(PiCorner.radius)
}

object PiTone {

    @Composable
    fun live(): Color = MiuixTheme.colorScheme.onTertiaryContainer

    @Composable
    fun liveContainer(): Color = MiuixTheme.colorScheme.tertiaryContainer

    /**
     * The ink of a finished-and-unread dot.
     *
     * The palette has an accent, an error pair and greys, and no green: "done" was never
     * a state this interface drew. The drawer needs it now, as the counterpart of the
     * accent's "answering", so it is two fixed greens rather than a role — one that
     * carries on white (4.6:1) and one that carries on black (7.1:1).
     */
    @Composable
    fun done(): Color = if (MiuixTheme.colorScheme.surface.luminance() < DARK_BASE_LUMINANCE) {
        Color(0xFF4CD07E)
    } else {
        Color(0xFF1FA855)
    }

    @Composable
    fun error(): Color = MiuixTheme.colorScheme.error

    @Composable
    fun errorContainer(): Color = MiuixTheme.colorScheme.errorContainer

    /**
     * The fill of a card laid on a glass sheet or dialog.
     *
     * A `Card` defaults to `surfaceContainer`, and a glass panel's body is very nearly
     * that colour: measured on the dark scheme, the search-provider sheet drew its panel
     * at rgb(37) and the card of rows at rgb(36) — one step, so the list had no visible
     * frame and the sheet read as one flat surface. The ramp has no other role to reach
     * for: in the dark scheme `background`, `surfaceContainer` and `surfaceContainerHigh`
     * are all #242424, which is the same trap §13 records for every fill inside a
     * container. A wash of the surface's own ink is contrast rather than a fixed colour,
     * so it is the same relative step on the glass in either scheme; 4% is the value
     * Mishka's own `GlassBottomSheet` cards use (`SpeedDetailSheet`), and it puts the
     * dark card at rgb(45) on the rgb(37) panel and the light one at rgb(227) on
     * a panel of about rgb(235) — the group step a card has on a page, without becoming a second
     * panel inside the sheet.
     */
    @Composable
    fun cardOnGlass(): Color = MiuixTheme.colorScheme.onSurface.copy(alpha = CARD_ON_GLASS_ALPHA)

    /**
     * The fill behind quoted material: a code span, a fenced block, a chip.
     *
     * ## Why this is a wash of the surface's own ink
     *
     * A code block and an inline code span are drawn on *three* different
     * backgrounds — the answer card's `surfaceContainer`, the page's `surface`, and
     * the reader's own prompt fill — and a single palette role cannot be a step away
     * from all three. The library's `secondaryContainer` (#F0F0F0) is a 15-point step
     * from the white card, but only two levels above the app's #EEEEEE page; when the
     * page was that same #F0F0F0, the block disappeared on it outright. In the dark
     * scheme `surfaceContainerHigh` *is* the card's own #242424 and the block
     * disappeared there too.
     *
     * A wash of `onSurface` at one alpha answers all three at once, because it is
     * not a colour but a *contrast*: black at 10% over white is #E6E6E6, over the
     * `#F7F7F7` answer card it is #DEDEDE, and over the `#EEEEEE` page it is #D6D6D6 —
     * the same relative step in each case, which is what "the same depth everywhere"
     * means.
     * In the dark scheme the same 10% of a near-white ink lightens #242424 to
     * #3D3D3D and black to #181818, again by the same step. The library's palette
     * supplies both the ink and the alpha is this file's one number.
     */
    @Composable
    fun inset(): Color = MiuixTheme.colorScheme.onSurface.copy(alpha = INSET_ALPHA)

    /**
     * The fill of a secondary control on a floating glass surface.
     *
     * A settings card is `#F7F7F7` and the light scheme's `secondaryVariant` fill
     * (`LIGHT_CONTROL`, `#E6E6E6`) is a clear step below it. A glass dialog or sheet
     * body is not a card: the material's white mix over the page measures around
     * rgb(223), and `#E6E6E6` is then *lighter* than the panel and only seven steps
     * away — a button that reads as a word with no rectangle under it. A 15% wash of
     * the surface ink lands around rgb(190) on that panel and the same relative step
     * in the dark scheme, so a secondary answer on glass keeps the control shape
     * every page's secondary button already has. The primary and destructive fills
     * stay `primary` and `error`; this role is only the neutral one.
     */
    @Composable
    fun control(): Color = MiuixTheme.colorScheme.onSurface.copy(alpha = CONTROL_ALPHA)

    /**
     * The label ink of a disabled neutral control on glass.
     *
     * The 15% fill stays; only the ink fades. Overriding only `color` leaves the
     * library's `disabledSecondaryVariant` as the disabled fill — `#E6E6E6` in this
     * app's light scheme, lighter than the sheet body — so the control returns to the
     * same "rectangle missing" state [control] exists to avoid.
     */
    @Composable
    fun disabledControlInk(): Color =
        MiuixTheme.colorScheme.onSurface.copy(alpha = CONTROL_DISABLED_INK_ALPHA)

    /**
     * The fill behind the reader's own message: the accent, mixed into the card colour.
     *
     * ## Why an accent mix rather than a container role
     *
     * The prompt bubble is the one object on the transcript that is not a card in the
     * palette's sense: it is the reader's half of the conversation, and the reader's
     * half is read as *their own hue* in every chat app the page is read beside. The
     * palette's containers are `primaryContainer` (a filled control that wants a
     * knockout ink, not the answer's ink) and `tertiaryContainer` (so pale in the
     * light scheme that it is nearly the page), so neither can be the bubble.
     *
     * The fill is composed by [promptFill]: the palette's `surfaceContainer` (the
     * colour an answer card is) with `primary` mixed into it. Under the default blue
     * that lands at `#D8E6FB` on the light `#F7F7F7` card and `#2A4166` on the dark
     * `#242424` card — one pale blue, one navy, both legible in `onSurface`. Because
     * accent fills now share the library blue's perceived lightness, the other seven
     * hues give the same two visible steps of their own hue instead of washing out.
     *
     * ## Why not a translucent wash
     *
     * It was `primary.copy(alpha = 0.14f)` — the same mechanism as [inset] — and it is
     * transparent over *the page*, which is `surface`: #EEEEEE in the light scheme and
     * **black** in the dark one. 14% of #277AF7 over black is #061122, a shade that is
     * not blue at all until it is beside something blacker; the bubble disappeared into
     * the page it was drawn on. A fill has to be relative to its *content* colour rather
     * than to the darkest surface the palette has, and the base is therefore the card —
     * the colour the reader compares it with.
     */
    @Composable
    fun prompt(): Color = promptFill(
        MiuixTheme.colorScheme.surfaceContainer,
        MiuixTheme.colorScheme.primary,
    )
}

/**
 * How much of the surface ink a secondary control on glass is washed with.
 *
 * The dialog/sheet panel's glass body measures rgb(223) in the light scheme; 15%
 * of the surface ink puts the control at rgb(190), the same relative step the
 * library's `secondaryVariant` gives a button on a `#F7` card.
 */
private const val CONTROL_ALPHA = 0.15f

/** How much of a disabled neutral control's label survives on glass. */
private const val CONTROL_DISABLED_INK_ALPHA = 0.45f

/**
 * The blur radius a floating control's glass is cut with.
 *
 * Miuix's popup material ships at 60dp for a menu-sized panel; a 32dp chip and a 42dp
 * capsule do not need that reach, and the composer can hold six of them over a live
 * transcript. 28dp keeps the frost visible while the blur stays a small surface's cost.
 */
private val FLOATING_BLUR_RADIUS = 28.dp

/**
 * The light scheme's page: `#EEEEEE`, two steps below its former `#F0F0F0`.
 *
 * It is the field behind every page and the chat card. The history drawer moved one
 * step further in [LIGHT_DRAWER] while the cards stayed at [LIGHT_CARD]; all three
 * carry the same neutral hue, so the separation is tonal rather than a tint. Controls
 * take white from [surfaceContainerHighest] as their opaque fallback and keep the
 * unchanged popup glass material, which still renders rgb(249) over this page. The
 * dark scheme keeps its two ground steps — #242424 for cards and history, #2D2D2D for
 * floating controls — and is untouched.
 */
private val LIGHT_PAGE = Color(0xFFEEEEEE)

/** The light scheme's history-drawer ground: `#F4F4F4`, three steps below the cards. */
private val LIGHT_DRAWER = Color(0xFFF4F4F4)

/** The light scheme's answer-card and settings-card group: `#F7F7F7`. */
private val LIGHT_CARD = Color(0xFFF7F7F7)

/** The light scheme's field fill: a step below the card group, `#E8E8E8`. */
private val LIGHT_FIELD = Color(0xFFE8E8E8)

/**
 * The light scheme's secondary-control fill: `#E6E6E6`, below the page and cards.
 *
 * The library fills a secondary `Button` and `TextButton` with `secondaryVariant`, which
 * its own scheme sets to `#F0F0F0` — one step below *its* page (`#F7F7F7`). This app
 * originally overrode the page to that same `#F0F0F0`, so the library's fill became the
 * page exactly: the history page's "new configuration" row, the model form's Cancel and
 * Fetch, a preset's Restore, and a dialog answer whose panel was near the page all drew
 * a label with no visible button under it. `#E6E6E6` is the library's own `secondary`
 * grey, so it is a colour the palette already has rather than a new one; against the
 * current `#EEEEEE` page it sits 12 steps below and 17 below the `#F7F7F7` card, and
 * the scheme's `onSecondaryVariant` ink (`#303030`) is 10:1 on it.
 *
 * The disabled fill moves with it, and to the same value: the library's disabled secondary
 * (`#F2F2F2`) is *lighter* than this app's page, so a disabled button would have vanished
 * in the one state that most needs a shape. A disabled secondary control keeps its fill and
 * fades its ink instead — `disabledOnSecondaryVariant` — which is also how the capsule
 * controls read.
 */
private val LIGHT_CONTROL = Color(0xFFE6E6E6)

/**
 * How much of the surface ink a card on glass is washed with.
 *
 * Four percent is Mishka's own figure for a card inside `GlassBottomSheet`; it is small
 * enough that the card stays a group on the panel rather than a raised rectangle, and
 * large enough that the one-step dark ramp (`surfaceContainer` #242424 against the
 * panel's measured rgb(37)) becomes a visible group edge.
 */
private const val CARD_ON_GLASS_ALPHA = 0.04f

/**
 * How much of the surface's own ink a quotation's fill is washed with.
 *
 * 10% is the smallest step that reads as a *well* on the light surfaces the app draws:
 * it lands at `#DEDEDE` on the `#F7F7F7` card and `#D6D6D6` on the `#EEEEEE` page,
 * rather than reading as a JPEG artifact, and it is still light enough that a code
 * block does not become a dark panel in the light scheme. The step it leaves on the
 * dark scheme's #242424 card (#3D3D3D) is the same one, which is the point of a wash.
 */
private const val INSET_ALPHA = 0.10f

/**
 * The corner radius every surface in the app is cut with.
 *
 * Miuix owns the radius — cards, fields and buttons are 16dp squircles and the
 * app used to state none of them (§13). This is the one exception, and it is a
 * single step rather than a scale: every one of the library's 16dp surfaces is
 * drawn at [radius], so a card, a field and a button are still the same corner as
 * each other, which is the property the library's own constant was providing.
 *
 * 20dp rather than 16: at the 12dp page gutter the cards sit on, a 16dp corner is
 * more than the gutter and the frame starts to read as a rectangle with its edges
 * softened, while a 20dp one reads as a rounded card. It is one number and not a
 * set because a second step (a denser row, a larger panel) would need a rule for
 * which is which, and this app has no such rule to state.
 */
object PiCorner {
    val radius: Dp = 20.dp

    /**
     * The seam between two cards in a list.
     *
     * The file listing draws one card per entry, and two adjacent cards need a gap wider
     * than the gap *inside* a row or the column reads as one panel with a line drawn
     * through it. 6dp is still a seam and not a space between sections: the grouping is
     * carried by the row's own fill and outline, and the gap only has to be wide enough
     * that two outlines are seen as two.
     *
     * The conversation history is the other list beside it and is *not* this: its rows are
     * flat rather than cards, so it spaces them at 2dp — there is no outline to separate.
     */
    val rowGap: Dp = 6.dp

    /**
     * The corner of a floating menu.
     *
     * Not [radius], and the difference is the library's: Miuix cuts a *popup* panel at
     * 24dp — `GlassPopupDefaults.CornerRadius`, `GlassDropdownDefaults.CornerRadius` and
     * the dropdown preference's own panel all state it — while a card, field or button is
     * 16dp and the app draws those at [radius]. A menu is a surface that floats *over*
     * the page rather than one of its rows, and OS4 draws that family one step rounder so
     * a panel reads as an object laid on the page instead of as another card.
     *
     * It is a second constant rather than a scale for the same reason [radius] is one
     * number: the two values are the library's two, and the app only decides which family
     * a surface belongs to.
     */
    val popup: Dp = 24.dp
}

/**
 * The minimum height of a Miuix field that draws its placeholder through `label`.
 *
 * The library's label is a 17sp [Text] with the platform's font padding — a 23dp line
 * box at font scale 1 — while `BasicTextField` lays the typed line out at 19dp. The
 * label only takes part in the decoration's measurement while the field is empty, so
 * the field shrinks by 4dp when the first character replaces it: measured 182px → 171px
 * on the composer and 110px → 102px on the drawer search, both at 2× density.
 *
 * The floor is `24.sp`: the library's label measured 23dp on the drawer's field and
 * 24.5dp in a glass dialog, so 24sp absorbs most of the sub-pixel rounding without
 * visibly growing the field. `sp`, not `dp`, so the text-size preference scales the
 * floor with the label it stands in for. Apply it to every `TextField`/`GlassTextField`
 * that passes `label` with `useLabelAsPlaceholder = true`.
 */
@Composable
fun Modifier.piFieldHeightForPlaceholder(
    insideMargin: DpSize = TextFieldDefaults.InsideMargin,
): Modifier {
    val labelHeight = with(LocalDensity.current) { 24.sp.toDp() }
    return heightIn(min = labelHeight + insideMargin.height * 2)
}

/**
 * The colours a text field is drawn in: the library's, with the focus ring off.
 *
 * Miuix's `TextField` animates a 2dp border in `colors.borderColor` — `primary`
 * by default — when it takes the focus. On a page whose fields are the only blue
 * rectangles, that ring is the loudest thing on the screen for as long as the
 * reader is typing, and it was reported as a blue frame around every input in the
 * app.
 *
 * The ring cannot simply be hidden: the library draws it as a *border*, and its
 * width is a property of the component. What can be chosen is its colour, so it
 * animates from the fill to the fill — 2dp of the field's own background — and the
 * focus is then shown by the caret and by the label's own animation, which is what
 * a field has instead of a ring.
 *
 * `cursorBrush` therefore cannot be left to its default either: it *is*
 * `colors.borderColor`, so a caret in the field's background colour would be
 * invisible. [piFieldCursor] is the pair to this function and every call site
 * passes both — see the KDoc there.
 *
 * [background] is for the one field that is not drawn on the library's own well: the
 * composer's, whose box is a container that holds three controls beside the text, so
 * the field itself paints nothing and the ring has to animate to *that* — transparent
 * — rather than to `secondaryContainer`, which would flash a grey rectangle over the
 * container's own fill.
 */
@Composable
fun piFieldColors(
    background: Color = MiuixTheme.colorScheme.secondaryContainer,
): TextFieldColors = TextFieldDefaults.textFieldColors(
    backgroundColor = background,
    // The ring animates to the same colour it rests on, which is what turns it off
    // without the library having a switch for it.
    borderColor = background,
)

/**
 * The caret, at the accent, for a field drawn with [piFieldColors].
 *
 * The pair exists because the library derives the caret's brush from the border's
 * colour: hiding the ring without stating the caret is a field whose caret cannot
 * be seen, which is a worse bug than the ring was.
 */
@Composable
fun piFieldCursor(): Brush = SolidColor(MiuixTheme.colorScheme.primary)
