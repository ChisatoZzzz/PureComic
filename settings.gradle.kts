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

rootProject.name = "PureComic"

include(
    ":app",
    ":feature:reader",
    ":core:data",
    ":core:network",
    ":core:rule-engine",
    ":core:domain",
)
