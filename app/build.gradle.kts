plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.zhufu.deharsh"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.zhufu.deharsh"
        minSdk = 28
        targetSdk = 34
        versionCode = 6
        versionName = "0.5.1"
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

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // V1 原型不引入第三方依赖，只用 Android SDK 原生 API
}
