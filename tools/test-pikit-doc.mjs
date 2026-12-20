/**
 * Drives the vendored pi over RPC to prove the bundled pikit-doc skill is really
 * discovered — and really switched off by `--no-skills`.
 *
 * A static reading of `pi.skills` would only agree with our own interpretation.
 * This starts pi 1.10.0 itself, with a scratch agent directory whose `settings.json`
 * registers one local package carrying `skills/pikit-doc`, and reads the
 * `get_commands` response: the skill appears as `skill:pikit-doc` without flags,
 * disappears with `--no-skills` (and with the full chat set, `--no-skills
 * --no-extensions`), and comes back only when `--skill` names it explicitly —
 * which neither chat nor title generation ever does.
 *
 * It uses the build cache's vendored pi and the repository's own skill source, and
 * skips cleanly on a machine that has not built a runtime image. Run from the
 * repository root:
 *
 *     node tools/test-pikit-doc.mjs
 */

import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { cpSync, existsSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const PI_ROOT = join(ROOT, ".runtime-build", "cache", "pi");
const CLI = join(PI_ROOT, "node_modules", "@earendil-works", "pi-coding-agent", "dist", "bundle", "cli.js");
const SKILL_ROOT = join(ROOT, "tools", "pikit-doc-skill");

if (!existsSync(CLI) || !existsSync(join(SKILL_ROOT, "SKILL.md"))) {
  console.log("pikit-doc discovery: skipped (no vendored pi or skill source in .runtime-build)");
  process.exit(0);
}

/** A scratch local package that mirrors the pikit-web package's `pi.skills` field. */
function stagePackage(directory) {
  const pkg = join(directory, "pkg");
  cpSync(SKILL_ROOT, join(pkg, "skills", "pikit-doc"), { recursive: true });
  writeFileSync(
    join(pkg, "package.json"),
    JSON.stringify({
      name: "pikit-web",
      version: "1.0.0",
      private: true,
      type: "module",
      pi: { skills: ["./skills"] },
    }),
  );
  return pkg;
}

function runGetCommands({ directory, packageDir, extraArgs }) {
  const agentDir = join(directory, "agent");
  const home = join(directory, "home");
  mkdirSync(agentDir, { recursive: true });
  mkdirSync(home, { recursive: true });
  // This is the registration settingsWithPiDefaults writes on a real launch: a
  // plain absolute local path is pi's documented package source.
  writeFileSync(join(agentDir, "settings.json"), JSON.stringify({ packages: [packageDir] }));

  const args = [CLI, "--mode", "rpc", "--offline", "--no-session", "--approve", ...extraArgs];
  return new Promise((resolveRun, reject) => {
    const child = spawn(process.execPath, args, {
      cwd: directory,
      env: {
        ...process.env,
        HOME: home,
        USERPROFILE: home,
        HOMEDRIVE: home.slice(0, 2),
        HOMEPATH: home.slice(2),
        PI_CODING_AGENT_DIR: agentDir,
      },
      stdio: ["pipe", "pipe", "pipe"],
    });
    let stdout = "";
    let stderr = "";
    let settled = false;
    const timer = setTimeout(() => finish(new Error(`pi did not answer get_commands; stderr:\n${stderr}`)), 30_000);

    function finish(error, result) {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      try {
        child.stdin.end();
      } catch {
        // Already closed.
      }
      setTimeout(() => {
        try {
          child.kill();
        } catch {
          // Already gone.
        }
      }, 1_000).unref();
      if (error) reject(error);
      else resolveRun(result);
    }

    child.stdout.on("data", (chunk) => {
      stdout += chunk;
      for (const line of stdout.split("\n")) {
        if (!line.trim()) continue;
        try {
          const record = JSON.parse(line);
          if (
            record.type === "response" &&
            record.command === "get_commands" &&
            record.success === true
          ) {
            finish(null, record.data?.commands ?? []);
          }
        } catch {
          // A partial line; the next chunk completes it.
        }
      }
    });
    child.stderr.on("data", (chunk) => {
      stderr += chunk;
    });
    child.on("exit", (code) => {
      if (!settled) finish(new Error(`pi exited (${code}) before answering; stderr:\n${stderr}`));
    });
    child.stdin.write(`${JSON.stringify({ id: "pikit-doc-1", type: "get_commands" })}\n`);
  });
}

async function main() {
  const directories = [];
  try {
    for (const [label, extraArgs, expectPresent] of [
      ["a registered package declares pi.skills", [], true],
      ["--no-skills hides the package skill", ["--no-skills"], false],
      ["the chat flag set hides it too", ["--no-skills", "--no-extensions"], false],
      ["--no-skills --skill still loads the explicit path", ["--no-skills", "--skill", join(SKILL_ROOT, "SKILL.md")], true],
    ]) {
      const directory = mkdtempSync(join(tmpdir(), "pikit-doc-discovery-"));
      directories.push(directory);
      const packageDir = stagePackage(directory);
      const commands = await runGetCommands({ directory, packageDir, extraArgs });
      const present = commands.some((command) => command.name === "skill:pikit-doc" && command.source === "skill");
      if (expectPresent) {
        assert.ok(present, `${label}: skill:pikit-doc must be listed`);
        const found = commands.find((command) => command.name === "skill:pikit-doc");
        assert.equal(found.source, "skill");
        assert.match(found.description, /PiKit/);
      } else {
        assert.ok(!present, `${label}: skill:pikit-doc must NOT be listed`);
        assert.ok(!commands.some((command) => command.source === "skill"), `${label}: no skill may be listed`);
      }
      console.log(`pikit-doc discovery ${label}: ${present ? "listed" : "absent"}`);
    }
    console.log("pikit-doc discovery: package pi.skills works, --no-skills hides it, --skill is explicit only");
  } finally {
    for (const directory of directories) {
      try {
        rmSync(directory, { recursive: true, force: true });
      } catch {
        // A leftover temp directory is not a test failure.
      }
    }
  }
}

main().catch((error) => {
  console.error(`pikit-doc discovery: FAILED — ${error.message}`);
  process.exit(1);
});
