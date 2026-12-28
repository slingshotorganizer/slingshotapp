/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(projects.shared)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.compose.components.resources)
    implementation(libs.kotlinx.coroutines.swing)
}

compose.desktop {
    application {
        mainClass = "com.slingshot.planner.desktop.MainKt"

        val defaultLauncher = javaToolchains.launcherFor {
            languageVersion.set(JavaLanguageVersion.of(21))
        }
        val headfulLauncher = defaultLauncher.flatMap { launcher ->
            val jdkDir = launcher.metadata.installationPath.asFile
            val isLinuxHeadless = System.getProperty("os.name").startsWith("Linux", ignoreCase = true) &&
                !jdkDir.resolve("lib/libawt_xawt.so").exists()
            if (isLinuxHeadless) {
                javaToolchains.launcherFor {
                    languageVersion.set(JavaLanguageVersion.of(21))
                    vendor.set(JvmVendorSpec.ADOPTIUM)
                }
            } else {
                defaultLauncher
            }
        }
        javaHome = headfulLauncher.get().metadata.installationPath.asFile.absolutePath
        jvmArgs += listOf("--enable-native-access=ALL-UNNAMED")

        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Dmg, TargetFormat.Msi)
            packageName = "SlingshotOrganizer"
            val requestedVersion = (findProperty("packageVersion") as? String)
                ?.removePrefix("v")
                ?.takeIf { it.matches(Regex("""[1-9]\d*\.\d+\.\d+""")) }
            packageVersion = requestedVersion ?: "2.0.1"
            description = "Slingshot Organizer - Radical Calendar Planner"
            vendor = "Slingshot Collective"
            copyright = "Copyright (C) 2021-2026 Slingshot Collective (GPL-3.0-or-later)"
            licenseFile.set(rootProject.file("LICENSE"))

            linux {
                iconFile.set(project.file("icons/icon.png"))
            }

            windows {
                menuGroup = "Slingshot Organizer"
                upgradeUuid = "7a84e3d4-5c61-4b92-9f18-2d0b4e8c91a3"
            }
        }
    }
}
