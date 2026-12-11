# Third-party software notices

This source package includes or uses third-party software. Original notices and licenses remain applicable. The license of the original Relay code is for its owner to choose; this file does not grant a license for that code.

- **Cobalt** (imputnet/cobalt): the embedded source archive is in `desktop/assets/cobalt-source.zip` (upstream source archive, API version 11.7.1). Relay carries local conversion and tunnel modifications in `desktop/assets/cobalt-ffmpeg.js` and `desktop/assets/cobalt-internal.js`; the launcher applies them at setup. Cobalt API source is AGPL-3.0; see its archive's license files and `licenses/Cobalt-AGPL-3.0.txt`. Upstream: https://github.com/imputnet/cobalt. Retain notices, mark modifications, and comply with corresponding-source and network-use provisions where applicable. Review whether the combined work requires a compatible license before publishing.
- **python-qrcode**: bundled `desktop/assets/qr-lib.zip` contains its original license; copy at `licenses/python-qrcode.txt`. https://github.com/lincolnloop/python-qrcode
- **ZXing core**: Android build dependency `com.google.zxing:core:3.5.3`, Apache-2.0. https://github.com/zxing/zxing
- **yt-dlp / EJS, FFmpeg / FFprobe, Deno, Python, Node.js, pnpm, pywebview, WebView2:** external dependencies installed or reused at runtime; their respective licenses and notices apply. These dependencies are not relicensed here. Review transitive dependencies and the specific FFmpeg build's license if distributing binaries or bundled runtimes.

This is not a comprehensive legal clearance. Review all dependencies, attribution obligations and licensing before public distribution. The project is for authorized personal media playback and transfers, not redistribution of unlicensed content.
