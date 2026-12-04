plugins {
    id("com.android.application")
}

android {
    namespace = "app.pol"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.pol"
        minSdk = 26
        targetSdk = 36
        versionCode = 300
        versionName = "3.0.0"
    }

    signingConfigs {
        val ksPath = System.getenv("POL_KEYSTORE_PATH")
        if (!ksPath.isNullOrBlank()) {
            create("release") {
                storeFile = file(ksPath)
                storePassword = System.getenv("POL_KEYSTORE_PASS") ?: ""
                keyAlias = System.getenv("POL_KEY_ALIAS") ?: "pol"
                keyPassword = System.getenv("POL_KEY_PASS") ?: ""
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}
