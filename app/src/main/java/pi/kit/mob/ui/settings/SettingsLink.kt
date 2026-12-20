package pi.kit.mob.ui.settings

import java.net.URI

/**
 * The static in-app links `pikit://settings/<route>` the bundled `pikit-doc` skill
 * hands the reader, e.g. when the change they need is one the agent may not make.
 *
 * One table is the whole vocabulary: a tap on an explicit Markdown link reaches
 * `MainActivity` through an `ACTION_VIEW` filter, and [parse] answers the
 * [SettingsPage] for it. Only the static pages are routable — [SettingsPage.ModelEdit]
 * carries a profile id this format deliberately never mentions, and a query, fragment,
 * userinfo or port is refused rather than guessed at. A path under `pikit://settings`
 * this build does not know lands on [SettingsPage.Root], the same downgrade
 * [decodeSettingsPage] gives a saved page it cannot read; a link for another scheme or
 * host is not ours and returns null.
 *
 * This is navigation only. It can never change a setting: mutation is the separate,
 * validated broadcast [pi.kit.mob.data.SettingsCommand] owns.
 */
internal object SettingsLink {

    const val SCHEME = "pikit"
    const val HOST = "settings"

    /**
     * The one route table, page to path segment under `pikit://settings/`. The root
     * is the empty tail; the map's values are unique so [parse] can invert it.
     */
    private val segments: Map<SettingsPage, String> = linkedMapOf(
        SettingsPage.Root to "",
        SettingsPage.Model to "model",
        SettingsPage.Search to "web-access",
        SettingsPage.Personalization to "personalization",
        SettingsPage.Agent to "agent",
        SettingsPage.Backup to "backup",
        SettingsPage.Maintenance to "maintenance",
        SettingsPage.About to "about",
        SettingsPage.Licence to "licence",
        SettingsPage.Credits to "credits",
    )

    /** The canonical link for [page], or null when the page is not a static destination. */
    fun link(page: SettingsPage): String? {
        val segment = segments[page] ?: return null
        return if (segment.isEmpty()) "$SCHEME://$HOST" else "$SCHEME://$HOST/$segment"
    }

    /**
     * The page [raw] names, or null when the URI is not a well-formed settings link
     * of this app. Unknown paths under our host answer [SettingsPage.Root].
     */
    fun parse(raw: String?): SettingsPage? {
        if (raw.isNullOrBlank()) return null
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
        if (!SCHEME.equals(uri.scheme, ignoreCase = true)) return null
        if (!HOST.equals(uri.host, ignoreCase = true)) return null
        if (uri.rawUserInfo != null || uri.port != -1) return null
        if (uri.rawQuery != null || uri.rawFragment != null) return null
        val path = uri.path.orEmpty().trim('/')
        if (path.isEmpty()) return SettingsPage.Root
        val match = segments.entries.firstOrNull { it.value == path } ?: return SettingsPage.Root
        return match.key
    }
}
