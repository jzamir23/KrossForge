import SwiftUI
import UIKit
import KrossForgeShared

@main
struct KrossForgeApp: App {
    var body: some Scene {
        WindowGroup {
            ShowcaseView()
                .ignoresSafeArea()
        }
    }
}

private struct ShowcaseView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
