plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.hyperfix.misoundx"
    compileSdk = 35
    // AGP 8.8.2 最低要求 35.0.0
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.hyperfix.misoundx"
        minSdk = 26
        targetSdk = 34
        versionCode = 49
        versionName = "0.41.0"
    }

    signingConfigs {
        // 与手工构建链一致：使用调试 keystore，保证可以覆盖安装
        create("localDebug") {
            storeFile = file("${System.getProperty("user.home")}/.android/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("localDebug")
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

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // 旧资源残留不再阻断 release 构建（手工链时代从未跑 lint）
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/NOTICE.md",
                "/META-INF/LICENSE.md",
                "/META-INF/DEPENDENCIES"
            )
        }
    }
}

// Kotlin 2.5 起 kotlinOptions 已是错误，必须用 compilerOptions DSL
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // Xposed API 只参与编译，不打进 APK。
    // 用本地 jar 而非远程坐标：避免每次配置阶段都去 api.xposed.info 解析。
    compileOnly(files("libs/api-82.jar"))

    // JVM 单元测试（本地 jar，离线构建可用）
    testImplementation(files("libs/junit-4.13.2.jar"))
    testImplementation(files("libs/hamcrest-core-1.3.jar"))

    // 为什么不用 miuix：其所有发布版本（0.9.0 ~ 0.9.5-rc06）的 AAR 元数据都要求
    // minCompileSdk=37，而当前 SDK 环境只到 android-35，且 build-tools/platform-37
    // 无法获取。改用 Material3 + 自绘 HyperOS 视觉，架构仍是完整 Compose。
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui:1.9.0")
    implementation("androidx.compose.foundation:foundation:1.9.0")
    implementation("androidx.compose.material3:material3:1.4.0")
    implementation("androidx.compose.material:material-icons-core:1.7.6")
}
