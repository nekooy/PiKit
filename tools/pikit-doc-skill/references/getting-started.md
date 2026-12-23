# Getting started: install, first run, and the main screens

PiKit is an Android app that runs the [pi](https://pi.dev) coding agent inside a
Termux-based Linux environment bundled in the APK. Android 8.0 or later on
`arm64-v8a` or `x86_64`. A release APK is about 100 MB; everything except model
traffic is local. There is no separate Termux app to install, no npm install, no
account to create.

## First run

1. Install the APK for the phone's CPU (`adb shell getprop ro.product.cpu.abi`
   says which) and open PiKit. The first launch unpacks the runtime — a few
   seconds, with a “Setting up PiKit” screen. Let it finish.
2. The app asks three things, in order, on a fresh install: **notifications**
   (so a finished answer can notify you), **storage** (a short explanation and a
   request for Android's “all files access”; optional — it is what lets the
   terminal and workspaces read `/sdcard`), and the **battery-optimisation
   exemption** (optional — keeps a long answer alive with the screen off).
   All three can be answered later from their settings rows.
3. Configure a model: **Settings → Model & provider → Add a profile**. Choose a
   provider, paste its API key, choose a model (or type a model id), Save. If
   the provider is a subscription that logs in instead, run `pi /login` in the
   Terminal page.
4. Return to the conversation page and type in the field at the bottom.

Nothing else needs setting up: the model provider is the only connection the app
needs. If no model is configured the composer says so and is disabled; a profile
with a key and one model id is enough to start.

## Where things are

The conversation page is the app's only root. Its **top-left drawer control**
(the long rule over a short one) opens the conversation list — you can also
pull the conversation rightward to uncover it. The **top bar** names the
conversation's mode (`Work` or `Chat`) and has the new-conversation action. The
**top-bar capsules** open the Terminal and Files pages; the drawer's foot has the
Work/Chat switch and the settings gear.

| Place | What it is |
|---|---|
| Conversation page | The transcript, the composer and its chips. Work or Chat per conversation. |
| Conversation drawer | The current mode's conversations, search, pinned shelf; each row's menu. |
| Terminal | Embedded Termux shells for the conversation's workspace; see `terminal.md`. |
| Files | A read-only file manager rooted at the conversation's workspace. |
| Settings | Model & provider, Web access, Personalization, Language, Agent settings, Backup & restore, Maintenance & repair, About PiKit. |

The Files page has a tappable path, a filter, three sort orders (name, modified
time, size), a size or entry count per row, image previews and copy-path. The
Home button returns to the conversation's workspace; the up button and the `~`
crumb walk the filesystem. It changes nothing on disk.

## Sending a message

The composer is the band at the bottom. Above its field are the chips for the
settings the next message goes with:

- **workspace** (work mode) — the folder the agent works in; its menu lists the
  workspaces, ticks this conversation's, and ends with **Add a workspace**.
  Chat mode has no workspace and the chip is the conversation's **preset**
  instead.
- **thinking level** — the levels the current model actually supports; the menu
  lists only those.
- **model** — the picker of the model and profile this conversation uses.
- **prompt cache hit rate** — a reading; tap for the full context report.
  The ring beside the send button is the context-window use; tap it for the same
  report.

The field's own row carries the **commands button**, the **permission tier
control** (work mode; eye = read only, lock = workspace write, open lock = full
access), the **`+` attachment menu**, and the send/stop disc. In Chat mode the
permission control's place is the conversation's network-tools switch, the `+`
menu offers only camera and picture attachments, and there is no `!` shell row.

**When work mode sends**, the permission chip beside the field decides what the
agent may change; see `permissions-and-storage.md`. The current workspace is
`pwd` for every command the agent runs.

### Attachments

The `+` menu offers **Image** (pick an existing picture), **File** (any file)
and **Take a photo**. Pictures travel in the message as image blocks; a picture
over 4 MB is refused, and a model that is not declared to take image input gets
a warning instead of the picture (turn on “Takes image input” for that model in
Settings → Model & provider). A `File` attachment is copied into the app's own
`files/attachments` and its absolute path is written at the top of the prompt —
the model reads it with its `read` tool. Attachments are part of the message;
they travel in a backup with the conversations.

### Slash commands

Type these in the composer’s field. They are run by the app, not sent to the
model:

| Command | What it does |
|---|---|
| `/new` | Start a new conversation, interrupting this answer |
| `/compact` | Summarise the context into one paragraph |
| `/stop` | Stop the answer and clear the queue |
| `/clone` | Duplicate this conversation |
| `/export` | Export to HTML under `$HOME/export` |
| `/model` | Open the model picker |
| `/clear` | Clear the composer draft |
| `/stats` | Running totals and cost for this session |
| `/copy` | Copy the last answer, whole |

In work mode a prompt beginning with `!` runs the rest as a **terminal command
directly** — no model is called (`!ls -la`). The same thing is available from
the composer's shell-command row. Chat mode hides both.

### After a reply

A finished turn folds to one line (`Worked 47s · 5 steps`); tap to reopen it.
While a reply streams the send disc is the stop control. On a message you can
copy, select text, **Branch from here**, regenerate, or edit the message and
resend; code blocks and tool output have their own copy actions. Tool steps are
collapsed cards — a terminal step shows its command, a read or edit step its
file. Reasoning is folded; the `Show reasoning` control and “Expand thinking
while it streams” affect only what is drawn.

A new conversation is written to disk once pi replies, and only then does it
appear in the drawer. Conversation titles come from the first prompt, or from
the current model when **Generate conversation titles** is on (it uses the
network and a few tokens).

## The conversation drawer

The drawer lists **the mode the page behind it is in** — Work conversations
grouped by their workspace, Chat conversations grouped by time (Today,
Yesterday, Previous 7 days, Previous 30 days, and the month). Pinned rows sit
on a shelf above. Search reads titles and message content. A row's menu offers
**Rename**, **Pin to top / Unpin**, **Delete**, and **Switch to chat mode** /
**Switch to work mode** (the conversion keeps every message; it asks first while
an answer is streaming). Tapping the other half of the drawer foot's Work/Chat
switch opens a new conversation in that mode; the current conversation is not
converted.

## Updates and the runtime

Android installs an updated APK over the old one and keeps the app's data.
**Settings → About PiKit → Check for updates** asks GitHub for a newer release
when you tap it; it is the app's only update check and it never runs in the
background. The runtime is not updated by npm: the bundled pi moves only with a
PiKit release. On an app update the content layer (pi, the bundled extensions,
the permission rules, the documentation skill) is replaced in place in seconds
and leaves installed packages and your files alone; a new seed is unpacked only
when the environment's shape changed. `Settings → Maintenance & repair →
Rebuild the environment` is the escape hatch that unpacks the runtime again. See
`settings.md` and `sources.md`.
