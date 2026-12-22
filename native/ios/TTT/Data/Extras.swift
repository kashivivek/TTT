import Foundation
import Supabase
import UIKit

/// TTT Plus wording: keep in step with src/lib/plus.ts. Labels only; nothing is locked.
enum Plus {
    static let name = "TTT Plus"
    static let offer = "Free for a limited time"
    static let sheetTitle = "TTT Plus is coming"
    static let sheetBody = "These features will be part of TTT Plus. While we launch, they are free for everyone, no payment needed. We will tell you well before anything changes."
    static let features: [(String, String)] = [
        ("Trivia Party", "Host a quiz on your TV; friends join with their phones."),
        ("AI picks", "Ask for a mood or vibe, or tap ✨ Suggest me."),
        ("Your year in TV", "Your yearly recap and share card."),
    ]
}

/// Country names and flags for the Where to watch picker (ISO codes, like src/lib/countries.ts).
enum Countries {
    static func name(_ code: String) -> String { Locale(identifier: "en_US").localizedString(forRegionCode: code) ?? code }

    static func flag(_ code: String) -> String {
        guard code.count == 2, code.allSatisfy({ $0.isASCII && $0.isUppercase }) else { return "🌐" }
        return code.unicodeScalars.compactMap { UnicodeScalar(127397 + $0.value) }.map { String($0) }.joined()
    }

    /// Sorted by name, with the current choice first.
    static func sorted(_ codes: some Collection<String>, current: String?) -> [String] {
        var list = codes.sorted { name($0) < name($1) }
        if let c = current, let i = list.firstIndex(of: c) { list.remove(at: i); list.insert(c, at: 0) }
        return list
    }
}

/// What's new popup: own key so it doesn't clash with the web/Android ones (stored in user metadata).
enum WhatsNew {
    static let key = "last_seen_ios_whats_new"
    static let version = "ios-2.0"
    static let items = [
        "📱 TTT is now a real iPhone app: faster and smoother",
        "✅ One tap marks your next episode watched",
        "📅 Upcoming tab with every new episode from your shows",
        "▶️ Where to watch opens the show straight in Netflix, Prime and more",
        "🎮 Join Trivia Party games from your phone",
    ]
}

/// First-party screen log for the admin console: same RPC and screen keys as src/lib/page-activity.ts and Extras.kt.
enum Analytics {
    private static var last: (String, Date) = ("", .distantPast)

    static func screen(_ key: String) {
        let now = Date()
        if last.0 == key, now.timeIntervalSince(last.1) < 30 { return }
        last = (key, now)
        Task.detached {
            _ = try? await Backend.supabase.rpc("log_page_view", params: ["p_path": key, "p_platform": "ios"]).execute()
        }
    }
}

/// Maps a tvtime.online link or notification path to an in-app route. Keep in step with appPath() in
/// src/lib/app-routes.ts and Links.kt.
enum AppRoute: Hashable {
    case show(Int), movie(Int), upcoming, profile, explore, home, play(String?)

    static func from(_ link: String?) -> AppRoute? {
        guard var link, !link.isEmpty else { return nil }
        if link.hasPrefix("/") { link = "https://tvtime.online" + link }
        guard let c = URLComponents(string: link) else { return nil }
        if let host = c.host, host != "tvtime.online", host != "www.tvtime.online" { return nil }
        let parts = c.path.split(separator: "/").map(String.init)
        let q = { (name: String) in c.queryItems?.first { $0.name == name }?.value }
        let id = parts.count > 1 ? Int(parts[1]) : q("id").flatMap(Int.init)
        switch parts.first {
        case "shows", "show": return id.map { .show($0) }
        case "movies", "movie": return id.map { .movie($0) }
        case "calendar": return .upcoming
        case "profile": return .profile
        case "play": return .play(q("code").map { String($0.filter(\.isLetter).prefix(4)).uppercased() })
        case "dashboard": return q("tab") == "explore" ? .explore : .home
        default: return nil
        }
    }
}

/// "Where to watch": open the exact title page (from /api/watch-links) or the service's search.
/// On iPhone these https links open the streaming app when it is installed (universal links).
/// Swift port of src/lib/streaming-links.ts / Streaming.kt: keep the lists in step.
enum Streaming {
    private struct Service { let key: String?; let pattern: String; let search: (String) -> String }
    private static func enc(_ q: String) -> String { q.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? q }

    private static let services: [Service] = [
        .init(key: "netflix", pattern: "^netflix") { "https://www.netflix.com/search?q=\(enc($0))" },
        .init(key: "prime", pattern: "prime video|amazon video|amazon prime") { "https://www.primevideo.com/search?phrase=\(enc($0))" },
        .init(key: "disney", pattern: "disney") { "https://www.disneyplus.com/search?q=\(enc($0))" },
        .init(key: nil, pattern: "hotstar") { "https://www.hotstar.com/in/explore?search_query=\(enc($0))" },
        .init(key: "hulu", pattern: "^hulu") { "https://www.hulu.com/search?q=\(enc($0))" },
        .init(key: "max", pattern: "^(hbo )?max\\b|hbo max") { "https://play.max.com/search?q=\(enc($0))" },
        .init(key: "apple", pattern: "apple tv") { "https://tv.apple.com/search?term=\(enc($0))" },
        .init(key: nil, pattern: "paramount") { "https://www.paramountplus.com/search/?q=\(enc($0))" },
        .init(key: nil, pattern: "peacock") { "https://www.peacocktv.com/search?q=\(enc($0))" },
        .init(key: nil, pattern: "youtube") { "https://www.youtube.com/results?search_query=\(enc($0))" },
        .init(key: nil, pattern: "google play|google tv") { "https://play.google.com/store/search?q=\(enc($0))&c=movies" },
        .init(key: nil, pattern: "crunchyroll") { "https://www.crunchyroll.com/search?q=\(enc($0))" },
        .init(key: nil, pattern: "^tubi") { "https://tubitv.com/search/\(enc($0))" },
        .init(key: nil, pattern: "pluto") { "https://pluto.tv/search/details?query=\(enc($0))" },
        .init(key: nil, pattern: "jio") { "https://www.jiocinema.com/search/\(enc($0))" },
        .init(key: nil, pattern: "sony ?liv") { "https://www.sonyliv.com/search?searchTerm=\(enc($0))" },
        .init(key: nil, pattern: "zee5") { "https://www.zee5.com/search?q=\(enc($0))" },
        .init(key: nil, pattern: "starz") { "https://www.starz.com/us/en/search?q=\(enc($0))" },
        .init(key: nil, pattern: "^mubi") { "https://mubi.com/en/search/films?query=\(enc($0))" },
        .init(key: nil, pattern: "^plex") { "https://watch.plex.tv/search?q=\(enc($0))" },
        .init(key: nil, pattern: "fubo") { "https://www.fubo.tv/search?q=\(enc($0))" },
    ]

    @MainActor
    static func open(provider: String, title: String, links: [String: String], fallback: String?) {
        let s = services.first { provider.range(of: $0.pattern, options: [.regularExpression, .caseInsensitive]) != nil }
        let url = s?.key.flatMap { links[$0] } ?? s?.search(title) ?? fallback
        guard let url, let u = URL(string: url) else { return }
        UIApplication.shared.open(u)
    }
}
