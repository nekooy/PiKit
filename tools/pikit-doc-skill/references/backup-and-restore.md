# Backup and restore

**Settings → Backup & restore** writes a selection of the app's data to one
`.zip` (through Android's system file picker, so it needs no storage permission)
and puts it back later. It is the thing that survives a reinstall: an app update
keeps the app's data; an uninstall deletes it.

## The five categories

The page offers five switches in two groups:

| Group | Category | What travels |
|---|---|---|
| The app and the agent | **App settings** | preferences: theme, accent, language, text size, launcher icon, avatars, default workspace, chat prompt template, permission tier, agent mode, a new chat's web-access default, thinking levels; also the two `AGENTS` halves and the chat presets |
| The app and the agent | **Models, keys and pi's config** | `files/pikit-config.json` (profiles, keys, active profile); pi's `$HOME/.pi/agent` tree — `models.json`, `settings.json`, any extension you installed — and the web config `$HOME/.pikit/web.json` |
| Your content | **Conversations** | every `files/pi-sessions/*.jsonl`, pins, per-conversation mode and web answer, and `files/attachments` (the copies the messages name) |
| Your content | **Workspace files** | `$HOME/workspace` and every added workspace under `$HOME`; `$HOME` itself if added. A workspace outside `$HOME` cannot travel (no relative path is safe to write) |
| Your content | **Exported HTML** | `$HOME/export` |

The default selection is **App settings + Models, keys and pi's config +
Conversations** — the three things a reinstall cannot get back by itself. The
other two are off by default because they can be enormous.

**Include API keys** is a property of the archive, not a sixth category.
Off strips keys from the archive's JSON (a key named `apiKey`/`apiToken` or
ending in `ApiKey`/`ApiToken` is blanked, arrays included); a `$NAME`
environment reference is kept because it is not a secret. The archive manifest
records whether keys were included, so whoever receives it can tell. With keys
off, restore still restores the profiles and settings but not the secrets.
`android:allowBackup="false"` keeps the app's data out of Android's cloud
backup; this archive is the only channel.

## What is never in an archive

The runtime (`usr/` and its stamps), pi's catalogue cache (`models-store.json`),
the composed `AGENTS.md`, the runtime-installed extension copies
(`extensions/pikit-permissions.ts`), `$HOME/.pikit/permission.json`, the
rendered chat prompt, the storage links, terminal scrollback, the package
repair ledger, DNS pins and the chat-picture copies. They are derived or
rebuilt. The bundled `pikit-doc` skill is in `$PREFIX` in the runtime, not in
`$HOME`, so it is not in a backup either: it comes back from the APK.

You cannot get a restore to install an old permission policy: the two extension
files and the generated AGENTS.md are withheld by name in both directions, also
inside a workspace tree that is `$HOME` or `.pi`.

## How a restore behaves

1. Choose an archive. The app reads its manifest first: an unknown format is
   refused before anything is written. A review shows what the archive holds
   and whether it included API keys.
2. Everything selected is unpacked in full into a staging directory first (a
   truncated or hostile zip fails with the app untouched; zip-slip paths are
   refused). Then the chosen categories are applied.
3. **A restore is a merge, not a wipe.** An archive entry replaces the file of
   that name; a preference is applied key by key, so a key the archive lacks
   keeps its current value and everything else stays. Nothing is deleted.
4. **Every live agent is stopped first** (all conversations, not just the one
   on screen), and the current conversation restarts afterwards on the
   restored configuration. A running turn is not preserved.
5. Three derived things are rebuilt at the end: `AGENTS.md` is recomposed from
   the restored halves; `$HOME/.pikit/permission.json` is republished from the
   restored permission preference; the `$HOME/storage` links are recreated
   before workspace files move. All stores reload the restored files.

A workspace tree under `$HOME` travels as `workspaces/<relative path>/…`; the
built-in one is `workspace/…`; `$HOME` itself is `home/…` with the parts
another category owns withheld (`.pi`, `.pikit`, `.termux`, `storage`, the
built-in workspace and export). A folder that is also its own added workspace
keeps its `workspaces/…` name, not a duplicate. An added workspace list entry
travels in the settings document even if its folder lives outside `$HOME`: the
row reappears on another phone but its files do not.

## Related recovery paths

- **App update**: install over the old APK; data stays. The runtime content
  layer is replaced in place. Nothing needs restoring.
- **Rebuild the environment** (Maintenance & repair): unpack the runtime
  again; the packages you installed are captured and restored. Not a backup
  and not a restore — it touches `$PREFIX`, not `$HOME`.
- **Restore packages**: retries packages the last runtime update did not
  bring back; needs the network for any archive apt no longer caches.
