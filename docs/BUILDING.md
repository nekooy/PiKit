# Building PiKit

Everything needed to build the APKs and get one onto a device. The README keeps
the three commands you need most of the time; this is the whole story. Why the
runtime image has to exist at all is in
[ARCHITECTURE §1](architecture/01-the-prefix.md).

## Prerequisites

- **JDK 17 to 26** (built and tested with JDK 21). The wrapper is Gradle 9.9.4, and a
  Gradle release cannot run on a JVM newer than the one it knows about — a too-new
  Java fails before the build script is even read, which is why the error arrives as
  an IDE dialog rather than as a task failure. Android Studio keeps its own choice
  per project: set **Settings → Build, Execution, Deployment → Build Tools → Gradle →
  Gradle JDK** to 17 or 21 (`gradleJvm` in `.idea/gradle.xml`, with the resolved path
  in `.gradle/config.properties` — both are untracked, because both are per-machine).
  Nothing in this project asks for a JVM newer than 17;
  `sourceCompatibility`/`targetCompatibility`/`jvmTarget` are all 17.
- **Android SDK** with `compileSdk 37.2` and its build-tools, plus **NDK r30** — the
  vendored terminal emulator builds a small PTY shim through `ndk-build`. The 37.2 is
  an AAR floor rather than a preference: Miuix 0.9.5-rc01 and the AndroidX
  artifacts this build resolves (core-ktx 1.20.0, Compose 1.13.1) declare
  `minCompileSdk=37.2` in their own metadata, the same mechanism that made 36 the
  floor before it. CI installs exactly
  `platforms;android-37.2` + `build-tools;37.0.0`. `targetSdk` is
  a separate property and stays 28 — AGP 9 otherwise defaults a module's `targetSdk`
  to its `compileSdk`, which is why `gradle.properties` pins that default off and why
  every variant's merged manifest is worth re-checking after a build-system change.
- **Python 3.10+** with the `zstandard` module (`python -m pip install zstandard`).
  Only the runtime image builder needs it.
- **Node.js**, which runs the agent's permission checks on every test pass, and
  **npm**, only for vendoring the pi agent into that image.

`build-apks.py` names the ones it can see for itself before it starts: the JDK, the
SDK, the NDK (by the version `terminal-emulator/build.gradle.kts` pins, resolved
through `local.properties` or `ANDROID_HOME`), Node and the Gradle wrapper. `npm` and
`zstandard` are reported by name too, but only when an image actually has to be
built — a machine that already has the images can rebuild the APKs without them.

## One command, or the three

```bash
python tools/build-apks.py
```

That is the whole build. It checks the prerequisites first (and names what is
missing rather than failing inside Gradle), assembles the runtime images whose APK
assets do not have them *or whose sources have changed since they were assembled*
(below), runs the unit suites and the tools that check what Gradle cannot see — the
images, the vendored documentation, the relocator against real `.deb` files, the
revision stamps, the terminal banners, the provider table, the
agent's permission tiers, the README icon — and then builds
**`arm64`/`x64` × `debug`/`release`** in **one Gradle invocation**, so the four
variant pipelines share one configuration phase and run in parallel. A failure
still names the variant it happened to (`verifyApkPackaging<Flavour><BuildType>`).
The unit suites and the checker tools run alongside each other rather than one
after another. Every step streams its output, and the summary at the end is the
list of files to install. The last thing it does is read the release APKs
it has just built: `tools/check-release-math.py` fails the build when R8 has removed
the formula renderer's reflective command table — a failure that no JVM test and no
debug device can see (ARCHITECTURE §12.2).

| Flag | For |
| --- | --- |
| `--skip-tests` | build without running any check |
| `--debug-only`, `--release-only` | two APKs instead of four |
| `--flavor arm64`, `--flavor x64` | one ABI's APKs; `--debug-only --flavor x64` is the one-APK dev loop |
| `--refresh-images` | rebuild the runtime image even when it is already there |
| `--clean` | delete the built APKs first |

The full four-APK command is the release gate. For a single-device loop,
`--debug-only --flavor x64` builds the one APK the emulator installs and skips the
other ABI's compile, dex and package work. A single `--flavor` run also selects
that flavour's unit-test task (`:app:testArm64DebugUnitTest` for arm64) instead of
compiling x64 first, and passes `-Ppikit.abiFilter=<abi>` so `terminal-emulator`
configures and compiles the NDK shim for that one ABI rather than both — measured
2.36 s of the 22 s warm `assembleX64Debug` profile went to the arm64 shim the APK
never carries. `test-relocate.py` runs its cached-package samples through a
four-worker pool (27.3 s → 11.2 s on this host), which puts it below the
13 s JVM test invocation that was already the test phase's floor.

`gradle.properties` turns the **configuration cache** on: the second and later
builds of the same task set skip Gradle's configuration phase. A build script edit
(or a changed input the script reads) invalidates it on purpose; force a clean
recalculation with `--no-configuration-cache` when a task graph looks stale. The
custom verification tasks (`verifyApkPackaging*`, `verifyRuntimeImage*`,
`verifyInjectedAbi*`) capture only plain values and directories in their actions
for the same reason — closing over `Project` or a variant object is what the cache
refuses to serialize.

**The build does not leave daemons behind.** `gradle.properties` sets
`org.gradle.daemon.idletimeout=300000` and `kotlin.compiler.execution.strategy=in-process`:
the Kotlin compiler runs inside the Gradle daemon, and that daemon exits five minutes
after the last task. The five-minute window is the measured edit-build loop: a cold
Gradle daemon costs about 8-14 seconds before the first task, while a warm one answers
in about 2 seconds, so the old 60-second timeout made almost every build after a short
edit pay the startup again. One full compile here peaked at one Gradle JVM of about
1.7 GB, and `./gradlew --status` reported no daemons once the window had passed — there
is no second `KotlinCompileDaemon` and no manual `gradlew --stop` in the ordinary
workflow. If a build is interrupted, or the machine needs the memory back before the
window ends, `./gradlew --stop` is the recovery.

It also repairs the one failure the packaging guard is known to catch: if a
variant fails with a stale APK (see *The size of an APK is checked*), it deletes
that variant's APK and retries it once with `--no-build-cache` — only the variants
the guard named, so a four-variant build does not redo the three that were fine.

The same steps by hand, when one of them needs its own flags or its own output:

```bash
# 1. Assemble the offline runtime images (~105 MB of assets per ABI). This
#    downloads the Termux bootstrap, its .deb dependencies and the npm packages
#    once, then relocates the package id throughout.
python tools/build-runtime-image.py --all

# 2. Check the images are self-consistent before spending time on Gradle.
python tools/verify-runtime-image.py

# 3. Build the APKs. One per ABI, so each stays as small as possible.
./gradlew :app:assembleArm64Debug :app:assembleX64Debug
```

Install the one matching your device's CPU:

```bash
adb install app/build/outputs/apk/arm64/debug/app-arm64-debug.apk
```

## One ABI per APK: pick the variant that matches the device

Each APK carries exactly one ABI's runtime image, and the app resolves the ABI from
`Build.SUPPORTED_ABIS` — so the variant and the device have to agree. Android
Studio's default variant is `arm64Debug` (arm64 is declared first), and its *Run*
also passes `android.injected.build.abi`, the ABI of the device it is deploying to,
which overrides every module's `abiFilters`. Selecting the wrong variant therefore
produces a genuine mixture — the `arm64` flavor's `assets/runtime/arm64-v8a/` with
the emulator's `lib/x86_64/libtermux.so` — that installs, starts, and then reports
that its runtime image is missing.

Set it once per device, in **Build → Select Build Variant**:

| Device | Variant |
| --- | --- |
| x86_64 emulator (the usual one) | `x64Debug` |
| arm64 phone | `arm64Debug` |

`app/build.gradle.kts` refuses the mismatch now: assembling a variant whose ABI is
not in the injected list fails with the variant to pick instead, and a plain
`./gradlew :app:assembleX64Debug` is unaffected.

**An x86_64 emulator cannot run the arm64 image even though it lists
`arm64-v8a`.** The Play-Store x86_64 images translate ARM through
`libndk_translation.so`, and Google's translation layer cannot preload the arm64
`libtermux-exec-ld-preload.so`: measured on the Medium_Phone AVD, every exec in
the runtime dies with `CANNOT LINK EXECUTABLE … is for EM_AARCH64 (183) instead of
EM_X86_64 (62)`. The app does not silently fall back to the bundled ABI for that
reason — a build/device mismatch is reported, not papered over.

## Why the images are a separate step

They are not committed. Each is around 300 MB of binaries assembled from upstream
sources — measured: a 91 MB bootstrap plus the 209 MB of overlay and content files
that are not already in it — and they are reproducible from `tools/build-runtime-image.py`
plus a network connection, so committing them would only ever add a merge conflict. The
app cannot be built without them: `BootstrapInstaller.plan()` fails with an
explicit message if `assets/runtime/<abi>/` is empty.

### An image is rebuilt when a file it is built from changes

Nothing else in the build knows that relationship: Gradle sees the archives as assets,
so it repackages when they change and cannot tell that they are out of date, and
`verify-runtime-image.py` only checks that an image is *self-consistent*, which a stale
one is. `build-apks.py` therefore compares each image's timestamp (the oldest of
`bootstrap.zip`, `overlay.zip`, `content.zip`, `revision.txt`, `content-revision.txt`)
against `IMAGE_INPUTS` — the builder,
the prefix rewriter, the pinned product versions, the relocator, the `dpkg` wrapper,
the permissions extension and the storage self-test — and rebuilds a flavour whose image
predates one of them, naming the file that made it stale.

The image carries one revision stamp per layer — `revision.txt` for the seed
(`bootstrap.zip` + `overlay.zip`) and `content-revision.txt` for the content layer
(`content.zip`) — and `BootstrapInstaller.ensureInstalled` compares them rather than
contents, so an image built from a previous guard both ships the previous guard *and*
leaves a device that already installed the earlier APK running its old unpacked
runtime after the new APK is installed. Which stamp moves decides what a device does:
the content one point-replaces pi, the extension and the guard in place; the seed's
re-extracts the environment, and it is kept rare on purpose. It covers the
environment's *shape* — bootstrap tag, package names, the sources that assemble the
seed — and not the packages' versions, because a cold build resolves the current apt
index and version drift is what `pkg upgrade` is for. The content stamp hashes the
archive's bytes (that layer carries no apt packages, so the bytes are stable), and the
archives are written reproducibly — sorted entries, fixed member dates — so a rebuild
that changed nothing moves no stamp (ARCHITECTURE §3).

The list is checked rather than trusted — `image_input_manifest_errors()` reads the
builder's own source and fails the build over a repository file it copies that the
list does not name — and `--refresh-images` rebuilds the images regardless.

**A cache file has to name what it cached.** `.runtime-build/cache` holds downloads so
a rebuild does not re-fetch 200 MB, and each one is named after its URL rather than its
architecture: `bootstrap-<arch>-<url hash>.zip`, `pikit-vendored.json` for the pi tree,
the version in each `.deb`'s name. An architecture-named cache can build an image around the
previous `BOOTSTRAP_TAG`'s archive and stamp the new tag's revision on it, silently, because
the revision is hashed from the tag rather than the bytes. The apt
*index* is the one deliberate exception: its URL is the repository's moving `stable`
suite, it has no version to name it by, and keeping the first one fetched is what
makes two builds of one commit agree — deleting `Packages-<arch>.bz2` is how a new
package version is picked up.

The builder's work, in order:

1. Fetch the Termux bootstrap for the ABI and unpack it into a staging prefix.
2. Fetch and install the `.deb` dependencies Node needs, and the npm packages for
   the pi CLI, into the same prefix.
3. Run `tools/prefix_patch.py` over the result, rewriting
   `/data/data/com.termux/files/usr` to the app's own prefix in every file that
   names it.
4. Fix up the things the rewrite cannot reach — the `bin/dpkg` wrapper, the apt
   hooks, the executable-bit list, and `tools/pikit-permissions.ts` and
   `tools/pikit-chat-prompt.ts` staged where the installer and the chat launcher can
   find them.
5. Split the content layer out of the overlay and emit three zip archives —
   `bootstrap.zip` and `overlay.zip` (the seed: the dpkg-managed environment) and
   `content.zip` (pi, the extension, the permission rules, the chat-prompt extension,
   the relocator) — with one
   revision
   stamp per layer (`revision.txt`, `content-revision.txt`) and `build-metadata.json`
   (what the image was built from). Each archive carries its own `SYMLINKS.txt`,
   because the zip format cannot represent symlinks, and `content.zip` carries
   `CONTENT-PATHS.txt`, the roots the installer replaces in place.

## Build output

| Artifact | Size (decimal MB, as a download reports it) | Contains |
| --- | --- | --- |
| `app-arm64-debug.apk` | ~130 MB | arm64 runtime image, `libtermux.so` (arm64) |
| `app-arm64-release.apk` | ~110 MB | as above, R8-shrunk |
| `app-x64-debug.apk` | ~130 MB | x86_64 runtime image, `libtermux.so` (x86_64) |
| `app-x64-release.apk` | ~110 MB | as above, R8-shrunk |

Each flavour carries only its own architecture's image and native library, so neither
APK is a fat binary. Inside each APK the runtime
archives are stored uncompressed, which is what lets the app stream them out of
assets during first-run unpacking without buffering ~110 MB in memory.

### The size of an APK is checked, not just its contents

`assemble<Flavour><BuildType>` also runs `verifyApkPackaging<Flavour><BuildType>`,
which compares each APK's length with what its own entries account for. It exists
because one build produced an `app-arm64-debug.apk` of 202.8 MB whose entries came
to 126.3 MB: the extra 76.5 MB hid the central directory, so Java could not open the
file as a zip at all and neither would the installer. Packaging was not the culprit —
appending 50 MB and re-running `packageArm64Debug` restores the real size — the stale
artifact came from the **build cache**, which that build reported reusing.

If it fires, rebuild that variant without the cache:

```bash
./gradlew :app:assembleArm64Debug --no-build-cache
```

Deleting `~/.gradle/caches/build-cache-1` removes the offending entry for good, at
the cost of one slow build. The check is deliberately loose — it tolerates a
stored entry's 4 KB page alignment, local headers and a megabyte of slack — because
the failure it looks for is measured in megabytes.

## Signing

Release builds fall back to the **debug** key unless the four `pikit.keystore.*`
properties are given, so such a build is installable but can never be upgraded by a
properly signed one. The keystore this project uses lives in `.release/`, ignored and
never committed, and published releases carry its certificate.

A real keystore is picked up from four Gradle properties, so nothing secret is ever
committed and a local build and CI use the same path. `docs/RELEASING.md` has the
`keytool` command that makes a keystore and the four GitHub secrets that carry it:

```bash
./gradlew :app:assembleArm64Release \
    -Ppikit.keystore.file=/absolute/path/release.jks \
    -Ppikit.keystore.alias=pikit \
    -Ppikit.keystore.storePassword=… \
    -Ppikit.keystore.keyPassword=…
```

All four have to be present — a half-configured keystore is a build failure rather
than a silent fall back to the debug key. Their absence is not an error: that is the
debug-key case above. They may be given as `-P` arguments or as
`ORG_GRADLE_PROJECT_*` environment variables; `tools/build-apks.py` forwards the
latter as the former, so a build it drives cannot come out debug-signed because an
environment variable did not reach the process that resolves it.

## Working on a device

**One AVD is the device.** The project runs one lightweight AVD; its name is machine
state, kept in the ignored `local.properties` as `pikit.avd` (or in `PIKIT_AVD`), never
in this document. It is an **API 33 AOSP `default` x86_64** image: API 33 is the floor
for `RuntimeShader`, which the glass material needs, and the AOSP image carries no Play
Store or Google APIs the app never uses. The profile is cut to the bone — 720×1280 at
320 dpi, 2048 MB RAM, 2 vCPUs, 2 GB data, no camera, no audio, no modem, no Bluetooth,
no sensors, `-gpu host`:

```bash
export ANDROID_AVD_HOME="$PWD/.tooling/avd"
sdkmanager "system-images;android-33;default;x86_64"
avdmanager create avd -n <name> -k "system-images;android-33;default;x86_64"
# Then set the profile in $ANDROID_AVD_HOME/<name>.avd/config.ini:
#   hw.ramSize=2048, hw.cpu.ncore=2, hw.lcd.width=720, hw.lcd.height=1280,
#   hw.lcd.density=320, disk.dataPartition.size=2G,
#   hw.camera.back=none, hw.camera.front=none, hw.audioInput=no,
#   hw.audioOutput=no, hw.gsmModem=no, hw.bluetooth=no,
#   hw.sensors.*=no, hw.gps=no, hw.gpu.mode=host
```

The AVD lives under the ignored `pikit.avdHome` (the tool defaults it to `.tooling/avd`)
and `tools/emulator.py` exports `ANDROID_AVD_HOME` for the emulator it launches; a bare
`emulator -avd <name>` resolves the machine's default AVD home instead and cannot find
it. That is the fence: an agent has to set the private home deliberately, not stumble
into the AVD by copying a command from an old note.

**Each `start` is a new instance, and `stop` is part of using it.** `tools/emulator.py
start` launches a fresh **read-only** instance of the one AVD on the first free console
port in the emulator's own 5554–5584 range, waits for `sys.boot_completed`, and prints
the serial it chose. It never reuses an emulator that is already booted: a running guest
is probably another session's work, and that session owns it. Each instance is leased by
the caller (`DSH_SESSION_ID` by default; `--owner` overrides it); `status` lists every
instance with its owner, `stop` stops every instance this session owns, and `stop --port`
stops one. `-read-only` is what lets any number of instances share the one AVD: nothing
an instance installs survives its own exit, and `benchmark` installs the APK it measures.
The tool imposes no count of its own; it takes the next free port until the emulator's
own 16-port range runs out. Each guest is 2048 MB (the API 33 floor — the emulator raises
anything lower to 2048 with `Increasing RAM size to 2048MB` in its log), so the host's
memory is the practical ceiling. A 1 GB guest on a host with about 2 GB free lost
`system_server` and reported `Can't find service: package`; that measurement is why the
guest RAM is 2048 MB.

**An emulator without a lease is not yours to stop.** `status` prints
`unmanaged: emulator-… is booted without a lease`; `start` ignores it and allocates
another port rather than refusing, and `stop --port` refuses to touch it without
`--force`. A bare `emulator -avd …` does not find the private AVD home at all; one that
explicitly sets `ANDROID_AVD_HOME` runs outside the lease registry, so nothing here will
manage it — stop that one yourself. The lease is what keeps two sessions from sharing
one serial.

**Use `tools/emulator.py` for the routine path.** It starts the AVD with a saved
quickboot snapshot and a hidden Qt window, and `benchmark` reports the first frame and
the time to the chat page:

```bash
python tools/emulator.py start          # prints the port it chose
python tools/emulator.py status
python tools/emulator.py benchmark --apk app/build/outputs/apk/x64/debug/app-x64-debug.apk
python tools/emulator.py stop           # stops every instance this session started
```

**A quickboot snapshot is the difference between seconds and minutes.** Measured on
this host: the Medium_Phone AVD with its `default_boot` snapshot booted in **5.5 s**;
a newly created AVD with no snapshot had not finished after three minutes. The
reference profile here cold-booted in **53 s** and quickbooted in **5.5 s** once `stop`
had saved its snapshot. The snapshot
is a disk image, not just a kernel state: the guest clock came back at the snapshot's
date, and the app inside it was the APK that was installed when the snapshot was taken.
That is why `-no-snapshot-save` is a trap for ordinary work — every start returns to the
old APK and the old runtime, so a new build looks like the previous UI. Use it only when
the cold-boot path itself is what is being tested; `python tools/emulator.py stop` takes a
normal exit and saves the snapshot.

**Do not use `-no-window` for anything whose rendering you are judging.** It removes the
surface the frame scheduler presents to, and the measurements become a property of the
headless path rather than of the app. Measured on the same Medium_Phone snapshot: a
320 ms drawer swipe drew **4–5 frames and was 80–100% janky** under `-no-window`,
against **40 frames and 5% janky** (31 ms median, 36 ms 90th percentile) under
`-qt-hide-window` once the first open had warmed Compose; the first open after launch
was 19–26 frames and 11–26% janky. The launcher itself is 12.5% janky on the same
device. `-no-window` is fine for an ADB-only check such as `package` or `uiautomator`,
never for “does this look slow?”.

**The `google_apis` 36.1 image and `-gpu host` can loop SurfaceFlinger.** A newly
created AVD from that image crashed every 20–25 s with
`Assertion failed: !rcEnc->featureInfo()->hasReadColorBufferDma` in
`GoldfishMapper::readFromHost`, so `sys.boot_completed` never arrived even though
`adb devices` showed `device`. The Play Store `Medium_Phone` image on the same
emulator does not. The one AVD avoids this image entirely — it is API 33 AOSP
`default`, not the `google_apis` 36.1 image. If a newer image is still needed for a
specific OS-version check on an NVIDIA host, use `-gpu angle_indirect` after reproducing
this; do not spend time tuning RAM or core count for a SurfaceFlinger loop.

**A device can have another driver; the lease says which.** If the screen changes
between two of your own reads — a page you did not open appears, a tap lands on a row
you did not choose, or `am start` answers `Activity class … does not exist` while the
launcher is in front — run `python tools/emulator.py status` before suspecting the app.
It lists every live instance with its owner and `read_only` flag. Pin every `adb` call
to the serial you started (`adb -s emulator-<port> …`); two sessions on one serial is
the conflict the lease forbids. Another session's instance is expected to exist — leave
it alone and start your own. `stop --force` is only for an instance whose owner process
is already gone.

```bash
mkdir -p .tooling/shots
adb install -r -d app/build/outputs/apk/x64/debug/app-x64-debug.apk
adb shell am start -n pi.kit.mob/.ui.MainActivity
adb exec-out screencap -p > .tooling/shots/shot.png
adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml .tooling/ui.xml
```

Everything a device hands back lands under `.tooling/`, the directory `.gitignore`
already covers: a capture is a means to a diff, not a file the tree keeps.

`uiautomator dump` gives exact node bounds: a screenshot tells you something is
wrong, bounds tell you by how much. `tools/android-ui-dump.py` prints an app's
clickable nodes with their tap centres.

Two emulator facts worth knowing. A Play-Store system image's DNS comes and goes —
`ping api.deepseek.com` and `github.com` both resolve, and a later request fails — and
it has no `adb root`, which is why `tools/dns-pin.cjs` exists for testing. And
`adb shell pm clear pi.kit.mob` costs a fresh ~300 MB unpack on the next launch, where
`adb shell am force-stop pi.kit.mob` restarts the app without that cost.

### Driving a device from Git Bash

Five traps, each of which produces a plausible-looking wrong answer rather than an
error:

- **`MSYS_NO_PATHCONV=1` on every `adb` path argument.** Git Bash rewrites a leading
  `/` into a drive path, so `adb push x.jsonl /data/local/tmp/x.jsonl` transfers to a
  `…/Git/data/local/tmp/…` inside the Git installation and fails, and `adb shell sh -c
  'cat /data/…'` reads a file that does not exist. `adb pull` needs it **and** a
  Windows-style destination, so the pair is
  `MSYS_NO_PATHCONV=1 adb pull /sdcard/ui.xml .tooling/ui.xml`.
- **Write output to a repository-relative path, never a drive-rooted one.** The
  `python` in this shell is a Windows python, so a script that opens `/tmp/…` fails, and
  a file written to `/tmp` inside `adb shell` is on the device, not on the host. A
  capture is cheapest with no remote file at all, and its destination belongs to the
  tree it reports on: `adb exec-out screencap -p > .tooling/shots/shot.png`. Naming a
  path outside the repository in a command someone else will paste works only on the
  machine that wrote it.
- **`screencap` returns a stale cached frame when the display pipeline has frozen.**
  Two captures byte-identical while the app animates, and a status-bar clock behind
  `adb shell date`, mean the capture is the lie — `uiautomator dump` and `logcat` stay
  live throughout, so the app is fine and the screenshot is not evidence.
  `KEYCODE_SLEEP` → `KEYCODE_WAKEUP` → a swipe recovers it; a stuck AVD cold-boots.
- **A tap coordinate read off a screenshot is not a device coordinate.** `screencap`
  returns 1080x2400 while the image is shown ~900px wide, so a coordinate measured in
  the picture scales by **1.2**. `uiautomator dump` bounds are already device pixels and
  are the source to use; match a node by its `text`/`content-desc` and read its
  `bounds` instead of estimating.
- **Do not resize the AVD's display to make a capture cheaper.** `wm size 540x1200` plus
  `wm density 210` on the Medium_Phone AVD wedged the window manager: every `wm` and
  `screencap` call hung for ten minutes, while `adb shell echo` kept answering — so the
  device looked alive and the display looked broken, and no amount of waiting helped. A
  reboot cleared it, and the overrides survived the reboot until `wm size reset`. Capture
  at the native 1080x2400 and scale the PNG afterwards (`Image.LANCZOS`), which is what
  the README strip does anyway.

**A Compose `Switch`'s `checked` in the uiautomator tree can lag the stored value**, so
a switch that reads `checked="false"` after three dumps may still have flipped. The two
honest checks are the stored preference (`adb shell run-as pi.kit.mob cat
shared_prefs/pikit_settings.xml`) and the pixel for its *effect* — an on-track is
`primary`. Re-dump after every swipe: row bounds move, and a tap computed against the
previous dump lands on the row that took its place.

### Seeing a populated transcript without a provider

An emulator has no API key, so a prompt produces no answer and the conversation page opens
on its empty state — which is no use for anything the transcript draws. The way in is a
seeded session file, written to the tree's own scratch directory first:

```bash
# .tooling/seed.jsonl — the records are described in PREVIEW.md, step 2 of
# "The shoot": a session line, then one record per message.
MSYS_NO_PATHCONV=1 adb push .tooling/seed.jsonl /data/local/tmp/seed.jsonl
MSYS_NO_PATHCONV=1 adb shell \
  "run-as pi.kit.mob sh -c 'cp /data/local/tmp/seed.jsonl files/pi-sessions/seed.jsonl'"
```

It is picked up by the conversation drawer, which the mark at the conversation page's
leading edge opens. The
records and the two traps — a **linear `parentId` chain**, because pi stores messages as a
tree and `get_messages` returns only the branch reaching the last record, and the profile
file that makes the composer's chips read a real model instead of `unknown` — are written
out in [PREVIEW.md](PREVIEW.md)'s *The shoot*, steps 2 and 3,
which is the recipe for exactly this. Delete the seed file from the app afterwards: it
lands in its real session directory. Nothing here is committed — `.tooling/` is ignored,
and a seeded transcript is scaffolding for a screenshot, not a fixture.

### Verifying a live turn without a provider

A seeded transcript is a picture of a turn; it cannot exercise the stream. The way to
get a real one is a throwaway OpenAI-compatible endpoint on the host — the emulator
reaches the host's loopback as `10.0.2.2`, so a profile whose endpoint is
`http://10.0.2.2:19001/v1` and whose model id matches what the mock serves drives the
whole path: spawn, prompt, streamed deltas, `agent_settled`, the notification, the
transcript. The same profile's model list is fetchable from the settings page too:
cleartext is permitted on purpose, so that probe reaches `10.0.2.2` like the chat does
(ARCHITECTURE §6.1).

```python
# .tooling/mock-llm.py — the shape that matters is the SSE frames, not the words.
# GET /v1/models answers one model; POST /v1/chat/completions streams deltas and
# ends with a chunk carrying `finish_reason` plus `data: [DONE]`. `--no-finish`
# omits the field, which is how a relay behaves and how pi's
# "Stream ended without finish_reason" is reproduced on demand.
```

Write it to `.tooling/` (ignored), run it on the host, and give the emulator's profile
that URL. Three things it settles that nothing else can:

- **The stream failure.** With `--no-finish`, the transcript shows the exact red line
  and the `Retrying (attempt 1/8)` notice that a relay produces. The same harness is
  what proves a fix on the app side: a hand-written
  `compat: {"supportsFinishReason": false}` for that provider in
  `files/home/.pi/agent/models.json`, and one relaunch, is enough to make the same
  endpoint answer cleanly — which is how §15's second-profile `compat` copy was checked.
- **The notification rule.** Send a prompt, press Home within a second, and poll
  `adb shell dumpsys notification --noredact | grep -c "pkg=pi.kit.mob"`: it goes 0 → 2
  while deltas arrive and back to 0 when the turn settles. Grant
  `POST_NOTIFICATIONS` first (`adb shell pm grant pi.kit.mob
  android.permission.POST_NOTIFICATIONS`) or the entry is invisible and the test reads
  as a failure.
- **A second conversation.** A saved conversation opened from the drawer is read from its
  file and starts no child; the first prompt is what launches one, and
  `logcat -s PiKit:I` then prints `restoring session …` with the path it bound to. The
  answer already streaming in the first conversation is untouched.
