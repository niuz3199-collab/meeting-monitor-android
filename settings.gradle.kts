pluginManagement {
    repositories {
        maven { url = uri("https://mirrors.aliyun.com/repository/google/") }
        maven { url = uri("https://mirrors.aliyun.com/repository/central/") }
        maven { url = uri("https://mirrors.aliyun.com/repository/gradle-plugin/") }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven { url = uri("https://mirrors.aliyun.com/repository/google/") }
        maven { url = uri("https://mirrors.aliyun.com/repository/central/") }
        google()
        mavenCentral()
    }
}

rootProject.name = "MeetingMonitor"
include(":app")
