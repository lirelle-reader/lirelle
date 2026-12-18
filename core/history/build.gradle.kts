plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.metro)
}

android {
    namespace = "app.tfdn.lirelle.core.history"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }
}

kotlin {
    jvmToolchain(libs.versions.jdk.get().toInt())
}

dependencies {
    api(project(":core:network"))
    api(libs.kotlinx.datetime)
    implementation(project(":core:session"))
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(project(":core:testing"))
}
