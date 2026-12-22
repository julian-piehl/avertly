plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
    alias(libs.plugins.aboutlibraries)
}

val releaseKeystore = providers.environmentVariable("AVERTLY_KEYSTORE")
// A release build for testing (dev/dev.py install --release, check --device), never published
val debugSigned = providers.gradleProperty("avertly.debugSigned").isPresent

// The commit of a build, e.g. +dev.a1b2c3d, with `.dirty` for uncommitted changes
val devSuffix =
    providers
        .exec {
            commandLine("git", "status", "--porcelain")
            isIgnoreExitValue = true
        }
        .standardOutput
        .asText
        .zip(
            providers
                .exec {
                    commandLine("git", "rev-parse", "--short=7", "HEAD")
                    isIgnoreExitValue = true
                }
                .standardOutput
                .asText
        ) { status, hash ->
            "+dev.${hash.trim().ifEmpty { "unknown" }}" + if (status.isBlank()) "" else ".dirty"
        }

// Our languages: values/ is English, values-<language>/strings.xml the others
val appLanguages =
    listOf("en") +
        file("src/main/res")
            .listFiles { dir -> File(dir, "strings.xml").exists() }
            .orEmpty()
            .map { it.name }
            .filter { it.startsWith("values-") && it != "values-night" }
            .map { it.removePrefix("values-") }
            .sorted()

android {
    namespace = "de.rimuru.avertly"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    // Keeps libraries' texts in only our languages, so no screen mixes them, and lists them in
    // Android's app language setting (res/resources.properties names the default)
    androidResources {
        localeFilters += appLanguages
        generateLocaleConfig = true
    }

    // Run in CI and dev/dev.py check; warnings fail too, intentional ones are suppressed in place
    lint {
        warningsAsErrors = true
        abortOnError = true
        // Upstream releases would otherwise fail builds without any change here; updates are
        // deliberate commits (docs/technical/development/README.md)
        disable += setOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable")
    }

    // The release key, only in the release workflow
    // (docs/technical/development/releases.md#releases)
    if (releaseKeystore.isPresent) {
        signingConfigs.create("release") {
            storeFile = file(releaseKeystore.get())
            storePassword = providers.environmentVariable("AVERTLY_KEYSTORE_PASSWORD").get()
            keyAlias = providers.environmentVariable("AVERTLY_KEY_ALIAS").get()
            keyPassword = providers.environmentVariable("AVERTLY_KEY_PASSWORD").get()
        }
    }

    // Every build but the published release is the development build: its own package, so it
    // installs
    // next to the app, and marked as such everywhere (docs/technical/development/dev-app.md)
    buildTypes {
        debug {
            applicationIdSuffix = ".dev"
            buildConfigField("boolean", "DEV_APP", "true")
        }
        release {
            if (debugSigned) applicationIdSuffix = ".dev"
            buildConfigField("boolean", "DEV_APP", debugSigned.toString())
            // R8: drops unused code and resources; libraries ship their own keep rules
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // The debug key only for testing on a device, never for publishing
            signingConfig =
                when {
                    debugSigned -> signingConfigs.getByName("debug")
                    releaseKeystore.isPresent -> signingConfigs.getByName("release")
                    else -> null
                }
        }
    }

    defaultConfig {
        applicationId = "de.rimuru.avertly"
        // Public mirror; the source code the GPL notice on the About page points to
        buildConfigField("String", "LANGUAGES", "\"${appLanguages.joinToString(",")}\"")
        buildConfigField("String", "SOURCE_URL", "\"https://github.com/julian-piehl/avertly\"")
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"

        // Device tests: the app with Hilt's test application, each test in its own process with
        // cleared data, as the app's stores are files that would outlive a test
        testInstrumentationRunner = "de.rimuru.avertly.testing.HiltTestRunner"
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The development build's name, icon, colors and tools (src/dev); the app gets src/app instead,
    // so none of them reaches it
    fun com.android.build.api.dsl.AndroidSourceSet.dev() {
        res.directories.add("src/dev/res")
        kotlin.directories.add("src/dev/kotlin")
        manifest.srcFile("src/dev/AndroidManifest.xml")
    }
    sourceSets.getByName("debug").dev()
    if (debugSigned) sourceSets.getByName("release").dev()
    else sourceSets.getByName("release").kotlin.directories.add("src/app/kotlin")

    // Shared test vectors
    sourceSets.getByName("test").resources.directories.add("../../spec/fixtures")
    // FakeHa and what else the JVM tests and the device tests share
    sourceSets.getByName("test").kotlin.directories.add("src/sharedTest/kotlin")
    sourceSets.getByName("androidTest").kotlin.directories.add("src/sharedTest/kotlin")

    // Robolectric needs the app's resources and manifest
    testOptions {
        unitTests.isIncludeAndroidResources = true
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
    }
}

// Licenses of all bundled libraries for the About page, from the dependencies. No network: the
// license texts come from config/licenses, one paragraph per line so they flow on a small screen
// (Apache
// 2.0
// from SPDX's license-list-data, BSD from protobuf with only its line breaks joined); adding one:
// docs/technical/app/README.md#licenses-of-bundled-libraries
aboutLibraries {
    offlineMode = true
    collect { configPath = file("config") }
}

// Screenshots for the documentation site: `dev/dev.py screenshots` records them straight into it
roborazzi { outputDir.set(rootProject.file("../docs/user/screenshots/app")) }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.aboutlibraries.compose.m3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.tink.android)
    implementation(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.androidx.browser)
    implementation(libs.hilt.android)
    implementation(libs.androidx.hilt.viewmodel.compose)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.hilt.work)
    ksp(libs.hilt.compiler)
    ksp(libs.androidx.hilt.compiler)
    // Hilt 2.61 bundles a kotlin-metadata-jvm that cannot read Kotlin 2.5 metadata
    ksp(libs.kotlin.metadata.jvm)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.mdi.icons)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.hilt.android.testing)
    kspTest(libs.hilt.compiler)
    kspTest(libs.kotlin.metadata.jvm)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.turbine)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.work.testing)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    // The empty activity Compose tests render into
    debugImplementation(libs.compose.ui.test.manifest)

    // Device tests, run by dev/dev.py check --device
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.uiautomator)
    androidTestImplementation(libs.hilt.android.testing)
    androidTestImplementation(libs.androidx.work.runtime)
    kspAndroidTest(libs.hilt.compiler)
    kspAndroidTest(libs.kotlin.metadata.jvm)
    androidTestUtil(libs.androidx.test.orchestrator)
    androidTestUtil(libs.androidx.test.services)
}

// The orchestrator and its services as APKs, for dev/dev.py check --device, which installs them
// with
// the configured adb (Gradle's connected tests only see devices of the WSL adb)
tasks.register<Copy>("deviceTestTools") {
    from(configurations.named("androidTestUtil"))
    into(layout.buildDirectory.dir("device-test-tools"))
}

// Every build but a release signed with the release key names its commit (1.1.0+dev.a1b2c3d);
// `.dirty`
// only where the version stays within the protocol's 32 characters
androidComponents {
    onVariants { variant ->
        if (variant.buildType == "release" && releaseKeystore.isPresent) return@onVariants
        val version = checkNotNull(android.defaultConfig.versionName)
        variant.outputs.forEach { output ->
            output.versionName.set(
                devSuffix.map { suffix ->
                    if ((version + suffix).length <= 32) version + suffix
                    else version + suffix.removeSuffix(".dirty")
                }
            )
        }
    }
}
