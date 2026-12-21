# 3. What is baked in, and why `rg` and `fd` are not optional

*[Architecture](../ARCHITECTURE.md) §3.*

Pi's `grep` tool shells out to `rg` and its `find` tool shells out to `fd`. Pi
normally downloads those itself, but it explicitly refuses on Android, on the grounds
that the upstream Linux builds are glibc-linked and will not run on bionic — it tells the
user to `pkg install ripgrep` instead. That refusal happens at *tool call* time, not at
startup, so a missing `rg` presents as a confusing mid-conversation failure. Both are
therefore unpacked into the image, along with `pcre2` (which Termux's `ripgrep` build
requires).

The image is assembled by `tools/build-runtime-image.py` from five sources:

1. the official Termux bootstrap, taken verbatim from termux-packages and then
   relocated to PiKit's package id (see §1);
2. Termux `.deb` packages for `nodejs`, `npm`, `ripgrep`, `fd` and their
   transitive dependencies, resolved from the apt index and unpacked into the
   same prefix;
3. a host-side `npm ci` of the pi agent;
4. PiKit's own web extension — one TypeScript file, staged as a tiny local package
   (below) — and its bundled documentation skill;
5. generated wrappers.

Two details in that script are load-bearing:

- **Java's zip API cannot represent symlinks**, so `.deb` symlinks are recorded in
  a `SYMLINKS.txt` side-car using Termux's own `target←path` convention (U+2190).
  `BootstrapInstaller` parses exactly this and recreates the links.
- **A zip entry carries no Unix mode the JVM will apply either**, so the installer keeps a
  list of the paths that need one. It originally missed
  `lib/node_modules/<package>/bin/`, which made `bin/npm` a symlink to a file that could
  not be executed — invisible until an update to a newer pi existed. Both the installer
  and the on-demand repair cover it now.
- **`npm ci --omit=optional`** takes pi's tree from ~396 MiB to ~101 MiB by
  dropping 26 `@esbuild/*` platform packages and the desktop clipboard binaries,
  none of which are loaded at runtime on Android. `--ignore-scripts` is safe
  because pi declares no install lifecycle scripts.
- **pi's dependencies are nested under the package, not copied beside it.** npm
  hoists them (`cache/pi/node_modules/jiti`, `…/@earendil-works/pi-ai`, …); the
  image ships the package at `$PREFIX/lib/node_modules/<name>`, so
  `copy_hoisted_dependencies` moves that hoisted tree to
  `<name>/node_modules/` — Node's first lookup, and the shape `trim_vendor_tree`
  is written against. Copying only the package put the agent in the image without
  the tree it `require`s: pi 0.86.x loads the bundled TypeScript guard through
  `jiti`, so every agent start failed with `Cannot find module 'jiti'` — the same
  failure a half-completed on-device `npm install -g` used to leave behind
  (ARCHITECTURE §2). Measured: 13,794 nested dependency files, and a trim that
  now removes 50.3 MB of source material from them.

`tools/verify-runtime-image.py` rebuilds the tree the installer would produce and asserts
against it: all 1291 symlinks on `arm64-v8a` (1293 on `x86_64`) resolve, every shebang
under `bin/` and `libexec/` points at something that exists, `bin/bash` and `bin/node`
are valid ELF for the target ABI with
`DT_RUNPATH=/data/data/pi.kit.mob/files/usr/lib`, and the documentation below is present
by name and by count.

## The bundled web extension, and why it is not `pi install`

`pikit-web` is PiKit's own extension: one file, `tools/pikit-web.ts`, with no
dependencies. It replaces a vendored `pi-web-access` package — 30 MB of npm tree,
a hundred source files and a configuration file with around 150 keys — with one
provider table and the two tools the app actually exposes, `web_search` and
`web_fetch`. The previous package was removed rather than wrapped: retaining its
settings model would have kept exactly the complexity the replacement exists to
delete.

The build creates a tiny local package in the content layer
(`lib/node_modules/pikit-extensions/node_modules/pikit-web`): the copied source,
a `package.json` whose `pi.extensions` names `./index.ts`, and the metadata file
`share/pikit/web.json` the app reads for the entry point. Pi registers it by
**absolute path** — its documented *local path* package source — so the same
extension is present in the app's agent and in a `pi` typed in the terminal, and
no npm or network is needed at runtime. The path is composed from `$PREFIX` in
the app, not written into the image: an absolute path in a build artifact would
bake the application id in, and the image is otherwise id-independent.

The extension's configuration is `$HOME/.pikit/web.json`, owned and written by
`WebSearchStore` and nothing else. It is strict JSON with no comments: the
extension reads it with `JSON.parse`, and a commented file would fail every
tool call. The keys are the handful the page draws — `enabled`, the search and
fetch sections, and one `providers` entry per configured service.
A file that does not parse is reported by the settings page and by the tool,
never silently replaced; the page's reset is the way out.

The provider table is one list in each language: `WebProvider` in Kotlin decides
what the page draws, `PROVIDERS` in the TypeScript decides what the tool calls.
A provider is a search adapter, a fetch adapter, or both, and the page's fields
come from the same table, so a service the extension supports cannot be missing
from the settings page.

## The bundled documentation skill

`pikit-doc` is PiKit's own manual for the in-app agent: `SKILL.md` and its
`references/` under `tools/pikit-doc-skill/` cover the app's use, settings,
permission tiers, terminal, models and workspaces, chat mode, backup,
customisation and the source-change guide. It is content-layer data, not a
download. The build copies the tree to
`lib/node_modules/pikit-extensions/node_modules/pikit-web/skills/pikit-doc/`
and adds `"skills": ["./skills"]` to that package's `pi` manifest beside its
existing `extensions` entry.

**Why a package skill rather than a copy in `$HOME/.pi/agent/skills`.** The
`pikit-web` package is already registered by absolute path in
`$HOME/.pi/agent/settings.json`'s `packages` (`settingsWithPiDefaults`), so pi's
package loader discovers the `pi.skills` entry with no new installer step and
no user file. The skill lies inside the existing content root
`lib/node_modules/pikit-extensions`: a content update replaces that whole root
wholesale from `content.zip`, so a reference a new version dropped cannot
survive inside an old directory, and the content revision hashes the archive
bytes so editing the skill moves the stamp. A copy in `$HOME` would instead be
carried by the `$HOME/.pi/agent` tree in every backup, and restoring an old
archive could put an old manual back over the build's copy; keeping it in the
content layer avoids that without adding a derived-name exemption.

**Chat mode never loads it.** A work launch (and a `pi` typed in the terminal)
sees `skill:pikit-doc` in pi's `get_commands`; a chat launch passes `--no-skills`
and pi 1.10.0's resource loader keeps only its explicit `--skill` paths in that
branch, so the package skill is gone with every other discovered skill
(§17). No code passes `--skill` for chat, and the title generator also passes
`--no-skills`. The `--no-skills` flags in `PiProcessLauncher.buildCommand` and
`buildTitleCommand` must stay.

Three checks guard it: `tools/test-pikit-doc.py` reads the source tree for
frontmatter, link completeness and coverage and asserts its files are in
`IMAGE_INPUTS` and its checks are registered; `tools/test-pikit-doc.mjs` drives
the vendored pi over RPC and reads `get_commands` with and without
`--no-skills`; `tools/verify-runtime-image.py` reads `content.zip` for the
package's `pi.skills` entry and every linked reference. The file list is in
`IMAGE_INPUTS` beside the other build inputs; the build metadata names
`doc_skill` beside `web_extension`.

## The agent's settings command

The bundled skill tells a work-mode agent to change a setting the user **explicitly
asks** to change with `pikit-settings`, and to hand out a `pikit://settings/...` link
when the change is one it may not make or the user only asks where something is. The
command is `share/pikit/pikit-settings.sh` with a `bin/pikit-settings` wrapper; both
live in the content layer (`CONTENT_PATHS`) so an app update replaces them with the
APK that knows their vocabulary, and both are in `prefix_patch.NEVER_REWRITE` and
`IMAGE_INPUTS`.

The write path is one request file in the app's private files directory,
`<app files>/pikit-settings.request`. The shell runs as this app's UID, so it can write
that directory while no other application can; `pikit-settings set` writes a sibling
temporary file and renames it onto the request name, and `SettingsRequestWatcher` (a
coroutine on `PiHost.scope`) claims it by renaming again before applying it through
`SettingsStore.update`. That makes the change a file hand-off rather than an `am`
broadcast: the bootstrap's TermuxAm helper exits silently from this app's UID on the
emulator, so a broadcast would not have been reliable. `SettingsCommand` is the closed
allow-list of names and values — presentation and behaviour switches only, never the
permission tier, API keys, profiles, the chat prompt or a workspace path, so a request
reachable from the agent cannot raise its own guard or rewrite a credential. An accepted
change publishes the new `PiSettings` to the flow every page reads, so the screen moves
immediately and the value persists.

The read path is a derived snapshot, `<app files>/pikit-settings.values` (one
`name=value` line per allowed setting), rewritten by `SettingsStore` on construction
and every `publish`. `pikit-settings get` and `list` read it; `set` confirms by watching
it change, and a value already at the requested one is success without a request. It is
a projection of `pikit_settings`, never a second source of truth and not in a backup
(§10.2). `tools/test-pikit-doc.py` checks the skill's links against `SettingsLink`'s
route table and the script's build wiring; `SettingsCommandTest`, `SettingsRequestWatcherTest`
and `SettingsLinkTest` pin the allow-list, the request and snapshot, the route parser
and the Markdown link.

## The extension's licence

`pikit-web` is part of PiKit and carries the project's GPLv3 licence; it has no
third-party dependencies to credit. The old `pi-web-access` package was MIT and
its dependencies were named in the credits; that entry is gone with the package.
**Settings → About PiKit → Credits** names `pikit-web` as PiKit's own extension
beside Termux, Node.js, `pi`, `ripgrep` and `fd`.

The archives are stored uncompressed in the APK (`androidResources.noCompress`)
and streamed straight out of assets, so unpacking never holds the image in
memory. Extraction goes into a staging directory that is renamed into place only
after every archive is applied, so an interrupted install cannot leave a
half-populated `$PREFIX`. `$HOME` lives outside `$PREFIX`, so reinstalling the
runtime never discards the user's Pi sessions.

What the user installed *inside* `$PREFIX` is a different matter, and the
installer treats it as data to carry across rather than as part of the image:
before the wipe it writes the difference between dpkg's status and the status
the new image ships — the names `pkg install` added — to
`files/pkg-restore/packages.txt`, together with every cached `.deb` apt still
holds for them, and puts them back afterwards (`dpkg -i` for the cached
archives, one `pkg install` call for whatever is left). The report beside the
manifest says what came back and what did not; the manifest is trimmed to the
remainder so the next launch finishes the job instead of forgetting it. This is
also the migration for installs made before the image registered its packages
with dpkg: their status at least names the user's own packages, and everything
the image shipped but never registered is replaced by the image anyway.

## The vendored pi tree is trimmed by a delete list

Today one vendored tree remains: pi's. `pikit-web` is one copied TypeScript file, so the
extension-specific trim rules — the npm-page banner and video, the extension README — went
with the package. The rule that trims pi's tree is still a **delete list**:
`test`/`tests`/`__tests__` directories, a package manager's `.yarn` bundles, the `.map`
files beside them, every `README.md` and `CHANGELOG.md`, a dependency's type declarations
and a dependency's `docs/`, and pi's four `docs/images` screenshots. Everything else ships.

The shape of the rule is the part worth recording, because the first two attempts got it
wrong in opposite ways. It began as three directory names, which caught pi's own
documentation and nothing else. It was then broadened to a *keep* list — delete `docs`,
`examples`, `benchmarks`, `.md`, `.map`, and keep back the chapters — which is correct only
about what it names: it deleted pi's `examples/` (132 files, 0.96 MB, which pi's own
documentation links into 49 times) and the dependency trees' documentation (0.57 MB, mostly
`undici/docs`) without anyone deciding to. A keep list has to be right about everything; a
delete list has to be right about what it names, and what it leaves behind is visible in
the size of the archive.

One entry is narrower than a name: a dependency's type declarations and manual — `.d.ts`
and `docs/` inside a `node_modules`, 12.36 MB and 0.42 MB of pi's tree. Nothing loads
either on a device: Node ignores a `types` condition at runtime, and jiti strips types
rather than resolving declarations. The exception is `@earendil-works/*`, which the rule
leaves whole — 370 `.d.ts` files, 0.75 MB — because that is pi's own API, what an
extension author codes against, beside pi's chapters.

What that costs and buys, measured:

- pi's tree is 105.5 MB / 14,205 files, of which 51.6 MB goes — 33.94 MB of source maps,
  12.36 MB of dependency type declarations, 2.29 MB of screenshots, 2.12 MB of
  `README.md`/`CHANGELOG.md`, 0.42 MB of dependency manuals, 0.38 MB of test fixtures —
  leaving 53.9 MB to ship;
- the shipped `overlay.zip` is 48.1 MB on arm64 and 47.7 MB on `x86_64`, and the release
  APKs measure 104.3 MB on arm64 and 103.8 MB on `x86_64`; they store the archive
  uncompressed, so they move with it;
- what arrives is pi's 30 chapters and their `docs.json` index at
  `$PREFIX/lib/node_modules/@earendil-works/pi-coding-agent/docs/`, its `examples/`, and
  `@earendil-works/pi-*`'s declarations and chapters.

The losses a *reader* would notice are the screenshots, and that cost is visible:
`docs/images` is 2.29 MB of the 2.79 MB pi's `docs/` weighs (1.44 MB of that a sponsor's
mascot), the reader is a terminal on a phone that draws none of them, and the two chapters
that embed one show a missing image. Carrying all four was the rejected alternative, at
2.3 MB of archive per ABI. The rest is nobody's reading material: a dependency's type
declarations and its manual, and pi's own `README.md` with its 569 KB `CHANGELOG.md` among
the npm pages — the first describes installing pi into a Termux that is not this app, and
the second is a release history for a version that cannot move under the user's feet.

One consequence of the rule lives in the cache, not the image. A vendored tree used to be
trimmed **in place** in `.runtime-build` — so a build host that had one held a tree with
another rule's deletions already applied, and a warm cache would have shipped an image
missing exactly what the current rule keeps, silently, because the version had not moved.
The trim now runs on the copy that ships, and the marker's `pristine` flag is what a cache
written by the old code fails, so it re-vendors once.

Three things keep what ships from quietly going missing again, because nothing loads these
files and a device shows no error when they are absent:

- `verify-runtime-image.py` asserts the manual's `docs/index.md` and its `docs.json` index
  by path, and then compares the image against the pi vendoring cache: **every file the
  tree holds and the rule keeps must be in the image, by name** (8,053 at pi 1.4.0). The
  expectation is computed from the tree and from `vendor_junk`, the same predicate the trim
  deletes by, so a release that adds, renames or retires anything moves no constant here
  and a file the image is missing is named. **A symlink counts on both sides, as itself or
  as the file it points at**: npm makes `node_modules/.bin/*` symlinks on Linux and shim
  files on Windows, and the archive carries either form, so a comparison that excluded
  symlinks reported six `.bin` entries as files the image has and the tree does not — on a
  cold CI cache only, because a Windows build host's cache has no symlink in that directory
  to disagree about. Documents alone were compared first, and a file dropped from
  `examples/` passed it — which is why the claim is about every file: the rule is a delete
  list, so "everything else arrived" is what it promises;
- the rewrite check is an invariant rather than a count: no member may contain
  `pi/kit/mob`, the application id in a slash form nothing in the image uses, which is
  exactly what a rewrite that clobbered a `com/termux` URL would leave behind. That
  replaced a pinned count of those URLs (195, two of them in the `docs/termux.md` that now
  ships) which had to be re-measured whenever upstream edited a link — and the occurrence
  is still *reported*, just not asserted;
- `tools/test-vendor-trim.py` pins the rule itself on synthetic trees — what it does *not*
  name is still there, each deletion, the per-tree exception, and the agreement between
  what the trim deletes and what the image verifier expects — and runs among
  `build-apks.py`'s checks.

One detail of the relocation pass lands well here: `docs/termux.md` documents
`/data/data/com.termux/files/home`, and the prefix rewrite that relocates every Termux
package also rewrites the chapter, so the paths a reader finds in it name the prefix the
app actually has. The two `github.com/termux/...` links in the same file are left alone.

## Every version in the image is pinned, pi's included

`BOOTSTRAP_TAG` is a constant in `tools/build-runtime-image.py`; pi's version is the
*product* pin in `tools/image-versions.json`, which the builder reads as `PI_VERSION`.
`WEB_EXTENSION_VERSION` is a constant in the builder because the extension is one file
whose bytes are in the content archive. All of them are hashed into the image's revision,
so two builds of one commit are the same image — which is the whole point of a revision a
device compares against.

pi was once vendored as `@earendil-works/pi-coding-agent` with no version — npm's
"latest" — and `vendor_pi` reused `.runtime-build/cache/pi` whenever `node_modules` was
there, so "latest" meant the version vendored first. pi's RPC records, its tool list and its
model catalogue are all things this app parses, and all three move between releases.

`PI_VERSION` now pins the release, and a `VENDORED_MARKER` file in the cache records which
version the cached tree was vendored from, so bumping the constant re-vendors instead of
rebuilding an image around the tree that was already there — without the marker the pin
would have been decorative.

`--pi-version` overrides the pin for one build, which is how a pi release candidate gets
tried without editing the tree. [MAINTAINING.md](../MAINTAINING.md) has the routine for
moving pi.

## What the image does not carry

Three `dpkg` packaging-developer scripts — `dpkg-buildapi`, `dpkg-buildtree` and
`dpkg-fsys-usrunmess` — want `perl`, which is not bundled. `apt`, `dpkg` and `pkg` install
and remove packages without it, and the official Termux bootstrap has the same omission,
so this is a limit that is accepted rather than fixed: bundling `perl` to make three
developer scripts run would pay for a language runtime on every device.

## Why the environment is Termux packages, not a distribution under proot

The other shape that was considered is the one some Android agent apps take: a full
Ubuntu rootfs run through proot, with ordinary apt inside it. It buys glibc and a
whole distribution's archive, and it was rejected for reasons about this app's
workload rather than about Ubuntu.

- proot serves the guest's filesystem by intercepting syscalls and rewriting paths.
  What pi does all day *is* syscalls over thousands of small files — every tool call
  stats, reads and writes the tree — so the interception tax lands on the agent's
  hot loop rather than on a shell that pauses between commands. No microbenchmark
  was taken before the decision; it was made on where the cost would fall.
- The bundled environment already has what the rootfs would be *for*: a package
  manager with a real repository (Termux's), and a `pkg install` path that works
  with the relocation problem already solved (ARCHITECTURE §4). A rootfs would
  bring a second package manager and a second set of packages to keep patched, and
  its glibc binaries would run only inside the emulation — the same constraint that
  makes `rg` and `fd` mandatory to bake in, above.
- The storage and delete-guard model reasons about paths under this app's data
  directory (ARCHITECTURE §5); a proot root is one more layer of path indirection
  between the guard and the files it protects.

And the problem this chapter's last section is about would not have gone away: a
rootfs image is *itself* a versioned blob, so an app update that moved it would
have replaced the user's installed packages wholesale — the same bug one layer up.

## The bundled packages are registered with dpkg

The overlay's `.deb` files are extracted by hand — `extract_deb` reads the archive's data
member — and that is not the same thing as being *installed*. Without dpkg's records the
files are ones no package owns: `pkg upgrade` re-downloads a package that is already on
disk as if it had never been installed, `pkg remove` leaves every file behind, and a later
install can conflict with a phantom. So the extraction also reads each archive's control
member and writes what dpkg would have written:

- `var/lib/dpkg/status` — the merged ledger. The overlay extracts *over* the bootstrap and
  its `status` replaces the bootstrap's, so the file written at build time carries both:
  the bootstrap's own paragraphs, with the ones the overlay re-ships (a newer `zlib`,
  `openssl`, ...) replaced in place by the overlay's stanza. A package the ledger omits is
  invisible to `pkg` however real its files are.
- `var/lib/dpkg/info/<pkg>.list` and `.md5sums` — the file list and checksums, in dpkg's
  own formats (`/data/...` absolute paths with trailing slashes on directories; checksum
  paths minus the leading slash). The maintainer scripts and `conffiles` from the control
  member are copied beside them, and the `postinst` scripts are run by the bootstrap's
  second stage along with the bootstrap's own — which is the same "finish the
  configuration" pass Termux's bootstrap needs, not a second mechanism.

These records are written in the upstream prefix form and relocated with the rest of the
tree by `prefix_patch`, exactly as the bootstrap's own `info/` files are. The md5sums are
therefore stale for any file the relocation rewrites — the same staleness the bootstrap's
own md5sums carry out of the same pipeline — and dpkg consults them only for conffile
prompts and `dpkg -V`, never for install or remove.

`verify-runtime-image.py` asserts the ledger against the assembled tree: every registered
package has a file list, and every path a `.list` claims is in the image — the check that
catches a list the relocation missed or a package whose files went missing.

## The environment is seeded once; the app's own components are point-replaced

One revision digest used to cover the whole image, so a pi bump — or a fix to the safety
guard — re-extracted a few hundred megabytes of environment on every device that updated,
in a wipe of `$PREFIX` that only the capture-and-replay above kept from taking the user's
packages with it. The rebuild took tens of seconds and churned every file the user's
`pkg install` had added, to replace one JavaScript tree.

The fix is the shape Termux itself has: an environment that is unpacked **once** and then
evolves through its own package manager, and app-owned files that are replaced *in place*.
The image is therefore two layers, each with its own revision stamp:

- The **seed** — `bootstrap.zip` plus `overlay.zip` — is the dpkg-managed environment:
  the bootstrap's packages, the layered `.deb`s, the merged ledger. It is unpacked once
  and from then on updated by `pkg upgrade`, which works because the ledger is complete
  (above). Its revision covers the environment's *shape* — the bootstrap tag, the
  package *names*, and the sources that assemble the seed — and moves only when that
  shape changes: a `BOOTSTRAP_TAG` bump, a package added to or dropped from the bundled
  set, a fix to the `dpkg` wrapper or the prefix rewriter. Package *versions* are
  deliberately not in it; the paragraph below says why.
- The **content layer** — `content.zip` — is what this app owns: pi and its dependency
  tree, the web extension, the permission extension, the chat-prompt extension, the
  package relocator and the wrappers that reach them. Its revision moves on a pi bump, an
  extension edit or a prompt-rule fix, and the update replaces exactly
  the paths its manifest (`CONTENT-PATHS.txt`, inside the archive) names: each root is
  deleted and re-created from the archive, so a file a new pi version *dropped* cannot
  survive the update inside a stale directory. No installed package is touched, no dpkg
  transaction runs, and the swap of one archive is seconds rather than the seed's
  minutes.

**The seed archives overlap, and the bootstrap copy of a file the overlay re-ships is
dead weight.** The installer extracts the seed sorted — `bootstrap.zip`, then
`overlay.zip` — and `extractArchive` truncates and rewrites every target, so where both
carry the same path the overlay's file is the one that survives. 591 paths are
byte-for-byte the same in the two (`the newer zlib, openssl, pcre2 and libffi packages
also re-ship headers and docs the bootstrap carries unchanged`): 8.3 MB compressed on
x86_64 and 9.1 MB on arm64, 7.7% and 8.3% of the release APK. `drop_shadowed_members`
removes exactly those same-name, byte-equal regular files from `bootstrap.zip`; the
seven same-name members that differ (the two dpkg ledgers, their md5sums, `SYMLINKS.txt`)
and every name the overlay does not carry stay. `write_zip` also no longer stores
`.wasm` (raw bytecode, not a compressed container: 2.90 MB → 1.12 MB across the three
files) and deflates at level 9 (a further 0.52 MB over the three archives).
`verify-runtime-image.py` fails if a bootstrap member the overlay re-ships is left in.
Changing the builder moves the seed stamp by design — `compute_seed_revision` hashes
the builder's bytes — so an installed device re-extracts the (now smaller) seed once.

The two stamps live beside each other in `files/` (`runtime-revision.txt`,
`content-revision.txt`) and are written seed-first, so a run that dies between them costs
a content swap on the next launch rather than a second full unpack.

They also decide the first frame. `PiHost` starts at `RuntimeStatus.Checking` when
`$PREFIX/bin/bash` and the seed stamp exist, and the conversation page draws while
`ensureInstalled` revalidates the image and the storage farm. Only a genuinely fresh
install (`NotInstalled`) or a real content/seed update (`Installing`) holds the setup
screen. Before `Checking` existed the state machine started at `NotInstalled` on every
process start, so a warm launch spent its first seconds drawing the setup screen and then
replaced it with the chat page. Measured on the Medium_Phone snapshot: first frame
**2.6–2.9 s**, chat ready **5.8–6.4 s** through the UIAutomator poll, with no
setup-screen state in between.

The two digests cover different things, on purpose. The content stamp covers the
archive's **bytes** plus the pinned versions: the layer carries no apt packages, so a
repository that moved cannot change it under the build, and every byte in it is this
app's business. The seed stamp covers the *shape* — architecture, `BOOTSTRAP_TAG`, the
package names, and the sources that assemble the seed — and deliberately neither the
packages' versions nor the archives' bytes. The seed evolves through `pkg upgrade`, and
the Termux repository moves ahead of whatever the image pinned within weeks: a cold
build resolves the *current* apt index, so digesting versions or bytes made every
release look like a different seed and re-extracted a few hundred megabytes on every
device, to hand over versions `pkg upgrade` fetches anyway. The gap between what a
device's dpkg status says and what the image ships is therefore not an error to repair
— it is what the settings page reports as packages with updates available.

That is also why pi's version lives in
`tools/image-versions.json` rather than in the builder's source: the builder's bytes go
into the seed stamp because it assembles the seed, and a pi bump — a content-layer
change — must not move it. The archives themselves are written reproducibly, sorted
entries and fixed member dates, because a writer that stamps each member with the
moment of extraction was measured moving a digest between two consecutive builds of an
unchanged image; with fixed dates, two consecutive full builds produce identical stamps
for both layers and both architectures.

An install from before the split carries a stamp of the old shape, which matches
neither: it takes the rebuild path once — the migration the capture and replay exists
for — and is on the two-stamp model from then on. The swap itself is per-root and the
content stamp is written last, so an interrupted update is redone in full on the next
launch instead of being left half applied.

**The unit that survives an update is the manifest, not the tree — which is why nothing is
copied back.** The obvious alternative to capture-and-replay is to move `$PREFIX` aside and
put it back afterwards, and the file tree is the wrong unit for four reasons, each visible
only after the restore: a package is its files *plus* a dpkg ledger entry, so files copied
back are unowned and the next `pkg upgrade` or `remove` treats them as garbage; copying the
old ledger back instead makes dpkg's version state disagree with the new image's files; a
restored binary links against the libraries of the image it was installed for (soname
drift), which is a crash rather than a message; and a whole-tree copy spends the storage
the image exists not to spend twice. The manifest survives because it is names, and it is
restored **through the package manager**, which is the only thing that can re-establish
ownership.

Two Termux invariants sit behind that, and the reverse of each is a common belief. The
Termux APK does ship its whole bootstrap, embedded in a `.so`, but `TermuxInstaller`
extracts it **once**, only when `$PREFIX` is missing or empty — app updates never touch a
prefix, and every environment update goes through `pkg upgrade`. PiKit holds the same rule
for the seed layer, which is exactly what the shape-only stamp above buys.

## The apt mirror is measured on the phone, once

The bootstrap ships Termux's own `sources.list`, which points at the Cloudflare-cached
repository — the right default for an image built once and downloaded everywhere, because a
mirror is a property of the network the phone is on and not of the APK. The choice is made
on the device instead: the first time the terminal page opens,
`PiHost.ensureTerminalSetup()` races every mirror the bundled termux-tools lists, off the
page's thread, and pins the fastest.

**The race is a real one, because `termux-change-repo`'s is not.** Its "Mirror group" path
ends in `pkg --check-mirror update`, and that command tests mirrors for *reachability* and
then picks one of the reachable ones **at random, weighted by each mirror file's
`WEIGHT`** — `packages-cf.termux.dev` carries 10. On a phone in China that can land on a
mirror on another continent that merely answered: measured on the emulator, with all
mirrors reachable, one run of the command picked `mirrors.in.sahilister.net` and a later
one picked a different host. So `PackageMirror` reads the same `MAIN=` lines and sends each
mirror the request `apt update` begins with — `dists/stable/InRelease`, about 14 KB — ten
mirrors at a time, four seconds each, and the lowest latency wins.

Measured on the emulator: **70 mirrors tested in about 15 s**, and the winner was
`mirror.sjtu.edu.cn`; the pin was written and `sources.list` became one line in `pkg`'s own
shape, from which a following `pkg update` fetched in about a second. **The fastest three
are pinned**, not only written down, and the pin is a group rather than a single mirror:
`chosen_mirrors` points at `mirrors/pikit`, a directory of the three mirror files with
their `WEIGHT` rewritten — **10** for the measured fastest, **1** for each fallback. `pkg`
tests every file in a group and picks a reachable one at random *weighted by that number*,
so its own six-hour check keeps landing on the fastest ten times in twelve while a dead
one falls straight through to a fallback; a *single* pinned mirror has no fallback at all
and `pkg` answers "None of the mirrors are accessible" instead. All three were fast in the
same race, so the fallback is not a slow mirror, and the group is the shape
`termux-change-repo` writes for one. A mirror the reader **chose** is never touched — a
`chosen_mirrors` link or file already there makes the check mark itself done without
testing. A failed attempt records its timestamp and is retried after six hours; a success
is recorded as `ok` in `$HOME/.pikit/package-mirror`, so the race happens once per install,
and `pkg`'s own six-hour index check keeps a dead candidate from coming back.

---
