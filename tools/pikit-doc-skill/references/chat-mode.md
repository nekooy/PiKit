# Work mode and Chat mode

PiKit has two launch modes for a **conversation** — not a global switch. A
conversation's mode is stored with its session file; a conversation with no
file yet takes the mode of the last visible conversation. A conversation written
before chat mode existed is Work.

## What the difference is

**Work mode** is the coding agent: pi's own system prompt, `AGENTS.md`, the
bundled `pikit-web` extension, the seven built-in tools (`read`, `bash`, `edit`,
`write`, `grep`, `find`, `ls`), other discovered extensions, skills (including
this bundled `pikit-doc` skill) and the conversation's workspace and permission
tier. It can read and change the phone's files as far as the tier allows.

**Chat mode** is a plain conversation. Before the first message the only
instruction text is one editable preset document — or nothing when it is empty
— and pi starts with every source of ambient resources switched off. The exact
flags `PiProcessLauncher.buildCommand` adds for a chat launch:

| Flag | What it closes |
|---|---|
| `--no-tools` | every built-in, extension, custom and MCP tool (when the network-tools switch is off) |
| `--no-extensions` | discovered, configured and built-in extensions (including the bundled `pikit-web` package) |
| `--no-skills` | discovered and configured skills — including this `pikit-doc` package skill |
| `--no-prompt-templates` | discovered and configured templates |
| `--no-context-files` | `AGENTS.md` and `CLAUDE.md` discovery |
| `--no-mcp` | the built-in MCP support, restated because it is itself an extension |
| `--system-prompt <file>` | pi's coding-assistant preamble (replaced by the preset text) |

`--no-skills` leaves only skills named by an explicit `--skill` path (pi's
`resource-loader`: `noSkills ? mergePaths(cliEnabledSkills, additionalSkillPaths)
: …`). A chat launch passes none. So **chat mode never loads `pikit-doc`**, and
that is the promise, not a gap: if a chat answer cannot know PiKit's manual,
say so and suggest a work conversation for questions about PiKit.

Chat mode keeps exactly one extension open, loaded by an explicit `--extension`
despite `--no-extensions`: `share/pikit/pikit-chat-prompt.ts`. It replaces the
whole system prompt with the preset's text (including an empty text). A second
explicit door is the network-tools switch below. The flags are per launch;
switching a conversation back to work needs no unsetting.

## What the composer shows in Chat mode

The workspace chip, permission control, `!` shell row and attach-a-file row
are not drawn: a chat process has no hands to work a folder or a tier with.
Camera and picture attachments stay — they are part of the message. In their
places the first chip is the conversation's **preset** (its disc and name; the
menu lists presets) and the permission control's slot is the **network-tools
switch** (an icon, tinted by state). Think-level and model chips stay; chat is
not a different model.

## Presets: the prompt with a name

A preset is a persona: a name, an optional picture/colour, and a **System
prompt** text. It is chosen per conversation (the first chip in chat); its
selection is recorded for that conversation. `Settings → Agent settings →
Chat mode` holds the list, the **Default preset** a new chat starts with, and
**Add preset / Edit preset** (name, system prompt, avatar, delete — the last
preset cannot be deleted; deleting a preset falls its conversations back to
the default).

- The prompt is a **template**. The token `{{time}}` is replaced at launch
  with the device's local date-time (`yyyy-MM-dd HH:mm:ss XXX`). The shipped
  default prompt is exactly `{{time}}`, so an untouched chat injects only the
  current time. An empty prompt is valid and sends no system prompt at all.
- A preset change while chat is in force schedules a restart of that
  conversation's agent (pi reads its prompt once, at process start); a reply
  being streamed is not cut for a settings save. The chat prompt file is
  `$HOME/.pikit/chat-system-prompt.txt`, written immediately before the
  launch from the template; it is derived, not a user file.
- The prompt is exact: `before_agent_start` in the chat-prompt extension
  returns the file's text as the whole system prompt. Without it pi appends a
  `<cwd>` block to any custom prompt and treats an empty custom prompt as
  “use my coding-assistant preamble”. Both were measured, and both are why
  that extension exists. Never describe chat as “--system-prompt alone”.

## The network-tools switch

Per conversation, **off by default**. The control in the action row turns it
on: the same `pikit-web` extension is then loaded by an explicit `--extension`
and the launch passes the strict allowlist `--tools web_search,web_fetch`. Only
those two tools exist in that conversation: `web_search` and `web_fetch`.
Switch off passes `--no-tools` and the original promise stands — zero tools,
system text equal to the preset byte for byte, no `<cwd>`, no `AGENTS.md`, no
skills. (Measured: `tools/test-chat-context.mjs`.)

The default for a *new* chat is on the **Web access** settings page →
**New chat conversations**: **Search on**, **Search off** (shipped), **Follow
the last**. It decides only a conversation with no file yet; an existing chat
keeps its own answer in `SessionModeStore` (`pikit_session_modes`, the
`web:<path>` key).

## Switching the mode of a conversation

- A fresh conversation is created in the mode of the page: the drawer foot's
  Work/Chat switch opens a new conversation on the side tapped, with the mode
  already set. Tapping the other half does **not** convert the conversation on
  screen.
- A saved conversation is converted from its **row menu**: **Switch to chat
  mode** / **Switch to work mode**. It restarts in place with the same session
  file, so every message stays. A streaming answer asks first
  (“Interrupt and switch”); a saved conversation mid-answer is refused.
- When a chat-mode conversation is switched to work, the restored session's
  recorded tool loadout is empty (chat recorded none). A work launch therefore
  passes `--tools +read,+bash,+edit,+write,+grep,+find,+ls` — a list of only
  `+name` entries applied to the restored loadout. Without that `bash` answered
  `Tool bash not found`. A fresh work session gets the same seven through
  `defaultTools` in `settings.json`.
- Conversation lists are split by the page mode: the drawer shows only the
  current mode's conversations (pinned rows too), and search counts only them.
  Chat history is grouped by time — Today, Yesterday, Previous 7 days,
  Previous 30 days — not by workspace, because a chat has none (a converted
  one may carry an old `cwd` in its file; it is still not drawn).

## What else is not in a chat launch

No `AGENTS.md` or CLAUDE.md, no project `.pi/skills`, no prompt templates, no
MCP servers, no `pikit-doc` skill. `--no-context-files` is why. A one-shot
conversation-title request also passes every no- flag: no tools, no extensions,
no skills, no prompt templates, no context files, no MCP. `--no-skills` is in
both places — do not remove it when changing either launch path.
