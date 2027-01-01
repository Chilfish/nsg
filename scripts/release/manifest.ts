#!/usr/bin/env bun
/**
 * Builds `update-manifest.json` for a release: the file Android's manual update check reads.
 *
 * The manifest is the single source the app trusts (version, notes, apk url/size/sha256).
 * It is published as a release asset next to `nsg.apk`, so the app can fetch
 * `releases/latest/download/update-manifest.json` without the GitHub API or its rate limits.
 *
 * Usage:
 *   bun run scripts/release/manifest.ts --version 1.0.4 --code 5 --apk dist/nsg.apk --out dist/update-manifest.json
 *   bun run scripts/release/manifest.ts --version 1.0.4 --code 5 --apk dist/nsg.apk --notes-file notes.md
 *
 * --notes-file is optional (CI runs without it: the app shows "see the release page" when
 * notes are empty; the maintainer can regenerate the manifest locally with notes after
 * publishing and re-upload the asset).
 */
import { createHash } from "node:crypto";
import { existsSync, readFileSync, statSync, writeFileSync } from "node:fs";
import { dirname, resolve } from "node:path";

interface Args {
  version: string;
  code: number;
  apk: string;
  notesFile: string | null;
  repo: string;
  out: string;
}

function fail(message: string): never {
  console.error(`manifest: ${message}`);
  process.exit(1);
}

function parseArgs(argv: string[]): Args {
  const values: Record<string, string> = {};
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (!arg.startsWith("--")) fail(`Unexpected argument: ${arg}`);
    const next = argv[i + 1];
    if (next === undefined || next.startsWith("--")) fail(`Missing value for ${arg}`);
    values[arg.slice(2)] = next;
    i++;
  }
  const version = values.version?.replace(/^v/, "");
  if (!version || !/^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?$/.test(version)) {
    fail(`--version must be semver like 1.0.4 (got ${values.version ?? "nothing"})`);
  }
  const code = Number(values.code);
  if (!Number.isInteger(code) || code <= 0) {
    fail(`--code must be a positive integer (got ${values.code ?? "nothing"})`);
  }
  if (!values.apk) fail("--apk is required");
  const apkPath = resolve(values.apk);
  if (!existsSync(apkPath)) fail(`APK not found: ${apkPath}`);
  const notesFile = values["notes-file"] ? resolve(values["notes-file"]) : null;
  if (notesFile && !existsSync(notesFile)) fail(`notes file not found: ${notesFile}`);
  const out = resolve(values.out ?? "dist/update-manifest.json");
  if (!existsSync(dirname(out))) fail(`output directory does not exist: ${dirname(out)}`);
  const repo = values.repo ?? "Chilfish/nsg";
  return { version, code, apk: apkPath, notesFile, repo, out };
}

function sha256(path: string): string {
  return createHash("sha256").update(readFileSync(path)).digest("hex");
}

/**
 * Strips the bilingual wrapper headings ("更新内容:" / "Updates:") so the same file can be
 * passed to `gh release edit --notes-file` as the release body. Only a heading followed by
 * a blank line and a bullet list counts as a wrapper; "更新内容:" inside a sentence stays.
 */
function releaseBodyFromNotes(notes: string): string {
  const lines = notes.replace(/\r\n/g, "\n").split("\n");
  const isWrapperHeading = (index: number) =>
    /^(更新内容|Updates|Release notes)\s*[:：]?$/i.test(lines[index].trim()) &&
    (lines[index + 1] ?? "").trim() === "" &&
    /^\s*[-*]/.test(lines[index + 2] ?? "");
  const out: string[] = [];
  for (let i = 0; i < lines.length; i++) {
    if (isWrapperHeading(i)) {
      i++; // skip the heading and its blank line; the loop skips the rest
      continue;
    }
    out.push(lines[i]);
  }
  return out.join("\n").trim();
}

export function buildManifest(args: Args) {
  const apkName = "nsg.apk";
  const notes = args.notesFile
    ? releaseBodyFromNotes(readFileSync(args.notesFile, "utf8"))
    : "";
  return {
    versionName: args.version,
    versionCode: args.code,
    tag: `v${args.version}`,
    publishedAt: new Date().toISOString(),
    notes,
    apk: {
      name: apkName,
      url: `https://github.com/${args.repo}/releases/download/v${args.version}/${apkName}`,
      size: statSync(args.apk).size,
      sha256: sha256(args.apk),
    },
  };
}

if (import.meta.main) {
  const args = parseArgs(process.argv.slice(2));
  const manifest = buildManifest(args);
  writeFileSync(args.out, JSON.stringify(manifest, null, 2) + "\n", "utf8");
  console.log(
    `manifest: wrote ${args.out} (${manifest.versionName}, code ${manifest.versionCode}, ${manifest.apk.size} bytes)`,
  );
}
