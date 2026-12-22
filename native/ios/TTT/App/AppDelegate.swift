import FirebaseCore
import FirebaseMessaging
import Supabase
import UIKit
import UserNotifications

/// New-episode notifications. Same protocol as the Android app (Push.kt) and src/lib/push-client.ts:
/// one push_subscriptions row per device, endpoint "native:ios:<FCM token>", platform "ios".
/// The server sends through FCM, which forwards to Apple (APNs key uploaded in Firebase).
enum Push {
    private static let endpointKey = "ttt.push.endpoint"
    static var available: Bool { FirebaseApp.app() != nil }

    static func configure() {
        // Without GoogleService-Info.plist (git-ignored) the app runs, just without push.
        guard Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil else { return }
        FirebaseApp.configure()
    }

    static func hasPermission() async -> Bool {
        let s = await UNUserNotificationCenter.current().notificationSettings()
        return s.authorizationStatus == .authorized || s.authorizationStatus == .provisional
    }

    /// Asks for permission, registers with APNs, and saves the FCM token. Returns false if the user said no.
    @MainActor
    static func enable() async -> Bool {
        guard available else { return false }
        let granted = (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])) ?? false
        guard granted else { return false }
        UIApplication.shared.registerForRemoteNotifications()
        if let token = try? await Messaging.messaging().token() { await save(token: token) }
        return true
    }

    /// On app start: refresh the row when the user already allowed notifications.
    static func refresh() async {
        guard available, await hasPermission() else { return }
        await MainActor.run { UIApplication.shared.registerForRemoteNotifications() }
        if let token = try? await Messaging.messaging().token() { await save(token: token) }
    }

    static func save(token: String) async {
        guard let userId = Backend.userId else { return }
        struct Row: Encodable { let endpoint: String; let user_id: String; let platform: String }
        let endpoint = "native:ios:\(token)"
        let previous = UserDefaults.standard.string(forKey: endpointKey)
        if let previous, previous != endpoint {
            _ = try? await Backend.supabase.from("push_subscriptions").delete().eq("endpoint", value: previous).execute()
        }
        do {
            try await Backend.supabase.from("push_subscriptions").upsert(Row(endpoint: endpoint, user_id: userId, platform: "ios"), onConflict: "endpoint").execute()
            UserDefaults.standard.set(endpoint, forKey: endpointKey)
        } catch {}
    }

    /// On sign-out or when alerts are turned off: this device stops getting the user's notifications.
    static func removeToken() async {
        guard let endpoint = UserDefaults.standard.string(forKey: endpointKey) else { return }
        _ = try? await Backend.supabase.from("push_subscriptions").delete().eq("endpoint", value: endpoint).execute()
        UserDefaults.standard.removeObject(forKey: endpointKey)
        if available { try? await Messaging.messaging().deleteToken() }
    }
}

final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate, MessagingDelegate {
    /// Set when the user taps a notification; RootView opens it.
    @MainActor static var onOpenLink: ((String) -> Void)?
    @MainActor static var pendingLink: String?

    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        Push.configure()
        UNUserNotificationCenter.current().delegate = self
        if Push.available { Messaging.messaging().delegate = self }
        return true
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        if Push.available { Messaging.messaging().apnsToken = deviceToken }
    }

    func messaging(_ messaging: Messaging, didReceiveRegistrationToken fcmToken: String?) {
        guard let fcmToken else { return }
        Task { if await Push.hasPermission() { await Push.save(token: fcmToken) } }
    }

    // Show notifications while the app is open, too.
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        [.banner, .sound, .list]
    }

    // Tapping a notification opens its page ("url" in the data, like on Android).
    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        guard let url = response.notification.request.content.userInfo["url"] as? String else { return }
        await MainActor.run {
            if let open = AppDelegate.onOpenLink { open(url) } else { AppDelegate.pendingLink = url }
        }
    }
}
