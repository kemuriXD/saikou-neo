plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.android.gradle.plugin)
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.compose.compiler.gradle.plugin)
    implementation(libs.apollo.gradle.plugin)
    implementation(libs.baselineprofile.gradle.plugin)
    implementation(libs.maven.publish.gradle.plugin)
    implementation(libs.google.services.gradle.plugin)
    implementation(libs.firebase.crashlytics.gradle.plugin)
    implementation(libs.detekt.gradle.plugin)

    testImplementation(libs.junit)
}
