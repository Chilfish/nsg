# Release scripts

## `manifest.ts`

Generates `update-manifest.json`, the file the Android app's manual update check reads
(`releases/latest/download/update-manifest.json`). CI runs it right after signing so the
manifest's `url`, `size` and `sha256` always describe the APK uploaded in the same run.

```bash
bun run scripts/release/manifest.ts --version 1.0.4 --code 5 --apk dist/nsg.apk --out dist/update-manifest.json
```

- `--version` semver without `v` (tag becomes `v<version>`); `--code` must be a positive int.
- `--apk` path to the signed APK (hashed and measured).
- `--notes-file` optional; wrapper lines `更新内容:` / `Updates:` followed by a bullet list are
  stripped so the same text can be used as the GitHub release body.
- `--changelog` optional, defaults to `CHANGELOG.md` in the repo root; its `## <version>`
  headings become `previousVersions` (newest first) so the app can fetch skipped versions' notes.
- `--out` defaults to `dist/update-manifest.json`; `--repo` defaults to `Chilfish/nsg`.

The manifest is a contract with the app: `versionName`, `versionCode`, `tag` (must equal
`v<versionName>`), `publishedAt`, `notes`, `previousVersions`, `apk { name, url, size, sha256 }`.
Don't rename or remove fields; add new ones only when the app learns to read them.
