import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.1.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20"
    id("org.jetbrains.compose") version "1.7.3"
}

group = "com.aistudio.billiard3d"
version = "1.0.0"

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
}

compose.desktop {
    application {
        mainClass = "com.example.desktop.MainKt"

        jvmArgs += listOf(
            "-Djava.net.preferIPv4Stack=true"
        )

        nativeDistributions {
            targetFormats(TargetFormat.Exe)
            packageName = "Billiard 3D"
            packageVersion = "1.0.0"
            description = "Professional 3D Billiard O'yini — Bot va Wi-Fi Multiplayer"
            copyright = "Billiard 3D"
            vendor = "Billiard 3D"

            includeAllModules = true

            windows {
                menu = true
                menuGroup = "Billiard 3D"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "7e4f8c12-9a3b-4c2e-8b1f-3a9d6e2f4c10"
                iconFile.set(project.file("src/main/resources/billiard_icon.ico"))
            }
        }
    }
}
