# Release process

The Android app is distributed as a GitHub Release asset (`nsg.apk`) next to a manifest the
in-app manual update check reads (`update-manifest.json`). No Play Store, no self-built update
server. iOS is distributed as source (see `ios/README.md`).

Releases are published from this fork only. Upstream [hurui200320/nsg](https://github.com/hurui200320/nsg)
has its own history and release process; the install link and update manifest here point at this
fork's Releases. See [Relationship to upstream](../README.md#relationship-to-upstream).

## 1. Version and tag

`android/app/build.gradle.kts` is the single source for the version:

```kotlin
versionCode = 6
versionName = "1.2.1"
```

- Bump **both** in one commit (`chore(android): bump version to 1.2.1`), push to the default branch.
- Add the user-visible changes to [`CHANGELOG.md`](../CHANGELOG.md) under the new version before
  tagging. The GitHub release notes repeat that section in Chinese and English.
- Tag the commit `v<versionName>` (with the `v`) and push the tag. The tag is a value, not a
  target for anything you haven't pushed:
  ```bash
  git tag v1.2.1 && git push origin v1.2.1
  ```
- The workflow refuses to build when the tag and `versionName` disagree or the tag isn't `vX.Y.Z`;
  fix the tag or version and retry, never delete a tag that already produced a release.

## 2. CI: tag push → draft Release

`.github/workflows/release.yml` runs on `v*` tags only:

1. Validates the tag against `versionName`/`versionCode`.
2. Builds and signs `app-release.apk` with the repository secrets (`KEYSTORE_BASE64`,
   `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`), verifies it with `apksigner` and `zipalign`.
3. Renames it to `nsg.apk`, generates `update-manifest.json` with
   `bun run scripts/release/manifest.ts` (url, size, sha256 of that exact APK).
4. Creates a **draft** GitHub Release with both files. Nothing is visible to users yet, and
   `releases/latest/download/...` keeps pointing at the last published release.

If the run fails, fix and re-run the failed job from the Actions page; do not retag.

## 3. Release notes and publish (maintainer, `gh` CLI)

Wait for the run (`gh run watch <run-id> --exit-status`), then write the notes file following
the copy rules in §4 and publish the draft:

```bash
gh release edit v1.2.1 --notes-file temp/release/notes.md --draft=false --latest
```

Notes file format: plain Markdown, two sections (Chinese first, English second), each a
short bullet list of what the user can observe, mirroring the matching `CHANGELOG.md` entry.
Wrap the two sections with the literal lines `更新内容:` and `Updates:` — the app's manifest
generator strips those wrapper lines:

```markdown
更新内容:

- 修复相机休眠时唤醒失败的问题
- 定位发送频率在省电模式下更低

Updates:

- Fixed waking a sleeping camera
- Lower location send cadence in power saver mode
```

Rules:

- One change per line, describe the result, no file paths / class names / thresholds.
- Keep it to a screen: at most 10 bullets per section; merge small fixes into one line.
- No section headers other than `更新内容:` / `Updates:`; no "安装" section (the APK is attached).

After publishing, refresh the manifest's `notes` so the in-app dialog shows the same text
(CI generated it with empty notes, which makes the app link to the release page instead):

```bash
bun run scripts/release/manifest.ts --version 1.2.1 --code 6 --apk temp/release/nsg.apk \
    --notes-file temp/release/notes.md --out temp/release/update-manifest.json
gh release upload v1.2.1 temp/release/update-manifest.json --clobber
```

Download the APK first with `gh release download v1.2.1 -p nsg.apk -D temp/release`.
The `sha256` stays the same as long as the APK is unchanged.

## 4. What the app does with the manifest

- `About → Updates → Check` fetches `https://github.com/Chilfish/nsg/releases/latest/download/update-manifest.json`
  (no GitHub API, so no rate limit). Nothing runs automatically.
- If `versionName` is newer (semver) than `BuildConfig.VERSION_NAME`, a release-notes teaser and
  a **Download** button appear. Tapping the teaser opens an in-window dialog (predictive back,
  pinned header/footer, scrollable Markdown body) that renders the notes (headings, lists,
  bold/italic/code, links) and keeps the same **Download / Cancel / Install update** action plus
  the full APK URL as a fallback. The APK goes through `DownloadManager` into
  `Android/data/info.skyblond.nsp/files/Download/updates/`, is checked against `sha256`, then
  **Install update** opens the system installer (the user grants "install unknown apps" once).
- Bilingual notes (Chinese bullets then English bullets) are split by script and shown behind a
  `中文 / English` switch, defaulting to the system language; a version that only has one language
  falls back to it.
- When the app is several versions behind, the manifest's `previousVersions` (written from the
  version headings in `CHANGELOG.md`) lets the checker fetch each skipped release's published
  `update-manifest.json` and merge its notes. The dialog lists versions newest first, labelled
  with a pill on older sections. A missing or note-less older manifest is skipped silently.
- The last check result is cached locally; a failed re-check keeps the previous result and shows
  the error next to it.
- Do not rename manifest fields: `versionName`, `versionCode`, `tag`, `publishedAt`, `notes`,
  `apk { name, url, size, sha256 }`. Optional additive fields: `previousVersions` (semver strings)
  and `history` (`[{ versionName, notes }]`, written by the app into the cache). `tag` must equal
  `v<versionName>` and `url` must be HTTPS; the app rejects manifests that break either rule.

## 5. Signing key

- One keystore, generated locally, stored base64 in `KEYSTORE_BASE64` (with the store/key
  passwords and alias secrets listed in `android/README.md`). Keep an offline copy: **losing it
  means installed devices can never update**.
- The app is pre-public-release; a single key for this self-signed distribution is enough.
  Switching keys later requires uninstalling the old app.
