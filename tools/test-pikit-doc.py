#!/usr/bin/env python3
"""
Checks the bundled pikit-doc skill before it is allowed into the runtime image.

The skill is a directory of Markdown read by the model at runtime: a malformed
frontmatter makes pi refuse it, a reference link that does not resolve is a file
the model is told to read and cannot, and a file the skill tree gains but the
build's hand-kept lists do not name would ship only after an unrelated rebuild.
None of those shows at build time unless this checker reads them.

It is the static half; `tools/test-pikit-doc.mjs` runs the vendored pi over RPC
to prove a package `pi.skills` entry really is discovered as `skill:pikit-doc`
and that `--no-skills` really hides it. `tools/verify-runtime-image.py` checks
the skill made it into the built archive. Run from the repository root:

    python tools/test-pikit-doc.py
"""

from __future__ import annotations

import importlib.util
import inspect
import json
import re
import sys
import tempfile
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
SKILL_ROOT = REPO_ROOT / "tools" / "pikit-doc-skill"
SKILL_FILE = SKILL_ROOT / "SKILL.md"
REQUIRED_TOPIC_TERMS = {
    "getting-started.md": ("First run", "Slash commands", "Attachments"),
    "settings.md": ("Model & provider", "Maintenance & repair", "Backup & restore", "pikit-settings", "pikit://settings"),
    "permissions-and-storage.md": ("three tiers", "workspace-write", "Check storage"),
    "terminal.md": ("key bar", "pkg install", "pi /login"),
    "models-and-workspaces.md": ("thinking level", "workspaces", "model catalogue"),
    "chat-mode.md": ("--no-skills", "network-tools switch", "presets"),
    "backup-and-restore.md": ("five categories", "Include API keys", "never in an archive"),
    "customize.md": ("AGENTS.user.md", "pikit-doc", "Add your own pi skill"),
    "development.md": ("build-apks.py", "IMAGE_INPUTS", "Hard constraints"),
    "sources.md": ("Where the facts came from",),
    "troubleshooting.md": ("Troubleshooting", "pikit-doc"),
}


def load_module(name: str, path: Path):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


def parse_frontmatter(text: str) -> tuple[dict[str, str], dict[str, str], str]:
    """A deliberately small YAML subset: `key: value` lines and one metadata map."""
    if not text.startswith("---\n"):
        raise ValueError("SKILL.md does not start with '---\\n'")
    close = text.find("\n---\n", 4)
    if close < 0:
        raise ValueError("SKILL.md has no closing frontmatter delimiter")
    head = text[4:close]
    body = text[close + 5 :]
    top: dict[str, str] = {}
    metadata: dict[str, str] = {}
    in_metadata = False
    for line in head.splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        if line.startswith("  ") and in_metadata:
            key, _, value = line.strip().partition(":")
            metadata[key.strip()] = value.strip().strip('"\'')
            continue
        in_metadata = False
        key, sep, value = line.partition(":")
        if not sep:
            raise ValueError(f"bad frontmatter line: {line!r}")
        if key == "metadata":
            in_metadata = True
            continue
        top[key.strip()] = value.strip().strip('"\'')
    return top, metadata, body


def gradle_version() -> str:
    for line in (REPO_ROOT / "gradle.properties").read_text(encoding="utf-8").splitlines():
        if line.strip().startswith("pikit.versionName="):
            return line.split("=", 1)[1].strip()
    raise AssertionError("gradle.properties has no pikit.versionName")


def main() -> int:
    failures = 0

    def check(condition: bool, description: str) -> None:
        nonlocal failures
        print(("  ok    " if condition else "  FAIL  ") + description)
        if not condition:
            failures += 1

    builder = load_module("pikit_doc_image_builder", REPO_ROOT / "tools" / "build-runtime-image.py")
    build_apks = load_module("pikit_doc_build_apks", REPO_ROOT / "tools" / "build-apks.py")

    print("pikit-doc: source tree and frontmatter")
    check(SKILL_FILE.is_file(), "tools/pikit-doc-skill/SKILL.md exists")
    if not SKILL_FILE.is_file():
        print("\nFAIL — the bundled documentation skill is missing")
        return 1
    text = SKILL_FILE.read_text(encoding="utf-8")
    try:
        top, metadata, body = parse_frontmatter(text)
        front_ok = True
    except ValueError as error:
        top, metadata, body, front_ok = {}, {}, "", False
        print(f"        {error}")
    check(front_ok, "SKILL.md opens with a closed frontmatter block")
    check(
        top.get("name") == "pikit-doc" and builder.DOC_SKILL_RELATIVE.endswith("/pikit-doc"),
        "name is pikit-doc and matches its installed directory",
    )
    description = top.get("description", "")
    check(
        0 < len(description) <= 1024 and "Use when" in description and "PiKit" in description,
        f"description is present, <=1024 chars and routes ({len(description)} chars)",
    )
    check(top.get("license") == "GPL-3.0-or-later", "license is present")
    app_version = gradle_version()
    pi_pin = json.loads((REPO_ROOT / "tools" / "image-versions.json").read_text(encoding="utf-8"))["pi"]
    compatibility = top.get("compatibility", "")
    check(app_version in compatibility and pi_pin in compatibility,
          "compatibility names the app and pi versions")
    check(metadata.get("pikit-version") == app_version, "metadata.pikit-version matches gradle.properties")
    check(metadata.get("pi-version") == pi_pin, "metadata.pi-version matches tools/image-versions.json")
    check("pikit-doc" in body and "Read next" in body, "body has the routing table")
    check("pikit-settings" in body and "pikit://settings" in body,
          "SKILL.md teaches the settings command and the in-app links")
    check("explicitly asks" in body, "SKILL.md scopes a setting change to the user's explicit request")

    print("pikit-doc: links are complete")
    link_re = re.compile(r"\[[^\]]+\]\(([^)]+)\)")
    has_scheme = re.compile(r"^[A-Za-z][A-Za-z0-9+.-]*:")
    linked = {
        m.split("#", 1)[0]
        for m in link_re.findall(text)
        if not has_scheme.match(m) and not m.startswith("#")
    }
    refs = sorted((SKILL_ROOT / "references").glob("*.md"))
    ref_names = {f"references/{p.name}" for p in refs}
    check(len(refs) > 0, f"references/ holds {len(refs)} file(s)")
    check(ref_names <= linked, "every reference file is linked from SKILL.md")
    check(all((SKILL_ROOT / link).is_file() for link in linked if link.startswith("references/")),
          "every references/ link in SKILL.md resolves")
    for reference in refs:
        ref_text = reference.read_text(encoding="utf-8")
        check(ref_text.lstrip().startswith("# "), f"{reference.name} starts with a heading")
        local_links = [
            m.split("#", 1)[0]
            for m in link_re.findall(ref_text)
            if not has_scheme.match(m) and not m.startswith("#")
        ]
        bad = [link for link in local_links if not (reference.parent / link).is_file()]
        check(not bad, f"{reference.name}: its {len(local_links)} local link(s) resolve")
        terms = REQUIRED_TOPIC_TERMS.get(reference.name, ())
        if reference.name == "sources.md":
            terms += (app_version, pi_pin)
        missing = [term for term in terms if term.lower() not in ref_text.lower()]
        check(not missing, f"{reference.name} covers its topic" + ("" if not missing else f" — {missing}"))

    print("pikit-doc: self-contained and not a host-path copy")
    all_text = "\n".join(p.read_text(encoding="utf-8") for p in [SKILL_FILE, *refs])
    host_paths = re.findall(r"(?i)(?:[A-Z]:\\|/d/workspace|/Users/|/home/nekooy)", all_text)
    check(not host_paths, f"no absolute repository path in the skill ({len(host_paths)} found)")
    image_banned = re.findall(r"pi/kit/mob|com\.termux", all_text)
    check(not image_banned, "no slash-app-id or old-package text the prefix rewrite/verifier would trip on")
    check("$PREFIX" in all_text and "$HOME" in all_text, "uses the on-phone $PREFIX/$HOME path vocabulary")
    check("TODO" not in all_text and "TBD" not in all_text, "no placeholder text left behind")

    print("pikit-doc: build wiring")
    check(builder.DOC_SKILL_NAME == "pikit-doc", "builder DOC_SKILL_NAME")
    check(builder.DOC_SKILL_SOURCE_ROOT.resolve() == SKILL_ROOT.resolve(),
          "builder DOC_SKILL_SOURCE_ROOT is this directory")
    check(builder.under_content(builder.DOC_SKILL_RELATIVE),
          "the skill is under a CONTENT_PATHS root (a content update replaces it)")
    check(builder.DOC_SKILL_RELATIVE.endswith("/skills/pikit-doc"),
          "the staged path is the package's skills/pikit-doc")
    try:
        with tempfile.TemporaryDirectory() as temporary:
            builder.install_web_extension(Path(temporary))
            package_file = Path(temporary) / builder.WEB_EXTENSION_RELATIVE / "package.json"
            package_data = json.loads(package_file.read_text(encoding="utf-8"))
            pi = package_data.get("pi") or {}
            check(pi.get("skills") == ["./skills"], "installed package.json declares pi.skills = ['./skills']")
            check(pi.get("extensions") == [f"./{builder.WEB_EXTENSION_ENTRY}"],
                  "installed package.json keeps pi.extensions")
            staged = Path(temporary) / builder.DOC_SKILL_RELATIVE
            check((staged / "SKILL.md").is_file(), "install_web_extension stages SKILL.md")
            staged_refs = sorted(p.name for p in (staged / "references").glob("*.md"))
            check(staged_refs == sorted(p.name for p in refs), "install_web_extension stages every reference")
    except Exception as error:  # noqa: BLE001
        check(False, f"install_web_extension could not run: {error}")

    skill_inputs = {f"tools/pikit-doc-skill/{p.relative_to(SKILL_ROOT).as_posix()}" for p in SKILL_ROOT.rglob("*.md")}
    actual_inputs = {name for name in build_apks.IMAGE_INPUTS if name.startswith("tools/pikit-doc-skill/")}
    check(actual_inputs == skill_inputs,
          f"IMAGE_INPUTS names every skill file ({len(skill_inputs)} files)"
          + ("" if actual_inputs == skill_inputs else f" — missing {sorted(skill_inputs - actual_inputs)}, extra {sorted(actual_inputs - skill_inputs)}"))
    tests_source = inspect.getsource(build_apks.run_tests)
    check("test-pikit-doc.py" in tests_source, "build-apks.py checks list runs test-pikit-doc.py")
    check("test-pikit-doc.mjs" in tests_source, "build-apks.py checks list runs test-pikit-doc.mjs")
    verifier = (REPO_ROOT / "tools" / "verify-runtime-image.py").read_text(encoding="utf-8")
    check("def check_doc_skill" in verifier and "check_doc_skill(content)" in verifier,
          "verify-runtime-image.py checks the built skill")
    baked = (REPO_ROOT / "docs" / "architecture" / "03-what-is-baked-in.md").read_text(encoding="utf-8")
    chat = (REPO_ROOT / "docs" / "architecture" / "17-work-and-chat.md").read_text(encoding="utf-8")
    check("pikit-doc" in baked and "pi.skills" in baked, "§3 documents the bundled skill")
    check("pikit-doc" in chat and "--no-skills" in chat, "§17 names the skill under --no-skills")

    print("pikit-doc: self-service settings and in-app links")
    settings_reference = (SKILL_ROOT / "references" / "settings.md").read_text(encoding="utf-8")
    settings_script = REPO_ROOT / "tools" / "pikit-settings.sh"
    check(settings_script.is_file(), "tools/pikit-settings.sh exists")
    check(
        "explicitly asks" in settings_reference
        and "pikit-settings set" in settings_reference
        and "pikit://settings/personalization" in settings_reference,
        "settings.md teaches explicit-request changes and the page links",
    )
    check("tools/pikit-settings.sh" in build_apks.IMAGE_INPUTS,
          "IMAGE_INPUTS names tools/pikit-settings.sh")
    check("bin/pikit-settings" in builder.CONTENT_PATHS,
          "bin/pikit-settings is in the content layer")
    prefix_patch = load_module("pikit_doc_prefix_patch", REPO_ROOT / "tools" / "prefix_patch.py")
    check(
        "bin/pikit-settings" in prefix_patch.NEVER_REWRITE
        and "share/pikit/pikit-settings.sh" in prefix_patch.NEVER_REWRITE,
        "prefix_patch protects the settings wrapper and script",
    )
    settings_link_source = (
        REPO_ROOT / "app/src/main/java/pi/kit/mob/ui/settings/SettingsLink.kt"
    ).read_text(encoding="utf-8")
    routes = sorted(set(re.findall(r"pikit://settings(?:/[a-z-]+)?", settings_reference)))
    missing_routes = []
    for route in routes:
        segment = route.removeprefix("pikit://settings").lstrip("/")
        if segment and f'"{segment}"' not in settings_link_source:
            missing_routes.append(route)
    check(not missing_routes, "every settings link in the skill is in SettingsLink's route table"
          + ("" if not missing_routes else f" — missing {missing_routes}"))
    try:
        with tempfile.TemporaryDirectory() as temporary:
            builder.install_settings_command(Path(temporary))
            staged = Path(temporary) / "share" / "pikit" / "pikit-settings.sh"
            wrapper = Path(temporary) / "bin" / "pikit-settings"
            check(
                staged.is_file() and wrapper.is_file()
                and "pikit-settings.request" in staged.read_text(encoding="utf-8")
                and "pikit-settings.values" in staged.read_text(encoding="utf-8"),
                "install_settings_command stages the script and its wrapper",
            )
    except Exception as error:  # noqa: BLE001
        check(False, f"install_settings_command could not run: {error}")

    print(f"\n{'PASS' if failures == 0 else 'FAIL'} — the bundled pikit-doc skill is well-formed and wired")
    return 0 if failures == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
