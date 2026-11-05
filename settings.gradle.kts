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
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "ARToolbox"

// :core is pure Kotlin/JVM (CV + measurement math) and builds anywhere.
include(":core")

// :app needs the Android SDK + Google Maven. Skip it with -PcoreOnly=true
// on machines without them (e.g. CI containers that can only reach Maven Central).
if (providers.gradleProperty("coreOnly").orNull != "true") {
    include(":app")
}
