package pi.kit.mob.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Which history groups the reader has folded shut, across launches.
 *
 * The drawer's fold is a preference about the list, not a fact about one conversation
 * or about a launch: reopening the app, or installing an update, should not spring every
 * heading open again. It is not a [PiSettings] field because nothing in an agent launch
 * reads it, and putting it there would make one tap rewrite and republish the whole
 * settings snapshot (and add another field to [PiSettings]'s five landing places). It
 * gets a preference file of its own, one writer, and one backup entry.
 *
 * The set is written even when it is empty, rather than the key being removed: a restore
 * applies preferences key by key (ARCHITECTURE §10.2), so an archive recording "every
 * group open" has to overwrite the target's folds instead of leaving them in place.
 *
 * The file is listed in `BackupArchive.PREFERENCE_FILES` under `SETTINGS` and in §10.2's
 * inventory. [reload] is called by `reloadAfterRestore`, because every store here read
 * its file once and holds the value in a flow the screen collects.
 */
internal class SessionGroupCollapseStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _collapsed = MutableStateFlow(stored())

    /** The folded group keys currently stored: `pinned`, `workspace:<path>` or `chat:<bucket>`. */
    val collapsed: StateFlow<Set<String>> = _collapsed.asStateFlow()

    /** Records [keys] as the whole folded set. */
    fun save(keys: Set<String>) {
        // A copy both ways: SharedPreferences hands out the same mutable set instance on
        // read, and the caller's set must not become the stored one or vice versa.
        val next = keys.toSet()
        if (next == _collapsed.value && prefs.contains(KEY_COLLAPSED)) return
        _collapsed.value = next
        prefs.edit().putStringSet(KEY_COLLAPSED, next.toMutableSet()).apply()
    }

    /**
     * Re-reads the preference file after a restore.
     *
     * SharedPreferences is one cached instance shared with the restore's writer, so the
     * value is already there; the flow is the copy the screen reads, and it has to be
     * refreshed from it explicitly — the same reason `ChatPresetStore.reload` exists.
     */
    fun reload() {
        _collapsed.value = stored()
    }

    private fun stored(): Set<String> =
        prefs.getStringSet(KEY_COLLAPSED, null)?.toSet().orEmpty()

    companion object {
        /** Also listed in `BackupArchive.PREFERENCE_FILES` under settings. */
        const val PREFS = "pikit_session_group_collapse"

        /** The one key in [PREFS]: a string set of the folded group keys. */
        const val KEY_COLLAPSED = "collapsed"
    }
}
