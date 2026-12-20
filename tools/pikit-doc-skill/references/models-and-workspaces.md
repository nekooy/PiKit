# Models, thinking levels, and workspaces

## Profiles, providers and keys

A **profile** is a saved route: a provider, its API key, and a list of model
ids. `Settings → Model & provider` stores profiles; the composer's **model
chip** is where a conversation picks which model (and therefore which profile)
the next message goes with. The chip's menu lists each model with its provider
under it; a tick marks the current choice. Switching is a pi `set_model` RPC,
not a restart, and applies to the next message.

- **Provider list.** It is pi's own provider table, minus OAuth-only providers
  and providers that need a second credential field. Use `pi /login` in the
  terminal for a subscription that logs in interactively. Anything not listed
  is **Custom endpoint**: choose its API protocol and set **Endpoint** to the
  API root (for example `https://relay.example.com/v1`); `http://` LAN
  endpoints work because the app allows cleartext for its own probe and pi's
  Node socket is not governed by Android's cleartext policy.
- **API key.** Stored in `files/pikit-config.json` (the app's config). Each
  saved profile gets its own pi provider id and credential variable
  (`PIKIT_KEY_…`) derived from the profile, so two profiles for the same
  provider never share a key or a URL. Keys are not put in a backup unless
  “Include API keys” was on; a backup with keys records that fact in its
  manifest.
- **Model id.** For a model pi's catalogue knows (fetch models returns the
  provider list), its window, cost and thinking map are pi's own. For an id the
  catalogue does not know — a custom model — set **Takes image input**,
  **Context window** and **Max output** in the model row; those are the only
  facts the app can add, and it does not overwrite a known model's facts.
- **Fetch models** asks the provider's `/models` endpoint. A provider with no
  such endpoint falls back to pi's catalogue; type a known id yourself.
- A profile cannot be removed if it is the last: “At least one profile has to
  remain.” Editing a profile keeps the selected model while its id is in the
  list.

The files behind this: the app's profiles live in `files/pikit-config.json`;
the launch writes pi's `$HOME/.pi/agent/models.json` (providers, base URLs,
model facts, the `$PIKIT_KEY_…` references) and merges its entries into the
existing file rather than replacing it. `models.json` is pi's own file and may
also be hand-edited; PiKit only withdraws the entries it wrote itself. pi's
settings `settings.json` carries the default provider/model for a hand-run
`pi`.

## Thinking level and context

- The **thinking chip** offers exactly the levels the current model supports
  (`off`, `minimal`, `low`, `medium`, `high`, `xhigh`, `max` filtered by the
  model's own map; a non-reasoning model only has `off`). The value is saved
  for the model and per conversation; pi clamps an impossible request forward
  rather than refusing it.
- The **context ring** beside the send disc is the share of the context window
  already used; its menu — the cache-hit chip's too — opens a report: model,
  provider, context window, used, input/output, cache read/written, reasoning,
  cost, session total, session file, turns. `Nothing sent yet` before the
  first message. These are readings, not controls.

## The model catalogue

- `models-store.json` in `$HOME/.pi/agent` is pi's copy of pi.dev's per-provider
  model catalogue; the launch path refreshes it for all built-in providers when
  it is older than four hours. **Settings → Maintenance & repair → Model list →
  Refresh** forces it on demand.
- `pi update --models` is the underlying pi operation; the app runs it in its
  own scratch agent dir so the catalogue refresh does not touch profiles or
  keys. It never installs pi.
- A model that is missing from the list is usually the catalogue being stale —
  Refresh, or select it by id. `get_available_thinking_levels` is asked of the
  running model; the saved level is written back to what pi reports.

## Workspaces

The workspace is the conversation's directory and the write boundary for the
`workspace-write` tier. `$HOME/workspace` is the built-in, permanent one.

- The **workspace chip** (first chip above the composer, work mode) shows the
  folder's name; its menu ticks this conversation's workspace and ends **Add
  a workspace** → the folder picker (path field, Home, Phone storage, parent to
  `/`, per-folder rows, New folder). The picker accepts any directory. It used
  to refuse `$HOME`; it no longer does — that is what makes `$HOME` a poor
  choice: it contains `$HOME/.pi` (pi's keys/settings/sessions) and
  `$HOME/.pikit`. Prefer a project folder.
- **Default workspace** in `Settings → Agent settings → Work mode` is where a
  new work conversation starts. Changing the workspace of a live conversation
  relaunches the agent in that directory (it asks “Interrupt the answer?”
  while streaming). The transcript text is kept because it is read from the
  session file.
- The drawer groups **work** conversations by workspace; chat conversations
  have none and are grouped by time. A saved conversation records the
  directory in its first line (`cwd`); opening it from another workspace binds
  it there. A directory a `pi` run by hand in the terminal used is adopted into
  the workspace list.
- Files: `/data/data/pi.kit.mob/files/pi-sessions/*.jsonl` (session files),
  `$HOME/workspace` (built-in), `$HOME/.pi/agent` (pi config), `$HOME/.pikit`
  (permission.json, web.json, chat-system-prompt.txt), `$HOME/export` (HTML
  exports), `$HOME/storage/shared` (link), `files/attachments` (file copies).
  A workspace outside `$HOME` is not carried by a backup; one under `$HOME`
  travels as `workspaces/<relative path>/…` when **Workspace files** is ticked.
