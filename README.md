# Nova for Android

A local-first Android assistant project for the OPPO Reno12 F (CPH2687). The app uses a locally downloaded GGUF model with llama.cpp; it does not send prompts to a paid AI API.

## What is included in this first build

- Native Android chat interface.
- On-device Qwen2.5 0.5B Instruct model (Q4_K_M, approximately 491 MB) downloaded from its public Hugging Face repository.
- llama.cpp native inference compiled for Android ARM64.
- Android text-to-speech.
- Android speech-recognition intent (offline availability depends on the speech service installed on the phone).
- Local commands to open installed apps, open Settings/browser, read visible screen text when the Accessibility Service is enabled, and schedule simple reminders.
- Local model execution; no API key or cloud inference service.
- GitHub Actions workflow to build a debug APK.

## Honest limitations

This is a first usable foundation, not a full clone of a commercial computer-use agent. A 0.5B model is small and can misunderstand complex requests. The app does not yet have reliable autonomous multi-app workflows, visual screenshot understanding, email/WhatsApp integrations, or a robust long-term semantic memory system. Android restricts background execution and app control. Accessibility access is optional and should only be enabled if you accept those permissions.

The model download requires internet once and about 500 MB of free storage. After download, text inference is local. Android speech recognition may use the installed speech provider and may require connectivity; local TTS depends on installed voice data.

## Build an APK using GitHub Actions

1. Create a new GitHub repository named `NovaAndroid`.
2. Upload the contents of this folder to the repository root (the `.github` folder must be included).
3. Open the repository's **Actions** tab.
4. Select **Build Nova Android APK** and press **Run workflow**. Alternatively, pushing to `main` or `master` starts a build.
5. When the workflow completes, open its run and download the `Nova-debug-apk` artifact.
6. Extract `app-debug.apk`, send it to the OPPO Reno12 F and install it. Android may ask you to allow installation from that source.

The first build downloads and compiles llama.cpp from its upstream Git repository, so the build needs internet access and may take several minutes. The workflow uses the current upstream `master` branch of llama.cpp; a future upstream breaking change could require updating the native wrapper.

## First launch

1. Open Nova.
2. Tap **DOWNLOAD LOCAL AI MODEL** while connected to Wi-Fi. The file is approximately 491 MB.
3. Wait for the model to load. Loading may take time and Android may close background apps to free memory.
4. Try: `Explain compound interest in simple terms.`
5. Try a local command: `Open Settings`.
6. To let Nova inspect text exposed by another app's accessibility tree, open Android Accessibility settings from Nova and explicitly enable Nova. This permission is powerful; disable it when not needed.
7. Allow notifications if you want reminders.

## Supported starter commands

- `Open Settings`
- `Open Chrome` (or another installed app name)
- `Read screen` / `What is on my screen?` (requires Accessibility Service)
- `Go home` / `Go back` (requires Accessibility Service)
- `Remind me in 10 minutes to check the report`
- `Remind me in 30 minutes to call back`
- `Remind me in 1 hour to review the document`
- `Remind me tomorrow to check the reports`

## Technical notes

- Package: `com.nova.agent`
- Min Android: 8.0 (API 26); target Android 15 (API 35).
- ABI: `arm64-v8a`.
- Local model: `Qwen/Qwen2.5-0.5B-Instruct-GGUF`, Q4_K_M. Model license: Apache-2.0. See the model repository for its license and notices: https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF
- Native inference: llama.cpp. See https://github.com/ggml-org/llama.cpp

This project is provided as source code. The included GitHub Actions workflow produces the installable APK; no prebuilt APK is included because this environment does not have the Android SDK/NDK toolchain installed to compile and test it here.
