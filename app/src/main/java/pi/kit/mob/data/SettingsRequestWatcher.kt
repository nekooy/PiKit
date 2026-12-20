package pi.kit.mob.data

import java.io.File

/**
 * Applies the pending request `pikit-settings set` left in the app's private files
 * directory.
 *
 * The CLI is a shell script running as this app's UID. Its one channel to the app is
 * this file: it writes `name=<name>\nvalue=<value>\n` to [SettingsCommand.REQUEST_TEMP_FILE]
 * and renames it onto [SettingsCommand.REQUEST_FILE], which [processPending] claims by
 * renaming again before reading. The rename is what keeps a poll from seeing a
 * half-written request, and claiming through a second name keeps a rapid second `set`
 * from being deleted as if it were the one already being applied.
 *
 * Validation is [SettingsCommand.apply]'s closed allow-list — the same gate the
 * `pikit-settings` script checks before writing, so a hand-crafted request cannot reach
 * a setting the skill does not advertise. The accepted change goes through
 * [SettingsStore.update], which publishes the new snapshot and writes the derived
 * `pikit-settings.values` the CLI then confirms against.
 */
internal class SettingsRequestWatcher(
    filesDir: File,
    private val settingsStore: SettingsStore,
) {
    private val requestFile = File(filesDir, SettingsCommand.REQUEST_FILE)
    private val processingFile = File(filesDir, SettingsCommand.PROCESSING_FILE)

    /**
     * Claims and applies one pending request. Returns true when a valid setting change
     * was applied; a missing, unreadable or invalid request is consumed and returns
     * false rather than retried forever.
     */
    fun processPending(): Boolean {
        if (!requestFile.isFile) return false
        // A previous process may have died between claiming and deleting; it holds no
        // more than the request already being replaced.
        if (processingFile.exists()) processingFile.delete()
        if (!requestFile.renameTo(processingFile)) return false
        try {
            val text = runCatching { processingFile.readText() }.getOrNull()
            if (text.isNullOrBlank()) return false
            var name: String? = null
            var value: String? = null
            for (line in text.lineSequence()) {
                when {
                    line.startsWith("name=") -> name = line.removePrefix("name=")
                    line.startsWith("value=") -> value = line.removePrefix("value=")
                }
            }
            if (name == null || value == null) return false
            val current = settingsStore.read()
            if (SettingsCommand.apply(current, name, value) == null) return false
            settingsStore.update { settings ->
                SettingsCommand.apply(settings, name, value) ?: settings
            }
            return true
        } finally {
            runCatching { processingFile.delete() }
        }
    }
}
