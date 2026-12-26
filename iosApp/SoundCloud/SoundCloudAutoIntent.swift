import AppIntents
import Foundation
import SoundCloudUi

@available(iOS 17.0, *)
struct SoundCloudAutoIntent: AudioPlaybackIntent {
    static let title: LocalizedStringResource = "SoundCloud Auto"
    static let openAppWhenRun = false

    @MainActor
    func perform() async throws -> some IntentResult {
        let started = try await MainViewControllerKt.runCarAutomation()
        guard (started as NSNumber).boolValue else {
            throw AutoError.unavailable
        }
        return .result()
    }

    private enum AutoError: LocalizedError {
        case unavailable
        var errorDescription: String? { String(localized: "Check the connected device and its SoundCloud Auto settings.") }
    }
}
