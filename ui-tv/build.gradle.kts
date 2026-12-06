// The TV screens, the player and extension loading. :app opens them on a TV (ADR 0038).
import java.util.Properties

plugins {
    id("neo.android.library")
}

val localProperties: Properties? =
    providers
        .fileContents(rootProject.layout.projectDirectory.file("local.properties"))
        .asText.orNull
        ?.let { text -> Properties().apply { load(text.reader()) } }

/** [property] from local.properties, else the [variable] that CI sets from a secret, else empty. */
fun apiKey(
    property: String,
    variable: String,
): String = (localProperties?.getProperty(property) ?: providers.environmentVariable(variable).orNull ?: "").trim()

// The fanart.tv project key (ADR 0011), the TMDB API key (ADR 0012), the OMDb API key (ADR 0014) and the
// AnimeSchedule.net token (ADR 0041). Without one, the app asks that site nothing.
val fanartTvApiKey = apiKey("fanartTv.apiKey", "FANART_TV_API_KEY")
val tmdbApiKey = apiKey("tmdb.apiKey", "TMDB_API_KEY")
val omdbApiKey = apiKey("omdb.apiKey", "OMDB_API_KEY")
val animeScheduleToken = apiKey("animeSchedule.token", "ANIMESCHEDULE_TOKEN")

// MyAnimeList's client IDs (ADR 0082), the same ones the phone signs in with, so the TV can refresh what it's sent.
// Alpha and beta share the preview one.
val malPreviewClientId = apiKey("mal.previewClientId", "MAL_PREVIEW_CLIENT_ID")
val malStableClientId = apiKey("mal.stableClientId", "MAL_STABLE_CLIENT_ID")

android {
    namespace = "ani.saikou.neo.tv"
    defaultConfig {
        buildConfigField("String", "FANART_TV_API_KEY", "\"$fanartTvApiKey\"")
        buildConfigField("String", "TMDB_API_KEY", "\"$tmdbApiKey\"")
        buildConfigField("String", "OMDB_API_KEY", "\"$omdbApiKey\"")
        buildConfigField("String", "ANIMESCHEDULE_TOKEN", "\"$animeScheduleToken\"")
    }
    productFlavors {
        named("alpha") { buildConfigField("String", "MAL_CLIENT_ID", "\"$malPreviewClientId\"") }
        named("beta") { buildConfigField("String", "MAL_CLIENT_ID", "\"$malPreviewClientId\"") }
        named("stable") { buildConfigField("String", "MAL_CLIENT_ID", "\"$malStableClientId\"") }
    }
    buildFeatures { buildConfig = true }
    // Robolectric needs the merged resources, fonts included.
    testOptions { unitTests.isIncludeAndroidResources = true }
    // The PNG icons are for TVs on Android 7 (Fire OS 6), where a square TV
    // icon is expected. Phone launcher shapes don't apply.
    lint { disable += "IconLauncherShape" }
}

dependencies {
    implementation(project(":shared"))
    // Sources implement it and are loaded in-process (ADR 0003).
    implementation(project(":extension-api"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.tv.material)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation3.ui)
    implementation(libs.lifecycle.viewmodel.navigation3)
    implementation(libs.coil.compose)
    // Uses the OkHttp library that Apollo already brings.
    implementation(libs.coil.network.okhttp)
    // Draws the QR code on Sign in (#116).
    implementation(libs.zxing.core)
    // The player (ADR 0002). PlayerView draws the video and subtitles.
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.ui)
    // The player streams through the app's shared OkHttp client, so clearance and cookies carry into playback.
    implementation(libs.media3.datasource.okhttp)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.junit)
    // Compose's test rule brings Espresso 3.5, which breaks on the Android 17 Robolectric image.
    testImplementation(libs.espresso.core)
    debugImplementation(platform(libs.compose.bom))
    debugImplementation(libs.compose.ui.test.manifest)
}
