package pi.kit.mob.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The allow-list behind `pikit-settings`, and the derived snapshot it reads.
 *
 * The list is the whole boundary of what the in-app agent can change on its own, so
 * the tests pin both directions: every advertised name accepts exactly its stated
 * values and touches only that one snapshot field, and everything not advertised —
 * unknown names, wrong-case names, invalid values, the permission tier, credentials
 * and the chat prompt — is refused rather than coerced to a default.
 */
class SettingsCommandTest {

    private fun snapshotValues(settings: PiSettings): Map<String, String> =
        SettingsCommand.snapshot(settings).trim().lines().associate { line ->
            line.substringBefore('=') to line.substringAfter('=')
        }

    @Test
    fun `every advertised name has typed values, a current value and a strict inverse`() {
        val base = PiSettings()
        assertEquals(SettingsCommand.names.size, SettingsCommand.names.toSet().size)
        assertTrue(SettingsCommand.names.size >= 10)

        for (name in SettingsCommand.names) {
            val values = SettingsCommand.valuesOf(name)
            assertNotNull("$name has accepted values", values)
            assertTrue("$name accepts at least two values", values!!.size >= 2)

            val current = SettingsCommand.describe(base, name)
            assertNotNull("$name has a current value", current)
            assertTrue("$name's current value is one of its accepted values: $current", current in values)

            for (value in values) {
                val applied = SettingsCommand.apply(base, name, value)
                assertNotNull("$name accepts $value", applied)
                assertEquals("$name=$value round-trips", value, SettingsCommand.describe(applied!!, name))
            }
        }
    }

    @Test
    fun `each name can move away from its default and changes only its own snapshot field`() {
        val base = PiSettings()
        val before = snapshotValues(base)
        assertEquals(SettingsCommand.names.toSet(), before.keys)

        for (name in SettingsCommand.names) {
            val current = SettingsCommand.describe(base, name)!!
            val other = SettingsCommand.valuesOf(name)!!.first { it != current }
            val after = snapshotValues(SettingsCommand.apply(base, name, other)!!)
            val changed = after.filter { (key, value) -> before[key] != value }
            assertEquals("$name=$other must change exactly one field", setOf(name), changed.keys)
            assertEquals(other, changed[name])
        }
    }

    @Test
    fun `unknown names, wrong case and invalid values are refused instead of defaulted`() {
        val base = PiSettings()
        assertNull(SettingsCommand.apply(base, "no_such_setting", "x"))
        assertNull(SettingsCommand.apply(base, "THEME", "dark"))
        assertNull(SettingsCommand.apply(base, "theme", "Dark"))
        assertNull(SettingsCommand.apply(base, "theme", "purple"))
        assertNull(SettingsCommand.apply(base, "theme", ""))
        assertNull(SettingsCommand.apply(base, "show_avatars", "yes"))
        assertNull(SettingsCommand.apply(base, "show_avatars", "1"))
        assertNull(SettingsCommand.apply(base, "font_size", "huge"))
        assertNull(SettingsCommand.apply(base, "language", "fr"))
        assertNull(SettingsCommand.describe(base, "THEME"))
        assertNull(SettingsCommand.valuesOf("no_such_setting"))
    }

    @Test
    fun `the permission tier, credentials, prompts and workspace are not in the vocabulary`() {
        val base = PiSettings()
        val forbidden = listOf(
            "permission_mode",
            "permissionMode",
            "api_key",
            "provider",
            "model",
            "model_id",
            "base_url",
            "chat_system_prompt",
            "system_prompt",
            "working_dir",
            "default_workspace",
            "agent_mode",
            "ai_avatar_name",
            "ai_avatar_image",
        )
        for (name in forbidden) {
            assertNull("$name must not be changeable by the agent", SettingsCommand.valuesOf(name))
            assertNull(SettingsCommand.describe(base, name))
            assertNull(SettingsCommand.apply(base, name, "full-access"))
            assertTrue(name !in SettingsCommand.names)
        }
    }

    @Test
    fun `the snapshot lists every advertised name with its current value`() {
        val settings = PiSettings(
            themeMode = ThemeMode.DARK,
            accentColor = AccentColor.TEAL,
            fontSize = FontSize.XL,
            showAvatars = false,
            openNewOnLaunch = false,
        )
        val values = snapshotValues(settings)

        assertEquals(SettingsCommand.names.toSet(), values.keys)
        assertEquals("dark", values["theme"])
        assertEquals("teal", values["accent"])
        assertEquals("xl", values["font_size"])
        assertEquals("false", values["show_avatars"])
        assertEquals("false", values["open_new_on_launch"])
        for (name in SettingsCommand.names) {
            assertEquals(SettingsCommand.describe(settings, name), values[name])
        }
        assertTrue(SettingsCommand.snapshot(settings).endsWith("\n"))
    }

    @Test
    fun `a settings store writes the snapshot on construction and after every update`() {
        val files = Files.createTempDirectory("settings-command-test").toFile()
        val store = SettingsStore(FakeContext(FakeSharedPreferences(), files))
        val snapshot = File(files, SettingsCommand.SNAPSHOT_FILE)

        assertTrue("the snapshot exists before any change is made", snapshot.isFile)
        val initial = snapshot.readText().trim().lines().associate {
            it.substringBefore('=') to it.substringAfter('=')
        }
        assertEquals("system", initial["theme"])
        assertEquals("true", initial["show_avatars"])

        store.update { it.copy(themeMode = ThemeMode.DARK, showAvatars = false) }

        val updated = snapshot.readText().trim().lines().associate {
            it.substringBefore('=') to it.substringAfter('=')
        }
        assertEquals("dark", updated["theme"])
        assertEquals("false", updated["show_avatars"])
        assertEquals(SettingsCommand.names.toSet(), updated.keys)
    }
}
