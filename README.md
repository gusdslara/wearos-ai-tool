# AI Wear: Gemini, ChatGPT and Perplexity on Wear OS

A native Wear OS app, built for round screens, that talks to **Google Gemini**, **OpenAI (ChatGPT)** and **Perplexity** through their official APIs. It has its own UI for each task: chat, voice messages, real-time voice calls, image and video generation, and deep research.

Tested on Galaxy Watch8 (Wear OS 6, 432×432). Requires Wear OS 3+ (API 30).

> Version 2.0 replaces the old GeckoView browser wrapper. Chatbot websites were slow and hard to use on a 1.4" screen, and the microphone did not work. Everything now goes through the official APIs and renders natively.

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
1. Install `companion-debug.apk` (or release) on the Android phone paired with the watch.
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

For a smaller build (R8), run `./gradlew assembleRelease`. It is signed with the debug key so the Data Layer still pairs; use your own key for distribution.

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
