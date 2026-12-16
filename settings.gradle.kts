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
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "hAudio"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

// Application module
include(":app")

// Core modules
include(":core:model")
include(":core:source-api")
include(":core:audio-engine")
include(":core:tags")
include(":core:database")
include(":core:network")
include(":core:designsystem")

// Feature modules (Phase 1)
include(":feature:player")
include(":feature:library")
include(":feature:dsp")
include(":feature:analyzer")
include(":feature:tageditor")
include(":feature:settings")