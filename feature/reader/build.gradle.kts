import com.android.build.api.variant.KotlinMultiplatformAndroidComponentsExtension
import org.gradle.api.tasks.Sync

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
        namespace = "app.tfdn.lirelle.feature.reader"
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
            api(project(":core:ui"))
            // The archive being read appears in this module's public API.
            api(project(":core:reader"))
            // What the device keeps of a downloaded book: its page, its read-along map, when it was last opened.
            api(project(":core:downloads"))
            // The narration a read-along book is followed with appears in the reader's state.
            api(project(":feature:player"))
            implementation(compose.materialIconsExtended)
            implementation(compose.components.resources)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.androidx.lifecycle.viewmodel.compose)
            implementation(libs.metrox.viewmodel)
            implementation(libs.metrox.viewmodel.compose)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        androidMain.dependencies {
            implementation(libs.androidx.webkit)
            implementation(libs.androidx.activity.compose)
            implementation(libs.kotlinx.coroutines.android)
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

val syncIosReaderAssets by tasks.registering(Sync::class) {
    from("src/main/assets/reader") { into("files/reader") }
    from("src/main/assets/fonts") { into("files/fonts") }
    into(layout.buildDirectory.dir("generated/iosReaderAssets"))
}

compose.resources {
    packageOfResClass = "app.tfdn.lirelle.feature.reader.resources"
    publicResClass = true
    customDirectory(
        sourceSetName = "iosMain",
        directoryProvider = syncIosReaderAssets.map { layout.buildDirectory.dir("generated/iosReaderAssets").get() },
    )
}

extensions.configure<KotlinMultiplatformAndroidComponentsExtension> {
    onVariants { variant ->
        variant.sources.assets?.addStaticSourceDirectory("src/main/assets")
    }
}

tasks.withType<Test>().configureEach {
    // Robolectric reaches into FileDescriptor internals, which JDK 25 no longer exports.
    jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED")
}
