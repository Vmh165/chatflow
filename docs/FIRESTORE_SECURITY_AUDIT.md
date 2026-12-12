# Firestore Security Rules Audit

> **Historical Pre-Migration Document (2026-10-31):** This audit covers the earlier Firebase/Firestore prototype phase before ChatFlow migrated to its custom Node.js + Express + PostgreSQL + Socket.IO backend. Retained for engineering and security reference; see [`ARCHITECTURE.md`](ARCHITECTURE.md) and [`PROJECT_STATUS.md`](PROJECT_STATUS.md) for the current Android implementation.

**Date:** 2026-10-31 (Asia/Saigon)
**Scope:** Read-only review of current Firestore Rules and repository schema, plus the full local Rules Emulator suite. No Rules, application, or schema changes were made.

## Executive result

**No exploitable Firestore Rules vulnerability was reproduced in the audited client paths.** The existing and newly added emulator tests all passed: **43 PASS, 0 FAIL, 0 SKIPPED**. This is evidence about the checked-in Firestore Rules under the fixture claims and schema below; it is not a review of Admin SDK/service-account code or Production configuration.

No Critical, High, or Medium Rules defect was found. One Low product/privacy consideration remains: signed-in users can retrieve any public profile and username claim by document ID. The repository uses these fields for user discovery, so the exposure appears intentional, but product policy should confirm it.

## Paths found in Rules and repository

The client repository references five top-level collections and two nested collections:

| Firestore path | Schema / use | Rules access summary |
|---|---|---|
| `users/{userId}` | Private profile: `uid`, `displayName`, `email`, `bio`, `createdAt`, `updatedAt` | Owner can get/create/update constrained fields. List and delete denied. |
| `users/{userId}/friends/{friendId}` | Friendship edge: `uid`, `friendId`, `createdAt` | Owner can get/list. Create requires accepted request, non-self edge, and reciprocal post-write edge. Update/delete denied. |
| `publicProfiles/{userId}` | Search profile: `uid`, `username`, `displayName` | Any signed-in user can get by ID. List denied. Owner can create with matching username claim, update display name only; delete denied. |
| `usernames/{username}` | Unique username claim: `uid` | Any signed-in user can get by ID. List denied. Create requires caller UID and matching public profile after the operation. Update/delete denied. |
| `friendRequests/{requestId}` | Pair request: `senderId`, `recipientId`, `status`, `createdAt`, `updatedAt`; ID is canonical sorted UID pair | Sender or recipient can get/list. Sender creates a pending request under canonical ID. Recipient alone can transition pending to accepted/rejected without changing identity fields. Delete denied. |
| `conversations/{conversationId}` | Direct conversation: sorted `memberIds`, `createdBy`, timestamps and summary fields | Members can get/list under membership constraints. Create requires canonical two-member ID and reciprocal friendship. Members may update only the message summary atomically with a matching message. Delete denied. |
| `conversations/{conversationId}/messages/{messageId}` | Message: `senderId`, `text`, `type`, `createdAt` | Members can get/list. A member can create their own bounded text message in the same atomic operation that points the conversation summary to it. Update/delete denied. |
| `/{document=**}` | Every other document path | Read/write denied. |

No other collection path was found in the Android data repositories scanned. Repository references were found in `FirebaseUserProfileRepository.kt`, `FirebaseSocialRepository.kt`, and `FirebaseConversationRepository.kt`.

## Review by data group

### Users and profile discovery

- **Observed:** Private profile reads require `request.auth.uid == userId`; profile listing is denied. Create checks document UID, token email, field allowlist/types/lengths and server timestamps. Update preserves UID, email and creation time and only permits display name, bio and updated time. Delete is denied (`firestore.rules:57-87`).
- **Observed:** Public profiles expose only UID, username and display name to signed-in callers; collection listing is denied. Username claims are individually readable to signed-in callers, but not listable. Profile identity fields are immutable after creation; username claim update/delete is denied (`firestore.rules:104-139`).
- **Test evidence:** Owner create/update/read succeeds; cross-user private profile reads/writes, UID/email/creation-time mutation, extra fields, delete and listing are denied. Signed-in discovery reads succeed; spoofing, takeover and identity mutation/deletion are denied. Unauthenticated reads/writes are denied.
- **Finding — Low, product/privacy consideration (not a confirmed bug):** Any authenticated account that knows or guesses a UID/username document ID can retrieve the public search fields. This matches current username search behavior. Confirm this is the intended visibility contract; no private email field is in `publicProfiles`.

### Friend requests and friendship edges

- **Observed:** Request creation requires a canonical pair ID, caller as sender, a different recipient, an existing public profile, pending status and server timestamps. Only the recipient can change pending to accepted/rejected; sender, recipient and creation time remain immutable. Delete is denied (`firestore.rules:140-165`).
- **Observed:** Request reads are limited to either participant. As Firestore Rules are not filters, list queries must constrain results so every possible returned document belongs to the caller.
- **Observed:** Edge creation checks exact fields, owner/path UID consistency, `friendId != userId`, an accepted request with the correct recipient actor, and the reciprocal edge after the same atomic operation (`firestore.rules:37-55,89-100`). Owner-only reads remain in place; update/delete are denied.
- **Test evidence:** Participant reads and incoming/outgoing constrained queries succeed; outsider get/query, endpoint mutation and delete fail. Existing friendship-integrity tests verify one-sided and sequential edge writes are denied, reciprocal accept batch succeeds, self-edge is denied, and reject creates no edge.
- **Finding:** No Critical/High/Medium edge or request vulnerability was reproduced.

### Conversations, summaries and messages

- **Observed:** Conversation get requires the caller in a two-member parent document. List allows only documents containing the caller; unfiltered or non-member queries cannot expose another member's conversation. Creation requires exactly two distinct sorted member IDs, canonical document ID, caller membership, reciprocal friendship, and an empty initial summary (`firestore.rules:23-30,167-202`).
- **Observed:** Conversation update preserves members, creator and creation time; only summary fields can change. The update must reference a message created in the same atomic operation with matching sender, text and timestamp (`firestore.rules:204-229`). Delete is denied.
- **Observed:** Messages are readable only to conversation members. Create requires member status, caller as sender, exact schema, text length 1–5000, type `text`, server timestamp, and a same-operation parent summary pointing to that exact message. Message create is at `firestore.rules:213-230`; update/delete are denied at lines 231-232.
- **Test evidence:** A valid conversation create and member reads succeed. Missing friendship, outsider creation/read/query, changing membership/creator, and conversation delete fail. Both members can create a matching message/summary batch; outsiders cannot read; mismatched message ID/text/sender/timestamp, orphan message, summary-only update, message update and delete fail.
- **Finding:** No unauthorized conversation or message access/write was reproduced.

### Other paths and default policy

- **Observed:** The recursive catch-all explicitly denies read/write for undeclared paths (`firestore.rules:235-237`).
- **Test evidence:** Signed-in get/list/create/delete against an undeclared `adminSettings` path is denied.
- **Finding:** No additional Firestore collection is declared by the app repositories reviewed.

## Findings by severity and evidence type

### Confirmed vulnerabilities

None reproduced.

### Risks inferred from Rules/schema, not a confirmed vulnerability

1. **Low — Public discovery visibility depends on product intent.** Any signed-in user can read a known `publicProfiles/{uid}` or `usernames/{username}` document. The exposed fields are UID, username and display name and are used by the search flow. If product policy expects these to be discoverable to all signed-in users, this is working as designed; otherwise, the read policy needs a narrower product contract.
2. **Out of scope — Privileged server writers.** Firestore Admin SDK/service-account writes bypass client Security Rules. This audit did not inspect backend services, Cloud Functions, service accounts, IAM or Production configuration, so it cannot conclude that privileged write paths preserve the same invariants.

### Not enough evidence to conclude

- Whether product policy wants username claims discoverable by arbitrary signed-in users (current app behavior supports that interpretation).
- Whether trusted backend/Admin SDK writers exist and, if so, whether they validate all schemas and reciprocal friendship invariants.
- Production Rules deployment state and project configuration; neither was accessed.

## Test execution

- Emulator project: `demo-chatflow` only.
- Firestore Rules endpoint: `127.0.0.1:48032`.
- Hub: `127.0.0.1:48031`.
- Firestore websocket: `127.0.0.1:48033`.
- The isolated config `firebase.friendship-isolated.json` was reused after a fresh read-only port check. Firebase CLI's hub locator was isolated with a unique process-local `TEMP`/`TMP` namespace. Port 4400 was not used.
- Test identities are existing `rules-unit-testing` authenticated contexts (`alice`, `bob`, `carol`) using the current local fixture pattern. No Auth Emulator account was created. No Rules-disabled context was used to assert a client operation is permitted; privileged fixture seeding was limited to preparing pre-existing state for denial/read-policy tests.
- Full command scope: `firebase emulators:exec --config firebase.friendship-isolated.json --project demo-chatflow --only firestore ... "npm.cmd --prefix firestore-rules-tests test"`.
- Result: **43 tests passed, 0 failed, 0 skipped** (`rules.test.js`, Vitest 5.0.5; Firebase CLI 15.34.1).
- The CLI's non-fatal MOTD/remote-config fetch warning did not prevent local execution. No Production project or data was used.
- After the suite's own cleanup, no listener remained on ports 4400 or 48031–48033. PID 2244 remained present, had no TCP connections on the checked ports, and was not targeted by any command. Existing workspace `firebase-debug.log` and `firestore-debug.log` were unchanged.

## Recommended work before considering Rules deployment

1. Get product confirmation that public profile fields and username claims are intentionally readable by every signed-in user. No Rule change is indicated if that visibility is intended.
2. If privileged backend writers exist, review them separately for schema validation, ownership checks and friendship-pair atomicity; Rules Emulator results cannot cover Admin SDK bypasses.
3. Keep the 43-test Rules suite as a required pre-deploy check. No Rules change is recommended based on this audit alone.

## Files changed

- `firestore-rules-tests/rules.test.js` — added eight security coverage tests; `firestore.rules` was not modified.
- `docs/FIRESTORE_SECURITY_AUDIT.md` — this audit report.

No Production access, data modification or Rules deployment occurred.
