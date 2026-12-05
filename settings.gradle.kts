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
        // Google's copy of Maven Central. Maven Central throttles CI runners,
        // and one 429 fails the build, so it's only asked for what this lacks.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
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
        // Google's copy of Maven Central. Maven Central throttles CI runners,
        // and one 429 fails the build, so it's only asked for what this lacks.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}

rootProject.name = "saikou-neo"

include(":shared", ":app", ":ui-tv", ":ui-phone", ":extension-api", ":benchmark-tv", ":example-source")
