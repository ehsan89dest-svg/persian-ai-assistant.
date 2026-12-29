# Bale AI Super App v2 — integration status

This branch is experimental. It is not a finished release or a verified APK.

## Implemented in this branch
- BaleAiClient.kt: HTTPS-only configurable Flask client, Persian-compatible UTF-8, IO dispatcher, bounded history, timeouts, JSON reply parsing.
- No Public AI endpoint or token is used by this new client.

## Still required
- Wire BaleAiClient into MainActivity and remove the old key dialog.
- Verify the Flask /api/assistant request and response schema against the actual server.
- Configure an authenticated HTTPS endpoint and verify reachability from the Android device.
- Keep Android permissions explicit and local commands separate from AI chat.
- Test Persian recognition, TTS, local actions, server errors, and build APK.

## Security
Do not commit API keys, passwords, private addresses, or authentication tokens.
A phone on the same Wi-Fi may reach a local Flask server only if networking and firewall allow it; HTTPS requires a valid certificate.
Do not expose an unauthenticated Flask service to the public internet.

## Acceptance checks
1. Local command opens the intended Android action.
2. General Persian question reaches Bale AI and returns a Persian answer.
3. No Public AI key prompt remains in the integrated UI.
4. Offline and timeout errors are readable.
5. Gradle build succeeds and APK is tested on device.
