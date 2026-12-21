# PiKit's documentation

Every document in this repository, and the rule for adding one.

## The documents

| File | What it is | Open it when |
| --- | --- | --- |
| [../README.md](../README.md) | What PiKit is: the pitch, the features, how to build it | First contact |
| [../README.zh-CN.md](../README.zh-CN.md) | The same README in 简体中文; the two are mirrors | After changing what the project says about itself |
| [ARCHITECTURE.md](ARCHITECTURE.md) | The map of the design decisions and the constraints behind them | Before changing anything whose shape looks arbitrary |
| [architecture/](architecture/) | The chapters themselves, one file per topic | When a comment in the code cites a chapter |
| [UI.md](UI.md) | The practical UI checklist: the [Miuix and Mishka references](UI.md#references-for-ui-changes), the kit vocabulary, the page skeleton, the glass red lines, shapes, rows, windows, state, colour/type/icons and motion | Before changing anything under `ui/` |
| [BUILDING.md](BUILDING.md) | Prerequisites, the image builder, artifacts, signing, working on a device — including the Git Bash and emulator traps | Before the first build, on a new machine |
| [RELEASING.md](RELEASING.md) | The version, the tag, the workflows, and the signing that has to happen first | When publishing a build |
| [MAINTAINING.md](MAINTAINING.md) | The recurring chores — the pre-release sweep, upstream pi, packages, dependencies, the device pass — and the repository's own description and topics | Periodically, before a release, and after an upstream release |
| [PREVIEW.md](PREVIEW.md) | The README preview strip: five pages in 浅色, the emulator state the shoot needs, and what it has cost | When the interface it shows changes, and only after the repository's owner has asked for it |
| [LICENSING.md](LICENSING.md) | Why GPLv3, what the APK carries, and where the credits are named | Before distributing anything |
| [assets/icon.svg](assets/icon.svg) | The launcher icon, as the README shows it — **generated** | Never by hand |
| [assets/preview-0.8.10.webp](assets/preview-0.8.10.webp) | Five screenshots of the running app in 浅色 showing a conversation, the conversation list, the terminal, files and settings | When the interface it shows changes, and only after the repository's owner has asked for it |
| [assets/preview-0.8.5.webp](assets/preview-0.8.5.webp) | The five panels in 0.8.5, before the new light palette and drawer colours | Never — it is a record, not the preview |
| [assets/preview-0.8.0.webp](assets/preview-0.8.0.webp) | The same strip as it looked in 0.8.0 — five panels in 浅色, before the rebuilt settings and the tool-step timeline | Never — it is a record, not the preview |
| [assets/preview-0.7.0.webp](assets/preview-0.7.0.webp) | The same strip as it looked in 0.7.0 — five panels in 浅色, before the chat mode and the new drawer foot | Never — it is a record, not the preview |
| [assets/preview-0.6.2.webp](assets/preview-0.6.2.webp) | The same strip as it looked in 0.6.2 — four panels in 深色, and the navigation before the drawer | Never — it is a record, not the preview |
| [assets/preview-0.6.0.webp](assets/preview-0.6.0.webp) | The same strip as it looked in 0.6.0, kept rather than overwritten | Never — it is a record, not the preview |
| [assets/preview-0.5.0.webp](assets/preview-0.5.0.webp) | The same strip as it looked before the Miuix rewrite, kept rather than overwritten | Never — it is a record, not the preview |
| [assets/preview-0.2.0.webp](assets/preview-0.2.0.webp) | The same strip as it looked in 0.2.0, kept rather than overwritten | Never — it is a record, not the preview |
| [../AGENTS.md](../AGENTS.md) | Commands, hard constraints and commit conventions for a change to this repository | Before writing code |
| [../CONTRIBUTING.md](../CONTRIBUTING.md) | How to propose a change, and where the rules that matter live | Before opening a pull request |
| [../SECURITY.md](../SECURITY.md) | How to report a vulnerability, what is in scope, and what goes upstream | Before reporting one |

`AGENTS.md` sits at the repository root rather than here because an agent looks for
it there.

## How the tree is organised

**One topic per file.** A reader who wants to know why the runtime image is rebuilt
should open one file and read it, not search a 2,700-line document for the section
that mentions it. `ARCHITECTURE.md` is a map with a table of chapters for exactly
that reason, and each chapter is one topic: the measurement that settled a design and
the design it rejected live together in the chapter that describes the behaviour.

**A file that outgrows its topic gets split, not trimmed.** Around 25 KB — roughly
400 lines — is the point to look at it again; the fix is a new file per topic with a
row added to this index and to `ARCHITECTURE.md`'s table, not a shorter version of
the same reasoning. Nothing is deleted to make a file smaller: the measurement that
rejected a design is the most valuable part of it.

**The index is updated in the same change as the file.** A document nobody links to
is a document nobody finds; a link to a file that no longer exists is worse, and
both are found by reading, since nothing in the build parses Markdown.

**The two READMEs are a mirror, and one commit carries both.** An edit to
`README.md` lands in `README.zh-CN.md` in the same change, bullet for bullet, written
in the other language's own wording rather than transplanted — when the English drops
"baked", the Chinese drops 烘焙 where its own sentence needed it, not the English
clause. The three claims that reach outside the files are checked by hand, because
nothing parses them: the repository **description** is the tagline and has to match
both `<strong>` lines, a feature bullet that names a technology is grounded in a pin
(`Miuix` is true because of `miuix 0.9.5-rc01` and the `MiuixTheme` the app is wrapped in),
and the preview strip shows the interface the README describes — the current strip is
`preview-0.8.10.webp`, and the versioned ones below it are records of what it looked like
before, never the current preview.
`LICENSING.md` and the in-app credits name Miuix in the licence table, because there
it is an artifact's name rather than a design argument.

**Generated files say so.** The first comment names the generator and the command
that reproduces it (`docs/assets/icon.svg` and `tools/render-icon.py` are the
pattern), and a checker under `tools/` — listed in `tools/build-apks.py`'s `checks`
— fails the build when the file and its source have drifted apart. Nothing else in
`docs/` is generated, and a hand-written file never claims to be.

**Architecture chapters are addressed by § number, and a part is part of it.** A comment
in the code says "ARCHITECTURE §4", not a file name, because files get split and reordered;
§4 is `04-package-relocation.md` and the table in `ARCHITECTURE.md` is what resolves the
number. A chapter that grew past one topic has numbered parts — `§6.1`–`§6.2`,
`§7.1`–`§7.4`, `§9.1`–`§9.4`, `§10.1`–`§10.2`, `§12.1`–`§12.3` — and the part number is in the file name, so
**every § resolves to exactly one file**: a citation without a part is never written.

**A measurement lives with the design it settled, not in a separate record.** Node bounds
from `uiautomator`, a `logcat` line, a frame duration and a byte count are the reasoning:
they say why something is shaped the way it is and what the alternative cost. Each chapter
therefore carries its own evidence, in place and undated, and there is no second tree of
topics to keep in step with it.

**Prose states the problem, not who reported it.** A section is not dated, a bug report
is not quoted as the subject of a sentence, and "the reader reported X" is written as
what was observed: "a two-character prompt drew an 86%-wide bar". A measurement, a device,
a log line and an interface string are evidence; the wording of a report is not — but what
the report *established* is kept with the number that settled it, and that is the same rule
as never deleting a rejected design.

**Prose is English, the interface is not.** Documentation, comments and commit
messages are written in English. Anything the user reads goes through
`app/src/main/java/pi/kit/mob/locales/` instead — see `AGENTS.md`.
