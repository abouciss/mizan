import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvm { compilerOptions { jvmTarget = JvmTarget.JVM_17 } }
    // Compiled (not linked) on Linux to keep shared code iOS-compatible; see gradle.properties.
    // The iPhone build links the framework on macOS (CI) and packages the app with xtool:
    // see iosApp/README.md. Dynamic, so the framework carries its own links (SQLite, UIKit…)
    // and the Swift package needs no linker settings.
    val xcf = XCFramework("Shared")
    iosArm64 {
        binaries.framework {
            baseName = "Shared"
            isStatic = false
            // The SQLite driver (in :core:data) calls the system SQLite; SQLDelight adds this
            // link only to frameworks of the module that applies its plugin.
            linkerOpts("-lsqlite3")
            xcf.add(this)
        }
    }
    iosSimulatorArm64()

    compilerOptions {
        optIn.add("kotlin.time.ExperimentalTime")
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.domain)
            implementation(projects.core.data)
            implementation(projects.core.designsystem)
            implementation(libs.lifecycle.viewmodel.compose)
            implementation(libs.lifecycle.runtime.compose)
            implementation(libs.navigation.compose)
            implementation(libs.serialization.core)
            implementation(libs.koin.compose.viewmodel)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
            implementation(libs.turbine)
        }
    }
}
