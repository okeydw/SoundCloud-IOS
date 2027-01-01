import UIKit
import WidgetKit
import SoundCloudUi

private final class DiscordTransport: NSObject, IosDiscordTransport {
    func open(applicationId: String) { SCDDiscord.open(applicationId) }
    func login() { SCDDiscord.login() }
    func tick() -> String { SCDDiscord.tick() }
    func send(name: String, details: String, state: String, url: String, artwork: String, startMs: Int64, endMs: Int64) {
        SCDDiscord.send(name, details: details, state: state, url: url, artwork: artwork, startMs: startMs, endMs: endMs)
    }
    func clear() { SCDDiscord.clear() }
    func close() { SCDDiscord.close() }
}

@main
class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?

    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        IosWidgetBridge.shared.reload = {
            WidgetCenter.shared.reloadAllTimelines()
        }
        SoundCloudWidgetCommands.handler = { name in IosWidgetBridge.shared.command(name: name) }
        let window = UIWindow(frame: UIScreen.main.bounds)
        window.rootViewController = MainViewControllerKt.MainViewController()
        window.makeKeyAndVisible()
        self.window = window
        IosDiscordPresence.shared.install(transport: DiscordTransport(), supported: SCDDiscord.available())
        return true
    }

    func applicationWillResignActive(_ application: UIApplication) {
        IosWidgetBridge.shared.saveResumption()
    }

    func applicationWillTerminate(_ application: UIApplication) {
        SCDDiscord.closeSession()
        IosWidgetBridge.shared.markStopped()
    }

    func application(_ app: UIApplication, open url: URL, options: [UIApplication.OpenURLOptionsKey: Any] = [:]) -> Bool {
        if url.isFileURL {
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            let name = url.lastPathComponent
            let safeName = name.replacingOccurrences(of: "[^A-Za-z0-9._-]", with: "_", options: .regularExpression)
            let dst = FileManager.default.temporaryDirectory.appendingPathComponent("open_\(Int(Date().timeIntervalSince1970 * 1000))_\(safeName)")
            try? FileManager.default.removeItem(at: dst)
            if (try? FileManager.default.copyItem(at: url, to: dst)) != nil {
                IosLinks.shared.openLocalAudio(path: dst.path, name: name)
            }
            return true
        }
        if url.scheme?.lowercased() == "discord-1576476045782028410" { return true }
        IosLinks.shared.open(url: url.absoluteString)
        return true
    }

    func application(_ application: UIApplication, continue userActivity: NSUserActivity, restorationHandler: @escaping ([UIUserActivityRestoring]?) -> Void) -> Bool {
        guard let url = userActivity.webpageURL else { return false }
        IosLinks.shared.open(url: url.absoluteString)
        return true
    }
}
