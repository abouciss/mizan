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
    api(project(":prototypes:common"))
}

// ./gradlew :prototypes:observatory:render -Pout=<dir>  writes one PNG per screen and size.
tasks.register<JavaExec>("render") {
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("app.daybook.prototypes.observatory.RenderKt")
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Xmx768m")
    args(providers.gradleProperty("out").getOrElse(layout.buildDirectory.dir("renders").get().asFile.path))
}
