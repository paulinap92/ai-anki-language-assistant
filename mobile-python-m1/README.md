# M1 — original Python engine on Android (offline compatibility experiment)

No Java reimplementation, no accounts, no backend, no network permission. This branch is independent of the Java MVP PR #10 and leaves the original desktop source untouched. Python code and selected existing tests are copied byte-for-byte from the same checkout into a generated build directory; the runtime checks SHA-256 integrity before running the original tests via pytest. Never ship this diagnostic app as the product.

## Two gates
- pure: original prompts, languages and PracticeService + existing practice/prompt tests.
- full: adds original Pydantic models, quality validation, provider base parsing, conversation helpers and six existing regression files. This is the **full M1 probe**, not the entire desktop suite. SDK-specific tests are deliberately excluded.

Both variants need host baseline + APK build + actual instrumented Android test. A successful build alone is insufficient. A failure resolving pydantic-core must remain visible and blocks full M1; do not replace the validator. CI uses an x86_64 emulator; physical arm64 still needs verification.

## Run locally (Windows / Android Studio)
Install Python 3.13, JDK 17, Android SDK 35, Gradle 8.9. From this directory:

    python stage_engine.py --mode pure
    gradle -PfullEngine=false :app:assembleDebug
    gradle -PfullEngine=false :app:connectedDebugAndroidTest

Then:

    python stage_engine.py --mode full
    gradle -PfullEngine=true :app:assembleDebug
    gradle -PfullEngine=true :app:connectedDebugAndroidTest

For device-only smoke testing install app/build/outputs/apk/debug/app-debug.apk and launch it. It displays the offline JSON regression report. No API key is needed. The two variants share an app ID and replace each other.

## Next gates (not implemented)
- Verify Android wheel resolution for Pydantic 2 / pydantic-core, including both ABIs; pin compatible dependencies after evidence.
- Test original Gemini and OpenAI SDKs and transitive binary wheels in a separate probe. If unavailable, use thin HTTP transport adapters with existing prompt and parsing logic; do not rewrite domain logic.
- Replace OS-dependent GUI, OCR/file, audio and AnkiConnect boundaries only.
- Exercise parity: run the existing full regression suite and cover new adapters.
- Only then build mobile workflow UI, including exercises, queue, conversation, import and repair. Keep single-provider BYOK and no service infrastructure.

## Status
Code prepared; CI and physical device checks pending. No claim of passing M1 until both gates produce actual results. Chaquopy 17.2, Python 3.13, Android Gradle Plugin 8.7.3 chosen for this experiment. Docs: https://chaquo.com/chaquopy/doc/current/android.html
