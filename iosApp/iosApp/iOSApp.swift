import SwiftUI
import Shared

/// iOS host for the shared Compose UI (MpbrApp in shared/commonMain). All app logic,
/// UI and platform integration (IosPlatform) live in the Kotlin `Shared` framework;
/// this file only puts its view controller on screen.
@main
struct MPBRApp: App {
    var body: some Scene {
        WindowGroup {
            ComposeView()
                // Compose draws edge to edge and applies the safe-area insets itself
                // (statusBarsPadding / navigationBarsPadding in MpbrScreen).
                .ignoresSafeArea(.all)
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        Platform_iosKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
