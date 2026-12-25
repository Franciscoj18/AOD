plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.francisco.aod"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.francisco.aod"
        minSdk = 30          // Android 11 o superior
        targetSdk = 34
        versionCode = 2
        versionName = "1.1"
    }

    signingConfigs {
        create("aod") {
            storeFile = file("../keystore/aod.jks")
            storePassword = "aod12345"
            keyAlias = "aod"
            keyPassword = "aod12345"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("aod")
        }
        debug {
            signingConfig = signingConfigs.getByName("aod")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
}
