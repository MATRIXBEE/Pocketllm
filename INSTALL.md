# Installing PocketLLM on a Motorola moto g96 5G

## 1. Get the APK

**From GitHub Actions (recommended).** Push this repository to GitHub (branch `main`). The
*Android CI* workflow runs automatically (about 20–35 minutes; most of it is compiling llama.cpp).
Open the run → **Artifacts** → download **PocketLLM-debug-apk**. Unzip it: you get
`app-debug.apk` and `SHA256SUMS.txt`.

Verify the download on a computer:

```bash
sha256sum -c SHA256SUMS.txt     # Windows: certutil -hashfile app-debug.apk SHA256
```

**Or build locally**: see README → Building.

## 2. Install

**Option A – directly on the phone**
1. Copy `app-debug.apk` to the phone (USB, Google Drive, etc.) and open it with Files.
2. Android asks to allow installs from that app: **Settings → Allow from this source**, go back.
3. Tap **Install**. Google Play Protect may warn about an unknown developer; choose
   **More details → Install anyway** (the APK is self-built).

**Option B – with adb**
1. On the phone: Settings → About phone → tap **Build number** 7 times → back → System →
   Developer options → enable **USB debugging**.
2. Connect USB, accept the prompt, then:
   ```bash
   adb install -r app-debug.apk
   ```

## 3. First run

1. Open **PocketLLM**. Allow notifications if asked (download progress only).
2. **Models → Download → Qwen3 1.7B → Download** (1.1 GB; Wi-Fi recommended). The download
   continues in the background and can be paused and resumed.
3. When it shows **Installed**, go to **On this phone → Load** (a few seconds).
4. Go to **Chat** and send a message.

## 4. Offline check (acceptance test)

1. Turn on **Airplane mode** (Wi-Fi and mobile data off).
2. Force-close PocketLLM and reopen it. The model loads again (Settings → *Load model on launch*),
   or tap Load.
3. Chat. Replies are generated on the phone. History stays in **History**.

## Importing your own model

Models → folder icon (top right) → pick a `.gguf` file. It is copied into app storage (you need
free space for the copy), hashed, checked against existing models and validated by llama.cpp.

## Troubleshooting

| Symptom | Fix |
|---|---|
| "Not enough free memory" | Close other apps; use Qwen3 1.7B or Gemma 3 1B; lower context to 2048 or 1024 |
| App closes while loading Qwen3 4B | Android's low-memory killer stopped it. Use a smaller model or 1024 context |
| Replies stop with "overheating" | Let the phone cool; optionally disable in Settings → Performance |
| Download stuck at "Waiting for network" | Check connectivity; the download resumes automatically |
| "Native inference library is missing" | The APK was built without llama.cpp; rebuild with `scripts/fetch-llama.sh` first |
