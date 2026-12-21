package pi.kit.mob.data

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import pi.kit.mob.locales.Lang
import java.io.File
import java.nio.file.Files

/**
 * The `update()` round trip: what is written is what is published.
 *
 * The two halves name every field separately — the preference write and the
 * [SettingsStore.update] publish call — and one that is written but never
 * published is a control that snaps back off while the file says on. That is how
 * the first switch of this shape shipped: it could not be turned on in place, and
 * the value only reached the snapshot on the next cold start, which reads the
 * file. The sweep below sets every preference field to a non-default value, so an
 * omission fails here instead of on a phone.
 */
class SettingsStoreTest {

    @Test
    fun `update publishes the flag it just wrote`() {
        val store = newStore()

        val updated = store.update { it.copy(openNewOnLaunch = false) }

        assertFalse("the returned snapshot carries the value", updated.openNewOnLaunch)
        assertFalse("the published snapshot carries the value", store.read().openNewOnLaunch)
        assertFalse("observers see the value", store.settings.value.openNewOnLaunch)
    }

    @Test
    fun `a store rebuilt from the same preferences reads the flag back`() {
        val preferences = FakeSharedPreferences()
        val files = tempDir()

        SettingsStore(FakeContext(preferences, files))
            .update { it.copy(openNewOnLaunch = false) }
        val rebuilt = SettingsStore(FakeContext(preferences, files))

        assertFalse(rebuilt.read().openNewOnLaunch)
    }

    @Test
    fun `every preference field survives an update round trip`() {
        val store = newStore()
        val wanted = PiSettings(
            thinkingLevel = "high",
            availableThinkingLevels = listOf("low", "high"),
            availableThinkingLevelsFor = "deepseek-v4-pro",
            defaultWorkspace = "/tmp/work",
            agentMode = AgentMode.CHAT,
            chatWebAccessDefault = ChatWebAccessDefault.LAST,
            lastChatWebAccess = true,
            chatSystemPrompt = "Be brief.\nCurrent time: {{time}}",
            language = Lang.JAPANESE,
            openNewOnLaunch = false,
            themeMode = ThemeMode.DARK,
            accentColor = AccentColor.TEAL,
            fontSize = FontSize.XL,
            launcherIcon = LauncherIcon.DARK,
            permissionMode = PermissionMode.FULL_ACCESS,
            showAvatars = false,
            showHistoryTime = true,
            showMessageTime = false,
            aiAvatarName = "Pi",
            aiAvatarImage = "avatar.png",
            aiAvatarColor = AvatarColor.RED,
            userAvatarName = "Me",
            userAvatarImage = "",
            userAvatarColor = AvatarColor.PURPLE,
        )

        val resolved = store.update { wanted }

        assertEquals(wanted, resolved)
        assertEquals(wanted, store.read())
        assertEquals(wanted, store.settings.value)
    }

    @Test
    fun `the mode and chat prompt survive a store rebuild`() {
        val preferences = FakeSharedPreferences()
        val files = tempDir()

        SettingsStore(FakeContext(preferences, files)).update {
            it.copy(
                agentMode = AgentMode.CHAT,
                chatSystemPrompt = "Talk plainly. Now: {{time}}",
            )
        }
        val rebuilt = SettingsStore(FakeContext(preferences, files))

        assertEquals(AgentMode.CHAT, rebuilt.read().agentMode)
        assertEquals("Talk plainly. Now: {{time}}", rebuilt.read().chatSystemPrompt)
    }

    @Test
    fun `a blank chat prompt is kept as no prompt`() {
        val store = newStore()

        val resolved = store.update { it.copy(chatSystemPrompt = "   ") }

        assertEquals("   ", resolved.chatSystemPrompt)
        assertEquals("   ", store.read().chatSystemPrompt)
    }

    @Test
    fun `the chat web default and its memory survive a store rebuild`() {
        val preferences = FakeSharedPreferences()
        val files = tempDir()

        SettingsStore(FakeContext(preferences, files)).update {
            it.copy(
                chatWebAccessDefault = ChatWebAccessDefault.LAST,
                lastChatWebAccess = true,
            )
        }
        val rebuilt = SettingsStore(FakeContext(preferences, files))

        assertEquals(ChatWebAccessDefault.LAST, rebuilt.read().chatWebAccessDefault)
        assertEquals(true, rebuilt.read().lastChatWebAccess)
    }

    @Test
    fun `a fresh install starts a chat conversation with search off`() {
        val store = newStore()

        assertEquals(ChatWebAccessDefault.OFF, store.read().chatWebAccessDefault)
        assertFalse("nothing has set the last switch yet", store.read().lastChatWebAccess)
    }

    @Test
    fun `a fresh install hides history times and shows message times`() {
        val store = newStore()

        assertFalse("the history list starts without a date on every row", store.read().showHistoryTime)
        assertEquals("a message starts with its time", true, store.read().showMessageTime)
    }

    @Test
    fun `a fresh install follows the accent for both avatars`() {
        val store = newStore()

        assertEquals(AccentColor.DEFAULT, store.read().accentColor)
        assertNull("the agent has not chosen a disc colour", store.read().aiAvatarColor)
        assertNull("the reader has not chosen a disc colour", store.read().userAvatarColor)
        assertEquals(
            "the disc in effect is the accent's",
            AccentColor.DEFAULT.avatar,
            store.read().aiAvatarDisc,
        )
        assertEquals(AccentColor.DEFAULT.avatar, store.read().userAvatarDisc)
    }

    @Test
    fun `a chosen avatar colour stops following a changed accent`() {
        val preferences = FakeSharedPreferences()
        val files = tempDir()
        val store = SettingsStore(FakeContext(preferences, files))

        store.update {
            it.copy(accentColor = AccentColor.PURPLE, aiAvatarColor = AvatarColor.RED)
        }
        val rebuilt = SettingsStore(FakeContext(preferences, files))

        assertEquals(
            "the accent is the reader's choice",
            AccentColor.PURPLE,
            rebuilt.read().accentColor,
        )
        assertEquals("the chosen disc is kept", AvatarColor.RED, rebuilt.read().aiAvatarDisc)
        assertNull("the other avatar still follows", rebuilt.read().userAvatarColor)
        assertEquals(AccentColor.PURPLE.avatar, rebuilt.read().userAvatarDisc)
    }

    @Test
    fun `legacy blue defaults follow the accent after upgrade`() {
        val preferences = FakeSharedPreferences()
        // What the pre-accent build wrote for an untouched install: fromCode(null)
        // returned DEFAULT = BLUE for both speakers, and any settings write persisted it.
        preferences.edit()
            .putString("accent_color", "blue")
            .putString("ai_avatar_color", "blue")
            .putString("user_avatar_color", "blue")
            .apply()
        val files = tempDir()
        val store = SettingsStore(FakeContext(preferences, files))

        assertNull("the legacy agent default is not a pinned colour", store.read().aiAvatarColor)
        assertNull("the legacy reader default is not a pinned colour", store.read().userAvatarColor)
        assertEquals("", preferences.getString("ai_avatar_color", null))
        assertEquals("", preferences.getString("user_avatar_color", null))

        store.update { it.copy(accentColor = AccentColor.AMBER) }
        assertEquals(AccentColor.AMBER.avatar, store.read().aiAvatarDisc)
        assertEquals(AccentColor.AMBER.avatar, store.read().userAvatarDisc)

        val rebuilt = SettingsStore(FakeContext(preferences, files))
        assertNull(rebuilt.read().aiAvatarColor)
        assertNull(rebuilt.read().userAvatarColor)
        assertEquals(AccentColor.AMBER.avatar, rebuilt.read().aiAvatarDisc)
    }

    @Test
    fun `legacy avatar colours other than blue stay pinned`() {
        val preferences = FakeSharedPreferences()
        preferences.edit()
            .putString("ai_avatar_color", "indigo")
            .putString("user_avatar_color", "teal")
            .apply()
        val files = tempDir()
        val store = SettingsStore(FakeContext(preferences, files))

        assertEquals(AvatarColor.INDIGO, store.read().aiAvatarColor)
        assertEquals(AvatarColor.TEAL, store.read().userAvatarColor)
        assertEquals(true, preferences.getBoolean("ai_avatar_color_chosen", false))
        assertEquals(true, preferences.getBoolean("user_avatar_color_chosen", false))

        store.update { it.copy(accentColor = AccentColor.PURPLE) }
        val rebuilt = SettingsStore(FakeContext(preferences, files))
        assertEquals(AvatarColor.INDIGO, rebuilt.read().aiAvatarDisc)
        assertEquals(AvatarColor.TEAL, rebuilt.read().userAvatarDisc)
    }

    @Test
    fun `blue chosen after the upgrade remains pinned on later launches`() {
        val preferences = FakeSharedPreferences()
        val files = tempDir()
        val store = SettingsStore(FakeContext(preferences, files))

        store.update {
            it.copy(
                accentColor = AccentColor.TEAL,
                aiAvatarColor = AvatarColor.BLUE,
                userAvatarColor = AvatarColor.BLUE,
            )
        }
        val rebuilt = SettingsStore(FakeContext(preferences, files))

        assertEquals(true, preferences.getBoolean("ai_avatar_color_chosen", false))
        assertEquals(true, preferences.getBoolean("user_avatar_color_chosen", false))
        assertEquals(AvatarColor.BLUE, rebuilt.read().aiAvatarColor)
        assertEquals(AvatarColor.BLUE, rebuilt.read().userAvatarColor)
        assertEquals(AvatarColor.BLUE, rebuilt.read().aiAvatarDisc)
        assertEquals(AvatarColor.BLUE, rebuilt.read().userAvatarDisc)
    }

    @Test
    fun `reload migrates legacy blue restored from an old backup`() {
        val preferences = FakeSharedPreferences()
        val files = tempDir()
        val store = SettingsStore(FakeContext(preferences, files))
        store.update { it.copy(accentColor = AccentColor.GREEN) }

        preferences.edit()
            .putString("ai_avatar_color", "blue")
            .putString("user_avatar_color", "blue")
            .apply()
        val reloaded = store.reload()

        assertNull(reloaded.aiAvatarColor)
        assertNull(reloaded.userAvatarColor)
        assertEquals(AccentColor.GREEN.avatar, reloaded.aiAvatarDisc)
        assertEquals(AccentColor.GREEN.avatar, reloaded.userAvatarDisc)
        assertEquals("", preferences.getString("ai_avatar_color", null))
        assertEquals("", preferences.getString("user_avatar_color", null))
    }

    @Test
    fun `a fresh install reads 100 per cent, at the size the ladder called 95`() {
        val store = newStore()

        assertEquals(FontSize.M, store.read().fontSize)
        assertEquals("the row prints the fourth step", 100, FontSize.DEFAULT.percent)
        // The property the re-base exists for: what the row calls 100% draws what the
        // ladder's own labels called 95%, so no label had to move.
        assertEquals(
            FontSize.S.scale,
            FontSize.DEFAULT.scale * TEXT_SCALE_BASELINE,
            1e-6f,
        )
    }

    @Test
    fun `the step a retired build rewrote is put back once`() {
        val preferences = FakeSharedPreferences()
        // What an install that ran that build carries: the default rewritten to `xs`,
        // and the mark it left to say it had done so.
        preferences.edit().putString("font_size", "xs").putBoolean("font_size_rebased", true).apply()
        val files = tempDir()

        val corrected = SettingsStore(FakeContext(preferences, files))

        assertEquals("the un-chosen step is undone", FontSize.M, corrected.read().fontSize)
        assertEquals("and written back", "m", preferences.getString("font_size", null))
        assertFalse("the mark is gone", preferences.getBoolean("font_size_rebased", false))

        // And it stays undone: the next read has no mark and a step it must respect.
        preferences.edit().putString("font_size", "xs").apply()
        assertEquals(FontSize.XS, SettingsStore(FakeContext(preferences, files)).read().fontSize)
    }

    @Test
    fun `a step chosen on that build is left alone`() {
        val preferences = FakeSharedPreferences()
        preferences.edit().putString("font_size", "s").putBoolean("font_size_rebased", true).apply()

        val store = SettingsStore(FakeContext(preferences, tempDir()))

        assertEquals(FontSize.S, store.read().fontSize)
        assertEquals("s", preferences.getString("font_size", null))
        assertFalse(preferences.getBoolean("font_size_rebased", false))
    }

    @Test
    fun `a stored text size is read as it is`() {
        val preferences = FakeSharedPreferences()
        preferences.edit().putString("font_size", "l").apply()

        val store = SettingsStore(FakeContext(preferences, tempDir()))

        assertEquals(FontSize.L, store.read().fontSize)
        assertEquals("l", preferences.getString("font_size", null))
    }

    private fun newStore(): SettingsStore =
        SettingsStore(FakeContext(FakeSharedPreferences(), tempDir()))

    private fun tempDir(): File = Files.createTempDirectory("settings-store-test").toFile()
}

/**
 * Only what [SettingsStore] asks of a [Context]: the preference file and the
 * directory the profile document lives in. Everything else on the wrapper is
 * never reached by the store's constructor or `update`.
 */
internal class FakeContext(
    private val preferences: SharedPreferences,
    private val filesDir: File,
) : ContextWrapper(null) {
    override fun getApplicationContext(): Context = this
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = preferences
    override fun getFilesDir(): File = filesDir
}

/**
 * The preference file, in a map — the same shape `BackupArchiveTest` fakes for
 * its own `PreferenceStore`, here for the platform interface so the real
 * `SettingsStore` runs against it unchanged.
 */
internal class FakeSharedPreferences : SharedPreferences {
    private val values = mutableMapOf<String, Any?>()

    override fun getAll(): MutableMap<String, *> = values.toMutableMap()

    override fun getString(key: String?, defValue: String?): String? =
        values[key] as? String ?: defValue

    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        @Suppress("UNCHECKED_CAST")
        (values[key] as? MutableSet<String>) ?: defValues

    override fun getInt(key: String?, defValue: Int): Int = values[key] as? Int ?: defValue

    override fun getLong(key: String?, defValue: Long): Long = values[key] as? Long ?: defValue

    override fun getFloat(key: String?, defValue: Float): Float = values[key] as? Float ?: defValue

    override fun getBoolean(key: String?, defValue: Boolean): Boolean =
        values[key] as? Boolean ?: defValue

    override fun contains(key: String?): Boolean = values.containsKey(key)

    override fun edit(): SharedPreferences.Editor = FakeEditor()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) = Unit

    private inner class FakeEditor : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, Any?>()
        private var clear = false

        override fun putString(key: String?, value: String?): SharedPreferences.Editor =
            put(key, value)

        override fun putStringSet(
            key: String?,
            values: MutableSet<String>?,
        ): SharedPreferences.Editor = put(key, values)

        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = put(key, value)

        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = put(key, value)

        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = put(key, value)

        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor =
            put(key, value)

        override fun remove(key: String?): SharedPreferences.Editor = put(key, REMOVED)

        override fun clear(): SharedPreferences.Editor {
            clear = true
            return this
        }

        override fun commit(): Boolean {
            if (clear) values.clear()
            pending.forEach { (key, value) ->
                if (value === REMOVED) values.remove(key) else values[key] = value
            }
            pending.clear()
            clear = false
            return true
        }

        override fun apply() {
            commit()
        }

        private fun put(key: String?, value: Any?): SharedPreferences.Editor {
            pending[key.orEmpty()] = value
            return this
        }
    }
}

/** Marks a key for removal in [FakeSharedPreferences]' editor. */
private val REMOVED = Any()
