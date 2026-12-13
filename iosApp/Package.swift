// swift-tools-version: 6.0

import PackageDescription

// MIZAN for iPhone: a SwiftUI shell around the shared Compose UI. Built and installed with
// xtool (`xtool dev`), on Linux or macOS. Shared.xcframework is the Kotlin side, linked on
// macOS by CI; scripts/fetch-framework.sh puts it in Frameworks/. See README.md.
let package = Package(
    name: "Mizan",
    platforms: [
        .iOS(.v17),
    ],
    products: [
        // xtool builds the app from the package's single library product.
        .library(name: "Mizan", targets: ["Mizan"]),
    ],
    targets: [
        .target(name: "Mizan", dependencies: ["Shared"]),
        .binaryTarget(name: "Shared", path: "Frameworks/Shared.xcframework"),
    ]
)
