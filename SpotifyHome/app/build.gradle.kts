plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.spotifyhome"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.spotifyhome"
        minSdk = 21
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        val cid = (project.findProperty("SPOTIFY_CLIENT_ID") as String?)?.takeIf { it.isNotBlank() }
            ?: System.getenv("SPOTIFY_CLIENT_ID") ?: ""
        buildConfigField("String", "SPOTIFY_CLIENT_ID", "\"$cid\"")
    }

    buildFeatures { buildConfig = true }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Assinado com a chave debug para o APK ser instalável direto (uso pessoal).
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

// Sem dependências externas: apenas o SDK do Android e a stdlib do Kotlin.
