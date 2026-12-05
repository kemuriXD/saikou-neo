// detekt, with a small rule set for mistakes ktlint and the compiler miss: coroutines that outlive their screen,
// catches that swallow cancellation, and app modules reaching past :shared (config/detekt, ADR 0076). Each module
// keeps a baseline of the findings it had when detekt came in, so only new ones fail the build.
import dev.detekt.gradle.Detekt

plugins {
    id("dev.detekt")
}

val libs = the<VersionCatalogsExtension>().named("libs")
val baselineFile = file("detekt-baseline.xml")

detekt {
    buildUponDefaultConfig.set(false)
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    parallel.set(true)
}

dependencies {
    "detektPlugins"(libs.findLibrary("compose-rules-detekt").get())
}

// In Android modules `detekt` reads every source set but can't resolve types, so the rules that need them skip it.
// It also runs the tasks that resolve types: in Kotlin Multiplatform modules the Android compilations, which hold all
// their code, and in Android modules the active channel's debug build and its tests. CI sets CHANNEL; the default is
// alpha, which the test devices run. One baseline per module covers every task.
val channel = providers.environmentVariable("CHANNEL").getOrElse("alpha").replaceFirstChar { it.uppercase() }
val typedTasks =
    setOf("detektMainAndroid", "detektHostTestAndroid", "detekt${channel}Debug", "detekt${channel}DebugUnitTest")

tasks.withType<Detekt>().configureEach {
    if (baselineFile.exists()) baseline.set(baselineFile)
}

tasks.named("detekt") {
    dependsOn(tasks.withType<Detekt>().matching { it.name in typedTasks })
}
