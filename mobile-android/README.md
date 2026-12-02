# Android mobile MVP — draft / not released

Standalone native Android application (Java 17, Android SDK 35, Gradle 8.9 / AGP 8.7.3).
No server, account, registration, subscription, database service or telemetry.
Desktop Python app remains unchanged. This port adapts its documented vocabulary schema, human review and workflow separation; Python modules are not executed on Android.

## First slice
- Gemini BYOK: text, grammar, image/PDF OCR, audio transcription and WAV speech using the same API key.
- Settings: learning profile, encrypted local key (Android Keystore), model overrides.
- Flashcards: create, validate required fields and exact target, edit/review and save to local queue.
- Queue: review, edit/remove and export approved content to AnkiDroid via its Android share intent (manual confirmation; no silent direct insertion).
- Exercises: one generated exercise at a time, cloze, translation, grammar, multiple choice, writing and listening; local exact-match and explicit AI feedback.
- Conversation: bounded local in-memory transcript, text and recorded audio, AI feedback and TTS.
- Import: Android document picker for images, PDFs and text; separate explicit upload/extraction.
- Audio is AI-generated. Temporary recordings/audio are cleared when consumed. No automatic provider requests.

## Build
Install JDK 17, Android SDK 35 and Gradle 8.9 or use Android Studio with the specified Gradle version.
Open mobile-android in Android Studio or run from that directory:
    gradle :app:assembleDebug
APK: app/build/outputs/apk/debug/app-debug.apk
No Gradle wrapper or APK included yet. No real API key is needed to compile.

## Security / limits
Private BYOK prototype, not a Play production security architecture. A client-side key is recoverable on a compromised device even with Keystore. Use a dedicated limited key, restrict to Gemini API, monitor quota, and never distribute a bundled key.
Network calls use HTTPS to Gemini only. Explicit generation/import/transcription sends selected material to the provider and can incur costs. Provider retention/billing are governed by its terms. Raw study material can be sensitive.
Model overrides exist because availability and API versions change. Gemini TTS uses current Interactions REST flow; verify with a real key. OpenAI voice API migration to Realtime is pending (legacy TTS shuts down 2027-01-06), rather than building against disappearing endpoints.

## Not yet implemented
OpenAI adapter, direct AnkiDroid ContentProvider integration (deck discovery, add/update, audio media, existing-card repair), full Python prompt/quality parity, LangGraph/RAG, exercise generation from actual Anki decks, batch import parsing, camera capture (photos can be selected), conversation persistence and production polish.
The first slice is uncompiled/unverified until Android build and real-device/provider smoke tests pass. Do not call it a ready APK.

## Smoke-test checklist
1. Clean install; no API call without a saved key and explicit button press.
2. Save/reopen/delete key; verify no key appears in logs or source.
3. Generate vocabulary and grammar; invalid target response rejected; edit and save.
4. Reopen queue, edit/remove, export approved note to AnkiDroid and confirm actual fields.
5. Exercise types; answer hidden before check, local and AI feedback, listening audio.
6. Import image/PDF/TXT; confirm no upload on selection; reject oversized input.
7. Record short answer, transcribe and listen to tutor reply; deny permission, cancel, rotate, background, offline and quota failure.
8. Check all provider calls with a limited test API key and inspect charges.
