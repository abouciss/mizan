// swift-tools-version: 6.0

import PackageDescription

// The iPhone app: a SwiftUI shell around the shared Compose UI. Built and installed with
// xtool (`xtool dev`), on Linux or macOS. Shared.xcframework is the Kotlin side, linked on
// macOS by CI; scripts/fetch-framework.sh puts it in Frameworks/. See README.md.
let package = Package(
    name: "Daybook",
    platforms: [
        .iOS(.v17),
    ],
    products: [
        // xtool builds the app from the package's single library product.
        .library(name: "Daybook", targets: ["Daybook"]),
    ],
    targets: [
        .target(name: "Daybook", dependencies: ["Shared"]),
        .binaryTarget(name: "Shared", path: "Frameworks/Shared.xcframework"),
    ]
)
