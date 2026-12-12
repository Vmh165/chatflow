# ChatFlow Project Status

Updated: 2026-12-12 (Asia/Saigon)

## Summary

Android and backend code are now both present in this repository. Automated source-level tests and a Debug APK build pass. Call Log and call recovery behavior have implementation and mock-test coverage, but live PostgreSQL persistence and two-device audio/video have not been verified. Do not describe the project as fully accepted end to end.

## Feature status

| Area | Status | Evidence and limits |
|---|---|---|
| Authentication and encrypted Android session | **PASS (automated/source)** | Android tests/build pass; no fresh device authentication test in this validation. |
| Direct/group messaging and Socket.IO | **PASS (automated/source)** | Existing Android/backend tests cover repository and socket behavior; live two-device messaging was not run here. |
| Group, social, profile and notifications | **PASS (automated/source)** | Source and unit tests exist; prior emulator reports are historical and not treated as current device verification. |
| Call signaling/lifecycle | **PASS (mock tests)** | Backend validates call participants; reconnect grace, heartbeat, ICE restart request and stale timer cases pass in socket tests. |
| WebRTC media and call recovery on devices | **PARTIAL** | Native PeerConnection/media and bounded ICE restart are implemented and compile. No real audio/video or network interruption test was possible. |
| Call Log source/API contract | **PASS (unit/mock)** | Schema, migration, service, authorized/paginated route, idempotency and Android parser/repository exist in source. |
| Call Log PostgreSQL persistence/API | **NOT TESTED** | PostgreSQL 14 on port 5433 accepts connections, but test-role credentials were unavailable. No migration or DB write was run. |
| Android Call Log feature gate | **OFF** | `isBackendEndpointEnabled = false` remains unchanged pending live migration/API verification. |
| Android unit tests | **PASS** | 135 tests, 0 failures/errors/skips; `testDebugUnitTest --rerun-tasks`. |
| Backend tests | **PASS with skips** | 104 total: 102 passed, 0 failed, 2 skipped because the isolated test DB URLs are not provisioned. |
| Debug APK | **PASS (build only)** | `assembleDebug` succeeded. The APK was not installed or exercised on a device in this validation. |
| Emulator/Xiaomi end to end | **NOT TESTED** | No AVD or Xiaomi appeared in `adb devices`. The AVD was removed during the separately authorized C: cleanup. |

## Recent changes

- Added the live Windows backend source and tests under `backend/`, excluding uploads, checkpoints, credentials and backup copies.
- Added call heartbeat/resume, a 30-second disconnect recovery grace period, participant-scoped liveness, ICE restart authorization and timer identity guards.
- Android now sends call heartbeats, resumes active signaling after socket reconnection, buffers remote ICE candidates until SDP is set, and uses bounded caller-side ICE restart.
- Call termination is guarded against duplicate local cleanup; existing call signaling and audio/video UI remain in place.
- Call Log documentation now distinguishes source implementation from unverified live database behavior.

## Latest verification

- Android: `testDebugUnitTest --rerun-tasks assembleDebug` — **BUILD SUCCESSFUL**, 135 tests passed, 0 failed/errors/skipped.
- Backend: `npm test` — 104 tests, 102 passed, 0 failed, 2 skipped (database integration).
- APK: `app/build/outputs/apk/debug/app-debug.apk`, 63,782,185 bytes, SHA-256 `1B27C6E13B3AB7185146E7BBD2B6CDDE128303FBF2BA909A2B1238623EF21E1C`.
- PostgreSQL 14 service on port 5433 was accepting connections. The roles `chatflow_test` and `chatflow_test_migrator` could not be authenticated because passwords were not provisioned. PostgreSQL 18 on port 5432 was not accessed.
- `adb devices -l` was empty. `adb logcat` waited for a device and was stopped. No real-device result is claimed.
- Phase-7 cleanup removed only `Medium_Phone_API_37.0` AVD data/profile. C: free space increased by 25,617,076,224 bytes (before: 1,003,085,824 free; after: 26,620,162,048 free). APK hash was rechecked.

## Outstanding work

1. Provision separate test runtime/migrator credentials for `127.0.0.1:5433/chatflow_test`; verify database, role, port and grants before any migration.
2. Review and apply the Call Log migration only to the isolated test database, run the two skipped integration tests, then verify a persisted row and authorized API query.
3. Keep the Call Log gate OFF until those checks pass.
4. Attach an authorized Xiaomi and provision a test device/AVD; verify audio/video in both directions, accept/reject/end, missed/cancelled states, network interruption/reconnect, ICE recovery/exhaustion, logcat and Call Log display.
5. Configure a production HTTPS backend and Release signing before distribution.
6. Recheck remaining UI limits in [docs/KNOWN_ISSUES.md](docs/KNOWN_ISSUES.md).
