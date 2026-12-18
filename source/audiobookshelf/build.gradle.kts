plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
}

// Everything that speaks Audiobookshelf: its routes, its answers and the implementations of the core modules'
// contracts. Only the app depends on it.
kotlin {
    jvmToolchain(libs.versions.jdk.get().toInt())

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    android {
        namespace = "app.tfdn.lirelle.source.audiobookshelf"
        compileSdk {
            version = release(libs.versions.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.minSdk.get().toInt()

        withHostTest {}
    }

    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            implementation(project(":core:ids"))
            implementation(project(":core:session"))
            implementation(project(":core:network"))
            implementation(project(":core:library"))
            implementation(project(":core:history"))
            implementation(project(":core:comics"))
            implementation(project(":core:downloads"))
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.androidx.datastore.preferences.core)
        }
        androidMain.dependencies {
            implementation(libs.androidx.datastore.preferences)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(project(":core:testing"))
        }
        getByName("androidHostTest").dependencies {
            implementation(project(":core:testing"))
            // The core's outbox of positions, driven against this source's writes.
            implementation(project(":core:audio"))
            implementation(project(":core:reader"))
            implementation(libs.junit)
            implementation(libs.truth)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.okhttp.mockwebserver)
            implementation(libs.androidx.paging.testing)
        }
    }
}
