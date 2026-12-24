/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

android {
    namespace = "com.slingshot.planner.slingshotplanner"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.slingshot.planner.slingshotplanner"
        minSdk = 24
        targetSdk = 37
        versionCode = 18
        versionName = "2.0.1"

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1,DEPENDENCIES,INDEX.LIST}"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            ndk {
                debugSymbolLevel = "FULL"
            }
        }
        debug {
            isMinifyEnabled = false
        }
    }
}

// Upstream Jetpack Compose / AndroidX AARs (e.g. `libandroidx.graphics.path.so`) ship pre-stripped
// `.so` binaries that retain `.dynsym` + `NT_GNU_BUILD_ID` but have identical pre/post-strip file
// sizes, causing AGP's `ExtractNativeDebugMetadataTask` to skip them and triggering Google Play's
// "not uploaded debug symbols" warning. Ensure every packaged `.so` has at least a `.so.sym`
// dynamic-symbol table entry in `BUNDLE-METADATA/com.android.tools.build.debugsymbols/`.
tasks.matching {
    it.name == "extractReleaseNativeDebugMetadata" || it.name == "extractReleaseNativeSymbolTables"
}.configureEach {
    doLast {
        val inputProp = this.javaClass.methods.firstOrNull { it.name == "getInputDir" }
            ?.invoke(this) as? org.gradle.api.file.DirectoryProperty
        val outputProp = this.javaClass.methods.firstOrNull { it.name == "getOutputDir" }
            ?.invoke(this) as? org.gradle.api.file.DirectoryProperty
        val inRoot = inputProp?.orNull?.asFile ?: return@doLast
        val outRoot = outputProp?.orNull?.asFile ?: return@doLast
        if (!inRoot.exists()) return@doLast

        inRoot.walkTopDown()
            .filter { it.isFile && it.extension == "so" }
            .forEach { soFile ->
                val abi = soFile.parentFile?.name ?: return@forEach
                val abiOutDir = outRoot.resolve(abi)
                val dbgFile = abiOutDir.resolve("${soFile.name}.dbg")
                val symFile = abiOutDir.resolve("${soFile.name}.sym")
                if (!dbgFile.exists() && !symFile.exists()) {
                    abiOutDir.mkdirs()
                    soFile.copyTo(symFile, overwrite = true)
                }
            }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(projects.shared)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
}
