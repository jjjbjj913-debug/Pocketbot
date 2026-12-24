plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.derivmt5.mobile"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.derivmt5.mobile"
        minSdk = 24
        targetSdk = 34
        versionCode = providers.gradleProperty("APP_VERSION_CODE").orNull?.toIntOrNull() ?: 1
        versionName = providers.gradleProperty("APP_VERSION_NAME").orNull ?: "0.1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildTypes {
        release { isMinifyEnabled = false }
    }
}
