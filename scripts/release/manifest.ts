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
  changelog: string | null;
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
  const changelog = values.changelog ? resolve(values.changelog) : resolve("CHANGELOG.md");
  if (values.changelog && !existsSync(changelog)) fail(`changelog not found: ${changelog}`);
  const out = resolve(values.out ?? "dist/update-manifest.json");
  if (!existsSync(dirname(out))) fail(`output directory does not exist: ${dirname(out)}`);
  const repo = values.repo ?? "Chilfish/nsg";
  return { version, code, apk: apkPath, notesFile, changelog: existsSync(changelog) ? changelog : null, repo, out };
}

/** SemVer-ish precedence: numeric core first, then prerelease (release > prerelease). */
function compareSemver(a: string, b: string): number {
  const parse = (value: string) => {
    const hyphen = value.indexOf("-");
    const core = (hyphen >= 0 ? value.slice(0, hyphen) : value).split(".").map(Number);
    return { core, pre: hyphen >= 0 ? value.slice(hyphen + 1) : null };
  };
  const x = parse(a);
  const y = parse(b);
  for (let i = 0; i < Math.max(x.core.length, y.core.length); i++) {
    const diff = (x.core[i] ?? 0) - (y.core[i] ?? 0);
    if (diff !== 0) return diff;
  }
  if (x.pre === y.pre) return 0;
  if (x.pre === null) return 1;
  if (y.pre === null) return -1;
  return x.pre.localeCompare(y.pre);
}

/**
 * Versions listed in the changelog before `version`, newest first. The app uses these to fetch
 * each skipped release's manifest and merge its notes into the update dialog.
 */
function previousVersionsFromChangelog(changelogPath: string | null, version: string): string[] {
  if (!changelogPath) return [];
  const text = readFileSync(changelogPath, "utf8");
  const versions = [...text.matchAll(/^##\s+v?(\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?)\b/gm)]
    .map((match) => match[1])
    .filter((candidate) => compareSemver(candidate, version) < 0);
  return [...new Set(versions)].sort((a, b) => compareSemver(b, a));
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
    previousVersions: previousVersionsFromChangelog(args.changelog, args.version),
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
