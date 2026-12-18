plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
}

kotlin {
    jvmToolchain(libs.versions.jdk.get().toInt())

    android {
        namespace = "app.tfdn.lirelle.core.audio"
        compileSdk {
            version = release(libs.versions.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.minSdk.get().toInt()

        withHostTest {
            isIncludeAndroidResources = true
        }
    }

    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(project(":core:library"))
            // Whose listening it is, and how the queue insists: the same as for reading.
            implementation(project(":core:reader"))
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.androidx.datastore.preferences.core)
        }
        androidMain.dependencies {
            api(libs.media3.exoplayer)
            implementation(libs.media3.datasource.okhttp)
            implementation(libs.media3.database)
            implementation(libs.androidx.datastore.preferences)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.okio.fakefilesystem)
        }
        getByName("androidHostTest").dependencies {
            implementation(project(":core:testing"))
            implementation(libs.robolectric)
            implementation(libs.okhttp.mockwebserver)
        }
    }
}

tasks.withType<Test>().configureEach {
    // Robolectric reaches into FileDescriptor internals, which JDK 25 no longer exports.
    jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED")
}
