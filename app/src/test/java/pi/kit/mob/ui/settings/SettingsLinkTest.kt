package pi.kit.mob.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pi.kit.mob.ui.InlineToken
import pi.kit.mob.ui.tokenizeInline

/**
 * The in-app jump links the bundled `pikit-doc` skill hands out.
 *
 * The table is navigation only and deliberately small: every static settings page has
 * one route and round-trips, the per-profile form does not, anything malformed is
 * ignored, and an unknown path under our host lands on the settings root (the same
 * downgrade a saved page this build cannot read gets). The last two tests pin the
 * other half of "a link the reader taps": the chat renderer must accept the custom
 * scheme as a Markdown link, and an unwrapped URL is not auto-linked.
 */
class SettingsLinkTest {

    private val routable = listOf(
        "pikit://settings" to SettingsPage.Root,
        "pikit://settings/model" to SettingsPage.Model,
        "pikit://settings/web-access" to SettingsPage.Search,
        "pikit://settings/personalization" to SettingsPage.Personalization,
        "pikit://settings/agent" to SettingsPage.Agent,
        "pikit://settings/backup" to SettingsPage.Backup,
        "pikit://settings/maintenance" to SettingsPage.Maintenance,
        "pikit://settings/about" to SettingsPage.About,
        "pikit://settings/licence" to SettingsPage.Licence,
        "pikit://settings/credits" to SettingsPage.Credits,
    )

    @Test
    fun `every static settings page has a link and parses back to itself`() {
        for ((url, page) in routable) {
            assertEquals("$url should open $page", page, SettingsLink.parse(url))
            assertEquals("$page should link back to $url", url, SettingsLink.link(page))
        }
        assertEquals(SettingsPage.Root, SettingsLink.parse("pikit://settings/"))
    }

    @Test
    fun `the profile edit form is not routable`() {
        assertNull(SettingsLink.link(SettingsPage.ModelEdit("profile-123")))
        assertEquals(SettingsPage.Root, SettingsLink.parse("pikit://settings/model-edit/profile-123"))
        assertEquals(SettingsPage.Root, SettingsLink.parse("pikit://settings/unknown"))
        assertEquals(SettingsPage.Root, SettingsLink.parse("pikit://settings/model/extra"))
        assertEquals(SettingsPage.Root, SettingsLink.parse("pikit://settings/Model"))
    }

    @Test
    fun `a query, fragment, userinfo, port or another scheme is not ours`() {
        assertNull(SettingsLink.parse(null))
        assertNull(SettingsLink.parse(""))
        assertNull(SettingsLink.parse("   "))
        assertNull(SettingsLink.parse("https://settings/personalization"))
        assertNull(SettingsLink.parse("pikit://elsewhere/personalization"))
        assertNull(SettingsLink.parse("pikit://settings/personalization?x=1"))
        assertNull(SettingsLink.parse("pikit://settings/personalization#top"))
        assertNull(SettingsLink.parse("pikit://user@settings/personalization"))
        assertNull(SettingsLink.parse("pikit://settings:8080/personalization"))
        assertNull(SettingsLink.parse("not a uri at all"))
        assertNull(SettingsLink.parse("pikit://settings personalization"))
    }

    @Test
    fun `the chat renderer keeps the custom scheme as a Markdown link`() {
        val tokens = tokenizeInline("[Open Settings](pikit://settings/personalization)")
        val link = tokens.filterIsInstance<InlineToken.Link>().single()
        assertEquals("pikit://settings/personalization", link.url)
        assertEquals(SettingsPage.Personalization, SettingsLink.parse(link.url))
    }

    @Test
    fun `a bare pikit URL is not auto-linked`() {
        val tokens = tokenizeInline("pikit://settings/personalization")
        assertTrue(tokens.filterIsInstance<InlineToken.Link>().isEmpty())
    }
}
