package pi.kit.mob.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/**
 * The drawer's folds are a preference that outlives the process.
 *
 * The state class itself is covered by [pi.kit.mob.ui.SessionGroupCollapseTest]; what
 * this pins is the half a fresh launch (or an update) depends on: the set is written on
 * every change, read back by a new store, and an explicit "all open" overwrites what
 * was stored instead of dropping the key a restore's key-by-key merge would preserve.
 */
class SessionGroupCollapseStoreTest {

    private fun newStore(
        preferences: FakeSharedPreferences = FakeSharedPreferences(),
    ): SessionGroupCollapseStore =
        SessionGroupCollapseStore(FakeContext(preferences, tempDir()))

    @Test
    fun `a store with no record starts with every group open`() {
        assertTrue(newStore().collapsed.value.isEmpty())
    }

    @Test
    fun `the folded groups are read back by a store built after a restart`() {
        val preferences = FakeSharedPreferences()
        val first = newStore(preferences)
        first.save(setOf("pinned", "workspace:/home/app", "chat:today"))

        val rebuilt = newStore(preferences)

        assertEquals(
            setOf("pinned", "workspace:/home/app", "chat:today"),
            rebuilt.collapsed.value,
        )
    }

    @Test
    fun `saving replaces the whole set and notifies the flow`() {
        val preferences = FakeSharedPreferences()
        val store = newStore(preferences)
        store.save(setOf("pinned", "workspace:/a"))
        store.save(setOf("workspace:/a"))

        assertEquals(setOf("workspace:/a"), store.collapsed.value)
        assertEquals(setOf("workspace:/a"), newStore(preferences).collapsed.value)
    }

    @Test
    fun `expanding every group writes an explicit empty set`() {
        val preferences = FakeSharedPreferences()
        val store = newStore(preferences)
        store.save(setOf("pinned"))
        store.save(emptySet())

        assertTrue(
            "the key must remain so a restore can overwrite it",
            preferences.contains(SessionGroupCollapseStore.KEY_COLLAPSED),
        )
        assertNotNull(preferences.getStringSet(SessionGroupCollapseStore.KEY_COLLAPSED, null))
        assertTrue(preferences.getStringSet(SessionGroupCollapseStore.KEY_COLLAPSED, null)!!.isEmpty())
        assertTrue(newStore(preferences).collapsed.value.isEmpty())
    }

    @Test
    fun `the stored set is a defensive copy of the caller's set`() {
        val preferences = FakeSharedPreferences()
        val store = newStore(preferences)
        val caller = mutableSetOf("pinned")
        store.save(caller)
        caller += "chat:today"

        assertEquals(setOf("pinned"), store.collapsed.value)
        assertEquals(setOf("pinned"), newStore(preferences).collapsed.value)
    }

    @Test
    fun `reload sees a restored preference file`() {
        val preferences = FakeSharedPreferences()
        val store = newStore(preferences)
        store.save(setOf("pinned"))

        // The restore writes through the shared SharedPreferences instance.
        preferences.edit()
            .putStringSet(SessionGroupCollapseStore.KEY_COLLAPSED, mutableSetOf("workspace:/restored"))
            .apply()
        store.reload()

        assertEquals(setOf("workspace:/restored"), store.collapsed.value)
    }

    @Test
    fun `reload keeps the in-memory value when the key is absent`() {
        val preferences = FakeSharedPreferences()
        val store = newStore(preferences)
        store.save(setOf("pinned"))
        preferences.edit().remove(SessionGroupCollapseStore.KEY_COLLAPSED).apply()

        store.reload()

        assertTrue(store.collapsed.value.isEmpty())
    }

    private fun tempDir() = Files.createTempDirectory("collapse-store-test").toFile()
}
