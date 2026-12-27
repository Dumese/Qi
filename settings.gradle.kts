pluginManagement {
    includeBuild("build-logic")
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
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io") {
            content {
                includeGroup("com.github.singbox-libbox")
            }
        }
    }
}

rootProject.name = "Qi"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":app")

// Core modules
include(":core:common")
include(":core:model")
include(":core:designsystem")
include(":core:ui")
include(":core:database")
include(":core:datastore")
include(":core:data")
include(":core:network")
include(":core:browser")
include(":core:adblock")
include(":core:sniffer")
include(":core:download")
include(":core:proxy")
include(":core:location")

// Feature modules
include(":feature:browser")
include(":feature:tabs")
include(":feature:bookmarks")
include(":feature:history")
include(":feature:downloads")
include(":feature:sniffer")
include(":feature:proxy")
include(":feature:location")
include(":feature:settings")
