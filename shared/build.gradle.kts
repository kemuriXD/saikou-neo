plugins {
    id("neo.kmp.library")
    id("neo.apollo")
}

// No println in shared code.
detekt { config.from(rootProject.file("config/detekt/shared.yml")) }

kotlin {
    android {
        namespace = "ani.saikou.neo.shared"
        // Apps keep exception class names, so the app log can say what failed.
        optimization {
            consumerKeepRules.apply {
                publish = true
                file("consumer-rules.pro")
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.apollo.runtime)
            implementation(libs.datastore.preferences.core)
            api(libs.lifecycle.viewmodel)
        }
        androidMain.dependencies {
            implementation(project(":extension-api"))
            // The player reuses the shared client (ADR 0027), so it's part of this module's surface.
            api(libs.okhttp)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.okhttp.mockwebserver)
            implementation(libs.robolectric)
            implementation(libs.junit)
        }
    }
}

apollo {
    service("anilist") {
        packageName.set("ani.saikou.neo.shared.catalogue.anilist")
        // Only the catalogue's own models are public; the generated ones stay inside :shared.
        generateAsInternal.set(true)

        // Refresh the schema with ./gradlew :shared:downloadAnilistApolloSchemaFromIntrospection
        introspection {
            endpointUrl.set("https://graphql.anilist.co")
            schemaFile.set(file("src/commonMain/graphql/schema.graphqls"))
        }
    }
}
