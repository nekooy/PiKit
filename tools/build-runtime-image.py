#!/usr/bin/env python3
"""
Builds the offline runtime image that PiKit unpacks on first launch.

The image is assembled from four sources and shipped inside the APK as three
zip archives per CPU architecture:

  1. The official Termux bootstrap, taken verbatim from termux-packages.
  2. Termux .deb packages for Node.js, npm, ripgrep and fd (plus their
     transitive dependencies), unpacked into the same prefix.
  3. A host-side vendoring of the pi coding agent (`npm ci`), copied under
     `$PREFIX/lib/node_modules`.
  4. PiKit's own web extension, staged as a tiny local package with no
     dependencies.
  5. A small set of generated wrapper scripts.

Everything is written into `app/src/<flavor>/assets/runtime/<abi>/` as
`bootstrap.zip`, `overlay.zip`, `content.zip` and one revision stamp per
layer (`revision.txt`, `content-revision.txt`).

The three archives are two layers, and the split is the update model:

  * The **seed** (`bootstrap.zip` + `overlay.zip`) is the dpkg-managed
    environment — the bootstrap's 83 registered packages, the layered .debs
    and the merged dpkg ledger. It is unpacked once and then evolves the
    Termux way, through `pkg upgrade`; an app update that does not change
    these bytes never re-extracts them.
  * The **content layer** (`content.zip`) is what this app owns: pi, the web
    extension, the permission extension, the chat-prompt extension, the relocator
    and their wrappers ([CONTENT_PATHS]). An app update replaces these paths
    point-wise in place, in seconds, without touching a single installed package.

Each layer carries its own revision digest so one can move without the
other; see [compute_seed_revision] and [compute_content_revision].

Why the prefix is relocated by rewriting, not by recompiling
------------------------------------------------------------
Termux packages are compiled against a fixed prefix. In the official
aarch64 bootstrap, 615 of 3472 files hardcode `/data/data/com.termux`,
including 338 ELF binaries whose `DT_RUNPATH` points at an absolute
`$PREFIX/lib`, and 114 scripts whose shebang names the absolute interpreter.
The first process the app launches, `$PREFIX/bin/login`, is one of them, and
none of it is editable at runtime. So the tree is relocated here instead:
`prefix_patch` rewrites the package id to `APP_ID`, which is exactly as long
as `com.termux`, so every byte offset stays where it was.

Why ripgrep and fd are mandatory
--------------------------------
pi's `grep` tool shells out to `rg` and its `find` tool to `fd`. pi downloads
those itself on desktop platforms, but explicitly refuses on Android because
upstream Linux builds are glibc-linked and will not run on bionic. If they are
missing, those two tools fail at call time rather than at startup, so they are
baked in here.

Usage:
    python tools/build-runtime-image.py --arch aarch64 --flavor arm64
    python tools/build-runtime-image.py --arch x86_64  --flavor x64
    python tools/build-runtime-image.py --all

Flags:
    --arch ARCH         Termux architecture to build (aarch64, x86_64)
    --flavor FLAVOR     Gradle product flavour that packages it (arm64, x64)
    --all               Build every architecture
    --pi-version VER    Vendor this pi release instead of the pinned PI_VERSION
    --keep-staging      Keep the ~240 MB staging tree each architecture is
                        assembled in. It is deleted after a successful build
                        otherwise; it is only useful for inspecting a build.
"""

from __future__ import annotations

import argparse
import bz2
import hashlib
import io
import json
import os
import re
import shutil
import subprocess
import sys
import tarfile
import time
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from dataclasses import dataclass, field
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import prefix_patch  # noqa: E402  (sibling module, path set up above)

# --------------------------------------------------------------------------- #
# Configuration
# --------------------------------------------------------------------------- #

REPO_ROOT = Path(__file__).resolve().parent.parent
BUILD_ROOT = REPO_ROOT / ".runtime-build"
CACHE_DIR = BUILD_ROOT / "cache"
STAGING_ROOT = BUILD_ROOT / "staging"

#: Bootstrap release pinned by this project. A newer tag is a periodic bump —
#: MAINTAINING's table carries the apt-index comparison and the device pass that
#: go with one — then rebuild.
BOOTSTRAP_TAG = "bootstrap-2026.12.27-r1+apt.android-7"

#: Termux apt repository. `Packages.xz` does not exist; `.bz2` is the smallest.
APT_BASE = "https://packages.termux.dev/apt/termux-main"
APT_COMPONENT = "main"
APT_SUITE = "stable"

BOOTSTRAP_URL = (
    "https://github.com/termux/termux-packages/releases/download/"
    + urllib.parse.quote(BOOTSTRAP_TAG, safe="")
    + "/bootstrap-{arch}.zip"
)

#: The application id PiKit ships as, and therefore the prefix the image is
#: built for.
#:
#: It must be exactly 10 characters: Termux packages hardcode
#: `/data/data/com.termux/files/usr`, and the only way to relocate that without
#: recompiling is a byte-for-byte replacement, which requires the new name to be
#: the same length. See tools/prefix_patch.py.
APP_ID = "pi.kit.mob"

#: The application id Termux packages are compiled against, i.e. the name this
#: script rewrites away from.
UPSTREAM_APP_ID = "com.termux"

PREFIX = f"/data/data/{APP_ID}/files/usr"
UPSTREAM_PREFIX = f"/data/data/{UPSTREAM_APP_ID}/files/usr"

#: Debian tarballs store paths relative to the filesystem root, so a Termux
#: package's members look like `./data/data/com.termux/files/usr/bin/node`.
#: Note this is the *upstream* prefix: the packages are unpatched on disk and
#: get rewritten after extraction.
DEB_PATH_PREFIX = UPSTREAM_PREFIX.strip("/") + "/"

#: pi needs Node >= 22.19.0. termux `nodejs` is well ahead of that.
NODE_PACKAGE = "nodejs"

#: Root packages layered on top of the bootstrap.
ROOT_PACKAGES = [
    NODE_PACKAGE,
    "npm",
    "ripgrep",   # backs pi's `grep` tool
    "fd",        # backs pi's `find` tool
]

PI_PACKAGE = "@earendil-works/pi-coding-agent"

#: The pinned product versions the image vendors. Kept in their own file, out of
#: this module's source, for one reason: this file's bytes are hashed into the
#: *seed* revision (see [compute_seed_revision]) because it assembles the seed, and
#: a pi bump is a content-layer change that must not rebuild anyone's environment.
#: A pin that lived here would make every pi bump do exactly that.
#:
#: Pinned like BOOTSTRAP_TAG and for the same reason: an image is supposed to be
#: the same image wherever it is built, and "latest" made a rebuild of one commit
#: depend on the day it ran. It matters more for pi than for the rest — pi's RPC
#: records, tool list and model catalogue are what this app parses, so a silent
#: move changes behaviour with no diff to look at. `--pi-version` overrides the
#: pi pin for one build.
#:
#: This is the *only* way pi moves on a user's device. There is deliberately no
#: in-app update any more: it ran pi's own `npm install -g` into the live prefix, and
#: an interrupted run left a tree whose `jiti` was gone — which is what pi 0.86.x
#: loads the bundled TypeScript extension through, so every agent start after it
#: failed outright (`Failed to load extension "…": Cannot find module 'jiti'`).
#: A version that ships in the image cannot be half-installed.
#: ARCHITECTURE §2 has the reasoning.
IMAGE_VERSIONS = json.loads(
    (REPO_ROOT / "tools" / "image-versions.json").read_text(encoding="utf-8")
)
PI_VERSION = IMAGE_VERSIONS["pi"]

PI_ENTRY_RELATIVE = f"lib/node_modules/{PI_PACKAGE}/dist/bundle/cli.js"

#: Records which version a vendored pi tree in the cache holds.
#:
#: `vendor_pi` used to reuse `node_modules` whenever it existed, so bumping
#: PI_VERSION changed the revision digest, rebuilt the image — and vendored the
#: *same* tree again, because nothing compared the cache against what was asked for.
#: The fix is one marker file, and it is also what makes `--pi-version` mean anything
#: on a machine whose cache is warm.
VENDORED_MARKER = "pikit-vendored.json"

#: PiKit's own web extension: one TypeScript file, no dependencies.
#:
#: It replaced a vendored npm package (`pi-web-access`) that was 30 MB and a
#: hundred-odd source files. `tools/pikit-web.ts` is the whole extension; this
#: build copies it into the content layer as a tiny package so pi's package
#: discovery can load it by its manifest, and writes the metadata the app reads
#: to find the entry point for chat mode's explicit `--extension`.
WEB_EXTENSION_PACKAGE = "pikit-web"
WEB_EXTENSION_VERSION = "1.0.0"
WEB_EXTENSION_ROOT = ("lib", "node_modules", "pikit-extensions")
WEB_EXTENSION_RELATIVE = "/".join((*WEB_EXTENSION_ROOT, "node_modules", WEB_EXTENSION_PACKAGE))
WEB_EXTENSION_SOURCE = "tools/pikit-web.ts"
WEB_EXTENSION_METADATA = "share/pikit/web.json"

#: PiKit's bundled documentation skill, `pikit-doc`.
#:
#: It is a **package skill** of the bundled `pikit-web` package, declared through
#: that package's `pi.skills` manifest entry. Pi's package loader already reads the
#: package because `settingsWithPiDefaults` registers its absolute path in
#: `$HOME/.pi/agent/settings.json`, so no `$HOME` copy and no installer step are
#: needed: the whole path is inside the existing content root
#: `lib/node_modules/pikit-extensions`, which a content update replaces wholesale.
#: `--no-skills` (chat mode, title generation) disables discovered package skills
#: — only an explicit `--skill` path survives it, and neither launch passes one.
DOC_SKILL_NAME = "pikit-doc"
DOC_SKILL_VERSION = "1.0.0"
DOC_SKILL_SOURCE_ROOT = Path(__file__).resolve().parent / "pikit-doc-skill"
DOC_SKILL_SKILLS_DIR = "skills"
DOC_SKILL_RELATIVE = f"{WEB_EXTENSION_RELATIVE}/{DOC_SKILL_SKILLS_DIR}/{DOC_SKILL_NAME}"

#: The dependency floors that survive in the pi tree. A floor is not a rebuild
#: fixing an advisory by accident: it keeps a cached tree from resolving below the
#: line the advisory names, until pi itself moves. The extension no longer brings an
#: express/ajv/MCP dependency tree, so the body-parser/fast-uri/hono floors that
#: existed for `pi-web-access` are gone.
PACKAGE_OVERRIDES = {
    # pi 1.6.0 pins 8.12.4 itself; the floor keeps a cached tree from resolving
    # below the advisory-fixed line. GHSA-4qv8-2p9j-2685 / GHSA-f72v-6w45-q472 /
    # GHSA-xjj6-f33q-929c name >=8.12.2 fixed.
    "undici": "8.12.4",
    # pi 1.12.0 pins 7.8.6; GHSA-rfgr-cjwv-66j6 names 7.0.0–7.8.5 vulnerable, and
    # 7.8.6 is the first fixed release on the same line.
    "semver": "7.8.6",
    # pi 1.12.0 pins 11.0.13; GHSA-3924-r96c-gp9w names 11.0.6–11.0.9 vulnerable,
    # and 11.0.10 is the first fixed release on the same line.
    "minimatch": "11.0.13",
}

#: The content layer: the archive of it, the manifest that says what it owns,
#: and the paths it owns.
#:
#: `CONTENT_PATHS` is the update boundary. Everything here is written by this
#: build rather than by a dpkg package — pi and its dependencies, the bundled
#: web extension, the permission extension, the chat-prompt extension, the
#: package relocator and the wrappers that reach them — so an app update may replace
#: exactly these paths and must not touch anything else in the prefix: what lives
#: beside them is a registered package's file, and dpkg is the only thing allowed to
#: move those.
#:
#: Roots, not files: a root is replaced wholesale (deleted and re-created from
#: the archive), so a file a new pi version *drops* cannot survive the update
#: inside an old directory. The roots must not nest — one root inside another
#: would be deleted by its parent's replacement — which [split_content_layer]
#: checks rather than assumes.
CONTENT_ARCHIVE = "content.zip"
CONTENT_PATHS_ENTRY = "CONTENT-PATHS.txt"
CONTENT_PATHS = (
    "bin/pi",
    "bin/pikit-relocate",
    "bin/pikit-settings",
    "bin/pikit-storage-check",
    "etc/apt/apt.conf.d/99pikit-relocate",
    "lib/node_modules/@earendil-works",
    "lib/node_modules/pikit-extensions",
    "libexec/pikit",
    "share/pikit",
)

#: The prefix-rewrite exclusion list, so the app's own repair pass can apply the
#: same one. See `install_rewrite_exclusions`.
REWRITE_EXCLUSIONS = "share/pikit/never-rewrite.txt"

ARCHES = {
    "aarch64": {"flavor": "arm64", "abi": "arm64-v8a"},
    "x86_64": {"flavor": "x64", "abi": "x86_64"},
}


def log(message: str) -> None:
    print(f"[build-runtime] {message}", flush=True)


def safe_filename(name: str) -> str:
    """
    Makes a string usable as a Windows filename.

    Debian versions routinely contain a colon for the epoch — `ca-certificates`
    is versioned `1:2026.08.13` — which is illegal in a Windows path and makes
    `os.replace` fail with WinError 87 rather than anything self-explanatory.
    """
    return re.sub(r"[^A-Za-z0-9._-]", "_", name)


# --------------------------------------------------------------------------- #
# Downloading
# --------------------------------------------------------------------------- #


def download(url: str, destination: Path, *, expected_sha256: str | None = None) -> Path:
    """Downloads `url` to `destination`, resuming and verifying where possible.

    **`destination` has to name the URL, not just the architecture** — see
    [url_key]. A cache whose name ignores the URL is a cache that answers a bumped
    pin with the previous download, which is the bug the bootstrap archive had: it
    was cached as `bootstrap-{arch}.zip` while its URL carries BOOTSTRAP_TAG, so
    changing the tag rebuilt an image around the *old* bootstrap and stamped the new
    tag's revision on it.
    """
    if destination.is_file():
        if expected_sha256 is None:
            return destination
        digest = sha256_of(destination)
        if digest == expected_sha256:
            return destination
        log(f"checksum mismatch for {destination.name}, re-downloading")
        destination.unlink()

    destination.parent.mkdir(parents=True, exist_ok=True)
    partial = destination.with_suffix(destination.suffix + ".part")
    attempt = 0
    while True:
        attempt += 1
        try:
            log(f"downloading {url}")
            request = urllib.request.Request(
                url, headers={"User-Agent": "pikit-build/1.0"}
            )
            with urllib.request.urlopen(request, timeout=120) as response:
                # `Content-Length` is the only thing that can tell a short transfer
                # from a complete one: a server that closes early is not an
                # exception, and `copyfileobj` returns what it got. Measured — a
                # 32.8 MB bootstrap arrived as 14.2 MB, with a valid zip header, and
                # the failure surfaced minutes later as `BadZipFile` while patching
                # the archive.
                announced = response.headers.get("Content-Length")
                with open(partial, "wb") as handle:
                    shutil.copyfileobj(response, handle, length=1 << 20)
            written = partial.stat().st_size
            if announced is not None and written != int(announced):
                raise OSError(f"short download: {written} of {announced} bytes")
            break
        except (urllib.error.URLError, TimeoutError, OSError, ValueError) as error:
            if attempt >= 5:
                raise
            log(f"  attempt {attempt} failed ({error}); retrying in 3s")
            time.sleep(3)

    if expected_sha256 is not None:
        digest = sha256_of(partial)
        if digest != expected_sha256:
            partial.unlink(missing_ok=True)
            raise SystemExit(
                f"Checksum mismatch for {url}\n  expected {expected_sha256}\n  got      {digest}"
            )

    partial.replace(destination)
    return destination


def sha256_of(path: Path) -> str:
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def url_key(url: str) -> str:
    """
    A short, stable key for a URL, for naming the file it is downloaded into.

    Twelve hex characters of the URL's SHA-256: the bootstrap archive's URL carries
    BOOTSTRAP_TAG, so a tag bump has to produce a different cache *name*, or the
    download is skipped and the image is built from the previous tag's archive —
    silently, because the revision the app compares is hashed from the tag, not from
    the bytes. A content hash of the download is not available before the download.
    """
    return hashlib.sha256(url.encode()).hexdigest()[:12]


# --------------------------------------------------------------------------- #
# apt index
# --------------------------------------------------------------------------- #


@dataclass
class DebianPackage:
    name: str
    version: str
    architecture: str
    filename: str
    size: int
    depends: list[str] = field(default_factory=list)
    sha256: str | None = None


def parse_packages_index(text: str) -> dict[str, DebianPackage]:
    packages: dict[str, DebianPackage] = {}
    for paragraph in text.split("\n\n"):
        fields: dict[str, str] = {}
        current_key = None
        for line in paragraph.splitlines():
            if line.startswith(" ") and current_key:
                fields[current_key] += " " + line.strip()
                continue
            if ": " in line:
                current_key, value = line.split(": ", 1)
                fields[current_key] = value.strip()
        if "Package" not in fields or "Filename" not in fields:
            continue

        depends: list[str] = []
        for clause in fields.get("Depends", "").split(","):
            clause = clause.strip()
            if not clause:
                continue
            # Alternatives are ordered by preference; take the first.
            alternative = clause.split("|")[0].strip()
            # Strip version constraints: "libicu (>= 78)" -> "libicu"
            name = alternative.split("(")[0].strip()
            if name and not name.startswith("${"):
                depends.append(name)

        package = DebianPackage(
            name=fields["Package"],
            version=fields.get("Version", ""),
            architecture=fields.get("Architecture", ""),
            filename=fields["Filename"],
            size=int(fields.get("Size", "0") or 0),
            depends=depends,
            sha256=fields.get("SHA256") or None,
        )
        packages[package.name] = package
    return packages


def load_apt_index(arch: str) -> dict[str, DebianPackage]:
    """The apt index for `arch`, from the cache when it is there.

    Cached by architecture and *not* by URL, deliberately: this URL is the Termux
    repository's moving `stable` suite — it is not derived from BOOTSTRAP_TAG — so
    its content changes with no way to name the version in a filename. Keeping the
    first one a machine fetched is what makes two builds of one commit agree; the
    cost is that a new *package version* needs the cache file deleted, which
    `--refresh-images` does not do (see [download] for the two caches that do).
    """
    url = f"{APT_BASE}/dists/{APT_SUITE}/{APT_COMPONENT}/binary-{arch}/Packages.bz2"
    cached = CACHE_DIR / f"Packages-{arch}.bz2"
    download(url, cached)
    text = bz2.decompress(cached.read_bytes()).decode("utf-8", errors="replace")
    packages = parse_packages_index(text)
    log(f"apt index for {arch}: {len(packages)} packages")
    return packages


def resolve_closure(
    roots: list[str], index: dict[str, DebianPackage]
) -> list[DebianPackage]:
    """Transitively resolves `roots`, returning packages with dependencies first."""
    ordered: list[DebianPackage] = []
    seen: set[str] = set()
    visiting: set[str] = set()

    def visit(name: str) -> None:
        if name in seen:
            return
        package = index.get(name)
        if package is None:
            log(f"  warning: '{name}' is not in the index; skipping")
            seen.add(name)
            return
        if name in visiting:
            return
        visiting.add(name)
        for dependency in package.depends:
            visit(dependency)
        visiting.discard(name)
        seen.add(name)
        ordered.append(package)

    for root in roots:
        visit(root)
    return ordered


# --------------------------------------------------------------------------- #
# .deb extraction
# --------------------------------------------------------------------------- #


#: Maintainer scripts dpkg keeps beside a package's file list under
#: `var/lib/dpkg/info/<pkg>.<script>`. They are copied out of the archive's
#: control member rather than run: the image unpacks packages the way Termux's
#: bootstrap does — by hand — and `termux-bootstrap-second-stage.sh` runs the
#: `postinst` scripts afterwards, exactly as it does for the bootstrap's own
#: packages. `config` is included because dpkg treats it as one of them.
MAINTAINER_SCRIPTS = ("preinst", "postinst", "prerm", "postrm", "config")


@dataclass
class DebRecord:
    """
    What dpkg needs to know about a package the image unpacks by hand.

    The image builds `var/lib/dpkg/status` and `var/lib/dpkg/info/<pkg>.*` from
    these, without which the packages are files nothing owns: `pkg upgrade`
    re-downloads them as if never installed, `pkg remove` leaves every file
    behind, and a package that shadows one of them conflicts with a phantom.
    """

    name: str
    #: The status paragraph: the archive's control fields plus a `Status:` line.
    stanza: str
    #: `(target, path relative to $PREFIX)` pairs for `SYMLINKS.txt`.
    symlinks: list[tuple[str, str]] = field(default_factory=list)


def dpkg_list_line(member_name: str, is_dir: bool) -> str:
    """
    The `.list` line dpkg records for one data-tar member.

    dpkg writes the member's path with `./` replaced by `/` and a trailing
    slash on directories — `/data/`, `/data/data/com.termux/files/usr/bin/node`
    — including the ancestor directories the tar lists before each file. That
    is the format the bootstrap's own `info/*.list` files carry, and the prefix
    relocation rewrites these lines like every other path in the tree.
    """
    name = member_name
    if name in (".", "./"):
        return "/."
    if name.startswith("./"):
        name = name[2:]
    line = "/" + name.lstrip("/")
    if is_dir and not line.endswith("/"):
        line += "/"
    return line


def deb_entry_to_relative(name: str) -> str | None:
    """
    Maps a Debian tarball member path to a path relative to `$PREFIX`.

    Members are rooted at the filesystem, e.g.
    `./data/data/com.termux/files/usr/bin/node`, while our archives are
    relative to the prefix, so the prefix has to come off. Returns `None` for
    members outside the prefix, which cannot be placed in the overlay.
    """
    relative = name[2:] if name.startswith("./") else name
    relative = relative.lstrip("/")
    if relative.startswith(DEB_PATH_PREFIX):
        return relative[len(DEB_PATH_PREFIX):]
    if relative in ("", PREFIX.strip("/")):
        return ""
    return None


def read_ar_members(deb_path: Path) -> dict[str, bytes]:
    """Every named member of a `.deb`'s `ar` container, read whole."""
    with open(deb_path, "rb") as handle:
        if handle.read(8) != b"!<arch>\n":
            raise SystemExit(f"{deb_path} is not an ar archive")
        members: dict[str, bytes] = {}
        while True:
            header = handle.read(60)
            if len(header) < 60:
                break
            name = header[0:16].decode("ascii", "replace").strip()
            size = int(header[48:58].decode("ascii", "replace").strip() or 0)
            members[name] = handle.read(size)
            if size % 2:
                handle.read(1)
    return members


def open_deb_tar(member: bytes) -> tarfile.TarFile:
    """A `.deb` tar member — gzip, xz, zstd or already plain — as a stream."""
    stream: io.BufferedIOBase = io.BytesIO(member)
    if member[:2] == b"\x1f\x8b":
        import gzip

        stream = gzip.GzipFile(fileobj=io.BytesIO(member))  # type: ignore[assignment]
    elif member[:6] == b"\xfd7zXZ\x00":
        import lzma

        # `LZMAFile`'s first parameter is named `filename` but accepts any file
        # object; the keyword `fileobj` does not exist (and the xz branch of
        # this used to be a latent crash, exercised only by an xz'd member).
        stream = lzma.LZMAFile(io.BytesIO(member))  # type: ignore[assignment]
    elif member[:4] == b"\x28\xb5\x2f\xfd":
        stream = zstd_stream(member)  # type: ignore[assignment]
    return tarfile.open(fileobj=stream, mode="r|")


def extract_deb(deb_path: Path, destination: Path) -> DebRecord:
    """
    Unpacks a .deb into `destination` (the overlay root, which maps onto
    `$PREFIX`) and writes the dpkg records for it.

    The data member becomes files plus a symlink list for `SYMLINKS.txt`; the
    control member becomes the package's ledger under `var/lib/dpkg/info/` —
    its `.list`, `.md5sums`, conffiles and maintainer scripts. Without those
    records the files are ones no package owns: `pkg upgrade` re-downloads the
    package as if it had never been installed, `pkg remove` leaves every file
    behind, and dpkg cannot answer "what owns this path". The status paragraph
    is returned rather than written; `write_dpkg_status` merges it with the
    bootstrap's own.

    The `.list`/`.md5sums` paths and the scripts' shebangs are written in the
    upstream form and relocated with the rest of the tree by `prefix_patch`,
    exactly as the bootstrap's own `info/` files are. The md5sums are therefore
    stale for any file the relocation rewrites — the same staleness the
    bootstrap's own md5sums carry out of the same pipeline — and dpkg consults
    them only for conffile prompts and `dpkg -V`, never for install or remove.
    """
    members = read_ar_members(deb_path)
    data = next((v for k, v in members.items() if k.startswith("data.tar")), None)
    control = next((v for k, v in members.items() if k.startswith("control.tar")), None)
    if data is None:
        raise SystemExit(f"{deb_path} has no data.tar member")

    control_files: dict[str, bytes] = {}
    if control is not None:
        with open_deb_tar(control) as tar:
            for entry in tar:
                if entry.isfile():
                    source = tar.extractfile(entry)
                    if source is not None:
                        control_files[entry.name.removeprefix("./")] = source.read()

    control_text = control_files.get("control", b"").decode("utf-8", "replace")
    name = next(
        (
            line.split(": ", 1)[1].strip()
            for line in control_text.splitlines()
            if line.startswith("Package: ")
        ),
        "",
    )
    if not name:
        raise SystemExit(f"{deb_path} has no Package field in its control file")

    info = destination / "var" / "lib" / "dpkg" / "info"
    info.mkdir(parents=True, exist_ok=True)
    for script in MAINTAINER_SCRIPTS:
        body = control_files.get(script)
        if body is not None:
            (info / f"{name}.{script}").write_bytes(body)
    if "conffiles" in control_files:
        (info / f"{name}.conffiles").write_bytes(control_files["conffiles"])

    symlinks: list[tuple[str, str]] = []
    list_lines: list[str] = []
    md5_lines: list[str] = []
    skipped = 0
    with open_deb_tar(data) as tar:
        for entry in tar:
            if entry.name in (".", "./"):
                list_lines.append("/.")
                continue

            relative = deb_entry_to_relative(entry.name)
            raw = (entry.name[2:] if entry.name.startswith("./") else entry.name).strip("/")
            is_ancestor = bool(raw) and DEB_PATH_PREFIX.startswith(raw + "/")
            if relative is None and not is_ancestor:
                # Real strays only: every member is preceded by its ancestor
                # directories (`./data`, `./data/data`, ...), which the mkdir
                # below creates implicitly and dpkg still records as owned.
                if raw:
                    skipped += 1
                continue

            list_lines.append(dpkg_list_line(entry.name, entry.isdir()))

            if not relative:
                continue

            target = destination / relative
            if entry.isdir():
                target.mkdir(parents=True, exist_ok=True)
                continue

            target.parent.mkdir(parents=True, exist_ok=True)

            if entry.issym() or entry.islnk():
                # Recorded for SYMLINKS.txt; the zip stores no link entries.
                symlinks.append((entry.linkname, relative))
                continue

            if not entry.isfile():
                continue

            source = tar.extractfile(entry)
            if source is None:
                continue
            # MD5 is dpkg's own format here — `dpkg -V` and the conffile
            # prompts read exactly these lines.
            digest = hashlib.md5()  # noqa: S324 - not a security boundary
            with open(target, "wb") as out:
                while True:
                    chunk = source.read(1024 * 1024)
                    if not chunk:
                        break
                    digest.update(chunk)
                    out.write(chunk)
            os.chmod(target, entry.mode & 0o7777 or 0o644)
            # md5sums paths are absolute minus the leading slash.
            md5_lines.append(f"{digest.hexdigest()}  {dpkg_list_line(entry.name, False)[1:]}")

    (info / f"{name}.list").write_text(
        "\n".join(list_lines) + "\n", encoding="utf-8", newline="\n"
    )
    (info / f"{name}.md5sums").write_text(
        "\n".join(md5_lines) + "\n", encoding="utf-8", newline="\n"
    )

    if skipped:
        log(
            f"  note: skipped {skipped} entries of {deb_path.name} that lie "
            "outside $PREFIX"
        )

    return DebRecord(
        name=name,
        stanza=control_text.rstrip("\n") + "\nStatus: install ok installed",
        symlinks=symlinks,
    )


def write_dpkg_status(overlay_root: Path, bootstrap_zip: Path, records: list[DebRecord]) -> None:
    """
    Writes the merged `var/lib/dpkg/status` into the overlay.

    The overlay extracts *over* the bootstrap on the device and its `status`
    replaces the bootstrap's, so the file written here has to carry both: the
    bootstrap's own paragraphs, with the ones the overlay re-ships (a newer
    zlib, openssl, ...) replaced in place by the overlay's. Without the merge
    the ledger would forget every package the bootstrap registered the moment
    the overlay landed.
    """
    with zipfile.ZipFile(bootstrap_zip) as archive:
        try:
            base_text = archive.read("var/lib/dpkg/status").decode("utf-8")
        except KeyError:
            base_text = ""

    paragraphs: dict[str, str] = {}
    order: list[str] = []
    for paragraph in base_text.split("\n\n"):
        paragraph = paragraph.strip("\n")
        if not paragraph:
            continue
        pname = next(
            (
                line.split(": ", 1)[1].strip()
                for line in paragraph.splitlines()
                if line.startswith("Package: ")
            ),
            None,
        )
        if pname is None:
            continue
        paragraphs[pname] = paragraph
        order.append(pname)

    for record in records:
        if record.name not in paragraphs:
            order.append(record.name)
        paragraphs[record.name] = record.stanza

    target = overlay_root / "var" / "lib" / "dpkg" / "status"
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(
        "\n\n".join(paragraphs[pname] for pname in order) + "\n",
        encoding="utf-8",
        newline="\n",
    )
    log(f"registered {len(records)} package(s) in dpkg's ledger ({len(order)} total)")


def zstd_stream(member: bytes):
    try:
        import zstandard  # type: ignore
    except ImportError as error:  # pragma: no cover - depends on host
        raise SystemExit(
            "A .deb member is zstd-compressed but the 'zstandard' module is "
            "missing. Install it with:\n\n    python -m pip install zstandard\n"
        ) from error
    return zstandard.ZstdDecompressor().stream_reader(io.BytesIO(member))


# --------------------------------------------------------------------------- #
# pi vendoring
# --------------------------------------------------------------------------- #


def vendor_pi(pi_cache: Path, pi_version: str) -> Path:
    """
    Produces a self-contained pi tree with `npm ci`.

    `--omit=optional` is essential rather than cosmetic: pi's shrinkwrap pins 26
    `@esbuild/*` platform packages and a set of clipboard binaries as optional
    dependencies, which together are ~280 MiB and are never loaded at runtime.
    Omitting them takes the tree from ~396 MiB to ~101 MiB. `--ignore-scripts`
    is safe because pi declares no install lifecycle scripts, and the three
    dependencies that do are no-ops on Linux.

    The cache is keyed by the version, through [VENDORED_MARKER]: a warm cache is
    reused only when it holds the version this build asked for, so bumping
    PI_VERSION (or passing `--pi-version`) actually moves the agent instead of
    rebuilding an image around the tree that was vendored first.
    """
    spec = f"{PI_PACKAGE}@{pi_version}"
    marker = pi_cache / VENDORED_MARKER
    node_modules = pi_cache / "node_modules"

    if node_modules.is_dir():
        held = read_vendored_marker(marker).get("spec")
        if held == spec:
            log(f"reusing vendored pi from cache ({spec})")
            return pi_cache
        log(
            f"re-vendoring pi: the cache holds {held or 'an unrecorded version'}, "
            f"this build wants {spec}"
        )
        shutil.rmtree(pi_cache, ignore_errors=True)

    pi_cache.mkdir(parents=True, exist_ok=True)
    log(f"vendoring {spec} with npm ci (this downloads ~100 MiB)")
    package_json = pi_cache / "package.json"
    # The dependency floor (see [PACKAGE_OVERRIDES]) is written *before* npm runs,
    # so one `npm install` resolves pi and the overrides together; a separate
    # `npm install undici@…` afterwards would rewrite the lock against a tree it
    # had already resolved once.
    package_json.write_text(
        json.dumps(
            {"dependencies": {PI_PACKAGE: f"^{pi_version}"}, "overrides": PACKAGE_OVERRIDES},
            indent=2,
        )
        + "\n",
        encoding="utf-8",
    )
    run(
        [
            "npm", "install", spec,
            "--omit=dev", "--omit=optional", "--ignore-scripts",
            "--no-audit", "--no-fund", "--loglevel=error",
        ],
        cwd=pi_cache,
    )
    # Written after the install, never before: a marker that outlives a failed
    # install is a cache that claims to hold something it does not.
    marker.write_text(json.dumps({"spec": spec}) + "\n", encoding="utf-8")
    return pi_cache


def read_vendored_marker(marker: Path) -> dict:
    """
    What a vendoring cache records about itself: its `spec` (the package and version it
    holds) and, where the writer sets it, `pristine` — whether the tree is what npm
    installed rather than the image builder's trimmed copy. An unreadable or absent
    marker is an empty dict, which matches neither, so the tree is vendored again.
    """
    try:
        held = json.loads(marker.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}
    return held if isinstance(held, dict) else {}


def copy_hoisted_dependencies(source_modules: Path, package_root: Path) -> None:
    """
    Nests a hoisted `node_modules` under the package that `require`s it.

    `npm install` places a package's dependencies beside it in the project's
    `node_modules` (hoisted), which is what `vendor_pi`'s cache holds. The image
    ships the package at `$PREFIX/lib/node_modules/<name>`, so those siblings have
    to move under `<name>/node_modules` — Node's first lookup, and the tree shape
    `trim_vendor_tree` and `tools/test-vendor-trim.py` are written against.

    `.bin` is left behind. Those shims are npm's CLI links (`node_modules/.bin/pi`
    points at the package being nested, which this function deliberately skips),
    and a copied link is a dangling symlink: `write_zip` then dies on
    `os.stat` of a file that is not there. Measured on the CI runner — the only
    place npm writes real symlinks rather than Windows cmd shims.

    The package itself is skipped; it is already `package_root`.
    """
    destination_modules = package_root / "node_modules"
    destination_modules.mkdir(parents=True, exist_ok=True)

    def is_own_package(path: Path) -> bool:
        return path.name == package_root.name and path.parent.name == package_root.parent.name

    for entry in sorted(source_modules.iterdir()):
        if not entry.is_dir():
            continue
        if entry.name == ".bin":
            continue
        if entry.name.startswith("@"):
            scope = destination_modules / entry.name
            scope.mkdir(parents=True, exist_ok=True)
            for package in sorted(entry.iterdir()):
                if not package.is_dir() or is_own_package(package):
                    continue
                shutil.copytree(package, scope / package.name, symlinks=True)
            continue
        if is_own_package(entry):
            continue
        shutil.copytree(entry, destination_modules / entry.name, symlinks=True)
    nested = sum(1 for path in destination_modules.rglob("*") if path.is_file() or path.is_symlink())
    log(f"  nested {nested} dependency files under the package")



def run(command: list[str], cwd: Path) -> None:
    log("  $ " + " ".join(command))
    executable = shutil.which(command[0])
    if executable is None:
        raise SystemExit(f"Required program not found on PATH: {command[0]}")
    completed = subprocess.run(
        [executable, *command[1:]],
        cwd=str(cwd),
        shell=False if os.name != "nt" else True,  # npm is a .cmd shim on Windows
    )
    if completed.returncode != 0:
        raise SystemExit(f"Command failed with exit code {completed.returncode}: {command}")


#: What a vendored npm tree loses, and — this is the whole rule — what it loses *only*.
#: Everything else ships, including the things nobody thought about when the rule was a
#: keep list: pi's `examples/` (132 files, its documentation links into them 49 times),
#: the dependency trees' own documentation, their `.github` directory, their TypeScript
#: sources. A keep list has to be right about everything; a delete list has to be right
#: about what it names, and what it leaves behind is visible in the size of the archive.
#: Names a vendored tree loses wherever they appear, each with the reason it does — the
#: reason is what a reader of the check's output sees, so it is worth being exact.
#: `.yarn` is the one that is not about testing: it is a package manager's own plugin and
#: release bundles, published inside a dependency, and `@mixmark-io/domino` alone ships
#: 1.07 MB of them.
VENDOR_JUNK_DIRS = {
    "test": "test fixtures",
    "tests": "test fixtures",
    "__tests__": "test fixtures",
    ".yarn": "a package manager's own bundles",
}
VENDOR_JUNK_FILES = ("README.md", "CHANGELOG.md")
VENDOR_JUNK_SUFFIXES = (".map",)

#: The scope in a vendored `node_modules` that the two dependency rules below leave alone.
#:
#: `@earendil-works/pi-*` is pi's own API: an extension author codes against those type
#: declarations and reads those chapters, so they are the one part of a dependency tree
#: that is documentation for *this* app rather than a JavaScript library's npm page. 370
#: `.d.ts` files, 0.75 MB, against the 12.36 MB of type declarations the other 87 packages
#: in pi's tree ship and nothing reads: Node ignores a `types` condition at runtime, and
#: jiti strips types rather than resolving declarations, so no `.d.ts` is ever loaded on a
#: device. They are the largest thing left in the image that cannot run.
PI_API_SCOPE = "@earendil-works"

#: The one thing pi's own tree drops on top of the shared rule: four screenshots, 2.29 MB
#: of the 2.79 MB its `docs/` weighs (1.44 MB of that a sponsor's mascot). The reader is a
#: terminal on a phone and draws none of them, and the two chapters that embed one show a
#: missing image — the cost this design accepts, against 2.3 MB of archive per ABI.
PI_DROPS = ("docs/images",)


def vendored_package(relative: str) -> str | None:
    """
    Which npm package a path inside a vendored tree belongs to, or None when the path is
    the tree's own — pi's or the extension's — rather than a dependency's.
    """
    directories = relative.split("/")[:-1]
    if "node_modules" not in directories:
        return None
    # The last `node_modules` before the file: a dependency's own nested `node_modules`
    # is what decides there, not the tree's outermost one.
    at = len(directories) - 1 - directories[::-1].index("node_modules")
    following = directories[at + 1:]
    if not following:
        return None
    return "/".join(following[:2]) if following[0].startswith("@") else following[0]


def vendor_junk(relative: str, drop: tuple[str, ...] = ()) -> str | None:
    """
    Why a vendored tree loses this path, or None when it ships.

    One predicate, two callers: [trim_vendor_tree] deletes by it, and
    `tools/verify-runtime-image.py` derives what the image owes by it. Two spellings of
    this rule is how a check and its subject drift apart while both look right.

    `relative` is a posix path relative to the tree being trimmed, and `drop` is the
    per-tree extra ([PI_DROPS]).
    """
    parts = relative.split("/")
    for part in parts:
        if part in VENDOR_JUNK_DIRS:
            return VENDOR_JUNK_DIRS[part]
    if parts[-1] in VENDOR_JUNK_FILES:
        return "the package's own npm-page prose"
    if parts[-1].endswith(VENDOR_JUNK_SUFFIXES):
        return "source maps"
    package = vendored_package(relative)
    if package is not None and not package.startswith(PI_API_SCOPE):
        if parts[-1].endswith(".d.ts"):
            return "a dependency's type declarations"
        if "docs" in parts[:-1]:
            return "a dependency's manual"
    if any(relative == entry or relative.startswith(entry + "/") for entry in drop):
        return "the npm page's artwork"
    return None


def vendor_kept(relative: str, keep: tuple[str, ...]) -> bool:
    """Whether `keep` protects this path from [vendor_junk] — the rule's exception."""
    return any(relative == entry or relative.startswith(entry + "/") for entry in keep)


def trim_vendor_tree(
    root: Path, *, drop: tuple[str, ...] = (), keep: tuple[str, ...] = ()
) -> None:
    """
    Removes the parts of a vendored npm tree that [vendor_junk] names.

    Measured on pi's tree (105.5 MB, 14,007 files) the rule removes 51.5 MB and
    leaves 53.9 MB: source maps 33.94 MB, dependency type declarations 12.36 MB,
    four screenshots 2.29 MB ([PI_DROPS]), `README.md`/`CHANGELOG.md` 2.12 MB,
    dependency manuals 0.42 MB and test fixtures 0.38 MB. `LICENSE` files always
    stay: they are the terms the code ships under.

    `drop` is the tree's own extra ([PI_DROPS]) and `keep` its exception. Both are
    paths relative to `root`.
    """
    removed = 0
    # Deepest first, so a directory the rule names is removed once rather than walked
    # twice — its files would otherwise be counted twice as well.
    for path in sorted(root.rglob("*"), key=lambda p: len(p.parts), reverse=True):
        if not path.is_dir():
            continue
        relative = path.relative_to(root).as_posix()
        if vendor_kept(relative, keep) or not vendor_junk(relative, drop):
            continue
        removed += sum(f.stat().st_size for f in path.rglob("*") if f.is_file())
        shutil.rmtree(path, ignore_errors=True)
    for path in sorted(root.rglob("*")):
        if not path.is_file():
            continue
        relative = path.relative_to(root).as_posix()
        if vendor_kept(relative, keep) or not vendor_junk(relative, drop):
            continue
        removed += path.stat().st_size
        path.unlink()
    log(f"  trimmed {removed / 1e6:.1f} MB of vendored source material")


def install_rewrite_exclusions(overlay_root: Path) -> None:
    """
    Writes the prefix-rewrite exclusion list into the image, for the app to read.

    `prefix_patch.NEVER_REWRITE` protects the eight files the build itself wrote —
    most importantly `libexec/pikit/relocate.js`, which has to name the upstream id
    because that is what it rewrites away from. The app has a second rewriter:
    `PrefixPatcher`, which repairs a tree after `pkg install` and is reached from
    the settings button. It did not know about the list, and it rewrote exactly
    those files: pressing the button turned `OLD_ID` into `NEW_ID`, after which the
    relocator refused to run at all (`exit 4`), the storage self-test's two
    relocator checks failed, and every package installed afterwards went
    unrelocated. A repair that damages the thing that does the repairs.

    The list is written here rather than repeated in Kotlin so the two cannot
    drift; `PrefixPatcher` also carries a fallback for a runtime image built
    before this file existed.
    """
    destination = overlay_root / REWRITE_EXCLUSIONS
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(
        "# Files the prefix rewrite must not touch, one path per line, relative to\n"
        "# $PREFIX. Generated by tools/build-runtime-image.py from\n"
        "# prefix_patch.NEVER_REWRITE; the app reads it for its own repair pass.\n"
        + "".join(f"{name}\n" for name in sorted(prefix_patch.NEVER_REWRITE)),
        encoding="utf-8",
        newline="\n",
    )
    log(f"recorded {len(prefix_patch.NEVER_REWRITE)} rewrite exclusion(s)")


#: The `pi.extensions` entry the app's metadata names, and the file the package
#: manifest points at. The package is this build's own, so there is no npm
#: `dist`/source split to correct: `index.ts` is the file and the name.
WEB_EXTENSION_ENTRY = "index.ts"


def install_web_extension(overlay_root: Path) -> None:
    """
    Stages PiKit's own web extension and its documentation skill as one local package.

    The image cannot `pi install` anything at runtime, and the extension has no
    dependencies to resolve, so the package is made here: the source copied from
    `tools/pikit-web.ts`, a manifest naming it as pi's extension and its
    documentation skill, the `pikit-doc` tree, and the metadata file the app reads
    for the entry point. This replaces `vendor_web_access`, which downloaded
    ~30 MiB of npm tree and trimmed it; the whole extension is now one file
    measured in kilobytes.

    The same package also carries `pikit-doc` under `skills/pikit-doc/` and names
    it in `pi.skills`: the package is already a registered local package, and a
    package resource is what makes the skill discoverable in work mode (and by a
    terminal `pi`) without another registration. See [DOC_SKILL_NAME].
    """
    source = REPO_ROOT / WEB_EXTENSION_SOURCE
    if not source.is_file():
        raise SystemExit(f"missing {source}; it is part of the build, not generated")
    destination = overlay_root.joinpath(
        *WEB_EXTENSION_ROOT, "node_modules", WEB_EXTENSION_PACKAGE
    )
    if destination.exists():
        shutil.rmtree(destination)
    destination.mkdir(parents=True, exist_ok=True)
    shutil.copy2(source, destination / WEB_EXTENSION_ENTRY)
    skill_source = DOC_SKILL_SOURCE_ROOT
    if not (skill_source / "SKILL.md").is_file():
        raise SystemExit(f"missing {skill_source / 'SKILL.md'}; it is part of the build")
    shutil.copytree(skill_source, destination / DOC_SKILL_SKILLS_DIR / DOC_SKILL_NAME)
    (destination / "package.json").write_text(
        json.dumps(
            {
                "name": WEB_EXTENSION_PACKAGE,
                "version": WEB_EXTENSION_VERSION,
                "private": True,
                "type": "module",
                "pi": {
                    "extensions": [f"./{WEB_EXTENSION_ENTRY}"],
                    "skills": [f"./{DOC_SKILL_SKILLS_DIR}"],
                },
            },
            indent=2,
        )
        + "\n",
        encoding="utf-8",
    )

    metadata = overlay_root / WEB_EXTENSION_METADATA
    metadata.parent.mkdir(parents=True, exist_ok=True)
    metadata.write_text(
        json.dumps(
            {
                "name": WEB_EXTENSION_PACKAGE,
                "version": WEB_EXTENSION_VERSION,
                # Relative to `$PREFIX`, which the app knows: the absolute path
                # contains the application id, and writing it here would make the
                # image un-reusable (and un-comparable) for a different id.
                "path": WEB_EXTENSION_RELATIVE,
            },
            indent=2,
        )
        + "\n",
        encoding="utf-8",
    )
    log(
        f"installed the web extension at {WEB_EXTENSION_RELATIVE} "
        f"and the bundled doc skill at {DOC_SKILL_RELATIVE}"
    )


# --------------------------------------------------------------------------- #
# Assembly
# --------------------------------------------------------------------------- #


def build_for(arch: str, flavor: str, pi_version: str | None, keep_staging: bool) -> None:
    info = ARCHES[arch]
    abi = info["abi"]
    assets_dir = REPO_ROOT / "app" / f"src/{flavor}" / "assets" / "runtime" / abi
    staging = STAGING_ROOT / arch
    overlay_root = staging / "overlay"

    # Resolved here rather than at each use, so the tree that is vendored, the
    # revision digest and the metadata the app reads cannot disagree about which pi
    # this image carries. `--pi-version` is the override; PI_VERSION is the answer.
    pi_version = pi_version or PI_VERSION

    log(f"=== building {arch} -> {assets_dir.relative_to(REPO_ROOT)} (pi {pi_version}) ===")

    if not keep_staging and staging.exists():
        shutil.rmtree(staging)
    overlay_root.mkdir(parents=True, exist_ok=True)

    # 1. bootstrap, verbatim -------------------------------------------------
    # The cache file names the URL it came from: `bootstrap-{arch}.zip` was reused
    # across a BOOTSTRAP_TAG bump, which built an image from the previous bootstrap
    # and gave it the new tag's revision.
    bootstrap_url = BOOTSTRAP_URL.format(arch=arch)
    bootstrap = CACHE_DIR / f"bootstrap-{arch}-{url_key(bootstrap_url)}.zip"
    download(bootstrap_url, bootstrap)
    # A backstop for the check [download] makes: a truncated archive can also arrive
    # from a machine that had one before that check existed, and the message it
    # produces hours later is a `BadZipFile` traceback from inside the zip module.
    if not zipfile.is_zipfile(bootstrap):
        raise SystemExit(
            f"{bootstrap} is not a zip file, which normally means a truncated download. "
            "Delete it and build again."
        )
    log(f"bootstrap: {bootstrap.stat().st_size / 1e6:.1f} MB")

    # 2. apt packages --------------------------------------------------------
    index = load_apt_index(arch)
    resolved = resolve_closure(ROOT_PACKAGES, index)
    log("layering packages: " + ", ".join(f"{p.name} {p.version}" for p in resolved))

    symlinks: list[tuple[str, str]] = []
    records: list[DebRecord] = []
    for package in resolved:
        url = f"{APT_BASE}/{package.filename}"
        deb = CACHE_DIR / "debs" / safe_filename(
            f"{package.name}_{package.version}_{package.architecture}.deb"
        )
        download(url, deb, expected_sha256=package.sha256)
        record = extract_deb(deb, overlay_root)
        symlinks.extend(record.symlinks)
        records.append(record)

    # The ledger is merged against the bootstrap's own status and written here,
    # before the tree is relocated: `prefix_patch` rewrites the paths inside it
    # like every other path in the tree, and the bootstrap's 83 registered
    # packages must survive the overlay replacing `status` on the device.
    write_dpkg_status(overlay_root, bootstrap, records)

    # The 2026.12.27 bootstrap's openssl3 package records `etc/tls-3/certs ->
    # ../tls/certs` in SYMLINKS.txt, but neither the bootstrap nor the index's
    # packages ship that directory. It is OpenSSL's standard certs path; an empty
    # directory is enough to make the link resolve (verify-runtime-image checks
    # every link) and leaves the bootstrap archive itself untouched.
    (overlay_root / "etc" / "tls" / "certs").mkdir(parents=True, exist_ok=True)

    # 3. pi ------------------------------------------------------------------
    pi_cache = vendor_pi(CACHE_DIR / "pi", pi_version)
    pi_source = pi_cache / "node_modules" / PI_PACKAGE
    if not pi_source.is_dir():
        raise SystemExit(f"pi was not vendored correctly: {pi_source} is missing")
    pi_destination = overlay_root / "lib" / "node_modules" / PI_PACKAGE
    if pi_destination.exists():
        shutil.rmtree(pi_destination)
    pi_destination.parent.mkdir(parents=True, exist_ok=True)
    log("copying pi into the overlay")
    shutil.copytree(pi_source, pi_destination, symlinks=True)

    # npm installs pi's dependencies hoisted beside the package
    # (`cache/pi/node_modules/jiti`, `…/@earendil-works/pi-ai`, …). Copying only
    # `PI_PACKAGE` put the agent in the image without the tree it `require`s:
    # pi 0.86.x loads the bundled TypeScript guard through `jiti`, so every agent
    # start failed with `Cannot find module 'jiti'` — the same failure a
    # half-completed on-device `npm install -g` used to leave behind. They are
    # nested under the package (`…/pi-coding-agent/node_modules/…`), which is
    # where Node looks first and the shape `trim_vendor_tree` and
    # `tools/test-vendor-trim.py` are written against (a package root with a
    # `node_modules/` inside it).
    copy_hoisted_dependencies(pi_cache / "node_modules", pi_destination)

    # The same trim pi's dependency tree gets, and for the same reason: pi's
    # dependency tree ships source maps, test fixtures, type declarations and the
    # npm page of a hundred packages. Measured over the vendored tree (105.5 MB,
    # 14,007 files) under the rule above, 51.5 MB of it goes and 53.9 MB ships:
    # source maps 33.94 MB, the dependencies' type declarations 12.36 MB, four
    # screenshots 2.29 MB ([PI_DROPS]), `README.md`/`CHANGELOG.md` 2.12 MB, the
    # dependencies' manuals 0.42 MB and test fixtures 0.38 MB.
    #
    # What a keep list cost, for the record: it removed 40.3 MB and deleted pi's
    # `examples/` (0.96 MB, 132 files its own documentation links into 49 times) and the
    # dependency trees' documentation (0.57 MB) without anyone deciding to — which is why
    # the rule is a delete list. Against that rule the archive is 4.7 MB smaller per ABI
    # (arm64 75.08 -> 70.38 MB, x86_64 74.59 -> 69.88 MB) and an APK that stores the
    # archive uncompressed by the same. Introducing the trim at all took `overlay.zip`
    # from 82.63 MB to 72.68 MB and the arm64 release APK from 111.8 MB to 107.2 MB
    # (measured 2026-09-15).
    trim_vendor_tree(pi_destination, drop=PI_DROPS)

    # 3b. the bundled web extension ------------------------------------------
    # Ahead of the prefix rewrite below, so it is covered by it like everything
    # else in the overlay, and ahead of the zip, so it is what ships.
    install_web_extension(overlay_root)

    # 4. wrappers ------------------------------------------------------------
    bin_dir = overlay_root / "bin"
    bin_dir.mkdir(parents=True, exist_ok=True)
    write_executable(
        bin_dir / "pi",
        "#!/data/data/{}/files/usr/bin/sh\n"
        "exec \"$PREFIX/bin/node\" \"$PREFIX/{}\" \"$@\"\n".format(APP_ID, PI_ENTRY_RELATIVE),
    )

    install_relocator(overlay_root)
    install_rewrite_exclusions(overlay_root)

    # 4b. the dpkg wrapper ---------------------------------------------------
    # The bootstrap ships `bin/dpkg`, and every package installation goes through
    # it, so a wrapper there cannot be bypassed by a route apt did not mediate —
    # including a `file://` archive, which apt never copies into its cache and
    # which the apt hook therefore cannot see. Verified on a device: the hook ran,
    # found nothing, and dpkg unpacked a package still naming `com.termux`.
    extra_members, replaces_members = bootstrap_dpkg_wrapper()
    log("staged the dpkg wrapper for the bootstrap archive")

    # 5. split the content layer --------------------------------------------
    # Before the rewrite below, so both halves — and their `SYMLINKS.txt`
    # side-cars with them — are relocated by the same pass. The seed keeps
    # every registered package's file and the dpkg ledger; everything this app
    # owns moves into `content_root`, which ships as its own archive with its
    # own revision and is what an app update replaces point-wise.
    content_root = staging / "content"
    split_content_layer(overlay_root, content_root)

    # 6. relocate the prefix ------------------------------------------------
    # The zip cannot carry symlinks, so they are recorded the way Termux does.
    # This has to happen *before* the rewrite so the recorded targets are
    # rewritten as well. Split between the two trees by whether the link's
    # path belongs to the content layer.
    write_symlinks_txt(overlay_root, [s for s in symlinks if not under_content(s[1])])
    write_symlinks_txt(content_root, [s for s in symlinks if under_content(s[1])])

    # The packages above are compiled for /data/data/com.termux/files/usr. The
    # whole tree is rewritten to the application id PiKit actually ships
    # as, which is what lets it coexist with a real Termux install.
    log(f"relocating prefix {UPSTREAM_PREFIX} -> {PREFIX}")
    overlay_stats = prefix_patch.patch_tree(overlay_root, APP_ID)
    log(f"  overlay: {overlay_stats.note()}")
    if overlay_stats.errors:
        raise SystemExit(f"overlay patch errors: {overlay_stats.errors[:5]}")
    content_stats = prefix_patch.patch_tree(content_root, APP_ID)
    log(f"  content: {content_stats.note()}")
    if content_stats.errors:
        raise SystemExit(f"content patch errors: {content_stats.errors[:5]}")
    verify_relocator(content_root)

    # The bootstrap ships as an opaque blob, so it is rewritten member-wise,
    # including its SYMLINKS.txt. Doing it here rather than on the device means
    # the installer creates correctly-targeted links from the start, and that
    # the result can be verified offline.
    assets_dir.mkdir(parents=True, exist_ok=True)
    log("relocating bootstrap archive")
    bootstrap_stats = prefix_patch.patch_archive(
        bootstrap,
        assets_dir / "bootstrap.zip",
        APP_ID,
        extra_members=extra_members,
        replaces_members=replaces_members,
    )
    log(f"  bootstrap: {bootstrap_stats.note()}")
    if bootstrap_stats.errors:
        raise SystemExit(f"bootstrap patch errors: {bootstrap_stats.errors[:5]}")
    shadowed = drop_shadowed_members(assets_dir / "bootstrap.zip", overlay_root)
    log(f"dropped {shadowed} bootstrap member(s) the overlay overwrites byte-for-byte")

    write_zip(overlay_root, assets_dir / "overlay.zip")
    write_zip(content_root, assets_dir / CONTENT_ARCHIVE)

    seed_revision = compute_seed_revision(arch, resolved)
    content_revision = compute_content_revision(arch, assets_dir, pi_version)
    (assets_dir / "revision.txt").write_text(seed_revision + "\n", encoding="utf-8")
    (assets_dir / "content-revision.txt").write_text(content_revision + "\n", encoding="utf-8")

    log(f"bootstrap.zip {(assets_dir / 'bootstrap.zip').stat().st_size / 1e6:.1f} MB")
    log(f"overlay.zip   {(assets_dir / 'overlay.zip').stat().st_size / 1e6:.1f} MB")
    log(f"{CONTENT_ARCHIVE:<13} {(assets_dir / CONTENT_ARCHIVE).stat().st_size / 1e6:.1f} MB")
    log(f"revision      {seed_revision} (seed), {content_revision} (content)")

    summary = {
        "arch": arch,
        "abi": abi,
        "flavor": flavor,
        "prefix": PREFIX,
        "bootstrap_tag": BOOTSTRAP_TAG,
        "packages": {p.name: p.version for p in resolved},
        "pi_version": pi_version,
        "web_extension": {"name": WEB_EXTENSION_PACKAGE, "version": WEB_EXTENSION_VERSION},
        "doc_skill": {"name": DOC_SKILL_NAME, "version": DOC_SKILL_VERSION},
        "revision": seed_revision,
        "content_revision": content_revision,
        "content_paths": list(CONTENT_PATHS),
        "symlinks": len(symlinks),
    }
    (assets_dir / "build-metadata.json").write_text(
        json.dumps(summary, indent=2) + "\n", encoding="utf-8"
    )

    # The staging tree is ~240 MB per architecture of extracted package contents,
    # and nothing reads it once the archives are written — the revision digests
    # read only the archives. It used to be left behind and
    # deleted at the *start* of the next build, so two architectures meant a
    # permanent ~480 MB under `.runtime-build/staging` plus 22,000 file creations
    # per rebuild. `--keep-staging` is what keeps it now, for inspecting a build.
    #
    # The start-of-run delete stays as well, so a build that fails halfway still
    # leaves at most one run's worth of staging rather than an ever-growing tree.
    if not keep_staging:
        shutil.rmtree(staging, ignore_errors=True)


def write_executable(path: Path, content: str) -> None:
    path.write_text(content, encoding="utf-8", newline="\n")
    os.chmod(path, 0o700)


def install_relocator(overlay_root: Path) -> None:
    """
    Installs the package relocator and wires apt into it.

    This is what makes `pkg install` transparent. Termux packages are compiled
    for `/data/data/com.termux/files/usr`; the image is relocated to this app's
    id, but anything installed later is not. Rather than repairing the tree after
    the fact — which leaves a window in which the new binary cannot run, and
    which the user had to trigger by leaving the terminal — apt is told to
    rewrite each archive *before* dpkg unpacks it.

    Two pieces:

      * `libexec/pikit/relocate.js` and the `pikit-relocate` wrapper that runs it
        under `$PREFIX/bin/node`, which is the only interpreter guaranteed to be
        present that can do a byte-level rewrite. The relocator is listed in
        `prefix_patch.NEVER_REWRITE`, because it is the one file in the image
        that has to *name* the upstream id, and rewriting it made it a no-op that
        reported success.
      * `etc/apt/apt.conf.d/99pikit-relocate`, which binds `--apt-list` to
        `DPkg::Pre-Install-Pkgs`. apt runs that hook with the list of archives it
        is about to hand to dpkg on the hook's stdin, which is the same list dpkg
        receives — so it covers a single package and a batch of ninety-six alike,
        including the copies apt stages under `tmp/apt-dpkg-install-*` for a
        batch, which no scan of the archive cache can see.

        It replaced a `DPkg::Pre-Invoke` hook that scanned the cache and got two
        things wrong. The cache is not `$PREFIX/var/cache/apt`: Termux's apt has
        `/data/data/<app-id>/cache/apt` compiled in, so the hook reported
        "nothing to relocate" for every run while the real cache went untouched.
        And rewriting a cached archive changes its size, which is the check apt
        uses to decide the file it has is the one the index describes, so apt
        re-downloaded the original over the rewritten copy on the next install.
    """
    source = REPO_ROOT / "tools" / "pikit-relocate.js"
    if not source.is_file():
        raise SystemExit(f"missing {source}; it is part of the build, not generated")

    libexec = overlay_root / "libexec" / "pikit"
    libexec.mkdir(parents=True, exist_ok=True)
    shutil.copy2(source, libexec / "relocate.js")
    log(f"installed the package relocator ({source.name})")

    write_executable(
        overlay_root / "bin" / "pikit-relocate",
        "#!/data/data/{}/files/usr/bin/sh\n"
        "# Runs the package relocator under the bundled Node.\n"
        "#\n"
        "# `--apt-list` rewrites the archives apt is about to hand to dpkg; the\n"
        "# `dpkg` wrapper uses `--debs-here` on the exact archives dpkg is about to\n"
        "# unpack; run by hand, `--prefix` repairs an already-installed tree and\n"
        "# `--debs` scans apt's archive cache.\n"
        "exec \"$PREFIX/bin/node\" \"$PREFIX/libexec/pikit/relocate.js\" \"$@\"\n".format(APP_ID),
    )

    install_permissions_extension(overlay_root)
    install_chat_prompt_extension(overlay_root)
    install_settings_command(overlay_root)

    apt_conf = overlay_root / "etc" / "apt" / "apt.conf.d"
    apt_conf.mkdir(parents=True, exist_ok=True)
    hook = f'"{prefix_patch.prefix_for(APP_ID)}/bin/pikit-relocate --apt-list"'
    # Written as a plain concatenation rather than `str.format`: apt's own syntax
    # is brace-delimited, so a format string would have to escape every one of
    # them and the result would stop looking like an apt config file.
    (apt_conf / "99pikit-relocate").write_text(
        "# Installed by the PiKit build. Do not edit: it is regenerated whenever\n"
        "# the runtime image is rebuilt.\n"
        "#\n"
        "# Termux packages arrive compiled for /data/data/com.termux/files/usr. The\n"
        "# bundled image is already relocated to this app's prefix, but a package\n"
        "# installed later is not, and a binary whose DT_RUNPATH points at a\n"
        "# directory this app cannot read fails at exec time. This hook rewrites the\n"
        "# archives apt is about to hand to dpkg — the list dpkg itself receives on\n"
        "# its command line — so nothing is ever installed in a broken state and\n"
        "# `pkg install` needs no extra step.\n"
        "#\n"
        "# `DPkg::Pre-Install-Pkgs` and not `DPkg::Pre-Invoke`: a Pre-Invoke hook can\n"
        "# only see apt's archive cache, which is not `$PREFIX/var/cache/apt` —\n"
        "# Termux's apt has `/data/data/" + APP_ID + "/cache/apt` compiled in — and\n"
        "# rewriting a cached archive changes its size, which is the check apt uses\n"
        "# to decide whether the file it has is the file the index describes, so it\n"
        "# re-downloaded the original over the rewritten copy.\n"
        "#\n"
        "# The rewrite is not length-preserving: the tar stream is decompressed to be\n"
        "# edited and re-compressed afterwards, so the archive changes size. That is\n"
        "# harmless here, where the file is consumed once by the dpkg run this hook\n"
        "# was called for. The *payload* is length-preserving — every ELF keeps its\n"
        "# byte offsets, which is the whole reason the application id is ten bytes.\n"
        "\n"
        "DPkg::Pre-Install-Pkgs {\n"
        "  " + hook + ";\n"
        "};\n",
        encoding="utf-8",
        newline="\n",
    )
    log("wired the relocator into apt (DPkg::Pre-Install-Pkgs)")


def bootstrap_dpkg_wrapper() -> tuple[dict[str, tuple[bytes, int]], dict[str, str]]:
    """
    The archive edits that put a `dpkg` wrapper into the bootstrap.

    The bootstrap is the one part of the image that is *not* extracted into the
    overlay — it is patched member-wise and shipped as an opaque archive — so the
    wrapper has to be injected here rather than written to a directory. Returns
    the `extra_members` and `replaces_members` maps `patch_archive` takes.

    The real dpkg is renamed to `bin/dpkg.real` and keeps the mode it shipped
    with; the wrapper takes its place and is executable.
    """
    source = REPO_ROOT / "tools" / "pikit-dpkg.sh"
    if not source.is_file():
        raise SystemExit(f"missing {source}; it is part of the build, not generated")

    return (
        {"bin/dpkg": (source.read_bytes(), 0o755)},
        {"bin/dpkg": "bin/dpkg.real"},
    )


def verify_relocator(content_root: Path) -> None:
    """
    Runs the packed relocator's own `--selfcheck`, and fails the build if it fails.

    The relocator is the one file in the image that has to name the upstream
    application id, so it is excluded from the prefix rewrite, and that exclusion
    was missing once. What happened then is the reason this function exists: the
    build rewrote `OLD_ID` into this app's id, the relocator compared every
    archive against its own replacement, found zero occurrences, reported success,
    and every package installed from the Termux repository failed to unpack with
    `unable to stat './data/data/com.termux'`. Nothing else in this build could
    see it — the archives were valid, the counts were zero, and the image passed
    `verify-runtime-image.py`, which only asks whether any member still names the
    upstream id. Running the packed file is the check that fails.

    It runs on the *patched* content tree, not on `tools/pikit-relocate.js`, so
    it covers the copy that ships.
    """
    script = content_root / "libexec" / "pikit" / "relocate.js"
    if not script.is_file():
        raise SystemExit(f"the relocator is missing from the content layer: {script}")
    node = shutil.which("node")
    if node is None:
        raise SystemExit(
            "node is required to verify the packed relocator, and it is not on PATH.\n"
            "It is already required to vendor pi, so a build host that can run this "
            "script at all has it."
        )
    completed = subprocess.run(
        [node, str(script), "--selfcheck"],
        capture_output=True,
        text=True,
    )
    if completed.returncode != 0:
        raise SystemExit(
            "the packed relocator failed its self-check, so no package would be "
            "relocated:\n  " + (completed.stdout + completed.stderr).strip()
        )
    log("  relocator self-check: " + completed.stdout.strip())


def install_permissions_extension(overlay_root: Path) -> None:
    """
    Installs the extension that decides what the agent's tool calls may do.

    Pi has no permission system by design — "no permission popups", as its own
    documentation puts it — and the app launches it with `--approve`. Combined
    with `MANAGE_EXTERNAL_STORAGE`, that means a `bash` tool call reaches every
    file on the device with nothing in the way.

    The extension supplies the three tiers instead: `read-only` refuses every
    change, `workspace-write` allows writes inside the workspace and the
    shared-storage folders the user granted, and `full-access` refuses nothing.
    The tier is read from a file the app rewrites, on every `tool_call`, so the
    composer's control takes effect on the next call rather than at the next pi
    restart. The refusal explains itself to the model, so the agent reports what
    happened instead of retrying blindly.

    It is shipped inside `$PREFIX` and copied into `$HOME/.pi/agent/extensions`
    by the on-device installer, which is where pi auto-discovers global
    extensions and which survives a runtime reinstall.
    """
    source = REPO_ROOT / "tools" / "pikit-permissions.ts"
    if not source.is_file():
        raise SystemExit(f"missing {source}; it is part of the build, not generated")

    # The prefix rewrite has nothing to do to this file — it names this app's own
    # paths and never the upstream id — but it is listed in
    # `prefix_patch.NEVER_REWRITE` like every other file the build writes itself,
    # so the rewrite cannot reach it if that ever stops being true.
    # `BootstrapInstaller.prepareHome` copies it into `$HOME/.pi/agent/extensions`,
    # which is where pi auto-discovers global extensions and which survives a
    # runtime reinstall.
    destination = overlay_root / "share" / "pikit" / "pikit-permissions.ts"
    destination.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(source, destination)
    log("staged the permission extension (share/pikit)")

    install_storage_self_test(overlay_root)


def install_chat_prompt_extension(overlay_root: Path) -> None:
    """
    Installs the extension that makes chat mode's system prompt exact.

    pi appends a `<cwd>` block to every `--system-prompt` document, and an empty
    document makes it fall back to the coding-assistant preamble. Chat mode's
    promise is the reader's document and nothing else, including no document at
    all, so this extension overrides the whole prompt in `before_agent_start`.
    It stays inert unless `PIKIT_CHAT_PROMPT_FILE` is set, which only a chat launch
    does.

    It lives in the content layer rather than in `$HOME` because it is part of the
    app's launch behaviour, not a user resource: an app update replaces it with the
    APK that knows how to pass `--extension`, and a hand-run `pi` never sees it
    unless someone names the file.
    """
    source = REPO_ROOT / "tools" / "pikit-chat-prompt.ts"
    if not source.is_file():
        raise SystemExit(f"missing {source}; it is part of the build, not generated")

    destination = overlay_root / "share" / "pikit" / "pikit-chat-prompt.ts"
    destination.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(source, destination)
    log("staged the chat-prompt extension (share/pikit)")


def install_storage_self_test(overlay_root: Path) -> None:
    """
    Installs the storage self-test, so a user can check this themselves.

    It answers the two questions that cannot be settled by reading a flag: can the
    environment actually read and write the folders that were granted, and does
    the delete guard really leave a symlink's target alone. Both are measured
    rather than asserted, and both have been wrong in this project before — the
    permission flag said "granted" while the mount disagreed, and a `file://`
    install path bypassed the relocation entirely.

    Shipped in `$PREFIX/share/pikit` next to the guard, and also placed as
    `bin/pikit-storage-check` so it can be run from the terminal by name.
    """
    source = REPO_ROOT / "tools" / "storage-self-test.sh"
    if not source.is_file():
        raise SystemExit(f"missing {source}; it is part of the build, not generated")

    staged = overlay_root / "share" / "pikit" / source.name
    staged.parent.mkdir(parents=True, exist_ok=True)
    # Written with Unix line endings. Its shebang already names this app — the
    # script is one of the build's own files, listed in `prefix_patch.NEVER_REWRITE`
    # so the rewrite cannot reach it — and it reads `$PREFIX` from the environment
    # for everything else.
    text = source.read_text(encoding="utf-8").replace("\r\n", "\n")
    staged.write_text(text, encoding="utf-8", newline="\n")

    bin_dir = overlay_root / "bin"
    bin_dir.mkdir(parents=True, exist_ok=True)
    write_executable(
        bin_dir / "pikit-storage-check",
        "#!/data/data/{}/files/usr/bin/sh\n"
        "# Runs the storage self-test. See Settings -> Updates & repair.\n"
        "exec \"$PREFIX/bin/sh\" \"$PREFIX/share/pikit/{}\" \"$@\"\n".format(
            APP_ID, source.name
        ),
    )
    log("installed the storage self-test (bin/pikit-storage-check)")


def install_settings_command(overlay_root: Path) -> None:
    """
    Installs `pikit-settings`, the in-app agent's way to change a setting the user
    explicitly asked it to change, and to read the derived snapshot of the ones it
    may touch.

    The script lives in `share/pikit` (inside the content layer, so an app update
    replaces it with the APK that knows its vocabulary) and is reachable as
    `bin/pikit-settings` so both the agent's shell and a terminal can run it by name.
    It broadcasts to the app's non-exported `SettingsReceiver`; the receiver and
    `SettingsCommand` hold the allow-list. Documented by the bundled `pikit-doc`
    skill's `references/settings.md`.
    """
    source = REPO_ROOT / "tools" / "pikit-settings.sh"
    if not source.is_file():
        raise SystemExit(f"missing {source}; it is part of the build, not generated")

    staged = overlay_root / "share" / "pikit" / source.name
    staged.parent.mkdir(parents=True, exist_ok=True)
    # Written with Unix line endings. Its shebang already names this app — the
    # script is listed in `prefix_patch.NEVER_REWRITE`, like the storage self-test,
    # so the rewrite cannot touch the literal action and component names it sends.
    text = source.read_text(encoding="utf-8").replace("\r\n", "\n")
    staged.write_text(text, encoding="utf-8", newline="\n")

    bin_dir = overlay_root / "bin"
    bin_dir.mkdir(parents=True, exist_ok=True)
    write_executable(
        bin_dir / "pikit-settings",
        "#!/data/data/{}/files/usr/bin/sh\n"
        "# Reads and changes PiKit's own settings. See pikit-doc -> settings.md.\n"
        "exec \"$PREFIX/bin/sh\" \"$PREFIX/share/pikit/{}\" \"$@\"\n".format(
            APP_ID, source.name
        ),
    )
    log("installed the settings command (bin/pikit-settings)")



def under_content(relative: str) -> bool:
    """True when a prefix-relative path belongs to the content layer."""
    return any(relative == root or relative.startswith(root + "/") for root in CONTENT_PATHS)


def split_content_layer(overlay_root: Path, content_root: Path) -> None:
    """
    Moves [CONTENT_PATHS] out of the seed tree into the content tree.

    Roots, not individual files: the installer replaces a root wholesale, so a
    file a new pi version drops cannot survive the update inside an old
    directory. Two properties are checked here rather than assumed, because
    both fail only on the device, where the mistake cannot be seen: a declared
    root that is not in the tree (the swap would find nothing to move in), and
    roots that nest (the installer would delete the inner root along with the
    outer one's old copy).

    The manifest travels inside the archive ([CONTENT_PATHS_ENTRY]), so the
    installer swaps by what the build says it owns rather than by a list that
    could drift in the app.
    """
    roots = sorted(CONTENT_PATHS)
    for earlier, later in zip(roots, roots[1:]):
        if later.startswith(earlier + "/"):
            raise SystemExit(f"content roots nest: {earlier} contains {later}")

    content_root.mkdir(parents=True, exist_ok=True)
    for relative in roots:
        source = overlay_root / relative
        if not source.exists():
            raise SystemExit(f"content root {relative} is not in the tree")
        destination = content_root / relative
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.move(str(source), str(destination))

    (content_root / CONTENT_PATHS_ENTRY).write_text(
        "# The paths this archive owns and the installer replaces, one per line,\n"
        "# relative to $PREFIX. Generated by tools/build-runtime-image.py from\n"
        "# its CONTENT_PATHS.\n"
        + "".join(f"{name}\n" for name in roots),
        encoding="utf-8",
        newline="\n",
    )
    log(f"split {len(roots)} content root(s) into the content layer")


def write_symlinks_txt(root: Path, symlinks: list[tuple[str, str]]) -> None:
    """
    Writes the `target←path` side-car the on-device installer reads.

    The separator is U+2190 LEFT ARROW. Paths are prefix-relative.
    """
    lines: list[str] = []
    seen: set[str] = set()
    for target, relative in symlinks:
        if relative in seen:
            continue
        seen.add(relative)
        lines.append(f"{target}\u2190./{relative}")
    (root / "SYMLINKS.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
    log(f"recorded {len(lines)} symlinks")


#: The timestamp every zip member carries.
#:
#: The archives have to be reproducible: the revision digests cover their
#: *bytes*, so a rebuild that changed nothing must not move a stamp and make
#: every device re-extract the seed. `zipfile` defaults each member's date to
#: the file's mtime, which is the moment of extraction and different on every
#: build — measured as two consecutive builds whose seed digest moved while
#: nothing in the seed had changed. `prefix_patch` already fixes its own
#: members' dates for the same reason.
ZIP_DATE_TIME = (1980, 1, 1, 0, 0, 0)


def write_zip(root: Path, destination: Path) -> None:
    destination.parent.mkdir(parents=True, exist_ok=True)
    # Level 9 instead of 6: over the three archives of one ABI it measures a
    # further 0.52 MB smaller, for ~28 s of build CPU that runs only when the
    # image is rebuilt. The archive ships uncompressed in the APK, so every byte
    # here is a byte there.
    with zipfile.ZipFile(destination, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for path in sorted(root.rglob("*")):
            relative = path.relative_to(root).as_posix()
            if path.is_dir():
                # Record empty directories so `tmp/` survives the round trip.
                if not any(path.iterdir()):
                    info = zipfile.ZipInfo(relative + "/", date_time=ZIP_DATE_TIME)
                    info.external_attr = (0o40755 << 16) | 0x10
                    archive.writestr(info, b"", compress_type=zipfile.ZIP_STORED)
                continue
            # Store already-compressed payloads rather than recompressing them.
            # `.wasm` is not one: it is raw bytecode that zlib compresses from
            # 2.90 MB to 1.12 MB across the three bundled files.
            compression = (
                zipfile.ZIP_STORED
                if path.suffix in {".gz", ".xz", ".bz2", ".zst", ".zip", ".png"}
                else zipfile.ZIP_DEFLATED
            )
            # A dangling symlink has nothing to store and `os.stat` raises on one.
            # The image's real links are recorded in SYMLINKS.txt and recreated by
            # the installer; a link this walk cannot follow is one the image does
            # not need (npm's `.bin` shims, left behind by copy_hoisted_dependencies).
            if path.is_symlink() and not path.exists():
                continue
            info = zipfile.ZipInfo(relative, date_time=ZIP_DATE_TIME)
            info.external_attr = 0o644 << 16
            archive.writestr(info, path.read_bytes(), compress_type=compression, compresslevel=9)


def drop_shadowed_members(bootstrap_zip: Path, overlay_root: Path) -> int:
    """
    Drops bootstrap.zip members whose same-named overlay file is byte-identical.

    The installer extracts the seed archives sorted — bootstrap.zip, then
    overlay.zip — and `extractArchive` truncates and rewrites every target, so a
    file the overlay re-ships is the copy that survives. When the bootstrap's
    own copy is byte-for-byte the same (591 files: the newer zlib, openssl,
    pcre2, libffi packages also ship headers and docs the bootstrap carries
    unchanged) the bootstrap copy is dead weight: 8.3 MB compressed on x64 and
    9.1 MB on arm64, about 8% of the APK. Only a same-path byte-equal regular
    file goes; the seven same-name members that differ (the two dpkg ledgers,
    their md5sums, SYMLINKS.txt) and every name absent from the overlay stay.
    """
    with zipfile.ZipFile(bootstrap_zip) as archive:
        infos = archive.infolist()
        kept: list[tuple[zipfile.ZipInfo, bytes | None]] = []
        dropped = 0
        for info in infos:
            if info.is_dir():
                kept.append((info, None))
                continue
            counterpart = overlay_root / info.filename
            if counterpart.is_file() and not counterpart.is_symlink():
                if archive.read(info) == counterpart.read_bytes():
                    dropped += 1
                    continue
            kept.append((info, archive.read(info)))

    if not dropped:
        return 0
    temporary = bootstrap_zip.with_name(bootstrap_zip.name + ".tmp")
    with zipfile.ZipFile(temporary, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as rebuilt:
        for info, data in kept:
            if data is None:
                rebuilt.writestr(info, b"")
            else:
                rebuilt.writestr(info, data, compresslevel=9)
    os.replace(temporary, bootstrap_zip)
    return dropped


def compute_seed_revision(arch: str, resolved: list[DebianPackage]) -> str:
    """
    A stable fingerprint of the seed layer's *shape*, for the device's install stamp.

    What it covers, and why each piece is here: the architecture, the bootstrap
    the environment is built on ([BOOTSTRAP_TAG]), the *names* of the packages
    the seed carries, and the three files whose content decides what the seed's
    bytes are — the `dpkg` wrapper injected into the bootstrap, the prefix
    rewriter, and this builder. A change to any of those makes an installed
    environment the wrong environment.

    What it deliberately does **not** cover: the packages' versions, and the
    archives' bytes. The seed evolves through `pkg upgrade` — that is the whole
    update model — and the Termux repository moves ahead of whatever this image
    pinned within weeks. A cold build resolves the *current* apt index, so
    digesting versions or bytes made every release look like a different seed
    and re-extracted a few hundred megabytes on every device, to hand over
    versions `pkg upgrade` fetches anyway. The gap between what a device has and
    what the image ships is not an error: it is what the settings page reports
    as packages with updates available (ARCHITECTURE §3).

    Which is also why the product pins live in `tools/image-versions.json`
    instead of in this file: a pi bump is a content-layer change, and it must
    not move this stamp.
    """
    digest = hashlib.sha256()
    digest.update(arch.encode())
    digest.update(BOOTSTRAP_TAG.encode())
    for name in sorted({package.name for package in resolved}):
        digest.update(f"{name};".encode())
    for source in (
        REPO_ROOT / "tools" / "pikit-dpkg.sh",
        REPO_ROOT / "tools" / "prefix_patch.py",
        REPO_ROOT / "tools" / "build-runtime-image.py",
    ):
        if source.is_file():
            digest.update(source.name.encode())
            digest.update(hashlib.sha256(source.read_bytes()).digest())
    return f"{arch}-{digest.hexdigest()[:16]}"


def compute_content_revision(arch: str, assets_dir: Path, pi_version: str) -> str:
    """
    A stable fingerprint of the content layer — pi, the extension, the guard.

    Moves whenever anything under [CONTENT_PATHS] moves, which the archive's
    content hash covers completely; the pinned versions are named as well so
    the digest records *what* it is as well as *which bytes*. Unlike the seed
    (see [compute_seed_revision]), the bytes are safe to hash here: this layer
    carries no apt packages, so a repository that moved cannot change it under
    the build. A device comparing this stamp replaces the content paths in
    place and leaves every installed package alone — the update an app release
    actually needs.
    """
    digest = hashlib.sha256()
    digest.update(arch.encode())
    # The pinned releases, not "latest": the pins are what make two builds of
    # one commit the same image. The digest used to take the literal string
    # "latest" when no version was pinned, which meant bumping pi moved the
    # *archives* and so the digest — but only because npm had downloaded
    # something new, which is the accident this pin removes.
    digest.update(pi_version.encode())
    digest.update(WEB_EXTENSION_VERSION.encode())
    digest.update(DOC_SKILL_VERSION.encode())
    path = assets_dir / CONTENT_ARCHIVE
    if path.is_file():
        digest.update(CONTENT_ARCHIVE.encode())
        digest.update(sha256_of(path).encode())
    return f"{arch}-{digest.hexdigest()[:16]}"


# --------------------------------------------------------------------------- #
# Entry point
# --------------------------------------------------------------------------- #


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--arch", choices=sorted(ARCHES), help="Termux architecture")
    parser.add_argument("--flavor", help="Gradle product flavour (arm64, x64)")
    parser.add_argument(
        "--pi-version",
        default=None,
        help=f"Vendor this pi release instead of the pinned {PI_VERSION}",
    )
    parser.add_argument("--all", action="store_true", help="Build every architecture")
    parser.add_argument("--keep-staging", action="store_true")
    args = parser.parse_args()

    if args.all:
        for arch, info in ARCHES.items():
            build_for(arch, info["flavor"], args.pi_version, args.keep_staging)
        return 0

    if not args.arch:
        parser.error("--arch is required unless --all is given")
    flavor = args.flavor or ARCHES[args.arch]["flavor"]
    build_for(args.arch, flavor, args.pi_version, args.keep_staging)
    return 0


if __name__ == "__main__":
    sys.exit(main())
