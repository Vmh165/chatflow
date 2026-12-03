# ChatFlow

ChatFlow is an Android messaging application built with **Kotlin** and **Jetpack Compose**, powered by a custom backend.

## Tech Stack

- Kotlin, Jetpack Compose
- Node.js, Express.js
- PostgreSQL
- REST API, Socket.IO
- Android Studio, Gradle

## Features

- User authentication and profile management.
- Friend requests and friend management.
- One-to-one and group conversations.
- Real-time messaging.
- Group member and role management.
- Image and file sharing.
- Notifications.
- Voice and video calling.

## Setup and Build

1. Clone the repository.
2. Open the project in Android Studio.
3. Wait for Gradle Sync.
4. Configure the backend URL.

### Backend Configuration

The app uses the Gradle property `CHATFLOW_API_BASE_URL`.

```powershell
.\gradlew.bat :app:assembleDebug -PCHATFLOW_API_BASE_URL="https://your-backend-host/"
```

A compatible backend server is required. No private server configuration or production backend URL is included.

## Build APK

```powershell
.\gradlew.bat :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`
