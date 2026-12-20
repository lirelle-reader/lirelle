plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.metro)
}

kotlin {
    listOf(
        iosArm64(),
        iosSimulatorArm64(),
    ).forEach { target ->
        target.binaries.framework {
            baseName = "LirelleKit"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":core:designsystem"))
            implementation(project(":core:ids"))
            implementation(project(":core:session"))
            implementation(project(":core:network"))
            implementation(project(":core:library"))
            implementation(project(":core:reader"))
            implementation(project(":core:audio"))
            implementation(project(":core:downloads"))
            implementation(project(":core:comics"))
            implementation(project(":core:history"))
            implementation(project(":core:ui"))

            implementation(project(":source:bookorbit"))
            implementation(project(":source:komga"))
            implementation(project(":source:kavita"))
            implementation(project(":source:audiobookshelf"))

            implementation(project(":feature:login"))
            implementation(project(":feature:home"))
            implementation(project(":feature:library"))
            implementation(project(":feature:book"))
            implementation(project(":feature:reader"))
            implementation(project(":feature:search"))
            implementation(project(":feature:history"))
            implementation(project(":feature:account"))
            implementation(project(":feature:settings"))

            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.materialIconsExtended)
            implementation(compose.components.resources)

            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.androidx.lifecycle.viewmodel.compose)
            implementation(libs.metrox.viewmodel)
            implementation(libs.metrox.viewmodel.compose)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.okio)
            implementation(libs.coil.compose)
            implementation(libs.ktor.client.core)
        }
    }
}

compose.resources {
    packageOfResClass = "app.tfdn.lirelle.ios.resources"
    publicResClass = true
}
