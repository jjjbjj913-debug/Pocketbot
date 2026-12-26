plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.pockettrader.mt5terminal"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.pockettrader.mt5terminal"
        minSdk = 24
        targetSdk = 34
        versionCode = providers.gradleProperty("APP_VERSION_CODE").orNull?.toIntOrNull() ?: 1
        versionName = providers.gradleProperty("APP_VERSION_NAME").orNull ?: "0.1.0"
    }
    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("ANDROID_KEYSTORE_PATH") ?: throw GradleException("ANDROID_KEYSTORE_PATH is not configured"))
            storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD") ?: throw GradleException("ANDROID_KEYSTORE_PASSWORD missing")
            keyAlias = System.getenv("ANDROID_KEY_ALIAS") ?: throw GradleException("ANDROID_KEY_ALIAS missing")
            keyPassword = System.getenv("ANDROID_KEY_PASSWORD") ?: throw GradleException("ANDROID_KEY_PASSWORD missing")
        }
    }
    buildTypes { release { signingConfig = signingConfigs.getByName("release"); isMinifyEnabled = false } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
}
