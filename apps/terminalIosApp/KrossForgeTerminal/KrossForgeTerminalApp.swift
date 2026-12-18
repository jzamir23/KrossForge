import SwiftUI
import UIKit
import KrossForgeTerminalShared

@main
struct KrossForgeTerminalApp: App {
    var body: some Scene {
        WindowGroup {
            TerminalView()
                .ignoresSafeArea()
        }
    }
}

private struct TerminalView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
