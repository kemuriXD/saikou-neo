// A UI module the app is built from, such as :ui-tv. It shares the app's setup (NeoAndroid.kt) and channels.
import com.android.build.api.dsl.LibraryExtension
import com.android.build.api.variant.HostTestBuilder

plugins {
    id("com.android.library")
    id("neo.android.compose")
    id("neo.detekt")
}

// Networking and storage stay in :shared, and the Compose rules check the screens.
detekt { config.from(rootProject.file("config/detekt/app.yml")) }

configureNeoAndroid(extensions.getByType<LibraryExtension>())

androidComponents {
    // JVM tests run on debug builds only, as in the app.
    beforeVariants { variant ->
        if (variant.buildType != "debug") {
            variant.hostTests[HostTestBuilder.UNIT_TEST_TYPE]?.enable = false
        }
    }
}
