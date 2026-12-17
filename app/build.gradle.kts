plugins {
    id("com.android.application")
}

android {
    namespace = "app.karatekido.bot"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.karatekido.bot"
        // minSdk is 30 (not 26) on purpose: AccessibilityService.takeScreenshot()
        // - the only non-root, non-MediaProjection screenshot API - was added in
        // Android 11 (API 30). See README "Android version restrictions".
        minSdk = 30
        targetSdk = 35
        versionCode = 3
        versionName = "1.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // No runtime dependencies on purpose: plain framework APIs only.
    testImplementation("junit:junit:4.13.2")
}
