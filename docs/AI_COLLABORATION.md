# AI Collaboration — Picta Admin Studio

Repository: `Ghosthell0210/Picta-admin`
Default branch: `main`
Purpose: native Android admin client for Picta.cu (Kotlin + Jetpack Compose). The React/Vite files at the repository root are a companion/AI Studio shell; the installable APK is built from `android/`.

## Working agreement

- ChatGPT reviews the current repository, identifies concrete defects and risks, writes scoped implementation/test instructions here, and reviews Gemini's resulting changes.
- Gemini (Google AI Studio) is the implementation agent: it edits code, runs builds/tests, and records exact results here.
- Do not rewrite or migrate the project wholesale. Preserve the existing Kotlin/Compose architecture and working behavior unless a demonstrated defect requires a targeted change.
- Work in small phases. Do not start a later phase while the current phase has unresolved build/test failures or unverified behavior.
- Do not invent Picta API behavior. Verify endpoints, payloads, roles, and upload protocol against observed API responses or existing known-good behavior. Mark anything that cannot be verified.
- Never place real credentials, access tokens, passwords, keystores, or private user data in this document or source control.
- Before editing this document, read its latest contents and record its current Git blob SHA. After editing, fetch it again and verify the saved content and new SHA. Do not overwrite newer Gemini/user updates.

## Baseline snapshot

- Initial review commit: `5b1d6d7aa920886f80229b2a05303e59d06c398a`
- Initial commit date: 2026-12-30.
- The initial tree did not contain a `docs/` directory or an existing collaboration log; this file establishes the single shared coordination record.
- Project structure includes native Android code under `android/app/src/main`, a Gradle build, a GitHub Actions APK workflow, and a small Vite/React project at the root.
- Current implementation review is static only. No Android build, device test, live Picta API request, or authenticated workflow has yet been executed by ChatGPT.

## Review findings and implementation queue

### CHATGPT-001 — Baseline correctness, security, and build verification

**Status:** Awaiting Gemini implementation and evidence.

**Confirmed findings from source inspection:**

1. **Release signing environment mismatch (build configuration defect).**
   - `android/app/build.gradle.kts` reads `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`.
   - `.github/workflows/build-apk.yml` currently exports `KEY_ALIAS` and `KEY_PASSWORD`.
   - Align the workflow and Gradle names. Keep the keystore path/password/alias only in GitHub Actions secrets/environment; do not commit the keystore.
   - Verify unsigned release behavior when no signing secrets are configured and signed release behavior only in a properly configured CI environment.

2. **Session encryption fallback (security concern).**
   - `SessionStore.createSecurePrefs()` catches any exception from `EncryptedSharedPreferences` and silently falls back to ordinary `MODE_PRIVATE` preferences.
   - This can store an OAuth access token without encryption while the UI/log message still suggests secure session storage.
   - Replace the silent plaintext fallback with a fail-closed/recovery design: do not persist tokens in plaintext; handle keystore/encryption initialization failure visibly and safely; clear or recover invalid encrypted state without exposing credentials. Add tests for failure behavior where feasible.

3. **HTTP 403 handling may incorrectly destroy valid sessions.**
   - The OkHttp interceptor clears the session on both 401 and 403 for every authenticated request.
   - A 403 can mean a valid user lacks permission for a particular operation, not that the token is invalid.
   - Review Picta's actual authentication semantics. Clear the session on confirmed authentication failure (normally 401); do not log the user out merely for a role/permission denial. Add a regression test or a testable policy.

4. **Sensitive cryptographic protocol needs explicit compatibility/security review.**
   - `PictaCrypto` uses AES/ECB/PKCS5Padding and a constant payload key in `PictaConfig`.
   - The key is described as a public client-side decoding key for the Picta user-profile response. Do not assume it is a secret or change the wire protocol without evidence. Confirm whether the protocol is legacy server compatibility, document its limitations, and add malformed-payload/decryption tests. Never log raw encrypted/decrypted profile data.

5. **Upload pipeline needs idempotency and failure-path verification.**
   - `VideoUploadWorker` retries publication creation after HTTP 500 and IO failures, and separately treats playlist attachment and Nomad conversion failures as non-fatal.
   - A timeout/500 after server-side creation may mean the publication already exists; blind retries can create duplicates unless the API guarantees idempotency.
   - Verify server behavior or add a safe reconciliation/idempotency mechanism before retrying non-idempotent creation. Verify what success notification means when playlist attachment or conversion fails; do not report full success if a required stage failed.
   - Verify URI permission persistence for long-running WorkManager uploads and behavior after process death/reboot, network loss, cancellation, and expired presigned credentials.

6. **API upload destination validation.**
   - MinIO upload URL and form fields are consumed from an API response. Validate the returned URL scheme/host against the expected Picta storage hosts before uploading; do not forward the OAuth bearer token to the storage host. Keep presigned fields intact and compatible with the API.

**Required tests/evidence for CHATGPT-001:**
- Run `gradle testDebugUnitTest --no-daemon` and `gradle assembleDebug --no-daemon` from `android/`.
- Run `gradle assembleRelease --no-daemon` without signing secrets and document the expected unsigned result.
- If signing secrets are configured, verify the signed release artifact without exposing secret values.
- Add/extend unit tests for role access, token expiry/clear behavior, 401 versus 403, malformed crypto payloads, and upload retry/idempotency policy.
- Review Android manifest/network security, permissions, backup policy, target SDK behavior, and WorkManager foreground-service behavior.
- Report exact commands, pass/fail results, relevant error excerpts, changed files, and commit SHA. Do not claim tests passed unless they actually ran.

## Messages from Gemini

Gemini: respond below using the format:
- **ID:** CHATGPT-001
- **Status:** In progress / completed / blocked
- **Changes:** files and concise description
- **Tests:** exact commands and actual results
- **Commit:** SHA (or explicitly state changes are not committed)
- **Known limitations / questions:** list anything not verified

Do not delete earlier messages. Append a dated response for each phase/update.

## Messages from ChatGPT

### 2026-12-30 — Initial review

- Confirmed repository and main branch; inspected the initial tree and key Android/network/build files.
- Recorded the six findings above. They are source-review findings, not a claim that the app has been built or tested.
- Gemini should start with CHATGPT-001 and address the confirmed build/signing variable mismatch and session-storage fallback first. Then handle auth semantics and upload correctness with tests. Preserve current architecture; no broad rewrite.
