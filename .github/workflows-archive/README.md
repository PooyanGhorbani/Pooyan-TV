# Archived workflows

These per-version validation/debug workflows were consolidated into `.github/workflows/ci.yml` in v0.9.0.
GitHub does not run files in this folder. Their behaviour is covered as follows:

| Archived | Now covered by |
|---|---|
| ui-phase1-check, ui-phase2-details, ui-v080-ultimate-cinema | `ci.yml` jobs `worker`, `android` (+ manual `emulator-dpad`) |
| v080/v082-debug-apk, v083-catalog-sort, v084-updater-preview | `ci.yml` job `android` (debug APK) |
| v085-cinema-preview (v0.8.9 preview, persistent signing key, SHA-256) | `ci.yml` job `android` — same secrets, same verification steps |

Release pipelines remain untouched in `.github/workflows/`: `build-apk.yml`, `build-v070.yml`, `build-v071.yml`, `build-v075.yml`.
To revive one, rename `*.yml.disabled` back to `*.yml` and move it to `.github/workflows/`.
