# ChatFlow

ChatFlow is a Kotlin and Jetpack Compose messaging app with a Node.js, Express, PostgreSQL and Socket.IO backend. The Android client is in `app/`; the backend source mirror is in `backend/`.

## Main features

- Account registration/login, encrypted local session and profile/social flows.
- Direct and group conversations, real-time messaging, attachments, notifications and group roles.
- Audio/video call signaling over Socket.IO and a native WebRTC client with local/remote media tracks, ICE candidate buffering, reconnect heartbeats and bounded ICE restart.
- Call Log source support in Android and backend. **The Android backend Call Log feature gate is OFF until database migration and live API persistence are verified.**

Implementation status and evidence are in [PROJECT_STATUS.md](PROJECT_STATUS.md). Architecture, API contracts, database layout, socket events and development notes are in [TECHNICAL_HANDOFF.md](TECHNICAL_HANDOFF.md). Backend-specific setup is in [backend/README.md](backend/README.md).

## Technology

- Android: Kotlin, Jetpack Compose, Material 3, Coroutines/Flow, ViewModel, OkHttp, Socket.IO client and `io.github.webrtc-sdk:android`.
- Backend: Node.js, Express 5, Prisma 6, PostgreSQL, Socket.IO 4 and JWT.
- Tests: Android JUnit/Robolectric/MockWebServer; backend Node test runner with unit, socket-mock and opt-in PostgreSQL integration suites.

## Build and test Android

Install JDK 17 and the Android SDK versions required by `app/build.gradle.kts`, open the repository in Android Studio, and allow Gradle sync. Do not commit `local.properties`; it contains machine-local SDK and optional server URL configuration.

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Configure the API URL with `-PCHATFLOW_API_BASE_URL="https://your-host/"`, the `CHATFLOW_API_BASE_URL` environment variable, or the ignored local `local.properties` file. A local development URL may use HTTP for Debug; Release disallows cleartext HTTP and needs a valid HTTPS endpoint. Release signing is not configured.

## Run backend

See [backend/README.md](backend/README.md). Provide runtime configuration through an ignored `.env` created from `backend/.env.example`; never put credentials in Gradle properties, source, or committed docs. The repository does not contain production credentials or database dumps.

The backend unit suite can run without a database:

```powershell
cd backend
npm test
```

The PostgreSQL integration tests require dedicated test-only runtime and migrator URLs. They validate that their target is exactly `127.0.0.1:5433/chatflow_test`. Do not point them at a production or primary database.

## Documentation

- [PROJECT_STATUS.md](PROJECT_STATUS.md): current PASS/PARTIAL/NOT TESTED evidence and outstanding work.
- [TECHNICAL_HANDOFF.md](TECHNICAL_HANDOFF.md): Android/backend architecture, APIs, sockets, database, environment and continuation guide.
- [docs/CALL_LOG_API_CONTRACT.md](docs/CALL_LOG_API_CONTRACT.md): Call Log response and lifecycle contract; source implementation exists but live DB verification is pending.
- [docs/KNOWN_ISSUES.md](docs/KNOWN_ISSUES.md): current functional and validation limits.
- [docs/](docs/): independent and historical security reviews, each labeled with its scope.
