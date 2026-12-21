import SwiftUI

@main
struct KidsTVApp: App {
    @StateObject private var store = Store()

    var body: some Scene {
        WindowGroup {
            NavigationStack {
                HomeView()
            }
            .environmentObject(store)
            .preferredColorScheme(.dark)
        }
    }
}
