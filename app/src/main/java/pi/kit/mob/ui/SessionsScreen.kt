package pi.kit.mob.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pi.kit.mob.R
import pi.kit.mob.data.AgentMode
import pi.kit.mob.data.Workspace
import pi.kit.mob.data.sameDirectory
import pi.kit.mob.locales.Strings
import pi.kit.mob.locales.strings
import pi.kit.mob.pi.PiAgentSession
import pi.kit.mob.pi.TurnInFlightException
import pi.kit.mob.ui.chat.DisclosureChevron
import pi.kit.mob.ui.kit.LocalPiBackdrop
import pi.kit.mob.ui.kit.LocalPiHaptics
import pi.kit.mob.ui.kit.LocalPiToast
import pi.kit.mob.ui.kit.PiConfirm
import pi.kit.mob.ui.kit.PiCorner
import pi.kit.mob.ui.kit.PiGlass
import pi.kit.mob.ui.kit.PiCustomDialog
import pi.kit.mob.ui.kit.PiDialogAnswers
import pi.kit.mob.ui.kit.PiMenuDivider
import pi.kit.mob.ui.kit.PiMenuRow
import pi.kit.mob.ui.kit.PiModeSwitch
import pi.kit.mob.ui.kit.PiPopupMenu
import pi.kit.mob.ui.kit.PiTone
import pi.kit.mob.ui.kit.piFieldColors
import pi.kit.mob.ui.kit.piFieldCursor
import pi.kit.mob.ui.kit.piFieldHeightForPlaceholder
import pi.kit.mob.ui.kit.piOverScroll
import pi.kit.mob.ui.kit.rememberPiBackdrop
import pi.kit.mob.ui.kit.rememberPiMenuAnchor
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.CheckboxDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Pin
import top.yukonga.miuix.kmp.icon.extended.Rename
import top.yukonga.miuix.kmp.icon.extended.Replace
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.icon.extended.SelectAll
import top.yukonga.miuix.kmp.icon.extended.Unpin
import top.yukonga.miuix.kmp.icon.glass.SettingsOutline
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Management for pi's saved conversations: reopen, rename, pin, delete.
 *
 * The drawer's content, drawn over the conversation rather than instead of it: the list
 * is what the leading mark and a rightward drag pull out, and the conversation stays
 * visible at the panel's trailing edge, which is what says the page behind is one drag
 * away. It is not a dialog for the older reason — a dialog leaves no room for a search
 * field, and multi-select delete in a dialog is a worse experience than a real list.
 *
 * Titles come from the session file: pi does not generate names, so an unnamed session
 * is labelled with its first user message, which is exactly what pi's own session picker
 * does. That is also the reason the rows are drawn as questions rather than as records:
 * for most of the list the title *is* the reader's own words.
 *
 * The heading is the app's name at page-title size, with the list's own state on a
 * caption under it — how many are saved, how many are selected, whether a search is
 * still reading. §9.2 has why that caption is one fixed line rather than a heading that
 * grows, collapses or moves as the list does.
 *
 * ## One mode's history at a time
 *
 * The list is the conversations of the **mode the page behind it is in** — a work
 * conversation lists work history, a chat one lists chat history — because the two are
 * two ways of talking and mixing them makes a month of one bury the other. The foot
 * switch is how the lens moves: it opens a conversation on the other side, and this list
 * follows the conversation on screen rather than a filter of its own. A conversation's
 * mode is a fact about that conversation ([pi.kit.mob.data.SessionModeStore]), so a
 * file with no record — every conversation written before chat mode existed — reads as
 * work and stays in the list an install already had. The search and the count are the
 * lens's too: a search cannot find a conversation the list is not showing.
 *
 * ## A group heading is a fold
 *
 * The pinned shelf and every workspace or time heading can be tapped: the rows under
 * it fold away and come back. The state is a [SessionGroupCollapseState], optional
 * here and remembered for this screen's own life by default; a caller that hoists it
 * above `key(session)` also keeps the folds across a conversation switch. §13,
 * *Navigation* has the gesture and its motion.
 */
@Composable
fun SessionsScreen(
    session: PiAgentSession,
    /**
     * The list's scroll position, owned by the caller: this screen is rebuilt whenever the
     * conversation changes, and a position remembered here was rebuilt with it.
     */
    listState: LazyListState,
    onBack: () -> Unit,
    onOpened: () -> Unit,
    /**
     * Makes [PiAgentSession.SessionSummary]'s conversation the one on screen. The host
     * reads a saved conversation from its file and activates it — no process is started
     * until the first prompt — so this is a move between windows, and the conversation
     * that was answering keeps its own child.
     */
    onOpenConversation: (PiAgentSession.SessionSummary) -> Unit,
    /** Leaves the drawer for the settings page, which is reached from its foot. */
    onOpenSettings: () -> Unit,
    /**
     * The launch mode of the conversation this drawer belongs to, and the lens the list
     * is filtered by: only conversations recorded in this mode are drawn.
     */
    mode: AgentMode,
    /**
     * Opens a new conversation in the tapped mode, and reports whether it was created.
     *
     * The drawer's foot switch is this: tapping its other half starts the conversation
     * the reader asked for rather than converting the one behind the drawer. A mode a
     * *saved* conversation belongs to is changed from that conversation's row menu,
     * where the subject is named and a conversion cannot be mistaken for a filter —
     * the drawer's switch sits over a live transcript, and a tap there used to
     * relaunch that conversation's process and leave its cache keyed on a mode it no
     * longer ran in.
     */
    onNewConversationInMode: (AgentMode) -> Boolean,
    /**
     * The session file the conversation on screen is writing to.
     *
     * The one row in the list that is also a position: it is drawn filled, the way the
     * reference drawing marks the conversation being read, and tapping it is a
     * no-op rather than opening a second process on the file that is already open.
     */
    currentPath: String?,
    /**
     * Whether the drawer is out.
     *
     * The listing is refreshed on the closing/opening transition rather than only when
     * the conversation's file appears: a new conversation's file is written *by pi*
     * after the first prompt, and the file's appearance and the reader opening the
     * drawer are two moments that can arrive in either order. Checking on the way in is
     * the one moment the file is certain to be on disk and the drawer is certain to be
     * looked at.
     */
    open: Boolean,
    drawerVisible: Boolean,
    /**
     * Which group headings the reader has folded shut, and their state.
     *
     * Optional so the screen works from its caller unchanged: the default remembers a
     * state for this screen's own composition, which already survives a drawer close —
     * the panel stays composed once warmed ([ConversationDrawerState.reachable]). The
     * root hoists `historyListState` above `key(session)` for the same reason, and passes
     * the state backed by [pi.kit.mob.data.SessionGroupCollapseStore] here to keep the
     * folds across a conversation switch, a trip to another destination and a fresh
     * launch.
     */
    groupCollapse: SessionGroupCollapseState = remember { SessionGroupCollapseState() },
) {
    val text = strings
    // The first frame comes from the last listing, not from an empty list. The drawer is
    // rebuilt when the reader switches conversation (the chat page is keyed on the
    // session), and a drawer that starts empty draws its spinner and then its rows — on
    // a quick swipe back into it, a blank panel that fills in. The rows are the same
    // directory the scan below is about to read, so they are the right thing to draw
    // while it does; see `PiAgentSession.cachedSessionSummaries`.
    var summaries by remember {
        mutableStateOf<List<PiAgentSession.SessionSummary>>(session.cachedSessionSummaries())
    }
    var loading by remember { mutableStateOf(summaries.isEmpty()) }
    var query by remember { mutableStateOf("") }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    // A mode switch asked for while an answer is streaming: the process reads its
    // launch flags only at startup, so applying it would abort the turn. The same
    // question the workspace chip asks, held here because this is where the switch is.
    var pendingMode by remember { mutableStateOf<AgentMode?>(null) }
    // The page needs one string from the live conversation — the file the agent is
    // writing to — and nothing else. Collecting the whole state here would rebuild this
    // page on every streamed token (`ChatScreen` collects it for the transcript, where
    // that is the point); mapping first and dropping repeats means a turn in flight
    // invalidates nothing on this screen. The `initial` reads `.value` once, before the
    // first frame, which is the one place a `.value` read in composition is safe — it is
    // replaced by the collector's own first emission, and it is why the value is no
    // longer assigned to a state variable from the composition body.
    val activeSessionFileFlow = remember(session) {
        session.conversation.map { it.sessionFile }.distinctUntilChanged()
    }
    val activeSessionFile by activeSessionFileFlow.collectAsStateWithLifecycle(
        initialValue = remember(session) { session.conversation.value.sessionFile },
    )
    // The three dialogs are kept composed and opened by a flag: a dialog raised by
    // composing it (`target?.let { Dialog(show = true) }`) vanishes the frame its answer
    // clears the target, which skips Miuix's exit animation, and a title recomputed from
    // the live list reads "0 conversations" while the panel leaves. Each keeps its
    // subject in one state and its visibility in another — the shape the Files page's
    // preview sheet uses.
    // Which saved conversations are live *processes* right now. A live row is one tap
    // back to a conversation that is still answering, which is the thing that did not
    // exist while the app had one child.
    // Two states, not one: a row's dot says whether an answer is being written right now
    // (blue) or finished while the reader was elsewhere (green). "Live" — a process that
    // exists — is neither of those, and drawing it was the dot that appeared on every
    // conversation that merely had a child.
    val streamingPaths by session.host.streamingPaths.collectAsStateWithLifecycle()
    val unreadPaths by session.host.unreadPaths.collectAsStateWithLifecycle()
    val rowMenuAnchor = rememberPiMenuAnchor()
    var rowMenuTarget by remember { mutableStateOf<HistoryMenuTarget?>(null) }
    var rowMenuOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<PiAgentSession.SessionSummary?>(null) }
    var renameUp by remember { mutableStateOf(false) }
    var deleteTargets by remember {
        mutableStateOf<List<PiAgentSession.SessionSummary>>(emptyList())
    }
    var deleteUp by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    // A generated title is written into the session file after the drawer scanned it.
    // The host bumps this counter when that happens, and the scan below treats it as
    // one more reason to run, so the row changes from its first prompt without the
    // reader having to close and reopen anything.
    val listingRevision by session.host.sessionListingRevision.collectAsStateWithLifecycle()
    var matches by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var matchedQuery by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val toasts = LocalPiToast.current
    val haptics = LocalPiHaptics.current

    val committedOpen by rememberUpdatedState(open)
    val panelVisible by rememberUpdatedState(drawerVisible)
    // An empty cache starts warming on the first pull; otherwise defer stale listings
    // until an open is committed. Serial scans survive brief reversals without restarting.
    LaunchedEffect(session) {
        var scannedFor: Pair<Int, Int>? = null
        snapshotFlow {
            if (committedOpen || (panelVisible && summaries.isEmpty())) {
                Triple(reload, listingRevision, activeSessionFile)
            } else null
        }.filterNotNull().collect { (requestedReload, revision, path) ->
            val request = requestedReload to revision
            if (scannedFor != request || (path != null && summaries.none { it.path == path })) {
                if (summaries.isEmpty()) loading = true
                summaries = session.listSessions()
                loading = false
                scannedFor = request
            }
        }
    }
    LaunchedEffect(open) { if (!open) rowMenuOpen = false }

    // The mode a saved conversation belongs to; a file with no record is work.
    fun modeOf(path: String): AgentMode = session.host.sessionModes.modeFor(path)

    // The lens: this mode's conversations are the list, and the other mode's are not
    // drawn anywhere — the foot switch moves the lens by opening a conversation on the
    // other side, so there is no second place the other history could be reached from.
    // Keyed on the mode as well as the scan: switching sides recomposes the page and the
    // record of the conversation on screen decides this list, so both are inputs.
    val modeSessions = remember(summaries, mode) {
        sessionsInMode(summaries, mode) { path -> modeOf(path) }
    }

    // The content scan is expensive (a parse per message line, on conversations
    // that can be megabytes), so it waits for a pause in typing: the effect is
    // cancelled and restarted on every keystroke, and the delay before the work is
    // what debounces it.
    //
    // `searching` is raised *before* the delay, not after it: the filter's own title
    // match runs on the keystroke, so for the length of the wait `visible` can already be
    // empty and the page would say "nothing matches" — a claim about a scan that had not
    // started. Raised first, the whole wait is the "still reading" state it is.
    //
    // It reads this mode's conversations and not the directory: a search that found the
    // other side's file would offer a row the list refuses to draw, so its one job is
    // narrower than the scan's.
    LaunchedEffect(query, modeSessions) {
        val needle = query.trim()
        if (needle.length < MIN_SEARCH_CHARS || modeSessions.isEmpty()) {
            matches = emptyMap()
            matchedQuery = ""
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(SEARCH_DEBOUNCE_MS)
        matches = session.searchSessionContent(modeSessions, needle)
        matchedQuery = needle
        searching = false
    }

    // A snippet is shown only for the query it answered: while a new scan is
    // running the previous one's snippets would be highlighted against text that
    // does not contain what is in the field.
    val snippets = if (matchedQuery == query.trim()) matches else emptyMap()

    // The workspaces a conversation can have come from, so a group is headed by the name
    // the composer's chip shows rather than by a path segment: the list and the chat page
    // name the same folder the same way, which is what lets a reader recognise the one the
    // conversation came from.
    val context = LocalContext.current
    val settings by session.settingsStore.settings.collectAsStateWithLifecycle()
    val workspaces = rememberWorkspaceList(
        context = context,
        env = session.env,
        savedDefault = settings.defaultWorkspace,
    )
    val defaultWorkspacePath = settings.defaultWorkspace.ifBlank { session.env.workspacePath }

    val visible = remember(modeSessions, query, snippets) {
        if (query.isBlank()) {
            modeSessions
        } else {
            val needle = query.trim()
            modeSessions.filter {
                it.title.contains(needle, ignoreCase = true) || snippets.containsKey(it.path)
            }
        }
    }

    // The list's two levels, lifted out of `ConversationList` because selection reads
    // the same folds: the pinned shelf and the workspace/time sections the headings
    // draw. `today` is the chat buckets' midnight; work mode has no time buckets.
    val pinnedVisible = remember(visible) { visible.filter { it.pinned } }
    val today = if (mode == AgentMode.CHAT) startOfDay(System.currentTimeMillis()) else 0L
    val groups = remember(mode, visible, workspaces, defaultWorkspacePath, text, today) {
        historyGroups(
            mode = mode,
            sessions = visible.filterNot { it.pinned },
            workspaces = workspaces,
            defaultPath = defaultWorkspacePath,
            unknownLabel = text.sessions.groupUnknown,
            chatLabels = ChatGroupLabels(
                today = text.sessions.chatGroupToday,
                yesterday = text.sessions.chatGroupYesterday,
                week = text.sessions.chatGroupWeek,
                month = text.sessions.chatGroupMonth,
            ),
            chip = { label, _ -> label },
        )
    }
    // What Select-all can tick: only the rows the list is actually drawing. A folded
    // group's rows are out of sight, so they are out of the set until it unfolds.
    val selectablePaths = remember(pinnedVisible, groups, mode, groupCollapse.collapsedKeys) {
        selectableSessionPaths(pinnedVisible, groups, mode, groupCollapse.collapsedKeys)
    }

    fun exitSelection() {
        selecting = false
        selected = emptySet()
    }

    fun togglePinned(item: PiAgentSession.SessionSummary) {
        session.setPinned(item, !item.pinned)
        reload++
    }

    /** The mode's own name, as the settings page and the drawer's switch spell it. */
    fun modeName(value: AgentMode): String =
        if (value == AgentMode.CHAT) text.settings.modeChat else text.settings.modeWork

    /**
     * Converts one saved conversation to the other launch mode.
     *
     * A mode is a launch flag, so the process a conversation owns is what carries it.
     * The conversation **on screen** is converted by its own session, which records the
     * mode against its file and relaunches in place — and asks first while a turn is
     * running, because the relaunch ends that turn.
     *
     * Any other row is a file: its mode is recorded beside the session, and a live but
     * idle process for it is closed so the next open starts in the mode just chosen.
     * Closing rather than relaunching is the cheap answer — the transcript is on disk
     * and the reader is not looking at that conversation — and a conversation that is
     * *answering* is refused with the same sentence a delete is, because the process
     * cannot be converted while it is mid-turn.
     */
    fun switchRowMode(item: PiAgentSession.SessionSummary) {
        val target = if (modeOf(item.path) == AgentMode.CHAT) AgentMode.WORK else AgentMode.CHAT
        if (item.path == activeSessionFile) {
            if (session.turnInFlight) {
                pendingMode = target
                return
            }
            haptics.toggle(on = target == AgentMode.CHAT)
            session.switchMode(target)
            toasts?.show(text.sessions.modeSwitched(modeName(target)))
            reload++
            return
        }
        val live = session.host.sessionFor(item.path)
        if (live?.turnInFlight == true) {
            toasts?.show(text.sessions.switchWhileWorking)
            return
        }
        live?.let { session.host.closeConversation(it, interrupt = false) }
        session.host.sessionModes.setMode(item.path, target)
        haptics.toggle(on = target == AgentMode.CHAT)
        toasts?.show(text.sessions.modeSwitched(modeName(target)))
        reload++
    }

    // The drawer, in the shape the reference drawing gives it: the app's name at the
    // size of a page title, a search field under it, the conversations, and one control
    // at the foot.
    //
    // Not a `PiPage`. A page's bar is 48dp of chrome with a small title in it, and this
    // is not a page under a bar: it is a surface pulled over the conversation, and its
    // heading is the app's own name at twice a bar title's height. The one thing the bar
    // was still carrying here is `onBack`, which the drawer now owns — the system gesture
    // closes the panel rather than leaving the app.
    // The drawer's own handler is enabled only while the panel is out. It used to be
    // unconditional, and because the panel stays composed once opened, its callback
    // could outrank the chat page's exit handler for the rest of the session: back on
    // a closed drawer then did nothing, and the double-press exit was unreachable.
    // `enabled` makes the two handlers disjoint, so the dispatcher's order cannot
    // decide which one answers.
    BackHandler(enabled = drawerVisible, onBack = onBack)

    // The drawer, not a lazy item, retains the subject and its bounds through exit.
    val menu = rowMenuTarget
    if (menu != null) {
        fun takeAction(action: (PiAgentSession.SessionSummary) -> Unit) {
            if (!rowMenuOpen || !committedOpen || rowMenuTarget !== menu) return
            rowMenuOpen = false
            action(menu.item)
        }
        PiPopupMenu(
            show = rowMenuOpen && open,
            onDismissRequest = { rowMenuOpen = false },
            anchor = rowMenuAnchor,
            onDismissed = { rowMenuTarget = null },
        ) {
            PiMenuRow(
                title = text.sessions.rename,
                icon = MiuixIcons.Rename,
                onClick = { takeAction { renameTarget = it; renameUp = true } },
            )
            PiMenuRow(
                title = if (menu.item.pinned) text.sessions.unpin else text.sessions.pin,
                icon = if (menu.item.pinned) MiuixIcons.Unpin else MiuixIcons.Pin,
                onClick = { takeAction(::togglePinned) },
            )
            PiMenuRow(
                title = if (menu.mode == AgentMode.CHAT) text.sessions.switchToWorkMode else text.sessions.switchToChatMode,
                icon = MiuixIcons.Replace,
                onClick = { takeAction(::switchRowMode) },
            )
            PiMenuDivider()
            PiMenuRow(
                title = text.sessions.delete,
                icon = MiuixIcons.Delete,
                titleColor = MiuixTheme.colorScheme.error,
                onClick = {
                    takeAction {
                        deleteTargets = listOf(it)
                        deleteUp = true
                    }
                },
            )
        }
    }

    // The drawer is a surface pulled over the conversation, not a page: the window's own
    // insets are its only frame, so the panel reaches the window's last pixel and the list
    // and the settings pill carry the navigation strip as their own bottom padding instead.
    // A band of `surface` under the panel was the opaque strip that cut the last row.
    val navigationInset = WindowInsets.systemBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Bottom)
        .asPaddingValues()
        .calculateBottomPadding()

    // The drawer is a panel rather than a page, so it needs a backdrop of its own:
    // the base is the panel's `background`, not the page's `surface`, and the layer
    // records the heading, search field and conversation list. The two foot controls
    // are siblings of that layer, not inside it — a glass control that samples its
    // own recording is the RenderThread stack overflow §13 documents.
    val drawerBackdrop = rememberPiBackdrop(MiuixTheme.colorScheme.background)

    Box(
        Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.background),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .then(
                    if (drawerBackdrop != null) {
                        Modifier.layerBackdrop(drawerBackdrop)
                    } else {
                        Modifier
                    },
                )
                // Top and sides only: the strip is spent by the list's content padding
                // and the pill's own margin, both of which can be scrolled or moved,
                // where a padding here would end the panel above the handle.
                .windowInsetsPadding(
                    WindowInsets.systemBars
                        .union(WindowInsets.displayCutout)
                        .only(
                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                        ),
                ),
        ) {
            // The width the heading's discs occupy, so the wordmark can never run
            // under them. The discs are siblings of this row rather than its children
            // (see the overlay below), so the row has to reserve their band itself; at
            // the default font scale the 26dp mark is 84.5dp wide and the three selection
            // discs plus their 4dp gaps are 128dp, which on a 295dp panel leaves the mark
            // 42dp of air. A narrower panel gives the mark less: its incoming width is
            // the constraint that shrinks it, and `Icon` draws through `ContentScale.Fit`,
            // so it letterboxes rather than distorts.
            val headingActionsWidth = if (selecting) {
                DRAWER_ACTION_SIZE * 3 + ACTION_GAP * 2
            } else {
                DRAWER_ACTION_SIZE
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // The heading keeps the height of the old 48dp icon-button band even
                    // though those controls are no longer in this row: the glass discs
                    // are siblings of the recording and are centred on the same band,
                    // and letting the row collapse would pull the count and the search
                    // field up by the height the plain IconButtons used to spend.
                    .padding(
                        start = HEADING_GUTTER,
                        end = HEADING_GUTTER + headingActionsWidth,
                        top = 6.dp,
                    )
                    .heightIn(min = HEADING_ACTION_BAND),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The app's name is the pixel wordmark the launcher and the setup
                // screen already use, not a typeset "PiKit": the heading is where the
                // reader connects the drawer to the icon they tapped. It is drawn at
                // 26dp rather than a page title's size — the mark identifies the panel,
                // and the list under it is what the panel is for — and 54.6:16.8 makes
                // the mark 84.5dp wide. It is fixed rather than following the font
                // scale: at 2x the wordmark would run under the action discs, which do
                // not scale either. The mark is an image, not a line of text.
                Icon(
                    painter = painterResource(R.drawable.ic_pi_wordmark),
                    // The text this replaced was read aloud as the app's name; the
                    // wordmark has to keep saying it to a screen reader.
                    contentDescription = text.root.appName,
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .height(HEADING_WORDMARK_HEIGHT)
                        .width(HEADING_WORDMARK_HEIGHT * WORDMARK_ASPECT),
                )
            }

            // What the list is doing, under the heading and in the search field's own
            // column. The line is always drawn — an empty one holds its height — because a
            // sentence that came and went would move the field and every row under it by a
            // line, which is the jump `PiPage` reserves its subtitle line to avoid.
            Text(
                text = when {
                    selecting -> text.sessions.selected(selected.size)
                    loading -> text.sessions.loading
                    // The scan has no progress to report — it is one file at a time and
                    // the count is not known — so the line says what is happening rather
                    // than how far along it is. Without it a slow scan is
                    // indistinguishable from an empty result.
                    searching -> text.sessions.searching
                    // The lens's count, not the directory's: the list shows one mode's
                    // history, and a caption counting the other side's rows would describe
                    // a list that is not on screen.
                    else -> text.sessions.saved(modeSessions.size)
                },
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HEADING_GUTTER, end = HEADING_GUTTER)
                    .padding(top = 2.dp, bottom = 8.dp),
            )

            // The search field is a permanent row rather than a magnifier that opens one:
            // the reference drawing's first row is a place to type, and a drawer that
            // needs a tap before it can be searched reads as a list with no way into it.
            // The library's `SearchBar` is still not used — its expanded state is a
            // results surface, and this field narrows the list in place.
            TextField(
                cornerRadius = PiCorner.radius,
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HEADING_GUTTER, end = HEADING_GUTTER, bottom = 8.dp)
                    .piFieldHeightForPlaceholder(),
                label = text.sessions.searchHint,
                useLabelAsPlaceholder = true,
                singleLine = true,
                // No focus ring: see `piFieldColors`.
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
                    if (query.isNotEmpty()) {
                        ClearFieldButton(
                            onClick = { query = "" },
                            contentDescription = text.common.clear,
                        )
                    }
                },
            )

            // The list passes under the field rather than starting beneath it: a row
            // that has been scrolled to the top was cut by the field's own edge, which
            // is the seam this drawer's reference drawing spends the same 16dp hiding.
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when {
                    loading -> Box(
                        Modifier.fillMaxWidth().fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }

                    // A scan that has not answered yet is not an empty result. The list
                    // used to say "nothing matches" for as long as the scan ran, which is
                    // a claim about a search that was still reading files.
                    searching && visible.isEmpty() -> Box(
                        Modifier.fillMaxWidth().fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        SearchingNote(label = text.sessions.searching)
                    }

                    // Three ways an empty list can happen, and they are not the same claim: no
                    // conversation has ever been saved, this mode has none while the other
                    // does, or the search found nothing in a list that is not empty.
                    visible.isEmpty() -> SessionsNote(
                        title = when {
                            summaries.isEmpty() -> text.sessions.emptyHeading
                            modeSessions.isEmpty() -> text.sessions.emptyModeHeading
                            else -> text.sessions.nothingMatches(query)
                        },
                        body = when {
                            summaries.isEmpty() -> text.sessions.empty
                            modeSessions.isEmpty() -> text.sessions.emptyModeBody
                            else -> text.sessions.searchEmptyNote
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    else -> ConversationList(
                        pinned = pinnedVisible,
                        groups = groups,
                        collapse = groupCollapse,
                        text = text,
                        mode = mode,
                        selecting = selecting,
                        selected = selected,
                        snippets = snippets,
                        currentPath = currentPath,
                        showTimes = settings.showHistoryTime,
                        onToggle = { path ->
                            selected = if (path in selected) selected - path else selected + path
                        },
                        // No question and no interruption: a conversation that is live is
                        // switched to and keeps its answer, and one that is not is opened as
                        // a second process in the directory its session file records. The
                        // dialog that used to stand here asked whether to throw an answer
                        // away, which is a cost this design does not charge.
                        streamingPaths = streamingPaths,
                        unreadPaths = unreadPaths,
                        onOpen = { item ->
                            if (item.path != activeSessionFile) onOpenConversation(item)
                            onOpened()
                        },
                        // The row stays lit until the panel's exit has finished: the
                        // menu is the row's action surface, and a subject that loses
                        // its highlight while the panel is still folding away reads
                        // as two unrelated animations.
                        menuPath = rowMenuTarget?.item?.path?.takeIf { open },
                        onMenu = { item, bounds ->
                            if (open) {
                                rowMenuTarget = HistoryMenuTarget(item, modeOf(item.path))
                                rowMenuAnchor.bounds = bounds
                                rowMenuOpen = true
                            }
                        },
                        bottomInset = navigationInset,
                        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                        listState = listState,
                    )
                }
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(LIST_FADE)
                        .background(
                            // Three stops, like the chat page's own fades: a row that
                            // crosses this loses most of its contrast in the first third
                            // instead of appearing to be cut by the field's edge. The
                            // colour is the panel's `background`, not the card's
                            // `surface`: the panel is the step from the chat card behind
                            // it, and a fade in the card's colour erased that step under
                            // the field.
                            Brush.verticalGradient(
                                0f to MiuixTheme.colorScheme.background,
                                0.45f to MiuixTheme.colorScheme.background.copy(alpha = 0.55f),
                                1f to Color.Transparent,
                            ),
                        ),
                )
            }
        }

        // The heading's actions are siblings of the recording, not children of it.
        // `GlassIconButton` samples `drawerBackdrop`; a control inside the layer that
        // records it makes `RenderNode::prepareTreeImpl` recurse until the RenderThread
        // stack overflows (docs/UI.md, red line 1; ARCHITECTURE §13). The row repeats the
        // panel's top and horizontal insets and the heading's 6dp top padding, so the
        // discs centre on the same 48dp band the plain `IconButton`s occupied; the 20dp
        // end gutter lines them up with the search field's trailing edge.
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(
                    WindowInsets.systemBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                .padding(top = 6.dp, end = HEADING_GUTTER)
                .heightIn(min = HEADING_ACTION_BAND),
            horizontalArrangement = Arrangement.spacedBy(ACTION_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecting) {
                // The three answers selection mode has, in the bar's own order:
                // everything, then what happens to it, then out. The list is the same
                // list, so the control that starts a selection and the controls that
                // end one stand in the same place.
                // The rows the list draws — a folded group's rows are out of sight,
                // so they are not rows this button can tick (see
                // [selectableSessionPaths]). Rows selected before their group was
                // folded stay in the set and in the header's count.
                val visiblePaths = selectablePaths
                val allVisibleSelected =
                    visiblePaths.isNotEmpty() && visiblePaths.all { it in selected }
                DrawerActionButton(
                    glyph = MiuixIcons.SelectAll,
                    // One glyph for both answers, told apart by the accent: the
                    // library's set has a check-the-list mark and no un-check one, and
                    // the state a reader needs from this button is "what will the tap
                    // do", which the tint says and the spoken description says out
                    // loud.
                    description = if (allVisibleSelected) {
                        text.sessions.deselectAll
                    } else {
                        text.sessions.selectAll
                    },
                    tint = if (allVisibleSelected) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onBackground
                    },
                    enabled = visiblePaths.isNotEmpty(),
                    backdrop = drawerBackdrop,
                    onClick = {
                        // Select-all is a mode flip too: from here every visible row is
                        // either in the set or out of it, and the button's tint says
                        // which answer the tap gave. The buzz belongs to that
                        // transition, not to the redraw.
                        haptics.toggle(on = !allVisibleSelected)
                        selected = if (allVisibleSelected) {
                            selected - visiblePaths
                        } else {
                            selected + visiblePaths
                        }
                    },
                )
                DrawerActionButton(
                    glyph = MiuixIcons.Delete,
                    description = text.sessions.deleteSelected,
                    enabled = selected.isNotEmpty(),
                    backdrop = drawerBackdrop,
                    onClick = {
                        deleteTargets = summaries.filter { it.path in selected }
                        deleteUp = true
                    },
                )
                DrawerActionButton(
                    glyph = MiuixIcons.Close,
                    description = text.sessions.cancelSelection,
                    backdrop = drawerBackdrop,
                    onClick = {
                        // Leaving selection is the same kind of answer as entering
                        // it: a mode that was on is now off. `exitSelection` is also
                        // called once a delete completes, which is a result rather
                        // than a press, so the buzz stays at this tap.
                        haptics.toggle(on = false)
                        exitSelection()
                    },
                )
            } else {
                DrawerActionButton(
                    glyph = MiuixIcons.SelectAll,
                    description = text.sessions.select,
                    // The list on screen, not the directory: the other mode's
                    // conversations cannot be selected from here, so a lens with
                    // nothing in it is not a selection the reader can do anything
                    // with. A search narrows it further, and selecting the matches is
                    // exactly what this button is for.
                    enabled = selectablePaths.isNotEmpty(),
                    backdrop = drawerBackdrop,
                    onClick = {
                        // The entry into selection is the mode flip a reader feels
                        // for: the whole list changes shape under the finger, and the
                        // glass disc's fill is too small to carry that alone. Select-all
                        // and the close button answer the same way; the delete button
                        // is an action and stays silent.
                        haptics.toggle(on = true)
                        selecting = true
                    },
                )
            }
        }

        // The drawer's foot is the conversation's two permanent choices, one at each
        // edge: the launch mode it belongs to on the leading side, where a profile
        // strip used to stand, and the way into the settings on the trailing side as a
        // disc with no word under it. Both float over the list rather than being rows
        // of it, which is what keeps the last conversation scrollable clear of them.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                // The strip is the controls' own margin, not the panel's: it keeps
                // them above the gesture handle now that the panel reaches the
                // window's last pixel.
                .padding(
                    start = HEADING_GUTTER,
                    end = HEADING_GUTTER,
                    bottom = 40.dp + navigationInset,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PiModeSwitch(
                mode = mode,
                // A tap (or a drag's release) on the other half starts a *new*
                // conversation in that mode. The switch is a starting point rather
                // than a conversion: it sits over a live transcript, and the old
                // behaviour — record the mode and relaunch this conversation's
                // process — is what made an accidental tap rewrite the mode of a
                // history entry. The conversation being read keeps its mode; its row
                // menu is where it changes.
                onModeChange = { wanted -> onNewConversationInMode(wanted) },
                text = text,
                backdrop = drawerBackdrop,
            )
            Spacer(Modifier.weight(1f))
            SettingsDisc(
                description = text.settings.title,
                onClick = onOpenSettings,
                backdrop = drawerBackdrop,
            )
        }
    }

    // The drawer's windows are composed *outside* the recorded panel (they are siblings
    // of the Column above), so they may sample it: providing the backdrop here is what
    // makes the rename, delete and mode questions OS4 glass over the drawer instead of
    // opaque platform windows. A glass dialog renders in the root Scaffold, so it never
    // enters the layer it samples.
    CompositionLocalProvider(LocalPiBackdrop provides drawerBackdrop) {
    // The mode conversion's interruption question, in the same shape as the workspace
    // chip's: a mode is a launch flag, so converting a conversation that is answering
    // ends its turn. The only way here is the row menu's mode row — the drawer's foot
    // switch starts a new conversation and never asks.
    InterruptTurnDialog(
        show = pendingMode != null,
        text = text,
        title = text.sessions.modeSwitchInterruptTitle,
        body = text.sessions.modeSwitchInterruptBody,
        confirm = text.sessions.modeSwitchInterruptConfirm,
        onDismiss = { pendingMode = null },
        onConfirm = {
            val wanted = pendingMode
            pendingMode = null
            if (wanted != null) {
                haptics.toggle(on = wanted == AgentMode.CHAT)
                session.switchMode(wanted, interrupt = true)
                toasts?.show(text.sessions.modeSwitched(modeName(wanted)))
                reload++
            }
        },
    )

    // All three are composed for as long as the page is; `show` is what changes, so the
    // panel animates out with its subject still on screen (see the state block above).
    RenameDialog(
        show = renameUp,
        text = text,
        initial = renameTarget?.let { if (it.hasExplicitName) it.title else "" }.orEmpty(),
        isActive = renameTarget != null && renameTarget?.path == activeSessionFile,
        onDismiss = { renameUp = false },
        onConfirm = { name ->
            val target = renameTarget ?: return@RenameDialog
            renameUp = false
            scope.launch {
                session.renameSession(target, name)
                    .onFailure {
                        toasts?.show(text.sessions.renameFailed(it.message.orEmpty()))
                    }
                reload++
            }
        },
    )

    DeleteConfirm(
        show = deleteUp,
        text = text,
        targets = deleteTargets,
        onDismiss = { deleteUp = false },
        onConfirm = {
            val targets = deleteTargets
            deleteUp = false
            exitSelection()
            scope.launch {
                // A live conversation owns its file while it runs: pi appends to it, so
                // unlinking it would leave a process writing into nothing. The close is
                // asked for first — and a conversation that is *answering* refuses it, in
                // which case the delete is refused with the sentence that says why.
                val live = targets.mapNotNull { session.host.sessionFor(it.path) }
                if (live.any { it.turnInFlight }) {
                    toasts?.show(text.sessions.switchWhileWorking)
                    reload++
                    return@launch
                }
                live.forEach { session.host.closeConversation(it, interrupt = true) }
                session.deleteSessions(targets)
                    .onSuccess { removed ->
                        if (removed < targets.size) {
                            toasts?.show(
                                text.sessions.partiallyDeleted(removed, targets.size),
                            )
                        } else if (removed > 0) {
                            // The row's exit is the visual answer; the toast is the
                            // sentence that survives it, especially for a bulk delete
                            // whose rows were already out of view.
                            toasts?.show(text.sessions.deleted(removed))
                        }
                    }
                    .onFailure { error ->
                        // A refusal because the agent is mid-turn is not a disk
                        // failure, and the sentence for it is in the catalogs;
                        // `deleteFailed` would print a process-language reason
                        // ("the agent is still working on this session") the
                        // reader cannot act on.
                        toasts?.show(
                            if (error is TurnInFlightException) {
                                text.sessions.switchWhileWorking
                            } else {
                                text.sessions.deleteFailed(error.message.orEmpty())
                            },
                        )
                    }
                reload++
            }
        },
    )
    }
}

/**
 * The conversations, grouped, with the pinned group first.
 *
 * Pinned and unpinned are two groups under two small headings rather than one flat list
 * with a glyph stuck on every pinned title: the grouping says it once, at the heading,
 * where a mark on every row fought the title for attention. A pinned row also carries a
 * pin of its own, because the heading scrolls away and the mark on the row does not.
 *
 * A row is a flat run of text on the panel's own surface. The pinned run used to be
 * tinted in the scheme's secondary container to say where it began, and that tint is
 * gone with the outlines: the list's one fill says **which row is in question**, and it
 * has two causes rather than two colours — the conversation the page behind the drawer
 * is showing, and the row whose action menu is open. Two shades of "this one" would be
 * a list with two highlights where it only ever has one answer; the menu's own dim and
 * its position over the row are what say which cause is the live one.
 *
 * **A row paints no state while it is *held*, and that is the same rule read from the
 * other end.** The library's press indication is a light that follows the *finger*, and
 * the finger is not what this list is about: a hold opens a menu that stays after the
 * finger leaves, with a dim over the list, so the light it painted lit nothing and said
 * the wrong thing — it made the row the subject of the press at the moment the press
 * stopped being the subject. Measured on a hold that opened a menu, sampled from a
 * `screencap` at density 2.625: the held row read rgb(22) where its neighbours read
 * rgb(14) under the panel's dim, and fell back to 14 when the long press was accepted,
 * so the panel was lit for part of its own opening and dark for the rest. The hold is
 * acknowledged where the transcript acknowledges one (§7.3): by the platform's
 * long-press haptic, at the moment the menu is decided. A plain tap is answered by the
 * conversation it opens, which is a whole page of feedback rather than a flash.
 *
 * The pinned shelf is announced by its own heading, and every section below it carries
 * its heading too: a workspace in work mode, the mode itself in chat mode. The heading
 * is what names a run of rows, and its count says how many that run holds.
 *
 * **A group heading is a disclosure.** It is the same control the transcript's three
 * disclosures are: the whole row answers a tap, a chevron turns to say whether the
 * group is open, and the spoken label says what the tap will do. Its state is the
 * [SessionGroupCollapseState] the screen passes in, keyed by the group's identity so
 * the folds outlive the list recompositions a search or a rescan starts. A folded
 * heading keeps the count of the rows it holds: the count is a fact about the group,
 * not about how much of it is unfolded.
 */
@Composable
private fun ConversationList(
    pinned: List<PiAgentSession.SessionSummary>,
    groups: List<SessionGroup>,
    collapse: SessionGroupCollapseState,
    /** The list's scroll position, owned by the root so a rebuild keeps it. */
    listState: LazyListState,
    text: Strings,
    /** The launch mode the list is showing, which decides how its sections are named. */
    mode: AgentMode,
    selecting: Boolean,
    selected: Set<String>,
    snippets: Map<String, String>,
    /** Whether each row draws its date and time in the trailing lane. */
    showTimes: Boolean,
    /** The saved conversations that are live processes right now. */
    streamingPaths: Set<String>,
    unreadPaths: Set<String>,
    /** The session file on screen: its row is the one drawn filled. */
    currentPath: String?,
    onToggle: (String) -> Unit,
    onOpen: (PiAgentSession.SessionSummary) -> Unit,
    menuPath: String?,
    onMenu: (PiAgentSession.SessionSummary, Rect) -> Unit,
    /** The navigation strip the panel now draws through, as the list's own end padding. */
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val collapsedKeys = collapse.collapsedKeys
    val scope = rememberCoroutineScope()

    // A group that has just been unfolded is the only place an entering row gets a
    // fade. `Modifier.animateItem` replays its appearance animation every time an item
    // enters composition — for a lazy list, every time a row scrolls back into view —
    // which is why entry stays off everywhere else in this list. Scoping the fade to
    // the length of one opening keeps what the unfold needs without the scroll replay
    // that would make the whole drawer flicker.
    var unfolding by remember { mutableStateOf(emptySet<String>()) }
    val unfoldingNow = unfolding
    // One generation per group: reopening inside the previous 300 ms window must not
    // have its fade cut short when the older job's delay expires.
    val unfoldTokens = remember { mutableMapOf<String, Int>() }
    fun toggleGroup(key: String) {
        val nowCollapsed = collapse.toggle(key)
        if (nowCollapsed) {
            unfoldTokens[key] = (unfoldTokens[key] ?: 0) + 1
            unfolding = unfolding - key
        } else {
            val token = (unfoldTokens[key] ?: 0) + 1
            unfoldTokens[key] = token
            unfolding = unfolding + key
            scope.launch {
                delay(UNFOLD_FADE_MS)
                if (unfoldTokens[key] == token) unfolding = unfolding - key
            }
        }
    }

    LazyColumn(
        state = listState,
        // The drawer's body, so it takes the panel's elastic end: the list is short after
        // the first conversation and long after a month of them, and the first case is the
        // one Compose's own effect skips. See `piOverScroll`.
        modifier = modifier.piOverScroll(),
        // Room at the end for the settings pill, which floats over the last rows: without
        // it the final conversation is the one under the control that leaves the list. The
        // strip is added here rather than around the panel: the list draws through it, and
        // its rows have to be able to scroll clear of the gesture handle.
        //
        // The top is the fade's own height. The fade exists to dissolve a row that
        // scrolls *under* the search field, and at rest there is no such row; without
        // this padding the first group heading sat inside the 20dp gradient and read as
        // blurred — its top half washed into the panel. Reserving the strip keeps the
        // first row at full contrast while a scrolled one still crosses the ramp.
        contentPadding = PaddingValues(top = LIST_FADE, bottom = LIST_BOTTOM + bottomInset),
        // A row is a run of text with its own inset now, not a card with an outline, so the
        // gap between two of them is the room the rows already carry — 2dp keeps two
        // highlighted rows from merging into one when they happen to be neighbours.
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (pinned.isNotEmpty()) {
            val pinnedCollapsed = PINNED_GROUP_COLLAPSE_KEY in collapsedKeys
            item(key = "heading-pinned") {
                GroupHeading(
                    heading = text.sessions.pinned,
                    name = text.sessions.pinned,
                    collapsed = pinnedCollapsed,
                    strings = text,
                    onToggle = { toggleGroup(PINNED_GROUP_COLLAPSE_KEY) },
                    // The heading carries the rows' placement spring too: without it a
                    // heading jumps to its new offset on the first frame while the
                    // rows it leads glide there after it, leaving a gap that closes
                    // over the next 200 ms. Entry stays off (it is not an unfolding);
                    // its exit is the list's own fade for a heading that goes away.
                    modifier = Modifier.animateItem(
                        fadeInSpec = null,
                        placementSpec = GlassMotion.springOf(damping = 1f, response = 0.2f),
                        fadeOutSpec = GlassMotion.springOf(damping = 0.95f, response = 0.2f),
                    ),
                )
            }
            if (!pinnedCollapsed) {
                items(pinned, key = { it.path }) { item ->
                    ConversationRow(
                        item = item,
                        text = text,
                        selecting = selecting,
                        checked = item.path in selected,
                        snippet = snippets[item.path],
                        streaming = item.path in streamingPaths,
                        unread = item.path in unreadPaths,
                        pinned = true,
                        current = item.path == currentPath,
                        showTime = showTimes,
                        actionsUp = item.path == menuPath,
                        onToggleChecked = { onToggle(item.path) },
                        onOpen = { onOpen(item) },
                        onMenu = { bounds -> onMenu(item, bounds) },
                        modifier = historyRowModifier(
                            entering = PINNED_GROUP_COLLAPSE_KEY in unfoldingNow,
                        ),
                    )
                }
            }
        }
        groups.forEach { group ->
            val groupKey = group.collapseKey(mode)
            val groupCollapsed = groupKey in collapsedKeys
            item(key = "workspace-" + group.key) {
                GroupHeading(
                    heading = text.sessions.groupTitle(group.label, group.sessions.size),
                    name = group.label,
                    collapsed = groupCollapsed,
                    strings = text,
                    onToggle = { toggleGroup(groupKey) },
                    modifier = Modifier.animateItem(
                        fadeInSpec = null,
                        placementSpec = GlassMotion.springOf(damping = 1f, response = 0.2f),
                        fadeOutSpec = GlassMotion.springOf(damping = 0.95f, response = 0.2f),
                    ),
                )
            }
            if (!groupCollapsed) {
                items(group.sessions, key = { it.path }) { item ->
                    ConversationRow(
                        item = item,
                        text = text,
                        selecting = selecting,
                        checked = item.path in selected,
                        snippet = snippets[item.path],
                        streaming = item.path in streamingPaths,
                        unread = item.path in unreadPaths,
                        pinned = false,
                        current = item.path == currentPath,
                        showTime = showTimes,
                        actionsUp = item.path == menuPath,
                        onToggleChecked = { onToggle(item.path) },
                        onOpen = { onOpen(item) },
                        onMenu = { bounds -> onMenu(item, bounds) },
                        modifier = historyRowModifier(
                            entering = groupKey in unfoldingNow,
                        ),
                    )
                }
            }
        }
    }
}

/**
 * The list's one row motion.
 *
 * A removed conversation leaves on the library's popup exit spring instead of vanishing
 * between two frames, and the rows below it take their new places on a critically
 * damped spring. Entry stays off for ordinary rows: a lazy row that replayed an
 * entrance every time it scrolled back would flicker the whole drawer. Placement has
 * to be on: with it off the rows below snap up on the frame the row is removed, so for
 * the length of the exit the fading title and its successor are drawn in one rectangle
 * — two titles in one place.
 *
 * The one time a row may fade in is a group that has just been unfolded ([entering]):
 * those rows are new because the reader asked for them, not because the list
 * scrolled, so the fade is scoped to that opening by the caller's short window.
 */
private fun LazyItemScope.historyRowModifier(entering: Boolean): Modifier = Modifier.animateItem(
    fadeInSpec = if (entering) GlassMotion.fadeIn() else null,
    placementSpec = GlassMotion.springOf(damping = 1f, response = 0.2f),
    fadeOutSpec = GlassMotion.springOf(damping = 0.95f, response = 0.2f),
)

/**
 * A group's heading: a small word at the list's own gutter, and the fold's control.
 *
 * The library's `SmallTitle` measures 28dp on each side, which is the settings pages'
 * gutter and not this list's — a heading two steps in from the rows it heads reads as
 * another row. Drawn here so the heading and the row titles below it begin on one
 * column.
 *
 * The heading is the control that folds its group ([SessionGroupCollapseState]): a
 * tap anywhere on the row toggles, and the trailing chevron turns to say which state
 * the group is in. It is the transcript's [DisclosureChevron] — the same 16dp stroke,
 * turning 180° on the same disclosure spring — so a fold in the drawer is the same gesture
 * as a fold in a conversation. The arrow is decoration (`contentDescription = null`);
 * the row's own semantics carry the name and count through its text, the control's
 * verb through `onClickLabel` and the state through `stateDescription`, both from the
 * string catalog.
 *
 * [name] is the group's name without its count: the `onClickLabel` says "Collapse
 * app", not "Collapse app · 3".
 */
@Composable
private fun GroupHeading(
    heading: String,
    name: String,
    collapsed: Boolean,
    strings: Strings,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = Modifier
            .then(modifier)
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                stateDescription = if (collapsed) {
                    strings.sessions.groupCollapsed
                } else {
                    strings.sessions.groupExpanded
                }
            }
            // Like the rows it heads, the heading paints no press: the chevron's turn
            // and the fold itself are the answer to the tap. The row is the target.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = if (collapsed) {
                    strings.sessions.expandGroup(name)
                } else {
                    strings.sessions.collapseGroup(name)
                },
                onClick = onToggle,
            )
            .padding(start = HEADING_GUTTER, end = HEADING_GUTTER)
            .padding(top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = heading,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        DisclosureChevron(
            expanded = !collapsed,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}


/** One section of the history list, as a heading draws it. */
internal data class SessionGroup(
    /** Stable across a recomposition and unique in the list: the workspace's path, or the mode. */
    val key: String,
    /** The heading's name: a workspace in work mode, the mode's own name in chat. */
    val label: String,
    val sessions: List<PiAgentSession.SessionSummary>,
)

/**
 * The conversations the drawer lists for [mode] — the lens, as one pure rule.
 *
 * A conversation belongs to one of the two worlds (its own file's record, or work when
 * it has none), and the drawer shows the world of the conversation on screen. The
 * *record* decides and not the conversation's live state: a row is a file, and a file
 * outlives the process that wrote it. [modeOf] is the caller's reader of that record
 * (`SessionModeStore.modeFor`), passed in so this stays testable without a store.
 *
 * Order is the caller's: the scan already sorted the listing, and this only removes.
 */
internal fun sessionsInMode(
    sessions: List<PiAgentSession.SessionSummary>,
    mode: AgentMode,
    modeOf: (String) -> AgentMode,
): List<PiAgentSession.SessionSummary> = sessions.filter { modeOf(it.path) == mode }

/** The four fixed headings of chat history; a month names itself. */
internal data class ChatGroupLabels(
    val today: String,
    val yesterday: String,
    val week: String,
    val month: String,
)

/**
 * The sections the drawer draws for [mode], pinned rows excluded (the caller owns the
 * pinned shelf).
 *
 * Work mode groups its conversations by the workspace each one ran in. Chat mode does
 * not: it loads no `AGENTS.md`, no tools and no workspace files (§17), and a chat
 * conversation converted from work still carries the old project's `cwd` in its session
 * file. Grouping that row under the project it was converted from would put a workspace
 * back into a mode whose promise is that it has none, so chat rows are grouped by
 * **time** — today, yesterday, the last week, the last month, then the month itself —
 * which is a fact about the conversation rather than about a folder it no longer has.
 */
internal fun historyGroups(
    mode: AgentMode,
    sessions: List<PiAgentSession.SessionSummary>,
    workspaces: List<Workspace>,
    defaultPath: String,
    unknownLabel: String,
    chatLabels: ChatGroupLabels,
    chip: (String, Boolean) -> String,
    now: Long = System.currentTimeMillis(),
): List<SessionGroup> = when (mode) {
    AgentMode.WORK -> sessionGroups(sessions, workspaces, defaultPath, unknownLabel, chip)
    AgentMode.CHAT -> chatGroups(sessions, chatLabels, now)
}

/** The chat list's sections, in the order the already-sorted list arrives. */
private fun chatGroups(
    sessions: List<PiAgentSession.SessionSummary>,
    labels: ChatGroupLabels,
    now: Long,
): List<SessionGroup> {
    if (sessions.isEmpty()) return emptyList()
    val day = 86_400_000L
    val today = startOfDay(now)
    // One calendar and one formatter for the whole bucket pass: it runs on every
    // keystroke in the drawer's search field, once per session, and the old body
    // built a Calendar per session and a SimpleDateFormat per month row.
    val calendar = Calendar.getInstance()
    val monthFormat = SimpleDateFormat("LLLL yyyy", Locale.getDefault())
    val groups = LinkedHashMap<String, Pair<String, MutableList<PiAgentSession.SessionSummary>>>()
    for (session in sessions) {
        val diff = ((today - startOfDay(session.modifiedAt, calendar)).coerceAtLeast(0) / day).toInt()
        val heading = when {
            diff == 0 -> "chat-today" to labels.today
            diff == 1 -> "chat-yesterday" to labels.yesterday
            diff < 7 -> "chat-week" to labels.week
            diff < 30 -> "chat-month" to labels.month
            else -> {
                val month = monthFormat.format(Date(session.modifiedAt))
                "chat-month-$month" to month
            }
        }
        groups.getOrPut(heading.first) { heading.second to mutableListOf() }
            .second.add(session)
    }
    return groups.map { (key, value) ->
        SessionGroup(key = key, label = value.first, sessions = value.second)
    }
}

/** Local midnight of [time], the unit a "today" heading is counted in. */
private fun startOfDay(time: Long, calendar: Calendar = Calendar.getInstance()): Long = calendar.apply {
    timeInMillis = time
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

/**
 * The conversations by the workspace they came from, most recently used group first.
 *
 * The grouping key is the `cwd` pi recorded in the session file, which is the only place
 * a saved conversation says where it was started — so this works for a conversation from
 * before the app had a workspace picker too, and for one started by a `pi` typed in the
 * terminal.
 *
 * A directory that is no longer a workspace still gets a group, labelled by its last path
 * segment: a conversation from a folder the reader deleted is one they may still want to
 * read, and hiding it because its workspace left the list would be a history page that
 * loses conversations. A file with no recorded directory goes to the one group with no
 * path at all.
 *
 * Order: the group holding the most recently modified conversation first. Within a group
 * the order is the list's own — pinned removed, then by modification time — because the
 * caller hands them over already sorted.
 */
internal fun sessionGroups(
    sessions: List<PiAgentSession.SessionSummary>,
    workspaces: List<Workspace>,
    defaultPath: String,
    unknownLabel: String,
    chip: (String, Boolean) -> String,
): List<SessionGroup> {
    if (sessions.isEmpty()) return emptyList()
    val groups = LinkedHashMap<String, MutableList<PiAgentSession.SessionSummary>>()
    for (session in sessions) {
        val path = session.workspace.orEmpty()
        // One directory has several spellings; a `cwd` in another one belongs in the
        // same section, not a second section with the same heading.
        val key = when {
            path.isBlank() -> path
            else -> workspaces.firstOrNull { sameDirectory(it.path, path) }?.path
                ?: groups.keys.firstOrNull { it.isNotBlank() && sameDirectory(it, path) }
                ?: path
        }
        groups.getOrPut(key) { mutableListOf() }.add(session)
    }
    return groups.map { (path, items) ->
        val workspace = if (path.isBlank()) null else workspaces.firstOrNull { sameDirectory(it.path, path) }
        val label = when {
            path.isBlank() -> unknownLabel
            // The name the composer's *menu* gives it, `（默认）` included: the headings
            // are a list, and a list is where the mark belongs. The chip above the composer
            // is the one place that says the folder's own name alone.
            workspace != null -> chip(workspace.label, sameDirectory(path, defaultPath))
            else -> java.io.File(path).name.ifBlank { path }
        }
        SessionGroup(
            key = path.ifBlank { "unknown" },
            label = label,
            sessions = items,
        )
    }.sortedWith(
        compareByDescending<SessionGroup> { group ->
            group.sessions.maxOfOrNull { it.modifiedAt } ?: 0L
        },
    ).sortedBy { group ->
        // The group with no recorded directory is last whatever its timestamps: it is the
        // one group a reader cannot name, and sorting it to the top would push the
        // workspaces they recognise below a heading that says "somewhere".
        if (group.key == "unknown") 1 else 0
    }
}

private data class HistoryMenuTarget(
    val item: PiAgentSession.SessionSummary,
    val mode: AgentMode,
)

/**
 * One conversation as the question it was.
 *
 * A flat row rather than a card: the list is a column of the reader's own questions,
 * and an outline around each one made a page of framed boxes out of what the reference
 * drawing shows as text on a surface. The only row with a fill is the conversation on
 * screen — that is the one fact the list carries about the page behind it, and colour is
 * how it is said. The row is one line: a title, when it was, and the marks that say
 * "live" and "pinned", so the list is one rhythm whatever the content is.
 *
 * The row is a `combinedClickable` box rather than the library's `Card` because it has to
 * be: `Card` draws the container this design removes, and what the row still needs from a
 * card is exactly its two gestures — a tap to open and a hold for the per-row
 * actions. Both are on the box, and the hold is labelled with [Strings.Sessions.actions]
 * rather than left an unnamed gesture, which is what a screen reader reads out for it.
 *
 * The box carries **no** press indication: the fill on this row means "this is the row in
 * question" — the conversation behind the drawer, or the row whose menu is open — and not
 * "this row is under a finger", because a hold that opens a menu leaves the finger behind
 * while the menu stays. [ConversationList]'s KDoc has the measurement; the hold answers
 * with the long-press haptic instead.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    item: PiAgentSession.SessionSummary,
    text: Strings,
    selecting: Boolean,
    checked: Boolean,
    snippet: String?,
    /** Whether an answer is being written in this conversation right now. */
    streaming: Boolean,
    /** Whether an answer finished here while the reader was somewhere else. */
    unread: Boolean,
    pinned: Boolean,
    /** Whether this is the conversation the page behind the drawer is showing. */
    current: Boolean,
    /** Whether the row draws its date and time; the personalization switch owns it. */
    showTime: Boolean,
    actionsUp: Boolean,
    onToggleChecked: () -> Unit,
    onOpen: () -> Unit,
    onMenu: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Locale.getDefault() follows the interface language because the root applies it,
    // so a date under a Chinese interface reads as Chinese.
    val formatter = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
    val haptics = LocalPiHaptics.current
    val rowCoords = remember { LayoutCoordinatesHolder() }
    val hold: () -> Unit = {
        val bounds = rowCoords.value?.takeIf { it.isAttached }?.boundsInWindow()
        if (bounds != null && !bounds.isEmpty) {
            haptics.hold()
            onMenu(bounds)
        }
    }
    // The row's fill is a state, not a press; it arrives and leaves on the library's
    // `navContent` colour clock so the menu leaving does not switch its subject off
    // in one frame.
    val fill by animateColorAsState(
        targetValue = if (current || actionsUp) PiTone.inset() else Color.Transparent,
        animationSpec = GlassMotion.navContent(),
        label = "rowFill",
    )

    // Let the inset wrapper own the gutter. The inner node reports the visible card.
    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).then(modifier)) {
        Box(
            Modifier
                .fillMaxWidth()
                .onGloballyPositioned { rowCoords.value = it }
                // The row only paints a fill: nothing inside it reaches the corners, and
                // the press indication is off. `squircleBackground` returns this modifier
                // untouched for the transparent rows and otherwise draws the same
                // continuous-corner fill without an offscreen clip layer. `squircleSurface`
                // built a full-width RuntimeShader mask for every visible row on every
                // scroll frame, highlighted or not.
                .squircleBackground(
                    // Two ways to be "the row in question", and one fill for both: the
                    // conversation the page behind is showing, and the row whose actions
                    // are open. The second is the one the menu needs — a panel that
                    // covers the list with a dim and does not say which row it came from
                    // is a menu with no subject — and it is the same wash rather than a
                    // second one, because a list has one answer to "which conversation"
                    // and it must not have two shades of it.
                    color = fill,
                    cornerRadius = ROW_CORNER,
                )
                .semantics {
                    // Selection mode turns the row into a checkbox, and the drawn mark
                    // is its only visible state: without this a screen reader reads the
                    // title but never whether the row is in the set or what a tap does.
                    if (selecting) {
                        role = Role.Checkbox
                        toggleableState = if (checked) {
                            ToggleableState.On
                        } else {
                            ToggleableState.Off
                        }
                    }
                    onLongClick(label = text.sessions.actions) {
                        // Nothing to hold for while the list is in selection mode: the
                        // tap is already the checkbox, and a second way to reach the same
                        // actions there would be a menu over a multi-select.
                        if (!selecting) hold()
                        true
                    }
                }
                // No press indication, on purpose — [ConversationList]'s KDoc has the
                // measurement. The fill is a state of the *row* (the conversation on
                // screen, or this row's open menu), never of the finger that got there;
                // a light painted by the touch ends when the touch does, while the menu
                // is what is on screen. The hold is acknowledged by the haptic.
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        if (selecting) {
                            // A tick that stays ticked is a mode flip: the row itself
                            // buzzes `toggle()`, and the mark beside it is drawn rather
                            // than a Miuix `Checkbox` that would buzz a second time.
                            haptics.toggle(on = !checked)
                            onToggleChecked()
                        } else {
                            onOpen()
                        }
                    },
                    onLongClick = if (selecting) null else hold,
                )
                .padding(horizontal = 14.dp, vertical = 13.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.displayTitle(text),
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = if (current) FontWeight.Medium else FontWeight.Normal,
                        color = MiuixTheme.colorScheme.onSurface,
                        // One line, always: the list is a rhythm of equal rows, and a
                        // title that could take two made some rows two lines and some
                        // one. The ellipsis carries what does not fit.
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    snippet?.let { match ->
                        Text(
                            text = match,
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.primary,
                            // Two lines, and only while searching: every result carries
                            // a snippet, so the list stays one rhythm in each mode.
                            // Capped so a match deep in a long reply cannot open a tall
                            // row.
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .semantics {
                                    contentDescription = text.sessions.contentMatch(match)
                                },
                        )
                    }
                }
                // The two facts a row carries about its own state, in the order they are
                // read: pinned (a decision the reader made) then live (a process that is
                // answering). Both are small and in the trailing lane, which is where the
                // eye goes for meta rather than for the question.
                if (pinned) {
                    Icon(
                        imageVector = MiuixIcons.Pin,
                        // A state fact, like the dot below it: without a description the
                        // one thing a pinned row says would be silent to TalkBack.
                        contentDescription = text.sessions.pinned,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (streaming || unread) {
                    // A dot is a colour and no words, so it carries its meaning as a
                    // description: whether a row is answering right now, or has answered
                    // while the reader was elsewhere, is the one fact here a screen reader
                    // would otherwise never say.
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (streaming) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    PiTone.done()
                                },
                            )
                            .semantics {
                                contentDescription = if (streaming) {
                                    text.sessions.running
                                } else {
                                    text.sessions.unread
                                }
                            },
                    )
                }
                if (showTime) {
                    Text(
                        text = formatter.format(Date(item.modifiedAt)),
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                }
                // The selection mark is the row's *trailing* control, not its leading
                // one: on the leading edge it displaces every title by its own width the
                // moment selection begins, which re-flows the whole list under the
                // reader's finger.
                //
                // It is drawn rather than taken from the library because the row's mark
                // is a circle and Miuix's `Checkbox` is a rounded square: beta02's
                // `Checkbox` is 26dp of ink (not the 48dp touch target this comment used
                // to claim), still too tall for the row's 20dp line box and the wrong
                // shape beside the radio rows elsewhere. The row itself is the target
                // (its `onClick` is the toggle in selection mode), so the mark only has
                // to show the state; 20dp stays inside the line box.
                if (selecting) {
                    SelectionMark(checked = checked)
                }
            }
        }

    }
}

/** One measured node, read only when a gesture needs it — never a composition input. */
private class LayoutCoordinatesHolder {
    var value: LayoutCoordinates? = null
}

/**
 * While the content scan is running: the sentence, and a mark that it is still moving.
 *
 * A scan can take a second on a long history, and a still page with no rows is
 * indistinguishable from a search that found nothing — which is the claim the old
 * version made for as long as the scan ran.
 */
@Composable
private fun SearchingNote(label: String) {
    Row(
        modifier = Modifier
            // A capsule is a pure circle at 50%: the squircle shader would draw the
            // same pixels through an offscreen layer (docs/UI.md, *Shapes*).
            .clip(RoundedCornerShape(percent = 50))
            .background(MiuixTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircularProgressIndicator(size = 16.dp, strokeWidth = 2.dp)
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSecondaryContainer,
        )
    }
}

/**
 * The empty state: a heading and the sentence that says what is missing.
 *
 * Centred like the other three states of the list (`loading` and `searching` are centred
 * `Box`es, and the Files page's note is the same shape). It used to be a bare `Column`
 * under a `weight(1f)`, which is a Column that starts at the top — so "no conversations"
 * sat against the search field while "searching" sat in the middle of the page, and the
 * heading jumped between the two as the state changed.
 */
@Composable
private fun SessionsNote(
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
 * The name a conversation is filed under.
 *
 * A window dialog of Miuix's own, with the library's text field inside it: the field
 * is a rectangle with the content radius while a search field is a capsule, which is
 * the one distinction that keeps a typed name from reading as a query.
 *
 * The dialog stays composed and [show] opens it, so answering it slides the panel away
 * instead of removing the window mid-animation. The field therefore needs to be reset
 * by the *open* rather than by the composition: [LaunchedEffect] on [show] puts [initial]
 * back when the panel comes up, and leaves the text alone while it slides out.
 */
@Composable
private fun RenameDialog(
    show: Boolean,
    text: Strings,
    initial: String,
    isActive: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    // State-based, because this dialog is glass on a page and the beta02 field for that
    // material is `GlassTextField`; the open resets it so a cancelled rename does not
    // carry its answer into the next question.
    val value = remember { TextFieldState(initial) }
    val typed = value.text.toString()
    // The dialog must open *ready to type*: a rename starts with the name field, and a
    // panel that opens with the field unfocused makes the reader tap a field whose
    // keyboard should already be up. The request waits two frames because a dialog's
    // content is composed on the frame `show` becomes true and its window/layout pass
    // is what makes a focus request land; requesting during composition is ignored.
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(show) {
        if (show) {
            value.setTextAndPlaceCursorAtEnd(initial)
            withFrameNanos { }
            withFrameNanos { }
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }

    PiCustomDialog(
        show = show,
        title = text.sessions.renameTitle,
        // The note under the field says what naming the conversation the agent is
        // currently writing to does, which is the one case where the answer is not
        // obvious: the name is written into the file being appended to right now.
        summary = if (isActive) text.sessions.renameActiveNote else text.sessions.renameClosedNote,
        onDismissRequest = onDismiss,
    ) {
        GlassTextField(
            state = value,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .piFieldHeightForPlaceholder(),
            label = text.sessions.renameLabel,
            useLabelAsPlaceholder = true,
            lineLimits = TextFieldLineLimits.SingleLine,
            cornerRadius = PiCorner.radius,
            // No focus ring, and the caret stated instead: see `piFieldColors`.
            colors = GlassTextFieldDefaults.textFieldColors(
                borderColor = Color.Transparent,
            ),
            cursorBrush = piFieldCursor(),
        )
        // The app's one dialog-button row — see `PiDialogAnswers`. This pair was
        // already the right *shape* and was the model for it; it is the shared
        // composable now so the two cannot drift.
        PiDialogAnswers(
            dismiss = text.sessions.cancel,
            onDismiss = onDismiss,
            confirm = text.sessions.rename,
            onConfirm = { onConfirm(typed) },
            // Nothing to rename to while the field is empty: the confirm is disabled
            // rather than refusing the tap, which is the one state the library's
            // disabled fill exists for.
            confirmEnabled = typed.isNotBlank(),
            modifier = Modifier.padding(top = 12.dp),
            glass = LocalPiBackdrop.current != null,
        )
    }
}

/**
 * The delete question, for one conversation or a selection of them.
 *
 * A list of what is about to go, one bullet each, because a bulk delete on this page
 * is the one action that cannot be taken back — the session file is removed outright,
 * with no trash behind it.
 *
 * ## Why this dialog is built here and not from `PiConfirm`
 *
 * `PiConfirm` hands its body to the dialog's *summary*, which is a `Text` with no line
 * limit and no scroll, inside a dialog that applies a height cap only on a large
 * screen (`DialogContentLayout` caps at two-thirds of the window when the window is at
 * least 840×480, and leaves a phone uncapped and bottom-anchored). A bulk delete is one
 * select-all away from a hundred bullets, and a hundred bullets in that slot grow the
 * panel off the top of the window with the first names unreachable — the panel is
 * bottom-aligned, so the buttons survive and the question does not. The body is
 * therefore a bounded, scrolling column here: three hundred and twenty dp is about
 * sixteen conversations before the scroll starts, which is the difference between a
 * long list and a broken dialog.
 *
 * The other asks on this page keep [PiConfirm]: they are one sentence, and a sentence
 * cannot overflow. This one is the only question whose body is a *list*.
 */
/**
 * What a row is called when it has no words of its own.
 *
 * A conversation is named by its first user turn: the words when it has any, and what the
 * turn carried otherwise. A prompt that was only a picture used to draw `emptyTitle` —
 * "空对话" over a conversation that plainly was not empty — and one that carried pi's
 * `[Image: …]` note used to be titled with that English sentence instead.
 */
internal fun PiAgentSession.SessionSummary.displayTitle(text: Strings): String =
    title.ifBlank {
        when {
            imageCount > 0 -> text.sessions.imageTitle(imageCount)
            fileCount > 0 -> text.sessions.fileTitle(fileCount)
            else -> text.sessions.emptyTitle
        }
    }

@Composable
private fun DeleteConfirm(
    show: Boolean,
    text: Strings,
    targets: List<PiAgentSession.SessionSummary>,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val count = targets.size
    val first = targets.firstOrNull()?.displayTitle(text).orEmpty()
    // A dialog window is full-screen (`usePlatformDefaultWidth = false`), so this is
    // the screen's height. The body takes the fixed ceiling on a portrait phone and a
    // share of the window when the window is short — a landscape phone is 360dp tall,
    // where a 320dp body plus a title and two buttons is taller than the window that
    // draws it.
    val bodyHeight = minOf(
        DELETE_BODY_HEIGHT,
        LocalWindowInfo.current.containerDpSize.height * DIALOG_BODY_SHARE,
    )

    PiCustomDialog(
        // Visibility is a flag of its own, and the target list is *not* cleared on
        // confirm: shown from `count > 0` on the live list, the panel spent its exit
        // animation reading "Delete 0 conversations" — the question changed while it was
        // leaving. The list survives the close, and the next delete overwrites it.
        show = show,
        title = if (count == 1) {
            text.sessions.deleteTitleOne
        } else {
            text.sessions.deleteTitleMany(count)
        },
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = bodyHeight)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = if (count == 1) {
                    text.sessions.deleteBodyOne(first)
                } else {
                    text.sessions.deleteBodyMany
                },
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            if (count > 1) {
                // The list is the point of the dialog — it is what "these are deleted"
                // means — but each line is a title, and a title is one line where it is
                // read in the list above. Two here is already generous, and it is what
                // keeps one long title from turning the scroll into a page about a
                // single conversation.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    targets.forEach { item ->
                        Text(
                            text = "• ${item.displayTitle(text)}",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        // The app's one dialog-button row, with the delete answer in the error colour
        // — the same `destructive` flag `PiConfirm` takes. This dialog is built here
        // rather than from `PiConfirm` because its body is a *list* of what is about to
        // go, which `PiConfirm`'s one sentence cannot hold; the answers are still the
        // shared row, so the two dialogs cannot disagree about what a confirmation looks
        // like.
        PiDialogAnswers(
            dismiss = text.sessions.cancel,
            onDismiss = onDismiss,
            confirm = text.sessions.delete,
            onConfirm = onConfirm,
            destructive = true,
            modifier = Modifier.padding(top = 12.dp),
            glass = LocalPiBackdrop.current != null,
        )
    }
}

/**
 * The question a session move asks while the agent is answering.
 *
 * ## Why it is a dialog and not the notice it replaced
 *
 * pi ends the running turn as the first step of `switch_session` and `new_session`
 * (`RuntimeHost.teardownCurrent` starts with `await this.session.abort()`), so the
 * move the reader tapped cannot be made without stopping the answer. There are exactly
 * two honest answers — "switch anyway" and "not now" — and the page used to pick one
 * of them on the reader's behalf: a notice saying the move would interrupt, and no
 * move. That is a tap that produces a sentence rather than a result, which is the
 * report. The dialog does not invent a third answer; it puts the choice where the
 * reader can make it. The confirm button says what it does rather than `OK`, because
 * "interrupt and switch" is the whole of the warning in two words.
 *
 * One composable rather than one per caller: the two callers ask the same question.
 * The history list's rows are one, and the chat page's own new-session (`/new`, and
 * the header's `+`) is the other — pi implements both with the same abort, so a second
 * dialog written beside the second call site would be the same dialog twice.
 *
 * [show] rather than a dialog raised by composing it: the caller keeps this composed and
 * flips the flag, so the panel animates out instead of the window disappearing when the
 * answer clears the target it was built from.
 */
@Composable
internal fun InterruptTurnDialog(
    show: Boolean,
    text: Strings,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    title: String = text.sessions.switchInterruptTitle,
    body: String = text.sessions.switchInterruptBody,
    confirm: String = text.sessions.switchInterruptConfirm,
) {
    PiConfirm(
        show = show,
        title = title,
        text = body,
        confirm = confirm,
        dismiss = text.common.cancel,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        // Switching ends the running answer, which is the irreversible half of the
        // question — the confirm label is the ceremony the old notice lacked.
        destructive = true,
    )
}

/** How long the search field must be quiet before the content scan starts. */
private const val SEARCH_DEBOUNCE_MS = 200L

/** One character matches almost every conversation and is not worth the scan. */
private const val MIN_SEARCH_CHARS = 2

/**
 * How tall the delete dialog's body may grow before it scrolls, and the share of a
 * short window it may take instead.
 *
 * The dialog itself caps nothing on a phone (Miuix caps its content only on a large
 * screen), so this is the whole of the bound. A body line is about 19dp: three hundred
 * and twenty is sixteen conversations at default text size, and it leaves the title and
 * the two buttons inside the window on a portrait phone. A landscape phone is only
 * ~360dp tall, so the body is also held to just under half of it — where the title and
 * the buttons then take the rest.
 */
private val DELETE_BODY_HEIGHT = 320.dp

/** The share of a short window the delete dialog's body may take. */
private const val DIALOG_BODY_SHARE = 0.45f

/**
 * The gap under the last row.
 *
 * The drawer's own furniture: it has to be tall enough for the foot's controls, which
 * float over the end of the list — 16dp put them on top of the last conversation and
 * made the final row unreadable. The tallest is the mode switch at 42dp and its own
 * margin is 40dp, so 84dp clears it; the remaining 28dp is scroll slack.
 */
private val LIST_BOTTOM = 112.dp

/** How far the drawer's list fades into the field above it. */
private val LIST_FADE = 20.dp

/**
 * How long an unfolded group's rows keep their one opening's entry fade.
 *
 * Covers the 80 ms fade and the placement spring's settle; long enough that the first
 * rows composed by the expansion see the fade, short enough that a scroll a moment
 * later is already the ordinary no-entry list.
 */
private const val UNFOLD_FADE_MS = 300L

/** The drawer's gutter: the heading, the field and the group headings share it. */
private val HEADING_GUTTER = 20.dp

/** The 48dp band the drawer's heading actions have always occupied. */
private val HEADING_ACTION_BAND = 48.dp

/**
 * The glass disc's diameter.
 *
 * The library's 40dp floor, and the smallest the heading's three controls may be: they
 * replace 48dp `IconButton`s in the same band, so the heading got *shorter* rather than
 * longer, and three 40dp discs plus their 4dp gaps are 128dp — 42dp of air beside the
 * 26dp wordmark on the emulator's 295dp panel. The heading reserves that band, so a
 * narrower panel shrinks the wordmark rather than letting it run under the discs.
 */
private val DRAWER_ACTION_SIZE = 40.dp

/** The gap between two heading discs, the page bar's own 4dp. */
private val ACTION_GAP = 4.dp

/** The same fade the files bar gives an unavailable glass action. */
private const val DISABLED_GLYPH_ALPHA = 0.38f

/** `ic_pi_wordmark`'s 54.6 by 16.8, kept in step with PiKitRoot.kt's private copy. */
private const val WORDMARK_ASPECT = 54.6f / 16.8f

/** The selection controls' glyphs, 20dp as the drawer's heading has always drawn them. */
private val SELECTION_GLYPH = 20.dp

/**
 * The wordmark's drawn height.
 *
 * The drawer's mark identifies the panel; it is not a page title, and at 32dp it
 * outweighed the search field and the rows under it. 26dp keeps the 54.6:16.8 mark
 * legible while leaving the heading's 48dp band mostly air, so the list is what the
 * panel is about.
 */
private val HEADING_WORDMARK_HEIGHT = 26.dp

/** The row mark's box, and the diameter the library's `Checkbox` actually draws. */
private val SELECTION_MARK = 20.dp
private val CHECKBOX_DIAMETER = 26.dp

/** A row's corner, when it is the highlighted one. */
private val ROW_CORNER = 14.dp

/**
 * The way into the settings, at the drawer's trailing foot.
 *
 * A disc and no word: the drawer's foot already has a labelled control on its leading
 * side, and a second label there made the two read as one wide footer rather than as the
 * two different scopes they are — the mode belongs to this conversation, the gear belongs
 * to the whole app. The gear is the app's own settings mark, and its spoken description
 * is still the settings page's name.
 *
 * **The same object as the chat page's capsules**: a control that floats over a page
 * rather than a row on it, in [PiGlass.fill], so it reads as the header's kind of object
 * rather than as another row action.
 */
@Composable
private fun SettingsDisc(
    description: String,
    onClick: () -> Unit,
    backdrop: LayerBackdrop?,
) {
    val haptics = LocalPiHaptics.current
    GlassIconButton(
        onClick = {
            haptics.tap()
            onClick()
        },
        backdrop = backdrop,
        material = PiGlass.material(),
        size = 42.dp,
        // No shadow, like every other glass button: the library's `Float` is a 24-unit
        // halo that reads as a second, darker object around a 42dp disc.
        shadow = null,
    ) {
        Icon(
            imageVector = MiuixIcons.Glass.SettingsOutline,
            contentDescription = description,
            tint = MiuixTheme.colorScheme.onSurface,
            // The 42dp disc's own mark: the library's 28dp glass glyph is the bar's
            // size, and this disc is the drawer foot's smaller object.
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * One glass action in the drawer's heading.
 *
 * `GlassIconButton` has no `enabled` parameter, so an unavailable action is stated the
 * way the files bar states it: the ink fades, semantics say disabled so a screen reader
 * does not offer a control that cannot act, and the click is gated so a dead-looking
 * disc cannot fire. The callback is passed through untouched — the haptics rules stay at
 * the call sites, where the mode flip they describe lives.
 */
@Composable
private fun DrawerActionButton(
    glyph: ImageVector,
    description: String,
    backdrop: LayerBackdrop?,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color? = null,
) {
    GlassIconButton(
        onClick = { if (enabled) onClick() },
        // `mergeDescendants` folds the disc's own button semantics, its glyph's
        // description and this `disabled` into one node; a plain `semantics` node
        // beside the button's would leave TalkBack reading an enabled control.
        modifier = Modifier.semantics(mergeDescendants = true) {
            if (!enabled) disabled()
        },
        backdrop = backdrop,
        material = PiGlass.material(),
        size = DRAWER_ACTION_SIZE,
        // No shadow, with the settings disc and the chat page's capsules.
        shadow = null,
    ) {
        Icon(
            imageVector = glyph,
            contentDescription = description,
            tint = if (enabled) {
                tint ?: MiuixTheme.colorScheme.onBackground
            } else {
                (tint ?: MiuixTheme.colorScheme.onBackground)
                    .copy(alpha = DISABLED_GLYPH_ALPHA)
            },
            modifier = Modifier.size(SELECTION_GLYPH),
        )
    }
}

/**
 * The checked/unchecked mark a row wears in multi-select.
 *
 * No touch target of its own: the whole row is the target in this mode, so this is
 * state and not a control. The library's `Checkbox` is used read-only so the mark is the
 * official 26dp circle, animated checkmark and all, rather than a hand-drawn circle with
 * `MiuixIcons.Ok` inside it. The title's line box is about 20dp and the row cannot grow,
 * so the 26dp component is scaled to [SELECTION_MARK] inside a 20dp box: the row sees
 * the disc's ink is exactly 20dp across. `scale` is a draw-time transform, so it does
 * not feed the checkbox's 26dp `requiredSize` back into the row.
 *
 * `enabled = false` is what makes it read-only. `onClick = null` alone still leaves the
 * library's internal `pressable` alive: its click handler invokes the callback and then
 * performs `ToggleOn`/`ToggleOff` unconditionally, so a tap on the mark would buzz once
 * and be swallowed before the row's own click ran. Disabling the component removes that
 * handler; the eight colours are the enabled defaults copied into the disabled slots, so
 * the mark does not turn into the library's faded disabled state while the row remains
 * the live control. `clearAndSetSemantics` keeps the row's checkbox semantics the only
 * one a screen reader announces.
 */
@Composable
private fun SelectionMark(checked: Boolean) {
    Box(
        modifier = Modifier.size(SELECTION_MARK),
        contentAlignment = Alignment.Center,
    ) {
        val colors = CheckboxDefaults.checkboxColors(
            checkedForegroundColor = MiuixTheme.colorScheme.onPrimary,
            uncheckedForegroundColor = MiuixTheme.colorScheme.secondary,
            disabledCheckedForegroundColor = MiuixTheme.colorScheme.onPrimary,
            disabledUncheckedForegroundColor = MiuixTheme.colorScheme.secondary,
            checkedBackgroundColor = MiuixTheme.colorScheme.primary,
            uncheckedBackgroundColor = MiuixTheme.colorScheme.secondary,
            disabledCheckedBackgroundColor = MiuixTheme.colorScheme.primary,
            disabledUncheckedBackgroundColor = MiuixTheme.colorScheme.secondary,
        )
        Checkbox(
            state = if (checked) ToggleableState.On else ToggleableState.Off,
            // The row's `combinedClickable` is the toggle and the only haptic; this
            // component must not own a second one (see the KDoc).
            onClick = null,
            modifier = Modifier
                .scale(SELECTION_MARK / CHECKBOX_DIAMETER)
                .clearAndSetSemantics { },
            colors = colors,
            enabled = false,
        )
    }
}
