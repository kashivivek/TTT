import Foundation

/// Row of public.tracked_shows (see src/lib/progress.ts for what media_type means).
struct TrackedShow: Codable, Identifiable, Hashable {
    let tmdbId: Int
    let name: String
    let mediaType: String
    var backdropPath: String?
    var season: Int?
    var episode: Int?
    var episodeTitle: String?
    var updatedAt: String?

    var id: Int { tmdbId }

    enum CodingKeys: String, CodingKey {
        case tmdbId = "tmdb_id", name, mediaType = "media_type", backdropPath = "backdrop_path"
        case season = "current_season", episode = "current_episode", episodeTitle = "episode_title", updatedAt = "updated_at"
    }

    var isMovie: Bool { mediaType == "movie" || mediaType == "completed_movie" }

    /// Same wording rules as the web dashboard.
    var subtitle: String {
        switch mediaType {
        case "tv":
            let t = (episodeTitle ?? "").isEmpty ? "" : " · \(episodeTitle!)"
            return "S\(season ?? 1) E\(episode ?? 1)\(t)"
        case "awaiting":
            if let title = episodeTitle, title.hasPrefix("Airs: "), title.count >= 16 {
                let date = String(title.dropFirst(6).prefix(10))
                if date.range(of: #"^\d{4}-\d{2}-\d{2}$"#, options: .regularExpression) != nil { return "New episode \(date)" }
            }
            return "Waiting for new episodes"
        case "completed": return "Finished"
        case "movie": return "Movie"
        default: return ""
        }
    }
}

struct TmdbItem: Codable, Identifiable, Hashable {
    let id: Int
    var name: String?
    var title: String?
    var posterPath: String?
    var backdropPath: String?
    var mediaType: String?
    var firstAirDate: String?
    var releaseDate: String?
    var overview: String?

    enum CodingKeys: String, CodingKey {
        case id, name, title, overview, posterPath = "poster_path", backdropPath = "backdrop_path", mediaType = "media_type"
        case firstAirDate = "first_air_date", releaseDate = "release_date"
    }

    var displayName: String { name ?? title ?? "" }
    var year: String { String((firstAirDate ?? releaseDate ?? "").prefix(4)) }
    var isTitle: Bool { mediaType == "tv" || mediaType == "movie" }
}

struct TmdbPage: Codable { var results: [TmdbItem] = [] }

struct Genre: Codable, Hashable { let id: Int; let name: String }

struct CastMember: Codable, Identifiable, Hashable {
    let id: Int
    let name: String
    var character: String?
    var profilePath: String?
    enum CodingKeys: String, CodingKey { case id, name, character, profilePath = "profile_path" }
}

struct Credits: Codable, Hashable { var cast: [CastMember] = [] }

struct SeasonSummary: Codable, Hashable {
    let number: Int
    var episodeCount: Int = 0
    var name: String = ""
    var airDate: String?
    enum CodingKeys: String, CodingKey { case number = "season_number", episodeCount = "episode_count", name, airDate = "air_date" }

    init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        number = try c.decode(Int.self, forKey: .number)
        episodeCount = try c.decodeIfPresent(Int.self, forKey: .episodeCount) ?? 0
        name = try c.decodeIfPresent(String.self, forKey: .name) ?? ""
        airDate = try c.decodeIfPresent(String.self, forKey: .airDate)
    }
}

/// TMDB next_episode_to_air / last_episode_to_air.
struct EpisodeRef: Codable, Hashable {
    var season: Int = 0
    var episode: Int = 0
    var name: String = ""
    var airDate: String?
    enum CodingKeys: String, CodingKey { case season = "season_number", episode = "episode_number", name, airDate = "air_date" }

    init(season: Int, episode: Int, name: String, airDate: String?) {
        self.season = season; self.episode = episode; self.name = name; self.airDate = airDate
    }

    init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        season = try c.decodeIfPresent(Int.self, forKey: .season) ?? 0
        episode = try c.decodeIfPresent(Int.self, forKey: .episode) ?? 0
        name = try c.decodeIfPresent(String.self, forKey: .name) ?? ""
        airDate = try c.decodeIfPresent(String.self, forKey: .airDate)
    }
}

struct ShowDetails: Codable, Hashable {
    let id: Int
    let name: String
    var overview: String?
    var status: String?
    var firstAirDate: String?
    var backdropPath: String?
    var posterPath: String?
    var genres: [Genre]?
    var seasons: [SeasonSummary]?
    var credits: Credits?
    var nextEpisodeToAir: EpisodeRef?
    var lastEpisodeToAir: EpisodeRef?

    enum CodingKeys: String, CodingKey {
        case id, name, overview, status, genres, seasons, credits
        case firstAirDate = "first_air_date", backdropPath = "backdrop_path", posterPath = "poster_path"
        case nextEpisodeToAir = "next_episode_to_air", lastEpisodeToAir = "last_episode_to_air"
    }

    /// Real seasons, without "Specials" (season 0).
    var mainSeasons: [SeasonSummary] { (seasons ?? []).filter { $0.number > 0 } }
}

struct MovieDetails: Codable, Hashable {
    let id: Int
    let title: String
    var overview: String?
    var status: String?
    var releaseDate: String?
    var runtime: Int?
    var backdropPath: String?
    var posterPath: String?
    var genres: [Genre]?
    var credits: Credits?

    enum CodingKeys: String, CodingKey {
        case id, title, overview, status, runtime, genres, credits
        case releaseDate = "release_date", backdropPath = "backdrop_path", posterPath = "poster_path"
    }
}

struct Episode: Codable, Hashable, Identifiable {
    let number: Int
    var name: String?
    var airDate: String?
    var overview: String?
    var runtime: Int?
    var id: Int { number }
    var title: String { (name ?? "").isEmpty ? "Episode \(number)" : name! }
    enum CodingKeys: String, CodingKey { case number = "episode_number", name, airDate = "air_date", overview, runtime }
}

struct SeasonDetails: Codable { var episodes: [Episode] = [] }

struct Provider: Codable, Hashable, Identifiable {
    let id: Int
    let name: String
    var logoPath: String?
    enum CodingKeys: String, CodingKey { case id = "provider_id", name = "provider_name", logoPath = "logo_path" }
}

struct RegionProviders: Codable, Hashable {
    var link: String?
    var flatrate: [Provider]?
    var rent: [Provider]?
    var buy: [Provider]?
}

struct ProvidersResponse: Codable { var results: [String: RegionProviders] = [:] }

/// Season and episode numbers of one episode.
struct EpKey: Hashable, Comparable {
    let season: Int
    let episode: Int
    static func < (a: EpKey, b: EpKey) -> Bool { (a.season, a.episode) < (b.season, b.episode) }
}
