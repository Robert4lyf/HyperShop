import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/**
 * versionCode is the commit count and versionName is `git describe --tags --always`,
 * as in BangGym's release workflow. Both fall back when git cannot answer.
 */
val gitBuildNumber: Int by lazy {
    runCatching {
        providers.exec {
            commandLine("git", "rev-list", "--count", "HEAD")
        }.standardOutput.asText.get().trim().toInt()
    }.getOrDefault(1)
}

val gitDescribe: String by lazy {
    runCatching {
        providers.exec {
            commandLine("git", "describe", "--tags", "--always")
        }.standardOutput.asText.get().trim()
    }.getOrDefault("0")
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.ktlint)
}

android {
    namespace = "com.robert4lyf.hypershop"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.robert4lyf.hypershop"
        minSdk = 34
        targetSdk = 36
        versionCode = gitBuildNumber
        versionName = gitDescribe

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        val signingInputs =
            listOf(
                "HYPERSHOP_RELEASE_KEYSTORE",
                "HYPERSHOP_RELEASE_STORE_PASSWORD",
                "HYPERSHOP_RELEASE_KEY_ALIAS",
                "HYPERSHOP_RELEASE_KEY_PASSWORD",
            ).map { providers.environmentVariable(it).orNull }
        require(signingInputs.none { !it.isNullOrBlank() } || signingInputs.all { !it.isNullOrBlank() }) {
            "Private release signing requires all four HYPERSHOP_RELEASE_* environment variables"
        }
        // Optional private release identity. Never falls back to the public debug key.
        val signingPath = providers.environmentVariable("HYPERSHOP_RELEASE_KEYSTORE").orNull
        if (signingPath != null) {
            create("privateRelease") {
                storeFile = file(signingPath)
                storePassword = providers.environmentVariable("HYPERSHOP_RELEASE_STORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("HYPERSHOP_RELEASE_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("HYPERSHOP_RELEASE_KEY_PASSWORD").get()
            }
        }
        // Committed debug keystore (from BangGym): every build, local or CI,
        // signs with the same key so each APK installs over the last.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            signingConfig = signingConfigs.findByName("privateRelease")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion")
        warningsAsErrors = false
        abortOnError = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "2g"
                it.maxParallelForks = 1
                // The leak check (docs/KNOWN_ISSUES.md): `-Phs.stress=3` slows the tests' background database work.
                (project.findProperty("hs.stress") as String?)?.let { ms -> it.systemProperty("hs.stress", ms) }
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":data"))
    implementation(project(":extract"))
    implementation(project(":claude"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.timber)

    // Health Connect (Stage 4C): used by health/HealthConnectStore.kt and nothing else.
    implementation(libs.androidx.health.connect.client)

    // Garmin Connect IQ Mobile SDK (wired in Run 2).
    implementation(libs.garmin.connectiq)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)

    // Device scenarios (src/androidTest): compiled by tools/verify.sh, run on an emulator in CI.
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
