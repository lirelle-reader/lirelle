plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val appVersion = providers.gradleProperty("lirelle.version").get()

fun git(vararg args: String): String? = runCatching {
    val run = providers.exec {
        commandLine("git", *args)
        isIgnoreExitValue = true
    }
    run.standardOutput.asText.get().trim().takeIf { run.result.get().exitValue == 0 }
}.getOrNull()

val releaseTag = git("describe", "--tags", "--match", "v*", "--abbrev=0")
val commitCount = git("rev-list", "--count", "--no-merges", "HEAD")?.toIntOrNull()
val sinceRelease =
    git("rev-list", "--count", "--no-merges", releaseTag?.let { "$it..HEAD" } ?: "HEAD")?.toIntOrNull()
val wearVersionCodeOffset = 10_000_000
val wearVersionCode = wearVersionCodeOffset + (commitCount?.let { 1010 + it } ?: 1)
val wearVersionName = when {
    sinceRelease == null -> "$appVersion.0"
    sinceRelease == 0 && releaseTag == "v$appVersion" -> appVersion
    else -> "$appVersion.$sinceRelease"
}

fun signingVariable(name: String) =
    providers.environmentVariable("LIRELLE_$name").filter { it.isNotEmpty() }

val keystoreFile = signingVariable("KEYSTORE_FILE").orNull

android {
    namespace = "app.tfdn.lirelle.wear"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "app.tfdn.lirelle"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = wearVersionCode
        versionName = wearVersionName
    }

    signingConfigs {
        if (keystoreFile != null) {
            create("release") {
                storeFile = file(keystoreFile)
                storePassword = signingVariable("KEYSTORE_PASSWORD").get()
                keyAlias = signingVariable("KEY_ALIAS").get()
                keyPassword = signingVariable("KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
        }
        create("localRelease") {
            initWith(getByName("release"))
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    androidResources {
        generateLocaleConfig = true
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    lint {
        checkDependencies = false
        warningsAsErrors = false
        abortOnError = true
        error += setOf("MissingTranslation", "ExtraTranslation", "HardcodedText")
    }
}

kotlin {
    jvmToolchain(libs.versions.jdk.get().toInt())
}

dependencies {
    implementation(project(":core:watch"))
    implementation(project(":core:network"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.navigation)
    implementation(libs.androidx.wear)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.okio)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okio.fakefilesystem)
}
