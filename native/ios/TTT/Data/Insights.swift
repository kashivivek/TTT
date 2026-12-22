import Foundation
import Supabase

/// Same badges, in the same order, as BADGES in src/lib/badges.ts (and Insights.kt). Names are stored in user_badges.badge_name.
struct BadgeStats { let episodes: Int; let movies: Int; let completedShows: Int; let longestStreak: Int; let reviews: Int; let comments: Int }

struct BadgeDef { let name: String; let emoji: String; let description: String; let earned: (BadgeStats) -> Bool }

let BADGES: [BadgeDef] = [
    BadgeDef(name: "First Episode", emoji: "🎬", description: "Watch your first episode") { $0.episodes >= 1 },
    BadgeDef(name: "Binge Starter", emoji: "📺", description: "Watch 100 episodes") { $0.episodes >= 100 },
    BadgeDef(name: "Couch Commander", emoji: "🛋️", description: "Watch 500 episodes") { $0.episodes >= 500 },
    BadgeDef(name: "Screen Legend", emoji: "🏆", description: "Watch 1,000 episodes") { $0.episodes >= 1000 },
    BadgeDef(name: "Movie Buff", emoji: "🍿", description: "Watch 10 movies") { $0.movies >= 10 },
    BadgeDef(name: "Cinephile", emoji: "🎥", description: "Watch 50 movies") { $0.movies >= 50 },
    BadgeDef(name: "Finisher", emoji: "✅", description: "Complete 5 shows") { $0.completedShows >= 5 },
    BadgeDef(name: "On a Roll", emoji: "🔥", description: "Watch something 7 days in a row") { $0.longestStreak >= 7 },
    BadgeDef(name: "Unstoppable", emoji: "⚡", description: "Watch something 30 days in a row") { $0.longestStreak >= 30 },
    BadgeDef(name: "Critic", emoji: "✍️", description: "Rate or review 5 titles") { $0.reviews >= 5 },
    BadgeDef(name: "Conversation Starter", emoji: "💬", description: "Post your first community comment") { $0.comments >= 1 },
]

/// Imported TV Time badges are not in the list: they get a medal, like badgeMeta() on the web.
func badgeEmoji(_ name: String) -> String { BADGES.first { $0.name == name }?.emoji ?? "🏅" }

struct EarnedBadge: Hashable { let name: String; let earnedAt: String }
struct Streak { let current: Int; let longest: Int }
struct Recap { let year: Int; let episodes: Int; let movies: Int; let hours: Int; let topShows: [String] }
struct InsightsData { let streak: Streak; let recap: Recap; let badges: [EarnedBadge] }

/// Port of ProfileInsights.tsx: streak, "your year so far", and awarding newly earned badges.
enum Insights {
    private static var db: SupabaseClient { Backend.supabase }

    /// Current and longest run of consecutive local days with at least one watch (computeStreaks).
    static func streaks(_ timestamps: [String], calendar: Calendar = .current, now: Date = Date()) -> Streak {
        let days = Set(timestamps.compactMap { Dates.parse($0).map { calendar.startOfDay(for: $0) } })
        if days.isEmpty { return Streak(current: 0, longest: 0) }
        let sorted = days.sorted()
        var longest = 1, run = 1
        for i in sorted.indices.dropFirst() {
            run = calendar.date(byAdding: .day, value: 1, to: sorted[i - 1]) == sorted[i] ? run + 1 : 1
            longest = max(longest, run)
        }
        var cursor = calendar.startOfDay(for: now)
        if !days.contains(cursor) { cursor = calendar.date(byAdding: .day, value: -1, to: cursor)! }
        var current = 0
        while days.contains(cursor) { current += 1; cursor = calendar.date(byAdding: .day, value: -1, to: cursor)! }
        return Streak(current: current, longest: longest)
    }

    static func load(_ userId: String) async throws -> InsightsData {
        struct H: Decodable { var tmdb_id: Int; var media_type: String?; var watched_at: String? }
        let cal = Calendar.current
        let year = cal.component(.year, from: Date())
        let yearStart = cal.date(from: DateComponents(year: year, month: 1, day: 1))!
        let since = min(yearStart, Date().addingTimeInterval(-400 * 86400))
        let sinceIso = ISO8601DateFormatter().string(from: since)

        var rows: [H] = []
        for page in 0..<20 {
            let batch: [H] = try await db.from("watch_history").select("tmdb_id,media_type,watched_at")
                .eq("user_id", value: userId).gte("watched_at", value: sinceIso)
                .order("watched_at", ascending: false).range(from: page * 1000, to: page * 1000 + 999).execute().value
            rows += batch
            if batch.count < 1000 { break }
        }

        let streak = streaks(rows.compactMap(\.watched_at))
        let thisYear = rows.filter { r in r.watched_at.flatMap(Dates.parse).map { cal.component(.year, from: $0) == year } ?? false }
        let eps = thisYear.filter { $0.media_type == "tv" }
        let movies = thisYear.filter { $0.media_type == "movie" }.count
        let perShow = Dictionary(grouping: eps, by: \.tmdb_id).mapValues(\.count)
        let topIds = perShow.sorted { $0.value > $1.value }.prefix(3).map(\.key)
        var top: [String] = []
        for id in topIds { if let n = try? await TitleRepo.showBasic(id).name { top.append(n) } }
        let hours = Int((Double(eps.count * 45 + movies * 120) / 60).rounded())
        let recap = Recap(year: year, episodes: eps.count, movies: movies, hours: hours, topShows: top)
        let badges = try await awardBadges(userId, longestStreak: streak.longest)
        return InsightsData(streak: streak, recap: recap, badges: badges)
    }

    static func earned(_ userId: String) async throws -> [EarnedBadge] {
        struct B: Decodable { var badge_name: String; var earned_at: String? }
        let rows: [B] = try await db.from("user_badges").select("badge_name,earned_at").eq("user_id", value: userId)
            .order("earned_at", ascending: false).execute().value
        return rows.map { EarnedBadge(name: $0.badge_name, earnedAt: $0.earned_at ?? "") }
    }

    /// Inserts badges the user has earned but not yet received; returns all earned badges, newest first.
    private static func awardBadges(_ userId: String, longestStreak: Int) async throws -> [EarnedBadge] {
        async let tv = ProfileRepo.count("watch_history", userId, mediaType: "tv")
        async let mv = ProfileRepo.count("watch_history", userId, mediaType: "movie")
        async let done = ProfileRepo.count("tracked_shows", userId, mediaType: "completed")
        async let rev = ProfileRepo.count("user_ratings", userId)
        async let com = ProfileRepo.count("user_comments", userId)
        async let have = earned(userId)
        let stats = BadgeStats(episodes: try await tv, movies: try await mv, completedShows: try await done,
                               longestStreak: longestStreak, reviews: try await rev, comments: try await com)
        let existing = try await have
        let names = Set(existing.map(\.name))
        let fresh = BADGES.filter { $0.earned(stats) && !names.contains($0.name) }
        if fresh.isEmpty { return existing }
        struct W: Encodable { let user_id: String; let badge_name: String; let earned_at: String }
        let at = Dates.nowIso()
        do {
            try await db.from("user_badges").insert(fresh.map { W(user_id: userId, badge_name: $0.name, earned_at: at) }).execute()
            return fresh.reversed().map { EarnedBadge(name: $0.name, earnedAt: at) } + existing
        } catch { return existing }
    }

    /// Public share link, same query as recapQuery() in src/lib/recap.ts (rendered by /share/recap).
    static func recapURL(name: String, recap: Recap, longestStreak: Int) -> URL {
        var c = URLComponents(string: Config.siteURL + "/share/recap")!
        c.queryItems = [
            .init(name: "name", value: String(name.prefix(30))), .init(name: "year", value: String(recap.year)),
            .init(name: "eps", value: String(recap.episodes)), .init(name: "movies", value: String(recap.movies)),
            .init(name: "hours", value: String(recap.hours)), .init(name: "streak", value: String(longestStreak)),
            .init(name: "top", value: String(recap.topShows.joined(separator: "|").prefix(120))),
        ]
        return c.url!
    }

    static func recapText(_ r: Recap) -> String { "My \(r.year) in TV: \(r.episodes) episodes, \(r.movies) movies, \(r.hours) hours 📺" }
}
