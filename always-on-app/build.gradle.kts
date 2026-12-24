plugins {
    alias(libs.plugins.agp)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.shizi.alwayson"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.shizi.alwayson"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
