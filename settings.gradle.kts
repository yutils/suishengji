pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

// 保持全小写：Android Studio 的 GradleModuleModel 模块 ID 为小写（suishengji.app），
// 若 rootProject.name 含大写字母，AS 导入模块时会报 Can't find module entity for suishengji.app
rootProject.name = "suishengji"
include(":app")
