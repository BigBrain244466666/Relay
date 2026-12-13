# Relay release updates

## Publish
1. Bump desktop server, launcher, release UI, release JSON, Android versionCode/versionName, macOS plist, SW cache and scripts together. Commit `docs/releases/<version>.md` with concise human-readable changes.
2. Push main and verify CI. Create and push the matching `vX.Y.Z` tag. CI publishes the versioned release assets and notes. App checks use the published release list (including prereleases), not CI artifacts.
3. Keep GitHub account and signing credentials secure. Never embed private keystores or tokens in app source.

## Android signing (one-time)
Existing installed APK and the next APK must be signed with the same key. GitHub's ephemeral debug key normally changes between runners. If you already have a signing key used by an installed APK, use that exact key. Otherwise create a dedicated key for future builds, store it securely offline, and plan a one-time migration for any incompatible previous APK. Export/back up your music before changing signing identity. Never uninstall as part of an update.

Example (Java keytool; prompts for password):
```
keytool -genkeypair -keystore relay-release.keystore -alias relay -keyalg RSA -keysize 2048 -validity 10000
```
Set repository Settings > Secrets and variables > Actions > repository secrets:
- RELAY_KEYSTORE_BASE64: base64 of the binary keystore, single line
- RELAY_STORE_PASSWORD
- RELAY_KEY_ALIAS
- RELAY_KEY_PASSWORD
On PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path .\relay-release.keystore)))`.
For local builds, set RELAY_KEYSTORE (absolute path), RELAY_STORE_PASSWORD, RELAY_KEY_ALIAS and RELAY_KEY_PASSWORD in the shell environment before running Build-APK. CI without secrets still builds debug APKs, but cross-build updates are not assured. Android will reject a mismatched key before installation. Android schedules network-constrained periodic update checks with JobScheduler; notifications require permission and scheduling is controlled by the OS. On first update allow installation from Relay in Android settings and confirm the system installer. This is a normal in-place update, not an uninstall/reinstall.

## iOS/Web
The iOS edition is a web app, not a native IPA. A browser cannot install a ZIP into its own hosted origin. Host the extracted site over HTTPS and update the same origin at each release. For automatic GitHub hosting, set repository Settings > Pages > Source to GitHub Actions, then set Actions repository variable `RELAY_PAGES` to `true`. Release workflow deploys the web artifact after successful release publication. Install the app from that site's URL. Existing installations on another origin cannot migrate automatically; preserve their storage by deploying to that origin. Service-worker activation is deferred until approval while the current app is open; browser lifecycle may activate an update automatically if all old tabs close. IndexedDB is not cleared. If a new release is published but not deployed, the UI links to it instead of falsely claiming to install it.

## Desktop
The Windows updater replaces the original EXE, not its local data directory. macOS replaces its `.app` bundle only if writable; read-only disk images and protected installation locations are not supported. macOS package remains experimental and is not notarized. The updater stages in the executable/bundle directory, validates asset digest and size, waits for the launcher to exit, and leaves the previous binary or bundle in the `.relay-update-*` directory for recovery. Do not delete this backup until the new app opens successfully. Release integrity uses the authenticated GitHub HTTPS API and SHA-256 digest (not an independent code signature). Windows and macOS should be tested on real systems.

## Skipped versions (5.9.7 onward)
The update dialog lists published non-draft numeric versions strictly newer than the installed version and no newer than the selected compatible target, newest first. Intermediate releases need not contain an asset for the current platform; only the target must. Only the target is downloaded. All platforms read up to ten pages of 100 releases; exceptionally long history/notes are marked incomplete rather than silently omitted. The first 5.9.6 → 5.9.7 upgrade tests the existing updater. A client on 5.9.7 or later must skip at least one subsequently published version to test combined notes live.

## Manual check (5.9.8)
Settings → Check for updates bypasses the automatic check interval, reports current/no connection/errors, and reopens a deferred release.

## Recovery (5.9.11)
Windows/macOS: Settings → Recovery → Roll back to the previous version. This copies a compatible local backup into a new staging directory, validates recorded SHA-256 fingerprints, exits the launcher, replaces only the application and restarts. The previous app, music and profile are retained. A one-off legacy backup from a 5.9.10 updater is offered only if unique; its original destination/hash were not recorded, so the confirmation shows its path. If installed manually with no backup, use GitHub Releases to obtain the last working version. If Relay cannot launch, fully quit it (including the tray), then copy the retained `previous` executable from the matching `.relay-update-*` folder to the original executable path (rename it with `.exe`); on macOS copy the previous app bundle back as `Relay Music.app`. Keep a copy of both versions. Never delete the application data folder. Do not clear IndexedDB. Recovery does not guarantee a future older version can understand a changed database schema; 5.9.11 does not change the schema. Automatic prompt for the version being rolled back is deferred in the existing profile, but manual update checks still work.

Android: normal consumer installs cannot downgrade to an older versionCode, even with the same key. Publish a forward recovery build from the last working source using a higher versionCode and the same signing key. Do not uninstall or clear storage. The Recovery entry explains this. iOS/Web: the site owner must redeploy working code at the same HTTPS origin as a new version. Cached app-shell rollback is not guaranteed. Do not reset browser data.

### Android library protection (5.9.13+)
Before updating a phone with saved audio, open Settings → Back up saved music, choose a location outside the Relay app (for example Downloads or a removable drive), and keep the resulting ZIP. Pause playback and transfers while creating a backup. Relay reads the ZIP back, checks every audio checksum and the completion marker, and records the current audio snapshot. The update flow checks it again before opening the Android package installer. A changed library requires a fresh backup. This is a music backup, not a full backup of credentials, app settings or downloaded captions. Keep a second copy on a computer. If Android data is reset, reinstall the same signed edition, set a sufficient storage limit, and use Settings → Restore music backup; import is non-evicting and validates audio. If the index disappears but audio files remain, Settings → Recover unindexed audio indexes readable files (titles may be generic). Normal APK upgrades should preserve private data, but manual installation, OS resets and uninstalling are outside Relay's control. Do not remove the old app. Do not publish a tagged release without persistent signing credentials.
