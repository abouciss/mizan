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
    implementation(project(":prototypes:archive"))
    implementation(project(":prototypes:swiss"))
    implementation(project(":prototypes:academic"))
    implementation(project(":prototypes:observatory"))
}

compose.desktop {
    application {
        mainClass = "app.daybook.prototypes.viewer.MainKt"
        jvmArgs += "--enable-native-access=ALL-UNNAMED"
    }
}
