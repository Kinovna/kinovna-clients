// swift-tools-version:5.9
// Shared core of the Kinovna Apple clients (iPhone/iPad and Apple TV): API client, models, session
// and tokens in the Keychain. No UI (SwiftUI lives in the apps).
import PackageDescription

let package = Package(
    name: "KinovnaKit",
    platforms: [.iOS(.v17), .tvOS(.v17), .macOS(.v14)],
    products: [.library(name: "KinovnaKit", targets: ["KinovnaKit"])],
    targets: [
        .target(name: "KinovnaKit"),
        .testTarget(name: "KinovnaKitTests", dependencies: ["KinovnaKit"]),
    ]
)
