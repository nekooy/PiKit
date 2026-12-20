package pi.kit.mob.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The file hand-off behind `pikit-settings set`.
 *
 * The CLI writes `name=…\nvalue=…` to one request file; the watcher must apply a valid
 * one through the store (moving the snapshot the CLI confirms against), reject an
 * invalid name or value without changing anything, and consume every claimed file so
 * a bad request is not retried forever. The rename path is exercised by putting the
 * file at the same names the production constants use.
 */
class SettingsRequestWatcherTest {

    private class Fixture {
        val files: File = Files.createTempDirectory("settings-watcher-test").toFile()
        val store = SettingsStore(FakeContext(FakeSharedPreferences(), files))
        val watcher = SettingsRequestWatcher(files, store)
        val request = File(files, SettingsCommand.REQUEST_FILE)
        val processing = File(files, SettingsCommand.PROCESSING_FILE)
        val snapshot = File(files, SettingsCommand.SNAPSHOT_FILE)

        fun submit(name: String, value: String) {
            request.writeText("name=$name\nvalue=$value\n")
        }

        fun snapshotValue(name: String): String? =
            snapshot.readText().lineSequence()
                .firstOrNull { it.startsWith("$name=") }
                ?.substringAfter('=')
    }

    @Test
    fun `a valid request changes the store, rewrites the snapshot and consumes the file`() {
        val fixture = Fixture()
        fixture.submit("theme", "dark")

        assertTrue(fixture.watcher.processPending())

        assertEquals(ThemeMode.DARK, fixture.store.read().themeMode)
        assertEquals("dark", fixture.snapshotValue("theme"))
        assertFalse(fixture.request.exists())
        assertFalse(fixture.processing.exists())
        assertFalse("a consumed request is not applied again", fixture.watcher.processPending())
    }

    @Test
    fun `a boolean and an enum can be set in sequence`() {
        val fixture = Fixture()

        fixture.submit("show_avatars", "false")
        assertTrue(fixture.watcher.processPending())
        fixture.submit("accent", "teal")
        assertTrue(fixture.watcher.processPending())

        assertFalse(fixture.store.read().showAvatars)
        assertEquals(AccentColor.TEAL, fixture.store.read().accentColor)
        assertEquals("false", fixture.snapshotValue("show_avatars"))
        assertEquals("teal", fixture.snapshotValue("accent"))
    }

    @Test
    fun `a request for a name or value outside the allow-list changes nothing but is consumed`() {
        val fixture = Fixture()
        fixture.submit("permission_mode", "full-access")

        assertFalse(fixture.watcher.processPending())

        assertEquals(PermissionMode.WORKSPACE_WRITE, fixture.store.read().permissionMode)
        assertNull(fixture.snapshotValue("permission_mode"))
        assertFalse(fixture.request.exists())
        assertFalse(fixture.processing.exists())
    }

    @Test
    fun `an invalid value for an allowed name is refused`() {
        val fixture = Fixture()
        fixture.submit("theme", "purple")

        assertFalse(fixture.watcher.processPending())

        assertEquals(ThemeMode.SYSTEM, fixture.store.read().themeMode)
        assertEquals("system", fixture.snapshotValue("theme"))
        assertFalse(fixture.request.exists())
    }

    @Test
    fun `a missing or malformed request is not a change`() {
        val fixture = Fixture()
        assertFalse(fixture.watcher.processPending())

        fixture.request.writeText("name=theme\n")
        assertFalse(fixture.watcher.processPending())
        assertFalse(fixture.request.exists())

        fixture.request.writeText("")
        assertFalse(fixture.watcher.processPending())
        assertFalse(fixture.request.exists())
    }

    @Test
    fun `a stale processing file does not block the next request`() {
        val fixture = Fixture()
        fixture.processing.writeText("name=theme\nvalue=light\n")
        fixture.submit("theme", "dark")

        assertTrue(fixture.watcher.processPending())

        assertEquals(ThemeMode.DARK, fixture.store.read().themeMode)
        assertFalse(fixture.processing.exists())
    }
}
