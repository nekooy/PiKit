# Changing PiKit's source: build, test, and the rules that bind a change

This is the short orientation for a source checkout. The repository's own
`AGENTS.md` is **binding** and more complete: read it in full before editing.
`docs/README.md` is the index of every document, `docs/ARCHITECTURE.md` maps
§ numbers to chapters, and `docs/BUILDING.md` covers the machine setup and
device workflow. Answer from that checkout when it is the version being asked
about; say which checkout and commit you read.

## Repository map

| Path | What lives there |
|---|---|
| `app/src/main/java/…/ui/` (package `pi.kit.mob.ui`) | Compose screens and the Miuix-based kit (`ui/kit/`); read `docs/UI.md` before a UI change. |
| `app/src/main/java/…/pi/` | `PiAgentSession`, `PiProcessLauncher`, RPC client, reducer, model discovery, web-access store. |
| `app/src/main/java/…/data/` | Settings/profile stores, `BackupArchive`, session metadata, models. |
| `app/src/main/java/…/env/` | `TermuxEnv`, `BootstrapInstaller`, `AgentContext`, `PermissionPolicy`, `SafeDelete`, `PrefixPatcher`. |
| `app/src/main/java/…/locales/` | `Strings.kt` and the English / 简体中文 / 日本語 catalogs. User-visible text goes only through them. |
| `app/src/test/java/…/` | plain JUnit tests, no Robolectric, no instrumentation. |
| `tools/` | `build-apks.py` (one build), `build-runtime-image.py`, `verify-runtime-image.py`, `prefix_patch.py`, `pikit-permissions.ts`, `pikit-web.ts`, `pikit-chat-prompt.ts`, `pikit-relocate.js`, `test-*.py`/`*.mjs` and `check-*.py`. |
| `tools/pikit-doc-skill/` | this bundled skill's source (`SKILL.md`, `references/`). |
| `docs/architecture/` | one chapter per topic; every § number resolves to one file. |
| `terminal-emulator/`, `terminal-view/` | the two vendored Termux modules. |

## Commands

```bash
python tools/build-apks.py                    # prerequisites, checks, all tests, four APKs
python tools/build-apks.py --debug-only --flavor x64   # one debug APK, the dev loop
./gradlew :app:testX64DebugUnitTest         # JVM suite for one flavour; no :app:testDebugUnitTest
./gradlew :app:compileX64DebugKotlin          # quick Kotlin-only compile check
python tools/build-runtime-image.py --all     # the runtime image alone
python tools/verify-runtime-image.py          # self-consistency of the built images
```

There is no `:app:testDebugUnitTest`: the ABI is a product flavour, so the task
name carries it. `python tools/build-apks.py` is the gate: its `checks` list
runs the Python/Node checkers (`test-vendor-trim.py`, `test-relocate.py`,
`test-image-revisions.py`, `test-pikit-doc.py`, `test-pikit-doc.mjs`, …) beside
the JVM suites; `check-release-math.py` runs after packaging because it reads
the release APK. **A new standalone checker under `tools/` or a Gradle test task
must be added to `build-apks.py` in the same change — a list it does not know
about does not fail, it goes missing.** A checker that reads an APK is called
from `main()` after the build, not from `checks`.

Prerequisites for a desktop build: JDK 17–26, Android SDK with `compileSdk
37.2` + build-tools + NDK r30, Python 3.10+ with `zstandard`, Node.js (+ npm to
vendor pi). Build output is `app/build/outputs/apk/<flavor>/<buildType>/`.
`--refresh-images` rebuilds the image; `--clean` removes built APKs first.
`docs/BUILDING.md` has the full flags, signing, emulator traps and device
workflow.

## The runtime image is generated, and has two layers

`tools/build-runtime-image.py` writes `bootstrap.zip`, `overlay.zip`,
`content.zip`, `revision.txt`, `content-revision.txt` and `build-metadata.json`
into `app/src/<flavor>/assets/runtime/<abi>/` (ignored, not committed).

- **Seed** = `bootstrap.zip` + `overlay.zip`: the dpkg-managed Termux
  environment. Unpacked once, then evolved by `pkg upgrade`. Its stamp covers
  the environment's *shape* (bootstrap tag, package names, the sources that
  assemble it) and deliberately not package versions.
- **Content layer** = `content.zip`: everything PiKit owns — pi and its
  dependency tree, `pikit-web`, the permission and chat-prompt extensions, the
  relocator, wrappers, `pikit-doc`. Its stamp covers the archive's bytes and the
  pinned versions. On update `BootstrapInstaller.replaceContent` deletes each
  root named by `CONTENT-PATHS.txt` and re-creates it from the archive — whole
  root wholesale, so a file a new pi dropped cannot survive inside a stale
  directory. `CONTENT_PATHS` in `build-runtime-image.py` is the boundary; a new
  app-owned path must be added there or it will never be updated.
- **`IMAGE_INPUTS` in `tools/build-apks.py` is the hand-kept list of every
  repository file that decides what an image contains** (the builder, prefix
  rewriter, pinned versions, every bundled source file). `build-apks.py`
  compares image timestamps against it and rebuilds a stale image. It is
  checked: `image_input_manifest_errors()` reads the builder's own source and
  names a file the list lacks. **Adding a file the builder copies means adding
  it to `IMAGE_INPUTS` in the same change.**

`tools/verify-runtime-image.py` is the offline assertion that a built image is
self-consistent: symlinks resolve, shebangs exist, ELF architecture/runpath,
pi docs completeness, layer split exactness, dpkg ledger, prefix rewrite —
and the bundled doc skill's presence. `tools/test-image-revisions.py` pins what
the two stamps cover. Neither replaces a device run for UI.

## How the bundled pikit-doc skill reaches the phone

This is a worked example of an image change:

- Source is `tools/pikit-doc-skill/SKILL.md` plus `tools/pikit-doc-skill/references/*.md`.
  It is the manual, not generated; edit it and rebuild.
- `install_web_extension` in `tools/build-runtime-image.py` stages the source
  into the existing bundled **`pikit-web` package** at
  `lib/node_modules/pikit-extensions/node_modules/pikit-web/skills/pikit-doc/`
  and its `package.json` adds `"skills": ["./skills"]` beside the existing
  `"extensions": ["./index.ts"]` under `pi`. That package is already registered
  by absolute path in `$HOME/.pi/agent/settings.json`'s `packages` (see
  `settingsWithPiDefaults` in `PiAgentSession.kt`), which is what makes pi
  auto-discover the skill as `skill:pikit-doc` in work mode. No `$HOME` copy
  and no installer step exist: the whole path lies under the existing content
  root `lib/node_modules/pikit-extensions`, so a content update replaces it
  wholesale; the content digest hashes the archive bytes.
- `pi --no-skills` (chat mode, title generation) disables discovered and
  configured skills including package skills; only an explicit `--skill` path
  survives, and neither launch passes one. Do not remove `--no-skills` from
  `PiProcessLauncher.buildCommand` or `buildTitleCommand`.
- `tools/test-pikit-doc.py` is the static checker: frontmatter, link completeness,
  coverage, content-root membership, every skill file in `IMAGE_INPUTS`, the
  checks-list registration. `tools/test-pikit-doc.mjs` drives the vendored pi's
  RPC `get_commands`: the package skill is present normally (`skill:pikit-doc`)
  and absent with `--no-skills`. `verify-runtime-image.py` checks the built
  archive carries the skill and the manifest's `pi.skills`.
- A change to any file under `tools/pikit-doc-skill/` is an `IMAGE_INPUTS`
  edit: `build-apks.py` rebuilds the image before the APK. Add a new reference
  and it must be linked from `SKILL.md` and listed in `IMAGE_INPUTS`; the
  checker fails otherwise. Version in frontmatter/gradle is 0.8.10; a release
  bump updates it with `gradle.properties`.

## Hard constraints — a change must not break these

Read `AGENTS.md`'s *Hard constraints — do not "fix" these* in full. The most
commonly hit:

- Application id exactly `pi.kit.mob` (10 characters — the Termux prefix rewrite
  is length-preserving). The prefix is `/data/data/pi.kit.mob/files/usr` and
  cannot move. `targetSdk` stays 28 (execute from app data); `minSdk` stays 26;
  cleartext traffic stays allowed for LAN endpoints.
- Every recursive delete goes through `env/SafeDelete.kt` — never
  `File.deleteRecursively`.
- No vertically scrollable component measured with unbounded height. Keep
  `MarkdownText` a plain `Column`.
- A new `PiSettings` field lands in five places (data class, constructor,
  `update()` preference write, `update()` publish argument list, `reload()`);
  `publish()` defaults hide a missing argument. `SettingsStoreTest`'s
  round-trip sweep catches the next omission.
- User-visible text goes through the three catalogs (`locales/Strings.kt` and
  the three `*Strings.kt`), never inline; a removed `Strings` member is
  deleted from all four places.
- Version lives only in `gradle.properties` (`pikit.versionName` bare
  major.minor.patch; `versionCode` up every release).
- A change to a chapter's behaviour edits its `docs/architecture/` chapter in
  the same change; docs are English; both READMEs are a mirror.
- New checker → `build-apks.py`'s `checks` list (an APK reader is called in
  `main()` after the build). New module/test task → `run_tests()`. New image
  source → `IMAGE_INPUTS`. New prerequisite → `check_prerequisites()`.
- Do not hand-draw an icon; use the kit (`PiGlass`, `PiPage`, `PiMenuRow`,
  `PiPopupMenu`, … — `docs/UI.md`), and use `PiHaptics` for the six haptic
  moments only.
- Do not weaken the JLaTeXMath redirection in `app/proguard-rules.pro`; a
  formula verified on debug is not verified on release (`check-release-math.py`).

`AGENTS.md` has the rest, with the measurements and rejected alternatives.

## Working rules in this repository

- **Read the owning chapter, then the code around the change**: call sites,
  tests, neighbouring files. A comment citing `ARCHITECTURE §…` is a pointer,
  not decoration. If chapter and code disagree, settle it in the same change.
- **A fix is a question about every sibling**: the same shape elsewhere, the
  other implementations of a contract, neighbours of a surface, the data half
  (backup, restore, `BackupArchive`). Check them and name what you checked.
- **Tests that pin behaviour beat tests that mirror it.** Add the test that
  fails without the fix. JVM tests are plain JUnit, no Robolectric.
- **Do not commit, push, stash, reset, rebase or branch unasked.** Commit your
  own finished, verified work only if the repo workflow asks; never include
  another agent's uncommitted hunks (`git add -A` is forbidden); `git stash` is
  forbidden. Conventional Commits subject; one concern per commit.
- **A measurement lives with the design that settled it**; prose states the
  problem, not who reported it; a rejected design stays recorded in the chapter.
- **`build-apks.py` wipes `.runtime-build` staging and `app/build/` output**:
  do not run two full builds at once; for a Kotlin-only change the Gradle task
  is enough; an image edit needs the builder (or `build-apks.py`), then
  `verify-runtime-image.py`.

## Where to look for a topic

`docs/ARCHITECTURE.md`'s table is the map: §1 the prefix; §2 talking to pi
(RPC/flags); §3 what is baked in; §4 package relocation; §5 storage and
safety; §6.1 custom endpoints; §6.2 model page facts; §7.1 composer; §7.2
model/thinking switches; §7.3 transcript; §7.4 terminal keys; §8 restoring a
conversation; §9.1 pages; §9.2 settings furniture; §9.3 web access; §9.4
maintenance; §10.1 process ownership; §10.2 state and backup; §11 vendored
code; §12.1–12.3 rendering; §13 design language; §14 permissions; §15 many
conversations; §16 touch; §17 work and chat. For a UI change read `docs/UI.md`
first and the Miuix/Mishka references it links. For a release read
`docs/RELEASING.md` in full. For recurring chores `docs/MAINTAINING.md`.
