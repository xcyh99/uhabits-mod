plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "cn.xcyh.wubi98"
    compileSdk = 35
    defaultConfig {
        applicationId = "cn.xcyh.wubi98"
        minSdk = 23
        targetSdk = 28
        versionCode = 1
        versionName = "0.1"
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("com.google.mlkit:digital-ink-recognition:19.0.0")
}
