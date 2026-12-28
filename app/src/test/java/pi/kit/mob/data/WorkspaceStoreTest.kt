package pi.kit.mob.data

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNoException
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import pi.kit.mob.env.TermuxEnv

private const val ADDED_KEY = "added"
private const val DEFAULT_WORKSPACE_KEY = "working_dir"

/**
 * One directory has many names: `~/storage/shared` is a link to `/storage/emulated/0`,
 * and a path with a `..` in it is the same directory again. The workspace list has to
 * count by the directory, not by the spelling — a duplicate row is the visible half of
 * the same mistake in `add`, `remove`, `default` and the drawer's group lookup.
 */
class WorkspaceStoreTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var filesDir: File
    private lateinit var context: WorkspaceContext
    private lateinit var env: TermuxEnv

    private class WorkspaceContext(
        val preferences: SharedPreferences,
        private val files: File,
    ) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = preferences
        override fun getFilesDir(): File = files
        override fun getPackageName(): String = "pi.kit.mob"
    }

    private fun newEnv(context: Context): TermuxEnv {
        val constructor = TermuxEnv::class.java.declaredConstructors.first { it.parameterCount == 1 }
        constructor.isAccessible = true
        return constructor.newInstance(context) as TermuxEnv
    }

    private fun setUp(): File {
        filesDir = temporary.newFolder("files")
        File(filesDir, "home/workspace").mkdirs()
        context = WorkspaceContext(FakeSharedPreferences(), filesDir)
        env = newEnv(context)
        return File(temporary.root, "storage/emulated/0/同步文件夹/obs 笔记").apply { mkdirs() }
    }

    /** A second spelling of [target]'s directory that resolves without a link. */
    private fun traversal(target: File): String = File(target, "../${target.name}").absolutePath

    private fun putAdded(vararg paths: String) {
        val json = buildJsonArray { paths.forEach { add(JsonPrimitive(it)) } }.toString()
        context.preferences.edit().putString(ADDED_KEY, json).apply()
    }

    private fun addedPaths(): List<String> {
        val raw = context.preferences.getString(ADDED_KEY, null) ?: return emptyList()
        return Json.parseToJsonElement(raw).jsonArray.map { it.jsonPrimitive.content }
    }

    private fun symlink(link: File, target: File): Boolean = try {
        Files.createSymbolicLink(link.toPath(), target.toPath())
        true
    } catch (failure: Exception) {
        false
    }

    @Test
    fun `sameDirectory sees a link as the directory it points at`() {
        val target = setUp()
        val link = File(filesDir, "home/storage/shared")
        link.parentFile?.mkdirs()
        if (!symlink(link, target)) {
            assumeNoException("no symlink support", AssertionError(link.path))
            return
        }
        assertTrue(sameDirectory(link.absolutePath, target.absolutePath))
    }

    @Test
    fun `sameDirectory sees a traversal spelling as the same directory`() {
        val target = setUp()
        assertTrue(sameDirectory(traversal(target), target.absolutePath))
        assertFalse(sameDirectory(target.absolutePath, File(filesDir, "home").absolutePath))
    }

    @Test
    fun `list keeps one workspace when the preference has two spellings`() {
        val target = setUp()
        val spelling = traversal(target)
        putAdded(spelling, target.absolutePath)

        val all = WorkspaceStore.list(context, env)

        assertEquals(listOf(env.workspacePath, spelling), all.map { it.path })
        assertEquals("obs 笔记", all.last().label)
    }

    @Test
    fun `add answers DUPLICATE for another spelling of a workspace already in the list`() {
        val target = setUp()
        val spelling = traversal(target)
        assertTrue(WorkspaceStore.add(context, env, target.absolutePath).isSuccess)

        val again = WorkspaceStore.add(context, env, spelling)

        val reason = (again.exceptionOrNull() as? RefusedWorkspace)?.reason
        assertEquals(WorkspaceRefusal.DUPLICATE, reason)
        assertEquals(listOf(env.workspacePath, target.absolutePath), WorkspaceStore.list(context, env).map { it.path })
    }

    @Test
    fun `remove drops every spelling of the same directory`() {
        val target = setUp()
        val spelling = traversal(target)
        putAdded(target.absolutePath, spelling)

        assertTrue(WorkspaceStore.remove(context, env, spelling))

        assertEquals(listOf(env.workspacePath), WorkspaceStore.list(context, env).map { it.path })
        assertTrue(addedPaths().isEmpty())
    }

    @Test
    fun `default and resolve compare directory identity, not spelling`() {
        val target = setUp()
        val spelling = traversal(target)
        putAdded(target.absolutePath)
        context.preferences.edit().putString(DEFAULT_WORKSPACE_KEY, spelling).apply()

        assertEquals(target.absolutePath, WorkspaceStore.default(context, env).path)
        assertEquals(target.absolutePath, WorkspaceStore.resolve(context, env, spelling).path)
        assertNotNull(WorkspaceStore.find(context, env, spelling))
    }
}
