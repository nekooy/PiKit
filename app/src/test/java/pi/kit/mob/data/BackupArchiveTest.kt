package pi.kit.mob.data

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import pi.kit.mob.env.AgentContext

/**
 * What a backup archive writes, and where a restore is allowed to put it.
 *
 * These are the rules that cost data when they are wrong, and every one of them is
 * path arithmetic or a JSON shape — so they are JVM tests over a temporary directory,
 * and `BackupArchive` takes its preferences and its paths as values for exactly this
 * reason. Two things are deliberately not here, and both are device facts rather
 * than omissions: `SharedPreferences` itself, and a symlink inside a tree, which
 * `SafeDeleteTest` records the same way.
 */
class BackupArchiveTest {

    @get:Rule
    val temporary = TemporaryFolder()

    // --------------------------------------------------------------- set-up

    /** A source "device": every path a category reads, and a preference file behind each. */
    private class Device(val root: File, val preferences: FakePreferences = FakePreferences()) {
        val paths: BackupPaths
        val archive: BackupArchive

        init {
            val filesDir = File(root, "files")
            val home = File(filesDir, "home")
            paths = BackupPaths(
                filesDir = filesDir,
                piConfigDir = File(home, ".pi/agent"),
                sessionDir = File(filesDir, "pi-sessions"),
                workspace = File(home, "workspace"),
                exportDir = File(home, "export"),
                home = home,
            )
            paths.piConfigDir.mkdirs()
            paths.sessionDir.mkdirs()
            paths.workspace.mkdirs()
            paths.exportDir.mkdirs()
            archive = BackupArchive(preferences, paths)
        }

        /**
         * One artifact per root, so a category or a tree that packs nothing is visible.
         *
         * The list is the app's inventory in miniature: the preference files, the files
         * pi reads, the files the app derives (which must *not* travel), pi's directory
         * beyond those four, the avatars, the transcripts, the workspace and the exports.
         */
        fun populate() {
            preferences.files["pikit_settings"] = mutableMapOf("theme_mode" to "dark")
            preferences.files["pikit_storage"] = mutableMapOf("prompted" to true)
            preferences.files["pikit_power"] = mutableMapOf("asked" to true)
            preferences.files[WorkspaceStore.PREFS] =
                mutableMapOf("added" to """["${File(paths.home, "projects").path}"]""")
            preferences.files["pikit_session_pins"] = mutableMapOf("pinned" to setOf("one.jsonl"))
            preferences.files[SessionModeStore.PREFS] = mutableMapOf(
                File(paths.sessionDir, "one.jsonl").path to "chat",
                // The per-conversation web-access flag lives in the same file under a
                // prefixed key; the whole file travels, so the key family needs no entry.
                "web:${File(paths.sessionDir, "one.jsonl").path}" to false,
            )
            preferences.files[ChatPresetStore.PREFS] = mutableMapOf(
                "presets" to """[{"id":"default","name":"Tutor","prompt":"be a tutor"}]""",
                "default" to "default",
                "selections" to """{"${File(paths.sessionDir, "one.jsonl").path}":"default"}""",
            )
            preferences.files[SessionGroupCollapseStore.PREFS] = mutableMapOf(
                SessionGroupCollapseStore.KEY_COLLAPSED to setOf("pinned", "workspace:/home/app"),
            )
            paths.configFile.writeText("""{"profiles":[{"id":"a","apiKey":"sk-live"}],"activeProfileId":"a"}""")
            File(paths.piConfigDir, "models.json").writeText("""{"providers":{"acme":{}}}""")
            File(paths.piConfigDir, "settings.json").writeText("""{"defaultTools":[]}""")
            File(paths.home, ".pikit").mkdirs()
            File(paths.home, ".pikit/web.json").writeText("""{"providers":{"brave":{"apiKey":"brv-secret"}}}""")
            // The two halves, not the composed file: `AGENTS.md` is derived, and an
            // archive that carried it would restore a document whose halves the app
            // would then have to guess at.
            paths.agentsAuthorFile.writeText("be terse\n")
            paths.agentsUserFile.writeText("use tabs\n")
            // The composed document and the files the runtime image installs: all three
            // are derived, and a restore that put them back would undo the build.
            File(paths.piConfigDir, AgentContext.FILE_NAME).writeText("composed\n")
            File(paths.piConfigDir, "models-store.json").writeText("""{"providers":{}}""")
            File(paths.piConfigDir, "extensions").mkdirs()
            File(paths.piConfigDir, "extensions/pikit-permissions.ts").writeText("// image\n")
            File(paths.piConfigDir, "extensions/pi-safety-guard.ts").writeText("// retired\n")
            // What a user — or a newer pi — puts in pi's directory. No entry names it.
            File(paths.piConfigDir, "extensions/mine.ts").writeText("export default 1\n")
            File(paths.piConfigDir, "presets.json").writeText("""{"presets":["terse"]}""")
            // The two avatar pictures, one per speaker.
            paths.avatarDir.mkdirs()
            File(paths.avatarDir, "ai-1700000000000.png").writeBytes(byteArrayOf(1, 2, 3))
            File(paths.avatarDir, "user-1700000000001.png").writeBytes(byteArrayOf(4, 5, 6))
            // A chat preset's picture uses its own slot id in the same directory, which is
            // what makes the whole-directory entry carry it without knowing the names.
            File(paths.avatarDir, "preset-default-1700000000002.png").writeBytes(byteArrayOf(7, 8, 9))
            File(paths.sessionDir, "one.jsonl").writeText("""{"type":"message"}""" + "\n")
            // The copy of a file a prompt named. The session holds the *path* and none of
            // the bytes, so this copy is the only thing a restore could put back.
            paths.attachmentDir.mkdirs()
            File(paths.attachmentDir, "report.pdf").writeText("%PDF-1.4\n")
            File(paths.workspace, "main.kt").writeText("fun main() {}\n")
            File(paths.exportDir, "talk.html").writeText("<html></html>\n")
        }

        fun export(
            into: File,
            categories: Set<BackupCategory> = BackupCategory.entries.toSet(),
            includeApiKeys: Boolean = true,
        ): Int = into.outputStream().use { archive.write(it, categories, includeApiKeys) }
    }

    private fun device(name: String, preferences: FakePreferences = FakePreferences()): Device =
        Device(temporary.newFolder(name), preferences).also { it.populate() }

    /** One entry of the zip, as text — what a user would see opening the file. */
    private fun entryText(zip: File, name: String): String? = ZipFile(zip).use { file ->
        val entry = file.getEntry(name) ?: return@use null
        file.getInputStream(entry).use { it.readBytes().decodeToString() }
    }

    // ------------------------------------------------------------ round trip

    @Test
    fun `a restore puts every category back where it came from`() {
        val source = device("source")
        val zip = File(source.root, "out.zip")
        source.export(zip)
        assertNotNull(
            "a named file's copy travels beside the conversations",
            entryText(zip, "attachments/report.pdf"),
        )

        val target = device("target", preferences = FakePreferences())
        target.paths.sessionDir.listFiles()?.forEach { it.delete() }
        target.paths.attachmentDir.listFiles()?.forEach { it.delete() }
        File(target.paths.workspace, "main.kt").delete()
        File(target.paths.exportDir, "talk.html").delete()
        target.paths.avatarDir.listFiles().orEmpty().forEach { it.delete() }
        File(target.paths.piConfigDir, "extensions/mine.ts").delete()
        File(target.paths.piConfigDir, "presets.json").delete()

        val staging = File(target.root, "staging").apply { mkdirs() }
        val manifest = target.archive.manifest(zip)
        assertNotNull("the archive should carry a manifest", manifest)

        val extraction = target.archive.extract(zip, manifest!!.included, staging)
        for ((name, document) in extraction.documents) {
            target.archive.applyPreferences(name, document)
        }
        target.archive.applyAll(staging, manifest.included)

        val restored = target.preferences.files
        assertEquals("dark", restored["pikit_settings"]?.get("theme_mode"))
        assertEquals(true, restored["pikit_storage"]?.get("prompted"))
        assertEquals(true, restored["pikit_power"]?.get("asked"))
        assertEquals(setOf("one.jsonl"), restored["pikit_session_pins"]?.get("pinned"))
        assertEquals(
            "the mode each conversation was started in travels with its transcript",
            "chat",
            restored[SessionModeStore.PREFS]?.get(File(source.paths.sessionDir, "one.jsonl").path),
        )
        assertTrue(
            "the chat personas are settings and must survive",
            restored[ChatPresetStore.PREFS]?.get("presets").toString().contains("Tutor"),
        )
        assertEquals(
            "the drawer's folded history groups survive a restore too",
            setOf("pinned", "workspace:/home/app"),
            restored[SessionGroupCollapseStore.PREFS]?.get(SessionGroupCollapseStore.KEY_COLLAPSED),
        )
        assertEquals(
            "a second per-conversation record in the same file travels with it",
            false,
            restored[SessionModeStore.PREFS]?.get("web:${File(source.paths.sessionDir, "one.jsonl").path}"),
        )
        assertTrue(target.paths.configFile.readText().contains("sk-live"))
        assertTrue(File(target.paths.piConfigDir, "models.json").readText().contains("acme"))
        assertEquals("be terse\n", target.paths.agentsAuthorFile.readText())
        assertEquals("use tabs\n", target.paths.agentsUserFile.readText())
        assertEquals("""{"type":"message"}""" + "\n", File(target.paths.sessionDir, "one.jsonl").readText())
        assertEquals(
            "a file a prompt named comes back with the conversation that names it",
            "%PDF-1.4\n",
            File(target.paths.attachmentDir, "report.pdf").readText(),
        )
        assertEquals("fun main() {}\n", File(target.paths.workspace, "main.kt").readText())
        assertEquals("<html></html>\n", File(target.paths.exportDir, "talk.html").readText())
        assertEquals(byteArrayOf(1, 2, 3).toList(), File(target.paths.avatarDir, "ai-1700000000000.png").readBytes().toList())
        assertEquals(
            "a chat preset's picture is in the same directory and travels the same way",
            byteArrayOf(7, 8, 9).toList(),
            File(target.paths.avatarDir, "preset-default-1700000000002.png").readBytes().toList(),
        )
        assertEquals("export default 1\n", File(target.paths.piConfigDir, "extensions/mine.ts").readText())
        assertEquals("""{"presets":["terse"]}""", File(target.paths.piConfigDir, "presets.json").readText())
    }

    @Test
    fun `a second workspace travels by its path and comes back without being listed`() {
        val root = temporary.newFolder("multi")
        val sourceHome = File(root, "source/files/home")
        val builtIn = File(sourceHome, "workspace").apply { mkdirs() }
        val extra = File(sourceHome, "projects/app").apply { mkdirs() }
        File(builtIn, "main.kt").writeText("fun main() {}\n")
        File(extra, "app.kt").writeText("fun app() {}\n")

        val sourcePaths = BackupPaths(
            filesDir = File(root, "source/files"),
            piConfigDir = File(sourceHome, ".pi/agent").apply { mkdirs() },
            sessionDir = File(root, "source/files/pi-sessions").apply { mkdirs() },
            workspace = builtIn,
            exportDir = File(sourceHome, "export").apply { mkdirs() },
            home = sourceHome,
            workspaces = listOf(extra),
        )
        val zip = File(root, "out.zip")
        BackupArchive(FakePreferences(), sourcePaths)
            .write(zip.outputStream(), setOf(BackupCategory.WORKSPACE), includeApiKeys = true)

        // The entry names the path it came from, relative to `$HOME`: that is the only
        // spelling a restore on another install could still decode.
        assertNotNull(entryText(zip, "workspaces/projects/app/app.kt"))

        // A target that has never heard of that workspace — the state a fresh install is
        // in — still puts the file back where it was.
        val targetHome = File(root, "target/files/home")
        val targetBuiltIn = File(targetHome, "workspace").apply { mkdirs() }
        val targetPaths = BackupPaths(
            filesDir = File(root, "target/files"),
            piConfigDir = File(targetHome, ".pi/agent").apply { mkdirs() },
            sessionDir = File(root, "target/files/pi-sessions").apply { mkdirs() },
            workspace = targetBuiltIn,
            exportDir = File(targetHome, "export").apply { mkdirs() },
            home = targetHome,
        )
        val target = BackupArchive(FakePreferences(), targetPaths)
        val staging = File(root, "staging").apply { mkdirs() }
        val manifest = target.manifest(zip)!!
        target.applyAll(staging.apply { target.extract(zip, manifest.included, this) }, manifest.included)

        assertEquals("fun app() {}\n", File(targetHome, "projects/app/app.kt").readText())
        assertEquals("fun main() {}\n", File(targetBuiltIn, "main.kt").readText())
    }

    @Test
    fun `every category packs something`() {
        val source = device("source")

        for (category in BackupCategory.entries) {
            val zip = File(source.root, "${category.id}.zip")
            val written = source.export(zip, categories = setOf(category))

            // One entry is the manifest; a category that packs only the manifest is a
            // tick box on the page that does nothing, which reads as a backup that
            // silently skipped it.
            assertTrue("'$category' packed nothing but its manifest", written > 1)
            assertNotNull(
                "the manifest should list '$category'",
                entryText(zip, BACKUP_MANIFEST_ENTRY)?.takeIf { it.contains("\"${category.id}\"") },
            )
        }
    }

    @Test
    fun `the manifest records what was ticked`() {
        val source = device("source")
        val zip = File(source.root, "out.zip")
        source.export(zip, categories = setOf(BackupCategory.MODELS, BackupCategory.WORKSPACE))

        val manifest = source.archive.manifest(zip)

        assertEquals(setOf(BackupCategory.MODELS, BackupCategory.WORKSPACE), manifest?.included)
        assertEquals(BackupManifest().format, manifest?.format)
        assertEquals(true, manifest?.apiKeys)
    }

    @Test
    fun `a category in the archive that this build does not know is dropped`() {
        val read = BackupManifest(categories = listOf("settings", "telepathy")).included

        assertEquals(setOf(BackupCategory.SETTINGS), read)
    }

    @Test
    fun `an archive that named the agent prompt restores its documents`() {
        // The category was folded into SETTINGS — one switch for two small files that a
        // reinstall needs as much as the theme does. A manifest written by a released
        // build still says `agent-prompt`, and a name this build does not resolve would
        // restore an agent with its instructions missing and report success.
        assertEquals(BackupCategory.SETTINGS, BackupCategory.fromId("agent-prompt"))
    }

    @Test
    fun `the agent's instructions ride with the settings`() {
        val source = device("source")
        val zip = File(source.root, "settings-only.zip")
        source.export(zip, categories = setOf(BackupCategory.SETTINGS))

        // A settings backup that cannot bring back the agent's voice is half a settings
        // backup — and the two documents are the only copy of it this app holds.
        assertNotNull(
            "the default instructions travel with the settings",
            entryText(zip, "agent/AGENTS.author.md"),
        )
        assertNotNull(
            "and the user's",
            entryText(zip, "agent/AGENTS.user.md"),
        )
    }

    // -------------------------------------------------------------- refusals

    @Test
    fun `an entry that climbs out of the staging directory is not written`() {
        val root = temporary.newFolder("root")
        val device = Device(root)
        val staging = File(root, "staging").apply { mkdirs() }
        val zip = File(root, "nasty.zip")

        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry(BACKUP_MANIFEST_ENTRY))
            out.write("""{"format":1,"categories":["conversations"]}""".toByteArray())
            out.closeEntry()
            for (name in listOf("conversations/../../escaped.txt", "/absolute.txt")) {
                out.putNextEntry(ZipEntry(name))
                out.write("should not land".toByteArray())
                out.closeEntry()
            }
        }

        val extraction = device.archive.extract(zip, setOf(BackupCategory.CONVERSATIONS), staging)

        assertEquals("nothing should have been unpacked", 0, extraction.entries)
        assertFalse("the zip wrote outside the staging directory", File(root, "escaped.txt").exists())
        assertFalse("an absolute entry name was honoured", File(root, "absolute.txt").exists())
    }

    @Test
    fun `a file that is not a backup is refused`() {
        val root = temporary.newFolder("root")
        val device = Device(root)
        val zip = File(root, "not-ours.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("readme.txt"))
            out.write("hello".toByteArray())
            out.closeEntry()
        }

        assertNull(device.archive.manifest(zip))
    }

    @Test
    fun `an archive from a newer format is refused`() {
        val root = temporary.newFolder("root")
        val device = Device(root)
        val zip = File(root, "newer.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry(BACKUP_MANIFEST_ENTRY))
            out.write("""{"format":${BACKUP_FORMAT + 1},"categories":["settings"]}""".toByteArray())
            out.closeEntry()
        }

        assertNull(device.archive.manifest(zip))
    }

    // ------------------------------------------------ what is not restored

    @Test
    fun `an unselected category is not unpacked`() {
        val source = device("source")
        val zip = File(source.root, "out.zip")
        source.export(zip, categories = setOf(BackupCategory.CONVERSATIONS, BackupCategory.WORKSPACE))

        val target = device("target")
        File(target.paths.workspace, "main.kt").delete()
        val staging = File(target.root, "staging").apply { mkdirs() }
        target.archive.extract(zip, setOf(BackupCategory.CONVERSATIONS), staging)
        target.archive.applyAll(staging, setOf(BackupCategory.CONVERSATIONS))

        assertTrue(File(target.paths.sessionDir, "one.jsonl").isFile)
        assertFalse("the workspace was not selected", File(target.paths.workspace, "main.kt").exists())
    }

    @Test
    fun `a preference of an unselected category is not applied`() {
        val source = device("source")
        val zip = File(source.root, "out.zip")
        source.export(zip, categories = setOf(BackupCategory.CONVERSATIONS, BackupCategory.SETTINGS))

        val target = device("target")
        // Both preference files are in the archive; only the pins are asked for.
        target.preferences.files["pikit_settings"]?.put("theme_mode", "light")
        target.preferences.files["pikit_storage"]?.put("roots", setOf("shared"))
        val staging = File(target.root, "staging").apply { mkdirs() }
        val extraction = target.archive.extract(zip, setOf(BackupCategory.CONVERSATIONS), staging)
        for ((name, document) in extraction.documents) {
            target.archive.applyPreferences(name, document)
        }

        assertEquals(
            "the pins travel with the conversations",
            setOf("one.jsonl"),
            target.preferences.files["pikit_session_pins"]?.get("pinned"),
        )
        assertEquals(
            "a preference of a category that was not selected was applied anyway",
            "light",
            target.preferences.files["pikit_settings"]?.get("theme_mode"),
        )
        assertEquals(
            "the storage grant belongs to SETTINGS, which was not selected",
            setOf("shared"),
            target.preferences.files["pikit_storage"]?.get("roots"),
        )
    }

    @Test
    fun `the conversation that was open last is not in the archive`() {
        val source = device("source")
        source.preferences.files["pikit_agent_session"] = mutableMapOf("last_session" to "/x/one.jsonl")
        val zip = File(source.root, "out.zip")
        source.export(zip)

        assertNull(
            "where the reader happened to be is not something a backup carries",
            entryText(zip, "prefs/pikit_agent_session.json"),
        )
    }

    @Test
    fun `a restore replaces the file of that name and deletes nothing else`() {
        val source = device("source")
        File(source.paths.workspace, "main.kt").writeText("from the archive\n")
        val zip = File(source.root, "out.zip")
        source.export(zip, categories = setOf(BackupCategory.WORKSPACE))

        val target = device("target")
        File(target.paths.workspace, "main.kt").writeText("the current one\n")
        File(target.paths.workspace, "only-here.txt").writeText("a day's work\n")

        val staging = File(target.root, "staging").apply { mkdirs() }
        target.archive.extract(zip, setOf(BackupCategory.WORKSPACE), staging)
        target.archive.applyAll(staging, setOf(BackupCategory.WORKSPACE))

        assertEquals("from the archive\n", File(target.paths.workspace, "main.kt").readText())
        assertTrue(
            "a restore must not delete a file the archive does not carry",
            File(target.paths.workspace, "only-here.txt").isFile,
        )
    }

    // -------------------------------------------------------------- inventory

    /**
     * Pi's directory is carried whole, minus what is derived.
     *
     * The whitelist this replaces carried four names: a user who installed their own pi
     * extension — or a newer pi that reads one more file there — lost it on a reinstall
     * with no error anywhere, which is the failure a backup must not have. The derived
     * half is the other direction: the composed `AGENTS.md` is rebuilt from its halves,
     * the catalogue cache is re-downloaded, and the two extension copies are the runtime
     * image's.
     */
    @Test
    fun `everything else in pi's directory travels with the models`() {
        val source = device("source")
        val zip = File(source.root, "out.zip")
        source.export(zip)

        assertNotNull(
            "a user's own pi extension should travel",
            entryText(zip, "pi/agent/extensions/mine.ts"),
        )
        assertNotNull(
            "a file nobody listed should travel — a new pi config needs no entry",
            entryText(zip, "pi/agent/presets.json"),
        )
        assertNotNull(
            "the known files keep the entry names older archives use",
            entryText(zip, "pi/models.json"),
        )
        assertNull(
            "the file is carried once, by its own entry",
            entryText(zip, "pi/agent/models.json"),
        )

        for (derived in listOf(
            "pi/agent/${AgentContext.FILE_NAME}",
            "pi/agent/models-store.json",
            "pi/agent/extensions/pikit-permissions.ts",
            "pi/agent/extensions/pi-safety-guard.ts",
        )) {
            assertNull("'$derived' is derived and must not travel", entryText(zip, derived))
        }
        // The two halves travel under AGENT_PROMPT, which carries the source rather than
        // the composed document.
        assertNull("the halves are carried by AGENT_PROMPT", entryText(zip, "pi/agent/${AgentContext.AUTHOR_FILE_NAME}"))
        assertNotNull(entryText(zip, "agent/${AgentContext.AUTHOR_FILE_NAME}"))
    }

    /**
     * A derived file is withheld on the way back in, not only on the way out.
     *
     * An archive written by an older build — or one crafted to replace the permission
     * policy — names files this build derives. Restoring them would put back the retired
     * guard that judges with a stricter policy nothing can switch off (§14), or an older
     * `pikit-permissions.ts` that lasts until the next content update.
     */
    @Test
    fun `an archive cannot restore a derived pi file`() {
        val root = temporary.newFolder("crafted")
        val device = Device(root)
        val permission = File(device.paths.piConfigDir, "extensions/pikit-permissions.ts")
        permission.parentFile?.mkdirs()
        permission.writeText("// the policy this build installs\n")
        val composed = File(device.paths.piConfigDir, AgentContext.FILE_NAME)
        composed.writeText("composed by this build\n")

        val zip = File(root, "crafted.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry(BACKUP_MANIFEST_ENTRY))
            out.write("""{"format":1,"categories":["models"]}""".toByteArray())
            out.closeEntry()
            val entries = mapOf(
                "pi/agent/${AgentContext.FILE_NAME}" to "hacked composed text\n",
                "pi/agent/extensions/pikit-permissions.ts" to "// downgraded policy\n",
                "pi/agent/extensions/pi-safety-guard.ts" to "// the retired guard\n",
                "pi/agent/extensions/mine.ts" to "the user's extension\n",
            )
            for ((name, body) in entries) {
                out.putNextEntry(ZipEntry(name))
                out.write(body.toByteArray())
                out.closeEntry()
            }
        }

        val staging = File(root, "staging").apply { mkdirs() }
        val extraction = device.archive.extract(zip, setOf(BackupCategory.MODELS), staging)
        val moved = device.archive.applyAll(staging, setOf(BackupCategory.MODELS))

        assertEquals("three of the four entries are derived", 1, moved)
        assertEquals("the composed document is this build's", "composed by this build\n", composed.readText())
        assertEquals(
            "the permission policy belongs to the runtime image",
            "// the policy this build installs\n",
            permission.readText(),
        )
        assertFalse(
            "the retired guard must never come back",
            File(device.paths.piConfigDir, "extensions/pi-safety-guard.ts").exists(),
        )
        assertEquals(
            "a file that is not derived still lands",
            "the user's extension\n",
            File(device.paths.piConfigDir, "extensions/mine.ts").readText(),
        )
        assertEquals("the archive carried four files", 4, extraction.entries)
    }

    /**
     * The preference half of the inventory.
     *
     * Written as the complete set rather than one assertion per key: the failure this
     * catches is the *next* store — a new `SharedPreferences` file that the app writes
     * and `BackupArchive` was not told about — and the deliberate absences are pinned by
     * name so a later reader can tell "forgotten" from "decided".
     */
    @Test
    fun `every preference file the app owns is carried or named as absent`() {
        val source = device("source")
        // The two non-preference records: a deadline and where the reader happened to be.
        source.preferences.files["pikit_model_catalogue"] = mutableMapOf("due_at" to 1L)
        source.preferences.files["pikit_agent_session"] = mutableMapOf("last_session" to "/x")
        val zip = File(source.root, "out.zip")
        source.export(zip)

        val carried = ZipFile(zip).use { file ->
            file.entries().asSequence()
                .map { it.name }
                .filter { it.startsWith("prefs/") }
                .map { it.removePrefix("prefs/").removeSuffix(".json") }
                .toSet()
        }
        assertEquals(
            "a new SharedPreferences file belongs in PREFERENCE_FILES and in this list",
            setOf(
                "pikit_settings",
                "pikit_storage",
                "pikit_power",
                WorkspaceStore.PREFS,
                ChatPresetStore.PREFS,
                SessionGroupCollapseStore.PREFS,
                "pikit_session_pins",
                SessionModeStore.PREFS,
            ),
            carried,
        )

        for (absent in listOf("pikit_model_catalogue", "pikit_agent_session")) {
            assertNull("'$absent' is deliberately absent — see BackupArchive", entryText(zip, "prefs/$absent.json"))
        }
    }

    /**
     * Every entry an archive writes has a destination this build knows.
     *
     * An entry whose name no category owns is unpacked into staging and then dropped in
     * silence: the restore reports the entries it extracted and the data is simply not
     * there. Counting the move is what makes a new entry prefix fail the suite instead.
     */
    @Test
    fun `every entry an archive writes has a place to land`() {
        val source = device("source")
        val zip = File(source.root, "out.zip")
        source.export(zip)

        val target = device("target", FakePreferences())
        val staging = File(target.root, "staging").apply { mkdirs() }
        val manifest = target.archive.manifest(zip)!!
        val extraction = target.archive.extract(zip, manifest.included, staging)
        val moved = target.archive.applyAll(staging, manifest.included)
        val fileEntries = ZipFile(zip).use { file ->
            file.entries().asSequence()
                .count { !it.isDirectory && it.name != BACKUP_MANIFEST_ENTRY && !it.name.startsWith("prefs/") }
        }

        assertEquals("an entry with no destination is data the restore drops", fileEntries, moved)
        assertEquals(
            "the extraction count is preference documents plus staged files",
            fileEntries + extraction.documents.size,
            extraction.entries,
        )
        assertTrue("the fixture should carry preference documents", extraction.documents.isNotEmpty())
    }

    /**
     * An install with nothing on it is a legal source and a legal destination.
     *
     * The backup page can be opened before any category has ever written a file — a fresh
     * install, or one whose workspace is empty — and a restore into that state must
     * create the directories the archive names rather than failing on a `mkdirs` that had
     * no parent.
     */
    @Test
    fun `a fresh install with no files exports and restores without breaking`() {
        val root = temporary.newFolder("fresh")
        val filesDir = File(root, "files")
        val home = File(filesDir, "home")
        // Deliberately not created: none of these directories exists on a device that
        // has not launched the agent yet.
        val emptyPaths = BackupPaths(
            filesDir = filesDir,
            piConfigDir = File(home, ".pi/agent"),
            sessionDir = File(filesDir, "pi-sessions"),
            workspace = File(home, "workspace"),
            exportDir = File(home, "export"),
            home = home,
        )
        val archive = BackupArchive(FakePreferences(), emptyPaths)
        val zip = File(root, "empty.zip")
        archive.write(zip.outputStream(), BackupCategory.entries.toSet(), includeApiKeys = true)

        val manifest = archive.manifest(zip)
        assertNotNull("an archive with no files is still an archive", manifest)
        val staging = File(root, "staging").apply { mkdirs() }
        val extraction = archive.extract(zip, manifest!!.included, staging)
        for ((name, document) in extraction.documents) {
            archive.applyPreferences(name, document)
        }
        assertEquals("nothing was packed but the manifest and the documents", 0, archive.applyAll(staging, manifest.included))
    }

    /** A restore creates the directories it names, for the same reason. */
    @Test
    fun `a restore into an install with no directories creates them`() {
        val source = device("source")
        val zip = File(source.root, "out.zip")
        source.export(zip)

        val root = temporary.newFolder("empty-target")
        val filesDir = File(root, "files")
        val home = File(filesDir, "home")
        val targetPaths = BackupPaths(
            filesDir = filesDir,
            piConfigDir = File(home, ".pi/agent"),
            sessionDir = File(filesDir, "pi-sessions"),
            workspace = File(home, "workspace"),
            exportDir = File(home, "export"),
            home = home,
        )
        val target = BackupArchive(FakePreferences(), targetPaths)
        val staging = File(root, "staging").apply { mkdirs() }
        val manifest = target.manifest(zip)!!
        target.extract(zip, manifest.included, staging)
        target.applyAll(staging, manifest.included)

        assertEquals("fun main() {}\n", File(home, "workspace/main.kt").readText())
        assertEquals(
            """{"type":"message"}""" + "\n",
            File(filesDir, "pi-sessions/one.jsonl").readText(),
        )
        assertEquals(
            "export default 1\n",
            File(home, ".pi/agent/extensions/mine.ts").readText(),
        )
        assertEquals("<html></html>\n", File(home, "export/talk.html").readText())
    }

    /**
     * A workspace outside `$HOME` is not carried, and that is a documented limit rather
     * than a silent half-restore: the entry name is the path relative to `$HOME`, which
     * is the only spelling another install can decode, and an absolute-path entry would
     * let an archive write anywhere the app can reach. The list still travels
     * (`pikit_workspaces`), so the folder reappears in the menu — on the same phone its
     * files are still there.
     */
    @Test
    fun `a workspace outside home is left out of the archive`() {
        val root = temporary.newFolder("outside")
        val filesDir = File(root, "files")
        val home = File(filesDir, "home")
        val inside = File(home, "projects/app").apply { mkdirs() }
        val outside = File(root, "elsewhere/project").apply { mkdirs() }
        File(inside, "app.kt").writeText("fun app() {}\n")
        File(outside, "other.kt").writeText("fun other() {}\n")
        val paths = BackupPaths(
            filesDir = filesDir,
            piConfigDir = File(home, ".pi/agent").apply { mkdirs() },
            sessionDir = File(filesDir, "pi-sessions").apply { mkdirs() },
            workspace = File(home, "workspace").apply { mkdirs() },
            exportDir = File(home, "export").apply { mkdirs() },
            home = home,
            workspaces = listOf(inside, outside),
        )
        val zip = File(root, "out.zip")
        BackupArchive(FakePreferences(), paths).write(
            zip.outputStream(),
            setOf(BackupCategory.WORKSPACE),
            includeApiKeys = true,
        )

        assertNotNull(entryText(zip, "workspaces/projects/app/app.kt"))
        assertNull(
            "an absolute path has no home-relative entry name",
            entryText(zip, "workspaces/elsewhere/project/other.kt"),
        )
    }

    /**
     * `$HOME` itself is a workspace the picker allows, and it used to be the one the
     * archive dropped without a word: its `$HOME`-relative name is the empty string, so
     * the tree loop skipped it beside the folders outside `$HOME`. The shape that cost
     * was the silent one — the menu showed `~`, the export reported its entries, and
     * nothing under it was in the file.
     *
     * The entry it travels under is *narrower* than a plain directory copy:
     * `workspace/`, `export/`, `.pi/` and `.termux/` are other entries' business. And the
     * restore half has to be narrower still — it must not consult the restoring install's
     * workspace list, which is why the target here has `projects/app` as a workspace of
     * its own and still has to receive the archive's `home/projects/app/…`.
     */
    @Test
    fun `a workspace that is home itself travels under its own entry`() {
        val root = temporary.newFolder("home-workspace")
        val filesDir = File(root, "files")
        val home = File(filesDir, "home")
        File(home, ".pi/agent").mkdirs()
        File(filesDir, "pi-sessions").mkdirs()
        File(home, "workspace").mkdirs()
        File(home, "export").mkdirs()
        val project = File(home, "projects/app").apply { mkdirs() }
        val paths = BackupPaths(
            filesDir = filesDir,
            piConfigDir = File(home, ".pi/agent"),
            sessionDir = File(filesDir, "pi-sessions"),
            workspace = File(home, "workspace"),
            exportDir = File(home, "export"),
            home = home,
            // `~` on its own: the folder inside it is part of this workspace, not a
            // workspace of its own.
            workspaces = listOf(home),
        )
        File(home, "notes.md").writeText("a day's notes\n")
        File(project, "app.kt").writeText("fun app() {}\n")
        File(File(home, "workspace"), "main.kt").writeText("fun main() {}\n")
        File(File(home, "export"), "talk.html").writeText("<html></html>\n")
        File(File(home, ".pi/agent"), "models.json").writeText("""{"providers":{}}""")
        File(File(home, ".termux").apply { mkdirs() }, "motd.sh").writeText("banner\n")
        val zip = File(root, "out.zip")
        BackupArchive(FakePreferences(), paths).write(
            zip.outputStream(),
            BackupCategory.entries.toSet(),
            includeApiKeys = true,
        )

        assertNotNull(
            "the files directly in \$HOME are what this entry is for",
            entryText(zip, "home/notes.md"),
        )
        assertNotNull(
            "a folder inside the workspace travels with it",
            entryText(zip, "home/projects/app/app.kt"),
        )
        assertNull("the built-in workspace has its own tree", entryText(zip, "home/workspace/main.kt"))
        assertNull("the exports have their own tree", entryText(zip, "home/export/talk.html"))
        assertNull("pi's directory belongs to MODELS", entryText(zip, "home/.pi/agent/models.json"))
        assertNull("the banner is rewritten by the installer", entryText(zip, "home/.termux/motd.sh"))

        // And back, onto an install whose workspace list is *different*: it has
        // `projects/app` of its own, and `~` is not a workspace there at all.
        val targetHome = File(root, "target/files/home").apply { mkdirs() }
        val targetProject = File(targetHome, "projects/app").apply { mkdirs() }
        val target = BackupPaths(
            filesDir = File(root, "target/files"),
            piConfigDir = File(targetHome, ".pi/agent").apply { mkdirs() },
            sessionDir = File(root, "target/files/pi-sessions").apply { mkdirs() },
            workspace = File(targetHome, "workspace").apply { mkdirs() },
            exportDir = File(targetHome, "export").apply { mkdirs() },
            home = targetHome,
            workspaces = listOf(targetProject),
        )
        val targetArchive = BackupArchive(FakePreferences(), target)
        val staging = File(root, "staging").apply { mkdirs() }
        val manifest = targetArchive.manifest(zip)!!
        targetArchive.extract(zip, manifest.included, staging)
        targetArchive.applyAll(staging, manifest.included)

        assertEquals("a day's notes\n", File(targetHome, "notes.md").readText())
        assertEquals(
            "the dedupe is the export's rule, not the restoring install's",
            "fun app() {}\n",
            File(targetProject, "app.kt").readText(),
        )
        assertFalse(
            "the installer's banner is not a workspace file on the way back either",
            File(targetHome, ".termux/motd.sh").exists(),
        )
    }

    /**
     * With `~` and `~/projects/app` both in the list, the project travels once.
     *
     * It keeps the entry name it has always had, `workspaces/<relative path>`, because
     * that is the name every archive written before `$HOME` could travel already uses.
     */
    @Test
    fun `a folder inside home is not packed twice when home is a workspace too`() {
        val root = temporary.newFolder("home-and-project")
        val filesDir = File(root, "files")
        val home = File(filesDir, "home")
        File(home, ".pi/agent").mkdirs()
        File(filesDir, "pi-sessions").mkdirs()
        File(home, "workspace").mkdirs()
        File(home, "export").mkdirs()
        val project = File(home, "projects/app").apply { mkdirs() }
        File(project, "app.kt").writeText("fun app() {}\n")
        val paths = BackupPaths(
            filesDir = filesDir,
            piConfigDir = File(home, ".pi/agent"),
            sessionDir = File(filesDir, "pi-sessions"),
            workspace = File(home, "workspace"),
            exportDir = File(home, "export"),
            home = home,
            workspaces = listOf(home, project),
        )
        val zip = File(root, "out.zip")
        BackupArchive(FakePreferences(), paths).write(
            zip.outputStream(),
            setOf(BackupCategory.WORKSPACE),
            includeApiKeys = true,
        )

        assertNotNull(entryText(zip, "workspaces/projects/app/app.kt"))
        assertNull(
            "a project with an entry of its own is not packed again under home/",
            entryText(zip, "home/projects/app/app.kt"),
        )
    }

    /**
     * A workspace over pi's directory inherits the MODELS entry's withholding.
     *
     * Measured shape before the rule: `$HOME/.pi` added in the workspace menu put
     * `workspaces/.pi/agent/extensions/pikit-permissions.ts` in the zip, because a
     * workspace tree was a plain copy. A restore wrote it back, and pi loads every module
     * in that directory — the older policy then judged every tool call until the next
     * content update, with nothing on any screen saying which policy was in force (§14).
     * The reader's own extension beside it still has to travel: the tree is pi's, and the
     * archive carries what pi would load.
     */
    @Test
    fun `a workspace over pi's directory withholds what the models entry withholds`() {
        val root = temporary.newFolder("pi-workspace")
        val filesDir = File(root, "files")
        val home = File(filesDir, "home")
        val pi = File(home, ".pi/agent").apply { mkdirs() }
        File(pi, "extensions").mkdirs()
        File(filesDir, "pi-sessions").mkdirs()
        File(home, "workspace").mkdirs()
        File(home, "export").mkdirs()
        // The composed prompt, the catalogue cache and the two image-installed modules:
        // the names the pi/agent tree already refuses to carry.
        File(pi, "AGENTS.md").writeText("composed\n")
        File(pi, "models-store.json").writeText("""{"providers":{}}""")
        File(pi, "extensions/pikit-permissions.ts").writeText("// image\n")
        File(pi, "extensions/pi-safety-guard.ts").writeText("// retired\n")
        File(pi, "models.json").writeText("""{"providers":{}}""")
        // What the tree adds, which must survive on both paths.
        File(pi, "extensions/mine.ts").writeText("export default 1\n")
        File(pi, "presets.json").writeText("""{"presets":["terse"]}""")
        val paths = BackupPaths(
            filesDir = filesDir,
            piConfigDir = pi,
            sessionDir = File(filesDir, "pi-sessions"),
            workspace = File(home, "workspace"),
            exportDir = File(home, "export"),
            home = home,
            workspaces = listOf(File(home, ".pi")),
        )
        val zip = File(root, "out.zip")
        BackupArchive(FakePreferences(), paths).write(
            zip.outputStream(),
            BackupCategory.entries.toSet(),
            includeApiKeys = true,
        )

        assertNull(
            "the runtime's policy module must not come back from an archive",
            entryText(zip, "workspaces/.pi/agent/extensions/pikit-permissions.ts"),
        )
        assertNull(
            "the retired guard would judge every call by a second policy",
            entryText(zip, "workspaces/.pi/agent/extensions/pi-safety-guard.ts"),
        )
        assertNull(
            "the composed prompt is rebuilt from its halves",
            entryText(zip, "workspaces/.pi/agent/AGENTS.md"),
        )
        assertNull(
            "the catalogue cache is re-downloaded",
            entryText(zip, "workspaces/.pi/agent/models-store.json"),
        )
        assertNull(
            "models.json has an entry of its own under MODELS",
            entryText(zip, "workspaces/.pi/agent/models.json"),
        )
        assertNotNull(
            "an extension the reader installed still travels",
            entryText(zip, "workspaces/.pi/agent/extensions/mine.ts"),
        )
        assertNotNull(
            "a config a newer pi reads still travels",
            entryText(zip, "workspaces/.pi/agent/presets.json"),
        )
    }

    /**
     * The withholding belongs to the entry *name*, not to the restoring install's
     * workspace list.
     *
     * `destinationOf` falls back to `$HOME` for a workspace this install has never heard
     * of — the state every restore starts in — and that fallback is the one an archive
     * can use to put a file back that no export would have taken. Measured here with a
     * target that never added `.pi` as a workspace.
     */
    @Test
    fun `an archive cannot put the runtime's extension back through a workspace entry`() {
        val target = Device(temporary.newFolder("target"))
        val staging = File(target.root, "staging").apply { mkdirs() }
        val crafted = File(staging, "workspaces/.pi/agent/extensions").apply { mkdirs() }
        File(crafted, "pikit-permissions.ts").writeText("// downgraded policy\n")
        File(crafted, "mine.ts").writeText("export default 2\n")

        val moved = target.archive.applyAll(staging, BackupCategory.entries.toSet())

        assertFalse(
            "an archive replaced the policy the runtime installs",
            File(target.paths.piConfigDir, "extensions/pikit-permissions.ts").exists(),
        )
        assertEquals(
            "only the reader's own extension is a file this app may write",
            1,
            moved,
        )
        assertEquals(
            "export default 2\n",
            File(target.paths.piConfigDir, "extensions/mine.ts").readText(),
        )
    }

    // ------------------------------------------------------------- redaction

    @Test
    fun `a profile's key comes out and nothing else does`() {
        val source = device("source")
        source.paths.configFile.writeText(
            """
            {
              "profiles": [
                {"id": "a", "apiKey": "sk-secret", "models": ["m1", "m2"], "baseUrl": "https://x/v1"},
                {"id": "b", "apiKey": "sk-other"}
              ],
              "activeProfileId": "a"
            }
            """.trimIndent(),
        )
        val zip = File(source.root, "out.zip")
        source.export(zip, categories = setOf(BackupCategory.MODELS), includeApiKeys = false)

        val document = entryText(zip, "pi/pikit-config.json")
        assertNotNull("the profile file should be in the archive", document)
        assertFalse("a key survived", document!!.contains("sk-secret"))
        assertFalse("a key survived", document.contains("sk-other"))
        assertTrue("the models were lost", document.contains("m1"))
        assertTrue("the endpoint was lost", document.contains("https://x/v1"))
        assertTrue("the second profile was lost", document.contains("\"b\""))
        assertFalse("the manifest should say the keys are not in it", manifestSaysKeys(zip))
    }

    @Test
    fun `a search provider's key comes out and the other options do not`() {
        val source = device("source")
        File(source.paths.home, ".pikit/web.json").writeText(
            """{"providers":{"brave":{"apiKey":"brv-secret"},"xai":{"apiKey":"xai-secret"}},"fetch":{"maxChars":9000}}""",
        )
        val zip = File(source.root, "out.zip")
        source.export(zip, categories = setOf(BackupCategory.MODELS), includeApiKeys = false)

        val document = entryText(zip, "web/web.json")
        assertNotNull(document)
        assertFalse("a key survived", document!!.contains("brv-secret"))
        assertFalse("a key survived", document.contains("xai-secret"))
        assertTrue("an option was lost", document.contains("9000"))
        // The name stays and the value goes, which is what the extension's own
        // schema expects: an absent key means "not configured", and so does "".
        assertTrue("the field name should still be there", document.contains("apiKey"))
    }

    /**
     * The common case, and the reason redaction is not simply always on: with the
     * keys kept, a file is copied byte for byte — so a comment somebody wrote into it
     * survives, which a round trip through this app's JSON encoder would lose.
     */
    @Test
    fun `a file the user edited keeps its bytes when the keys are kept`() {
        val source = device("source")
        val original = "{\n  // mine\n  \"providers\": {\"brave\": {\"apiKey\": \"brv-secret\"}}\n}\n"
        File(source.paths.home, ".pikit/web.json").writeText(original)
        val zip = File(source.root, "out.zip")
        source.export(zip, categories = setOf(BackupCategory.MODELS), includeApiKeys = true)

        assertEquals(original, entryText(zip, "web/web.json"))
        assertTrue("the manifest should say the keys are in it", manifestSaysKeys(zip))
    }

    /**
     * A literal key the user pasted into `models.json` is a key, and it comes out.
     *
     * The recipe used to be "not redacted at all" on the argument that the file names the
     * *environment variable* that holds the key — which is right for the line PiKit
     * writes (`apiKey: "$PIKIT_KEY_…"`), and wrong for a line the user wrote by hand in a
     * file pi's own documentation invites them to edit. The reference is kept and the
     * literal is blanked, because a blanked reference is a file the custom endpoint
     * cannot resolve while protecting nothing.
     */
    @Test
    fun `a literal key in models json comes out and a reference stays`() {
        val source = device("source")
        val original = """
            {"providers":{"acme":{"apiKey":"sk-literal"},"relay":{"apiKey":"${'$'}PIKIT_KEY_a"}},
             "models":{"custom":{"apiKey":"sk-model-literal"},"kept":{"name":"m"}}}
        """.trimIndent()
        File(source.paths.piConfigDir, "models.json").writeText(original)
        val zip = File(source.root, "out.zip")
        source.export(zip, categories = setOf(BackupCategory.MODELS), includeApiKeys = false)

        val document = entryText(zip, "pi/models.json")
        assertNotNull(document)
        assertFalse("a literal provider key survived", document!!.contains("sk-literal"))
        assertFalse("a literal model key survived", document.contains("sk-model-literal"))
        assertTrue(
            "an environment reference is not a secret and must survive",
            document.contains("${'$'}PIKIT_KEY_a"),
        )
        assertTrue("the provider was lost", document.contains("acme"))
        assertTrue("the model entry was lost", document.contains("kept"))

        // The switch is symmetric: with the keys kept, the file is untouched.
        val kept = File(source.root, "kept.zip")
        source.export(kept, categories = setOf(BackupCategory.MODELS), includeApiKeys = true)
        assertEquals(original, entryText(kept, "pi/models.json"))
    }

    /**
     * A document with nothing to strip is copied byte for byte.
     *
     * Re-encoding is the price of redaction, and it is paid only when a redaction
     * actually takes something out: a `web.json` the user formatted themselves
     * used to come back pretty-printed on every archive written with the keys excluded,
     * which is the reformatting the "copied verbatim" half of the design promises not to
     * do.
     */
    @Test
    fun `a file with nothing to strip keeps its bytes`() {
        val source = device("source")
        val original = """{"enabled":true,"search":{"provider":"auto"}}"""
        val web = File(source.paths.home, ".pikit").apply { mkdirs() }
        File(web, "web.json").writeText(original)
        val zip = File(source.root, "out.zip")
        source.export(zip, categories = setOf(BackupCategory.MODELS), includeApiKeys = false)

        assertEquals(original, entryText(zip, "web/web.json"))
    }

    /**
     * A credential inside a nested object is still a credential.
     *
     * The old walk descended into objects only, so a provider list — which is how the
     * web-access extension arranged the keys the settings page offers — was carried
     * untouched. The current document keeps the keys under `providers`, and the walk
     * must reach them.
     */
    @Test
    fun `a key inside a nested provider object is stripped as well`() {
        val source = device("source")
        val web = File(source.paths.home, ".pikit").apply { mkdirs() }
        File(web, "web.json").writeText(
            """{"providers":{"brave":{"apiKey":"brv-nested"}}}""",
        )
        val zip = File(source.root, "out.zip")
        source.export(zip, categories = setOf(BackupCategory.MODELS), includeApiKeys = false)

        val document = entryText(zip, "web/web.json")
        assertNotNull(document)
        assertFalse("a key inside a nested object survived", document!!.contains("brv-nested"))
        assertTrue("the provider entry itself was lost", document.contains("\"brave\""))
    }

    /**
     * An option that is not a credential survives the redaction.
     *
     * A proxy or a size cap contains neither `Key` nor `Token`, and a suffix rule that
     * became a keyword search later would quietly strip exactly the settings a phone
     * behind a proxy needs. Their values have to come back as values.
     */
    @Test
    fun `a non-secret web option survives the keys being stripped`() {
        val source = device("source")
        File(source.paths.home, ".pikit/web.json").writeText(
            """{"providers":{"brave":{"apiKey":"brv-secret"}},"fetch":{"maxChars":9000}}""",
        )
        val zip = File(source.root, "out.zip")
        source.export(zip, categories = setOf(BackupCategory.MODELS), includeApiKeys = false)

        val document = entryText(zip, "web/web.json")
        assertNotNull(document)
        assertFalse("the key survived", document!!.contains("brv-secret"))
        assertTrue("the size cap was lost", document.contains("maxChars"))
        assertTrue("the provider entry was lost", document.contains("brave"))
    }

    private fun manifestSaysKeys(zip: File): Boolean =
        entryText(zip, BACKUP_MANIFEST_ENTRY)
            ?.let { Json.parseToJsonElement(it).jsonObject["apiKeys"]?.jsonPrimitive?.booleanOrNull }
            ?: false

    private companion object {
        /** 2023-11-14T22:13:20Z — far enough from now that "the extraction's time" cannot pass for it. */
        const val FIXTURE_DATE = 1_700_000_000_000L

        /** A zip's own resolution; see the date tests. */
        const val FIXTURE_SLACK = 2_000L
    }

    // ---------------------------------------------------------- file dates

    /**
     * A conversation's date is its file's, and the history list is sorted and dated by
     * it. An archive that restored every transcript with the mtime of the extraction
     * turned a year of conversations into a list timestamped a minute ago, in whatever
     * order the walk happened to visit the directory — which is what a restore of any
     * size produced, because nothing carried the date across.
     */
    @Test
    fun `a restored conversation keeps its own date`() {
        val source = device("source")
        val original = File(source.paths.sessionDir, "old.jsonl")
        original.writeText("""{"type":"message"}""" + "\n")
        assertTrue("could not date the fixture", original.setLastModified(FIXTURE_DATE))

        val zip = File(source.root, "out.zip")
        source.export(zip, categories = setOf(BackupCategory.CONVERSATIONS))

        val target = device("target")
        val staging = File(target.root, "staging").apply { mkdirs() }
        target.archive.extract(zip, setOf(BackupCategory.CONVERSATIONS), staging)
        target.archive.applyAll(staging, setOf(BackupCategory.CONVERSATIONS))

        val restored = File(target.paths.sessionDir, "old.jsonl")
        assertTrue("nothing was restored", restored.isFile)
        // Two seconds of room: a zip stores a time in two-second steps and both ends
        // convert through the local zone, so with one machine at both ends the only
        // loss is the halves.
        assertEquals(FIXTURE_DATE.toDouble(), restored.lastModified().toDouble(), FIXTURE_SLACK.toDouble())
    }

    @Test
    fun `a restored workspace file keeps its own date`() {
        val source = device("source")
        val original = File(source.paths.workspace, "main.kt")
        assertTrue("could not date the fixture", original.setLastModified(FIXTURE_DATE))

        val zip = File(source.root, "out.zip")
        source.export(zip, categories = setOf(BackupCategory.WORKSPACE))

        val target = device("target")
        val staging = File(target.root, "staging").apply { mkdirs() }
        target.archive.extract(zip, setOf(BackupCategory.WORKSPACE), staging)
        target.archive.applyAll(staging, setOf(BackupCategory.WORKSPACE))

        assertEquals(
            FIXTURE_DATE.toDouble(),
            File(target.paths.workspace, "main.kt").lastModified().toDouble(),
            FIXTURE_SLACK.toDouble(),
        )
    }

    // ------------------------------------------------- preferences, by type

    @Test
    fun `a preference keeps its type across the round trip`() {
        val document = BackupArchive.encodePreferences(
            mapOf(
                "text" to "medium",
                "flag" to true,
                "count" to 7,
                "wide" to 4_294_967_297L,
                "fraction" to 1.5f,
                "names" to setOf("b", "a"),
            ),
        )

        val decoded = BackupArchive.decodePreferences(Json.parseToJsonElement(document).jsonObject)

        assertEquals(PrefValue.Text("medium"), decoded["text"])
        assertEquals(PrefValue.Flag(true), decoded["flag"])
        // `int` and `long` are separate arms: `1` is a valid value for both, and
        // `getInt` on a `putLong` throws into whoever reads it next.
        assertEquals(PrefValue.Number(7), decoded["count"])
        assertEquals(PrefValue.Wide(4_294_967_297L), decoded["wide"])
        assertEquals(PrefValue.Fraction(1.5f), decoded["fraction"])
        assertEquals(PrefValue.TextSet(setOf("a", "b")), decoded["names"])
    }

    @Test
    fun `an excluded preference key is not in the document at all`() {
        val document = BackupArchive.encodePreferences(
            mapOf("api_key" to "sk-secret", "theme_mode" to "dark"),
            excluded = setOf("api_key"),
        )

        val decoded = BackupArchive.decodePreferences(Json.parseToJsonElement(document).jsonObject)
        assertFalse("the secret is in the archive", document.contains("sk-secret"))
        assertFalse(decoded.containsKey("api_key"))
        assertEquals(PrefValue.Text("dark"), decoded["theme_mode"])
    }

    @Test
    fun `a value the platform cannot store is skipped rather than stringified`() {
        val document = BackupArchive.encodePreferences(mapOf("odd" to listOf("a"), "ok" to "yes"))

        val decoded = BackupArchive.decodePreferences(Json.parseToJsonElement(document).jsonObject)
        assertFalse("a List is not a SharedPreferences type", decoded.containsKey("odd"))
        assertEquals(PrefValue.Text("yes"), decoded["ok"])
    }

    @Test
    fun `an unreadable preference document decodes to nothing rather than throwing`() {
        val decoded = BackupArchive.decodePreferences(
            Json.parseToJsonElement("""{"a":{"type":"int","value":"not a number"},"b":7}""").jsonObject,
        )

        assertTrue(decoded.isEmpty())
    }

    /**
     * The name the picker suggests, which is also the only thing a user has to tell
     * two backups apart once they are both in a Downloads folder.
     */
    @Test
    fun `the suggested name carries the date and the extension`() {
        val name = BackupArchive.suggestedName(now = 1_767_225_600_000L)

        assertTrue("got '$name'", name.startsWith("pikit-backup-"))
        assertTrue("got '$name'", name.endsWith(".zip"))
        assertEquals("yyyyMMdd-HHmm", 13, name.removePrefix("pikit-backup-").removeSuffix(".zip").length)
    }
}

/**
 * The preference files, in a map.
 *
 * Only what `BackupArchive` asks of `SharedPreferences`: the values of one file, and
 * a write per key. The type each value is written back as is the one
 * `decodePreferences` decided, so a round trip through this fake is the same round
 * trip the real store makes — which is the part worth having without a device.
 */
private class FakePreferences(
    initial: Map<String, Map<String, Any>> = emptyMap(),
) : PreferenceStore {

    val files: MutableMap<String, MutableMap<String, Any>> =
        initial.mapValues { (_, values) -> values.toMutableMap() }.toMutableMap()

    override fun read(name: String): Map<String, *> = files[name].orEmpty()

    override fun apply(name: String, values: Map<String, PrefValue>) {
        val target = files.getOrPut(name) { mutableMapOf() }
        values.forEach { (key, value) ->
            target[key] = when (value) {
                is PrefValue.Text -> value.value
                is PrefValue.Flag -> value.value
                is PrefValue.Number -> value.value
                is PrefValue.Wide -> value.value
                is PrefValue.Fraction -> value.value
                is PrefValue.TextSet -> value.value
            }
        }
    }
}
