import java.util.regex.Pattern

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.metro)
    alias(libs.plugins.aboutLibraries)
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

            implementation(project(":core:watch"))

            implementation(project(":source:bookorbit"))
            implementation(project(":source:komga"))
            implementation(project(":source:kavita"))
            implementation(project(":source:audiobookshelf"))

            implementation(project(":feature:login"))
            implementation(project(":feature:home"))
            implementation(project(":feature:library"))
            implementation(project(":feature:book"))
            implementation(project(":feature:reader"))
            implementation(project(":feature:comics"))
            implementation(project(":feature:player"))
            implementation(project(":feature:search"))
            implementation(project(":feature:history"))
            implementation(project(":feature:account"))
            implementation(project(":feature:settings"))
            implementation(project(":feature:downloads"))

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
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

val generatedAboutLibrariesFile = layout.buildDirectory.file("generated/aboutlibraries/aboutlibraries.json")

aboutLibraries {
    offlineMode = true
    collect { configPath = file("../config/aboutlibraries") }
    export {
        prettyPrint = true
        excludeFields.addAll("funding")
        outputFile = generatedAboutLibrariesFile
    }
    library {
        requireLicense = true
        exclusionPatterns.add(Pattern.compile("androidx\\.datastore:datastore-preferences-external-protobuf"))
    }
    license {
        strictMode = com.mikepenz.aboutlibraries.plugin.StrictMode.FAIL
        allowedLicenses.addAll(
            "Apache-2.0",
            "BSD-3-Clause",
            "MIT",
            "OFL-1.1",
            "MIT-foliate-js",
            "MIT-fflate",
            "OFL-1.1-literata",
            "OFL-1.1-atkinson-hyperlegible",
            "OFL-1.1-opendyslexic",
        )
    }
}

val prepareIosLicenceResources = tasks.register<Sync>("prepareIosLicenceResources") {
    dependsOn("exportLibraryDefinitions")
    into(layout.buildDirectory.dir("generated/ios-licences"))
    into("files") {
        from(generatedAboutLibrariesFile)
        from(rootProject.file("LICENSE")) {
            rename { "gpl_3_0_or_later.txt" }
        }
    }
}

compose.resources {
    packageOfResClass = "app.tfdn.lirelle.ios.resources"
    publicResClass = true
    customDirectory(
        sourceSetName = "iosMain",
        directoryProvider = prepareIosLicenceResources.map { layout.dir(provider { it.destinationDir }).get() },
    )
}
