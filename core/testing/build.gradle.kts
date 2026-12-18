plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    // The model fixtures are read from the app's own JSON.
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(libs.versions.jdk.get().toInt())

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    android {
        namespace = "app.tfdn.lirelle.core.testing"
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
            api(project(":core:network"))
            api(project(":core:library"))
            api(project(":core:reader"))
            api(project(":core:comics"))
            api(libs.androidx.paging.common)
            api(libs.kotlinx.coroutines.test)
            api(libs.okio)
            api(libs.kotlinx.serialization.json)
        }
        androidMain.dependencies {
            api(libs.androidx.paging.testing)
            api(libs.junit)
            api(libs.truth)
            api(libs.turbine)

            // For the text layout assertions and the device rule shared by the screen tests.
            api(project.dependencies.platform(libs.compose.bom))
            api(libs.compose.ui.test.junit4)
            api(libs.robolectric)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
