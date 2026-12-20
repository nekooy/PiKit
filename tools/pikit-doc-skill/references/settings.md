# Settings: every page, and what its controls change

The settings tab is a short root list in three sections:

| Section | Rows |
|---|---|
| Essentials | **Model & provider**, **Web access**, **Personalization**, **Language** |
| Agent & data | **Agent settings**, **Backup & restore**, **Maintenance & repair** |
| About | **About PiKit** |

Every page is reached from the root; the back arrow returns. Labels below are the
English catalog (the app also ships 简体中文 and 日本語; the same row is translated).

## Changing a setting for the user

When the user **explicitly asks you to change a setting** — not when they only ask
where it is — change it yourself with the bundled `pikit-settings` command in a shell
tool instead of describing the path. It goes through the running app, so the screen
updates immediately and the change survives a restart.

    pikit-settings list             # every changeable name, with its current value
    pikit-settings get <name>       # one current value
    pikit-settings set <name> <value>

Read the current value first, change only what the user asked for, then report the old
value and the new one. If the setting is not in this table — model profiles or API
keys, the permission tier, avatars, the default workspace, instructions, chat presets —
do not edit files or preferences yourself: give the matching page link below and say
what to change there.

| Name | Accepted values | Page link |
|---|---|---|
| `theme` | `system`, `light`, `dark` | `pikit://settings/personalization` |
| `accent` | `blue`, `indigo`, `teal`, `green`, `amber`, `red`, `pink`, `purple` | `pikit://settings/personalization` |
| `font_size` | `xxs`, `xs`, `s`, `m`, `l`, `xl`, `xxl` | `pikit://settings/personalization` |
| `language` | `en`, `zh`, `ja` | `pikit://settings` |
| `launcher_icon` | `light`, `dark` | `pikit://settings/personalization` |
| `chat_web_access_default` | `off`, `on`, `last` | `pikit://settings/web-access` |
| `show_avatars` | `true`, `false` | `pikit://settings/personalization` |
| `show_history_time` | `true`, `false` | `pikit://settings/personalization` |
| `show_message_time` | `true`, `false` | `pikit://settings/personalization` |
| `chat_title_enabled` | `true`, `false` | `pikit://settings/personalization` |
| `expand_thinking_while_streaming` | `true`, `false` | `pikit://settings/personalization` |
| `open_new_on_launch` | `true`, `false` | `pikit://settings/personalization` |

`pikit-settings` is available in **work mode** (chat hides this skill and all tools).
In the `read-only` permission tier the command is refused, like any other command not
on that tier's read-only list; say so and offer the page link. `workspace-write` and
`full-access` allow it. `pikit-settings set` confirms the change by re-reading the
app's snapshot (`$TERMUX_APP__FILES_DIR/pikit-settings.values`); a value already set
is reported as success. Do not edit that snapshot or any preference file yourself.

### In-app links

Every page below has a `pikit://settings/...` link. Give it as a real Markdown link
with a readable label in the user's language, for example:

    [打开「个性化」设置](pikit://settings/personalization)

Do not wrap the URL in backticks or print it as bare text: only a Markdown link is
tappable, and bare `pikit://` text is not auto-linked. Tapping one opens PiKit on that
page whether the app is already running or not; it only navigates and changes nothing.

| Link | Page |
|---|---|
| `pikit://settings` | Settings root (language, model, web access, personalization, agent, backup, maintenance, about) |
| `pikit://settings/model` | Model & provider |
| `pikit://settings/web-access` | Web access |
| `pikit://settings/personalization` | Personalization |
| `pikit://settings/agent` | Agent settings |
| `pikit://settings/backup` | Backup & restore |
| `pikit://settings/maintenance` | Maintenance & repair |
| `pikit://settings/about` | About PiKit |
| `pikit://settings/licence` | Licence |
| `pikit://settings/credits` | Credits |

Any other path under `pikit://settings/...` opens the settings root. Prefer the most
specific page for whatever remains for the user to do by hand.

## Model & provider

The page stores **saved profiles**. A profile is a provider endpoint plus its
key plus the list of models that key may use; one profile can hold many models.
The active profile and model are chosen by the composer's model chip, not here —
no row on this page is ticked. **Add a profile** / **Edit profile** / **Delete
profile** manage them; at least one profile must remain.

A profile form has:

- **Name** — only a label to tell profiles apart.
- **Provider** — a searchable list drawn from pi's own provider table. Two
  kinds of provider are deliberately absent: interactive-login-only providers
  (use `pi /login` in the terminal instead) and those that need a second
  credential field. The list ends with **Custom endpoint**, a self-configured
  endpoint for any compatible relay. Its **API** field picks the protocol.
- **API key** — stored in the app's config file (`files/pikit-config.json`)
  in cleartext; the profile's key is never put in a backup unless “Include API
  keys” was on.
- **Model** / **Models** — a model id; **Add model** keeps several under one
  profile, **Remove model** takes one away with its per-model settings.
  **Fetch models** asks the provider's own list (`<endpoint>/models`); where a
  provider has no such list the catalogue is pi's own and a known id can be
  typed. A model id pi's catalogue does not contain is a custom id: the model
  page lets you say whether it takes image input, its **Context window** and
  **Max output**.
- **Endpoint** and **API** appear for a custom endpoint (and Endpoint is an
  optional override on a built-in provider). The endpoint is the API base URL
  including any version segment the provider documents, for example
  `https://relay.example.com/v1`. `http://` is allowed for a LAN endpoint.
- After saving, the model is available in the composer's model chip. Switching
  model or profile happens from the chip and does not restart the agent.

`Settings → Model & provider` no longer has an “active profile” tick because
the composer chip is the one place a model is chosen. A new profile does not
take a running conversation off its current model.

## Web access

The page for the bundled `pikit-web` extension and the default for a new chat's
network tools:

- **Search**: search provider (default **Automatic** — Exa Free, then DuckDuckGo,
  then the first configured keyed provider; works without a key), results per
  search, the chosen provider's own fields (API key, endpoint, account id,
  model).
- **Fetch**: fetch provider (default **Automatic / Direct HTTP**, a keyless
  fetcher), maximum page characters; providers that can fetch appear here too.
- **Network**: search timeout and fetch timeout in seconds.
- **New chat conversations**: **Search on**, **Search off** (the shipped
  answer) or **Follow the last** — this is a preference for a *new* chat's
  network-tools switch, not part of `web.json`.
- **Restore defaults** replaces `$HOME/.pikit/web.json` with a fresh document.
  The page is the file's only writer. A `web.json` that does not parse is never
  silently rewritten: the page shows a note and offers this reset.

The `pikit-web` extension registers exactly two tools, available in work mode:
`web_search` (one or more queries; ranked sources) and `web_fetch` (one URL;
readable text with status and final URL). In chat they exist only for that
conversation's network-tools switch (see `chat-mode.md`). The file is strict
JSON: `version`, `enabled`, `search {provider,maxResults,timeoutSeconds}`,
`fetch {provider,maxChars,timeoutSeconds}`, `providers { id: {apiKey, ...} }`.

## Personalization

**Conversation** — “Open a new conversation on launch”; “Show history times”;
“Show message times”; “Generate conversation titles”; “Expand thinking while
it streams”.

**Appearance** — Theme (Follow system / Light / Dark), Accent colour, App icon
(White on black / Black on white), Avatars (show avatars; agent avatar and your
avatar: name, colour, picture, crop), Text size (seven steps, applied on
release).

## Language

The interface language — English, 简体中文 or 日本語 — picked from a dropdown row
on the root. It changes every screen immediately.

## Agent settings

Three cards, grouped by what a launch reads:

### Runtime (every conversation)

- **Status** — Running / Starting / Stopped / Failed; a failure shows its message.
- **Restart** — restart the agent process for the current conversation.
- **Keep alive** — Android's battery-optimisation exemption for PiKit. Without
  it the system may reclaim a process with the screen off (the terminal's
  shells go with the process; a turn in flight is protected by the foreground
  service while it streams).

### Work mode

- **Default workspace** — the folder a new work conversation starts in; the
  built-in one is `$HOME/workspace`. A conversation can pick another from its
  composer's workspace chip.
- **Default instructions** — `AGENTS.author.md`, PiKit's own text (environment,
  paths, tiers, housekeeping). It is read-only and rewritten by the app; a
  settings row shows it but cannot change it.
- **User instructions** — `AGENTS.user.md`, yours alone, editable and never
  rewritten by the app. The file pi actually reads, `$HOME/.pi/agent/AGENTS.md`,
  is composed from the two halves on every launch — edit the halves, not it.
- **What the model receives** — a sheet listing the system prompt, instruction
  files, runtime block, tools and conversation that a work request carries.

### Chat mode

- **Default preset** — the preset a new chat starts with.
- The list of chat presets: each row has its disc, name and the prompt's first
  line; **Add preset** opens the editor — name, **System prompt** (may contain
  the `{{time}}` token, replaced at launch with the local date-time; an empty
  prompt sends none), avatar picture, delete. The last preset cannot be
  deleted. See `chat-mode.md`.

## Maintenance & repair

- **Installed version** — pi's own `package.json` version read from `$PREFIX`.
- **Model list → Refresh** — asks the providers for the current model list on
  demand. The launch path also refreshes it when the copy is older than pi's
  four-hour window; the automatic refresh covers all built-in providers.
- **Packages** — a fact, not a button: how many packages `pkg install` added,
  what still waits to be restored, and which bundled packages have a newer
  version. **Update packages** runs `pkg upgrade`; **Restore packages** retries a
  restore. Both need a network and are bounded; the dialog names any failure.
- **Package relocation → Repair** — for a package that arrived without `pkg`
  and still points at Termux's old prefix. `pkg` installs are rewritten as they
  install, so this is not routine maintenance.
- **Rebuild the environment** — unpacks the runtime again (asks first; records
  and restores the packages you installed; ones with no cached archive need a
  network). It is the escape hatch when a repair cannot help.
- **Check storage** — runs the same script as `pikit-storage-check` in the
  terminal: uid, runtime intact, link farm read and write, the delete guard and
  the relocator boundary. Passing lines report each measurement.

## About PiKit

- **Application** — the app's version; **Package** — `pi.kit.mob`;
  **Bundled pi** — pi's version; **Bundled tools** — whether `node`, `rg` and
  `fd` are all present.
- **Legal** — **Licence** (GPLv3) and **Credits** (Termux, Node.js, pi, ripgrep,
  fd, and PiKit's own extensions).
- **Check for updates** — asks GitHub for the latest release when tapped; it is
  the app's only check and never runs by itself. The About page also shows the
  app's environment facts (prefix, home, app files).

## Backup & restore

See `backup-and-restore.md`. In short: five categories in two groups, an
“Include API keys” switch, a review before restoring, and a restore that merges
and stops every live agent first.
