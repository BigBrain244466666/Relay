# Third-party software notices

This source package includes or uses third-party software. Original notices and licenses remain applicable. The license of the original Relay code is for its owner to choose; this file does not grant a license for that code.

- **Cobalt** (imputnet/cobalt): the embedded source archive is in `desktop/assets/cobalt-source.zip` (upstream source archive, API version 11.7.1). Relay carries local conversion and tunnel modifications in `desktop/assets/cobalt-ffmpeg.js` and `desktop/assets/cobalt-internal.js`; the launcher applies them at setup. Cobalt API source is AGPL-3.0; see its archive's license files and `licenses/Cobalt-AGPL-3.0.txt`. Upstream: https://github.com/imputnet/cobalt. Retain notices, mark modifications, and comply with corresponding-source and network-use provisions where applicable. Review whether the combined work requires a compatible license before publishing.
- **python-qrcode**: bundled `desktop/assets/qr-lib.zip` contains its original license; copy at `licenses/python-qrcode.txt`. https://github.com/lincolnloop/python-qrcode
- **ZXing core**: Android build dependency `com.google.zxing:core:3.5.3`, Apache-2.0. https://github.com/zxing/zxing
- **yt-dlp / EJS, FFmpeg / FFprobe, Deno, Python, Node.js, pnpm, pywebview, WebView2:** external dependencies installed or reused at runtime; their respective licenses and notices apply. These dependencies are not relicensed here. Review transitive dependencies and the specific FFmpeg build's license if distributing binaries or bundled runtimes.

This is not a comprehensive legal clearance. Review all dependencies, attribution obligations and licensing before public distribution. The project is for authorized personal media playback and transfers, not redistribution of unlicensed content.

## Android Full 5.3 native engine

- `io.github.junkfood02.youtubedl-android:library:0.18.1` (GPL-3.0): https://github.com/yausername/youtubedl-android/tree/0.18.1 ; release source https://github.com/yausername/youtubedl-android/archive/refs/tags/0.18.1.tar.gz ; build documentation: `BUILD_PYTHON.md` in that release. Full packages its Python, yt-dlp and QuickJS native runtime. No separate FFmpeg or aria2c library is included by Relay Android. Upstream source: https://github.com/yt-dlp/yt-dlp ; https://github.com/bellard/quickjs ; https://www.python.org/downloads/source/ . Transitive dependencies include Kotlin, AndroidX, Jackson and Commons IO. Their original licenses apply.
- These URLs and notices are not a complete corresponding-source offer. Before distributing Full APKs publicly, identify the exact bundled native/runtime revisions and build scripts, preserve upstream notices, and provide corresponding source as required by the applicable licenses. The Full APK should be treated as a test build until this review is completed.

## Relay Connect 5.7

- OkHttp 4.12.0 and Okio (Android WebSocket transport, Apache-2.0): https://github.com/square/okhttp and https://github.com/square/okio . Kotlin runtime is Apache-2.0; retain original transitive notices.
- websocket-client 1.9.0 (desktop dependency installed when Relay Connect is enabled, Apache-2.0): https://github.com/websocket-client/websocket-client .
- aiohttp (hosted broker, Apache-2.0): https://github.com/aio-libs/aiohttp . Its transitive dependency notices also apply.

## Android Full 5.9.3 playback engine

- AndroidX Media3 ExoPlayer 1.5.1 (Apache-2.0), including its PCM audio processor chain and Sonic time stretching. Source: https://github.com/androidx/media/tree/1.5.1 . Preserve upstream notices and license, including third-party notices for transitive dependencies.

## Android Full local speech

- [sherpa-onnx 1.12.23](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.12.23) under Apache 2.0, with ONNX Runtime under MIT. The Full package includes the JNI and runtime libraries. The upstream C and C++ API wrapper libraries are omitted.
- Optional [Whisper Tiny English model](https://huggingface.co/csukuangfj/sherpa-onnx-whisper-tiny.en) based on [OpenAI Whisper](https://github.com/openai/whisper) under MIT. The app checks file digests before running the downloaded model.
- License and notice text ships inside the Full APK in assets/notices and in the source under app/src/full/assets/notices in the Android project.

## Optional local audio processing in 5.20.0

Desktop separation installs [Demucs](https://github.com/facebookresearch/demucs) (MIT), [PyTorch and torchaudio](https://pytorch.org/) (BSD-style), NumPy and SoundFile in an isolated environment on request. The model weights and packages are downloaded from their respective distributors. Consult the installed packages and model documentation for their terms. No model weights are bundled with these builds.

Additional opt-in [Whisper](https://github.com/openai/whisper) (MIT) models come from [whisper.cpp](https://huggingface.co/ggerganov/whisper.cpp) and the sherpa-onnx [Base English](https://huggingface.co/csukuangfj/sherpa-onnx-whisper-base.en) and [Small English](https://huggingface.co/csukuangfj/sherpa-onnx-whisper-small.en) conversions.

## 5.20.1 audio separation

- Android bundles ONNX Runtime 1.17.1, Copyright (c) Microsoft Corporation, under the MIT license. See android/app/src/main/assets/onnxruntime-license.txt and onnxruntime-notices.txt, also included in the APK assets.
- Android uses MDX-Net (KUIELab) with [UVR MDX-Net Inst HQ 4](https://github.com/TRvlvr/model_repo/releases/tag/all_public_uvr_models) on request. The model is downloaded separately and adapted locally for shorter windows. The model publisher's terms apply.
- The optional desktop installer uses Astral uv when needed, PyTorch, torchaudio, Demucs 4.0.1, SoundFile and imageio-ffmpeg. These components, compatible Python builds, Microsoft runtimes and model weights are obtained separately under their respective terms.
