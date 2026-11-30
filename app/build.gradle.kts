import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")

if (localPropertiesFile.exists()) {
    localProperties.load(localPropertiesFile.inputStream())
}

android {
    namespace = "com.example.jarvis"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.jarvis"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        buildConfigField(
            "String",
            "LLM_BASE_URL",
            "\"${localProperties.getProperty("LLM_BASE_URL", "https://api.openai.com/v1")}\""
        )

        buildConfigField(
            "String",
            "LLM_API_KEY",
            "\"${localProperties.getProperty("LLM_API_KEY", "")}\""
        )

        buildConfigField(
            "String",
            "LLM_MODEL",
            "\"${localProperties.getProperty("LLM_MODEL", "gpt-4o-mini")}\""
        )

        buildConfigField(
            "String",
            "ELEVENLABS_API_KEY",
            "\"${localProperties.getProperty("ELEVENLABS_API_KEY", "")}\""
        )

        buildConfigField(
            "String",
            "ELEVENLABS_VOICE_ID",
            "\"${localProperties.getProperty("ELEVENLABS_VOICE_ID", "")}\""
        )
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")

    implementation("androidx.compose.ui:ui:1.7.1")
    implementation("androidx.compose.material3:material3:1.3.0")

    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.5")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("com.google.android.gms:play-services-nearby:19.3.0")
}
