import Shared
import SwiftUI
import UIKit

/// The whole app is the shared Compose UI; this only starts it. Dependency injection is set
/// up once, before the first screen, the way the desktop app does in its main().
@main
struct DaybookApp: App {
    init() {
        MainViewControllerKt.doInitKoin()
    }

    var body: some Scene {
        WindowGroup {
            // Edge to edge: the Compose side keeps clear of the notch, the home indicator
            // and the keyboard itself (WindowInsets.safeDrawing in App.kt).
            ComposeRoot().ignoresSafeArea()
        }
    }
}

private struct ComposeRoot: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
