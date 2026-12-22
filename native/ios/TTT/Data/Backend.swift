import Foundation
import Supabase

/// Build settings from Config.xcconfig, passed in through Info.plist.
enum Config {
    private static func value(_ key: String) -> String {
        (Bundle.main.object(forInfoDictionaryKey: key) as? String)?.trimmingCharacters(in: .whitespaces) ?? ""
    }
    static let supabaseURL = URL(string: value("TTTSupabaseURL"))!
    static let supabaseAnonKey = value("TTTSupabaseAnonKey")
    static let siteURL = value("TTTSiteURL").isEmpty ? "https://tvtime.online" : value("TTTSiteURL")
    /// OAuth (Google) returns here; must be listed under Supabase → Auth → URL configuration → Redirect URLs.
    static let authCallback = URL(string: "tttapp://login-callback")!
    static let termsVersion = "2026-10-24" // src/lib/site.ts
}

struct APIError: LocalizedError {
    let status: Int
    let body: String
    var errorDescription: String? { "HTTP \(status)" }

    /// The server's {"error": "..."} message, if any.
    var serverMessage: String? {
        guard let data = body.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        return obj["error"] as? String
    }
}

/// One place for everything the app talks to. Same backend as the website and the Android app:
/// Supabase (auth + tables, guarded by RLS) and the tvtime.online API routes (TMDB proxy, AI, trivia).
/// Keep business rules on the server so web, Android, TV and iOS can't drift apart.
enum Backend {
    static let supabase = SupabaseClient(
        supabaseURL: Config.supabaseURL,
        supabaseKey: Config.supabaseAnonKey,
        options: SupabaseClientOptions(auth: .init(redirectToURL: Config.authCallback, flowType: .pkce))
    )

    static let decoder: JSONDecoder = JSONDecoder()

    private static func request(_ path: String, method: String = "GET", body: Data? = nil) async throws -> Data {
        var req = URLRequest(url: URL(string: Config.siteURL + path)!)
        req.httpMethod = method
        if let token = try? await supabase.auth.session.accessToken {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        if let body {
            req.httpBody = body
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        let (data, res) = try await URLSession.shared.data(for: req)
        let status = (res as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(status) else { throw APIError(status: status, body: String(data: data, encoding: .utf8) ?? "") }
        return data
    }

    /// GET a tvtime.online API route, with the user's token when signed in (like authFetch on the web).
    static func api<T: Decodable>(_ path: String, as type: T.Type = T.self) async throws -> T {
        try decoder.decode(T.self, from: try await request(path))
    }

    static func apiData(_ path: String) async throws -> Data { try await request(path) }

    /// POST JSON to a tvtime.online API route, with the user's token.
    static func apiPost<T: Decodable, B: Encodable>(_ path: String, body: B, as type: T.Type = T.self) async throws -> T {
        try decoder.decode(T.self, from: try await request(path, method: "POST", body: try JSONEncoder().encode(body)))
    }

    /// TMDB through the site's proxy (the API key stays on the server).
    static func tmdb<T: Decodable>(_ endpoint: String, as type: T.Type = T.self) async throws -> T {
        let q = endpoint.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? endpoint
        return try await api("/api/tmdb?endpoint=\(q)")
    }

    static func image(_ path: String?, _ size: String = "w780") -> URL? {
        guard let path, !path.isEmpty else { return nil }
        return URL(string: "https://image.tmdb.org/t/p/\(size)\(path)")
    }

    static var userId: String? { supabase.auth.currentUser?.id.uuidString.lowercased() }
}

/// ISO dates in the same shapes the web writes.
enum Dates {
    static func nowIso() -> String {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f.string(from: Date())
    }

    static func today() -> String { day(Date()) }

    static func day(_ date: Date) -> String {
        let f = DateFormatter()
        f.calendar = Calendar(identifier: .gregorian)
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return f.string(from: date)
    }

    static func parse(_ iso: String) -> Date? {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let d = f.date(from: iso) { return d }
        f.formatOptions = [.withInternetDateTime]
        if let d = f.date(from: iso) { return d }
        // Postgres timestamptz: "2026-12-22 10:00:00.123+00" or with microseconds
        let p = DateFormatter()
        p.locale = Locale(identifier: "en_US_POSIX")
        for fmt in ["yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXXXX", "yyyy-MM-dd HH:mm:ss.SSSSSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXXXX"] {
            p.dateFormat = fmt
            if let d = p.date(from: iso) { return d }
        }
        return nil
    }
}
