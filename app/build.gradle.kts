plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.amir.poolaimassist"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.amir.poolaimassist"
        ndk { abiFilters += listOf("arm64-v8a") }
        minSdk = 26
        targetSdk = 34
        versionCode = 3
        versionName = "1.4-alpha"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("org.opencv:opencv:4.10.0")
}
