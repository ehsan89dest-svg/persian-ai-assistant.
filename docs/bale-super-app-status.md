# Persian AI Assistant 2.0 — build and verification status

## Implemented in branch / PR #3
- MainActivity now uses BaleAiClient; the old Public AI key dialog is removed.
- BaleAiClient defaults to `http://localhost:5000` for Termux on the same phone.
- Remote server addresses must use HTTPS. Cleartext HTTP is permitted only for localhost.
- The app checks `/api/health`, sends chat to `/api/assistant`, and tries `/api/chat` as a fallback.
- The client sends common message/history field names and accepts several common response fields.
- Persian conversation instructions are included in the request payload.
- Local command routing was narrowed to avoid treating generic chat as a phone command.
- Dedicated Google search, Google Play search, and camera-launch handlers were added.
- Persian speech recognition request and Android TTS output remain dependent on device language services.
- Version bumped to 2.0.0; GitHub Actions builds and checks the debug APK.

## Build result
- GitHub Actions run: https://github.com/ehsan89dest-svg/persian-ai-assistant./actions/runs/52580383403
- Latest branch commit: `7886e434fea659347e9f2f6885b842619768b57d`
- The Gradle build, APK existence check, SHA-256 calculation, and artifact upload all succeeded.

## Still unverified / external dependencies
- The exact live request and response contract of the user's existing Flask service has not yet been confirmed against the running Termux server.
- The APK was not installed or exercised on a physical Android device during this build.
- Persian speech recognition and TTS depend on installed Android speech services.
- Device-specific permissions and local actions need real-phone acceptance testing.
- Termux must be running the Flask server on port 5000 when the app uses the default localhost address. The APK does not start Termux or the Apertus model.
- For a server on another device, the user must configure a reachable HTTPS address.

## Platform limits
A normal third-party Android app cannot power on a fully shut-down phone, guarantee always-on microphone operation, control every screen or app without system-level privileges, silently send messages through third-party messengers, or silently install apps. Such actions are not advertised as guaranteed features.

## Security
- No Public AI endpoint or API key is embedded in the APK.
- No service token or password is committed.
- Remote server addresses are restricted to HTTPS; HTTP is accepted only for localhost.
- The app's own AI requests carry user-entered conversation text to the configured Bale AI server. Do not send passwords or highly sensitive personal information.

## Release status
This is a successful debug build, not a fully device-certified release. The app should be tested on the target phone and against the actual Termux server before calling it production-ready.
