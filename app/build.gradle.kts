import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localProperties = Properties().apply {
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.isFile) {
        localPropertiesFile.inputStream().use(::load)
    }
}
val chatflowApiBaseUrl = providers.gradleProperty("CHATFLOW_API_BASE_URL")
    .orElse(providers.environmentVariable("CHATFLOW_API_BASE_URL"))
    .orElse(localProperties.getProperty("CHATFLOW_API_BASE_URL") ?: "http://example.com/")
    .get()

android {
    namespace = "com.chatflow.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.chatflow.android"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "CHATFLOW_API_BASE_URL", "\"$chatflowApiBaseUrl\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    buildTypes {
        getByName("debug") {
            buildConfigField("String", "CHATFLOW_API_BASE_URL", "\"$chatflowApiBaseUrl\"")
            buildConfigField("boolean", "CHATFLOW_UI_DEMO_MODE", "false")
            manifestPlaceholders["allowCleartextTraffic"] = "true"
        }
        getByName("release") {
            buildConfigField("boolean", "CHATFLOW_UI_DEMO_MODE", "false")
            manifestPlaceholders["allowCleartextTraffic"] = "false"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.all {
            it.jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED")
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.navigation:navigation-compose:2.9.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.socket:socket.io-client:2.1.1")
    implementation("io.github.webrtc-sdk:android:125.6422.07")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
