import Foundation
import Supabase

/// What tracked_shows.current_* should say. Swift port of src/lib/progress.ts (and Progress.kt): keep in step.
struct TrackState { let mediaType: String; let season: Int; let episode: Int; let title: String }

enum Progress {
    static let waitingTitle = "Waiting for new episodes"

    static func isAired(_ ep: Episode, today: String = Dates.today()) -> Bool {
        guard let d = ep.airDate, !d.isEmpty else { return false }
        return d <= today
    }

    private static func isEnded(_ status: String?) -> Bool { status == "Ended" || status == "Canceled" }

    /// The episode after season/episode, or why there is none (same rules as resolveNextAfter on the web).
    static func resolveNextAfter(_ tmdbId: Int, season: Int, episode: Int) async throws -> TrackState {
        let today = Dates.today()
        var next: (Int, Episode)?
        if let eps = try? await TitleRepo.season(tmdbId, season).episodes, let ep = eps.first(where: { $0.number == episode + 1 }) {
            next = (season, ep)
        }
        var details: ShowDetails?
        if next == nil {
            let d = try await TitleRepo.showBasic(tmdbId)
            details = d
            if let ns = (d.seasons ?? []).filter({ $0.number > season }).min(by: { $0.number < $1.number }),
               let first = try? await TitleRepo.season(tmdbId, ns.number).episodes.first {
                next = (ns.number, first)
            }
        }
        if let (s, ep) = next {
            if let air = ep.airDate, !air.isEmpty {
                return air <= today ? TrackState(mediaType: "tv", season: s, episode: ep.number, title: ep.title)
                    : TrackState(mediaType: "awaiting", season: s, episode: ep.number, title: "Airs: \(air) - \(ep.title)")
            }
            return TrackState(mediaType: "awaiting", season: season, episode: episode, title: waitingTitle)
        }
        let d: ShowDetails
        if let details { d = details } else { d = try await TitleRepo.showBasic(tmdbId) }
        return isEnded(d.status) ? TrackState(mediaType: "completed", season: season, episode: episode, title: "Completed")
            : TrackState(mediaType: "awaiting", season: season, episode: episode, title: waitingTitle)
    }
}

/// Show and movie pages: TMDB details plus the user's own rows (watch_history, tracked_shows).
/// Writes mirror ShowDetailsClient.tsx / MovieDetailsClient.tsx (and TitleRepo.kt).
enum TitleRepo {
    private static var db: SupabaseClient { Backend.supabase }

    static func show(_ id: Int) async throws -> ShowDetails { try await Backend.tmdb("/tv/\(id)?append_to_response=credits") }
    static func showBasic(_ id: Int) async throws -> ShowDetails { try await Backend.tmdb("/tv/\(id)") }
    static func movie(_ id: Int) async throws -> MovieDetails { try await Backend.tmdb("/movie/\(id)?append_to_response=credits") }
    static func movieBasic(_ id: Int) async throws -> MovieDetails { try await Backend.tmdb("/movie/\(id)") }
    static func season(_ id: Int, _ season: Int) async throws -> SeasonDetails { try await Backend.tmdb("/tv/\(id)/season/\(season)") }
    static func providers(_ type: String, _ id: Int) async throws -> ProvidersResponse { try await Backend.tmdb("/\(type)/\(id)/watch/providers") }

    /// Exact title pages on streaming services (/api/watch-links), keyed like Streaming service keys.
    static func watchLinks(_ type: String, _ id: Int) async -> [String: String] {
        struct R: Decodable { var links: [String: String]? }
        return (try? await Backend.api("/api/watch-links?type=\(type)&id=\(id)", as: R.self).links) ?? [:]
    }

    static func preferredCountry(_ userId: String) async -> String? {
        struct R: Decodable { var watch_country: String? }
        let rows: [R]? = try? await db.from("user_preferences").select("watch_country").eq("user_id", value: userId).execute().value
        return rows?.first?.watch_country
    }

    // MARK: - The user's rows

    static func trackedRow(_ userId: String, _ tmdbId: Int) async throws -> TrackedShow? {
        let rows: [TrackedShow] = try await db.from("tracked_shows")
            .select("tmdb_id,name,media_type,backdrop_path,current_season,current_episode,episode_title,updated_at")
            .eq("user_id", value: userId).eq("tmdb_id", value: tmdbId).execute().value
        return rows.first
    }

    static func watchedEpisodes(_ userId: String, _ tmdbId: Int) async throws -> Set<EpKey> {
        struct R: Decodable { var season_number: Int?; var episode_number: Int? }
        let rows: [R] = try await db.from("watch_history").select("season_number,episode_number")
            .eq("user_id", value: userId).eq("tmdb_id", value: tmdbId).execute().value
        return Set(rows.compactMap { r in r.season_number.flatMap { s in r.episode_number.map { EpKey(season: s, episode: $0) } } })
    }

    private struct EpisodeWrite: Encodable {
        let user_id: String; let tmdb_id: Int; let media_type: String; let season_number: Int; let episode_number: Int; let watched_at: String
    }

    static func markEpisodes(_ userId: String, _ tmdbId: Int, season: Int, episodes: [Int]) async throws {
        guard !episodes.isEmpty else { return }
        let at = Dates.nowIso()
        try await db.from("watch_history")
            .upsert(episodes.map { EpisodeWrite(user_id: userId, tmdb_id: tmdbId, media_type: "tv", season_number: season, episode_number: $0, watched_at: at) },
                    onConflict: "user_id,tmdb_id,season_number,episode_number")
            .execute()
    }

    static func unmarkEpisodes(_ userId: String, _ tmdbId: Int, season: Int, episodes: [Int]) async throws {
        guard !episodes.isEmpty else { return }
        try await db.from("watch_history").delete()
            .eq("user_id", value: userId).eq("tmdb_id", value: tmdbId).eq("season_number", value: season)
            .in("episode_number", values: episodes)
            .execute()
    }

    private struct TrackedWrite: Encodable {
        let user_id: String; let tmdb_id: Int; let name: String; let backdrop_path: String?; let media_type: String
        let current_season: Int; let current_episode: Int; let episode_title: String; let updated_at: String
    }

    /// Recompute "what's next" from the watched set and save it (syncShowPointer on the web).
    @discardableResult
    static func syncShowPointer(_ userId: String, show: ShowDetails, watched: Set<EpKey>) async throws -> TrackState {
        let firstSeason = show.mainSeasons.map(\.number).min() ?? 1
        let state: TrackState
        if let latest = watched.max() { state = try await Progress.resolveNextAfter(show.id, season: latest.season, episode: latest.episode) }
        else { state = try await Progress.resolveNextAfter(show.id, season: firstSeason, episode: 0) }
        try await db.from("tracked_shows").upsert(
            TrackedWrite(user_id: userId, tmdb_id: show.id, name: show.name, backdrop_path: show.backdropPath, media_type: state.mediaType,
                         current_season: state.season, current_episode: state.episode, episode_title: state.title, updated_at: Dates.nowIso()),
            onConflict: "user_id,tmdb_id"
        ).execute()
        return state
    }

    static func untrack(_ userId: String, _ tmdbId: Int) async throws {
        try await db.from("tracked_shows").delete().eq("user_id", value: userId).eq("tmdb_id", value: tmdbId).execute()
    }

    // MARK: - Movies

    static func movieWatched(_ userId: String, _ tmdbId: Int) async throws -> Bool {
        struct R: Decodable { var tmdb_id: Int }
        let rows: [R] = try await db.from("watch_history").select("tmdb_id")
            .eq("user_id", value: userId).eq("tmdb_id", value: tmdbId).eq("media_type", value: "movie").execute().value
        return !rows.isEmpty
    }

    static func trackMovie(_ userId: String, _ movie: MovieDetails, watched: Bool) async throws {
        try await db.from("tracked_shows").upsert(
            TrackedWrite(user_id: userId, tmdb_id: movie.id, name: movie.title, backdrop_path: movie.backdropPath,
                         media_type: watched ? "completed_movie" : "movie", current_season: 0, current_episode: 0, episode_title: "", updated_at: Dates.nowIso()),
            onConflict: "user_id,tmdb_id"
        ).execute()
    }

    static func setMovieWatched(_ userId: String, _ movie: MovieDetails, watched: Bool, tracked: Bool) async throws {
        struct MovieWrite: Encodable { let user_id: String; let tmdb_id: Int; let media_type: String; let watched_at: String }
        struct TypeUpdate: Encodable { let media_type: String; let updated_at: String }
        if watched {
            try await db.from("watch_history").insert(MovieWrite(user_id: userId, tmdb_id: movie.id, media_type: "movie", watched_at: Dates.nowIso())).execute()
            try await trackMovie(userId, movie, watched: true)
        } else {
            try await db.from("watch_history").delete().eq("user_id", value: userId).eq("tmdb_id", value: movie.id).eq("media_type", value: "movie").execute()
            if tracked {
                try await db.from("tracked_shows").update(TypeUpdate(media_type: "movie", updated_at: Dates.nowIso()))
                    .eq("user_id", value: userId).eq("tmdb_id", value: movie.id).execute()
            }
        }
    }
}

/// Search and Explore (AI suggestions run on the server, like the website).
enum ExploreRepo {
    static func search(_ query: String) async throws -> [TmdbItem] {
        let q = query.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? query
        let page: TmdbPage = try await Backend.tmdb("/search/multi?query=\(q)")
        return page.results.filter(\.isTitle)
    }

    static func trending() async throws -> [TmdbItem] {
        let page: TmdbPage = try await Backend.tmdb("/trending/all/week")
        return page.results.filter(\.isTitle)
    }

    /// POST /api/groq-suggestions. Throws APIError(429) when the user hits the daily limit.
    static func suggest(_ query: String) async throws -> [TmdbItem] {
        struct Body: Encodable { let query: String }
        struct R: Decodable { var suggestions: [TmdbItem]? }
        let r: R = try await Backend.apiPost("/api/groq-suggestions", body: Body(query: query))
        return (r.suggestions ?? []).filter(\.isTitle)
    }

    /// "Suggest me something": same prompt and filtering as handleSuggestMe on the web.
    static func suggestForMe(_ userId: String) async throws -> [TmdbItem] {
        struct R: Decodable { var tmdb_id: Int; var media_type: String? }
        let db = Backend.supabase
        let recent: [R] = try await db.from("watch_history").select("tmdb_id,media_type").eq("user_id", value: userId)
            .order("watched_at", ascending: false).limit(50).execute().value
        let tracked: [R] = try await db.from("tracked_shows").select("tmdb_id").eq("user_id", value: userId).execute().value
        let exclude = Set(recent.map(\.tmdb_id) + tracked.map(\.tmdb_id))
        var seen = Set<Int>()
        let recentIds = recent.filter { seen.insert($0.tmdb_id).inserted }.prefix(24)
        let titles = await withTaskGroup(of: (Int, String?).self) { group -> [String] in
            for (i, r) in recentIds.enumerated() {
                group.addTask {
                    let t = r.media_type == "movie" ? try? await TitleRepo.movieBasic(r.tmdb_id).title : try? await TitleRepo.showBasic(r.tmdb_id).name
                    return (i, t)
                }
            }
            var out: [(Int, String)] = []
            for await (i, t) in group { if let t { out.append((i, t)) } }
            return out.sorted { $0.0 < $1.0 }.map(\.1)
        }.prefix(12)
        let prompt = "Suggest up to 12 movies or TV shows for this user based on their recent watch history. " +
            "Do NOT recommend anything the user has already watched or is tracking. Recent watches:\n" +
            titles.joined(separator: "\n") + "\nReturn only a JSON array of title strings."
        return try await suggest(prompt).filter { !exclude.contains($0.id) }
    }
}
