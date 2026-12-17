# Phoenix AI

Run open-source AI models on your own Windows PC or Android phone. Pick a model, Phoenix downloads it, and you chat with it, talk to it out loud, and (on Windows) have it make pictures and short videos. Nothing you type or say leaves your device.

**[Download the latest installer](https://github.com/NolanBetter/phoenix-ai/releases/latest)** (`PhoenixAI-Setup-<version>.exe`). It installs just for you, with no administrator prompt, and updates itself after that.

> Windows may say "Windows protected your PC" the first time, because the installer isn't code-signed yet. Click **More info**, then **Run anyway**. Updates after that don't show the warning.

**On an Android phone**, open the same page on the phone and tap `PhoenixAI-<version>.apk`. Android asks to allow installing apps from your browser the first time; allow it, then tap **Install**. Phoenix updates itself after that (see [Phone app](#phone-app)).

## How it works

- **The engine** is [llama.cpp](https://github.com/ggml-org/llama.cpp)'s `llama-server`. On first launch Phoenix downloads the official Windows Vulkan build from GitHub. Vulkan runs on NVIDIA, AMD and Intel graphics cards, and falls back to the processor when there isn't one.
- **Models** come from Hugging Face. There's a curated list (Qwen 3.5, Gemma 4, gpt-oss, Qwen 3 Coder Next and more), plus search for any other GGUF chat model. Downloads resume if interrupted and are checked against Hugging Face's SHA-256 checksum. Phoenix keeps up to 5 models and 10 chats (`MaxModels` and `MaxChats` in `backend/app.go`). The voice helpers below don't count toward the 5.
- **Big downloads**: if a download would take more than a quarter of the free space on the drive, Phoenix asks first.
- **Running a model**: Phoenix starts `llama-server` hidden in the background on a random local port with a random per-run key, and llama.cpp fits the model to your graphics card's memory automatically. If the graphics card can't load it, Phoenix retries on the processor. The engine is tied to Phoenix with a Windows job object, so it closes when Phoenix closes, even after a crash.
- **Files in chats**: the + button (or dropping files on the window, or pasting a screenshot) adds pictures, PDFs, Word documents and text or code files to a message, up to 10 at a time. Phoenix keeps its own copy in the chat's folder. Pictures are shrunk to 1280 pixels and sent as images to models that can see (the ones marked "Sees images", which download a small image-support file next to the model); everything else is turned into text the model reads.
- **Pictures and videos**: pick Stable Diffusion XL or Wan 2.2 in the model menu and describe what you want. These run on [stable-diffusion.cpp](https://github.com/leejet/stable-diffusion.cpp)'s `sd-server` (Vulkan build), downloaded the first time you get one of these models, along with the parts each model needs (a picture decoder for SDXL; a text reader and video decoder for Wan). Only one of `llama-server` and `sd-server` runs at a time, since both want the graphics card. Add a picture with the + button to redo it (SDXL) or bring it to life (Wan). Pictures save as PNG and videos as WebM.
- **Voice**: the microphone button turns what you say into text in the message box, and the voice chat button opens a full-screen conversation where Phoenix listens, answers, and speaks the answer back. Any answer can also be read aloud. Speech recognition is NVIDIA's [Nemotron 3.5 ASR](https://huggingface.co/nvidia/nemotron-3.5-asr-streaming-0.6b) running on [NeMo-Speech.cpp](https://github.com/NVIDIA/NeMo-Speech.cpp); the voice is [Kokoro-82M](https://huggingface.co/hexgrad/Kokoro-82M) (sherpa-onnx's int8 ONNX conversion) running on [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx). Both run on the processor, so they don't compete with the chat model for the graphics card. Pick the voice and speed in Settings.
- **Audio files**: add MP3, WAV, M4A, OGG, Opus, FLAC or AAC files with the + button, up to 30 minutes each. Phoenix writes them down with speech recognition, and if [Nemotron 3 Diarization](https://huggingface.co/nvidia/Nemotron-3-Diarization) is downloaded it also marks who's talking ("Speaker 1", "Speaker 2"), so you can ask for a meeting summary.
- **Code answers**: HTML and SVG code shows a live preview when the answer is finished, with a switch between Preview and Code and a full-screen view. Previews run in a locked-down sandbox that can't reach Phoenix or your files.
- **Notifications**: when an answer or download finishes while you're in another window, Phoenix shows a Windows notification (named "Phoenix AI") and flashes its taskbar button. Clicking the notification opens the chat. You can turn this off in Settings.
- **The window** draws its own title bar. It opens maximized the first time and remembers its size after that, and never opens bigger than the screen.
- **The app** installs to `%LOCALAPPDATA%\Programs\Phoenix AI`, with "Phoenix AI" shortcuts in the Start menu and on the desktop, and an entry in Settings > Apps for uninstalling.
- **Your data** lives separately in `%LOCALAPPDATA%\PhoenixAI`, so installing, updating or uninstalling never touches it (the uninstaller asks before deleting it):

```
PhoenixAI\
  engine\b11669\llama-server.exe (+ DLLs)
  tools\sd-<version>\      (picture and video engine)
  tools\speech-<version>\  (speech recognition engine)
  tools\voice-<version>\   (the engine that speaks)
  models\unsloth__Qwen3.5-4B-GGUF\Qwen3.5-4B-Q4_K_M.gguf
  chats\<id>.json
  chats\<id>\          (pictures and files added to that chat)
  pending\            (files added to the message box but not sent yet)
  voice\              (spoken answers, cleared when Phoenix starts)
  updates\            (a downloaded update waiting to install)
  webview\            (the window's browser cache)
  settings.json
```

## Updates

Phoenix checks this repository's [Releases](https://github.com/NolanBetter/phoenix-ai/releases) about 20 seconds after it opens and every 6 hours after that. When there's a newer version it downloads `PhoenixAI-Setup-<version>.exe`, checks it against its SHA-256 checksum, and shows **Update ready** in the sidebar. Clicking that restarts Phoenix into the new version. If you just close Phoenix instead, the update installs quietly in the background. You can turn automatic updates off in Settings.

Phoenix downloads the installer itself rather than through a browser, so Windows doesn't flag it as a file from the internet and the "Windows protected your PC" warning doesn't appear for updates.

## Phone app

The Android app lives in `android/`. It's written in Kotlin with Jetpack Compose and needs Android 12 or newer on a 64-bit phone.

- **Models**: Google's Gemma 4 E2B (2.6 GB, recommended) and E4B (3.7 GB, needs 12 GB of memory), in LiteRT-LM format from Hugging Face, pinned to a revision and checked against their SHA-256 after downloading. They run with Google's [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM), the engine behind Google's AI Edge Gallery app, on the graphics chip when it works and the processor otherwise. If the graphics chip crashes the app while starting a model, Phoenix uses the processor from then on.
- **Downloads** keep going in the background with a notification, resume after a dropped connection, and ask first if they'd take more than a quarter of the phone's free space.
- **Voice**: the microphone button types what you say, the voice button opens a full-screen voice chat, and any answer can be read aloud. Phoenix uses the phone's own speech recognition (on the phone itself on Pixels) and text-to-speech voices, so voice works offline and costs no extra download.
- **Chats**: up to 10, like the Windows app. They're stored as JSON in the app's private storage.
- **Tasks**: Gemma can call three tools, `add_task`, `list_tasks` and `complete_task` (LiteRT-LM tool calling), so "remind me to..." in any chat adds a task. The Tasks screen groups them by when they're due, reads dates out of typed tasks ("Call Sam Friday at 5"), and keeps finished ones under Done until you clear them. Each task with a due date gets an exact alarm that shows a notification with Done and Snooze; alarms are set again after a restart or an update.
- **Assistant**: an activity that handles `android.intent.action.ASSIST`, so Phoenix can be picked as the phone's digital assistant (Settings, Apps, Default apps, Digital assistant app). Holding the power button then opens a sheet over the current app that starts listening right away. If the model didn't add a task for an obvious reminder, or no model is downloaded yet, Phoenix adds it by reading the request itself.
- **Updates**: Phoenix checks this repository's Releases when it opens (at most every 6 hours), downloads `PhoenixAI-<version>.apk`, checks its SHA-256, and installs it with Android's package installer when you leave the app (or right away with **Update now** in Settings). Android asks you once to allow Phoenix to install apps; after that, updates install without asking. The app is signed with the same key every release, so updates keep your chats and models.
- **Icon**: an adaptive icon with a one-color layer, so it follows Pixel's themed icons.

Build it with JDK 17 or newer and the Android SDK (platform 37.1):

```
cd android
./gradlew assembleDebug            # app/build/outputs/apk/debug, installs next to the real app
./gradlew testDebugUnitTest        # tests
./gradlew recordPaparazziDebug     # redraws the screen pictures in app/src/test/snapshots
```

Release builds are signed with the key in `PHOENIX_KEYSTORE` (a `.jks` file) and `PHOENIX_KEYSTORE_PASSWORD`. GitHub Actions gets them from the repository secrets `ANDROID_KEYSTORE_BASE64` (the `.jks` file in base64) and `ANDROID_KEYSTORE_PASSWORD`. Keep a copy of the key: without it, phones can't install updates.

## Releasing a new version

1. Change the number in `VERSION` (for example `0.2.1`).
2. Add a `## 0.2.1` section at the top of `CHANGELOG.md`. It becomes the release notes and the "What's new" text inside Phoenix.
3. Commit and push to `main`:

```
git commit -am "Phoenix AI 0.2.1"
git push
```

GitHub Actions (`.github/workflows/release.yml`) sees the new version number, runs the tests, builds the Windows installer and the Android app, and publishes release `v0.2.1` with both. Everyone's Phoenix, on Windows and on phones, picks it up within a few hours. Pushes that don't change `VERSION` don't publish anything.

## Project layout

```
main.go                 Window setup (Wails v2)
VERSION                 The version number, used everywhere
CHANGELOG.md            Release notes
backend/                Everything behind the window, no Wails imports
  app.go                App struct bound to JavaScript, start/stop, limits
  engine.go             Finds and installs llama.cpp from GitHub releases
  runner.go             Starts/stops llama-server, health checks, GPU fallback
  tools.go              Downloads the picture, speech and voice engines
  media.go              Pictures and videos with sd-server
  speech.go             Speech recognition and speaker detection
  voice.go              Reading answers aloud with Kokoro
  chat.go               Chats on disk, streaming answers, thinking, unread
  attach.go             Files in messages: pictures, PDFs, Word, text and code
  notify.go             Windows notifications and taskbar flashing
  downloads.go          Model downloads (resume, checksum), Hugging Face search
  models.go             Installed models, delete, model limit
  update.go             Self-updates from GitHub Releases
  catalog.go            Recommended models and the "will it run" estimate
  sysinfo.go            RAM, graphics cards (via llama-server --list-devices)
  platform_windows.go   Hidden console window, job object, RAM, disk, installer launch
  *_test.go             Tests (fake llama-server, sd-server, speech engines and GitHub)
android/                The phone app (Kotlin, Jetpack Compose, LiteRT-LM)
  app/src/main/java/io/github/nolanbetter/phoenix/
    data/               Model list, downloads, chats, settings
    engine/             Running models with LiteRT-LM, prompts
    chat/               Sending messages and writing answers
    voice/              Speech recognition and text-to-speech
    update/             Self-updates from GitHub Releases
    ui/                 Screens, theme, icons, Markdown
  app/src/test/         Tests, and pictures of every screen (snapshots/)
frontend/dist/          The UI: plain HTML, CSS and JavaScript, no build step
frontend/dev/           Browser preview with a fake backend
build/installer/        The NSIS installer script and its picture
tools/mkres/            Writes the Windows icon, manifest and version info
build/appicon.*         App icon
```

## Building

Needs [Go](https://go.dev/dl/) 1.26 or newer, plus [NSIS](https://nsis.sourceforge.io) for the installer.

On Windows, in PowerShell:

```powershell
.\build.ps1
```

On Linux or macOS (cross-compiles the Windows app):

```
./build.sh
```

Both write `build\PhoenixAI.exe` and `build\PhoenixAI-Setup-<version>.exe`. The window uses Microsoft Edge WebView2, which is built into Windows 10 and 11.

## Working on the UI

Open `frontend/dist/index.html` straight from disk in Chrome or Edge to see the UI with fake data (from `frontend/dev/mock.js`), no Go needed. Add `?scenario=` with any of `noEngine`, `noModels`, `potato`, `downloading`, `slow`, `light`, `full` (10 chats and 5 models), `update` (an update is ready) or `restored` (window not maximized), `unready` (a model still missing a part) or `noVoice` (voice features not downloaded) to the address. Combine them with commas.

## Tests

```
go test ./backend/
PHOENIX_NET_TEST=1 go test -run Real ./backend/    # real Hugging Face download, about 500 MB
```

The tests use small fake engines. To point Phoenix at real ones instead, set `PHOENIX_SD_SERVER`, `PHOENIX_NEMO_SPEECH` or `PHOENIX_SHERPA_TTS` to the program's path.

To try pictures with the real engine, point the test at a folder with `Qwen3.5-0.8B-Q4_K_M.gguf` and `mmproj-F16.gguf` and at a `llama-server`:

```
PHOENIX_REAL_DIR=<folder> PHOENIX_REAL_SERVER=<llama-server> go test -run TestRealVision ./backend/
```

## Calling the backend from JavaScript

Every exported method on `backend.App` is available as `window.go.backend.App.<Method>()` and returns a promise. Events come in through `window.runtime.EventsOn(name, callback)`:

| Event | When |
|---|---|
| `engine:status` | Engine setup progress |
| `download:progress` | Model download progress, done, paused or error |
| `models:changed` | A model was added or deleted |
| `model:status` | A model is loading, ready, or failed |
| `chat:start`, `chat:delta`, `chat:done` | An answer starts, streams in, finishes (`chat:start` says whether it's text, a picture or a video) |
| `media:progress` | Steps and a preview while a picture or video is being made |
| `chats:changed` | The chat list changed (including unread dots) |
| `update:status` | Checking for, downloading, or ready to install an update |
| `notify:open` | A Windows notification was clicked (`chat:<id>` or `models`) |

## Licenses

Phone app: LiteRT-LM (Apache 2.0), Jetpack Compose and AndroidX (Apache 2.0), Material icons (Apache 2.0), kotlinx (Apache 2.0) and Bricolage Grotesque (SIL Open Font License, in `android/licenses/`). Windows app: downloaded when first needed: llama.cpp (MIT), stable-diffusion.cpp (MIT), NeMo-Speech.cpp (Apache 2.0) and sherpa-onnx (Apache 2.0). Bundled: marked (MIT), DOMPurify (Apache 2.0 / MPL 2.0), Bricolage Grotesque (SIL Open Font License), Wails (MIT), go-toast (MIT / Unlicense) for notifications, ledongthuc/pdf (BSD) for reading PDFs, and golang.org/x/image (BSD). Their license files are in `frontend/dist/vendor/`. Each model keeps its own license: most recommended ones are Apache 2.0 (Gemma 4 on phones too); Stable Diffusion XL uses the CreativeML Open RAIL++-M license, the NVIDIA speech models use the NVIDIA Open Model License, and Wan 2.2 and Kokoro are Apache 2.0.
