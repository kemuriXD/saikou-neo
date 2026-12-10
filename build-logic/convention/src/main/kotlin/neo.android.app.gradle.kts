// The app everyone installs: what the UI modules share (NeoAndroid.kt), plus the app's identity, release builds and the
// legal files it carries.
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.HostTestBuilder

plugins {
    id("com.android.application")
    id("neo.detekt")
}

// Networking and storage stay in :shared, and the Compose rules check the screens.
detekt { config.from(rootProject.file("config/detekt/app.yml")) }

configureNeoAndroid(extensions.getByType<ApplicationExtension>())

// The version is set once, in gradle.properties, and never names the channel. The version code is one counter for
// every channel, so any newer build installs over an older one (ADR 0069).
val neoVersionName = releaseVersionName(providers.gradleProperty("neo.versionName").orNull)
val neoVersionCode = releaseVersionCode(providers.gradleProperty("neo.versionCode").orNull)

// APKs are named after the version and channel, as in saikou-neo-0.1.0-alpha-release.apk.
base.archivesName.set("saikou-neo-$neoVersionName")

android {
    defaultConfig {
        targetSdk = sdkLevel("android-targetSdk")
        versionCode = neoVersionCode
        versionName = neoVersionName
    }

    // Release builds are signed only when the release workflow sets SIGNING_STORE_FILE (ADR 0070). Anywhere else they
    // stay unsigned, so no clone or PR needs the key.
    val storeFile = providers.environmentVariable("SIGNING_STORE_FILE").orNull
    val releaseSigning =
        storeFile?.let { path ->
            signingConfigs.create("release") {
                this.storeFile = file(path)
                storePassword = providers.environmentVariable("SIGNING_STORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("SIGNING_KEY_ALIAS").get()
                // A PKCS12 key uses the keystore's password.
                keyPassword = providers.environmentVariable("SIGNING_KEY_PASSWORD").orNull ?: storePassword
            }
        }

    buildTypes {
        release {
            signingConfig = releaseSigning
            // Many TV sticks are still 32-bit ARM. Debug builds keep every ABI
            // so they also install on 32-bit x86 emulators.
            ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86_64") }
            // R8 drops unused library code and resources, and optimises what's left. On a Fire TV Stick, Compose
            // spends about a third less time a frame with it (#157).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    // Alpha and beta share the .preview ID, so a preview build installs next to stable instead of replacing it.
    productFlavors {
        named("alpha") { applicationIdSuffix = ".preview" }
        named("beta") { applicationIdSuffix = ".preview" }
    }
}

// The APK carries the licence, the disclaimer, the privacy policy, the credits
// and the third-party notices as assets under legal/, which Settings > About shows.
abstract class CollectLegalFiles : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val legalFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val fileSystem: FileSystemOperations

    @TaskAction
    fun collect() {
        fileSystem.sync {
            from(legalFiles)
            into(outputDir.dir("legal"))
        }
    }
}

val collectLegalFiles =
    tasks.register<CollectLegalFiles>("collectLegalFiles") {
        legalFiles.from(
            rootProject.fileTree(rootDir) {
                include("LICENSE", "DISCLAIMER.md", "PRIVACY.md", "CREDITS.md", "THIRD_PARTY_NOTICES.md", "licenses/**")
            },
        )
        outputDir.set(layout.buildDirectory.dir("generated/legal"))
    }

androidComponents {
    // JVM tests run on debug builds only. CI runs them for the active
    // channel (ADR 0008), so every channel keeps its test task.
    beforeVariants { variant ->
        if (variant.buildType != "debug") {
            variant.hostTests[HostTestBuilder.UNIT_TEST_TYPE]?.enable = false
        }
    }
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(collectLegalFiles, CollectLegalFiles::outputDir)
    }
}
