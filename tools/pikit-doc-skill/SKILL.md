---
name: pikit-doc
description: Use when the user asks about PiKit itself — what it is, how to use it, where a setting lives or asks to change one, what a permission tier allows, how the terminal, models, workspaces or chat mode work, how backup works, how to customise it, or how to change and build its source. This is PiKit's own documentation, shipped inside the Android app for offline reading on the phone.
license: GPL-3.0-or-later
compatibility: PiKit for Android 0.8.10 with bundled pi 1.10.0
metadata:
  pikit-version: "0.8.10"
  pi-version: "1.10.0"
  snapshot-date: "2026-12-22"
---

# PiKit documentation

PiKit is a self-contained Android coding agent: the pi coding agent runs on a phone
inside a Termux-based Linux environment, with Node.js, the pi CLI, `rg` and `fd` all
shipped inside the APK. This skill is the manual for the app and for its source tree.

Read this file first, then the reference named for the question. The references are
self-contained and live beside this file: take every `references/…` path relative to
this skill's directory, which pi reports when the skill is loaded. They need neither
the repository nor the network. Only the source-work guide names files a checkout
would have.

Loading this skill is documentation only. It grants no permission to change files,
settings or the device; do not change anything unless the user asked. Changing one of
the settings listed below with `pikit-settings`, only when the user explicitly asks
for that change, is the one exception; the page links below only navigate.

## Find facts in this order

1. **The running app.** `Settings → About PiKit` shows Application, Bundled pi and
   Bundled tools; `Settings → Maintenance & repair` shows the installed pi version.
   The screen the user is looking at is the authority on what its labels say. UI
   labels quoted in these references are the English catalog.
2. **These references.** The table below is the complete list — do not enumerate the
   skill directory. Each file states the question it answers and the facts as
   measured for this build.
3. **A source checkout, if the workspace has one.** Read its `AGENTS.md` in full
   (binding), then `docs/README.md`, `docs/ARCHITECTURE.md` and the owning
   `docs/architecture/` chapter before the code around a change. See
   `references/development.md`.

If two sources disagree, say which is which and answer for the installed version.
Never invent a setting, a file path or a command: say what remains unverified.

## What this snapshot is

This copy documents **PiKit 0.8.10** (versionCode 33) with **bundled pi 1.10.0** and
bootstrap tag `bootstrap-2026.12.20-r1+apt.android-7`. Snapshot date: 2026-12-22.
Those are build-time values; `Settings → About PiKit` and
`$PREFIX/lib/node_modules/@earendil-works/pi-coding-agent/package.json` hold the live
ones. `references/sources.md` says where each fact comes from and how to check it.

The two paths used throughout are `$PREFIX` = `/data/data/pi.kit.mob/files/usr`
(the bundled Linux environment) and `$HOME` = `/data/data/pi.kit.mob/files/home`.
The app's own data is `/data/data/pi.kit.mob/files`; the built-in workspace is
`$HOME/workspace`.

## Read next

| Question | Read |
|---|---|
| First run, the main screens, sending a message, slash commands, attachments | [references/getting-started.md](references/getting-started.md) |
| Every page in Settings, what each control does; changing a setting for the user and the `pikit://settings/...` links | [references/settings.md](references/settings.md) |
| Permission tiers, the workspace write boundary, shared storage, the delete guard | [references/permissions-and-storage.md](references/permissions-and-storage.md) |
| The terminal page: shells, key bar, `pkg`, `pi` in a terminal, the bundled environment | [references/terminal.md](references/terminal.md) |
| Model profiles and endpoints, thinking levels, model catalogue, workspaces | [references/models-and-workspaces.md](references/models-and-workspaces.md) |
| Work mode vs Chat mode: what chat removes, presets, the network-tools switch | [references/chat-mode.md](references/chat-mode.md) |
| Backup & restore: the five categories, API keys, what never travels, how a restore behaves | [references/backup-and-restore.md](references/backup-and-restore.md) |
| Customise PiKit without changing source: instructions, skills, extensions, presets, web access | [references/customize.md](references/customize.md) |
| Change PiKit's source, build it, run its checks, follow its hard constraints | [references/development.md](references/development.md) |
| Which version this is, where a fact came from, how to verify it on the phone | [references/sources.md](references/sources.md) |
| A problem: no model, a refusal, missing storage, a dead agent, stale docs | [references/troubleshooting.md](references/troubleshooting.md) |

## Changing a setting, or linking to the page

When the user **explicitly asks you to change a setting** — not merely where it
lives — change it yourself with the bundled `pikit-settings` command (work mode only):

- `pikit-settings get <name>` reads the current value; `pikit-settings set <name> <value>`
  changes it through the running app, so the screen updates immediately and the change
  survives a restart. Report the old value and the new one. Accepted names, values and
  their pages are the table in [references/settings.md](references/settings.md#changing-a-setting-for-the-user).
- A `read-only` permission tier refuses the command; say so and give the page link.
- When the user has to do a change by hand, or only asks where something is, answer
  with a **tappable Markdown link**, not only a verbal page path:
  `[Open Personalization](pikit://settings/personalization)`. The static routes are in
  the same reference; any other `pikit://settings/...` path opens the settings root.
  Only a real Markdown link is tappable — do not put the URL in backticks or bare text.
- Never edit preference files yourself, and never change the permission tier, API keys,
  model profiles or the chat prompt: `pikit-settings` does not accept them, and those
  are page-only changes. Point to the page with a link instead.

## Three facts people get wrong

- **Work and Chat are launch modes of one conversation, not two apps.** Chat is the
  clean conversation: at launch every ambient resource is switched off by flags
  (`--no-tools`, `--no-extensions`, `--no-skills`, `--no-prompt-templates`,
  `--no-context-files`, `--no-mcp`); its prompt is one preset document. Work mode
  is the full coding agent. This bundled `pikit-doc` skill is discovered by **work
  mode only**; `--no-skills` is what keeps it — and every other skill — out of
  chat. See `references/chat-mode.md`.
- **`workspace-write` is the default permission tier and the workspace is the write
  boundary.** Reads are free; writes outside the conversation's workspace are
  refused until the reader chooses `full-access` in the composer. The tier is read
  from `$HOME/.pikit/permission.json` on every tool call, so a change applies
  without a restart. See `references/permissions-and-storage.md`.
- **`$PREFIX` is replaced wholesale by app updates; `$HOME` survives.** Files the
  app ships (including this skill) live in the content layer and are re-created
  from `content.zip`; a reader's files, notes and edits belong under `$HOME`.
  Never teach a reader to edit a file under `$PREFIX` — the next content update
  discards it. See `references/customize.md` and `references/development.md`.
