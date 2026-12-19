pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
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

rootProject.name = "HC05Companion"
include(":app")
include(":core:model")
include(":core:ai-contract")
include(":core:ai-runtime")
include(":core:ai-native")
include(":core:h5-engine")
include(":core:p2p")
include(":core:localization")
include(":core:designsystem")
include(":core:database")
include(":core:data")
