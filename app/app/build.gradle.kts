plugins {
    id("com.android.application") apply true
    id("org.jetbrains.kotlin.android") apply true
}

android {
    namespace = "jp.hiromu.myuchan.mascot"
    compileSdk = 34

    defaultConfig {
        applicationId = "jp.hiromu.myuchan.mascot"
        minSdk = 26
        targetSdk = 34
        versionCode = 91
        versionName = "3.9.34"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // 依存ライブラリなし（フレームワークAPIのみで実装）
}
