# Known Issues and Unverified Behavior

Updated: 2026-12-12. This list was checked against current Android/backend source. See [PROJECT_STATUS.md](../PROJECT_STATUS.md) for test evidence and [TECHNICAL_HANDOFF.md](../TECHNICAL_HANDOFF.md) for architecture and setup.

## Not yet verified end to end

- **Call Log database/API:** source schema, migration, service and authenticated membership-scoped API are present, but no migration or live PostgreSQL query has been performed. The Android `isBackendEndpointEnabled` gate remains OFF.
- **WebRTC media recovery:** native peer/media code, heartbeat, reconnect grace and bounded ICE restart compile and pass unit/socket-mock tests. Two-device audio/video and real network interruption/recovery have not been tested.
- **Device automation:** there is no configured AVD after the authorized cleanup and no Xiaomi connected. ADB can run, but currently lists no device; logcat cannot be read without a device.
- **Release delivery:** Release signing is not configured; a production HTTPS backend URL has not been supplied. Debug permits cleartext for local development.

## Android behavior to address

- Shared-media/file pages in `DirectChatInfoScreen` and `GroupDetailScreen` receive `canLoadMore = false`; they show only messages already loaded in memory. The group file row currently has an empty click handler, so it does not open/download the file. Direct-chat file behavior is separate and should be verified before claiming parity.
- The one-to-one chat/header and direct chat info currently present the peer as online in some surfaces instead of using live peer presence.
- `BackendSocialRepository.blockUser()` and `unblockUser()` fall back to a success-shaped result if both server routes fail; the caller can therefore show success without persisted server state. There is no complete blocked-users/unblock UI.
- Backend password reset returns `501 NOT_SUPPORTED`; the authenticated app hides the password-reset flow.
- Android has no mark-all-notifications-read operation in its repository/UI even though the backend route exists. Realtime notifications also require a live socket; no killed-app push/FCM flow is configured.
- There are no Android instrumentation/Compose UI tests. CallViewModel/WebRtcManager behavior is not fully covered with Android unit tests.

## Call Log side effect to review

`backend/src/services/callLogService.js::resolveConversationId()` creates a direct conversation if a call terminates and no direct conversation exists. Confirm this side effect is intended before enabling Call Log for users; do not change the feature gate before resolving database/API validation as described in the project status.

## Historical material

The Firebase/Firestore audits under `docs/` describe a pre-migration architecture. They are retained as historical reviews and do not establish current backend security or production behavior. Read [docs/README.md](README.md) for scope labels.
