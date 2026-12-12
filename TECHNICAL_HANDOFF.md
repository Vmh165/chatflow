# ChatFlow Technical Handoff

Updated: 2026-12-12 (Asia/Saigon)

This document describes the source in this repository. The active backend source and tests were mirrored into `backend/` without uploads, local credentials, checkpoints or backup copies. Treat `backend/` as the versioned source of record going forward. No database migration was run as part of preparing this handoff.

## Repository layout

```text
app/                 Android application, tests and resources
backend/src/          Express API, services, Socket.IO handlers
backend/prisma/       Prisma schema and ordered SQL migrations
backend/test/         Node unit, socket and opt-in PostgreSQL tests
backend/scripts/      Backend/database verification helpers
docs/                API contracts, known issues and historical audits
README.md             Setup and quick commands
PROJECT_STATUS.md     Evidence-based current status and remaining work
TECHNICAL_HANDOFF.md  Architecture, contracts and continuation guide
```

## Android architecture

- Single `:app` module; application ID `com.chatflow.android`; Kotlin/JVM 17, `minSdk 24`, `targetSdk 36`, `compileSdk 37`.
- Jetpack Compose UI and Material 3; ViewModels expose UI state via `StateFlow`.
- `domain/` contains models and repository contracts. `data/backend/` contains HTTP/Socket.IO clients, DTO parsing, session storage and concrete repositories. `feature/` contains screens and ViewModels. `ui/ChatFlowApp.kt` composes authenticated navigation and root-level call UI.
- REST uses OkHttp and `AuthInterceptor`; realtime uses Socket.IO with the authenticated session token. `BackendSessionStore` encrypts session data with AES-GCM and an Android Keystore key under `noBackupFilesDir`.
- `feature/call/NativeWebRtcClient.kt` owns `PeerConnection`, audio/video tracks, SDP and ICE. `WebRtcManager.kt` adapts it to Socket.IO. Camera/microphone access still needs device-level validation.

## Authentication and messaging flow

1. `AuthViewModel` calls `BackendAuthRepository` (`POST /api/auth/register`, `POST /api/auth/login`). The received JWT and account metadata are persisted by `BackendSessionStore`.
2. REST requests receive `Authorization: Bearer <token>` from `AuthInterceptor`; the Socket.IO handshake supplies the token. Backend middleware verifies the JWT and derives user identity from it.
3. Conversation and message REST operations are implemented in `BackendConversationRepository`. `ChatViewModel` combines API state with socket events. The backend checks conversation membership before protected conversation operations.
4. The Socket.IO chat handler supports conversation join/leave, typing, delivery/read receipts, send/edit/recall and emits message/status updates to authenticated rooms. See `backend/src/socket/chatSocket.js` for payload validation and authorization checks.

## Backend and configuration

- Node.js/Express 5, Prisma 6, PostgreSQL, Socket.IO 4 and JWT. Entry point: `backend/src/server.js`.
- Backend env values belong in ignored `backend/.env`, created from `backend/.env.example`. Required runtime values include `DATABASE_URL` and a `JWT_SECRET` of at least 32 characters. Production also requires explicit `CORS_ORIGINS`; configure proxy addresses only when the deployment topology requires them.
- Optional media traversal configuration: `STUN_SERVER`, and the `TURN_SERVER`, `TURN_USERNAME`, `TURN_CREDENTIAL` set. Real network traversal/media quality is not established by unit tests.
- Android API base URL precedence: `-PCHATFLOW_API_BASE_URL=...`, `CHATFLOW_API_BASE_URL` environment variable, ignored root `local.properties`, then placeholder `http://example.com/`. Debug permits cleartext HTTP for development; Release rejects cleartext and requires HTTPS. Release signing is not configured.
- Run the backend from `backend/` with `npm start` or `npm run dev`. Install dependencies with `npm ci` only when needed.

## REST API surface

The Express server mounts these route groups:

| Mount | Implemented endpoint families |
|---|---|
| `/api/auth` | `POST /register`, `POST /login` |
| `/api/users` | `GET /me`, `PATCH /me`, `PATCH /me/avatar`, `PATCH /me/status`, `GET /search`, block list/actions/status and authenticated avatar download |
| `/api/friends` | friend list/removal and incoming/outgoing request, accept/reject/cancel operations |
| `/api/chat` | conversations, direct conversations, messages, attachments/files, media/files, groups/members/roles/ownership/requests, history/search and call logs |
| `/api/notifications` | list, mark one read, mark all read |
| `/api/call` | `GET /ice-servers`, `GET /history` |

For exact request/response behavior, inspect `backend/src/routes/` and the corresponding controller. API source/tests do not prove a remote deployment is running the same version.

Call Log endpoint implemented in source:

```http
GET /api/chat/conversations/:conversationId/call-logs?limit=30&before=<id-or-ISO-timestamp>
Authorization: Bearer <JWT>
```

It requires conversation membership and returns `{ callLogs, pagination: { limit, hasMore, nextCursor } }`. The independent contract is [`docs/CALL_LOG_API_CONTRACT.md`](docs/CALL_LOG_API_CONTRACT.md). The endpoint and persistence have not yet passed a live PostgreSQL integration test.

## Socket.IO events

### Chat

Client events include `join_conversation`, `leave_conversation`, `typing`, `message_delivered`, `mark_messages_read`, `edit_message`, `recall_message`, and `send_message`. Server events include `new_message`, `typing`, `message_delivery_updated`, `message_read`, `message_edited`, `message_recalled`, `notification_new`, and `user_status`.

### Audio/video call signaling and recovery

The call server authenticates the socket and checks call membership before relaying call SDP/ICE. The signaling flow is:

1. Caller sends `call_initiate`; callee receives `call_incoming`.
2. Callee sends `call_accept` or `call_reject`; caller receives `call_accepted` or `call_rejected`.
3. Caller/callee exchange `call_offer`, `call_answer` and `call_ice_candidate`.
4. Either side sends `call_end`; peers receive `call_ended`. Unanswered calls can emit `call_timeout` and `call_missed`.

Reliability events are `call_heartbeat`, `call_resume`, `call_reconnecting`, `call_peer_reconnected`, `call_ice_restart_request`, and `call_ice_restart_requested`.

- Android sends participant heartbeats every 10 seconds during an accepted call. Backend watchdog considers a participant stale after 45 seconds and then gives that participant a 30-second recovery grace period.
- Reconnect uses the authenticated user identity and call ID to reattach the new socket, cancel that user's disconnect timer and rejoin the call room. It does not restore a destroyed Android process or a lost `PeerConnection`.
- ICE `DISCONNECTED` retains the peer connection/media while recovery may occur. ICE `FAILED` requests bounded restart; caller creates an ICE-restart offer, and candidates received before remote SDP is ready are buffered.
- When recovery is exhausted, Android ends the call. Device-specific ICE restart success is **not tested on hardware**.

Terminal Call Log service events are `call_log_created` and `call_log_updated`; the payload is `{ event, conversationId, callLog }` and is emitted to the conversation room and participant user rooms after persistence. They are distinct from call signaling's `call_ended` event.

## Database and migrations

- Prisma schema: `backend/prisma/schema.prisma`; migrations: `backend/prisma/migrations/`.
- Call signaling state is represented by `Call` (`CallType`, `CallStatus`). Call history is `CallLog` with unique `callId`, conversation/caller relations, participants, terminal status, timestamps and duration. Migration: `20261203214500_add_call_logs`.
- Call Log terminal statuses: `COMPLETED`, `MISSED`, `REJECTED`, `CANCELLED`, `INTERRUPTED`. Duration excludes ring time and is zero for unanswered calls. `callId` uniqueness plus service handling prevents duplicate history records.
- **Review before enabling:** `resolveConversationId()` creates a `DIRECT` conversation if a call ends before a direct conversation exists. Confirm that behavior is intended; it is not covered by live DB verification.
- **Call Log Android feature gate remains OFF.** PostgreSQL 14 on `127.0.0.1:5433` accepted TCP connections, but role credentials were not available, so migration state/data/API persistence remain unverified. PostgreSQL 18 on port `5432` is out of scope and was not accessed.
- Never run destructive migration/reset/seed commands on a real database. Before an isolated integration run, provision `CHATFLOW_TEST_DATABASE_URL` as role `chatflow_test` and `CHATFLOW_TEST_MIGRATOR_DATABASE_URL` as role `chatflow_test_migrator`, both explicitly for `127.0.0.1:5433/chatflow_test`. The guard in `backend/test/helpers/testDatabaseGuard.js` rejects other targets. Verify the connected database/role/port and grants before migration.

## Testing and build

Android unit/build:

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

Backend:

```powershell
cd backend
npm test
```

Latest recorded results: Android 135 tests passed and Debug APK build succeeded; backend 102 passed, 0 failed, 2 PostgreSQL integration tests skipped because test URLs were unavailable. The APK was not tested on a physical device in the latest validation. The only AVD was removed by authorized cleanup; attach a Xiaomi or provision an authorized test AVD before running device/E2E checks.

## Continuation checklist

1. Confirm local/remote branch and uncommitted changes before editing; do not reset or clean the worktree.
2. Check `.gitignore`, `backend/.gitignore`, and scan diffs for local URLs/secrets before staging.
3. Keep the Call Log gate OFF until the isolated migration, integration tests, saved-row query and API authorization pass.
4. Keep historical Firebase audits clearly labeled; they do not describe current backend authorization.
5. Verify audio and video on two real devices, including accept, reject, cancel, end, missed, transient network loss, socket reconnect and recovery exhaustion. Record observations instead of inferring media success from signaling tests.
