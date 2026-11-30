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
        if let url = launchOptions?[.url] as? URL {
            if url.scheme != "discord-1576476045782028410" { IosLinks.shared.open(url: url.absoluteString) }
        }
        return true
    }

    func applicationWillTerminate(_ application: UIApplication) {
        SCDDiscord.closeSession()
        IosWidgetBridge.shared.markStopped()
    }

    func application(_ app: UIApplication, open url: URL, options: [UIApplication.OpenURLOptionsKey: Any] = [:]) -> Bool {
        if url.scheme == "discord-1576476045782028410" { return true }
        IosLinks.shared.open(url: url.absoluteString)
        return true
    }

    func application(_ application: UIApplication, continue userActivity: NSUserActivity, restorationHandler: @escaping ([UIUserActivityRestoring]?) -> Void) -> Bool {
        guard let url = userActivity.webpageURL else { return false }
        IosLinks.shared.open(url: url.absoluteString)
        return true
    }
}
