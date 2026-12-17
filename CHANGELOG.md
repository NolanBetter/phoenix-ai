# Changelog

Each section here becomes the release notes on GitHub, and the "What's new" text Phoenix shows when an update is ready.

## 0.6.0

- **Tasks.** Tell Phoenix "Remind me to call Grandma tomorrow at 5" in a chat, a voice chat or the assistant, and it adds a task with a reminder. Open **Tasks** from the menu to see everything, check things off, or type new ones (Phoenix reads dates like "Friday at 4" as you type). Checked one by accident? It's under **Done**, and one tap puts it back.
- **Reminders** show up as notifications when a task is due, with **Done** and **Snooze 1 hour** buttons. They're set again after the phone restarts.
- **Hold the power button for Phoenix.** In Settings, under Assistant, make Phoenix your phone's digital assistant. Then hold the power button in any app: Phoenix listens right away, answers in a small sheet over the app, and adds tasks.
- **Phoenix AI for Android** is new since 0.4.1: download `PhoenixAI-0.6.0.apk` from this release on your phone (Android 12 or newer). It runs Google's Gemma 4 models right on the phone, talks with you, and updates itself from GitHub.
- The Windows app is unchanged in this release.

## 0.5.0

- **Phoenix AI for Android.** The same Phoenix on your phone: download `PhoenixAI-0.5.0.apk` from this release on the phone and install it. It runs Google's Gemma 4 models right on the phone, so chats are private and work without internet.
- **Talk to it on your phone**: a voice chat with a living ember that listens, thinks and talks back, plus typing by voice and reading answers aloud, all with the phone's own offline speech.
- **Updates itself from GitHub**, like the Windows app. After you allow it once, new versions install on their own when you're not using Phoenix.
- Works with Pixel themed icons, and picks up where it left off if a model download is interrupted.
- The Windows app is unchanged in this release.

## 0.4.1

- Fixed: making pictures and videos failed with "The engine stopped". Phoenix was downloading an older version of the picture and video engine than the one it was built for. The right version downloads by itself a few seconds after Phoenix starts.
- When an engine fails, Phoenix now shows the actual error instead of the last line of the engine's help text.

## 0.4.0

- **Make pictures and videos.** Download Stable Diffusion XL (pictures) or Wan 2.2 (short videos) on the Models page, pick it in the model menu, and describe what you want. Choose square, wide or tall, and 2 to 5 seconds for videos. Add a picture with **+** to redo it or bring it to life. Save what you make with the download button.
- **Talk to Phoenix.** The voice chat button opens a conversation where Phoenix listens, answers, and talks back. Tap the circle to interrupt it.
- **Speak instead of typing** with the microphone button, and have any answer **read aloud** with the speaker button. Pick the voice and speed in Settings.
- **Add audio files** with **+**: MP3, WAV, M4A and more. Phoenix writes them down so you can ask about them. With Speaker detection downloaded, it also marks who said what.
- **Qwen 3 Coder Next**, the best open coding model that runs at home. It's big: about 40 GB of memory.
- Phoenix asks before a download that would use more than a quarter of your free space.
- Speech recognition, speaker detection and the Kokoro voice don't count toward the 5-model limit.
- Fixed: downloads that failed showed as paused, and a stray "null" in Settings.

## 0.3.0

- Add files to a message with the **+** button, by dropping them on the window, or by pasting a screenshot: pictures, PDFs, Word documents, and text or code files.
- Models marked **Sees images** can look at your pictures. Their small image-support file downloads with them. For a model you already have, choose **Add it** on the Models page.
- HTML and SVG code in answers now shows a live **Preview** when the answer is done. Switch between Preview and Code, or open it full screen.
- The **Copy** button on code stays at the top while you scroll through long code.
- Windows notifications when an answer or download finishes while you're in another window. Click one to jump back. You can turn them off in Settings.
- A new title bar with minimize, maximize and close. Phoenix opens to fill the screen the first time, remembers its size after that, and never opens bigger than the screen.

## 0.2.0

- Installs like a normal app: **Phoenix AI** in the Start menu, on your desktop, and in Settings > Apps for uninstalling. No administrator prompt.
- Updates itself from GitHub. New versions download in the background and install when you restart or close Phoenix.
- A redder look, with scrollbars that match.
- Rename and delete chats from the ⋯ button next to each chat, or by right-clicking it.
- A spinner shows which chat is writing an answer, and a dot marks new answers you haven't read yet.
- Phoenix keeps up to 10 chats and 5 models.
- Clearer Delete button for models.

## 0.1.0

- First version: download open-source models and chat with them on your PC.
