# M4A — native Android offline workspace

Stacked on M3 PR #13 at ddeb760. The M3 rerun was still in progress when this branch was created. M4 keeps the complete previous Python regression suite and adds library and Android UI smoke tests. No merge or deployment.

Native Android screens: Home, learning profile, card JSON validation/review, explicit approval, local collection/removal, original PracticeService questions, and Android document picker for local TXT/MD/HTML/text PDF extraction. Original field builders and domain models are called directly through Chaquopy. Local preview data is private to the application, not AnkiDroid. No invented sample cards are automatically added. The review JSON is a transitional workflow until real generation and structured editing are wired.

No INTERNET permission, no key entry, no accounts, no provider calls, no backend. M4A is not the final app. It does not yet include live generation, conversation, queue/repair parity, all exercise formats, OCR images, microphone/playback, secure credential storage or AnkiDroid. Actual ARM64 and third-party native wheel review remain pending.

Run with Python 3.13, Android SDK 35, Gradle 8.9:
python stage_engine.py --mode m4
python fetch_android_wheels.py
python fetch_jiter_wheels.py
gradle -PengineMode=m4 :app:assembleDebug :app:connectedDebugAndroidTest

The APK is a diagnostic preview. Do not treat successful smoke tests as full UI or production acceptance.
