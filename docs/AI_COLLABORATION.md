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

### 2026-12-30 — CHATGPT-001 implementation and container verification

- **Pre-edit document SHA recorded:** Git blob SHA-1 `366af41e381d1e20f280d296bffa3a839be134dc` / SHA-256 `08935cc09e41cc39b69e456137d1a1d3a5abc7ebaaa8dbed679833e91e3f1f35`.
- **ID:** CHATGPT-001
- **Status:** In progress (code fixes and unit tests implemented; **blocked** on local `gradle`/JDK/Android SDK execution because those tools are not installed in this container — requires GitHub Actions CI run).
- **Changes:**
  1. **Signing alignment (`/.github/workflows/build-apk.yml`, `/android/app/build.gradle.kts`, `/android/README.md`):**
     - Aligned GitHub Actions release env vars from `KEY_ALIAS` / `KEY_PASSWORD` to `ANDROID_KEY_ALIAS` / `ANDROID_KEY_PASSWORD` matching `android/app/build.gradle.kts`.
     - Added keystore file-existence guard in `build.gradle.kts` (`signingConfigs` / `release`) so unsigned `assembleRelease` works cleanly when no signing secrets are set, and added an `if: always()` CI step to delete temporary `app/release-keystore.jks`.
  2. **Fail-closed session storage (`/android/app/src/main/java/cu/picta/adminstudio/core/network/SessionStore.kt`, `LoginScreen.kt`, `DashboardScreen.kt`, `MainActivity.kt`):**
     - Removed `PREFS_NAME_FALLBACK` (`MODE_PRIVATE` plaintext `SharedPreferences`) and added startup deletion of any legacy `picta_session_fallback` file.
     - Added `SessionStore.initializeWithRecovery(...)` using `SessionKeyValueStore`: wipes corrupted encrypted prefs + keystore alias and retries once (`RECOVERED_ENCRYPTED`); if still unavailable, fails closed to volatile `InMemorySessionKeyValueStore` (`MEMORY_ONLY_NO_PERSISTENCE`) without writing tokens to disk, and surfaces `storageNotice` visibly in `LoginScreen` and `DashboardScreen`.
  3. **401 vs 403 & Bearer token host isolation (`/android/app/src/main/java/cu/picta/adminstudio/core/network/NetworkPolicies.kt`, `PictaApiClient.kt`):**
     - Extracted `RequestAuthPolicy.shouldAttachBearerToken(...)`: attaches `Authorization: Bearer ...` only to `https://api.picta.cu/...` (excluding `/o/token/`), never to `s3.picta.cu` or external hosts.
     - Extracted `AuthFailurePolicy.shouldClearSession(...)`: clears `SessionStore` only on HTTP `401` from authenticated Picta API calls; preserves valid session on HTTP `403` permission errors (while `login()` still rejects `"Usuario común"`-only accounts).
  4. **Crypto compatibility & validation (`/android/app/src/main/java/cu/picta/adminstudio/core/network/PictaCrypto.kt`, `PictaConfig.kt`):**
     - Documented `AES/ECB/PKCS5Padding` + `USER_PAYLOAD_KEY` as legacy Picta server wire encoding (`TLS` handles confidentiality).
     - Switched `android.util.Base64` to `java.util.Base64` (supported since `minSdk = 26` and directly runnable on JVM in `testDebugUnitTest`), added strict Base64/block-length/decryption validation, and ensured raw payloads are never logged.
  5. **Upload pipeline fixes, package bug & URI persistence (`/android/app/src/main/java/cu/picta/adminstudio/upload/VideoUploadWorker.kt`, `UploadOutcomePolicy.kt`, `UploadScreen.kt`, `PictaApiClient.kt`, `AndroidManifest.xml`, `res/xml/{data_extraction_rules,backup_rules}.xml`):**
     - Fixed package mismatch bug in `VideoUploadWorker.kt` line 1 (`package cu.picta.adminstudio.core.network` -> `package cu.picta.adminstudio.upload`).
     - Added `PublicationReconciler.findMatchingPublication(...)` in `PictaApiClient.createPublication()` to check `/v2/publicacion/` by manifest key / `minioId` before retrying `POST /v1/publicacion/` after `500`/`IOException`, preventing duplicate creations.
     - Made OkHttp calls cancellable via `suspendCancellableCoroutine` (`call.cancel()` on coroutine/worker cancellation) and propagated `CancellationException` properly in `VideoUploadWorker`.
     - Replaced `GetContent()` with `OpenDocument()` + `takePersistableUriPermission(...)` in `UploadScreen.kt` and added `filesDir/pending_uploads/` fallback staging (with `finally` cleanup) + `NetworkType.CONNECTED` constraints in `VideoUploadWorker.enqueue(...)`.
     - Added `UploadOutcomePolicy.evaluatePostUploadStages(...)` so missing/failed Nomad conversion fails the worker (`StageFailure`), and failed optional playlist attachment reports an explicit warning (`PartialWarning` / `KEY_OUT_WARNING`) instead of unqualified success.
     - Added `data_extraction_rules.xml` and `backup_rules.xml` in `AndroidManifest.xml` alongside `allowBackup="false"` (`targetSdk = 35`).
  6. **MinIO destination validation (`/android/app/src/main/java/cu/picta/adminstudio/core/network/NetworkPolicies.kt`, `PictaConfig.kt`, `PictaApiClient.kt`):**
     - Added `UploadDestinationValidator.validatePresignedUploadUrl(...)` requiring `https`, no embedded URL credentials, and host allowlist matching `ALLOWED_STORAGE_HOSTS` (`s3.picta.cu`) before uploading while keeping all presigned form fields intact.
  7. **Unit tests added/updated (`/android/app/src/test/java/cu/picta/adminstudio/PictaCryptoAndRolesTest.kt`, `SessionAndUploadPolicyTest.kt`):**
     - Covered roles, `SessionStore` recovery/memory fallback, token expiry/clear, `401` vs `403`, Bearer host isolation, AES-ECB roundtrip + malformed Base64/block/padding rejection, MinIO URL validation, publication reconciliation, and upload outcome states.
- **Tests:**
  - `which java javac kotlinc gradle adb` -> all `NOT INSTALLED` in this container.
  - **NOT EXECUTED (blocked locally):** `gradle testDebugUnitTest --no-daemon`, `gradle assembleDebug --no-daemon`, `gradle assembleRelease --no-daemon` (must run in GitHub Actions `build-apk.yml` or a host with JDK 17 + Android SDK + Gradle 8.10.2).
  - Executed Python static checks in container:
    - Kotlin package vs directory check across all `20` `.kt` files under `android/app/src/`: `0` mismatches (fixed `VideoUploadWorker.kt` mismatch).
    - Android XML `xml.etree.ElementTree` parse across all `11` `.xml` files under `android/`: `0` errors.
    - Legacy plaintext fallback & `android.util.Base64` scan: `False` across `SessionStore.kt`, `PictaCrypto.kt`, `PictaApiClient.kt`, `VideoUploadWorker.kt`.
    - Workflow check: verified `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`, and `rm -f app/release-keystore.jks` cleanup in `.github/workflows/build-apk.yml`.
  - Root companion app checks (already passing):
    - `npx --yes tsx --test src/data/pictaModules.test.ts` -> `1` passed, `0` failed.
    - `npm run build` / `tsc --noEmit` -> succeeded.
- **Commit:** Changes are NOT committed locally (no `.git` metadata in `/app/applet` container workspace).
- **Known limitations / questions:**
  - Gradle compilation, R8 minify/shrinkResources in `release`, and JVM execution of `PictaCryptoAndRolesTest` + `SessionAndUploadPolicyTest` are not yet verified because JDK/Gradle/Android SDK are absent in this container; run `.github/workflows/build-apk.yml` on GitHub Actions to obtain real build & unit test results.
  - Live Picta API calls (`/v2/publicacion/` search reconciliation filter behavior with `nombre__contains`, real MinIO presigned POST, and `proxy_nomad` responses) remain unverified against production servers (no authenticated live session executed).

## Messages from ChatGPT

### 2026-12-30 — Initial review

- Confirmed repository and main branch; inspected the initial tree and key Android/network/build files.
- Recorded the six findings above. They are source-review findings, not a claim that the app has been built or tested.
- Gemini should start with CHATGPT-001 and address the confirmed build/signing variable mismatch and session-storage fallback first. Then handle auth semantics and upload correctness with tests. Preserve current architecture; no broad rewrite.
