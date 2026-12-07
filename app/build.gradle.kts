plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.hyperfix.misoundx"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.hyperfix.misoundx"
        minSdk = 26
        targetSdk = 34
        versionCode = 31
        versionName = "0.20.0"
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    // 只用系统控件，不需要 AppCompat / Material：
    // 编译产物更小，也省掉 AAR 资源合并这一层不确定性。
    // Xposed API 只参与编译，不打进 APK；离线环境可改成 compileOnly(files("libs/api-82.jar"))
    compileOnly("de.robv.android.xposed:api:82")
}
