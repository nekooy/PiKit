/*
 * The Files tab: a file manager rooted in the conversation's workspace.
 *
 * ## What this page is, and what it deliberately is not
 *
 * It is **read-only** — writes go through the agent or the terminal, because the
 * question this page exists to answer is "what did the agent actually change?", and
 * a half file manager with no undo is a worse tool for that than a browser with a
 * good one. Read-only is a statement about the *verbs*, not about the layout.
 *
 * The page's shape, top to bottom, is the one a listing needs and a settings page
 * does not:
 *
 *  - **A toolbar**: a filter field and a sort menu at the top of the page, in the shape
 *    a page's own tools take rather than a settings group. It sits above the path
 *    because the filter is the control the reader came to use, while the path is the
 *    thing they already know — the header above names the folder.
 *  - **A location bar** under it: the path as Miuix's own breadcrumb trail —
 *    capsules that scroll sideways instead of collapsing. A path is navigation, not
 *    a subtitle, and a path you can tap is worth more than one you can only read; it
 *    stays directly above the rows it describes.
 *  - **A listing**: one card per entry — a glyph tile, the name, the kind and date
 *    under it, and one right-aligned column holding the number the row is about
 *    (bytes for a file, how many entries for a folder).
 *  - **A hold on a row** for what can be done to that one file — copy its path, hand
 *    it to another app — rather than a trailing button on every row, which is the
 *    column the size wants.
 *
 * ## Why a row is a card
 *
 * The listing used to be a bare table with no frame at all, and the reason was that
 * a card built for eight settings rows makes a directory of two thousand entries
 * look like a panel. Miuix changes what the frame is *for*: `BasicComponent`, the
 * library's settings row, carries a title, a summary and one click, and this page
 * needs a click **and** a hold — the hold is the only way to reach one file's
 * actions without opening it. `Card` is the container in this library that takes
 * both, and taking both is what lets the row be a Miuix component rather than a
 * hand-rolled `Row` that only looks like one.
 *
 * So the frame is per row and thin: a 12dp page inset and a 2dp seam. The seam is
 * also what keeps a long listing scannable — each row is one object with one
 * outline, which is the reading the frame is meant to give at this density.
 *
 * ## Why entering a folder is a page swap
 *
 * It is the one move in the app that replaces the whole screen with another one: the
 * path changes, the rows are new, and the way back is the same action — so it moves
 * the way a second level moves everywhere else (§9.1). Only the *listing* travels,
 * not the two strips above it: the header's title is the folder's own name and
 * updates in place as the listing slides, which is what the platform's document UI
 * does too.
 *
 * ## Back walks up the filesystem, to its root
 *
 * The page is pushed from the chat bar, so its bar carries `PiPage`'s arrow back to the
 * chat at the library's own inset; the up button and the back gesture walk up the tree
 * instead, and the Home button is the way to this page's own root.
 *
 * **The page opens in the conversation's workspace**, not in `$HOME`. The reader
 * reaches this page from a conversation to see what the agent changed, and a listing
 * of pi's configuration directory answers a question nobody asked; the workspace is
 * the directory every relative path in that conversation resolved against. `$HOME`
 * is still one step up — the page is a browser of the filesystem, not a gated view —
 * and the `~` crumb goes straight there.
 *
 * The walk ends at the filesystem's root, not at the page's own root. It used to stop
 * at `$HOME`: the home directory's parent is the app's private data directory, and the
 * argument for refusing that step was that this page is a view of the agent's home
 * rather than of the whole filesystem. The argument does not survive the listing it
 * produces — `$HOME` holds `~/.pi` and the agent's workspace, and a reader who has
 * just been shown `~/.pi` cannot be told that the directory containing it is not their
 * business. The gate is therefore `parentFile != null`: the walk goes up until there
 * is nothing above it, and the Home button returns to the workspace the page was
 * opened in.
 *
 * [`crumbs`] has the matching rule for a path that is not under `$HOME`: it draws the
 * absolute trail from `/`, because one unscrollable crumb per directory above the root
 * would leave the location bar with no way back down.
 */
package pi.kit.mob.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pi.kit.mob.R
import pi.kit.mob.data.WorkspaceStore
import pi.kit.mob.locales.Strings
import pi.kit.mob.locales.strings
import pi.kit.mob.pi.PiAgentSession
import pi.kit.mob.ui.files.Crumb
import pi.kit.mob.ui.files.FileEntry
import pi.kit.mob.ui.files.FilePreviewSheet
import pi.kit.mob.ui.files.FileSort
import pi.kit.mob.ui.files.IMAGE_SUFFIXES
import pi.kit.mob.ui.files.crumbs
import pi.kit.mob.ui.files.filteredEntries
import pi.kit.mob.ui.files.pathDepth
import pi.kit.mob.ui.files.fileKind
import pi.kit.mob.ui.files.humanSize
import pi.kit.mob.ui.files.openExternally
import pi.kit.mob.ui.files.readDirectory
import pi.kit.mob.ui.files.sortedEntries
import pi.kit.mob.ui.files.stampFor
import pi.kit.mob.ui.kit.LocalPiHaptics
import pi.kit.mob.ui.kit.LocalPiNavigationInset
import pi.kit.mob.ui.kit.LocalPiToast
import pi.kit.mob.ui.kit.PiCorner
import pi.kit.mob.ui.kit.PiGlass
import pi.kit.mob.ui.kit.PiGlassMenuAnchor
import pi.kit.mob.ui.kit.PiMenuRow
import pi.kit.mob.ui.kit.PiMotion
import pi.kit.mob.ui.kit.PiPage
import pi.kit.mob.ui.kit.PiPopupMenu
import pi.kit.mob.ui.kit.PiSheet
import pi.kit.mob.ui.kit.PiTone
import pi.kit.mob.ui.kit.piFieldColors
import pi.kit.mob.ui.kit.piFieldCursor
import pi.kit.mob.ui.kit.piFieldHeightForPlaceholder
import pi.kit.mob.ui.kit.LocalPiBackdrop
import pi.kit.mob.ui.kit.piMenuAnchor
import pi.kit.mob.ui.kit.piGlassMenuAnchor
import pi.kit.mob.ui.kit.piGlassMenuAnchorContent
import pi.kit.mob.ui.kit.piOverScroll
import pi.kit.mob.ui.kit.rememberPiBackdrop
import pi.kit.mob.ui.kit.rememberPiGlassMenuAnchor
import pi.kit.mob.ui.kit.rememberPiMenuAnchor
import top.yukonga.miuix.kmp.basic.BreadcrumbBar
import top.yukonga.miuix.kmp.basic.BreadcrumbItem
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.icon.glass.HomeOutline
import top.yukonga.miuix.kmp.icon.glass.Sort
import top.yukonga.miuix.kmp.icon.extended.Backup
import top.yukonga.miuix.kmp.icon.extended.Clear
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.icon.extended.Folder
import top.yukonga.miuix.kmp.icon.extended.Forward
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.Image
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.icon.extended.Music
import top.yukonga.miuix.kmp.icon.extended.Notes
import top.yukonga.miuix.kmp.icon.extended.Play
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import java.io.File
import java.util.Locale

/**
 * The tab.
 *
 * State is four values: where the reader is, which way the last move went, what the
 * filter says, and how the list is ordered. Everything else — the entries, the sizes,
 * the dates — is read from the directory [current] names. The preview is a fifth:
 * Miuix's sheet is a window of its own, so the page that opens it owns the state
 * instead of pushing a body into a layer above the whole app.
 */
@Composable
fun FilesScreen(session: PiAgentSession,
    onBack: () -> Unit,
) {
    val text = strings
    val home = remember { session.env.home }
    val toasts = LocalPiToast.current
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // The page's own root: the workspace this conversation works in. A conversation
    // whose agent has not launched yet has no workspace resolved, and the saved
    // default is the directory its first launch will use; a path that no longer
    // exists falls back there rather than opening an empty listing.
    val root = remember(session) {
        // The saved default is only read when the conversation's workspace is not known
        // yet: `WorkspaceStore.default` reads SharedPreferences, and doing that on every
        // open even when the answer is already in hand was a main-thread read on the
        // first frame of the page's transition.
        val known = File(session.workspace.value)
        if (session.workspace.value.isNotBlank() && known.isDirectory) {
            known
        } else {
            File(WorkspaceStore.default(context, session.env).path)
        }
    }
    var current by remember { mutableStateOf(root) }
    // Which way the last move went. A child is deeper than its parent by definition,
    // so comparing two depths is the whole rule; going home from three levels down is
    // one long slide backwards, which is what it is.
    var forward by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(FileSort.Name) }
    // How many entries the folder on screen holds, reported up by the listing. Held
    // here because the header's subtitle is the page's own furniture and the listing
    // is a child of the swap — see [Listing] for why the read cannot happen up here.
    var itemCount by remember { mutableStateOf<Int?>(null) }
    // The file whose preview is up. Two values rather than one nullable entry: the
    // sheet keeps drawing for the length of its exit, and a null entry would empty
    // the body while the panel slides away.
    var preview by remember { mutableStateOf<FileEntry?>(null) }
    var previewUp by remember { mutableStateOf(false) }
    // The sort menu is OS4 glass and its anchor is the toolbar's sort button; both
    // states live at the page because the popup is rendered from the page's overlay
    // slot, outside the body layer that supplies the material's backdrop.
    var sortUp by remember { mutableStateOf(false) }
    val sortAnchor = rememberPiGlassMenuAnchor()
    // The ground the toolbar's controls sit on, recorded for the sort button.
    //
    // A glass control samples a layer that does not contain it, and this page's whole body
    // is one layer (`PiPage`), so the toolbar's own ground is recorded beside the controls
    // rather than the button sampling the page that draws it — that is the recursion that
    // overflows the render thread. With a backdrop of its own the sort disc is the same
    // glass as the page bar's buttons and the terminal's roster; without one
    // `GlassIconButton` draws the library's opaque fallback, which is a white disc beside
    // their translucent ones.
    val sortGround = rememberPiBackdrop()
    val haptics = LocalPiHaptics.current

    fun navigate(to: File) {
        // The slide's direction is the sign of the depth difference, counted from the
        // filesystem's root rather than from `$HOME`: a move above the home directory
        // is still a move, and counting from `$HOME` made every one of them read as a
        // move down.
        forward = to.pathDepth() > current.pathDepth()
        current = to
        // A filter is a statement about the folder it was typed in. Carrying it into
        // the next folder opens a listing that is silently hiding rows.
        query = ""
        // And the old folder's count is not the new folder's: the header says nothing
        // until the new listing has been read, rather than the previous number sitting
        // under the new title for the length of the slide.
        itemCount = null
    }

    fun open(entry: FileEntry) {
        if (entry.isDirectory) {
            navigate(entry.file)
        } else {
            preview = entry
            previewUp = true
        }
    }

    fun copyPath(entry: FileEntry) {
        scope.launch {
            clipboard.setClipEntry(clipEntryFor(entry.file.absolutePath))
            toasts?.show(text.files.pathCopied)
        }
    }

    fun openWith(entry: FileEntry) {
        // `openExternally` returns the failure instead of throwing it, so a file the
        // provider cannot reach says so rather than the button doing nothing.
        if (!openExternally(context, entry.file)) toasts?.show(text.files.openFailed)
    }

    // One list state per folder, so the page's back arrow follows the listing that is
    // on screen. The states are kept in a plain map rather than a single hoisted one
    // because `AnimatedContent` composes the outgoing folder and the incoming one at
    // the same time; one shared state would make the two lists fight over the scroll.
    val listingStates = remember { mutableMapOf<File, LazyListState>() }
    val listingState = listingStates.getOrPut(current) { LazyListState() }
    PiPage(
        // The library's bar, not the app's left-aligned one: this page is reached from
        // the chat bar and left with the arrow at the top-left, and the settings pages
        // behind the drawer draw that arrow at the library's own inset. Two pushes and
        // two arrow positions read as two apps — measured at 38dp against 16dp from the
        // edge before this page moved to the shared bar.
        onBack = onBack,
        // The folder's own name, not the tab's: on a file manager the title is the
        // place you are standing in, and "Files" over a folder called `workspace` is
        // the one fact the page already knows better.
        title = if (current == root) text.header.files else current.name,
        // `orEmpty()` rather than letting the null through: the count is unknown while
        // a folder is being listed, and a subtitle line that appeared and disappeared
        // once per folder moved the whole page by its height twice. A blank subtitle
        // reserves the line and says nothing in it — see `PiPage`'s *Null and blank are
        // two different answers*.
        subtitle = itemCount?.let { text.files.itemCount(it) }.orEmpty(),
        contentScrolled = { listingState.canScrollBackward },
        contentScrollsUnderBar = false,
        overlay = {
            PiPopupMenu(
                show = { sortUp },
                onDismissRequest = { sortUp = false },
                anchor = sortAnchor,
                // The same glyph the button draws, carried through the transform: the
                // button is hidden while the menu is up and this copy grows into it. The
                // disc the panel starts and ends as is its own glass, and that is the
                // button's glass too, so neither end of the transform swaps one surface
                // for another — the terminal measures 247 for the roster disc against the
                // panel's 248 at the same spot.
                anchorContent = {
                    Icon(
                        imageVector = MiuixIcons.Glass.Sort,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(28.dp),
                    )
                },
            ) {
                FileSort.entries.forEach { order ->
                    PiMenuRow(
                        title = when (order) {
                            FileSort.Name -> text.files.sortName
                            FileSort.Modified -> text.files.sortModified
                            FileSort.Size -> text.files.sortSize
                        },
                        selected = sort == order,
                        // The buzz is the row's: it performs it on a tap that changes the
                        // answer, which is exactly the three rows here.
                        onClick = {
                            sortUp = false
                            if (sort != order) sort = order
                        },
                    )
                }
            }
        },
        actions = {
            // The bar's actions are `GlassIconButton`s, not basic `IconButton`s: the
            // bar is OS4 glass, and `GlassTopAppBar` only carries a button into its
            // material transition when the button is the glass control. The old pair
            // stayed plain while the back arrow rose, and the filled `Home` glyph beside
            // a stroked arrow read as two icon sets on one bar.
            // `GlassIconButton` has no `enabled` parameter, so the unavailable state is
            // stated twice: the ink fades, and the semantics say disabled so a screen
            // reader does not offer a control that cannot act. The click is gated too —
            // a dead-looking button that still fires is the worse half of the bug.
            GlassIconButton(
                onClick = { if (current != root) navigate(root) },
                modifier = Modifier.semantics {
                    if (current == root) disabled()
                },
            ) {
                Icon(
                    imageVector = MiuixIcons.Glass.HomeOutline,
                    contentDescription = text.files.home,
                    tint = if (current != root) {
                        MiuixTheme.colorScheme.onSurface
                    } else {
                        MiuixTheme.colorScheme.onSurface.copy(alpha = DISABLED_GLYPH_ALPHA)
                    },
                    modifier = Modifier.size(28.dp),
                )
            }
            GlassIconButton(
                // Up one level, until the filesystem's root — see the header. `$HOME`'s
                // parent is the app's private data directory, and walking into it is
                // the point: the runtime, the session files and the terminal's own
                // home all live there, and a listing that showed `~/.pi` while
                // refusing to show the directory above it was hiding its own subject.
                onClick = { current.parentFile?.let(::navigate) },
                modifier = Modifier.semantics {
                    if (current.parentFile == null) disabled()
                },
            ) {
                // A drawn arrow, not the library's `ArrowRight` turned through a right
                // angle — which is what this was, and it read as a *send* control: the
                // basic set's arrow is a filled triangle on a short shaft, and rotated
                // up it is the figure a phone's share sheet puts on "send", not the one
                // a file manager puts on "the folder above". `ic_arrow_up.xml` is a
                // single stroke (2 of 24) with a long shaft and an open head — the
                // arrow every desktop file manager draws for this row, at the weight
                // the other marks on the bar are drawn in.
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_up),
                    contentDescription = text.files.parent,
                    // 22dp of box for 14 units of ink: about 13dp of drawn arrow, the
                    // size of the glass glyphs beside it on the same bar.
                    modifier = Modifier.size(22.dp),
                    tint = if (current.parentFile != null) {
                        MiuixTheme.colorScheme.onSurface
                    } else {
                        MiuixTheme.colorScheme.onSurface.copy(alpha = DISABLED_GLYPH_ALPHA)
                    },
                )
            }
        },
    ) { body ->
        // The gesture follows the up button: it walks until there is nowhere left to go —
        // the filesystem's root — rather than stopping at `$HOME`. The handler is composed
        // *inside* the page body, and that placement is what makes it answer: the
        // dispatcher runs the most recently added enabled callback first, and one composed
        // before the `PiPage` call is always outranked by the page's own handler (enabled
        // whenever `onBack` is non-null), so the walk-up gesture never ran. `onBack` still
        // leaves for chat from the root.
        BackHandler(enabled = current.parentFile != null) {
            current.parentFile?.let(::navigate)
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(body),
        ) {
            // The toolbar is **above** the location bar, and that order is the point.
            //
            // A file manager's own layout puts the path first, on the argument that the
            // path is the page's subject. It is — but it is also the thing the reader
            // already knows, because they tapped a folder to get here and the header
            // above says its name. The filter is the control they came to *use*, and it
            // was sitting under the breadcrumb, under the page's title, under its
            // subtitle and under the header bar itself: measured on the emulator, its
            // top edge landed 190dp into the content rectangle, which is a control a
            // thumb has to reach for rather than a toolbar at the top of the page.
            //
            // The breadcrumb loses nothing by moving down: it stays directly above the
            // rows it describes, which is where a path is most useful — "the folder
            // whose contents you are looking at".
            ListToolbar(
                query = query,
                onQueryChange = { query = it },
                onSortClick = { sortUp = true },
                sortAnchor = sortAnchor,
                ground = sortGround,
                text = text,
            )
            LocationBar(
                trail = crumbs(home, current),
                onOpen = ::navigate,
            )

            // Only the listing travels; the two strips above it are the page's own
            // furniture and stay put (§9.1). The count is reported only by the page
            // being shown — the outgoing one is still composed for the length of the
            // slide, and its count would arrive last.
            AnimatedContent(
                targetState = current,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                transitionSpec = {
                    // The listing slides on the app's one page move; the page's furniture
                    // above it stays put, so what travels is the rows rather than a whole
                    // screen. The direction is decided by the two directories' depths.
                    val step = if (forward) 1 else -1
                    PiMotion.page(step)
                },
                label = "folder",
            ) { directory ->
                // The filter this listing was showing when it became the outgoing one.
                // `navigate` clears the page's query, and the content lambda re-runs for both
                // halves, so reading the live value here unfiltered the rows under the exit
                // slide — a content change on the first frame of a move.
                val leavingQuery = remember(directory) { query }
                Listing(
                    directory = directory,
                    listState = listingStates.getOrPut(directory) { LazyListState() },
                    sort = sort,
                    query = if (directory == current) query else leavingQuery,
                    text = text,
                    onLoaded = if (directory == current) {
                        { itemCount = it }
                    } else {
                        null
                    },
                    onOpen = ::open,
                    onCopyPath = ::copyPath,
                    onOpenWith = ::openWith,
                )
            }
        }

        // One sheet, opened from this page's own state. It lives inside the page body so
        // `LocalPiBackdrop` is the page's: composed after the `PiPage` call, it had no
        // backdrop and silently took the window path on every device, while its sibling
        // sheets on a page drew glass. `title = null` and the body's own heading instead:
        // the subject of a preview is the file's name, and a sheet title above it would
        // say the same thing twice.
        PiSheet(
            show = previewUp,
            title = null,
            onDismiss = { previewUp = false },
        ) {
            preview?.let { FilePreviewSheet(entry = it) }
        }
    }
}

/**
 * One directory's body: the loading state, the two kinds of nothing, or the rows.
 *
 * A composable of its own, keyed on the directory, because the swap above draws two of
 * these at once for the length of the slide: the listing has to be a function of the
 * directory it belongs to, or the outgoing page would show the incoming page's files
 * on the way out. That is also why the read lives *here* rather than in the screen —
 * a single read keyed on the screen's state would be replaced the instant the move
 * started, and both pages would then draw the new folder.
 *
 * The two nothings are said differently — a folder with nothing in it, and a filter
 * that matched nothing in a folder that has something — because they call for
 * different actions: one is a place, the other is a query the reader can clear.
 */
@Composable
private fun Listing(
    directory: File,
    /** The listing's own position, hoisted so `PiPage` can read `canScrollBackward`. */
    listState: LazyListState,
    sort: FileSort,
    query: String,
    text: Strings,
    onLoaded: ((Int) -> Unit)?,
    onOpen: (FileEntry) -> Unit,
    onCopyPath: (FileEntry) -> Unit,
    onOpenWith: (FileEntry) -> Unit,
) {
    // Null until the directory has been read: an empty list here would draw the
    // *empty folder* state for a frame on every step into a directory — a claim about
    // the folder, made before anything looked at it.
    val entries by produceState<List<FileEntry>?>(initialValue = null, directory) {
        value = withContext(Dispatchers.IO) { readDirectory(directory) }
    }
    val rows = entries

    if (onLoaded != null) {
        LaunchedEffect(rows) { rows?.let { onLoaded(it.size) } }
    }

    // The read and the rows it produced cross-fade. The incoming half of a folder move is
    // the spinner for as long as the directory takes to read, and a read that lands
    // mid-slide used to replace the whole incoming listing in one frame, inside a surface
    // that was still travelling.
    Crossfade(
        targetState = rows != null,
        animationSpec = GlassMotion.springOf(damping = 1f, response = 0.2f),
        label = "listingRead",
    ) { loaded ->
        if (!loaded) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (rows != null) {
            val sorted = remember(rows, sort) { sortedEntries(rows, sort) }
            val visible = remember(sorted, query) { filteredEntries(sorted, query) }
            when {
                rows.isEmpty() -> FilesNote(title = text.files.empty, body = text.files.emptyBody)

                visible.isEmpty() -> FilesNote(
                    title = text.files.noMatches(query.trim()),
                    body = text.files.noMatchesBody,
                )

                else -> DirectoryTable(
                    rows = visible,
                    listState = listState,
                    text = text,
                    onOpen = onOpen,
                    onCopyPath = onCopyPath,
                    onOpenWith = onOpenWith,
                )
            }
        }
    }
}

/**
 * The path, as Miuix's breadcrumb trail.
 *
 * The component is the library's own capsule strip: it scrolls sideways when a deep
 * path is wider than a phone instead of collapsing segments, and it scrolls to the
 * highlighted one whenever the trail changes — the last segment is where the reader
 * is, and a bar that opened showing `~ / storage` while the page showed something
 * eight levels down would be a bar about a different folder.
 *
 * [BreadcrumbBar] caps a segment at 160dp by default, which at the interface's body
 * size is about ten CJK characters: a folder named longer than that was ellipsised in
 * the bar *and* in the header, so its name was readable in full nowhere on the page.
 * The cap is lifted here and the strip is allowed to be as wide as the path is — the
 * bar already scrolls, so a long name costs a swipe rather than the name. This is the
 * behaviour the pre-Miuix location bar had, where every segment was a label in a
 * scrolling row.
 */
@Composable
private fun LocationBar(
    trail: List<Crumb>,
    onOpen: (File) -> Unit,
) {
    BreadcrumbBar(
        items = trail.map { crumb ->
            BreadcrumbItem(path = crumb.target.absolutePath, text = crumb.label)
        },
        onItemClick = { index ->
            // The segment being shown is the page's subject, not a way out of it; its
            // ancestors are the way back.
            if (index != trail.lastIndex) trail.getOrNull(index)?.let { onOpen(it.target) }
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        // A finite cap is the breadcrumb's only truncation: the trail is a horizontal
        // LazyRow, so `Dp.Infinity` let one long folder render wider than the screen
        // and push the current folder out of view.
        itemMaxWidth = 200.dp,
    )
}

/**
 * The page's tools, directly above the rows they act on.
 *
 * A filter field and a sort button, and nothing else: a file manager's toolbar is
 * about *this listing*, and every control in it has to be answerable by one of the
 * rows below.
 *
 * The field is a plain `TextField` rather than the library's `SearchBar`, and the
 * reason is what the two are shaped for: `SearchBar` expands into a results surface
 * of its own, which would cover the very list this field narrows in place. What is
 * wanted here is the capsule's look and its clear button, both of which the field
 * carries on its own.
 *
 * The sort control is a floating glass menu at its own button — the library's
 * `GlassIconDropdownMenu` (§7.1) — because three orders are a question with three
 * answers, not a page. [ground] is the layer its button samples: the strip's own
 * background and no control, so the disc is glass like every other icon button instead
 * of the library's opaque fallback, and nothing samples a layer that draws it.
 */
@Composable
private fun ListToolbar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSortClick: () -> Unit,
    sortAnchor: PiGlassMenuAnchor,
    ground: LayerBackdrop?,
    text: Strings,
) {
    Box(Modifier.fillMaxWidth()) {
        // The strip's ground, recorded for the sort button alone: the layer holds this
        // background and no control, so the disc samples a page rather than itself.
        Box(
            Modifier
                .matchParentSize()
                .then(if (ground != null) Modifier.layerBackdrop(ground) else Modifier),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                cornerRadius = PiCorner.radius,
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f).piFieldHeightForPlaceholder(),
                label = text.files.filterHint,
                useLabelAsPlaceholder = true,
                singleLine = true,
                // No focus ring: see `piFieldColors`. The field already reads as focused
                // because its label has floated and its caret is in it.
                colors = piFieldColors(),
                cursorBrush = piFieldCursor(),
                leadingIcon = {
                    Icon(
                        imageVector = MiuixIcons.Search,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                },
                trailingIcon = {
                    // Drawn only when there is something to clear: an always-present cross
                    // is a target that does nothing on an empty field.
                    if (query.isNotEmpty()) {
                        ClearFieldButton(
                            onClick = { onQueryChange("") },
                            contentDescription = text.common.clear,
                        )
                    }
                },
            )
            GlassIconButton(
                onClick = onSortClick,
                backdrop = ground,
                // The page's own material, the one the bar's buttons inherit through
                // `PiPage`; the library's default here is `puredThinGlass`, which would be
                // a second material for the one control that is not in the bar.
                material = PiGlass.material(),
                // No shadow: outside the bar the library's `Regular` pill shadow is the
                // 64-unit halo the bar's own buttons are turned off from.
                shadow = null,
                modifier = Modifier.piGlassMenuAnchor(sortAnchor),
            ) {
                Icon(
                    imageVector = MiuixIcons.Glass.Sort,
                    contentDescription = text.files.sort,
                    tint = MiuixTheme.colorScheme.onSurface,
                    // The glyph's own bounds are the collapsed endpoint of the menu's
                    // transform, so it grows from the icon rather than from the button's
                    // padding.
                    modifier = Modifier.size(28.dp).piGlassMenuAnchorContent(sortAnchor),
                )
            }
        }
    }
}

/**
 * The listing itself: a column of row cards.
 *
 * The rows are lazy, so the listing reports the height of what it laid out when the
 * content fits and fills when there is something to scroll to. The page's body is a
 * `Column` whose last child takes the rest of the window, which is what a listing
 * wants — a column of rows that ends where the page ends.
 */
@Composable
private fun DirectoryTable(
    rows: List<FileEntry>,
    listState: LazyListState,
    text: Strings,
    onOpen: (FileEntry) -> Unit,
    onCopyPath: (FileEntry) -> Unit,
    onOpenWith: (FileEntry) -> Unit,
) {
    // The page draws through the navigation strip, so its height is the last row's own
    // bottom padding: a row scrolled to the end clears the gesture handle, and the rows
    // below the fold still scroll *under* it rather than stopping at its edge.
    val inset = LocalPiNavigationInset.current
    LazyColumn(
        state = listState,
        // The page's elastic end, from the kit rather than from the list: `LazyColumn`
        // installs an effect of its own, and Compose does not dispatch to it when there
        // is nothing to scroll to — which is the whole of a three-file directory.
        // `piOverScroll` is the one definition of the fix and its KDoc is the proof.
        modifier = Modifier
            .fillMaxSize()
            .piOverScroll(),
        // Content padding rather than a band of empty page: the last row scrolls past it,
        // and at rest it is the space that keeps the last row off the gesture handle.
        contentPadding = PaddingValues(bottom = PAGE_BOTTOM + inset),
        // The seam between two row cards, at the kit's row gap — the same number the
        // conversation history states, because the two lists are read one after the
        // other and were spaced by the same too-tight figure. 2dp is tighter than the
        // gap inside a row, so two rows read as one panel with a line through it.
        verticalArrangement = Arrangement.spacedBy(PiCorner.rowGap),
    ) {
        items(rows, key = { entry -> entry.file.absolutePath }) { entry ->
            FileRow(
                entry = entry,
                text = text,
                onOpen = { onOpen(entry) },
                onCopyPath = { onCopyPath(entry) },
                onOpenWith = { onOpenWith(entry) },
            )
        }
    }
}

/**
 * One row of the listing: a glyph tile, the name, the kind and date under it, and the
 * size at the trailing edge.
 *
 * The trailing column is the *number* the row is about — bytes for a file, how many
 * entries for a folder — and it is monospace so a column of them has one right edge.
 *
 * A hold opens the row's actions; the tap is the row's own — a folder opens, a file
 * previews. Nothing in the row is a second tap target, which is why there is no
 * trailing button: the size column is what a file manager puts there.
 */
@Composable
private fun FileRow(
    entry: FileEntry,
    text: Strings,
    onOpen: () -> Unit,
    onCopyPath: () -> Unit,
    onOpenWith: () -> Unit,
) {
    // The menu is the row's own state: it is anchored on this card, it dies with the
    // row, and a row that scrolls out of the list with its menu open takes the menu
    // with it (a screen-level "which row is open" would survive the scroll and reopen
    // on the way back). The panel itself is drawn by the page's popup host, so the row
    // reports where it is rather than emitting the menu inside the card — a card that
    // scrolls out of the list would otherwise take a menu that is still open with it.
    var actionsUp by remember(entry.file) { mutableStateOf(false) }
    val rowAnchor = rememberPiMenuAnchor()
    // The hold's acknowledgement: the card's sink follows the finger and ends with it,
    // while the menu it raises stays. The pointer's long press and the screen reader's
    // long-click open the same menu, so both go through this one lambda.
    val haptics = LocalPiHaptics.current
    val hold = {
        haptics.hold()
        actionsUp = true
    }
    val (tileColor, glyphColor) = tileToneOf(entry)

    Box {
        Card(
            cornerRadius = PiCorner.radius,
            modifier = Modifier
                .fillMaxWidth()
                .piMenuAnchor(rowAnchor)
                .padding(horizontal = 12.dp)
                // The hold announces itself: `Card` installs the long click but not a
                // label for it, and a screen reader has to be told what the gesture is
                // for — the row's actions, said out loud.
                .semantics {
                    onLongClick(label = text.files.actions) {
                        hold()
                        true
                    }
                },
            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            pressFeedbackType = PressFeedbackType.Sink,
            showIndication = true,
            onClick = onOpen,
            onLongPress = hold,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // A tile rather than a bare glyph: at 40dp in a tinted container the
                // kind of a row is readable before its name is, which is the whole
                // reason a file manager spends a column on it. The silhouette is the
                // library's squircle, so the tile is cut from the same shape as the
                // card behind it.
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .squircleBackground(color = tileColor, cornerRadius = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = glyphOf(entry),
                        contentDescription = null,
                        tint = glyphColor,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Column(Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MiuixTheme.textStyles.main,
                        color = MiuixTheme.colorScheme.onSurface,
                        // Two lines: a file name is how a row is told apart from its
                        // neighbour, and a one-line cap ellipsised the suffix that does
                        // the telling (`report-2024` vs `report-2025`).
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = metaOf(entry, text),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                // The size column. A folder's number is its children, a file's is its
                // bytes, and a link gets neither: `length()` on a link is the target's
                // path length on some filesystems and zero on others, which is a
                // number that means nothing either way.
                val size = when {
                    entry.isLink -> null
                    entry.isDirectory -> entry.children?.let { text.files.items(it) }
                    else -> humanSize(entry.size)
                }
                Text(
                    text = size.orEmpty(),
                    style = MiuixTheme.textStyles.body2,
                    fontFamily = FontFamily.Monospace,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // End-aligned inside a fixed column: measured on the emulator, a
                    // left-aligned one put `1 项` and `0 项` at the column's start, so
                    // the numbers were ragged on the right and the column read as text
                    // with a gap after it rather than as a column.
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        // A *minimum*, not a fixed width: the column is measured for the
                        // default text size and the app's seven-step text-size setting
                        // multiplies `fontScale`, so a fixed box that fits ten characters
                        // at 1.0 ellipsises the tenth at the largest step. `widthIn` lets
                        // the box grow with the type while the row keeps a floor, and the
                        // numbers still share one right edge because the column sits at
                        // the row's end.
                        .widthIn(min = SIZE_COLUMN)
                        .semantics { if (size != null) contentDescription = size },
                )
            }
        }

        // What can be done to this one row, as a floating menu at the row that was
        // held — two short actions on one file do not cover the list to ask their
        // question (§7.1). It hangs off the row's trailing edge, where a row's actions
        // live. The gate inside each row is what keeps a second tap — aimed at the
        // page behind a menu that is already leaving — from copying twice.
        PiPopupMenu(
            show = actionsUp,
            onDismissRequest = { actionsUp = false },
            anchor = rowAnchor,
        ) {
            PiMenuRow(
                title = text.files.copyPath,
                icon = MiuixIcons.Copy,
                onClick = {
                    if (actionsUp) {
                        actionsUp = false
                        onCopyPath()
                    }
                },
            )
            if (!entry.isDirectory) {
                // A file additionally offers **Open with**, which the preview
                // carries too: the reader who has found the file in the listing
                // should not have to open a preview to hand it to another app.
                PiMenuRow(
                    title = text.files.openWith,
                    icon = MiuixIcons.Forward,
                    onClick = {
                        if (actionsUp) {
                            actionsUp = false
                            onOpenWith()
                        }
                    },
                )
            }
        }
    }
}

/**
 * The clear button a filter field carries, shared by this page and the history page.
 *
 * It is a library `IconButton` and not a `Box` with a `clickable` around an 18dp glyph,
 * which is what both fields had: the glyph was the whole touch target, so the one
 * control a full field needs was the smallest thing on the page. `IconButton` brings
 * Miuix's own 40dp minimum and its press feedback, and `MiuixIcons.Clear` is the
 * library's mark for a field — the same pairing the storage page's remove control uses.
 *
 * The caller decides when it exists: an always-present cross is a target that does
 * nothing on an empty field.
 */
@Composable
internal fun ClearFieldButton(
    onClick: () -> Unit,
    contentDescription: String,
) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = MiuixIcons.Clear,
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onSurfaceSecondary,
        )
    }
}

/** The empty state: a heading and the sentence that says what is missing. */
@Composable
private fun FilesNote(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.headline1,
                color = MiuixTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = body,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onBackgroundVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * The second line: what kind of thing this is, and when it changed.
 *
 * Two facts in one line rather than two columns, because the size column is the one
 * fact worth aligning and a phone's width is not a desktop's: kind and date are read
 * once, in passing, where the size is compared row to row.
 */
private fun metaOf(entry: FileEntry, text: Strings): String {
    val kind = fileKind(
        file = entry.file,
        isDirectory = entry.isDirectory,
        isLink = entry.isLink,
        folder = text.files.folder,
        link = text.files.link,
        plain = text.files.file,
    )
    val stamp = stampFor(entry.modifiedAt, System.currentTimeMillis())
    return if (stamp.isEmpty()) kind else "$kind · $stamp"
}

/**
 * A row's glyph, by what the file is rather than only whether it is a directory.
 *
 * A listing where every file wears the same sheet-of-paper mark asks the reader to
 * read the *name* to tell anything apart; the six kinds — code and text, image,
 * archive, video, audio, sheet — cover what a phone user steps into this tab to find,
 * and everything else keeps the paper. Every mark is the library's own, and each is
 * the closest the set comes to its kind: `Notes` is a page of lines and stands for
 * code, `GridView` is a table of cells and stands for a sheet, `Backup` is a stack and
 * stands for an archive, `Play` and `Music` say video and sound. A document and a
 * plain file share the paper because the set has exactly one page mark between them —
 * the row's second line is what tells a `pdf` from a file with no extension at all.
 *
 * The extension's first letter is not a glyph either: a row of one-letter marks reads
 * as a bespoke alphabet nobody agreed on.
 */
private fun glyphOf(entry: FileEntry): ImageVector {
    if (entry.isLink) return MiuixIcons.Link
    if (entry.isDirectory) return MiuixIcons.Folder
    return when (entry.file.extension.lowercase(Locale.ROOT)) {
        in CODE_SUFFIXES -> MiuixIcons.Notes
        in IMAGE_SUFFIXES -> MiuixIcons.Image
        in ARCHIVE_SUFFIXES -> MiuixIcons.Backup
        in VIDEO_SUFFIXES -> MiuixIcons.Play
        in AUDIO_SUFFIXES -> MiuixIcons.Music
        in SHEET_SUFFIXES -> MiuixIcons.GridView
        else -> MiuixIcons.File
    }
}

/**
 * The tile's colours, by kind.
 *
 * A folder is the page's navigation and takes the accent's container; a picture or a
 * video takes the live tone so a long listing can be scanned by colour before it is
 * read. Everything else stays neutral — six tones on one page is a palette, and this
 * is a list.
 */
@Composable
private fun tileToneOf(entry: FileEntry): Pair<Color, Color> {
    val suffix = entry.file.extension.lowercase(Locale.ROOT)
    return when {
        entry.isDirectory -> MiuixTheme.colorScheme.primaryContainer to
            MiuixTheme.colorScheme.onPrimaryContainer

        suffix in IMAGE_SUFFIXES || suffix in VIDEO_SUFFIXES ->
            PiTone.liveContainer() to PiTone.live()

        // The wash every quiet tile in the app is drawn in, rather than the high
        // surface step this used to be: a row is a `surfaceContainer` card, and the
        // dark scheme gives `surfaceContainerHigh` that same #242424 — so the neutral
        // tiles had no background at all there while the folder tiles beside them kept
        // theirs. The ink is the summary role, which is also a fix: `onSurfaceContainerHigh`
        // is #A2A2A2 on the light tile, a 2.5:1 pair, and a file-type glyph is read at a
        // glance.
        else -> PiTone.inset() to MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
}

/**
 * Written by a programmer, or by a tool a programmer runs, or about one.
 *
 * The image kinds are not here: [IMAGE_SUFFIXES] lives beside the preview that decides
 * whether the sheet can draw a file, because a glyph and a tone that promise a picture
 * over a preview that shows text is the one disagreement a listing must not have.
 */
private val CODE_SUFFIXES = setOf(
    "kt", "kts", "java", "py", "js", "ts", "mjs", "cjs", "sh", "json", "yaml", "yml",
    "toml", "xml", "html", "css", "md", "txt", "log", "ini", "conf", "gradle",
)

/** One thing that unpacks into several. */
private val ARCHIVE_SUFFIXES = setOf("zip", "tar", "gz", "tgz", "xz", "bz2", "7z", "rar", "zst")

private val VIDEO_SUFFIXES = setOf("mp4", "mkv", "webm", "mov", "avi", "3gp")

private val AUDIO_SUFFIXES = setOf("mp3", "m4a", "wav", "ogg", "flac", "opus", "aac")

private val SHEET_SUFFIXES = setOf("csv", "tsv", "xls", "xlsx", "ods")

/**
 * The width of the size column at the default text size — its floor, not its size.
 *
 * The column is the one thing on a row that has to line up with the column above and
 * below it, so it gets a floor rather than a wrap-to-content width: the numbers end on
 * one x, which is the only thing that makes a column of sizes scannable. The floor is
 * measured for the longest string the column can hold, in the interface's monospace at
 * the body size: ten characters — `10240.0 MB` for a file over ten gibibytes (the size
 * formatter has no unit above MB) and `1234 items` for a folder with four digits of
 * children. The monospace advance is 0.6 em, so ten characters at 14sp need 84dp; 88
 * leaves room for the glyph rounding and for a locale whose count reads one glyph
 * longer (`12345 項目`).
 *
 * It is a minimum because the type is not fixed: the app's text-size setting
 * multiplies `fontScale`, and at the largest step the same ten characters are more than
 * twice as wide. A fixed 88dp box ellipsised the tenth character there — the very
 * failure this number exists to prevent — so the box grows with the type and only the
 * *floor* is written down.
 */
private val SIZE_COLUMN = 88.dp

/**
 * The gap under the last row, before the navigation strip's own inset is added.
 *
 * The page's own furniture, not the strip's height: [LocalPiNavigationInset] is the
 * strip, and this is the space that keeps a row from being read against the page's edge.
 */
private val PAGE_BOTTOM = 16.dp

/** The ink a bar glyph fades to when its action is unavailable. */
private const val DISABLED_GLYPH_ALPHA = 0.38f
