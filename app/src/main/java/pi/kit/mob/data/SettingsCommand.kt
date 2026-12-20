package pi.kit.mob.data

import pi.kit.mob.locales.Lang

/**
 * The settings the in-app agent may change on the user's request, and nothing else.
 *
 * `pikit-settings` in the bundled runtime sends one broadcast per change; the app
 * validates it here against this closed table before touching [SettingsStore]. The
 * allow-list is the security boundary: a receiver reachable from the agent's shell is
 * still a command line that must never be able to raise its own permission tier,
 * rewrite a credential or edit the system prompt, so those are not names here — the
 * skill points the reader at the page for them instead.
 *
 * The table is also the snapshot's vocabulary: [snapshot] writes one `name=value` line
 * per entry into [SNAPSHOT_FILE], which is the derived file `pikit-settings get` and
 * `list` read. It is a projection of [PiSettings], never a second source of truth, and
 * is rewritten on every publish so a change made on the page and a change made by the
 * agent are visible to the command alike.
 */
internal object SettingsCommand {

    /** The derived `name=value` snapshot under the app's `files/` directory. */
    const val SNAPSHOT_FILE = "pikit-settings.values"

    /**
     * The one-request spool `pikit-settings set` writes and the host claims.
     *
     * A file in the app's private directory rather than a broadcast: the agent's shell
     * is this app's UID, so it can write the file, while no other application can; and
     * the bootstrap's `am` helper proved unreliable from the app's own UID on the
     * emulator (it exits silently), so the write path does not depend on it. The
     * script writes [REQUEST_TEMP_FILE] and renames it onto [REQUEST_FILE] so the
     * watcher never reads a half-written request.
     */
    const val REQUEST_FILE = "pikit-settings.request"
    const val REQUEST_TEMP_FILE = ".pikit-settings.request.tmp"

    /** Where the watcher moves a claimed request before applying it. */
    const val PROCESSING_FILE = ".pikit-settings.processing"

    private class Spec(
        val name: String,
        val values: List<String>,
        val current: (PiSettings) -> String,
        val change: (PiSettings, String) -> PiSettings,
    )

    private val flags = listOf("true", "false")

    private val specs: List<Spec> = listOf(
        Spec(
            name = "theme",
            values = ThemeMode.entries.map { it.code },
            current = { it.themeMode.code },
            change = { settings, value ->
                settings.copy(themeMode = ThemeMode.entries.first { it.code == value })
            },
        ),
        Spec(
            name = "accent",
            values = AccentColor.entries.map { it.code },
            current = { it.accentColor.code },
            change = { settings, value ->
                settings.copy(accentColor = AccentColor.entries.first { it.code == value })
            },
        ),
        Spec(
            name = "font_size",
            values = FontSize.entries.map { it.code },
            current = { it.fontSize.code },
            change = { settings, value ->
                settings.copy(fontSize = FontSize.entries.first { it.code == value })
            },
        ),
        Spec(
            name = "language",
            values = Lang.entries.map { it.code },
            current = { it.language.code },
            change = { settings, value ->
                settings.copy(language = Lang.entries.first { it.code == value })
            },
        ),
        Spec(
            name = "launcher_icon",
            values = LauncherIcon.entries.map { it.code },
            current = { it.launcherIcon.code },
            change = { settings, value ->
                settings.copy(launcherIcon = LauncherIcon.entries.first { it.code == value })
            },
        ),
        Spec(
            name = "chat_web_access_default",
            values = ChatWebAccessDefault.entries.map { it.code },
            current = { it.chatWebAccessDefault.code },
            change = { settings, value ->
                settings.copy(
                    chatWebAccessDefault = ChatWebAccessDefault.entries.first { it.code == value },
                )
            },
        ),
        Spec(
            name = "show_avatars",
            values = flags,
            current = { it.showAvatars.toString() },
            change = { settings, value -> settings.copy(showAvatars = value == "true") },
        ),
        Spec(
            name = "show_history_time",
            values = flags,
            current = { it.showHistoryTime.toString() },
            change = { settings, value -> settings.copy(showHistoryTime = value == "true") },
        ),
        Spec(
            name = "show_message_time",
            values = flags,
            current = { it.showMessageTime.toString() },
            change = { settings, value -> settings.copy(showMessageTime = value == "true") },
        ),
        Spec(
            name = "chat_title_enabled",
            values = flags,
            current = { it.chatTitleEnabled.toString() },
            change = { settings, value -> settings.copy(chatTitleEnabled = value == "true") },
        ),
        Spec(
            name = "expand_thinking_while_streaming",
            values = flags,
            current = { it.expandThinkingWhileStreaming.toString() },
            change = { settings, value ->
                settings.copy(expandThinkingWhileStreaming = value == "true")
            },
        ),
        Spec(
            name = "open_new_on_launch",
            values = flags,
            current = { it.openNewOnLaunch.toString() },
            change = { settings, value -> settings.copy(openNewOnLaunch = value == "true") },
        ),
    )

    /** Every changeable name, in the order the skill's table prints them. */
    val names: List<String> = specs.map { it.name }

    /** The accepted values of [name], or null for a name not on the allow-list. */
    fun valuesOf(name: String): List<String>? = specs.firstOrNull { it.name == name }?.values

    /** The current value of [name] as the command's vocabulary spells it, or null. */
    fun describe(settings: PiSettings, name: String): String? =
        specs.firstOrNull { it.name == name }?.current?.invoke(settings)

    /**
     * [settings] with [name] set to [value], or null when either is not on the
     * allow-list. The caller must not fall back to a default for an unknown value:
     * silently coercing `theme=purple` to `system` would report success for a change
     * that never happened as the user asked.
     */
    fun apply(settings: PiSettings, name: String, value: String): PiSettings? {
        val spec = specs.firstOrNull { it.name == name } ?: return null
        if (value !in spec.values) return null
        return spec.change(settings, value)
    }

    /** The whole snapshot as `name=value` lines, ending with a newline. */
    fun snapshot(settings: PiSettings): String = buildString {
        for (spec in specs) {
            append(spec.name)
            append('=')
            append(spec.current(settings))
            append('\n')
        }
    }
}
