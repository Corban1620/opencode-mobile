# Text To Speech demo

[text-to-speech-demo.mp4](text-to-speech-demo.mp4) shows Settings › Text To Speech
(six voice presets, five speeds, Preview Voice) and the speaker button beside a
finished reply's Copy button. The reply audio in the video was synthesized by the
Android device's Google Text-to-Speech engine with the **Bright** preset at **1.5×**
(`en-au-x-auc-local`, pitch 1.15, rate 1.5).

## Run the audio test on a device or emulator with audio output

1. Start the fixture server on the host:

   ```sh
   python3 ../ios/scripts/session-lab.py serve --checkpoint markdown
   ```

2. Install the debug APK and launch it pointed at the fixture server:

   ```sh
   ./gradlew :app:assembleDebug
   adb install -r -t app/build/outputs/apk/debug/app-debug.apk
   adb shell am start -n ai.opencode.mobilecode.debug/ai.opencode.app.MainActivity \
     --es lab-server-url http://10.0.2.2:4110 --ez lab-fresh-install true
   ```

3. Open **Session rendering lab**, tap the speaker beside the finished reply, and
   listen. To change the voice or speed, open Settings from the drawer and choose
   **Text To Speech**; **Preview Voice** reads a short sample with the current
   settings.

The six voice options are **Voice 1** through **Voice 6**. On a device with
Google TTS they resolve to six installed English voices; a custom TTS engine can
map each preset through the `opencode_voice` synthesis parameter (`voice-1` …
`voice-6`).

Headless Linux emulators cannot always route TTS audio to the host sound card
(QEMU's `pa` driver fails to initialize); use a phone or an emulator with working
host audio to hear playback live.
