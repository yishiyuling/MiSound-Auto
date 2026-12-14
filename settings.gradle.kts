import org.gradle.api.initialization.resolve.RepositoriesMode

pluginManagement {
    repositories {
        // 国内镜像优先：官方源在本机只有 ~100KB/s，下载编译器会卡住
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/public")
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/public")
        google()
        mavenCentral()
        // Xposed API 只在这里发布；当前已改用本地 libs/api-82.jar，保留仅作参考
        maven("https://api.xposed.info/") {
            content { includeGroup("de.robv.android.xposed") }
        }
    }
}

rootProject.name = "MiSound-Auto"
include(":app")
