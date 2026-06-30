plugins {
    id("com.android.application")
}

android {
    namespace = "com.mwaslati.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mwaslati.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        create("release") {
            System.getenv("ANDROID_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }?.let {
                storeFile = file(it)
            }
            storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("ANDROID_KEY_ALIAS")
            keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        buildConfig = false
    }
}
