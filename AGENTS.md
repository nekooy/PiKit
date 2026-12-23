# Working on PiKit

Notes for an AI agent changing this repository. [README.md](README.md) says what
the project is; [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) says why the design is
shaped the way it is, chapter by chapter, and [docs/README.md](docs/README.md) is
the index of every document. This file is the practical part.

## Before you change anything

**Read the document that owns the area, then the code it describes.** `docs/README.md`
says which file owns which topic, and `docs/ARCHITECTURE.md`'s table resolves a §
number to exactly one chapter. Read that chapter first — it carries the measurement
that settled the design and the alternative that lost — then read the code around the
change: the call sites, the tests and the neighbouring files, not only the line you
intend to edit. A comment that cites `ARCHITECTURE §…` is a pointer to read before
touching the line under it, not decoration.

**A change under `ui/` reads [docs/UI.md](docs/UI.md) first.** It is the practical
checklist — the kit vocabulary, the page skeleton, the glass red lines, the shapes,
the windows, the state rules — and it cites the chapter that owns each rule's
reasoning (§13 is the design language). For the components and patterns you
change, consult Miuix's official docs and source for the pinned version, and
Mishka's implementation and both guides. The links are in
[References for UI changes](docs/UI.md#references-for-ui-changes).
`tools/check-ui.py`, which `build-apks.py` runs, holds the three rules a regex
can see; the rest is the checklist and review.

**When something is unclear, read the documentation before deciding it is wrong.** An
odd-looking call site, a magic constant or a redundant-looking wrapper usually has a
reason written down in the chapter that owns it; search `docs/` and the code around it
first. If the chapter and the code disagree, one of them is stale — settle it in the
same change instead of silently following one and leaving the other behind.

**A fix is a question about every sibling, not only about the line that failed.** A bug
in one place is usually a *kind* of bug: the same construction is very likely in the
other screen, the other catalog, the other call site of the same composable, the second
launch path, or the release build that nobody looked at. Before the change is called
done, ask what else shares the mechanism and check it:

- **the same shape elsewhere** — grep the symbol, the modifier order, the flag name, the
  preference key, the command-line argument; a second spelling is a second bug;
- **the other implementations of one contract** — three locale catalogs (one string means
  three entries), every `PiSettings` field's five landing places, both ABI flavours, both
  workflows, the debug *and* the release APK (R8 is a different program);
- **the neighbours of a surface** — a page's sibling pages, a row's sibling rows, a
  gesture's other directions, a keyboard's other dismissal paths;
- **the data half** — when the change touches anything that is stored, the backup and
  restore must carry it (ARCHITECTURE §10.2), and a new file or preference file is a new
  entry in that chapter's list and in `BackupArchive`.

Fix what belongs to this change; when a sibling is real but outside its scope, write it
down where the owning chapter or `docs/MAINTAINING.md` will be read, rather than leaving
it to be rediscovered by breaking it. The report of a fix names the siblings that were
checked, so "not checked" is visible rather than assumed.

**A lesson that comes back is a line missing from this tree.** The first time a trap costs
an afternoon it is the trap's fault; the second time it is the record's, because the answer
was already in front of the agent and nobody wrote it down. When the same trap, the same
build order or the same measurement is needed twice, the entry lands in the same change, at
the address its subject already owns:

- **a constraint a change has to obey** → the chapter under `docs/architecture/` that owns
  it, with the measurement that established it (*Hard constraints* above when it is a
  do-not-fix);
- **a way of working here** — a device, an emulator, a build order, a checker's refusal →
  `docs/BUILDING.md`;
- **a chore to repeat** → *Periodically* in `docs/MAINTAINING.md`;
- **a trap no chapter owns** → the list at the end of this file, *Things that will waste
  your time if you do not know them*, which is the list a change is written against.

An entry a reader can act on names the **symptom**, the **cause** and the **check**; "be
careful with the image" is not one, "an edit to `IMAGE_INPUTS` without a rebuild ships the
previous guard, and `build-apks.py` fails on the timestamp" is. Where a script could catch
it, write the checker and list it in `build-apks.py` — prose nobody runs is the weakest form
of the rule. The list is pruned as it grows: an entry whose cause was fixed is deleted in
the change that fixes it, or it outgrows being read.

## Build and test

```bash
python tools/build-apks.py                   # tests + all four APKs, one command
./gradlew :app:testX64DebugUnitTest          # 819 tests, fast, no device
./gradlew :app:compileX64DebugKotlin         # quick check for a Kotlin-only change
python tools/build-runtime-image.py --all    # the image alone, without an APK
```

Build daemons retire themselves: `gradle.properties` runs Kotlin in-process and retires
the Gradle daemon five minutes after the last task. If `Get-Process java` still shows one
right after a build, wait a few minutes — do not ask the user to stop it, and do not leave
a second `KotlinCompileDaemon` behind.

There is no `:app:testDebugUnitTest`: the ABI is a product flavor, so that task's name
carries it. (`:terminal-emulator:testDebugUnitTest` exists — the vendored VT parser is
its own module and has no flavor.) APKs land in `app/build/outputs/apk/<flavor>/debug/`. Prerequisites,
the image builder, signing and the device workflow are in
[docs/BUILDING.md](docs/BUILDING.md). For anything layout-related, measure rather
than look: `uiautomator dump` gives exact node bounds.

**`tools/build-apks.py` enumerates the build by hand, so a change that adds
something it lists must update it in the same change.** It is the one command the
README, `docs/BUILDING.md` and this file all point at, and a list it does not know
about does not fail — it goes missing:

- a new Gradle test task or module → the task list in `run_tests()`;
- a new standalone checker under `tools/` → the `checks` list there, which is also
  what prints its one-line verdict (and which skips itself when what the checker
  needs is absent, as the relocator check does without the `.deb` cache). The one
  exception is a checker that reads an **APK**: `checks` runs before anything is
  packaged, so `check-release-math.py` is called by `main()` after `build_apks()`;
- a new ABI or flavour → `VARIANTS` and `ABI_DIRS`, and `build-runtime-image.py`
  with them, because the assets a flavour packages are that script's output;
- a new file the runtime image is built from → `IMAGE_INPUTS` there, which is what
  makes an edit to the image's sources rebuild it. The device half is separate: the
  content revision digests the archive's *bytes* (that layer carries no apt packages,
  so they are stable), and the seed revision covers the environment's *shape* —
  bootstrap tag, package names, and the sources that assemble the seed
  (`compute_seed_revision`, `compute_content_revision`); a new seed-deciding source
  joins that function's list. Versions are deliberately in neither: a cold build
  resolves the current apt index, and version drift is what `pkg upgrade` is for
  (ARCHITECTURE §3). The list is checked, not trusted: `image_input_manifest_errors()`
  reads the builder's own source and fails the build over a file it copies that the
  list does not name;
- a new prerequisite — a runtime, an SDK component, a version floor →
  `check_prerequisites()`, so it is reported by name instead of exploding inside
  Gradle (and `image_builder_prerequisites()` for the two only an image build
  needs, so a machine that already has the images is not blocked by them);
- a new flag → the parser in `main()` **and** the usage block in the module
  docstring, which `docs/BUILDING.md` mirrors as its flag table.

Test counts are the exception: the script sums the JUnit XML it just produced, so
adding tests edits nothing here — the number in the command list above is the one
figure maintained by hand.

## Documentation — where a change goes

`docs/README.md` is the index of every document and the place the rules are
written out in full; this is the short version, because a change that adds or moves
a document is exactly the change that forgets them.

- **One topic per file.** `docs/ARCHITECTURE.md` is a map with a table of chapters,
  not a document; the reasoning itself is one file per chapter in
  `docs/architecture/`, and each chapter carries its own measurements — the number
  that settled a design and the design it rejected live together.
- **A file that outgrows its topic gets split, not trimmed.** Look at it again
  around 25 KB (roughly 400 lines); the fix is a new file, a row in `docs/README.md`
  and a row in `ARCHITECTURE.md`'s table — never a shorter version of the same
  reasoning. A chapter that outgrows one file gains numbered parts (`§6.1`, `§7.3`,
  `§12.2`), the part number goes into the file name, and every citation is re-pointed
  to the part it means in the same change — a citation without a part (`§12`) is never
  written.
- **Cite chapters by § number, not by file name**, in code comments and in other
  documents: `ARCHITECTURE §12.2` resolves through the table in `ARCHITECTURE.md`,
  and that is what survives a split or a rename.
- **A generated file says so, and is checked.** The first comment names the
  generator and the command that reproduces it; a checker under `tools/` — listed in
  `build-apks.py`'s `checks` — fails the build when the file and its source have
  drifted. `docs/assets/icon.svg` (from `tools/render-icon.py`, which reads the
  launcher icon) is the only one today.
- **The index is updated in the same change as the file.** Nothing in the build
  parses Markdown, so a link to a file that no longer exists is found by reading,
  not by CI.
- **A behaviour change updates its chapter in the same change.** A code change that
  alters what a `docs/architecture/` chapter describes — a new rewrite rule, a
  measurement that moved, a layout that was tried and failed — edits that chapter in
  the same commit. The release checklist asks the same question late; answering it
  late is how three chapters went stale after the multi-line formula fix.
- **Prose is English; the interface is not.** Documentation, comments and commit
  messages are English. Anything the user reads goes through `locales/`.
- **The repository is the record, and an agent's memory is not.** What made a
  decision, what a measurement settled, what a trap cost an afternoon — all of it
  belongs in this tree, in the document its topic already owns, and nothing that
  matters to *this project* may exist only in a memory directory outside the
  repository. A memory is one machine's private notebook: it is invisible to the next
  reader, to a contributor, and to CI, and it goes stale silently because nothing
  reviews it. When a fact about the project is found in one, move it in the same turn:

  - **anything a change has to obey** — a layout invariant, a modifier order, a
    version that lives in one file, the command that has to follow an edit, a design
    that was tried and rejected — goes where the rule is already written: a chapter
    under `docs/architecture/`, the *Hard constraints* above, `docs/MAINTAINING.md` for
    a recurring chore, or the document that chore already owns (`docs/PREVIEW.md` for
    the preview-strip shoot);
  - **anything about working here** — how to drive a device, the emulator's traps,
    the checker that catches a stale APK — goes in `docs/BUILDING.md`,
    which is the document a person on a new machine reads.

  What legitimately stays out of the tree is the machine's own state: an SDK's
  absolute path, an AVD's name, a cache directory's location, and the machine's own
  configuration — a global `git config` URL rewrite, a shell wrapper, a tool setting.
  The test is whether a contributor's machine needs it to change this tree: if the
  fact is only true of the box you are sitting at, a document is the wrong home for
  it, because a reader cannot act on it and it never gets reviewed. Those belong in
  `local.properties` (ignored) or in a memory, never in a document that ships. What
  does belong in the tree is anything a change has to obey — a command that has to
  follow an edit, a version that lives in one file — because that holds on every
  machine the project is built on.

  A rule that lives only in a memory is a rule the next agent re-learns by breaking
  something; when a memory and a document disagree, the document wins and the memory
  is corrected or deleted.

## Version, workflows, and the repository

- **The version lives in `gradle.properties`** — `pikit.versionName` and
  `pikit.versionCode` — and nowhere else. Never write one inline in
  `app/build.gradle.kts`: the value reaches the About page, the shell's
  `TERMUX_VERSION` is *not* this (it is the bundled environment's), the manifest and
  the release workflow's tag all read it, and `docs/RELEASING.md` is the rule for
  bumping it. `versionName` is refused unless it is a bare `major.minor.patch`;
  `versionCode` must go up for every published build.
- **`pikit.repository` is the one place the update check's repository is named**
  (`<owner>/<repo>`, compiled into `BuildConfig.REPOSITORY`). It is asked when the
  user taps the About page's row and never in the background; the row compares
  GitHub's `releases/latest` tag against `pikit.versionName`, so a version that is
  committed but never released is invisible to it.
- **Release APKs are signed with the debug key until four `pikit.keystore.*`
  properties are supplied together.** A *partial* set is a build failure on purpose
  — a release signed with the wrong key can never be upgraded, and the mistake is
  silent until someone tries.
- **The NDK version is pinned in `terminal-emulator/build.gradle.kts` and copied
  into both workflows' `NDK_VERSION`.** Three spellings of one version is a thing
  that rots, so update all three in one change. The build-tools version is a
  workflow-only pair in the same shape — `BUILD_TOOLS_VERSION` in `ci.yml` and
  `release.yml` — because the release one installs them and then runs the
  `apksigner` inside them.
- **Both workflows are dispatch-only; `ci.yml` is the fast half and `release.yml` the
  slow one.** `ci.yml` runs the JVM suites and the checkers that need no runtime image,
  and is dispatched when the answer has to come from a clean machine; an ordinary
  change is verified by `python tools/build-apks.py` instead. `release.yml` assembles
  the images (hundreds of MB of upstream downloads), builds both release APKs and
  publishes them, and refuses a tag that already exists. Dispatching is the only way
  to test a change to a workflow — nothing else verifies one. `release.yml`
  **publishes** the release it creates (no draft) and is serialised against itself
  with `concurrency: release-…`, never cancelled.
- **A release starts by reading `docs/RELEASING.md`, in full — before the dispatch, not
  after.** That file's *Before you dispatch* begins with the sweep: every entry in
  `docs/MAINTAINING.md`'s *Periodically* table that has a newer upstream is upgraded in
  the release's own change, before the version bump — the build's dependencies first,
  then pi, the extension and the bootstrap, then the advisories and a full
  `build-apks.py`. Product pins live in `tools/image-versions.json`, never in
  `tools/build-runtime-image.py`, because the builder's bytes are hashed into the seed
  stamp. Then the run publishes a release whose body is only the generated
  `Full Changelog` line, so the notes are written *afterwards*, and their shape lives in
  exactly one place: that file's *The notes: Chinese and English, four sections in each…*,
  which fixes the four headings (`新增功能`, `体验优化`, `问题修复`, `其他变更`), their
  English block in the same structure, omits an empty section rather than writing `"无"`,
  keeps the one-line bullets and the upgrade sentence between the table and the changelog
  link, and is applied with
  `gh release edit v<version> --notes-file .release/notes-<version>.md`. The same file owns
  the tag-and-release refusal rules and what a partial keystore does — none of which is
  visible from the run's own output, while the release itself is public the moment the run
  ends: a body invented from the previous release's shape is published before anyone can
  catch it.
- **Reading the checklist is not doing it.** The *Before you dispatch* boxes are executed,
  not skimmed: the dependency/component sweep, the device half, the layout pass and the
  local build must all be green before a publish request is acted on. A publish request
  puts the checklist in scope; it is not permission to skip it, and a report that does not
  name which checks were run is not evidence that they were.
- **Nothing here pushes, tags or branches unasked.** A request to publish is the
  asking; see *Commits* above.

## Hard constraints — do not "fix" these

**The application id must be exactly 10 characters.** `pi.kit.mob`. The bundled
Termux image is relocated from `com.termux` (also 10) by a length-preserving byte
rewrite, so a different length corrupts the binaries. `app/build.gradle.kts` and
`tools/prefix_patch.py` both enforce it.

**`targetSdk` stays 28.** Android 10 refuses `exec()` of files in an app's own
writable data directory from the `untrusted_app_29` SELinux domain up, and the whole
runtime lives there. AOSP's policy grants `app_data_file:file execute_no_trans` from
`private/untrusted_app_27.te` (`25 < targetSdkVersion <= 28`) and not from
`untrusted_app_29.te`, so 28 is the **highest** value that runs, not merely the safest
(ARCHITECTURE §1). The `ExpiredTargetSdkVersion` lint warning is expected.

**Cleartext stays allowed (`android:usesCleartextTraffic="true"`).** The model-list
probe is the app's own `HttpURLConnection` request, so removing the flag makes every
`http://` custom endpoint list nothing while a chat to the same address keeps working:
pi posts from the bundled Node runtime, whose sockets the platform's cleartext policy
does not govern, and the key already travels there unencrypted. "Hardening" this back
to https-only protects nothing, reads as "cannot connect", and strands the LAN servers
the custom endpoint exists for; a per-host config cannot replace it because the host is
typed at runtime (ARCHITECTURE §6.1). Check: the merged manifest carries the attribute,
and an `http://` endpoint answers its model list.

**The app keeps `minSdk 26` even though `miuix-blur` declares 33.** `miuix-glass`
pulls `miuix-blur`, whose manifest says API 33 because `android.graphics.RuntimeShader`
starts there. `AndroidManifest.xml` overrides that one library and every glass call site
is gated by `isRuntimeShaderSupported()`; below 33 `rememberPiBackdrop()` returns null
and `PiGlass.panel` draws its opaque fill. Do not "simplify" this by raising `minSdk` — the
README promises Android 8.0 — and do not add a glass call site that bypasses
`PiGlass`/`rememberPiBackdrop`, which would touch the shader on a device that cannot run it.

**The prefix is an absolute path compiled into every binary.**
`/data/data/pi.kit.mob/files/usr`. Nothing may move it, and
`BootstrapInstaller.verifyPrefixMatchesImage()` compares inode identity (not
strings) because `/data/data/<pkg>` and `/data/user/0/<pkg>` are bind-mounted views
of one directory.

**Every recursive delete goes through `env/SafeDelete.kt`.** It is the only one,
and it refuses any path outside the app's private data directory. Do not add
`File.deleteRecursively` anywhere.

**No vertically scrollable component may be measured with an unbounded height.**
`MarkdownText` is a plain `Column`, and it has to stay one: a transcript item is
measured with an infinite main-axis constraint by the outer `TranscriptLayout`, so a lazy
list inside a reply throws
`IllegalStateException: Vertically scrollable component was measured with an infinity
maximum height constraints`. Making the container lazy again — tempting for a
300-block reply — is still the crash.

**A keyboard frame is not a scroll event.** `ChatViewport` measures the band and
`TranscriptLayout` places cards in that pass (§7.1, §7.3). A short chat starts at
the header with spare space below; the keyboard uses that space first. Only an
overflowing tail follows the band. In history the same line stays at the same
screen y as the keyboard or a wrap covers more of the page. Check *during* a
reversal: matching a chip is correct at the tail but a bug for both a short chat
with room and history. Pause inside a growing reply through completion too: the
summary above it can move the prose even if the outer card is stationary. Do
not chase these changes with scroll requests.

**A formula is typeset by JLaTeXMath, and its line box has to be built around it.** The renderer is
`ru.noties:jlatexmath-android` (`MathCache.kt`'s `typeset`), and the vertical placement is the
caller's job. Compose places an inline placeholder by an *edge*, and of the edges in
`PlaceholderSpan.getSize` only **`TextCenter`** grows both the ascent and the descent — which is what
a formula needs — so `MathView.kt` declares the smallest box centred on the text's centre that
contains the formula's ink and draws the drawable inside it at the offset that puts the formula's
baseline on the line's. The ascent and descent come from a `TextMeasurer` measurement of the same
style, because the sentence's font decides them. ARCHITECTURE §12.2 has the two failed
attempts and the full mechanism.

**A formula the renderer refuses is rewritten before it is given up on.** `LatexCompat.kt` drops
numbering (`\tag`, `\label`, `\nonumber`), unwraps decorations (`\cancel{x}` → `x`), renames
`\ce` to `\text` and `\color` to `\textcolor`, and aliases `color` in JLaTeXMath's own macro table
where it can. Only then does the formula fall back to being drawn as its source, with a `Log.w`
naming the body — a formula that silently shows its source is a bug report waiting to happen.

**Do not go back to a Compose-measured renderer.** `io.github.huarangmeng:latex-renderer` typeset
from KaTeX's metrics and cost **21.7 ms per formula**: 142 formulas took 3078 ms on `MathCache`'s
worker, where JLaTeXMath lays the same formula out in **0.42 ms** on the same emulator. Moving that
work off the UI thread — which `MathCache` does, and should keep doing — is not a substitute for the
renderer being cheap: it was tried first and the reply was still slow. What the swap cost is real
and is recorded in ARCHITECTURE §12.2: the ink is fixed at typeset time (so a theme change re-typesets,
0.35 ms a formula), and the MathSpeak accessibility description is gone, leaving the LaTeX source as
the placeholder's alternative text.

**Keep JLaTeXMath whole in the release build, and check the APK that ships.** R8 runs only in the
release variant, and JLaTeXMath resolves its command table **by name at run time** — `MacroInfo`
and `TeXFormulaParser` use `Class.forName`, `getDeclaredMethod`/`getMethod` and
`getDeclaredField`, so a member nothing appears to call is deleted and the lookup returns null.
Measured on one 42-construct sweep: the debug APK fell back on `\oiint`/`\oiiint` only, the release
APK additionally on `\dfrac`, `\tfrac`, `\left\{…\right.`, `\begin{align}`, `\operatorname` and
`\substack` — a difference no debug build shows, which is how it reached a phone while
every formula test on the emulator was green. `app/proguard-rules.pro` keeps the whole
`org.scilab.forge.jlatexmath` package (330 KB of classes against a 112 MB release APK, and **218**
reflective entry points to guess wrong about otherwise), and `tools/check-release-math.py` — called
by `build-apks.py` **after** the APKs are built, not from its `checks` list — fails when a release
APK's dex has lost them. **A formula verified on a debug build is not a formula verified on the
build people install**; ARCHITECTURE §12.2 carries
the numbers.

**A prompt's picture is drawn from `files/chat-pictures`, and the transcript carries only its
name.** `ChatItem.User.imageKeys` is `ChatImages.keyOf` of the base64 pi echoes; the bytes never
enter a `ChatItem`, because four megabytes of photo is five and a half of encoded text per turn,
re-measured on every frame of a scroll. The copy is written at send time and re-derived from the
session file for a conversation that predates it, so the key's derivation is a contract, not an
implementation detail: it digests the **encoded text** (which is what lets the send path and a
restored record agree without a decode), and changing it silently orphans every copy on disk.
A prompt whose copies are all gone draws the count line and a single missing one draws a
placeholder tile — a cache miss is a state the page draws, never an error.

**A picture is fitted to 3000 px before it is sent, and `models.json` declares the same
number.** `SendImage.kt` scales and encodes anything above `SEND_IMAGE_MAX_EDGE` or
`SEND_IMAGE_MAX_BYTES`, and every model entry PiKit writes names
`inputLimits.images.resize.maxWidth/maxHeight` (`PIKIT_IMAGE_MAX_EDGE`). The two halves have
to agree: pi only passes the bytes through when its own limit is at least as large, and a
picture pi rescales is a second picture the transcript is not drawing. The copy in
`files/chat-pictures` is then the sent bytes verbatim, not a re-encode of them.

**A file attachment's copy lives in `files/attachments`, never in the cache and never in the
workspace.** The absolute path of a `文件` attachment is written into the prompt and drawn again in
the transcript for as long as the conversation exists, so a directory the platform may empty turns
the history into a lie; the workspace is the other refusal, because an attachment is staging for one
message rather than project content. The directory is held to a 256 MB budget and it **travels in the
backup with `CONVERSATIONS`** — the session holds the path and none of the bytes, so the copy is the
only thing a restore can put back. ARCHITECTURE §7.1 and §10.2 have both arguments.

**Do not hand-draw an icon, and do not adjust one you did not draw.** Six revisions of one 24-unit
glyph were rejected, and every one looked reasonable on the way; ARCHITECTURE §12.3 has that
sequence. Two exceptions are the *navigation* marks in `ChatScreen.kt` — the terminal's (a chevron
and an underscore) and the drawer's (a long rule over a short one), two strokes each at Miuix's own
line weight — because the library's set has neither a terminal glyph nor that handle, and the
conversation page's capsules need both; they are navigation marks, not the app's mark, and the
launcher glyph is still the only hand-drawn figure that has to survive being looked at.
**Render candidates at the size the app draws them, and choose from those** — a 64dp
preview says nothing about whether a glyph survives at 21dp. And **a resource that fails to compile
is silently replaced by a cached older one**, which is how a drawable went missing from three APKs:
`unzip -l app-debug.apk | grep ic_whatever` is the check that settles it — **on a debug APK**,
because a release one renames every resource to a two-character path (`res/0K.xml`) and the same
grep returns nothing for a resource that is present and correct.

**A glyph from another set has another weight, so its size is a call-site decision.** ⌘ at the
21dp the Miuix glyphs beside it use is too heavy: Lucide draws that
figure out to 21 of its 24 units where Miuix's `Add` keeps its ink inside 14. It is drawn at
**17dp** in `ChatScreen.kt`, and the vector is untouched — scaling a borrowed glyph at the call
site is a layout decision; editing its geometry is the mistake the bullet above is about.

**A popup row is `PiMenuRow`, not a `BasicComponent`.** Miuix 0.9.4 measured a popup
column's children with an unbounded width, and `BasicComponent` answered an intrinsic query
by measuring with that width: its end-action budget `(available - 8dp) * 6 / 10` overflowed
`Int` at `Constraints.Infinity` and handed `Constraints.copy` a negative `maxWidth` —
`IllegalArgumentException: maxWidth must be >= than minWidth`, reproduced on the composer's
`+` menu and before that on the terminal's session roster. **0.9.5-beta01 fixed the measure**
with a `constraints.hasBoundedWidth` branch, so the crash is no longer the reason; the row
stays `PiMenuRow` because it carries the popup metrics (`body1`/`body2`, 20dp sides, 44dp
minimum, the press fill at `GlassPopupDefaults.ItemPressRadius`) and the choice/action/fact
semantics a preference row does not name. ARCHITECTURE §13 has the arithmetic and the reason
the row is hand-built.

**A popup menu is `PiPopupMenu`, and a settings row with alternatives is
`PiDropdownPreference`.** Miuix's `OverlayListPopup`, `OverlayDropdownPopup` and
`OverlayDropdownPreference` draw the **pre-OS4** panel — `surfaceContainer`, 16dp corners, no
blur, no stroke, no shadow — so every menu and every dropdown row was the one opaque
rectangle on a page whose bar, cards and dialogs are OS4 glass. The kit's pair uses the
library's glass surface or `GlassDropdownPreference` with the page's backdrop and
`PiCorner.popup` (24dp). A menu is *registered* into a bounded `PiPopupHostProvider`
rather than composed at its trigger. The host records the scene and draws menus in a
separate full-window sibling. Chat and history share that host: a lazy history row has
unbounded height and the in-place fallback crashed in `GlassPopupSurface`.
`tools/check-ui.py` refuses the old panels, the old preference rows and a `GlassPopup`
or `GlassTransformPopup` composed anywhere but the kit. Context menus pop out of their
anchor at 86% of the settled rectangle on `scaleIn`, travel the last 8dp and fade their
rows in over 80 ms **with the rows sharp from the first frame**; they close on the faster
`popupExit` spring. History registers at the drawer and snapshots the row bounds at hold.
Glass icon buttons morph from the button. The composer's chips and toolbar use
`PiPopupPlacement.Above` to morph from the real trigger to a viewport above it despite
the IME. These menus release touch as soon as dismissal starts.
A control in the page bar passes
`openBelow = LocalPiBarBottom.current` to move the expanded endpoint clear of the subtitle.
ARCHITECTURE §13, *Menus*, has the distinction.

**A `layerBackdrop` must not contain the glass controls that sample it.** `PiPage`'s bar
samples its body layer and chat chrome samples the transcript layer. The menu scene layer
can contain that chrome only because the chrome samples a different, inner recording.
Pointing the glass controls at a recording containing themselves made
`RenderNode::prepareTreeImpl` recursed until the RenderThread stack overflowed
(`SIGSEGV`, `SEGV_ACCERR`, `stack pointer is not in a rw map; likely due to stack
overflow`) — the app died before its first frame. A visual blur is the mild version of
this bug; the stack overflow is the real one.

**A Miuix window is driven by `show`, not by whether it is composed.** `WindowDialog`
and `WindowBottomSheet` animate out through that flag: raising one inside
`if (x != null)` removes it from the hierarchy with its content already gone, so the exit
plays over an empty panel and `onDismissFinished` never fires — and a remembered field
inside it carries one answer into the next question. `PiDialogHost` takes a required
`show`; the caller keeps the last value so the window can draw while it leaves.

**A page's subtitle is `PiPage`'s, not the bar's.** The library renders its own
`subtitle` with no line limit, so a sentence wider than the space beside the action icons wraps
and the bar — and every page's content rectangle with it — grows by a line; the terminal
measured it in English where the Chinese fits. `PiPage` draws the subtitle itself, one line with
an ellipsis, and reads `null` as "no subtitle" and `""` as "reserve the line while the value is
being read". Do not bypass it with `SmallTopAppBar(subtitle = …)` or
`GlassTopAppBar(subtitle = …)`.

**Every buzz goes through `ui/kit/PiHaptics.kt`, and the silences are part of the rule.** The
app's haptics are six moments — a hold that raises something, a mode that flips and stays
flipped, one row of a set becoming the chosen one, a key on a keyboard this app draws, a
tap on one of the conversation page's floating chrome capsules, and the composer's
send/stop disc — and everything else (page navigation, press states, typing, scrolling, a
result the same frame shows) is deliberately silent (ARCHITECTURE §16). A
`performHapticFeedback` or a `HapticFeedbackType` anywhere else is refused by
`tools/check-haptics.py`, which `build-apks.py` runs; another moment is an edit to the
chapter and to that checker's list in the same change, not a line at a call site. And
Miuix's own `Switch`, `Checkbox`, `RadioButton`, `Slider`, `RangeSlider`, `NumberPicker`
and `PullToRefresh` already perform haptics — wrapping one must not add a second.

**When the question is how something should look, ask for a picture of the thing wanted — not for a
menu.** The copy button took four rounds — six *containers*, then six glyphs from other icon sets,
then five more sets — before an SVG pasted into the conversation (`ic_copy.xml`) worked;
`ic_check.xml` is Lucide's check at about the weight of its walls, and `CopyButton.kt` is the one
composable all three copy buttons use. ARCHITECTURE §12.3 has the four rounds.

**A launcher icon is a manifest resource, so offering a choice of one is offering a choice of entry
point.** The manifest declares one `activity-alias` per icon over `MainActivity` — today
`pi.kit.mob.ui.LauncherDark` and `pi.kit.mob.ui.LauncherLight` — and the activity carries **no**
`MAIN`/`LAUNCHER` filter of its own, because with one it is a third home-screen entry.
`data/LauncherIcon.kt` is the only thing that enables one and disables the other, and it names both
aliases as strings: renaming one in the manifest is renaming it there too, or the choice silently
does nothing. A third icon is a third alias, a third `@mipmap/ic_launcher*` pair, one more enum
entry with its own `declaredEnabled`, and one more line in each catalog. The two foregrounds must
be one mark — `ic_launcher_foreground_light.xml` is `ic_launcher_foreground.xml`'s path data and
nothing else — and `tools/render-icon.py` fails the build on divergence, including the case where
the white icon's ink is the field it is drawn on, in both of its modes rather than only under
`--check`. ARCHITECTURE §9.2 has the rest.

**`Modifier.fillMaxWidth()` sets the *minimum* width, not just the maximum.** Inside a
parent that caps the width — `Box(Modifier.widthIn(max = …))` over a `BoxWithConstraints`
— it therefore asks for exactly the cap and gets it, which is how a two-character prompt
drew an 86%-wide bar. Size-from-content means *no* `fillMaxWidth` on the child at all;
the parent's `widthIn(max = …)` already leaves the minimum at zero.
`wrapContentWidth` is not the fix and is a no-op in that position, because the minimum
arriving there is already zero.

**A workspace is the directory pi is spawned in, and it is the write boundary.**
`$HOME/workspace` is the built-in one (`TermuxEnv.workspace`), never `$HOME` itself:
`$HOME` holds pi's configuration, the saved sessions, the `~/storage` links and every
workspace, so a path mistake there damages the agent rather than a project. The
directory is per conversation (`data/WorkspaceStore`, chosen with the composer's first
chip) and reaches the agent process as `PIKIT_WORKSPACE`, which
`tools/pikit-permissions.ts` reads as its writable root. The extension also lives inside
the runtime image, so an edit to it has to reach the image: `python tools/build-apks.py`
does that on its own (`IMAGE_INPUTS` — an image older than one of the files it is built
from is rebuilt, and the content-layer revision digest covers the archive that carries
the extension), and an APK built without it ships the previous policy.

**Three tiers, and the mode is a file.** `read-only`, `workspace-write` (the default) and
`full-access` are enforced by `tools/pikit-permissions.ts` on every `tool_call`, and the
tier is read from `$HOME/.pikit/permission.json` **per call** rather than from the
environment, so a change takes effect without restarting the agent. That one design
decision is what makes the composer's control usable; do not move it back into
`ShellEnvironment` (ARCHITECTURE §14 has the reasoning and what it cost). `python
tools/build-apks.py` covers it with `tools/test-permissions.mjs` — a rule table, not a
sanity check: every tier's refusal and its allowed counterpart is a case, and an
`AGENTS.md` sentence that disagrees with one is a bug (§14, `env/AgentContext`).

**Any directory may be a workspace; the write boundary is the workspace, not a list of
grants.** That includes `/sdcard` (once Android's "all files access" is granted), the app's
own tree, `$HOME` and `$HOME/.pi` — `WorkspaceStore.refusal` answers only "that is not a
directory". There is no second list of granted folders: the storage page that held one is
gone (§5), and `~/storage/shared` survives only as the one convenience link the shell and
pi's scripts type. A reader who starts a conversation in `$HOME` has made pi's own state
writable in the middle tier, which is the tier's promise applied to the folder they chose.

**Work mode is the same conversation as a hand-run `pi` TUI, never a degraded copy.**
The app's work launch (`PiSettings.toLaunchOptions` → `PiProcessLauncher.buildCommand`
and `ShellEnvironment.forPiAgent`) must give the reader what typing `pi` in the terminal
gives: the same bundled pi, `$HOME/.pi/agent` settings, prompt, `AGENTS.md`, skills,
extensions, tool loadout, model route, thinking level and session directory. When a pi
release moves the interactive path, read the changelog for both paths and give the
RPC work path the equivalent in the same change — pi 1.10.0's unchanged-row transcript
cache is regular-mode TUI only and never reaches `--mode rpc`. A difference kept on
purpose is named with its measurement in ARCHITECTURE §17; an app-only round trip,
copy or limit — a performance or compatibility difference — is a regression, not a
trade-off, unless the chapter says why.

## Commits — commit finished work yourself, push only when asked

**Commit when a task is done and verified; push only when the user says so.** The
old rule was *ask before every commit*, and what it produced in practice was a
tree that piled unrelated work up for hours until the pile was too tangled to
slice by hunks. The rule now is the opposite shape:

- **The gate is verification, not permission.** When one task is finished —
  code, tests and its chapter under `docs/architecture/` in the same change —
  run `python tools/build-apks.py` (or, for a Kotlin-only change that touches
  nothing the script checks, `./gradlew :app:testX64DebugUnitTest`), confirm it
  is green, and commit it yourself in that turn. Do not let a second task start
  on top of an uncommitted first one.
- **`git push` still needs an explicit yes, every time.** Local commits are
  cheap to rewrite and invisible to anyone else; a pushed one is neither. A
  turn that ends with committed-but-unpushed work says so in its summary —
  which commits are on `main` locally, awaiting the user's own push. **A request
  to publish is that yes for the whole release sequence**: “发新版本”, “发布” or
  “release <version>” means do the entire *Before you dispatch* checklist to green,
  bump, commit, push `main`, dispatch `release.yml`, then apply
  `.release/notes-<version>.md` with `gh release edit`. A local APK plus an
  unpushed commit is a half-done release, not a release — and so is a published
  release whose dependency sweep and device pass were skipped.
- **Everything else that rewrites state stays ask-first.** `git stash`,
  `git checkout`/`restore`, branch creation, tag creation, `git reset`, `git
  rebase`, `git init` — none of these is part of "finishing a task". Read-only
  commands (`status`, `diff`, `log`, `show`, `blame`) are fine at any time.
- **Only your own work.** This authorises commits of the hunks you wrote this
  turn. The tree often holds uncommitted work from another agent or from the
  user; see *Several agents work this tree* below.

**One concern per commit.** A turn that answers two questions is two commits rather
than one whose subject carries an "and": a fix and the documentation that describes
it are one concern, but two unrelated fixes are not, and neither is a feature plus
the sentence in the docs that happens to mention it. A file is routinely shared by
two concerns — a locale catalog, a screen, the installer — and staging selected
*hunks* (`git add -p`, or `git apply --cached` for a slice of a diff) is worth the
trouble when the alternative is a subject that lists things.

## Several agents work this tree

**More than one agent may be changing this repository at the same time**, in
separate sessions, against the same working tree and the same `main`. Most
collisions are avoidable with a few habits:

- **The working tree is shared; your task is not.** Before staging, run `git
  status` and `git diff` and *read* what is there: uncommitted hunks you did
  not write may belong to another agent's half-finished task. Stage selected
  hunks — never `git add -A`, never `git add .` — and say in your summary what
  you left behind. A commit that sweeps up another agent's work is a commit
  with your subject on somebody else's diff.
- **`git stash` is forbidden here.** It is the one command that can hide
  another agent's in-flight work where they will not find it. Slice your own
  hunks out instead.
- **Keep tasks small and commit promptly.** The longer a change sits uncommitted,
  the more likely a parallel agent edits the same file and the harder the hunk
  split becomes. This is the other half of why finished work commits immediately
  (see above).
- **Check before you build.** `python tools/build-apks.py` wipes and rebuilds
  outputs under `app/build/` and `.runtime-build/`; that is harmless to another
  agent's sources but not to its in-flight verification. If another session is
  mid-run (its Gradle daemon busy, its log still writing), prefer the fast
  Gradle test task until it is done — the two can share the daemon; two full
  APK builds at once cannot share anything.
- **Do not "help" another task's files.** A typo you spot in a file another
  agent is editing is either left alone or reported, not fixed: your edit lands
  in its diff, and neither of you can stage cleanly afterwards. Fix it in a
  follow-up turn once its commit has landed.
- **Expect your base to move.** You did not rebase anyone: another agent's
  commit can land on `main` between your status checks. Read `git log` again
  before reporting "the tree is clean", and if a merge is ever genuinely
  needed, stop and ask — merging is not part of finishing a task.
- **One user, many agents: the user approves pushes.** When two agents both
  hold unpushed commits, pushing is serialized by the user, not negotiated
  between agents; both report and wait.

## Commit message format

When a commit *is* requested, use Conventional Commits. **Only the subject line is
required — the body and the footer are optional**, and a subject-line-only commit
is often the right choice for a small change.

**A message is short: the subject plus at most five bullets of one or two lines each.**
A change that does not fit in that is two commits, or the detail belongs in a document
under `docs/` that the message points at. The body says *why*; the diff already says
*what*, and a message nobody reads to the end is not a record.

- **Subject** — `<type>(<scope>): <subject>`. Imperative mood, no trailing full
  stop, lower case after the colon, at most 72 characters. It says what the commit
  does to the tree — "reject a recursive delete outside $HOME", not "rejected".
- **Type** — `feat` (new user-visible behaviour), `fix`, `refactor`
  (behaviour-preserving), `perf`, `docs` (documentation or comments only), `test`,
  `build` (Gradle, image builder, dependencies, packaging), `ci`, `chore`.
- **Scope** — optional, lower case, one word: `chat`, `settings`, `storage`,
  `env`, `locales`, `pi`, `terminal`, `build`, `tools`, `docs`; omit it when the
  change spans the project.
- **Body** — optional, blank line after the subject, wrapped at 72 columns.
  Explain *why*, not what: the diff already says what. **When it is more than a
  line or two, write it as a bulleted list, one point per bullet**, rather than a
  dense paragraph. Say how a bug manifested and what the evidence was, and name a
  design that was rejected along the way.
- **Footer** — optional, blank line before it: `Refs:`, `Closes:`,
  `Co-authored-by:`, or `BREAKING CHANGE:` followed by what breaks and what to do
  about it.

```
fix(chat): fold a restored conversation's turns

Turns are re-derived from the stored messages with the same rule the live
reducer uses; a turn closes at its own last message rather than at the next
prompt, which billed the idle gap to a turn that had already finished.
```

## Conventions

- **Comments explain *why*, and name the measurement**, and several record a
  design that was tried and failed with the number that settled it ("the labels
  landed at y=1454 with the keyboard up against y=2274 with it down"). Keep the
  reasoning for a rejected design when you remove the behaviour: it moves into the
  chapter under `docs/architecture/` that describes it, and is never deleted.
- **Prose states the problem, not who reported it.** A chapter, a comment or a
  commit message describes what was observed and what it measured — "a
  two-character prompt drew an 86%-wide bar" — and never dates a section, quotes a
  bug report as the subject of a sentence, or writes "the reader reported X".
  Quoting a specification, a log line or an interface string is fine; narrating a
  report is not. What a report *established* stays, because that is the rejected
  design's reasoning.
- **User-visible text goes through the catalogs**, never inline. `locales/Strings.kt`
  declares the interfaces; the three catalogs implement them, and the compiler
  refuses one that is missing a member. Prose is the exception: `TerminalBanner.kt`,
  kept concise and parallel across languages.
- **The conversation reducer is pure and Android-free.** `ConversationReducer` takes
  `(ConversationState, PiRecord, now)` and returns state, which is what makes the
  state machine testable on the JVM against captured wire traffic — keep it that
  way, including passing `now` in rather than calling `System.currentTimeMillis`.
- **Tests that pin behaviour beat tests that mirror it.** `ChatFoldTest` and
  `RealCaptureTest` exist because a hand-written fixture once agreed with a bug:
  pi sends no `id` on `toolcall_delta` records, the reducer read one, and the
  fixture matched. Add the test that fails without your fix.
- **Kotlin formatting**: 4-space indent, trailing commas, `internal` for things
  only the tests or the same module need. Tests are plain JUnit, with no
  Robolectric and no instrumentation.
- **A new `PiSettings` field lands in five places, and `publish()`'s defaults hide
  the one that is easy to miss.** The data class, the constructor, `update()`'s
  preference write, `update()`'s `publish(…)` argument list, and `reload()`'s.
  `publish()` defaults every parameter to the *currently published* value, so a field
  whose preference is written but not passed is stored and never published: nothing
  fails to compile, the file holds the new value, and the control snaps back on
  screen. `SettingsStoreTest`'s round-trip sweep is written to catch the next omission
  without naming a field.
- **A dead `Strings` member is a standing condition, not a one-off.** The compiler
  requires every catalog to override every member and cannot see a member nothing
  calls, so they rot in place; delete one as soon as its last call site goes, or the
  next reader assumes the interface still uses it. Removing a key means removing it
  from `Strings.kt` (declaration and the KDoc above it) and all three catalogs by
  **line range** rather than by pattern — a multi-line body plus a trailing `+` makes
  a pattern delete cut the entry beside it, which is how one script removed a hundred
  legitimate lines.

## Things that will waste your time if you do not know them

- **An empty `adb devices` means start your own AVD, not report a missing device.** Run
  `python tools/emulator.py start` (the AVD name lives in the ignored `local.properties`
  as `pikit.avd`, or in `PIKIT_AVD`) and wait for `adb shell getprop sys.boot_completed`
  to answer `1`. Every call starts a fresh instance on the first free port and prints its
  serial; it never reuses one that is already booted, because that one is probably
  another session's work. Stop yours when the task is done (`python tools/emulator.py
  stop`); the tool does not cap how many run, so a forgotten instance is the only thing
  that piles up. On software rasterisation
  (`-gpu swiftshader_indirect`) the GPU context times out
  (`dumpsys gfxinfo`: `GPU Context timeout: 10`, frames at 4950 ms) and the app's window
  never finishes its first draw, while `dumpsys window` calls it visible and
  `dumpsys input` calls it `NOT_VISIBLE, alpha=0` with a blank `screencap` — and
  `uiautomator dump` still returns a correct tree, so it looks like a broken instrument
  rather than a broken backend.
- **An emulator without a lease is not yours to stop.** A bare `emulator -avd …` cannot
  find the private `pikit.avdHome`; one that sets `ANDROID_AVD_HOME` explicitly runs
  outside the lease registry. `status` prints `unmanaged: emulator-… is booted without a
  lease`, `start` ignores it and adds its own instance, and `stop` only touches this
  session's leases — `--force` is only for an owner process already gone.
- **A clip computed during measure is recorded once into the layer it clips.** The
  edge-revealed glass menu built its rounded clip path in the `Layout` measure block;
  the rows' layer was recorded on the first frame, when the panel was one row tall, and
  grew without re-recording the path, so a four-row menu drew only its first row while
  `uiautomator dump` listed all four. Compute an animated clip in `drawWithContent` from
  the animation state, not in measure — and treat an accessibility tree that sees a row
  as no evidence that the row is drawn.
- **A scaled layer scales its clip.** The morph menu's rows are laid out at the settled
  panel's size and scaled into the growing frame, and `clip = true` with the panel's own
  shape clipped them to the settled height scaled by the width's share of the travel —
  taller than the frame on every frame before the last, so the rows past the frame's
  bottom edge were drawn on the page (measured with the model menu: `deepseek-chat`
  under the glass for the whole opening, crossing the composer). Clip to the *frame*,
  expressed in the layer's unscaled space (`frameClip` in `PiAnchoredMenu.kt`). A clip
  that is the wrong *size* looks exactly like a clip that is not applied, and so does
  wrapping the rows in a node of their own: a `graphicsLayer { clip = true }` or
  `Modifier.clip` on a node whose reported size is not the frame does nothing visible.
- **A tier's refusal is a sentence the model can act on, not a wall.** The extension
  matches paths in a command's *text*; a path built at runtime is not caught. Say
  "checked on every tool call", never "prevented" — the interface and the docs use the
  same words on purpose.
- **`pkg install` relocation has two paths** — apt's `DPkg::Pre-Install-Pkgs` hook
  (`pikit-relocate --apt-list`, which reads the archives apt is about to hand to
  dpkg from stdin), plus a `bin/dpkg` wrapper around a renamed `bin/dpkg.real`.
  The wrapper is not redundant: it covers every install apt did not mediate, and
  the hook cannot be replaced by a scan of apt's cache (ARCHITECTURE §4).
- **The relocator is the one file the build's prefix rewrite must not touch.** It
  is listed in `prefix_patch.NEVER_REWRITE`; without that, `OLD_ID` becomes
  `NEW_ID`, every archive is "already relocated", and no package installs. Run
  `node tools/pikit-relocate.js --selfcheck` after touching the build (ARCHITECTURE
  §4).
- **A profile always owns its own Pi provider id and credential variable.**
  `ProfileAddressing.runtimeProviderId` is used by `models.json`, launch, `set_model`
  and terminal defaults. It includes the profile id, provider, endpoint and API, not
  its key, its model, or its position. Native ids are never app aliases: one official
  profile and one relay with the same model id must never share a credential or URL.
- **Build the projection and the environment from the same `PiConfigSnapshot`.**
  The host lock spans atomic publication through the RPC handshake. Keys are passed
  as `$PIKIT_KEY_…` references, never `--api-key` and never native environment
  variables. `ProfileRoutes` verifies provider, model, API and base URL; a missing
  route is a refusal, not a fallback to the native provider. Re-check after session
  replacement and before prompting. A failed or ambiguous `prompt` is not replayed.
- **The live conversation owns its profile choice.** An unrelated window's picker
  change is not a reason to change this child's route. Use the child's loaded
  projection for an RPC switch; a key or endpoint edit needs a new child, not a
  second `set_model` under the old environment. Persist profile changes before
  publishing them and reject stale picker rows.
- **Catalogue updates do not launch or restart agents.** RPC agents and probes use
  `--offline` to disable automatic catalogue-network updates, not model requests.
  `pi update --models` runs in its own scratch agent dir with public placeholders,
  not the app profiles or `auth.json`. The launcher reads Pi's bundled provider
  facts and the cached catalogue; `storeModelFacts` is intentionally stripped of
  route fields and cannot be used to recover a native endpoint. ARCHITECTURE §7.2.
- **The emulator's DNS comes and goes.** Measured on the Medium_Phone AVD
  (Play-Store `user` build): `ping api.deepseek.com` and `ping github.com` both
  resolve, and a `pi` run by hand reached the provider and got a real `401` back —
  so a test that needs the network is worth attempting. When it does not resolve,
  nothing local fixes it: `getaddrinfo` goes through `netd`, so neither
  `resolv.conf` nor `/etc/hosts` helps, and `tools/dns-pin.cjs` plus a
  `dns-pins.txt` in the app's `files/` directory is the workaround.
- **`-no-window` is not a performance measurement.** It removes the surface the
  frame scheduler presents to; a 320 ms drawer swipe measured 4–5 frames and
  80–100% janky there, against 40 frames and 5% janky under `-qt-hide-window` once
  the first open had warmed Compose (19–26 frames and 11–26% on the first open
  after launch) on the same snapshot. Use `-no-window` only for ADB-only checks,
  and use `python tools/emulator.py start` for the routine quickboot path.
- **A quickboot snapshot is an old disk, and `-no-snapshot-save` keeps it old.** The
  snapshot carries the APK and runtime from the moment it was written; loading it
  returns the guest clock to that date. A fresh build therefore looks like the
  previous UI on the next start. A normal `adb emu kill` saves the snapshot; use
  `-no-snapshot-save` only when the cold-boot path is the subject. Medium_Phone
  quickboots in 5.5 s; a new AVD with no snapshot may take minutes.
- **A fresh `google_apis` 36.1 AVD with `-gpu host` can loop SurfaceFlinger.** It
  aborts every 20–25 s on `!rcEnc->featureInfo()->hasReadColorBufferDma` in
  `GoldfishMapper::readFromHost`, leaving `adb devices` at `device` while
  `sys.boot_completed` never arrives. The Play Store Medium_Phone image is stable;
  on an NVIDIA host try `-gpu angle_indirect` for a new image instead of tuning RAM
  or core count.
- **`appops set <pkg> MANAGE_EXTERNAL_STORAGE deny` is not enough** to revoke "all
  files access": the uid mode stays `allow`. Use `appops set --uid <pkg> … deny`.
- **The screen is about 48 columns wide** on a 1080px phone, which is why
  `TerminalBanner.kt` pads its command column to that width.
- **`--refresh-images` rebuilds the image; pi is pinned, not refreshed.**
  The `pi` pin in `tools/image-versions.json` is the release the image vendors (the
  builder reads it as `PI_VERSION`), and the cache records which version it holds, so
  bumping the pin re-vendors on the next build. `--pi-version <version>` overrides it
  for one build. A cache written before that marker existed re-vendors once, which is
  not a bug.
- **A stale APK comes from the Gradle build cache, not from packaging.**
  `build-apks.py` recognises the failure (an APK larger than its own entries) and
  retries that variant once with `--no-build-cache`; if it happens twice, delete
  `~/.gradle/caches/build-cache-1`.
- **`miuix-material` and `miuix-squircle` are Java 21 bytecode while the unit-test JVM is
  17.** A file-level `val` that constructs `GlassShape` or calls a squircle builder makes
  that screen's `…Kt` class initializer throw `UnsupportedClassVersionError` for every
  test that loads the file — even a test of a pure function in it, and the message names
  the Miuix class rather than the file. Keep the reference inside the composable that
  draws with it (`ChatNotice`'s local is the pattern); the APK path desugars it, the JVM
  test path cannot.
- **The bundled `am` silently does nothing from the app's own shell.** Measured on
  the API 33 emulator: `am --version` prints the script's `0.8.1` and exits, but
  `am broadcast …` and a direct `app_process … com.termux.termuxam.Am to-uri …` both
  print nothing, exit 0 and deliver nothing from the app's UID (the same original
  `am.apk` prints `#Intent;action=x;end` as the shell UID). Do not build an
  agent-to-app channel on `am`; `pikit-settings` uses an atomic request file in the
  app's private files directory and a watcher in `PiHost` (§3).
- **The history starts at 0.1.0, which is the whole application as it then stood.**
  There is nothing before it to compare against, so `git log` and `git blame` answer
  "when did this appear" from that commit onwards. What explains *why* something is
  the way it is, is still the comments and `docs/architecture/`.
