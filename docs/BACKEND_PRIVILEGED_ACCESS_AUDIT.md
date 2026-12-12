# Backend Privileged Access Audit

> **Historical Pre-Migration Document (2026-10-31):** This audit covers the earlier Firebase/Firestore prototype phase before ChatFlow migrated to its custom Node.js + Express + PostgreSQL + Socket.IO backend. Retained for engineering and security reference; see [`ARCHITECTURE.md`](ARCHITECTURE.md) and [`PROJECT_STATUS.md`](PROJECT_STATUS.md) for the current Android implementation.

**Date:** 2026-10-31 (Asia/Saigon)
**Scope:** Repository-only inventory and static review of backend/Admin SDK/service-account access. No credential contents were read or printed. No Firebase Production access, test account creation, deployment, code change, or emulator startup occurred.

## Executive result

**No backend component or privileged Firestore writer was found in the checked repository.** There is no Cloud Functions source/package, standalone server, webhook handler, scheduled job, Firebase Admin SDK use, or service-account initialization reference in application/source scripts/configuration. `firebase.json` configures only Firestore Rules and indexes; `.firebaserc` is absent. No privileged backend request flow was available to test.

This conclusion applies only to the repository and checked-in configuration. It does not prove that no manually deployed Cloud Function, service, service account, or IAM grant exists outside the workspace; those were not queried.

## Inventory

| Component | Files / configuration | Authentication and privilege | Assessment |
|---|---|---|---|
| Android application | `app/src/main/java/com/chatflow/android/data/firebase/FirebaseAuthRepository.kt`, `FirebaseSocialRepository.kt`, `FirebaseConversationRepository.kt`, `FirebaseUserProfileRepository.kt`; `app/build.gradle.kts` | Firebase Android client SDK (`firebase-auth`, `firebase-firestore`) and Google Services client configuration. Operations run as the signed-in client and are subject to Firestore Rules. | Not a backend/Admin SDK. No server endpoint or ID-token verification handler exists in this repository. |
| Rules test harness | `firestore-rules-tests/rules.test.js`, `stage-b-friend-requests.mjs`, `package.json` / lockfile | Firebase CLI, `@firebase/rules-unit-testing`, and Firebase client SDK. Tests use emulator endpoints and simulated authenticated Rules contexts. No `firebase-admin` dependency or Admin initialization was found. | Local test tooling, not a privileged service. |
| Firebase project config | `firebase.json` | Firestore Rules and indexes only; no `functions`, hosting, extensions, or server target is configured. | No backend deployment target in the repository config. |
| Documentation | `docs/ARCHITECTURE.md`, `docs/PROJECT_STATUS.md`, `docs/KNOWN_ISSUES.md` | Architecture describes trusted Cloud Functions as a possible/future boundary. Status/known-issues state that Cloud Functions are not implemented and identify future needs such as rate limiting, moderation and push notifications. | Documentation intent only; no corresponding backend implementation was found. |

Android client configuration consists of the Production app configuration only; no service-account, private-key, `.env`, PEM, P12 or similarly named credential file was found by the repository filename scan. Potential local credential contents were not opened.

## Request-flow checks

The backend-specific checks below are **not applicable** because no backend request handler exists in the workspace:

- Missing or invalid Firebase Auth ID token handling: no server endpoint accepts user requests.
- User A accessing user B's server-side resource: no privileged request route or server data-access function exists to exercise.
- UID spoofing in body/path: no backend request body/path authorization logic exists.
- Server-side input size/rate limiting: no backend handler exists.
- Webhook signature checks, scheduled triggers, and Cloud Function auth: no such implementation or registration was found.
- Admin SDK logging behavior: no Admin SDK service code or server logs exist in the workspace to inspect.

For direct Android Firestore access, the client does not constitute a privileged bypass. The separate `docs/FIRESTORE_SECURITY_AUDIT.md` records the 43/43 local Rules test result and the rules-enforced ownership/membership behavior. This backend audit did not rerun those Rules tests because there is no backend path to exercise.

## Findings

### Confirmed vulnerabilities

None found or reproduced.

### Critical / High / Medium

None identified in repository code or configuration.

### Low — test credential handling is present, not a privileged backend issue


### Not enough evidence to conclude

- Whether Firebase Console currently has manually deployed Functions/services or privileged IAM principals. No Production console/API access was performed.
- Whether any external CI system or operator script outside this repository holds Admin credentials.
- Whether the project will add server-side rate limiting/moderation/push workflows later. Current documentation lists these as future needs, not existing code.

## Test execution

No backend-specific tests were run: there is no backend process or endpoint in the workspace to test missing/invalid tokens, cross-user access, spoofed UID, oversized requests, or backend rate limits. No Auth/Firestore Emulator was started in this turn. No Production endpoint was contacted.

## Recommended work before adding a privileged backend

1. If a Cloud Function or server is introduced, require Firebase Auth ID-token verification, derive the acting UID from the verified token rather than request input, check resource ownership/membership server-side, validate and bound inputs, apply rate limits where abuse is possible, and avoid logging credentials or full tokens.
2. Review IAM/service-account scope and backend data mutations as a separate deployment review; this repository audit cannot establish external cloud state.
3. Keep service-account credentials out of the Android app and client configuration. No such credential was found in the reviewed repository files.

## Files changed

- `docs/BACKEND_PRIVILEGED_ACCESS_AUDIT.md` — this report only.

No application, Rules, IAM, credential, test, or Emulator configuration files were changed. No Firebase Production access or deployment occurred.

## Workspace cleanup update — 2026-10-31
The Android device-test runner and its local Emulator launcher/config were removed from the workspace after this audit. The Firestore Rules test harness/configurations remain independent and are not Android E2E infrastructure. Historical inventory above describes the workspace at audit time.


The Android device-test and emulator-orchestration scripts referenced in the original dated inventory have since been removed from this workspace. No backend or Admin SDK was added.
