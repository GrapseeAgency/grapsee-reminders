// swift-tools-version: 5.9
import PackageDescription
let package = Package(name: "GrapseeReminders", platforms: [.iOS(.v16), .macOS(.v13)],
    products: [.library(name: "ReminderCore", targets: ["ReminderCore"])],
    targets: [.target(name: "ReminderCore"), .testTarget(name: "ReminderCoreTests", dependencies: ["ReminderCore"])])
