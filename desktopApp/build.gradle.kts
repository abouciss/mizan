import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation(project(":shared"))
    // The window icon is the mark from the design system.
    implementation(project(":core:designsystem"))
    implementation(compose.desktop.currentOs)
    implementation(libs.coroutines.swing)
}

compose.desktop {
    application {
        mainClass = "app.daybook.desktop.MainKt"
        // Skia (rendering) and SQLite load native libraries; Java 22+ warns unless this is allowed.
        jvmArgs += "--enable-native-access=ALL-UNNAMED"
        nativeDistributions {
            targetFormats(TargetFormat.Rpm, TargetFormat.Deb, TargetFormat.Dmg)
            packageName = "MIZAN"
            packageVersion = "0.2.0"
            description = "A personal planner for courses, tasks and study time"
            linux { iconFile.set(project.file("icons/mizan.png")) }
            macOS { iconFile.set(project.file("icons/mizan.icns")); bundleID = "io.github.abouciss.mizan" }
            windows { iconFile.set(project.file("icons/mizan.ico")) }
        }
    }
}
