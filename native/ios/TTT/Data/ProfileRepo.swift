import Foundation
import Supabase

/// Same numbers as the web profile (src/app/profile/page.tsx): ~45 min an episode, ~120 min a movie.
struct Stats {
    let episodes: Int
    let movies: Int
    let tracked: Int

    struct Span { let months: Int; let days: Int; let hours: Int; var text: String { "\(months)mo \(days)d \(hours)h" } }

    var tvTime: Span { Stats.split(episodes * 45) }
    var movieTime: Span { Stats.split(movies * 120) }

    /// Months / days / hours, with a month counted as 30 days like the web.
    private static func split(_ minutes: Int) -> Span {
        let h = minutes / 60
        return Span(months: h / (24 * 30), days: (h % (24 * 30)) / 24, hours: h % 24)
    }
}

struct HistoryItem: Identifiable, Hashable { let tmdbId: Int; let mediaType: String; let name: String; let posterPath: String?; var id: String { "\(mediaType)_\(tmdbId)" } }

/// One episode in the Upcoming calendar (src/app/calendar/page.tsx).
struct CalendarEntry: Identifiable, Hashable {
    let tmdbId: Int; let showName: String; let backdrop: String?; let episode: EpisodeRef
    var id: String { "\(tmdbId)_\(episode.season)_\(episode.episode)" }
}

struct CalendarData { let tracked: Int; let upcoming: [CalendarEntry]; let recent: [CalendarEntry] }

struct NotificationPrefs: Codable { var email_enabled: Bool?; var push_enabled: Bool? }

enum LibraryRepo {
    /// The user's tracked shows and movies (RLS limits rows to the signed-in user).
    static func tracked(_ userId: String) async throws -> [TrackedShow] {
        try await Backend.supabase.from("tracked_shows")
            .select("tmdb_id,name,media_type,backdrop_path,current_season,current_episode,episode_title,updated_at")
            .eq("user_id", value: userId).order("updated_at", ascending: false).execute().value
    }
}

enum ProfileRepo {
    private static var db: SupabaseClient { Backend.supabase }

    static func displayName() -> String {
        guard let user = db.auth.currentUser else { return "" }
        let meta = user.userMetadata
        for key in ["display_name", "full_name"] {
            if let v = meta[key]?.stringValue, !v.isEmpty { return v }
        }
        return user.email.map { String($0.split(separator: "@").first ?? "") } ?? ""
    }

    static func count(_ table: String, _ userId: String, mediaType: String? = nil) async throws -> Int {
        var q = db.from(table).select("user_id", head: true, count: .exact).eq("user_id", value: userId)
        if let mediaType { q = q.eq("media_type", value: mediaType) }
        return try await q.execute().count ?? 0
    }

    static func stats(_ userId: String) async throws -> Stats {
        async let e = count("watch_history", userId, mediaType: "tv")
        async let m = count("watch_history", userId, mediaType: "movie")
        async let t = count("tracked_shows", userId)
        return Stats(episodes: try await e, movies: try await m, tracked: try await t)
    }

    /// The 20 most recent different titles the user watched, with posters (same as the web History tab).
    static func recentHistory(_ userId: String) async throws -> [HistoryItem] {
        struct R: Decodable { var tmdb_id: Int; var media_type: String }
        let rows: [R] = try await db.from("watch_history").select("tmdb_id,media_type,watched_at")
            .eq("user_id", value: userId).order("watched_at", ascending: false).limit(100).execute().value
        var seen = Set<String>()
        let unique = rows.filter { seen.insert("\($0.media_type)_\($0.tmdb_id)").inserted }.prefix(20)
        return await withTaskGroup(of: (Int, HistoryItem?).self) { g in
            for (i, r) in unique.enumerated() {
                g.addTask {
                    if r.media_type == "movie" {
                        guard let m = try? await TitleRepo.movieBasic(r.tmdb_id) else { return (i, nil) }
                        return (i, HistoryItem(tmdbId: r.tmdb_id, mediaType: "movie", name: m.title, posterPath: m.posterPath ?? m.backdropPath))
                    }
                    guard let s = try? await TitleRepo.showBasic(r.tmdb_id) else { return (i, nil) }
                    return (i, HistoryItem(tmdbId: r.tmdb_id, mediaType: "tv", name: s.name, posterPath: s.posterPath ?? s.backdropPath))
                }
            }
            var out: [(Int, HistoryItem)] = []
            for await (i, h) in g { if let h { out.append((i, h)) } }
            return out.sorted { $0.0 < $1.0 }.map(\.1)
        }
    }

    /// Episodes airing in the next 60 days and in the last 7, from shows the user tracks.
    static func calendar(_ userId: String) async throws -> CalendarData {
        struct R: Decodable { var tmdb_id: Int; var name: String?; var backdrop_path: String? }
        let rows: [R] = try await db.from("tracked_shows").select("tmdb_id,name,backdrop_path,media_type")
            .eq("user_id", value: userId).in("media_type", values: ["tv", "awaiting", "completed"]).execute().value
        let today = Dates.today(), until = shiftDays(60), since = shiftDays(-7)
        var up: [CalendarEntry] = [], past: [CalendarEntry] = []
        // 6 at a time, like the Semaphore on Android.
        for chunk in stride(from: 0, to: rows.count, by: 6).map({ Array(rows[$0..<min($0 + 6, rows.count)]) }) {
            let res = await withTaskGroup(of: (CalendarEntry?, CalendarEntry?).self) { g in
                for row in chunk {
                    g.addTask {
                        guard let d = try? await TitleRepo.showBasic(row.tmdb_id) else { return (nil, nil) }
                        let name = d.name.isEmpty ? (row.name ?? "") : d.name
                        let backdrop = d.backdropPath ?? row.backdrop_path
                        var a: CalendarEntry?, b: CalendarEntry?
                        if let e = d.nextEpisodeToAir, let air = e.airDate, air >= today, air <= until { a = CalendarEntry(tmdbId: row.tmdb_id, showName: name, backdrop: backdrop, episode: e) }
                        if let e = d.lastEpisodeToAir, let air = e.airDate, air >= since, air < today { b = CalendarEntry(tmdbId: row.tmdb_id, showName: name, backdrop: backdrop, episode: e) }
                        return (a, b)
                    }
                }
                var out: [(CalendarEntry?, CalendarEntry?)] = []
                for await r in g { out.append(r) }
                return out
            }
            up += res.compactMap(\.0); past += res.compactMap(\.1)
        }
        return CalendarData(tracked: rows.count,
                            upcoming: up.sorted { ($0.episode.airDate ?? "") < ($1.episode.airDate ?? "") },
                            recent: past.sorted { ($0.episode.airDate ?? "") > ($1.episode.airDate ?? "") })
    }

    static func shiftDays(_ days: Int) -> String {
        Dates.day(Calendar.current.date(byAdding: .day, value: days, to: Date())!)
    }

    /// "Today", "Tomorrow", "Yesterday" or "Friday, Dec 19", like the web calendar.
    static func formatDay(_ iso: String) -> String {
        if iso == Dates.today() { return "Today" }
        if iso == shiftDays(1) { return "Tomorrow" }
        if iso == shiftDays(-1) { return "Yesterday" }
        let p = DateFormatter(); p.locale = Locale(identifier: "en_US_POSIX"); p.dateFormat = "yyyy-MM-dd"
        guard let d = p.date(from: iso) else { return iso }
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US"); f.dateFormat = "EEEE, MMM d"
        return f.string(from: d)
    }

    // MARK: - Notification preferences (public.notification_preferences, same as NotificationSettings.tsx)

    static func notificationPrefs(_ userId: String) async throws -> NotificationPrefs? {
        let rows: [NotificationPrefs] = try await db.from("notification_preferences").select("email_enabled,push_enabled")
            .eq("user_id", value: userId).execute().value
        return rows.first
    }

    static func savePrefs(_ userId: String, email: Bool? = nil, push: Bool? = nil) async throws {
        var row: [String: AnyJSON] = ["user_id": .string(userId), "updated_at": .string(Dates.nowIso())]
        if let email { row["email_enabled"] = .bool(email) }
        if let push { row["push_enabled"] = .bool(push) }
        try await db.from("notification_preferences").upsert(row, onConflict: "user_id").execute()
    }
}
