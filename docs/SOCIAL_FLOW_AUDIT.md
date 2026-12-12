# ChatFlow friend flow audit

> **Historical Pre-Migration Document (2026-10-31):** This audit reviewed `SocialViewModel` and the earlier Firebase/Firestore prototype before ChatFlow migrated to its custom Node.js + Express + PostgreSQL + Socket.IO backend. Retained for engineering reference on ViewModel state/race-condition analysis; see [`ARCHITECTURE.md`](ARCHITECTURE.md) and [`PROJECT_STATUS.md`](PROJECT_STATUS.md) for the current Android implementation.

**Audit type:** source, test, UI, and local Firestore Rules review (read-only)  
**Date:** 2026-10-31  
**Runtime verification:** none performed for this audit. Existing results supplied by the project history are identified as historical evidence; this report does not claim current Production behavior.

## Scope reviewed

- `app/src/main/java/com/chatflow/android/feature/social/SocialViewModel.kt`
- `app/src/main/java/com/chatflow/android/data/firebase/FirebaseSocialRepository.kt`
- `app/src/main/java/com/chatflow/android/domain/social/SocialRepository.kt`
- `app/src/main/java/com/chatflow/android/domain/social/SocialModels.kt`
- `app/src/main/java/com/chatflow/android/feature/chat/ChatListScreen.kt`
- `app/src/main/java/com/chatflow/android/ui/ChatFlowApp.kt`
- `app/src/main/java/com/chatflow/android/MainActivity.kt`
- `app/src/test/java/com/chatflow/android/feature/social/SocialViewModelTest.kt`
- `app/src/test/java/com/chatflow/android/feature/chat/AccountSessionViewModelTest.kt`
- `firestore.rules`, `docs/KNOWN_ISSUES.md`, `docs/PROJECT_STATUS.md`, and prior friend-flow evidence retained in the historical project status.

No source or test was edited and no test, ADB, emulator, Firebase CLI, or Production operation was run.

## Architecture and request lifecycle

`ChatFlowApp` creates a UID-keyed `SocialViewModel`, collects its `StateFlow`, and starts/stops it in a `DisposableEffect`. `ChatListScreen` routes among Chats, Search, Friends, and Profile tabs. The Search and Friends tabs receive state and callbacks from the same ViewModel. `FirebaseSocialRepository` translates those calls to exact username document reads, Firestore listeners, a request transaction, and an accept/reject batch.

```mermaid
flowchart LR
  Search[Search tab] -->|query username| VM[SocialViewModel]
  VM -->|findByUsername| Repo[FirebaseSocialRepository]
  Repo -->|username claim then public profile| Search
  Search -->|send request| VM
  VM -->|sendRequest| Repo
  Repo -->|canonical pending request| Firestore[(Firestore)]
  Firestore -->|pending incoming/outgoing snapshots| Repo
  Repo --> VM
  VM -->|incoming/outgoing state| Friends[Friends and requests tab]
  Friends -->|accept or reject| VM
  VM -->|respondToRequest| Repo
  Repo -->|status update; on accept, reciprocal edge writes in same batch| Firestore
  Firestore -->|pending queries remove handled request; friend listener emits edges| Repo
  Repo --> VM
  VM -->|friends state| Friends
```

## Findings by priority

### 1. Confirmed bug — outgoing profile lookup can terminate the outgoing collector

- **Severity:** Medium
- **Location:** `SocialViewModel.kt:96–100`, especially `:100`; `FirebaseSocialRepository.kt:42–48`; UI `ChatListScreen.kt:227–234`.
- **Current behavior:** The outgoing flow's `.catch {}` handles upstream listener errors, but profile loading occurs in the downstream collector. `loadProfiles()` can throw from `getPublicProfile()`. That exception escapes the collector, cancels its collection job, and bypasses the upstream `catch`. Because the state copy evaluates `loadProfiles()` before assignment, the first outgoing snapshot can leave `outgoing` empty and expose no outgoing-specific error. The UI then renders the empty message “Bạn chưa gửi lời mời nào.”
- **Expected behavior:** A recipient-profile read failure should be represented in UI state without ending the outgoing request listener; later snapshots should still update the list.
- **Evidence/test:** Directly follows from the flow/catch boundary and the throwing repository call. No test currently injects an outgoing recipient-profile failure or verifies collector survival. The incoming-profile analogue now has a dedicated regression test.
- **Minimal handling:** Catch profile lookup failures inside the outgoing snapshot handler, update outgoing data/loading/error deliberately, and keep the listener collecting.

### 2. Confirmed bug — social listeners have no UI retry after terminal listener errors

- **Severity:** Medium
- **Location:** `SocialViewModel.kt:56–58, 73–78, 96–99, 102–105, 167–172`; `ChatListScreen.kt:199–252`.
- **Current behavior:** Incoming listener errors update `incomingError`; outgoing/friend errors update the shared `error`. The `catch` handlers complete their flows. `startListening()` returns while `accountJob` is active, and a child listener failure does not cancel the `SupervisorJob`; calling `startListening()` again therefore does not restart that listener. The Friends tab has no retry callback. A UID change or leaving/re-entering the authenticated composition can stop/start the ViewModel, but users have no explicit recovery control for a listener that has ended.
- **Expected behavior:** The user should be able to recover a failed listener without signing out or relying on incidental navigation.
- **Evidence/test:** `SocialViewModelTest` verifies listener failures and that calling `startListening()` while the account job remains active does not add another incoming collector. It does not verify a user-facing retry path. The UI source has no retry action for social errors.
- **Minimal handling:** Add a listener-specific retry/restart path and connect it to the affected error state; avoid restarting healthy listeners unnecessarily.

### 3. Confirmed UI gap — success messages are produced but not shown on Search/Friends tabs

- **Severity:** Low
- **Location:** `SocialViewModel.kt:127–137`; `ChatListScreen.kt:165–197, 199–252`.
- **Current behavior:** Successful send, accept, and reject set `state.info`. `SearchUsers` renders `state.error` and `state.searchMessage`, but not `state.info`. `FriendsAndRequests` renders `state.error` at the bottom, but not `state.info`. `ProfileEditor` renders info, but a friend action does not navigate to Profile. Thus these successful actions have no immediate success confirmation on the tab where they occur.
- **Expected behavior:** Show an action-specific success result where the user performed the action, or otherwise define that listener-driven removal/update is the intended confirmation.
- **Evidence/test:** Direct source evidence. ViewModel tests assert `info` is set for send/respond success; there are no Compose tests that assert it is rendered.
- **Minimal handling:** Render the relevant info state in Search and Friends, preferably near the corresponding action/list.

### 4. Risk — an older username search can replace the result for newer text

- **Severity:** Medium
- **Location:** `SocialViewModel.kt:109, 116–125`; `ChatListScreen.kt:169–181`.
- **Current behavior:** Each `search()` launches an independent action and there is no query token or cancellation of the prior lookup. `changeSearch()` clears the result but does not cancel an in-flight lookup. The search field remains enabled while `busy`; an older repository response can therefore arrive after the text changed or after a newer search and publish a result for the old query.
- **Expected behavior:** Only the latest query should publish a result/message for the visible search text.
- **Evidence/test:** The race is possible from the asynchronous code path; no current test controls search completion order. This is a code-based risk, not a reproduced test failure.
- **Minimal handling:** Associate results with a query generation or cancel/replace the prior search; add a controlled out-of-order completion test.

### 5. Risk — Firestore Rules permit a one-sided friendship edge

- **Severity:** Medium
- **Location:** `firestore.rules:32–46, 81–90`; repository batch at `FirebaseSocialRepository.kt:122–138`.
- **Current behavior:** The normal repository accept path writes both deterministic friend documents atomically with the request status. The Rules require an accepted canonical request for each edge, but each edge's `create` rule is evaluated independently and does not require the reciprocal edge to be created in the same operation. A permitted client write can therefore create only one edge. `friendshipExists()` requires both edges for friendship-dependent access, so a one-sided list entry could exist without working as a mutual friendship.
- **Expected behavior:** The data model should either guarantee mutual edge consistency or intentionally tolerate and repair one-sided entries.
- **Evidence/test:** The allowance follows from the local Rules predicates; the normal repository code writes both in one batch. The recorded Stage B emulator suite tested send/duplicate/opposite-direction/already-friends/reject, but the handover explicitly says accept and edge creation were not tested. No direct malicious/partial-edge Rules case is recorded.
- **Minimal handling:** Add an emulator Rules test for a single-edge write after acceptance; then decide whether Rules should enforce reciprocal consistency or whether a trusted repair path is required. Do not infer Production Rules behavior from the checked-in file.

### 6. Risk / product definition needed — loading and terminal request states are not fully represented

- **Severity:** Low
- **Location:** `SocialViewModel.kt:26–42, 73–105`; `ChatListScreen.kt:203–239`; repository query filters at `FirebaseSocialRepository.kt:50–68`.
- **Current behavior:** Incoming has loading/error state. Outgoing and friends do not have first-snapshot loading state, so empty text can display before the first listener snapshot. All request listeners filter `status == pending`, so accepted/rejected requests disappear from incoming/outgoing lists. Outgoing UI labels every visible item “đang chờ phản hồi”; it has no terminal rejected status or rejection notification. When incoming sender-profile loading fails, the request remains visible with an error, while its row fallback still says “Đang tải hồ sơ”.
- **Expected behavior:** Product requirements should define whether initial empty states wait for snapshots, whether senders need a rejected outcome, and how a failed per-row profile load is labeled.
- **Evidence/test:** Source and UI establish the current behavior. `SocialViewModelTest` checks outgoing is empty before its first snapshot, but does not test UI messaging; no test defines rejected-request presentation. The project handover records that rejected requests disappear from the outgoing pending query and are not shown as rejected in UI.
- **Minimal handling:** Define these states first; then add explicit loading/terminal/profile-error state only where product behavior requires it.

### 7. Risk — global `busy` prevents rapid UI taps but provides no per-action progress

- **Severity:** Low
- **Location:** `SocialViewModel.kt:140–154`; `ChatListScreen.kt:178–192, 219–223`.
- **Current behavior:** The ViewModel now counts concurrent actions, and the UI disables search/send/accept/reject while any social action is active. Search shows a spinner when `searchLoading`; send and accept/reject buttons only become disabled and keep their original labels. A callback invoked outside the current rendered UI can still start duplicate actions; there is no per-request in-flight guard.
- **Expected behavior:** The user should see which request is being processed; whether same-request action deduplication is required should be explicit.
- **Evidence/test:** Concurrency tests cover send busy state and accept/reject busy state using a fake repository. They do not assert a Compose button spinner/label or server outcome for competing actions on one request.
- **Minimal handling:** If duplicate same-request operations are disallowed by product semantics, add a request-ID-scoped in-flight guard and a UI test; otherwise retain the current global disable behavior and clarify progress feedback.

## Behaviors with supporting evidence

- **Username lookup normalization:** `findByUsername()` trims whitespace, removes one leading `@`, lowercases, validates `^[a-z0-9_]{3,20}$`, and reads one username claim rather than listing usernames. The ViewModel filters a result whose UID matches the current user. The historical UI handover records successful case-insensitive, `@`-prefixed, whitespace-padded, missing-user, and self-search examples. Current unit tests do not cover search normalization/self/empty/error.
- **Send constraints:** The ViewModel and repository reject self-send. The repository uses a sorted canonical request document ID and checks for an existing outgoing friendship in a transaction. Its failure path translates existing pending/accepted/rejected documents into user-facing messages. The historical Stage B Firestore Rules Emulator run recorded 5/5 scenarios passing for create/query, duplicate send, opposite-direction race, already-friends, and reject. That harness used Firebase JS SDK contexts against local Rules and mirrored repository operations; it is not a test of the Kotlin repository or current Production configuration.
- **Accept/reject writes:** Accept updates request status and writes both deterministic reciprocal friend documents in one batch. Reject changes request status without writing friend edges. Local Rules limit request status changes to the recipient and pending-to-accepted/rejected transitions; edge creation requires an accepted request. `SocialViewModelTest` covers action success/failure using a fake, but not Firestore batch effects. The handover records accept/edge integration as untested.
- **Listener and account lifecycle:** `startListening()` is idempotent while active; `stopListening()` cancels the account scope and clears state. `ChatFlowApp` keys social ViewModels by UID and stops them from `DisposableEffect`. Existing `SocialViewModelTest`/`AccountSessionViewModelTest` cover fake listener count, restart after stop, same/different UID isolation, and lifecycle. Historical results supplied for this project show 18/18 SocialViewModel and 4/4 AccountSession tests passing. They do not constitute Compose/Auth or Firestore integration coverage.

## Test coverage map

| Area | Existing coverage | Gaps |
|---|---|---|
| Incoming/outgoing/friend snapshots and listener errors | Social VM fake snapshots, state, and collector behavior | Outgoing profile lookup failure; retry/reconnect behavior after each listener terminates |
| Request profile errors | Incoming profile failure, loading termination, and next snapshot recovery | Outgoing recipient profile failure; UI row state after profile failure |
| Send/action state | Send success/failure/repeated/concurrent; accept/reject success/failure and overlap via fake | Search; repository message translation; real duplicate/transaction behavior in Kotlin repository |
| Search normalization/self/missing user | Historical UI evidence in handover | Current VM unit tests and Compose regression coverage; stale completion order |
| Rules/send integrity | Historical local Rules emulator: 5 Stage B scenarios | Kotlin Firebase repository execution; accept/reject edge batch; single-edge Rules write |
| UI feedback and disabled/loading states | No Compose tests identified | Success messages, busy indicators, empty/loading/error states, delayed listener updates |
| UID lifecycle | Fake listener lifecycle and state reset tests | In-flight social action cancellation/restart on same UID; full Auth/navigation integration |

## Recommended work order

1. Contain outgoing profile lookup failures so the outgoing listener survives and its state reports the failure.
2. Add a social-listener retry path and tests for incoming, outgoing, and friends independently.
3. Add controlled search completion-order tests and ensure old results cannot replace current query state.
4. Add ViewModel/Compose coverage for visible send/accept/reject success, failure, and progress feedback.
5. Add Firestore Rules Emulator coverage for accept batches, reciprocal edges, competing accept/reject, duplicate response, and a single-edge write; reconcile with the local Rules before making any Production claim.
6. Decide whether initial outgoing/friends loading and rejected outgoing requests require distinct UI states; then test the agreed behavior.

Before integrated UI testing, prioritize fake-based unit tests for outgoing profile failures, listener recovery, stale search responses, and action feedback; then test the repository batch against the local Rules Emulator. UI/device testing remains a separate stage and depends on the currently documented ADB/AVD readiness.
