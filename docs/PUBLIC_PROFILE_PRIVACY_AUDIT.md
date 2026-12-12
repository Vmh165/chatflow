# Public Profile Privacy Audit

> **Historical Pre-Migration Document (2026-10-31):** This audit covers the earlier Firebase/Firestore prototype phase before ChatFlow migrated to its custom Node.js + Express + PostgreSQL + Socket.IO backend. Retained for engineering and privacy-design reference; see [`ARCHITECTURE.md`](ARCHITECTURE.md) and [`PROJECT_STATUS.md`](PROJECT_STATUS.md) for the current Android implementation.

**Date:** 2026-10-31 (Asia/Saigon)  
**Scope:** Read-only review of Firestore Rules, profile schema, repositories, ViewModels, UI and existing tests. No Emulator was started; no Production access or data change occurred.

## Executive result

The current schema already separates a private profile from a minimal public identity document. The private `users/{uid}` document is readable only by its owner. The public `publicProfiles/{uid}` document contains only `uid`, `username`, and `displayName`; `usernames/{username}` contains only `uid`. Any signed-in user can read an individual public profile or username claim, while collection listing is denied.

This public access is required by the current username lookup, friend-request display, friends list and chat UI. It does not expose private-profile `email`, `bio`, `createdAt`, or `updatedAt`. No email, bio, credential, or other private field is present in the public profile schema inspected.

The confirmed behavior is that a signed-in user can directly read a known public-profile or username document. The Rules tests also confirm collection listing is denied. Repeated per-document reads using known UIDs or guessed usernames could collect public records; high-volume scraping was not tested. Firestore Rules have no per-user request-rate limit in this design.

## Exact stored fields

| Document | Fields present in Rules/repository schema | Purpose |
|---|---|---|
| `users/{userId}` (private profile) | `uid`, `displayName`, `email`, `bio`, `createdAt`, `updatedAt` | Owner's profile and private contact/profile data. `FirebaseUserProfileRepository` creates and updates these fields. |
| `publicProfiles/{userId}` | `uid`, `username`, `displayName` | Public identity used to show and identify users. The repository creates this projection and updates `displayName` when the owner changes it. |
| `usernames/{username}` | `uid` | Maps the normalized username document ID to the user's UID so exact username lookup can resolve `publicProfiles/{uid}`. |

`UserProfile` domain model contains `uid`, `displayName`, `email`, `bio`, and `createdAtEpochMillis`; the backing Rules/create schema additionally stores `updatedAt`. `PublicProfile` contains exactly `uid`, `username`, and `displayName`. No additional public fields were found in the reviewed profile write/read paths.

## Who can read the fields

### Private profile

`firestore.rules:57-87` allows `get` only when `request.auth.uid == userId`; collection listing and deletion are denied. Create requires the document UID to match the path and email to match the authenticated token. Updates preserve UID, email and `createdAt`; only display name, bio and `updatedAt` may change.

Therefore the private profile's `email`, `bio`, and timestamps are not readable by another signed-in user through the current client Rules.

### Public profile

`firestore.rules:104-126` allows `get` to any signed-in user and denies `list`. A direct get of `publicProfiles/{knownUid}` returns the complete three-field projection. Rules do not provide field-level filtering within a document; the projection's minimal schema is the privacy boundary.

Public-profile create is owner-only and checks the UID/path, username validity and matching username claim after the atomic operation. Update is owner-only and only changes `displayName`; UID/username are immutable. Delete is denied.

### Username claim

`firestore.rules:128-138` allows any signed-in user to `get` `usernames/{username}` and denies `list`. The returned document contains the UID for that claim. Creation is limited to the authenticated UID and requires a matching public profile after the operation; update and delete are denied.

## Product use of each public field

| Public field | Current use | Necessary for current flow? | Privacy assessment |
|---|---|---|---|
| `username` | Exact lookup key, own profile display, search result, incoming/outgoing request labels, friends list and chat identity. | Yes. | User-chosen searchable handle; intended public discovery field. |
| `displayName` | Search result and identity labels in requests, friends and chats. Owner changes are synced to the public projection. | Yes for current UI presentation. | Could contain a person's real name if they choose one. Product should make the public nature clear. |
| `uid` | Username claim resolves to UID; friend requests and relationships address users by UID; chat/profile loading uses peer UID. Public profile path is also keyed by UID. Rules bind field UID to the document path. | Yes for current client data flow and integrity checks. | Internal identifier, not an authentication secret, but its exposure can make targeted direct lookups easier. Removing only the field would not hide it because the document ID and username claim already expose the UID. |

The fields `email`, `bio`, `createdAt`, and `updatedAt` are not needed to search for or identify another user. They are absent from `PublicProfile` and the public document write map. The profile UI displays the current user's email and bio from the authenticated/private profile context; it labels bio as private and says it is not shown in search (`ChatListScreen.kt:378-405`).

## UI and repository flow

1. `FirebaseSocialRepository.findByUsername()` normalizes the username, gets `usernames/{normalized}`, reads its `uid`, then gets `publicProfiles/{uid}`.
2. `SocialViewModel.search()` uses the resulting `PublicProfile`; it filters the current account and sends the selected UID as the friend-request target.
3. `SearchUsers` displays `displayName` and `username` and passes the profile to the friend-request action.
4. Incoming/outgoing request rows and the friends list load profiles by UID and display `displayName`/`username`.
5. Conversation list and chat header use the peer's public display name and username.
6. The private profile editor uses the owner's email and bio from `ChatUser`/`UserProfile`; bio is not copied into the public projection.

Relevant code: `FirebaseSocialRepository.kt:19-48`, `FirebaseUserProfileRepository.kt:15-68`, `SocialViewModel.kt:94-101,284-348,437-442`, `ChatListScreen.kt:211-236,250-325,378-405,418-429`, and `ChatViewModel.kt:87-94,133-134`.

## Existing test evidence

- `firestore-rules-tests/rules.test.js:273-327` checks unauthenticated access is denied across application paths and verifies signed-in access to public profile fields.
- `rules.test.js:329-352` asserts the public profile is exactly `{ uid, username, displayName }`, the username claim is exactly `{ uid }`, public collection listing is denied, and other users cannot change/delete identity fields.
- `rules.test.js:354-379` covers atomic username/profile creation and username takeover/UID spoofing.
- The existing full Rules Emulator result was **43/43 PASS** in `docs/FIRESTORE_SECURITY_AUDIT.md`; this audit did not rerun it.
- `SocialViewModelTest.kt:287-450` covers search race handling, clearing, normalization and self-search filtering. These are ViewModel unit tests, not database privacy tests.
- No dedicated Compose UI test was found that asserts email/bio are absent from another user's display. The current UI uses `PublicProfile` for other users and the private profile model for the owner's email/bio.

## Findings and risk classification

### Confirmed behavior (not a vulnerability if public discovery is intended)

**Low — Authenticated direct reads expose the minimal public identity projection.** Existing Rules tests show a signed-in user can get another user's public profile and username claim. This is the documented search/friend/chat design. No private field is included in these documents.

### Risk inferred from Rules, not bulk-reproduced

**Medium, conditional on privacy expectations — Repeated direct gets can be used for collection.** `allow list: if false` prevents normal collection queries, but `allow get: if signedIn()` permits individual document reads. A user who obtains UIDs can fetch profiles directly; a user can also guess candidate usernames because username claims are directly readable by document ID. The Rules contain no per-user rate limit, and the current repository has no backend lookup service. High-volume enumeration or its practical cost was not tested. If the product treats username/display name as public to every signed-in user, this is an abuse-control limitation rather than exposure of private profile fields.

### No private-field exposure found in inspected schema

No route was found that places `email`, `bio`, `createdAt`, or `updatedAt` in `publicProfiles` or `usernames`. Firestore Rules keep `users/{uid}` owner-only. No leaked private field was reproduced.

## Can current schema support the intended policy?

**Yes, for the stated policy of public minimum identity plus private profile.** The existing collections already separate the data. No schema change is needed to keep email, bio and timestamps private while allowing exact username search and identity display. The current Rules enforce owner-only access to `users/{uid}`, minimal public projection fields, authenticated direct gets and no collection listing.

Field-level Rules cannot redact fields from a document after read permission is granted. If future code adds private fields to `publicProfiles`, those fields would become readable to every signed-in user; keep this document allowlist minimal and continue adding a Rules test that asserts its exact field set.

If the product requires preventing automated enumeration while preserving username lookup, Rules-only changes cannot rate-limit repeated `get` operations. A future authenticated, rate-limited lookup endpoint could return only the three public fields. That requires a backend component, which does not currently exist and is not proposed for implementation in this audit. A client-side delay alone would not enforce this policy against modified clients.

## Regression checks for a future privacy change

Before changing Rules/schema/repository/UI, add or retain tests for:

1. Unauthenticated callers cannot read either public collection.
2. Signed-in username lookup still resolves claim UID to public profile.
3. Public profile response remains exactly `uid`, `username`, `displayName`; username claim remains exactly `uid`.
4. Public-profile collection listing remains denied, while exact direct reads match the approved product policy.
5. Private `email`/`bio`/timestamps remain inaccessible to other users and are absent from public writes.
6. Search results, incoming/outgoing requests, friends and chat headers still show the approved identity fields and friend request submission still uses the correct UID.
7. If rate-limited backend lookup is introduced, test missing/invalid token, cross-account UID spoofing, valid lookup, malformed username, request-size bounds and rate-limit enforcement using isolated mocks/Emulator only.

## Conclusion

The current public/private separation is structurally sound for the stated policy: only UID, username and display name are publicly readable by authenticated clients, while email and bio remain private. The main decision is whether public identity lookup by every authenticated user is acceptable, including repeated direct reads. No code or Rules change is recommended unless product policy requires limiting that behavior.

## Files changed

- `docs/PUBLIC_PROFILE_PRIVACY_AUDIT.md` — this report only.

No application, Rules, schema, Firebase configuration or Production data was changed.
