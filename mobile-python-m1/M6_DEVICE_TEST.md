# M6 — personal Android installation candidate

Status: alpha. M5C x86_64 emulator and host regression passed (run 47051984430).
The M6 release build is a new gate; do not confuse a successful debug test
with a verified signed release on a physical device.

## Installation

- Debug APK: previous successful run 47051984430, artifact python-m4-m4.
  GitHub login is required for private repository artifacts.
- New CI artifact language-assistant-m6-unsigned contains an **unsigned**
  non-debug release APK, inspection output and checksum. It cannot be installed
  until signed. It contains no production signing key or credentials.
- Requires Android SDK Build Tools 35.0.0 and Java on Windows for local signing.
  Extract the artifact ZIP, verify the original APK hash using Get-FileHash,
  then execute the included Sign-MobileRelease.ps1 with -Apk pointing to the
  unsigned APK. Example:
  `powershell -NoProfile -File .\Sign-MobileRelease.ps1 -Apk .\app-release-unsigned.apk`
  Use your own existing keystore with -KeyStore/-Alias or create one locally
  interactively. Keep the key and password private; back it up securely.
- Transfer the signed APK to your phone and open it. Android/Play Protect
  may still reject an app from outside Play; release signing does not guarantee
  installation. Do not disable Play Protect or bypass a security warning.
- Package ID: es.everydayautomated.languageassistant.mobile. A previous debug
  install with a different signature cannot be upgraded by the release APK.
  Do not uninstall a previous app without backing up any important local data.
- No Google Play publication, fees, server or registration required for local
  testing. Existing provider API charges may apply.

## Device test order (small, controlled test)
1. Open app without a key. Confirm navigation, no account, no network requests
   before explicit AI actions, and no automatic Anki permission prompt.
2. Select Gemini OR OpenAI, enter your own key privately, save settings, reopen.
   Check correct provider/language/model settings and masked credential.
3. Generate one vocabulary card, one provided-example card, one grammar card.
   Review before approving; save one as a draft; restart and verify persistence.
4. Import TXT and one small image. Explicitly confirm OCR; inspect editable text.
5. Practice multiple choice, translation, typing, grammar, listening and mixed.
6. Start one conversation; review an answer; record, stop, transcribe and listen.
   Verify microphone denial works and capture stops when leaving the activity.
7. Batch: start with three rows; pause after a request; reopen, resume; ensure
   no duplicate draft for a completed queue row. No large paid batch yet.
8. AnkiDroid: first back up the collection and create a disposable test deck.
   Connect and read a deck; exercise and conversation from selected deck.
   Verify permission denial leaves local features usable.
9. Only on the disposable test deck, if needed install missing note types,
   confirm template fields/HTML/CSS; do not overwrite existing types.
10. Preview one approved vocabulary and one grammar card. Export without audio.
    Verify actual destination, rendered fields, duplicate skip on retry.
11. Export one additional card with optional TTS audio. Verify playback and
    metadata. Never use a large export until this passes.
12. Record device/Android/AnkiDroid versions and results. Do not include
    API keys, personal deck contents, private logs, or signing credentials.

## Remaining release blockers
Physical ARM64 and real provider calls have not been verified. Current pinned
third-party native wheels need independent production provenance review;
debug tests are not a security audit. AnkiDroid writes/media are not tested
against the installed real app. Release signing is owner-managed. Large JSON
collections need performance tests. Mobile does not yet have full desktop
candidate editing, native multi-card batch calls, token accounting,
AI assessment of open writing, camera/PDF raster OCR, or all repair tools.
Do not merge or publish as a production release on the basis of CI alone.
