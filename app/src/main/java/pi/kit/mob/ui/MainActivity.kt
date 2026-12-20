package pi.kit.mob.ui

import android.app.ActivityManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pi.kit.mob.R
import pi.kit.mob.data.TEXT_SCALE_BASELINE
import pi.kit.mob.data.LauncherIcon
import pi.kit.mob.data.applyLauncherIcon
import pi.kit.mob.env.AgentContext
import pi.kit.mob.pi.PiAgentService
import pi.kit.mob.pi.PiHost
import pi.kit.mob.ui.kit.PiKitMiuixTheme
import pi.kit.mob.ui.settings.SettingsLink
import pi.kit.mob.ui.settings.encode

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge, with **no scrim of the system's own** on the navigation bar.
        //
        // `enableEdgeToEdge`'s default navigation style is a translucent scrim rather
        // than a transparent bar, and it leaves `isNavigationBarContrastEnforced` on:
        // the platform is then free to draw a band of its own along the bottom edge,
        // which on a light page is the "white strip" that does not match the page and
        // on the terminal's black one is a light band under a black screen. The app
        // paints every pixel it needs — the terminal page hands its strip the shell's
        // colour, every other page's is the scaffold's surface — and it sets the bar
        // icons' ink itself from the theme (`PiKitMiuixTheme`), so both the scrim and
        // the enforcement are removed here rather than worked around per page.
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        // The platform's contrast enforcement is the other half of the same scrim, and
        // it is a property of the *window* rather than of the bar controller; it exists
        // from API 29 and is a no-op below, where the transparent bar is the whole job.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        val host = PiHost.of(applicationContext)
        openFromNotification(host, intent)
        openFromSettingsLink(host, intent)

        setContent {
            // The theme is assembled from the preferences here rather than inside
            // the composable's default: the light/dark choice and the text size
            // both live in the settings store, and a theme that read the store
            // itself would be a second owner of those decisions.
            val settings by host.settingsStore.settings.collectAsStateWithLifecycle()

            // The launcher icon is the system's to draw, so choosing one is a
            // component switch rather than a redraw. Keyed on the preference,
            // which makes one call do both jobs: it applies the choice the moment
            // the picker is tapped, and it re-states it on every launch, where it
            // writes nothing unless the installed aliases have drifted from it.
            //
            // Here rather than in `PiKitRoot`, whose body is not composed until
            // the runtime is ready: this is two binder calls and has no business
            // waiting for the image to unpack.
            LaunchedEffect(settings.launcherIcon) {
                applyLauncherIcon(this@MainActivity, settings.launcherIcon)
                // The task description is the one icon slot the recent-tasks card
                // takes from the running task rather than from the package: the card
                // is a live task, not an installed entry, so it can follow the
                // preference even though the application icon cannot.
                applyTaskDescription(settings.launcherIcon)
            }

            // The agent's instructions are two documents composed into the one file pi
            // reads, and the composition has to happen on every launch rather than only
            // when the runtime is installed: an app-only upgrade carries a new default
            // text, a reader may have edited either half, and the installer does not run
            // at all when the image is already there. `install` is idempotent — it writes
            // a half only when that half is missing or its generation is behind.
            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) {
                    AgentContext.install(host.env)
                    // One scan at launch, for the same reason and with a second payoff:
                    // it is what adopts a workspace that arrived from outside this app
                    // (a `pi` run by hand in the terminal writes its session with its own
                    // `cwd`), and it is what makes the history page's list ready before
                    // the page is opened rather than a second later.
                    runCatching { host.active.value.listSessions() }
                }
            }

            // The theme owns the palette, the type scale and the system bars. A
            // light/dark change re-themes the page that chose it because the
            // settings flow is read above every screen; the palette itself is
            // Miuix's own and is not a preference (`PiKitMiuixTheme`).
            PiKitMiuixTheme(settings = settings) {
                // The text size, applied as one multiplier on the composition's own
                // density rather than by overriding each type style at each of the
                // seven steps.
                //
                // Read here, above every screen and above the modal windows, so it
                // reaches the transcript, the terminal banner and the dialogs alike —
                // Compose's `Dialog` runs in the parent composition and inherits its
                // locals, so a dialog opened from a page drawn at this scale is scaled
                // with it.
                //
                // It multiplies the *platform's* fontScale rather than replacing it: a
                // user who has already set 1.3 in Android's display settings keeps their
                // preference and gets this step on top of it. `density` itself is passed
                // through untouched — it is dp, and the row above this one measured its
                // paddings in it.
                //
                // The step is multiplied by the ladder's own base before it is applied:
                // the row's `100%` is the size the ladder used to call 95%, which is
                // `TEXT_SCALE_BASELINE`'s whole content, and it is stated in the data
                // layer because it is a property of the ladder rather than of this
                // composition.
                ScaledType(scale = settings.fontSize.scale * TEXT_SCALE_BASELINE) {
                    // The foreground service is what keeps a long turn alive while the
                    // user is in another app, so it starts as soon as there is a frame
                    // to start it from.
                    //
                    // The permission prompts are deliberately **not** asked for here.
                    // They used to be, from this same first composition, and the
                    // notification request was cancelled by the system 251 ms after it
                    // opened — the splash was still exiting, the window was being
                    // replaced and this service was starting. `PiKitRoot` now owns both
                    // prompts and raises them once the runtime is ready; the block there
                    // has the measurement.
                    LaunchedEffect(Unit) {
                        PiAgentService.start(this@MainActivity)
                    }

                    PiKitRoot(host = host)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The activity is single-top for this intent; the new destination replaces the
        // one the activity was launched with, so a later rotation does not reopen it.
        setIntent(intent)
        openFromNotification(PiHost.of(applicationContext), intent)
        openFromSettingsLink(PiHost.of(applicationContext), intent)
    }

    override fun onStart() {
        super.onStart()
        // A window is in front: the shade's "running" marker is noise the reader
        // did not ask for. See `PiAgentService.onUiVisible`.
        PiAgentService.onUiVisible(this, true)
    }

    override fun onStop() {
        PiAgentService.onUiVisible(this, false)
        super.onStop()
    }
}

/**
 * Hands a completion notification's session to the root, once, and clears it.
 *
 * The activity may already be alive when the notification is tapped, so this runs
 * from both `onCreate` and `onNewIntent`; removing the extra afterwards is what keeps
 * a rotation from opening the same conversation a second time.
 */
private fun openFromNotification(host: PiHost, intent: Intent?) {
    val path = intent?.getStringExtra(PiAgentService.EXTRA_SESSION_PATH) ?: return
    intent.removeExtra(PiAgentService.EXTRA_SESSION_PATH)
    host.requestOpen(path)
}

/**
 * Hands an in-app `pikit://settings/...` link's page to the root, once, and clears
 * the URI.
 *
 * The tap arrives as `ACTION_VIEW` — `singleTask` delivers a tap made while the app is
 * already open through [onNewIntent], and a cold start through [onCreate] — and the
 * URI is removed afterwards so a configuration change does not replay the jump. A link
 * that is malformed or not ours is left alone; the manifest filter is the first gate,
 * and [SettingsLink.parse] is the second.
 */
private fun openFromSettingsLink(host: PiHost, intent: Intent?) {
    if (intent?.action != Intent.ACTION_VIEW) return
    val data = intent.data ?: return
    val page = SettingsLink.parse(data.toString()) ?: return
    intent.data = null
    host.requestSettings(page.encode())
}

/**
 * Writes [icon] into the running task's description, which is what the recent-tasks
 * card reads. The bitmap constructor is the only one that still carries an icon on
 * current releases; the resource-id one is accepted but ignored, and the no-argument
 * constructor has no setter.
 */
@Suppress("DEPRECATION")
private fun MainActivity.applyTaskDescription(icon: LauncherIcon) {
    setTaskDescription(
        ActivityManager.TaskDescription(
            getString(R.string.app_name),
            launcherIconBitmap(icon),
        ),
    )
}

/**
 * The chosen launcher icon rendered for the recent-tasks card.
 *
 * An adaptive icon is an XML drawable rather than a bitmap: inflate it, draw it on a
 * transparent canvas at four times the launcher's 48dp size, and let the system
 * downscale. The transparent surround is what the card's rounded plate expects.
 */
private fun MainActivity.launcherIconBitmap(icon: LauncherIcon): Bitmap {
    val drawable = checkNotNull(ContextCompat.getDrawable(this, icon.iconRes)) {
        "launcher icon ${icon.code} has no drawable"
    }
    val size = 192
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, size, size)
    drawable.draw(canvas)
    return bitmap
}

/**
 * The interface's text size, as one `LocalDensity` override.
 *
 * A composable of its own rather than three lines inline because the density is read
 * and re-provided in the same place: `LocalDensity.current` is the platform's, so the
 * new value has to be built from it rather than from a constant — replacing it would
 * drop the system's own font scale and the device's density with it.
 *
 * This is the only place `fontScale` is written. Everything the user reads is drawn
 * with an `sp` somewhere, and one local is what makes "the text size" mean all of it
 * at once — including the chat transcript, which is the page the setting exists for.
 */
@Composable
private fun ScaledType(scale: Float, content: @Composable () -> Unit) {
    val base = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = base.density,
            fontScale = base.fontScale * scale,
        ),
        content = content,
    )
}
