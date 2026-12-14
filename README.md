# Hollr

An Android reminder app that rings you like a real phone call. When you answer, it reads your reminder out loud in a natural voice or plays a recording of your own voice.

- Full-screen incoming-call screen that matches your phone's own call screen (One UI, Pixel, Xiaomi, OPPO/OnePlus, vivo)
- Offline natural English voice (Kokoro via sherpa-onnx), plus Hindi and Telugu through the phone's text-to-speech
- One-time, daily, weekday and weekly reminders, with retries when you miss a call, snooze, and a caller name and photo

## Install
Download the latest `Hollr-v*.apk` from [Releases](https://github.com/skandasandy24/Hollr/releases/latest) and open it on your phone (Android 12 or newer, 64-bit).

## Updates
Hollr updates itself. Every push to `main` builds a new release with GitHub Actions; the app checks for it when you open it and every few hours on Wi-Fi, then downloads and installs it. The first time, Android asks you to allow Hollr to install apps. You can also check by hand under **Permissions → App updates**.

## Build
JDK 17 and the Android SDK (compileSdk 36). Large voice files are stored with Git LFS, so run `git lfs pull` after cloning.

```
./gradlew assembleDebug
```
