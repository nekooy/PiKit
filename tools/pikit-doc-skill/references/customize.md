# Customise PiKit without changing its source

Most behaviour can be changed from the app. This page lists the supported
places and, just as important, which files are PiKit's own and will be
overwritten.

## 1. Instructions: what the agent is told

`$HOME/.pi/agent/AGENTS.md` is composed on every launch from two files, both
edited from **Settings → Agent settings → Work mode**:

- `AGENTS.author.md` — PiKit's own text: paths, the three tiers, the workspace
  and housekeeping rules. Shown read-only; a newer build replaces it.
- `AGENTS.user.md` — **yours**. Created empty, never written by the app.
  Put sentences about your own projects and preferences here. It is the
  supported place for “always answer in …”, project conventions, and so on.

pi reads the composed `AGENTS.md` in work mode only (`--no-context-files` in
chat). Do not edit the composed file: the next launch recomposes it. In
Chat mode the equivalent document is the conversation's **preset**.

## 2. Chat presets

`Settings → Agent settings → Chat mode`: add/edit a preset (name, system
prompt, avatar). The prompt may use `{{time}}`, replaced at launch with the
local time; an empty prompt sends no system prompt. Pick the preset per chat
from the composer's first chip; set the **Default preset** for new chats.
Changing a preset while chat is active schedule-restarts that conversation's
agent. See `chat-mode.md`.

## 3. Personalization

`Settings → Personalization`: open a new conversation on launch, show history
times, show message times, generate conversation titles, expand thinking while
it streams; theme, accent colour, app icon, avatars, text size. These are app
preferences, stored in `pikit_settings` and carried by a backup under
**App settings**.

## 4. Web access

`Settings → Web access` configures the bundled `pikit-web` extension — search
providers, fetch providers, timeouts, result caps, `New chat conversations`.
It is the only writer of `$HOME/.pikit/web.json`; do not hand-edit it as your
first choice (a file that does not parse is shown and never silently
overwritten — use **Restore defaults**). The document is strict JSON:
`version`, `enabled`, `search`, `fetch`, `providers`. `web_search` and
`web_fetch` are the extension's only two tools. See `settings.md`.

## 5. Models and endpoints

`Settings → Model & provider` handles built-in providers and **Custom
endpoint** relays (API protocol, base URL, model ids, per-model window/max
output/image input). A different model can also be chosen with the composer's
model chip. `$HOME/.pi/agent/models.json` is pi's own file: PiKit merges its
entries into what is there rather than deleting the document, so hand-added
entries can live beside the profile projection. `$HOME/.pi/agent/settings.json`
is also pi's; PiKit writes a small set of keys into it on launch (`defaultTools`,
`retry`, `defaultProvider`, `defaultModel`, `settings.packages`) and leaves the
rest. A direct edit survives except where the app has said which value wins.

## 6. Add your own pi skill, extension or prompt

The app's launches use the same `$HOME/.pi/agent` directory as a terminal `pi`:

| What | Where | Loaded |
|---|---|---|
| A skill (a directory with `SKILL.md`) | `$HOME/.pi/agent/skills/<name>/SKILL.md` | work mode and terminal `pi`; **not chat** (`--no-skills`) |
| A global extension (`.ts`/`.js`) | `$HOME/.pi/agent/extensions/<file>.ts` | work mode and terminal `pi`; **not chat** (`--no-extensions`) |
| A prompt template | `$HOME/.pi/agent/prompts/<name>.md` | work mode; not chat |
| A package | add its path to `packages` in `$HOME/.pi/agent/settings.json` (or `pi install`) | both resources its manifest declares; not chat |
| Themes | `$HOME/.pi/agent/themes/` | terminal UI |

pi also reads `~/.agents/skills/` (i.e. `$HOME/.agents/skills/`) as a shared
skill location. A skill is a directory whose `SKILL.md` starts with
frontmatter: a lowercase-hyphen `name` (max 64 chars) and a `description` (max
1024) that says when to use it; the rest is Markdown. Put supporting files in
`references/` beside it and name them relative to the skill directory. Both
locations are disabled by chat's `--no-skills`; errors in a skill show as a
warning, not a crash.

`$HOME/.pi/agent` (including user skills, extensions and settings) is carried
by the **Models, keys and pi's config** backup category as a tree (except the
derived names listed in `backup-and-restore.md`). Put your work under `$HOME`,
not `$PREFIX`: the content layer replaces that wholesale on an app update.

## 7. What is PiKit-owned and cannot be customised in place

Files under `$PREFIX` are the runtime's: pi and its dependencies, `pikit-web`,
`pikit-chat-prompt.ts`, `pikit-permissions.ts`, `pikit-doc`, the relocator
and wrappers. Every content update replaces the whole content roots
(`lib/node_modules/@earendil-works`, `lib/node_modules/pikit-extensions`,
`share/pikit`, `libexec/pikit`, `bin/pi`, …). Editing them is lost on the next
update and may make the agent fail.

**The bundled `pikit-doc` skill is PiKit-owned.** It is not in
`$HOME/.pi/agent/skills`: it is a package skill inside the bundled `pikit-web`
package, at

```
$PREFIX/lib/node_modules/pikit-extensions/node_modules/pikit-web/skills/pikit-doc/SKILL.md
```

and `pikit-web/package.json` declares it under `pi.skills` (`["./skills"]`).
pi auto-discovers it only because that package is already registered by
absolute path in `$HOME/.pi/agent/settings.json`'s `packages` (PiKit adds it
on launch). Work mode (and a terminal `pi`) sees `skill:pikit-doc` in its
command list; chat's `--no-skills` hides it. To change its content, change
`tools/pikit-doc-skill/` and rebuild the image — see `development.md`. To keep
your own notes beside it, copy the tree to
`$HOME/.pi/agent/skills/my-notes/SKILL.md` with a different `name` — never
edit the installed copy.

## 8. Change the app itself

For source changes — UI strings, behaviour, new checks, the image — read
`development.md`, then the repository's `AGENTS.md` (binding) and owning
`docs/architecture/` chapter. The whole app is GPLv3; the source is the
corresponding source of the APK you have.
