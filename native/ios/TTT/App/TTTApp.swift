import Supabase
import SwiftUI

@main
struct TTTApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate
    @StateObject private var app = AppModel()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(app)
                .preferredColorScheme(.dark)
                .tint(Theme.yellow)
                // Supabase OAuth (Google) returns to tttapp://login-callback.
                .onOpenURL { url in
                    if url.scheme == "tttapp" { Task { try? await Backend.supabase.auth.session(from: url) } }
                    else { app.open(url.absoluteString) }
                }
                // Universal links: https://tvtime.online/shows/123 etc. (apple-app-site-association on the website).
                .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                    if let url = activity.webpageURL { app.open(url.absoluteString) }
                }
        }
    }
}

enum Tab: Hashable { case shows, upcoming, explore, search, profile }

/// Session, home data, tabs and links. One per app, like AppViewModel.kt.
@MainActor
final class AppModel: ObservableObject {
    enum Session: Equatable { case loading, signedOut, signedIn(userId: String, email: String?) }

    @Published var session: Session = .loading
    @Published var tracked: [TrackedShow] = []
    @Published var trending: [TmdbItem] = []
    @Published var homeLoading = false
    @Published var homeError: String?
    @Published var showWhatsNew = false

    @Published var tab: Tab = .shows
    @Published var paths: [Tab: NavigationPath] = [:]
    @Published var triviaCode: String?
    @Published var showTrivia = false

    private var pendingLink: String?

    var userId: String? { if case let .signedIn(id, _) = session { return id } else { return nil } }
    var email: String? { if case let .signedIn(_, e) = session { return e } else { return nil } }

    init() {
        Task {
            for await (_, session) in Backend.supabase.auth.authStateChanges {
                let next: Session = session.map { .signedIn(userId: $0.user.id.uuidString.lowercased(), email: $0.user.email) } ?? .signedOut
                guard next != self.session else { continue }
                self.session = next
                if case .signedIn = next {
                    await refresh()
                    checkWhatsNew()
                    Task.detached { await Push.refresh() }
                    if let link = pendingLink { pendingLink = nil; open(link) }
                }
            }
        }
        AppDelegate.onOpenLink = { [weak self] in self?.open($0) }
        if let link = AppDelegate.pendingLink { AppDelegate.pendingLink = nil; pendingLink = link }
    }

    func refresh() async {
        guard let userId else { return }
        homeLoading = true; homeError = nil
        do {
            async let t = LibraryRepo.tracked(userId)
            async let tr = ExploreRepo.trending()
            tracked = try await t
            trending = (try? await tr) ?? trending
        } catch {
            homeError = "Couldn't load your shows. Check your connection."
        }
        homeLoading = false
    }

    // MARK: Links (notifications, universal links, QR codes)

    func open(_ link: String) {
        guard userId != nil else { pendingLink = link; return }
        guard let route = AppRoute.from(link) else { return }
        switch route {
        case .show(let id): tab = .shows; push(.show(id), on: .shows)
        case .movie(let id): tab = .shows; push(.movie(id), on: .shows)
        case .upcoming: tab = .upcoming
        case .profile: tab = .profile
        case .explore: tab = .explore
        case .home: tab = .shows
        case .play(let code): triviaCode = code; showTrivia = true
        }
    }

    func push(_ dest: Destination, on tab: Tab) {
        var p = paths[tab] ?? NavigationPath()
        p.append(dest)
        paths[tab] = p
    }

    func path(_ tab: Tab) -> Binding<NavigationPath> {
        Binding(get: { self.paths[tab] ?? NavigationPath() }, set: { self.paths[tab] = $0 })
    }

    // MARK: What's new (same rules as WhatsNewWidget.tsx; own key, new accounts skip it)

    private func checkWhatsNew() {
        guard let user = Backend.supabase.auth.currentUser else { return }
        if user.userMetadata[WhatsNew.key]?.stringValue == WhatsNew.version { return }
        if Date().timeIntervalSince(user.createdAt) < 3 * 86400 { markWhatsNewSeen() } else { showWhatsNew = true }
    }

    func markWhatsNewSeen() {
        showWhatsNew = false
        Task { _ = try? await Backend.supabase.auth.update(user: UserAttributes(data: [WhatsNew.key: .string(WhatsNew.version)])) }
    }

    func signOut() async {
        await AuthRepo.signOut()
        tracked = []; paths = [:]; tab = .shows
    }
}

/// Pages pushed on a tab's NavigationStack.
enum Destination: Hashable { case show(Int), movie(Int) }

extension Destination {
    static func of(type: String, id: Int) -> Destination { type == "movie" ? .movie(id) : .show(id) }
}
