import SwiftUI
import UIKit
import KrossForgeWorkbenchShared

@main
struct KrossForgeWorkbenchApp: App {
    var body: some Scene {
        WindowGroup {
            WorkbenchView()
                .ignoresSafeArea()
        }
    }
}

private struct WorkbenchView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
