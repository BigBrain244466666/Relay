# Apple platforms (experimental)

## macOS
Extract `Relay-macOS.zip` and move Relay Music.app to Applications. It is an unsigned, unnotarized beta app bundle, not a Windows EXE. Install Homebrew from https://brew.sh/ if needed, then run `brew install python ffmpeg deno`. First launch creates a local Python environment and installs pywebview and yt-dlp, so an internet connection is needed. Subsequent launches reuse the environment. Only open software you trust; signing/notarization is not included. macOS uses the native Cocoa/WebKit webview rather than Edge. This build uses the local media provider; Cobalt auto-setup and Windows transfer dialogs are not ported. Data/logs: `~/Library/Application Support/Relay Music/`. Update dependencies manually with `~/Library/Application\ Support/Relay\ Music/venv/bin/python -m pip install -U 'yt-dlp[default]'`.

## iPhone / iPad (private web app, not an IPA)
APK files are Android-only. The existing Relay web interface can be installed on iPhone/iPad through Safari. It needs a reachable Relay host for YouTube search/retrieval, but local imports and cached audio can work offline subject to iOS storage eviction. iOS playback/streaming/background restrictions are not yet device-tested.

1. Connect the computer and iPhone to your private Tailscale network. Restrict tailnet access to trusted devices. Do not use Funnel or public port forwarding.
2. In Relay Desktop select Send to phone > Connect Wi-Fi to enable the encrypted paired server and generate a one-use pairing code.
3. On the host, use `tailscale serve --bg https+insecure://localhost:8766`. Enable tailnet HTTPS if prompted. This special scheme permits the self-signed certificate only on the local proxy-to-Relay leg; Safari receives a publicly trusted HTTPS certificate for the private tailnet hostname. Do not proxy port 8765 (the desktop admin interface). If Serve is already configured, inspect `tailscale serve status` before changing it.
4. Open the HTTPS `.ts.net` URL printed by Serve in Safari on the phone. Enter the pairing code shown in Relay (also in the desktop invite URL after `#pair=`), then tap Pair this device. In Safari use Share > Add to Home Screen and Open as Web App if offered. If the installed web app does not inherit the cookie, generate a new pairing code and pair again inside the app.
5. Test local audio first, then authorized streaming. Safari may refuse progressive streams with unknown length or require another tap after loading; save authorized audio for offline playback instead. WebKit background playback and cache persistence are platform-dependent.

Native standalone iOS with an embedded extraction engine is not included. A native app needs an Xcode project, Apple signing and provisioning for device installation, and distribution review. A macOS .app is not an iOS app.

## Standalone iOS web edition (no PC)
The release also contains `Relay-iOS-Web.zip`, a static HTTPS web app with Openverse search, related recommendations, local file import, authorized direct audio links, cached playback, repeat and playback speed. Extract the web files and publish them to a static HTTPS host, e.g. a separate GitHub Pages repository. Add that site to the iPhone Home Screen. It does not retrieve YouTube audio independently, and remote file caching requires the source server to allow CORS. No personal data or media should be included in the hosted files. This is not an App Store app or an IPA. The host-connected mode above is the option for YouTube search/retrieval. No live iOS browser test has been performed.

### GitHub Pages installation for Relay users

For the existing release workflow, enable Pages in repository Settings → Pages, select GitHub Actions as the source, and set Actions repository variable `RELAY_PAGES` to `true`. Push a version tag. After the deploy job succeeds, open its reported HTTPS site URL in Safari, choose Share → Add to Home Screen, then Open as Web App if offered. Keep the same URL for future releases to preserve browser storage. A ZIP or APK is not directly installable on iOS. The standalone site does not include the PC backend.
