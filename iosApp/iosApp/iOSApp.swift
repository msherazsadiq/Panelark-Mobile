import SwiftUI
import Shared

@main
struct iOSApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
                // Opens a draft when a preview code from the editor is scanned.
                .onOpenURL { MainViewControllerKt.openPreview(link: $0.absoluteString) }
        }
    }
}
