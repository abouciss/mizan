rootProject.name = "daybook"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
        google()
    }
}

include(
    ":core:domain", // models, repository contracts, pure logic; no UI, no SQL
    ":core:data", // SQLDelight database, local repositories and the sync client
    ":core:sync", // sync protocol and conflict merging, shared by the app and the server
    ":core:designsystem", // tokens, theme and shared components; knows nothing about data
    ":shared", // presentation: navigation, screens, ViewModels, DI assembly
    ":desktopApp", // JVM entry point
    ":server", // Ktor + PostgreSQL sync server
)

// Art-direction exploration: isolated visual prototypes on sample data. The app doesn't use them.
include(
    ":prototypes:common",
    ":prototypes:archive",
    ":prototypes:swiss",
    ":prototypes:academic",
    ":prototypes:observatory",
    ":prototypes:viewer",
)
