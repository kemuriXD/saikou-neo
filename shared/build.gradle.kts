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
            // TLS 1.3 and newer roots on Android 9 and older (ADR 0092).
            implementation(libs.conscrypt.android)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.okhttp.mockwebserver)
            implementation(libs.okhttp.tls)
            // The JVM build of the same library, so the TLS tests run on the host.
            implementation(libs.conscrypt.openjdk.uber)
            implementation(libs.robolectric)
            implementation(libs.junit)
        }
    }
}

// The host tests use Conscrypt's JVM build. Keep the Android one, whose native library can't load on a PC, off their classpath.
configurations.matching { it.name.startsWith("androidHostTest") && it.name.endsWith("RuntimeClasspath") }.configureEach {
    exclude(group = "org.conscrypt", module = "conscrypt-android")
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
