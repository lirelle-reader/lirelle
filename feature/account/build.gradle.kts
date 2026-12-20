plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.metro)
}

kotlin {
    jvmToolchain(libs.versions.jdk.get().toInt())

    android {
        namespace = "app.tfdn.lirelle.feature.account"
        compileSdk {
            version = release(libs.versions.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.minSdk.get().toInt()
        androidResources.enable = true

        withHostTest {
            isIncludeAndroidResources = true
        }
    }

    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            // Its types are part of this module's public API (UI states, screen parameters).
            api(project(":core:network"))
            // The registry of profiles, which the view models of the profile button and of the Profiles page are given.
            api(project(":core:session"))
            implementation(project(":core:designsystem"))
            // What removing the current profile deletes or loses: the downloads, and what the reader and the player
            // still have to send.
            implementation(project(":core:downloads"))
            implementation(project(":core:reader"))
            implementation(project(":core:audio"))
            // The avatar's model is part of the state the profile button and the list of profiles are given.
            api(project(":core:ui"))
            implementation(compose.materialIconsExtended)
            implementation(compose.components.resources)
            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.androidx.lifecycle.viewmodel.compose)
            implementation(libs.metrox.viewmodel)
            implementation(libs.metrox.viewmodel.compose)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        getByName("androidHostTest").dependencies {
            implementation(project(":core:testing"))
            implementation(libs.robolectric)
            implementation(libs.androidx.test.core)
            implementation(libs.androidx.test.junit)
            implementation(libs.compose.ui.test.junit4)
            implementation(libs.compose.ui.test.manifest)
        }
    }
}

compose.resources {
    packageOfResClass = "app.tfdn.lirelle.feature.account.resources"
    publicResClass = true
}

tasks.withType<Test>().configureEach {
    // Robolectric reaches into FileDescriptor internals, which JDK 25 no longer exports.
    jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED")
}
