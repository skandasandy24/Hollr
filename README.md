# Hollr

**Reminders that call you.** Hollr rings your phone like a real incoming call. When you answer, it speaks your reminder in a natural voice, or plays a message you recorded yourself. A notification is easy to swipe away; a ringing phone is not.

<p align="center">
  <img src="docs/screenshots/home.png" width="260" alt="Home screen with the next call and the list of reminders">
  &nbsp;
  <img src="docs/screenshots/ringing.png" width="260" alt="Full-screen incoming reminder call">
  &nbsp;
  <img src="docs/screenshots/incall.png" width="260" alt="Answered call playing the reminder on the loudspeaker">
</p>

## Download

**[⬇ Download the latest Hollr APK](https://github.com/skandasandy24/Hollr/releases/latest)**

Open the release, tap the `Hollr-v….apk` file, and install it. Android will ask you to allow installs from your browser the first time.

Needs Android 12 or newer on a 64-bit phone. The download is about 220 MB because the natural voice runs entirely on your phone, with no internet needed.

## How it works

1. **Create a reminder.** Pick a time, write what the call should say, and choose who is "calling" (a name and a photo).
2. **Your phone rings.** At that minute, Hollr shows a full-screen incoming call, even on the lock screen, and rings like an alarm clock.
3. **Answer it.** Hollr reads your reminder out loud. Miss it, and Hollr calls again a few minutes later.

## Features

### Rings like a real call
- Full-screen incoming call that wakes the screen and shows over the lock screen.
- The call screen matches your phone's own style: Samsung One UI, Google Pixel, Xiaomi, OPPO / OnePlus / realme and vivo are recognised automatically.
- Rings on the **alarm volume**, so silent and vibrate mode don't mute it, and it always vibrates.
- When the phone is unlocked, the call appears as a banner with Answer and Decline buttons:

<p align="center"><img src="docs/screenshots/banner.png" width="480" alt="Incoming reminder call as a notification banner"></p>

### Speaks your reminder
- **Natural English voices** (Heart, Bella, Emma, Michael, George), made on the phone and working offline.
- **Hindi and Telugu** through your phone's text-to-speech. Text written in Telugu or Hindi script is read in that language automatically.
- **Your own voice:** record a message and Hollr plays it, alone or before the text.
- "Say it twice" for messages you can't afford to miss, and adjustable speaking speed.
- Plays on the **loudspeaker**, and switches to the earpiece when you hold the phone to your ear, like a normal call.

<p align="center">
  <img src="docs/screenshots/editor.png" width="260" alt="Editing a reminder: caller name, photo and message">
  &nbsp;
  <img src="docs/screenshots/voice.png" width="260" alt="Choosing repeat, what plays when you answer, language and voice">
</p>

### Never miss it
- Repeats **once, every day, Monday to Friday, or every week**.
- **Calls again** if you miss it: you choose how many times and how many minutes apart.
- **Snooze** for 10 minutes from the call screen.
- Rings at the exact minute, survives restarts (even before you unlock the phone), and isn't stopped by battery saving.
- The **Permissions** screen checks everything a call needs and fixes it in one tap.

<p align="center"><img src="docs/screenshots/permissions.png" width="260" alt="Permissions checklist and app updates"></p>

### Updates itself
Every new version published here reaches your phone on its own. Hollr checks when you open it and every few hours on Wi-Fi, then downloads and installs the update. You can also check by hand under **Permissions → App updates**. Your reminders, recordings and photos are kept through every update.

### Backup
Hollr takes part in Android's backup, so your reminders, caller photos and recordings are saved to your Google account (when *Backup* is on in your phone's settings) and can come back after a reinstall or on a new phone.

## Privacy

Hollr itself never uploads your reminders, recordings or photos, and the voice is generated on the device. Its only internet use is checking GitHub for a new version. If Backup is on in your phone's settings, Android saves a private copy of Hollr's data to your own Google account (see Backup above).

## For developers

Kotlin and Jetpack Compose, minSdk 31, compileSdk 36. The offline voice is [Kokoro](https://huggingface.co/hexgrad/Kokoro-82M) via [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) 1.13.8. Large model files are stored with Git LFS, so run `git lfs pull` after cloning.

```
./gradlew assembleDebug
```

Every push to `main` is built, signed and published as a new release by [GitHub Actions](.github/workflows/release.yml); installed copies pick it up through the in-app updater ([Updater.kt](app/src/main/java/com/callreminder/app/Updater.kt)).
