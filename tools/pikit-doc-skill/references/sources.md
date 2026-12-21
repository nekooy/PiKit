# Information sources, and the version this manual describes

This manual is a snapshot, not a live feed. It was written for one build and
travels inside that build's runtime image.

## This snapshot

| Fact | Value | Where to read it live |
|---|---|---|
| PiKit application | **0.8.10**, versionCode 33 | `Settings → About PiKit → Application`; source `gradle.properties` (`pikit.versionName`, `pikit.versionCode`) |
| Bundled pi | **1.10.0** | `Settings → About PiKit → Bundled pi`; `Settings → Maintenance & repair → Installed version`; `$PREFIX/lib/node_modules/@earendil-works/pi-coding-agent/package.json` |
| Bootstrap tag | `bootstrap-2026.12.20-r1+apt.android-7` | `app/src/<flavor>/assets/runtime/<abi>/build-metadata.json`; source `tools/build-runtime-image.py` |
| Repository (updates) | `nekooy/PiKit` | `gradle.properties` `pikit.repository`; About → Check for updates |
| Snapshot date | 2026-12-22 | this file's frontmatter metadata |
| Skill version | 1.0.0 | `build-metadata.json` → `doc_skill`; `$PREFIX/.../pikit-web/package.json` |

The source pins are `tools/image-versions.json` (`pi`) and
`gradle.properties` (the app). The actual app version may have moved since the
snapshot: the live value on the device always wins. If the numbers disagree,
answer for the device and say the manual is older; suggest a PiKit update.

## Where the facts came from

- **The app's own strings and screens**: the app's `locales` package (`app/src/main/java/…/locales/`)
  (English / 中文 / 日本語; English labels are quoted here).
- **Architecture chapters** under `docs/architecture/` — each carries the
  measurement that settled a design (e.g. `03-what-is-baked-in.md`,
  `14-permissions.md`, `17-work-and-chat.md`). `docs/ARCHITECTURE.md` resolves
  every § number; `docs/README.md` indexes all documents.
- **`AGENTS.md`** — commands, hard constraints and change conventions for the
  repository; **`docs/BUILDING.md`** — prerequisites and the build.
- **The code** is the final authority for a source checkout: read the owning
  chapter, then the call sites and tests around the change.

## How to check a fact on the phone

- `Settings → About PiKit` → Application, Package (`pi.kit.mob`), Bundled pi,
  Bundled tools.
- `Settings → Maintenance & repair` → Installed version, Packages ledger.
- In the terminal: `node --version`, `npm --version`, `pi --version`,
  `rg --version`, `fd --version`, `echo $PREFIX`, `echo $HOME`.
- The bundled pi's own documentation ships in the image at
  `$PREFIX/lib/node_modules/@earendil-works/pi-coding-agent/docs/` (30 chapters
  plus `docs.json`); `README.md` and `CHANGELOG.md` are intentionally not
  shipped. Read them for pi behaviour (providers, models, settings, skills,
  extensions, RPC).
- This skill lives at
  `$PREFIX/lib/node_modules/pikit-extensions/node_modules/pikit-web/skills/pikit-doc/SKILL.md`;
  its references are the files beside it.

## When this manual and the app disagree

Prefer the installed app for what its UI does and what its version is; prefer
the source checkout (same commit) for how the code is written. A stale
sentence in this skill is a bug to report against `tools/pikit-doc-skill` — not
something to reconcile by guessing. Do not state a setting, path or command
this manual cannot support.
