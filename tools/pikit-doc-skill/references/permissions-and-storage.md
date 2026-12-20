# Permissions, the workspace boundary, and shared storage

PiKit has three permission tiers instead of a single on/off switch. They are
chosen in the composer, beside the send button, and they are enforced on every
tool call by a pi extension (`share/pikit/pikit-permissions.ts`, installed as
`$HOME/.pi/agent/extensions/pikit-permissions.ts`). pi itself has no permission
system; the extension's `tool_call` hook is the only place a call can be refused.

## The three tiers

| Tier | Reads | Writes |
|---|---|---|
| **Read only** (`read-only`) | anywhere | nothing: `write`/`edit` refused, and `bash` only for a curated list of inspection commands |
| **Workspace write** (`workspace-write`, the default) | anywhere | only inside the workspace this conversation runs in |
| **Full access** (`full-access`) | anywhere | anywhere the app itself may write |

The composer's permission control is a 40 dp button whose mark is the tier: an
eye for read-only, a lock for workspace-write, an open lock (in the accent) for
full access. Tapping it opens a menu of the three with one sentence each.

- **Read only is a whitelist, not a blacklist.** It allows inspection commands
  (`cat`, `ls`, `rg`, `git log`, `git diff`, `sed` without `-i`, `find` without
  `-delete`/`-exec`, …) and refuses anything it does not recognise, including
  redirects to anything but `/dev/null`. A reader who wants to review code
  chooses this tier.
- **Workspace write** is the usual setting. Every tool call that carries a path
  (`write`, `edit`) is refused when its resolved path is outside the writable
  root; `bash` is split at the separators that are not inside quotes and each
  mutating segment is judged by the paths it names. `~`, `$HOME` and `$PREFIX`
  expand; a `~/storage` spelling is mapped to the `/sdcard` path it links to.
- **Full access** refuses nothing. It is the answer for `pkg install` (which
  writes `$PREFIX`, outside the workspace) and for an agent that must change
  files outside its workspace.

**The tier is a file, not an environment variable.** `$HOME/.pikit/permission.json`
holds `{"mode":"workspace-write"}` and the extension reads it **on every tool
call**. A change in the composer takes effect at the next call with no restart.
A missing or unreadable file means **workspace-write** — never “off”. The app
writes the file from its own preference on launch and on every change.

### What this is, and is not

The policy matches the path *text* of a command. A path built at runtime, or
hidden in base64, is not caught. It is a rule the agent is held to, not a
sandbox: say “checked on every tool call”, never “prevented”. There is no root,
no sudo and no `perl` in the bundled environment. Reads are free in every tier.

Under the default workspace, `$HOME/.pikit`, `$HOME/.pi/agent` (credentials,
settings, sessions) and `$PREFIX` are outside the workspace, so a middle-tier
agent cannot rewrite the file that judges it or pi's own configuration. The
boundary follows the workspace you choose: any directory may be a workspace,
including `$HOME` or `$HOME/.pi` — but starting a conversation there makes
pi's own state writable in the middle tier. Say so rather than doing it by
accident. There is no per-folder grant list any more; a folder becomes writable
by *being* the conversation's workspace.

## Workspaces

The workspace is the directory pi is spawned in: it is `pwd`, the base every
relative path resolves against, and the write boundary. It belongs to the
**conversation**, not the app. The built-in workspace is `$HOME/workspace`
(created on install) and cannot be removed.

- The composer's first chip shows the workspace's folder name; its menu ticks
  this conversation's and ends with **Add a workspace →** the folder picker.
  The picker has a path field, shortcuts for **Home** and **Phone storage**,
  a parent row all the way to `/`, and a row per directory (with **New** to
  create one). A folder the process cannot list says so and offers Android's
  “all files access” page.
- **Default workspace** in `Settings → Agent settings → Work mode` decides
  where a *new* work conversation starts. A saved conversation keeps the
  workspace recorded in its first line (`cwd`); a conversation opened from
  another workspace binds to that file.
- Switching workspace restarts the agent in the chosen directory (it asks
  first if an answer is streaming). A conversation is remembered with its
  workspace; the drawer groups work conversations by it. Chat mode has no
  workspace — its history is grouped by time.
- A workspace that arrived from outside the app is adopted: a `pi` run by hand
  in the terminal records its `cwd` in the session and the drawer then lists
  that directory as a workspace.
- A workspace **outside `$HOME`** (e.g. `/sdcard/Dev`) is legal but not carried
  by a backup: only workspaces under `$HOME` have a relative path in the
  archive. Files there stay on the phone only. A workspace that is `$HOME`
  itself travels as `home/…`, with its app-owned parts withheld.

## Shared storage

Android's “all files access” (`MANAGE_EXTERNAL_STORAGE`) is what lets the app
read the phone's user files at all. The first-launch storage prompt asks for
it; declining is fine. With the grant, the app keeps one convenience link:

`$HOME/storage/shared` → `/storage/emulated/0` (the whole phone storage:
`Download`, `DCIM`, `Documents`, `Pictures`, …)

That link is a convenience, not a permission: a write through it is judged by
the tier and `pwd` like any other path, so a read is free and a write needs a
workspace that contains the target. `/sdcard` is the real path of the same
storage. Without the grant the link is removed; the app's other storage stays
private. There are no per-folder storage grants any more. The one shared-storage
link exists only while the grant holds and is recreated before a restore moves
workspace files.

“Allow file access” on an unreadable folder opens the system page for all files
access. `appops set --uid pi.kit.mob MANAGE_EXTERNAL_STORAGE deny` is the shell
way to revoke it for a test; a plain `appops set` (without `--uid`) leaves the
uid mode allowed.

## Deleting things and the delete guard

All of the app's own recursive deletes go through `env/SafeDelete.kt` (never
`File.deleteRecursively`); it refuses any path outside the app's private data
directory and removes symlinks by path, not by following them. This is the app
refusing to hurt the phone, not the agent's tier.

For the agent: inside the workspace a recursive delete is fine at any depth
(`rm -rf build`, `find . -name '*.tmp' -delete`). Outside it, `workspace-write`
refuses the command as a write outside the workspace — ask the reader or start
a conversation in that folder. Under read-only every mutating command is
refused. `$PREFIX/tmp` is cleared when the environment is replaced; packages
you install are a change to the reader's system and should be announced.

## Check storage

`Settings → Maintenance & repair → Check storage` runs the shipped
`pikit-storage-check` script (also on `PATH`) with the environment the terminal
and agent get. It reports: running uid and groups; whether the runtime is
intact; the link farm with a real read and write probe per link; the delete
guard (by building the symlink shape that used to destroy data and proving a
sentinel survives); and the relocator's boundary. A destructive control in the
test proves the experiment measures the hazard rather than passing by
construction. The output ends with `N passed, M failed`; a fresh install with no
grant reports all passed.
