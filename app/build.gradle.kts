// The one app for TV and phone (ADR 0038). It holds the app's identity and launcher entry; the screens live in the UI
// modules.
import androidx.baselineprofile.gradle.consumer.BaselineProfileConsumerExtension

plugins {
    id("neo.android.app")
    id("neo.baselineprofile")
    // Crashlytics, only when app/google-services.json exists.
    id("neo.firebase")
}

android {
    namespace = "ani.saikou.neo"
    defaultConfig {
        applicationId = "ani.saikou.neo"
    }
    // The debug-only switch that forces TV or phone screens reads BuildConfig.DEBUG.
    buildFeatures { buildConfig = true }
    // In-app updates (#78) read the release list here: GitHub's, except in debug builds, which check only when
    // neo.updatesUrl points them at a list, such as a test one served from this computer. The property wins in all.
    // Only https, or a test list on this computer reached through adb reverse, since the digest is read from it.
    val updatesUrl =
        providers.gradleProperty("neo.updatesUrl").orNull?.also {
            require(it.startsWith("https://") || it.startsWith("http://127.0.0.1:")) {
                "neo.updatesUrl must be https, or http://127.0.0.1 for a local test list: $it"
            }
        }
    defaultConfig {
        // A preview build installs the stable app beside itself (#638), and needs to see it to know its version.
        val stableAppId = checkNotNull(applicationId)
        buildConfigField("String", "STABLE_APP_ID", "\"$stableAppId\"")
        manifestPlaceholders["stableAppId"] = stableAppId
        // What's new in About reads the same list, in debug builds too (#724).
        val releasesUrl = updatesUrl ?: "https://api.github.com/repos/kemuriXD/saikou-neo/releases?per_page=50"
        buildConfigField("String", "UPDATES_URL", "\"$releasesUrl\"")
        buildConfigField("String", "RELEASES_URL", "\"$releasesUrl\"")
        // The commit's day rather than today's, so building the same commit again gives the same app. Empty without git.
        val builtOn =
            providers
                .exec {
                    commandLine("git", "log", "-1", "--format=%cs")
                    isIgnoreExitValue = true
                }.standardOutput.asText
                .get()
                .trim()
        buildConfigField("String", "BUILT_ON", "\"$builtOn\"")
    }
    buildTypes.named("debug") { buildConfigField("String", "UPDATES_URL", "\"${updatesUrl.orEmpty()}\"") }
    // Robolectric needs the merged resources and assets.
    testOptions { unitTests.isIncludeAndroidResources = true }
    // The PNG icons are for TVs on Android 7 (Fire OS 6), where a square TV
    // icon is expected. Phone launcher shapes don't apply.
    lint { disable += "IconLauncherShape" }
}

// :benchmark-tv records the profile on the alpha build. It goes into src/main, so beta and stable ship the same one.
configure<BaselineProfileConsumerExtension> {
    variants.create("alpha") { from(project(":benchmark-tv")) }
}

dependencies {
    // The two UIs. They never depend on each other; LaunchActivity picks one at launch.
    implementation(project(":ui-tv"))
    implementation(project(":ui-phone"))
    // The crash reporter interface.
    implementation(project(":shared"))

    // LaunchActivityTest opens the phone screens, which are a ComponentActivity.
    testImplementation(libs.activity.compose)
    testImplementation(libs.robolectric)
    testImplementation(libs.junit)
    // Watches debug builds for memory leaks; Fire TV sticks have little memory (#244).
    debugImplementation(libs.leakcanary)
}
