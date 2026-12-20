# Troubleshooting: when a screen says no

This page answers “why does PiKit show this and what do I press”. It is not a
substitute for the detailed reference named at the end of each entry.

| Symptom | Likely cause and what to do |
|---|---|
| “No model configured”, composer disabled | No usable profile yet. `Settings → Model & provider → Add a profile`: choose a provider, paste its key, choose or type a model id, Save. A key and one id is enough. A new profile does not switch the open conversation — use its model chip. |
| A model is missing from the model picker | The catalogue is stale. `Settings → Maintenance & repair → Model list → Refresh` (launches also refresh when older than four hours). For a custom id type it in the profile's **Model id**; set its window/max output/image input in the model row. |
| “Model not found” / model route could not be verified | The profile's provider, model, endpoint or key changed or is wrong. Re-open the profile, check the endpoint is the API root and the key matches the endpoint; select the model again from the chip. A profile is never silently switched to another provider. |
| Connection error / 401 / timeouts | Check the API key, endpoint, and internet. `http://` LAN endpoints are allowed. A wrong base URL answers 401 like a wrong key. For DNS flakiness use the phone's own network or a trusted VPN; the emulator's DNS is unreliable. `maintenance` catalogue refresh needs network. |
| A write is refused: “outside the workspace” / tier | The composer's permission control is `workspace-write` (lock) or `read-only` (eye). Switch to `full-access` for a write outside this conversation's workspace; or start the conversation in that folder (workspace chip → Add a workspace); a refusal names the tier and path and should not be retried blindly. `pkg install` needs full access. |
| A bash command is refused under read-only, even `sed`/`find` | Read-only is an allowlist of inspection commands, not a blocklist; only `cat`, `ls`, `rg`, `git log`, `git diff`, plain `sed`, plain `find` and the like pass. Pick `workspace-write` to work, or keep read-only for review. |
| `~/storage/shared` is missing or `/sdcard` cannot be read | The app lacks Android's all-files access. Use the workspace picker's “Allow file access” (or the first-launch storage prompt): it opens the system “all files access” page. Without it the link is removed; reads inside the app's own data still work. |
| A package installed from a `.deb`/download fails with “no such file” for an upstream Termux path | It was not installed through `pkg` and was not relocated. `Settings → Maintenance & repair → Package relocation → Repair`. `pkg`/`apt` installs are relocated at install time. |
| `pkg install` fails / “Permission denied” writing `$PREFIX` | You are in `workspace-write`: `$PREFIX` is outside the workspace by design. Switch the composer's tier to `full-access` first. |
| An answer stops when the screen is off; the agent is stopped | Android's battery optimisation; use `Settings → Agent settings → Runtime → Keep alive`, or the first-launch exemption prompt. Between turns the app does not hold a foreground claim. Terminal shells die if the process is reclaimed. |
| The environment seems broken: missing node/rg/fd, bad prefix, failed startup | `Settings → Maintenance & repair → Rebuild the environment` (asks first; captures and restores the packages you installed). For a package that still breaks, Package relocation → Repair; if the relocator is damaged, rebuild is the way out. `Check storage` reports uid, runtime intact and the guard. |
| Terminal is gone after switching pages | It should not be: shells belong to the app process and survive page changes. If Android killed the process the scrollback is gone — reopen the terminal; the next shell starts in the same workspace. |
| A chat answer has no tools / cannot read files | Chat mode has no tools by design (`--no-tools`); its network-tools switch (in the permission slot) adds exactly `web_search` and `web_fetch`. Use a Work conversation for files, terminal and skills. Chat also has no workspace, no AGENTS.md, no `pikit-doc`. |
| “Chat mode uses which model/thinking level?” | Same as work: the model and thinking chips remain and choose per conversation. Switching model or thinking does not restart the agent. |
| `pikit-doc` is not listed when I ask about PiKit in a chat | It is a work-mode skill. Chat passes `--no-skills` by design. Open a Work conversation to use it; do not add `--skill` or remove the flag to “fix” chat. In work mode it is discovered from the `pikit-web` package's `pi.skills`; the package must be registered in `$HOME/.pi/agent/settings.json`'s `packages` (PiKit writes that path on launch). |
| The `pikit-doc` text is old after an app update | The skill is in the content layer and is replaced with it when `content-revision.txt` changes. Confirm `Settings → About PiKit → Application`; `Settings → Maintenance & repair` shows the installed version. An old copy cannot live in `$HOME` — this skill is not copied there. |
| Backup lacks my workspace / my photos file | A workspace outside `$HOME` is never carried (no safe relative path); only workspaces under `$HOME` (and `$HOME` as `home/…`) travel. Tick **Workspace files**. The **Conversations** category carries file attachments but not chat pictures. |
| A restore did not change a setting | A restore is a merge: a preference the archive lacks keeps its current value. Check the review's categories before restoring; every live agent is stopped and the conversation restarted afterwards. |
| An archive from another phone is refused | Its manifest format is newer/unknown — the app refuses before writing anything. Import only from the same or an older supported version. |
| “A newer release is available” but the install fails | The APK signing key differs (e.g. a debug build over a release). Install the build signed for that channel or uninstall (which deletes app data — back up first). `About PiKit → Credits` names the licences. |

## What to include in a bug report

`Settings → About PiKit`: Application version, Package, Bundled pi, Bundled
tools. `Settings → Maintenance & repair`: Installed version and the Packages
ledger. The exact sentence the screen showed and the tier in force (the
composer's permission mark). For a refusal: the tier and path from the tool
error. Never paste an API key.

For the architecture of a symptom, read the chapter named in the detailed
reference: permission and storage → `permissions-and-storage.md`; terminal →
`terminal.md`; model → `models-and-workspaces.md`; chat → `chat-mode.md`;
backup → `backup-and-restore.md`.
