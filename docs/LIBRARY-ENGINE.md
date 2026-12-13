# Relay 5.10.1 library engine

## Before installing

Keep your working previous installer and create an independent music backup. This is the first file-library release, not a destructive conversion. No source storage is automatically erased during migration. Test with a small library first. Android signing keys and package IDs are unchanged; do not uninstall.

## Desktop (Windows/macOS)

The local host serves saved audio from `~/Music/Relay/Songs` and stores the track index in `~/Music/Relay/library.sqlite`. The file contents are copied in bounded chunks, flushed to disk, re-read and SHA-256 verified before the index transaction commits. The original IndexedDB entry is retained. At startup, native tracks are merged by ID with legacy IndexedDB records; an interrupted migration is retried on the next startup. A failed copy stays in IndexedDB and the Settings status reports the failure. Disk files use a track-ID hash and a content hash; their extension comes from the source MIME where known. Explicit removals are unindexed and moved to `Removed` where possible. Files from previous content versions may also remain in Songs. You may need additional free space for the old and new copies. Do not remove the original WebView profile until you have verified all songs and exported independent backups.

The library endpoint is restricted to the local Relay host. Paired browsers retain their own storage. Settings shows the library path. To use a different root, set the `RELAY_MUSIC_DIR` environment variable before launching Relay. To move an existing library, completely quit Relay, copy the entire library directory (including SQLite index), verify it, set the variable to the destination, then start Relay. Keep the old directory until playback is verified. Do not use concurrent Relay installations on the same folder.

The SQLite index stores track metadata and playlist memberships. Some other UI state (favorites/history, imported playlist ordering, settings and lyrics) still uses browser storage. Full state migration and index rebuild are not implemented yet. If rolling back to 5.9.x, pre-existing IndexedDB songs remain; new disk-only songs may need to be scanned/imported in the old version. The actual audio stays on disk.

## Android

Settings > Shared music folder > Choose folder. Select or create Music/Relay in the system folder picker. Relay writes separate files and verifies the SHA-256 of each shared copy; future saves are copied while the folder permission remains active. Copy again retries if needed. The private playback directory remains the primary library; shared copies are independent and are not removed when deleting a private track. They survive normal uninstallation when the selected directory is outside the app's private files. Choose a local shared directory, not an app-specific directory. This uses the Storage Access Framework to support older Android releases as well as modern ones. No new storage permissions are needed. It is a copy-first stage, not a full MediaStore playback migration. Use the existing verified ZIP export for portable track metadata. Existing backup format limits (500 tracks per complete backup) still apply; very large Android libraries need a future backup-format upgrade.

## Web / GitHub Pages

If browser supports writable OPFS files, Relay copies old IndexedDB audio, verifies the bytes in bounded chunks, and uses OPFS for new saves. If unavailable, IndexedDB remains the storage backend. Settings > Request persistent browser storage asks the browser to protect this origin's storage. Both OPFS and IndexedDB are still controlled by the browser and can be removed by clearing site data. The web app never stores users' music on GitHub. Export all uses a folder picker where supported; otherwise the standalone web app creates a ZIP (up to 1 GB) containing audio and a JSON metadata manifest. Keep it outside browser storage. Extract and import the audio files to recover them; automatic re-import of the JSON manifest is not implemented. Large libraries may need individual or folder exports. Actual Safari behavior and platform quota limits must be tested.

## Storage limits

A limit is now a cap on new saved audio, not permission to delete music. Lowering it below existing usage keeps existing tracks. Actual free space, old copies and filesystem/browser quotas still apply. This release does not yet distinguish a separately managed temporary cache from permanently saved audio; auto-saved tracks are protected as saved music too.
