<p align="center"><img src="docs/icon.png" alt="AI Wear" width="120"></p>

<h1 align="center">AI Wear: Gemini, ChatGPT and Perplexity on Wear OS</h1>

<p align="center">
  <a href="https://github.com/gusdslara/wearos-ai-tool/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/gusdslara/wearos-ai-tool?sort=semver&label=release"></a>
  <a href="https://github.com/gusdslara/wearos-ai-tool/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/gusdslara/wearos-ai-tool/actions/workflows/ci.yml/badge.svg"></a>
  <a href="LICENSE"><img alt="License: GPL-3.0" src="https://img.shields.io/badge/license-GPL--3.0-blue"></a>
  <img alt="Wear OS 3+" src="https://img.shields.io/badge/Wear%20OS-3%2B-74D4B4">
</p>

<p align="center">
  <img src="docs/screenshots/watch/01_home.png" width="200" alt="Home">
  <img src="docs/screenshots/watch/07_chat_answer.png" width="200" alt="Chat answer">
  <img src="docs/screenshots/watch/09_live_call_speaking.png" width="200" alt="Real-time voice call">
  <img src="docs/screenshots/watch/13_image_result.png" width="200" alt="Generated image">
</p>

A native Wear OS app, built for round screens, that talks to **Google Gemini**, **OpenAI (ChatGPT)** and **Perplexity** through their official APIs. It has its own UI for each task: chat, voice messages, real-time voice calls, image and video generation, and deep research.

Tested on Galaxy Watch8 (Wear OS 6, 432×432). Requires Wear OS 3+ (API 30).

> Version 2.0 replaces the old GeckoView browser wrapper. Chatbot websites were slow and hard to use on a 1.4" screen, and the microphone did not work. Everything now goes through the official APIs and renders natively.

> **Disclaimer.** AI Wear is an independent project. It is **not affiliated with, endorsed or sponsored by
> Google, OpenAI or Perplexity AI**. Gemini, ChatGPT, OpenAI, Perplexity, Wear OS and Galaxy Watch are trademarks
> of their respective owners. You use your own API keys and pay the providers directly.

## Download

Get both APKs from the [latest release](https://github.com/gusdslara/wearos-ai-tool/releases/latest) and check
them against `SHA256SUMS.txt`:

| File | Install on | Package |
|---|---|---|
| `AI-Wear-watch-<version>.apk` | Wear OS 3+ watch (API 30+) | `com.wearports.ai` |
| `AI-Wear-phone-<version>.apk` | Android 8.0+ phone paired with the watch (optional, for sending API keys) | `com.wearports.ai` |

Both are signed with the same release key, which the Wear Data Layer needs to pair them. There is no iOS
app: the watch side is Wear OS only, and the phone companion uses the Wear Data Layer (an iPhone can still
send keys through the QR-code page below).

> **Upgrading from builds before v2.0:** releases are now signed with a release key. Older builds (signed
> with a debug key) cannot be updated in place — uninstall the old app from the watch and phone once, then
> install the new APKs and add your keys again.

---

## What each assistant can do

| Feature | Gemini | ChatGPT (OpenAI) | Perplexity |
|---|---|---|---|
| Text chat with streaming | ✅ `gemini-4-hydrogen` | ✅ `gpt-6.1-terra` | ✅ Agent API, `fast` effort |
| Web search with sources | ✅ Google Search | ✅ `web_search` tool | ✅ always on |
| Voice messages (dictate) | ✅ | ✅ | ✅ (needs a Gemini or OpenAI key for transcription, or uses the watch's recognizer) |
| **Real-time voice call** | ✅ Live API `gemini-3.8-live` | ✅ Realtime API `gpt-realtime-2.1` | ➖ No realtime API. "Conversa por voz" listens, answers, reads aloud, and loops |
| Create image | ✅ `gemini-nano-banana-2.1` | ✅ `gpt-image-2.6-flare` | ❌ no API |
| Create video | ✅ `gemini-omni-1.2-flash` (6 s, 720p) | ❌ Sora API shut down 2026-09-24 | ❌ no API |
| Deep research (report + sources) | ✅ `deep-research-preview-04-2026` agent | ✅ `gpt-6.2-astra`, high reasoning, background | ✅ Agent API, `high` effort, background |

Model IDs were checked against the official docs on **2026-11-22**. You can change any of them on the watch under **Ajustes > Modelos**, without rebuilding the app.

You can turn off features you don't use under **Ajustes > Recursos do …** to keep each menu short. Any feature without an official API is hidden automatically.

---

## Accounts and API keys

**Important:** official APIs do not accept consumer logins (ChatGPT Plus, Gemini Advanced, Perplexity Pro). Each provider needs an **API key**, billed per use in its developer console and separate from any subscription.

| Provider | Where to create a key | Notes |
|---|---|---|
| Gemini | https://aistudio.google.com/apikey | Has a free tier |
| OpenAI | https://platform.openai.com/api-keys | Needs prepaid credits |
| Perplexity | https://www.perplexity.ai/account/api/keys | Needs credits |

Keys are encrypted on the watch with AES-GCM, using a key held in the Android Keystore (hardware-backed). They are excluded from backups. The phone app keeps nothing.

### Three ways to add keys

**1. Phone app (recommended, works over Bluetooth)**
1. Install `AI-Wear-phone-<version>.apk` from the release (or your own `companion` build) on the Android phone paired with the watch.
2. On the watch, open **Ajustes > Chaves de API > App no celular**, then **Abrir no celular**. Or just open "AI Wear" on the phone.
3. On the phone, tap **Criar chave** to open the provider console, copy the key, tap **Colar**, then **Enviar ao relógio**.
4. The watch confirms, and the phone shows "no relógio ✓" for each provider.

It uses the Wear Data Layer (`MessageClient`), so the watch and phone do not need to share a Wi-Fi network. Both apps share the `com.wearports.ai` applicationId and signing key, which the Data Layer requires.

**2. QR code (no install, any phone, including iPhone)**
1. On the watch, open **Ajustes > Chaves de API > QR code**. The watch turns on its Wi-Fi.
2. Scan the code with the phone's camera. The phone must be on the **same Wi-Fi network**.
3. A page served by the watch opens. Paste the keys and tap **Salvar no relógio**.

The URL contains a random one-time token. The server only responds while that screen is open, and stops after a successful save or after 10 minutes. The page is plain HTTP on your local network, so use it only on a network you trust.

**3. Directly on the watch (standalone, no phone)**
**Ajustes > Chaves de API > (assistant) > Digitar no relógio** opens the Wear keyboard. On Galaxy Watch, the keyboard's "type on phone" option also works. **Abrir site da chave no celular** opens the provider console in the phone's browser.

---

## Using it

- **Home**: the three assistants, "Criações" (your images, videos and reports) and "Ajustes". The large bottom button starts talking right away to the last assistant you used.
- **Chat**: tap the mic and speak. Recording stops on its own after a silence, or when you tap the screen. The text is transcribed and sent (turn off **Enviar ditado direto** to review it first). The keyboard button types instead. The crown scrolls. Tap 🔊 to hear an answer, and tap a source to open it on the phone.
- **Real-time voice call** (Gemini, ChatGPT): a full-screen orb that reacts to your voice, a live transcript, and mute and hang-up buttons. The screen stays on during the call. By default the mic pauses while the AI is speaking, so the watch speaker doesn't feed back into it. With Bluetooth earbuds, turn on **Interromper na chamada** to talk over the AI.
- **Create image / video / deep research**: dictate or type, or pick a suggestion. The job runs in the background (WorkManager) and you get a notification when it's done. Research can take 5–30 minutes; the app keeps checking even if you close it.
- **Ajustes**: short answers tuned for the watch, web search, read answers aloud, send dictation directly, interrupt during calls, models, and features per assistant.

### Demo mode (no keys, no network)

For showcases and screenshots, use **Ajustes > Avançado > Modo demonstração** on the watch. In demo mode:
- every assistant appears configured;
- answers stream from canned text;
- the voice call is simulated;
- Criações comes pre-filled with images, a research report and a running video job.

Both apps also take it from adb:

```bash
adb shell am start -n com.wearports.ai/.MainActivity --ez demo true      # watch (false turns it off)
adb shell am start -n com.wearports.ai/com.wearports.ai.companion.MainActivity --ez demo true   # phone
```

---

## Build and install

Requirements: JDK 17+ (tested with 25), Android SDK with platform **37.2** (`sdkmanager "platforms;android-37.2"`). Gradle 9.9 comes with the wrapper.

```bash
./gradlew assembleDebug
```

- Watch: `app/build/outputs/apk/debug/app-debug.apk`
- Phone: `companion/build/outputs/apk/debug/companion-debug.apk`

```bash
adb connect <WATCH_IP>:<PORT>          # Watch: Settings > Developer options > Wireless debugging
adb -s <WATCH_IP>:<PORT> install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <PHONE> install -r companion/build/outputs/apk/debug/companion-debug.apk
```

For a smaller build (R8), run `./gradlew assembleRelease`. It is signed with the key described in a
`keystore.properties` file in the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`;
ignored by git), or with the debug key if that file is missing. Watch and phone must be signed with the
same key so the Data Layer pairs them. Pushing a `v*` tag runs the *Release* workflow, which publishes the
APKs with `SHA256SUMS.txt`.

Automatic updates (module `gl-updater`): publish with
`../apps-hub/publish.py android wearos-ai-tool-wear app/build/outputs/apk/release/app-release.apk --channel wearos` and
`../apps-hub/publish.py android wearos-ai-tool companion/build/outputs/apk/release/companion-release.apk --channel android`.

---

## Architecture

```
app/ (Wear OS, Kotlin + Compose for Wear OS Material 3)
  core/      Provider + capabilities, KeyVault (Keystore), Prefs, Store (JSON)
  net/       OkHttp + SSE; ResponsesBackend (OpenAI Responses + Perplexity Agent API),
             GeminiBackend (Interactions API); AiService picks key/model per provider
  live/      LiveCall: WebSocket to Gemini Live / OpenAI Realtime, 16 kHz mic, 24 kHz playback
  audio/     Mic with echo cancellation, silence-detecting recorder (WAV), PCM player, TTS
  jobs/      JobWorker (WorkManager): image, video, deep research with polling + notification
  pairing/   PhoneKeysService (Data Layer), LanPairServer (QR + local page)
  ui/        Navigation, theme (AMOLED black, one accent per provider), screens
companion/ (Android phone, Compose Material 3): paste and send keys, see what the watch has
```

APIs used (2026):
- OpenAI: `POST /v1/responses` (streaming, `web_search`, `background` for research), `/v1/images/generations`, `/v1/audio/transcriptions` (`gpt-transcribe`), Realtime `wss://api.openai.com/v1/realtime` (GA events `response.output_audio.delta`).
- Gemini: `POST /v1beta/interactions` (SSE `step.delta`, `previous_interaction_id`, `google_search`, image and video via `response_format`, `agent` + `background` for Deep Research), Live `BidiGenerateContent` WebSocket.
- Perplexity: `POST /v1/agent` (Responses-compatible, `effort`, `background` + `GET /v1/agent/{id}`).

## Troubleshooting

| Symptom | Fix |
|---|---|
| "Chave inválida ou sem permissão" | Check the key, and for OpenAI/Perplexity that the account has credits |
| "Modelo ou endpoint não encontrado" | The provider renamed or retired a model. Update it in **Ajustes > Modelos** |
| Mic doesn't record | Allow it under watch Settings > Apps > AI Wear > Permissions. The app also asks the first time you use it |
| Phone app says "Nenhum relógio conectado" | The phone must be the one paired in Galaxy Wearable / Pixel Watch. Otherwise use the QR code |
| QR code doesn't load | The watch and phone must be on the same Wi-Fi. Check the watch's Wi-Fi under Settings > Connections |
| Echo during a call | Use Bluetooth earbuds, or leave **Interromper na chamada** off |

## Screenshots

All captures were taken in demo mode on a 432×432 round Wear OS 6 emulator configured like the Galaxy Watch8,
plus the companion app on a Galaxy A23.

<p align="center">
  <img src="docs/screenshots/watch/03_assistant_menu.png" width="180" alt="Assistant menu">
  <img src="docs/screenshots/watch/08_chat_sources.png" width="180" alt="Chat with sources">
  <img src="docs/screenshots/watch/10_live_call_listening.png" width="180" alt="Voice call, listening">
  <img src="docs/screenshots/watch/14_creations.png" width="180" alt="Creations">
</p>
<p align="center">
  <img src="docs/screenshots/watch/15_research_report.png" width="180" alt="Deep research report">
  <img src="docs/screenshots/watch/18_video_generating.png" width="180" alt="Video job">
  <img src="docs/screenshots/watch/19_settings.png" width="180" alt="Settings">
  <img src="docs/screenshots/watch/20_settings_toggles.png" width="180" alt="Feature toggles">
</p>
<p align="center">
  <img src="docs/screenshots/phone/01_companion_paired.png" width="220" alt="Companion app, paired watch">
  <img src="docs/screenshots/phone/02_companion_send.png" width="220" alt="Companion app, sending keys">
</p>

All 20 watch screenshots are in [`docs/screenshots/watch/`](docs/screenshots/watch).

## Credits

Built with [Compose for Wear OS](https://developer.android.com/training/wearables/compose),
[OkHttp](https://github.com/square/okhttp), [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization),
[WorkManager](https://developer.android.com/jetpack/androidx/releases/work), [ZXing](https://github.com/zxing/zxing)
and [Lucide icons](https://lucide.dev) (via [composables](https://github.com/composablehorizons/compose-icons)).
Full list with licenses: [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

## License

[GPL-3.0](LICENSE). The corresponding source for each released APK is the tagged commit.
