# Terminal: the bundled environment, shells and packages

The Terminal page is a real PTY terminal running inside PiKit's Termux-based
environment. There is no separate Termux app and no Linux system to install:
`$PREFIX` is `/data/data/pi.kit.mob/files/usr`, `$HOME` is
`/data/data/pi.kit.mob/files/home`, and both are the app's private files.

## Shells

- A terminal shell opens in the **workspace of the conversation** you came
  from. Opening the terminal from another workspace opens that workspace's own
  shell instead of moving a running one. The Files page opens in the same
  directory; `$HOME` is one step up.
- Shells belong to the app process: leaving the page does not stop them (a
  `pkg upgrade` or a long build keeps running). A shell's scrollback dies with
  the shell; if Android kills the app process, its terminal shells go too and
  the next page starts a fresh one.
- The toolbar has new terminal, switch terminal (a floating list) and close all
  terminals. The roster is never empty: closing the last shell opens a
  replacement. Closing the shell on screen moves to the session that took its
  row; closing another leaves the page where it was.

## The key bar

The bar above the keyboard is one scrolling row of keys and three round
buttons, on the terminal's own dark surface:

- Keys: **Scroll** (follow-the-output toggle), **↑ ↓ ← →**, **ESC**. The row
  scrolls; each key is as wide as its label. Longer key sets from a full
  keyboard are reachable through the send-text field.
- **Send text** (a text icon) opens a field and sends exactly what is typed
  to the terminal, **without** a carriage return — so `git commit -m` text can
  be written before it is run.
- **The app's own keyboard** (laptop icon) raises a panel of keys: digits,
  punctuation and letters, plus `Esc`, arrows, `Space`, and the Ctrl/Alt/Shift
  latches (a latch stays down for one key). It is not an IME; every tap is a
  byte sequence to the pty. While it is up the phone's IME is put away.
- **The keyboard button** (⌨) raises or lowers the phone's IME on the spot.

## What the banner prints

A shell opens with PiKit's short banner (instead of Termux's welcome page):

```
pkg install <name>    install a package
pkg search <query>    search for one
pkg upgrade           upgrade everything
termux-change-repo    switch mirrors
termux-setup-storage  link ~/storage
ls ~/storage          the phone's storage
pi                    the agent's interface
```

`/sdcard` is the phone's real storage: this shell reads and writes it whenever
the app holds all-files access. `~/storage/shared` is the whole phone storage
as one link while that grant holds. The agent downloads packages, libraries
and files while it works; they stay in the app's own storage and can take a
lot of space — that is normal.

## Packages: `pkg` and `apt`

The bundled environment is the official Termux bootstrap plus the packages
`nodejs`, `npm`, `ripgrep`, `fd` and their dependencies. Node.js, npm, the pi
CLI, `rg` and `fd` are already installed — do not install them again. There is
no `sudo`, no root and no `perl`.

- `pkg install <name>`, `pkg search <query>`, `pkg upgrade` work. Packages are
  compiled against Termux's own upstream prefix; PiKit relocates them as they
  install, so nothing is left pointing at Termux. `apt` has a
  `DPkg::Pre-Install-Pkgs` hook plus a `dpkg` wrapper that rewrite the archives
  before dpkg unpacks them (both, because a `file://` archive bypasses the
  cache scan).
- Installing a package writes `$PREFIX`, **outside the workspace**, so
  `workspace-write` refuses `pkg install`. Ask the reader to switch to
  `full-access` when a package is genuinely needed (or the composer's
  permission control). A project-local `npm install` (without `-g`) is inside
  the workspace and fine.
- The packages the reader installed with `pkg install` are recorded before a
  runtime update and restored afterwards: `Settings → Maintenance & repair →
  Packages` shows the count and the **Update packages** / **Restore packages**
  runs. If a package arrived another way and still points at Termux, the
  **Package relocation → Repair** row walks and relocates it. A file that is
  not a registered package is not covered.
- **Mirrors.** The bootstrap's default source is the Cloudflare-cached Termux
  repository. The first time the terminal page opens, `PiKit` races the mirrors
  the bundled termux-tools lists (about 70 in roughly 15 s), pins the fastest
  three as a weighted group, and records the success in
  `$HOME/.pikit/package-mirror`; a failure is retried after six hours. A
  mirror the reader chose with `termux-change-repo` is never touched.
- `termux-setup-storage` creates the same `~/storage` link as the app does. The
  app's own link is `~/storage/shared` only; a link the app did not create is
  swept back to its one link, so do not build a link farm there.
- `pikit-storage-check` (also **Check storage** in Maintenance) runs the
  storage self-test: uid and groups, runtime intact, per-link read and write
  probes, the delete guard, and the relocator boundary.
- `pikit-settings list|get|set` reads and changes the app settings listed in
  `settings.md` through the running app, e.g. `pikit-settings get theme` or
  `pikit-settings set theme dark`; it is how the agent changes a setting the
  user explicitly asked for, and it is refused in `read-only` mode.

## `pi` in the terminal

`pi` on `PATH` is PiKit's own wrapper around the bundled CLI — the same pi the
app runs, in the same `$HOME/.pi/agent` directory and with the same settings
(`settings.json`, `models.json`, the `pikit-permissions.ts` extension, AGENTS.md
and `pikit-doc` skill). Run it from a directory to work there; a session it
writes has the `cwd` in its first line, so the drawer learns that workspace.
`pi /login` is the supported way to log a subscription provider in. The app
also writes `defaultProvider` / `defaultModel` into `settings.json`, so a bare
`pi` answers with the active profile; a pi started by hand gets no `--provider`
or `--model` flags and reads those defaults.

Do not run `npm install -g @earendil-works/pi-coding-agent` or `pi update` to
move pi: the bundled pi is an input of the runtime image, updated only by a
PiKit release. An in-place reinstall once left a broken tree with no `jiti`
and no agent would start. `Settings → Maintenance & repair → Installed
version` reads the pinned version; `About PiKit → Bundled pi` is the same fact.

Terminal config reads and writes: `$HOME/.pi/agent/settings.json` (pi's own),
`models.json`, `auth.json`, `AGENTS.md`. `Settings` writes `models.json` and
`settings.json` on every launch — hand-edit with that in mind; the app merges
its own entries rather than truncating the file. `pi` launched by hand also
inherits the permission tier from `$HOME/.pikit/permission.json`; its cwd is
what it was started in.
