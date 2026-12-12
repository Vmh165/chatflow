# Firestore Friendship Edge Integrity Audit

> **Historical Pre-Migration Document (2026-10-31):** This audit covers the earlier Firebase/Firestore prototype phase before ChatFlow migrated to its custom Node.js + Express + PostgreSQL + Socket.IO backend. Retained for engineering and security reference; see [`ARCHITECTURE.md`](ARCHITECTURE.md) and [`PROJECT_STATUS.md`](PROJECT_STATUS.md) for the current Android implementation.

**Date:** 2026-10-31 (Asia/Saigon)
**Scope:** Local Firestore Rules and isolated Rules Emulator tests only. No Production access or Rules deployment.

## Executive result

The checked-in Rules do **not** enforce a two-edge friendship invariant. A valid accept batch that changes a pending request to `accepted` can create either direction alone. Both one-sided cases were reproduced against the Rules Emulator and their tests failed because Firestore accepted the writes. The reciprocal accept batch succeeds.

The Rules also allow a self edge if an `accepted` self-request document already exists. Normal client Rules deny creation of a self-request, so this self-edge case requires invalid pre-existing or privileged-created data; the edge rule itself does not reject it.

Third-party creation/update and owner update/delete attempts are denied. Rejecting a request leaves both edges absent.

## Actual schema and application behavior

- Edge path: `users/{ownerUid}/friends/{friendUid}`.
- Edge fields: exactly `uid`, `friendId`, `createdAt`; `uid == ownerUid`, `friendId == path friendUid`, and `createdAt == request.time`.
- Request path: `friendRequests/{canonicalUidPair}`; the document stores `senderId`, `recipientId`, `status`, `createdAt`, and `updatedAt`.
- `FirebaseSocialRepository.respondToRequest()` (`app/src/main/java/com/chatflow/android/data/firebase/FirebaseSocialRepository.kt:122-139`) uses a Firestore batch. It updates the request status and, for accept, writes both reciprocal edge documents in that batch. Reject only updates request status.

## Current Rules

`firestore.rules:37-47` implements `acceptedRequestForEdge(userId, friendId)`. It checks that the canonical request exists after the atomic operation, is accepted after the operation, and that the caller matches the recipient for the relevant orientation.

`firestore.rules:81-90` permits the owner to get/list edges. Create checks the exact edge shape and `acceptedRequestForEdge(...)`. Update and delete are explicitly denied.

The create rule does not:

- require `friendId != userId`;
- check `existsAfter()`/`getAfter()` for the reciprocal edge.

Therefore each edge is authorized independently. `getAfter()` on the accepted request proves the request transition, but does not prove the pair of edge documents exists after the batch.

## Emulator and fixture details

- Project ID: `demo-chatflow` (demo project; no Production project used).
- Firestore: `127.0.0.1:8181`, from `firebase.stage-b.json`.
- Hub/logging ports in that config: `4481` / `4581`.
- Test identities are `rules-unit-testing` authenticated contexts (`alice`, `bob`, `carol`); this does not create Auth Emulator accounts. No credentials or tokens were read or printed.
- `rules.test.js` clears the isolated Firestore test database after each test. No Auth Emulator or Android Emulator was used.
- The CLI used the already installed Android Studio JBR 25 for this one process; no system Java configuration changed.

**Environment caveat:** Before launch, the configured Stage B ports and the known Firestore/Auth ports were free. Firebase CLI then reported an existing emulator hub at default port `4400` (reported PID `2244`) and warned about multiple suites for the same demo project. It still launched the test Firestore process on `8181`. `emulators:exec` completed its own shutdown. Afterwards no listener was observed on `4400`, `8181`, `4481`, `4581`, or `9151`; PID `2244` still existed as a Node process. I cannot establish from this check whether the pre-existing hub had already stopped independently or was affected by the CLI shutdown. No explicit command was issued against PID `2244`; verify any other task that depended on that hub before relying on its emulator state.

## Test results

Command used the isolated Stage B config and `CHATFLOW_RULES_FIRESTORE_PORT=8181`:

```text
firebase emulators:exec --config firebase.stage-b.json --project demo-chatflow --only firestore --log-verbosity QUIET "npm.cmd --prefix firestore-rules-tests test"
```

Result: **34 tests total; 31 passed, 3 failed; 0 skipped.** The 3 failures are expected-denial assertions that exposed currently allowed writes.

| Scenario | Test result | What the Emulator demonstrated |
|---|---|---|
| Alice accepts Bob's request but writes only `Aâ†’B` | **FAIL** | The atomic accept plus one edge was accepted; no reciprocal edge was required. |
| Bob accepts Alice's request but writes only `Bâ†’A` | **FAIL** | The reverse one-sided atomic accept was also accepted. |
| Both reciprocal edges in the accepted-request batch | **PASS** | The normal two-edge atomic accept batch succeeded. |
| Self request creation, then self edge with a privileged-seeded accepted self request | **FAIL** (conditional case) | Self-request creation was denied, but the edge create succeeded when the accepted self-request already existed. |
| Third party creates an edge between Alice and Bob | **PASS** | Denied. |
| Third party changes an existing edge | **PASS** | Denied. |
| Owner changes UID/relationship fields or deletes an edge | **PASS** | Set-as-update, update, and delete were denied; seeded data remained unchanged. |
| Reject request and inspect both edge paths | **PASS** | Request became rejected and neither edge existed. |
| Existing accept coverage in `rules.test.js` | **PASS** | Recipient batch transition and reciprocal edges succeeded. |

The first two failures directly establish the one-sided-edge defect under a valid pending-to-accepted operation. The self-edge failure is limited to malformed/pre-existing accepted self-request data; the current request-create rule separately rejects a self-request.

The harness additions are in `firestore-rules-tests/rules.test.js:314-448`. The two one-sided assertions failed with `Expected request to fail, but it succeeded.`; the self-edge assertion failed with the same message. All other existing and added tests passed.

## Minimal Rules change to consider

Do not apply this change without approval. At edge creation, in addition to the current request check:

1. Require `friendId != userId`.
2. Require the reciprocal path `/users/{friendId}/friends/{userId}` to exist after the same operation and verify its `uid == friendId` and `friendId == userId` fields using `existsAfter()`/`getAfter()`.

That enforces the resulting reciprocal state while allowing the existing accept batch, which writes both documents atomically. It can also permit repairing a one-sided legacy state by creating its missing reciprocal edge, provided the accepted request and caller orientation remain valid. Re-run both accept and one-sided tests after any approved Rules change. Reject should remain unaffected because it writes no edge.

## Changed files and boundaries

- Added this report: `docs/FIRESTORE_FRIENDSHIP_INTEGRITY_AUDIT.md`.
- Updated Rules Emulator tests: `firestore-rules-tests/rules.test.js`.
- `firestore.rules`, `FirebaseSocialRepository.kt`, Firebase configuration, and Production data were not changed. No deployment occurred.

## Follow-up: approved reciprocal-edge Rules change (2026-10-31)

**Status: BLOCKED / NOT VERIFIED. No Rules deployment occurred.**

### Change made

- `firestore.rules`: added `reciprocalEdgeExistsAfter(userId, friendId)`, requiring a non-self counterpart path at `users/{friendId}/friends/{userId}` to exist after the operation and its `uid` / `friendId` fields to match the reciprocal orientation. The create rule now rejects `friendId == userId` and requires that reciprocal post-write state, in addition to the existing accepted-request and ownership/shape/timestamp checks. Update and delete remain denied.
- `firestore-rules-tests/rules.test.js`: added coverage for creating both edges in separate operations. Existing one-sided, reciprocal accept, self, outsider, mutation/delete, and reject tests were rerun as part of the suite.

### Emulator isolation and test run

The isolated command used project `demo-chatflow`, Firestore port `8181`, and the existing `firebase.stage-b.json` hub/logging ports `4481` / `4581`. Process-local Java 25 and CLI configuration isolation were used. The CLI output nevertheless discovered a hub locator at `127.0.0.1:4400` (PID `2244`) and warned that multiple emulator suites were running. This contradicted the preflight listener query, which had shown no listener on the checked ports. The CLI's shutdown output included stopping the emulator hub. Per the isolation requirement, no further test runs were made and no command was issued directly to PID 2244.

After the run, no listener was observed on ports `4400`, `8181`, `4481`, `4581`, or `9151`; PID `2244` still appeared as a Node process. Its independent purpose/state remains unverified. Do not rely on or disturb that process without separate approval.

### Test result (not a valid completion signal)

The suite executed 35 tests: **33 passed, 2 failed, 0 skipped**. The outcome is not accepted as final verification because the CLI detected the pre-existing hub and isolation cannot be guaranteed.

1. `requires reciprocal edges when Alice accepts Bob's request` failed during its setup: the fixture is written as Alice while claiming Bob is the sender, which violates the existing request-create ownership rule. It does not demonstrate a failure of the reciprocal-edge rule. The fixture needs correction before a valid test.
2. `denies creating reciprocal edges in two separate operations` reached its post-denial check but attempted to read Bob's edge using Alice's client; current read policy correctly denies that read. The existence assertion needs to query each edge as its owner.

The run showed no failure in the valid reciprocal accept/reject scenarios, but given the hub conflict and these test defects, it is not sufficient to claim all security cases pass. Existing critical cases remain unverified until isolation and the two test assertions are corrected.

### Production and data boundaries

The CLI used the explicit demo project and local Firestore Emulator; no Production login or deploy command was run. Test fixtures used rules-disabled context only where existing tests intentionally seed state. No ADB, Android Emulator, app data, or repository code was changed. No Firebase Production data was accessed.

### Next required work

Before another run, establish an emulator setup that cannot discover or stop the unrelated hub, correct the two test cases above, then rerun the complete Rules suite with explicit isolated ports. Do not deploy until the full security suite passes.

## Follow-up: isolated verification after harness corrections (2026-10-31)

**Status: PASS for local Rules Emulator suite. No Rules deployment occurred.** This addendum supersedes the prior BLOCKED/NOT VERIFIED status above for the checks listed here; the historical findings and previous interrupted run records are retained.

### Harness corrections

- `requires reciprocal edges when Alice accepts Bob's request`: Bob's authenticated test client now creates the pending request as its sender. Alice then performs the intentionally incomplete accept batch. The expected denial is unchanged; this tests that one edge cannot accompany an accepted transition without the reciprocal edge.
- `denies creating reciprocal edges in two separate operations`: both create attempts remain expected denials. The absence check now reads Alice's edge as Alice and Bob's edge as Bob, matching the existing owner-only read policy. No read Rule was broadened.

### Isolated emulator configuration

- Added `firebase.friendship-isolated.json` at the project root. It points to the workspace's `firestore.rules` and binds only to `127.0.0.1`.
- Project ID: `demo-chatflow` (explicit CLI option; `.firebaserc` is absent).
- Hub: `127.0.0.1:48031`.
- Firestore Rules endpoint: `127.0.0.1:48032`.
- Firestore websocket port: `127.0.0.1:48033`.
- Firebase CLI 15.34.1 `emulators:start --help` exposes no hub-port flag. The installed CLI source (`lib/emulator/controller.js`, `getListenConfig`) reads `emulators.<name>.host` and `.port` from config, and its constants define 4400 only as the default. Hub locator files are read from Node's `os.tmpdir()`. The successful run used a new, unique process-local `TEMP`/`TMP` directory and verified Node resolved that directory; its `hub-demo-chatflow.json` did not exist before startup. Thus the stale locator associated with PID 2244 was outside this invocation's locator namespace.
- Before startup, no TCP connections/listeners were observed on 4400 or 48031-48033, and PID 2244 had no TCP connection. After shutdown, these ports again had no listeners; PID 2244 remained present. No command was sent to PID 2244. The CLI's `emulators:exec` cleanup applied to the suite started by this invocation only.
- The CLI emitted a non-fatal warning that it could not fetch its MOTD/remote config due network restrictions. It did not prevent local tests.

### Full Rules suite

Command scope: `firebase emulators:exec --config firebase.friendship-isolated.json --project demo-chatflow --only firestore ... "npm.cmd --prefix firestore-rules-tests test"`; process-local JDK was Android Studio JBR 25. Start: `2026-10-31 08:31:28 +07:00`; finish: `08:31:50 +07:00`.

**35 tests: 35 PASS, 0 FAIL, 0 SKIPPED.** The complete `rules.test.js` suite ran, not a filtered subset.

| Security behavior | Result |
|---|---|
| Alice accepts Bob's request with only Alice?Bob | **PASS** — denied as expected |
| Bob accepts Alice's request with only Bob?Alice | **PASS** — denied as expected |
| Accepted request plus both reciprocal edges in one batch | **PASS** — allowed |
| Attempt to create the two edges in separate operations | **PASS** — each operation denied; no partial edge remains |
| Self-edge against a Rules-disabled seeded accepted self-request | **PASS** — denied |
| Outsider create and update attempts | **PASS** — denied |
| Owner changes edge UID/relationship or updates an existing edge | **PASS** — denied |
| Owner deletes edge | **PASS** — denied |
| Normal accept path | **PASS** — request transition and both edges succeed |
| Reject path | **PASS** — request is rejected and neither edge exists |

The other 25 Rules tests also passed. The suite uses Rules Unit Testing authenticated contexts; it does not create Auth Emulator accounts. No data was sent to Production. Existing workspace `firebase-debug.log` and `firestore-debug.log` were unchanged; emulator output logs were written under the invocation's unique temp working directory.

### Rules review and boundaries

`firestore.rules` was not changed during this verification turn. The current create condition directly rejects self-edges, verifies the accepted request and caller orientation as before, and requires the counterpart document to exist after the same atomic operation with reciprocal `uid` and `friendId`. Both writes in the repository's accept batch satisfy this post-write check. A separate operation cannot satisfy it when the counterpart edge is absent. Owner-only reads and denied update/delete rules remain unchanged.

No Production credentials were used, no Production data was accessed, and no deploy command was run.

### Files changed in this follow-up

- `firestore-rules-tests/rules.test.js`
- `firebase.friendship-isolated.json`
- This report (`docs/FIRESTORE_FRIENDSHIP_INTEGRITY_AUDIT.md`)

An earlier temporary config under `firestore-rules-tests/` was removed before any emulator startup; it is not part of the final file set.
