import UIKit

/// Keeps the app awake for a while after it leaves the screen, so that a short answer still arrives.
@MainActor
final class BackgroundTime {
    private var task = UIBackgroundTaskIdentifier.invalid

    init() {
        task = UIApplication.shared.beginBackgroundTask { self.end() }
    }

    func end() {
        UIApplication.shared.endBackgroundTask(task)
        task = .invalid
    }
}
