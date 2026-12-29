// Ứng dụng MÔ PHỎNG, chỉ dùng để kiểm thử tự động trên emulator. Không nằm trong APK giao cho người dùng.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.nguyennquan.rr2autofarmer.simulator"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.nguyennquan.rr2autofarmer.simulator"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core"))
    testImplementation(libs.junit)
}
