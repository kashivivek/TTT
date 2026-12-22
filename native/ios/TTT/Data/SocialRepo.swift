import Foundation
import Supabase

/// Emotions after an episode: same labels as EMOTIONS in src/lib/types.ts (stored in watch_history.emotion).
let EMOTIONS: [(label: String, emoji: String)] = [
    ("Happy", "😊"), ("Confusing", "😕"), ("Sad", "😢"), ("Scary", "😱"),
    ("Frustrated", "😤"), ("Shocking", "😲"), ("Exciting", "🤩"), ("Boring", "😴"),
]

/// Community reactions: same ids as REACTIONS in src/components/CommunityTab.tsx.
let REACTIONS: [(id: String, emoji: String)] = [("like", "👍"), ("love", "❤️"), ("funny", "😂"), ("downvote", "👎")]

let MAX_COMMENT = 2000

struct MyReview { var rating: Double; var text: String }

struct Comment: Identifiable, Hashable {
    let id: String
    let userId: String
    let text: String
    let createdAt: String
    let spoiler: Bool
    let author: String
    var counts: [String: Int]
    var mine: String?
}

/// Saved titles shown in the profile sections.
struct SavedTitle: Identifiable, Hashable {
    let tmdbId: Int; let mediaType: String; let name: String; let posterPath: String?
    var rating: Double? = nil; var review: String? = nil
    var id: String { "\(mediaType)_\(tmdbId)" }
}

/// Favourites, ratings, reviews, community comments, episode emotions and watch country.
/// Mirrors FavoriteButton, ReviewEditor, CommunityTab and the dashboard's emotion prompt (and SocialRepo.kt).
enum SocialRepo {
    private static var db: SupabaseClient { Backend.supabase }

    /// Ids are uuids or numbers depending on the table; read either as text.
    private struct FlexId: Decodable, Hashable {
        let value: String
        init(from d: Decoder) throws {
            let c = try d.singleValueContainer()
            if let s = try? c.decode(String.self) { value = s } else { value = String(try c.decode(Int.self)) }
        }
    }

    // MARK: Favourites (user_favorites)

    private struct TitleKey: Codable { let user_id: String; let tmdb_id: Int; let media_type: String }

    static func isFavourite(_ userId: String, _ tmdbId: Int, _ type: String) async throws -> Bool {
        struct R: Decodable { var tmdb_id: Int }
        let rows: [R] = try await db.from("user_favorites").select("tmdb_id")
            .eq("user_id", value: userId).eq("tmdb_id", value: tmdbId).eq("media_type", value: type).limit(1).execute().value
        return !rows.isEmpty
    }

    static func setFavourite(_ userId: String, _ tmdbId: Int, _ type: String, on: Bool) async throws {
        if on { try await db.from("user_favorites").insert(TitleKey(user_id: userId, tmdb_id: tmdbId, media_type: type)).execute() }
        else { try await db.from("user_favorites").delete().eq("user_id", value: userId).eq("tmdb_id", value: tmdbId).eq("media_type", value: type).execute() }
    }

    // MARK: Rating + review (user_ratings; rating_value is text, 0.5 steps out of 5)

    private struct RatingRow: Decodable {
        var id: FlexId?; var tmdb_id: Int?; var media_type: String?; var rating_value: String?; var review_text: String?
    }

    private struct RatingWrite: Encodable {
        let user_id: String; let tmdb_id: Int; let media_type: String; let rating_value: String?; let review_text: String?
        // Send nulls explicitly so clearing a field clears it in the row (like the web payload).
        func encode(to e: Encoder) throws {
            var c = e.container(keyedBy: CodingKeys.self)
            try c.encode(user_id, forKey: .user_id); try c.encode(tmdb_id, forKey: .tmdb_id); try c.encode(media_type, forKey: .media_type)
            try c.encode(rating_value, forKey: .rating_value); try c.encode(review_text, forKey: .review_text)
        }
        enum CodingKeys: String, CodingKey { case user_id, tmdb_id, media_type, rating_value, review_text }
    }

    static func myReview(_ userId: String, _ tmdbId: Int, _ type: String) async throws -> MyReview? {
        let rows: [RatingRow] = try await db.from("user_ratings").select("id,rating_value,review_text")
            .eq("user_id", value: userId).eq("tmdb_id", value: tmdbId).eq("media_type", value: type).limit(1).execute().value
        return rows.first.map { MyReview(rating: Double($0.rating_value ?? "") ?? 0, text: $0.review_text ?? "") }
    }

    /// "4" or "3.5", like String(rating) on the web.
    private static func ratingText(_ r: Double) -> String { r.truncatingRemainder(dividingBy: 1) == 0 ? String(Int(r)) : String(r) }

    static func saveReview(_ userId: String, _ tmdbId: Int, _ type: String, rating: Double, text: String) async throws {
        let clean = text.trimmingCharacters(in: .whitespacesAndNewlines)
        let payload = RatingWrite(user_id: userId, tmdb_id: tmdbId, media_type: type,
                                  rating_value: rating > 0 ? ratingText(rating) : nil, review_text: clean.isEmpty ? nil : clean)
        let existing: [RatingRow] = try await db.from("user_ratings").select("id")
            .eq("user_id", value: userId).eq("tmdb_id", value: tmdbId).eq("media_type", value: type).limit(1).execute().value
        if let id = existing.first?.id?.value {
            try await db.from("user_ratings").update(payload).eq("id", value: id).execute()
        } else if payload.rating_value != nil || payload.review_text != nil {
            try await db.from("user_ratings").insert(payload).execute()
        }
    }

    // MARK: Community comments (user_comments, comment_reactions, comment_reports, profiles)

    static func comments(_ tmdbId: Int, _ type: String, userId: String) async throws -> [Comment] {
        struct C: Decodable { var id: FlexId; var user_id: String; var comment_text: String?; var created_at: String?; var is_spoiler: Bool? }
        struct P: Decodable { var id: String; var display_name: String? }
        struct Rx: Decodable { var comment_id: String; var user_id: String; var reaction: String }
        let rows: [C] = try await db.from("user_comments").select()
            .eq("tmdb_id", value: tmdbId).eq("media_type", value: type)
            .not("comment_text", operator: .like, value: "__TTT_REVIEW__:%")
            .order("created_at", ascending: false).limit(30).execute().value
        if rows.isEmpty { return [] }
        let ids = rows.map(\.id.value)
        async let profiles: [P] = db.from("profiles").select("id,display_name").in("id", values: Array(Set(rows.map(\.user_id)))).execute().value
        async let reactions: [Rx] = db.from("comment_reactions").select("comment_id,user_id,reaction").in("comment_id", values: ids).execute().value
        let names = Dictionary(try await profiles.compactMap { p in p.display_name.flatMap { $0.isEmpty ? nil : (p.id, $0) } }, uniquingKeysWith: { a, _ in a })
        let rx = try await reactions
        return rows.map { c in
            let mine = rx.filter { $0.comment_id == c.id.value }
            return Comment(id: c.id.value, userId: c.user_id, text: c.comment_text ?? "", createdAt: c.created_at ?? "",
                           spoiler: c.is_spoiler == true, author: names[c.user_id] ?? "Anonymous viewer",
                           counts: Dictionary(grouping: mine, by: \.reaction).mapValues(\.count),
                           mine: mine.first { $0.user_id == userId }?.reaction)
        }
    }

    static func postComment(_ userId: String, _ tmdbId: Int, _ type: String, text: String, spoiler: Bool) async throws {
        struct W: Encodable { let user_id: String; let tmdb_id: Int; let media_type: String; let comment_text: String; let is_spoiler: Bool }
        let clean = String(text.trimmingCharacters(in: .whitespacesAndNewlines).prefix(MAX_COMMENT))
        try await db.from("user_comments").insert(W(user_id: userId, tmdb_id: tmdbId, media_type: type, comment_text: clean, is_spoiler: spoiler)).execute()
    }

    static func react(_ userId: String, commentId: String, reaction: String?) async throws {
        struct W: Encodable { let comment_id: String; let user_id: String; let reaction: String }
        if let reaction {
            try await db.from("comment_reactions").upsert(W(comment_id: commentId, user_id: userId, reaction: reaction), onConflict: "comment_id,user_id").execute()
        } else {
            try await db.from("comment_reactions").delete().eq("comment_id", value: commentId).eq("user_id", value: userId).execute()
        }
    }

    static func deleteComment(_ userId: String, commentId: String) async throws {
        try await db.from("user_comments").delete().eq("id", value: commentId).eq("user_id", value: userId).execute()
    }

    static func report(_ userId: String, commentId: String, reason: String) async throws {
        struct W: Encodable { let comment_id: String; let user_id: String; let reason: String }
        try await db.from("comment_reports").upsert(W(comment_id: commentId, user_id: userId, reason: String(reason.prefix(500))), onConflict: "comment_id,user_id").execute()
    }

    /// The name other viewers see. Empty means the user must pick one before posting (like the web).
    static func publicName(_ userId: String) async throws -> String {
        struct P: Decodable { var display_name: String? }
        let rows: [P] = try await db.from("profiles").select("display_name").eq("id", value: userId).execute().value
        if let n = rows.first?.display_name, !n.isEmpty { return n }
        return db.auth.currentUser?.userMetadata["display_name"]?.stringValue ?? ""
    }

    static func savePublicName(_ userId: String, _ name: String) async throws {
        struct W: Encodable { let id: String; let display_name: String; let updated_at: String }
        let clean = String(name.trimmingCharacters(in: .whitespaces).prefix(40))
        try await db.from("profiles").upsert(W(id: userId, display_name: clean, updated_at: Dates.nowIso())).execute()
        try await db.auth.update(user: UserAttributes(data: ["display_name": .string(clean)]))
    }

    // MARK: Episode emotion (watch_history.emotion) and the 1-week snooze in user metadata

    static func shouldAskEmotion() -> Bool {
        guard let until = db.auth.currentUser?.userMetadata["snooze_feedback_until"]?.stringValue, let d = Dates.parse(until) else { return true }
        return d < Date()
    }

    static func setEmotion(_ userId: String, _ tmdbId: Int, season: Int, episode: Int, emotion: String) async throws {
        try await db.from("watch_history").update(["emotion": emotion])
            .eq("user_id", value: userId).eq("tmdb_id", value: tmdbId).eq("season_number", value: season).eq("episode_number", value: episode)
            .execute()
    }

    static func snoozeEmotion() async throws {
        let until = ISO8601DateFormatter().string(from: Date().addingTimeInterval(7 * 86400))
        try await db.auth.update(user: UserAttributes(data: ["snooze_feedback_until": .string(until)]))
    }

    // MARK: Watch country (user_preferences.watch_country)

    static func saveCountry(_ userId: String, _ country: String) async throws {
        try await db.from("user_preferences").upsert(["user_id": userId, "watch_country": country, "updated_at": Dates.nowIso()], onConflict: "user_id").execute()
    }

    // MARK: Profile sections

    static func favourites(_ userId: String) async throws -> [SavedTitle] {
        let rows: [TitleKey] = try await db.from("user_favorites").select("user_id,tmdb_id,media_type").eq("user_id", value: userId).execute().value
        return await enrich(rows.map { ($0.tmdb_id, $0.media_type) }) { id, type, name, poster in SavedTitle(tmdbId: id, mediaType: type, name: name, posterPath: poster) }
    }

    static func reviews(_ userId: String) async throws -> [SavedTitle] {
        let rows: [RatingRow] = try await db.from("user_ratings").select("tmdb_id,media_type,rating_value,review_text,created_at")
            .eq("user_id", value: userId).order("created_at", ascending: false).limit(20).execute().value
        let byKey = Dictionary(rows.map { ("\($0.media_type ?? "")_\($0.tmdb_id ?? 0)", $0) }, uniquingKeysWith: { a, _ in a })
        return await enrich(rows.compactMap { r in r.tmdb_id.map { ($0, r.media_type ?? "") } }) { id, type, name, poster in
            let r = byKey["\(type)_\(id)"]
            return SavedTitle(tmdbId: id, mediaType: type, name: name, posterPath: poster, rating: Double(r?.rating_value ?? ""), review: r?.review_text)
        }
    }

    private static func enrich(_ keys: [(Int, String)], make: @escaping @Sendable (Int, String, String, String?) -> SavedTitle) async -> [SavedTitle] {
        var seen = Set<String>()
        let unique = keys.filter { seen.insert("\($0.1)_\($0.0)").inserted }
        return await withTaskGroup(of: (Int, SavedTitle?).self) { g in
            for (i, (id, type)) in unique.enumerated() {
                g.addTask {
                    if type == "movie" { return (i, (try? await TitleRepo.movieBasic(id)).map { make(id, "movie", $0.title, $0.posterPath) }) }
                    return (i, (try? await TitleRepo.showBasic(id)).map { make(id, "tv", $0.name, $0.posterPath) })
                }
            }
            var out: [(Int, SavedTitle)] = []
            for await (i, t) in g { if let t { out.append((i, t)) } }
            return out.sorted { $0.0 < $1.0 }.map(\.1)
        }
    }
}
