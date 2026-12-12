# Username Discovery Abuse Mitigation Design

> **Historical Pre-Migration Document (2026-10-31):** This design note evaluated lookup abuse controls during the earlier Firebase/Firestore prototype phase, prior to adopting the custom Node.js + Express + PostgreSQL + Socket.IO backend. Retained for architectural decision context; see [`ARCHITECTURE.md`](ARCHITECTURE.md) and [`PROJECT_STATUS.md`](PROJECT_STATUS.md) for the current Android implementation.

**Date:** 2026-10-31 (Asia/Saigon)  
**Scope:** Architecture/design review only. No code, Rules, schema, IAM or Firebase configuration changes. No Emulator or Production access.

## Executive recommendation

For ChatFlow's current stage, retain the existing minimal public projection and exact username lookup, with public collection listing denied. The Search screen already submits only when the user presses **Tìm**, so it does not send a Firestore request on each keystroke. A short client-side cooldown could reduce accidental repeated taps and cost for normal clients, but it is only a UX/cost measure and is bypassable.

If abuse mitigation must be enforced against modified clients, the minimum real security boundary is an authenticated, server-side, rate-limited lookup endpoint **and** Rules that prevent non-owner clients from directly reading arbitrary `usernames/{username}` and `publicProfiles/{uid}` documents. No backend exists in the workspace, so that is a later phase, not a Rules-only change. Profile reads for existing requests, friends and conversations must also be redesigned or explicitly authorized before those direct reads can be closed.

## Current lookup and read flow

### Search by username

`SocialViewModel.search()` (`SocialViewModel.kt:303-348`) runs only after the UI's Search button is pressed. It locally rejects the current user's username and applies generation/cancellation checks for stale results. `SearchUsers` disables the button while busy (`ChatListScreen.kt:211-244`). It does not currently issue a request from `onValueChange`; **there is no typeahead request and no debounce today**.

For a valid, non-self query, `FirebaseSocialRepository.findByUsername()` (`FirebaseSocialRepository.kt:36-42`) trims, removes one leading `@`, lowercases, and validates the username before reading:

1. `usernames/{normalizedUsername}` — one exact document `get`.
2. If the claim exists and has a UID, `publicProfiles/{uid}` — one more exact document `get`.

Therefore a completed no-match search normally performs **1 document read**; a match normally performs **2 document reads**. Invalid input and a query recognized locally as the current user's username perform **0 repository reads**. A found claim with a missing profile attempts the second read and returns no profile. An in-flight query may be cancelled or invalidated, but that does not undo reads already sent to Firestore.

The claim document ID is the normalized username, so a signed-in client can probe candidate username IDs one at a time. Rules deny `list`, but permit `get` for every signed-in caller (`firestore.rules:104-139`). A known UID can also be used to probe `publicProfiles/{uid}` directly. The Rules test suite confirms exact signed-in reads succeed and collection listing fails; high-volume repeated probing was not exercised.

### Other profile reads

- On social account startup, `SocialViewModel` reads the user's own public profile once to load the username (`:94-101`).
- Incoming and outgoing request snapshots load public profiles by distinct sender/recipient UID. `loadProfiles()` loops over distinct UIDs and calls `getPublicProfile()` once per UID; those calls are not a batch read in this repository (`SocialViewModel.kt:437-442`).
- A friends snapshot similarly loads a public profile for each distinct friend UID.
- Each conversation snapshot maps peers and calls `getPublicProfile()` per peer (`ChatViewModel.kt:80-90,133-134`). No cross-snapshot profile cache is visible in these repository/ViewModel paths.
- Username claim setup reads the username claim once to check availability, then writes the claim and public profile in a batch (`FirebaseSocialRepository.kt:19-34`).

These reads support the existing user-facing screens:

| Surface | Public fields used |
|---|---|
| Search result | `displayName`, `username`; `uid` is passed to the friend-request operation. |
| Incoming request | Sender `displayName`, `username`; sender UID keys the profile and request. |
| Outgoing request | Recipient `username`; recipient UID keys the profile and request. |
| Friends list | Friend `displayName`, `username`; UID identifies the friend and opens chat. |
| Conversation list/chat | Peer `displayName`, `username`; peer UID associates the conversation. |
| Own profile | Public `username`; private/authenticated account supplies email and private profile editor supplies bio. |

The current public profile remains only `uid`, `username`, `displayName`; the username claim remains only `uid`. Private `email` and `bio` stay in the owner-only profile document. This matches `docs/PUBLIC_PROFILE_PRIVACY_AUDIT.md`.

## Option comparison

| Option | Abuse resistance | Bypassability | User-flow impact | Cost/operations | Schema / backend |
|---|---|---|---|---|---|
| **A. Client debounce/cooldown** | Reduces accidental repeated requests from the official app. Current submit-button UI already avoids per-keystroke requests. | **Easy to bypass** with a modified client or direct Firestore SDK calls. Does not stop enumeration. | Low if a modest cooldown is used; do not add debounce unless search becomes typeahead. A cooldown may slow legitimate repeated lookups. | Can lower accidental reads; no server operations. | No schema/backend change. Not a security control. |
| **B. Firestore Rules restriction** | Existing `list: false` prevents ordinary collection listing. Requiring sign-in excludes anonymous reads. These protections are already present. | As long as arbitrary signed-in users can perform exact username lookup and read peer profiles, repeated point `get`s remain possible. Rules cannot enforce UI intent or per-user request rate. | Restricting `publicProfiles` to friends/participants would break initial search results and newly received request display unless those flows are routed elsewhere. Restricting `usernames` to owner would break lookup. | No new service cost, but repeated Rule expressions/relationship checks add complexity without a useful rate limit. | No schema change for current policy; meaningful throttle is not expressible in Rules alone. |
| **C. Authenticated backend lookup endpoint/callable** | Can normalize input, enforce per-UID and optionally per-IP quotas, bound work and return only the approved projection. Callable auth context or verified ID tokens establish caller identity. | Stronger, but only if client Rules also stop arbitrary direct reads of the same username/profile documents. Otherwise the client can bypass the endpoint and call Firestore directly. App Check can add friction but does not replace auth or rate limiting. | Search can use the endpoint. Friends/requests/chat still need profile summaries for related UIDs; those reads must be permitted by relationship-aware Rules or served by an authenticated batch-profile endpoint. | Adds function invocation, server-side reads/rate-limit storage, monitoring, deployment, IAM and on-call complexity. No dollar estimates are included. | Requires a new backend/Admin SDK and Rule/client migration; the workspace currently has no backend. Existing profile schema can remain if endpoint returns only `uid`, `username`, `displayName`. |
| **D. Separate username lookup index** | Can isolate the minimum `username → uid` mapping from display data and make projections clearer. | A Firestore index with a guessable username document ID and signed-in `get` remains enumerable by repeated point reads. Hashing predictable usernames is dictionary-testable; a client-computable deterministic hash is not a throttle. | Search still needs UID then display identity; Friends/Chat still need profile summaries. | Extra documents/writes and consistency concerns between username, index and profile. | The existing `usernames/{username} -> {uid}` is already this minimal lookup index. A second public index alone does not stop abuse. A secret-keyed or rate-limited index requires a backend. |

### Rules-specific conclusion

The current Rules already apply the useful no-backend controls: require authentication for public document gets, deny collection `list`, constrain public document fields, and keep private profile documents owner-only. Rules are evaluated per request and cannot count how many prior gets a caller made. A stronger restriction such as “only friends may read a public profile” would block new-user search and may block profile labels on incoming requests. It should not be added without first moving those flows to another authorized read path.

## Recommended staged plan

### Phase 0 — Current product stage, no backend

- Keep the three-field public profile, one-field username claim, owner-only private profile and `list: false` Rules.
- Keep explicit submit-to-search; do not convert to typeahead without a product need.
- Optionally add a short UI cooldown, input feedback, and deduplicate a just-completed identical query to reduce accidental reads. Treat these strictly as UX/cost measures; a changed client bypasses them.
- Make clear to users that username and display name are visible to signed-in users. Do not put email or bio in public documents.
- Record that there is no effective server-side anti-enumeration control yet. Current exposed fields are a limited identity projection.

### Phase 1 — If abuse risk warrants enforcement

- Design a callable/HTTP username lookup endpoint that requires Firebase Authentication, takes a normalized exact username, applies bounded request validation and per-account (optionally IP) rate limits, and returns only `uid`, `username`, `displayName`.
- Choose and document rate-limit storage, expiry, retry behavior and legitimate-search allowance before implementation. Do not log ID tokens or private profile fields.
- Close direct client reads of arbitrary username claims/public profiles; otherwise the endpoint is bypassable.
- Preserve related-user display through one of two explicit designs: Rules allowing profile reads only for the owner and verified friend/request/conversation relationships, or a server endpoint that returns summaries only for UIDs the caller is authorized to see. Review incoming requests carefully because their senders may not yet be friends.
- No existing backend is available, so this phase requires a separate approved backend implementation, IAM review and deployment plan.

### Phase 2 — Migration and rollout

- Add isolated backend tests before changing client behavior.
- Update Search and relationship-profile loading together; roll out backend and client/Rules changes in a coordinated order so the app does not lose search or existing profile labels.
- Observe allowed/denied lookup counts and rate-limit responses in non-Production staging before any Production review.

## Regression checklist for a future implementation

1. Valid signed-in exact username lookup returns the matching public projection.
2. Missing, malformed, differently cased, whitespace-padded and `@`-prefixed usernames keep existing normalization behavior.
3. Missing token and invalid token are denied; one account cannot spoof another UID in request body or path.
4. Rate limits apply server-side across repeated requests and return a predictable retry response; client cooldown bypass does not bypass the server limit.
5. Response includes only `uid`, `username`, and `displayName`, never `email`, `bio`, or timestamps.
6. Search results and friend-request creation still use the returned UID; self-search remains blocked.
7. Incoming/outgoing requests, Friends, conversation list and chat header still resolve the correct display name/username under the new relationship-read policy.
8. Anonymous clients cannot read claims/profiles; authenticated collection list queries remain denied.
9. Existing public/private schema invariants and username-claim/profile atomicity continue to pass Rules Emulator tests.
10. Measure total reads for a search and related-profile snapshots after caching/batching decisions; don't assume a callable endpoint reduces total reads without accounting for rate-limit storage and profile-label resolution.

## Bottom line

At this stage, **A plus the existing minimal public projection and no-list Rules is the least complex acceptable posture**, provided the product accepts authenticated users discovering usernames and names. A is not anti-abuse security. If repeated enumeration becomes unacceptable, C is the practical server-enforced direction, paired with closing the direct Firestore read path and migrating relationship profile displays. D by itself is not a mitigation because the existing username claim is already the minimal lookup index.

No code, Rules or Firebase configuration changes were made. No Emulator or Production service was contacted.
