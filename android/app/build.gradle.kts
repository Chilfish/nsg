import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.android.screenshot)
}

android {
    namespace = "info.skyblond.nsp"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "info.skyblond.nsp"
        // Android 13 (API 33)+: matches the modern Bluetooth API surface the app already uses
        // (BLUETOOTH_SCAN/CONNECT, POST_NOTIFICATIONS) and keeps the target floor current.
        minSdk = 33
        targetSdk = 37
        versionCode = 6
        versionName = "1.2.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release signing is opt-in via NSG_SIGN_RELEASE=true, set only by
    // .github/workflows/release.yml (job env, inherited by the Gradle step).
    // GITHUB_ACTIONS is deliberately NOT used as the gate: it is true for
    // every GitHub Actions run, so gating on it would force signing vars on
    // unrelated CI jobs (tests, lint, debug builds) and break fork PRs that
    // have no secrets. Local builds leave NSG_SIGN_RELEASE unset, so
    // signingConfig stays null below and any clean checkout builds an
    // unsigned APK without extra setup.
    // providers.environmentVariable keeps this configuration-cache safe.
    val signRelease = providers.environmentVariable("NSG_SIGN_RELEASE").orNull == "true"
    signingConfigs {
        create("release") {
            if (signRelease) {
                val keystorePath = providers.environmentVariable("KEYSTORE_PATH").orNull
                val storePassword = providers.environmentVariable("KEYSTORE_PASSWORD").orNull
                val keyAlias = providers.environmentVariable("KEY_ALIAS").orNull
                val keyPassword = providers.environmentVariable("KEY_PASSWORD").orNull
                if (keystorePath.isNullOrBlank() || storePassword.isNullOrBlank() || keyAlias.isNullOrBlank() || keyPassword.isNullOrBlank()) {
                    throw GradleException(
                        "Release signing env vars missing. " +
                            "Expected KEYSTORE_PATH, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD " +
                            "when NSG_SIGN_RELEASE=true."
                    )
                }
                val ksFile = file(keystorePath)
                if (!ksFile.exists()) {
                    throw GradleException("Release keystore file not found at $keystorePath.")
                }
                storeFile = ksFile
                this.storePassword = storePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword
            }
        }
    }
    buildTypes {
        debug {
            // dev suffix: installs alongside a release build without clobbering its data
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
        }
        release {
            // Signed only when NSG_SIGN_RELEASE=true via signingConfigs.release;
            // always unsigned otherwise so clones build with zero setup.
            // Output is app-release.apk when signed, app-release-unsigned.apk otherwise.
            signingConfig = if (signRelease) {
                signingConfigs.getByName("release")
            } else {
                null
            }
            ndk {
                // Release APKs ship on phones, not emulators: keep both ARM ABIs and drop
                // x86/x86_64 so the MapLibre native library is not duplicated twice more.
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        // java.time is available natively on API 26+; desugaring is kept for older toolchains.
        isCoreLibraryDesugaringEnabled = true
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    experimentalProperties["android.experimental.enableScreenshotTest"] = true
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.maplibre.android.sdk)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    screenshotTestImplementation(libs.screenshot.validation.api)
    screenshotTestImplementation(libs.androidx.compose.ui.tooling)
}

// Generates res/raw/dependencies.json from the resolved runtime dependencies, so the
// in-app open source licence list cannot drift from what actually ships in the APK.
androidComponents {
    onVariants { variant ->
        val runtimeClasspath = configurations.named(variant.runtimeConfiguration.name)
        val outputDir = layout.buildDirectory.dir("generated/dependencies/${variant.name}/res")
        val generateDependencies = tasks.register<WriteDependencyListTask>(
            "writeDependenciesJson${variant.name.replaceFirstChar { it.uppercase() }}"
        ) {
            // Gradle exposes Maven coordinates through resolved artifacts, not the classpath files.
            val artifacts = runtimeClasspath.map { configuration ->
                configuration.incoming.artifactView { lenient(true) }.artifacts.artifacts
            }
            artifactCoordinates.set(
                artifacts.map { resolved ->
                    resolved.mapNotNull { artifact ->
                        (artifact.id.componentIdentifier as? ModuleComponentIdentifier)?.let { id ->
                            "${id.group}:${id.module}:${id.version}"
                        }
                    }
                }
            )
            projectName.set("Nikon Smart GPS")
            output.set(outputDir)
        }
        variant.sources.res?.addGeneratedSourceDirectory(generateDependencies, WriteDependencyListTask::output)
    }
}
