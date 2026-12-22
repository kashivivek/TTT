import Foundation
import SwiftUI

/// One show or movie page. Writes go to the same tables, in the same way, as the website (TitleViewModel.kt).
@MainActor
final class TitleModel: ObservableObject {
    struct EarlierPrompt: Identifiable { let season: Int; let episode: Int; let earlier: [Int]; var id: String { "\(season)-\(episode)" } }
    struct EmotionPrompt: Identifiable { let season: Int; let episode: Int; var id: String { "\(season)-\(episode)" } }

    let userId: String, type: String, tmdbId: Int
    var onChanged: () async -> Void = {}

    @Published var loading = true
    @Published var error: String?
    @Published var show: ShowDetails?
    @Published var movie: MovieDetails?
    @Published var tracked = false
    @Published var nextUp: EpKey?
    @Published var nextUpTitle: String?
    @Published var watched: Set<EpKey> = []
    @Published var movieWatched = false
    @Published var episodes: [Int: [Episode]] = [:]
    @Published var expandedSeason: Int?
    @Published var allProviders: [String: RegionProviders] = [:]
    @Published var country: String?
    @Published var links: [String: String] = [:]
    @Published var busy = false
    @Published var earlierPrompt: EarlierPrompt?
    @Published var emotionPrompt: EmotionPrompt?
    @Published var message: String?
    @Published var favourite = false
    @Published var rating: Double = 0
    @Published var review = ""
    @Published var reviewSaved = false
    @Published var comments: [Comment]?
    @Published var publicName: String?

    init(userId: String, type: String, tmdbId: Int) { self.userId = userId; self.type = type; self.tmdbId = tmdbId }

    var title: String { show?.name ?? movie?.title ?? "" }
    var backdrop: String? { show?.backdropPath ?? movie?.backdropPath }
    var overview: String { show?.overview ?? movie?.overview ?? "" }
    var genres: String { (show?.genres ?? movie?.genres ?? []).map(\.name).joined(separator: ", ") }
    var year: String { String((show?.firstAirDate ?? movie?.releaseDate ?? "").prefix(4)) }
    var cast: [CastMember] { Array((show?.credits ?? movie?.credits)?.cast.prefix(20) ?? []) }
    var providers: RegionProviders? { country.flatMap { allProviders[$0] } }
    var countryCodes: [String] { Countries.sorted(allProviders.keys, current: country) }

    func watchedIn(_ season: Int) -> Int { watched.filter { $0.season == season }.count }

    /// Streaming first, then rent, then buy, without repeats.
    var providerList: [(tier: String, provider: Provider)] {
        guard let p = providers else { return [] }
        var seen = Set<Int>()
        return [("Stream", p.flatrate ?? []), ("Rent", p.rent ?? []), ("Buy", p.buy ?? [])]
            .flatMap { tier, list in list.filter { seen.insert($0.id).inserted }.map { (tier, $0) } }
    }

    func load() async {
        loading = true; error = nil
        async let prov = try? await TitleRepo.providers(type, tmdbId)
        async let lk = TitleRepo.watchLinks(type, tmdbId)
        async let ctry = TitleRepo.preferredCountry(userId)
        async let fav = try? await SocialRepo.isFavourite(userId, tmdbId, type)
        async let rev = try? await SocialRepo.myReview(userId, tmdbId, type)
        do {
            let row = try await TitleRepo.trackedRow(userId, tmdbId)
            tracked = row != nil
            if type == "tv" {
                async let s = TitleRepo.show(tmdbId)
                async let w = TitleRepo.watchedEpisodes(userId, tmdbId)
                show = try await s
                watched = try await w
                if let r = row, r.mediaType == "tv", let se = r.season, let ep = r.episode { nextUp = EpKey(season: se, episode: ep); nextUpTitle = r.episodeTitle }
            } else {
                async let m = TitleRepo.movie(tmdbId)
                async let w = TitleRepo.movieWatched(userId, tmdbId)
                movie = try await m
                movieWatched = try await w
            }
        } catch {
            self.error = "Couldn't load this title. Check your connection."
            loading = false
            return
        }
        let all = await prov?.results ?? [:]
        allProviders = all
        let saved = await ctry
        country = [saved, "US"].compactMap { $0 }.first { all[$0] != nil } ?? all.keys.sorted().first
        links = await lk
        favourite = await fav ?? false
        if let r = await rev { rating = r.rating; review = r.text; reviewSaved = true }
        loading = false
        Task { await loadComments() }

        // Open the season the user is in, like a TV guide.
        if type == "tv", expandedSeason == nil,
           let season = nextUp?.season ?? watched.max()?.season ?? show?.mainSeasons.first?.number {
            toggleSeason(season)
        }
    }

    func toggleSeason(_ season: Int) {
        if expandedSeason == season { expandedSeason = nil; return }
        expandedSeason = season
        if episodes[season] == nil {
            Task {
                do { episodes[season] = try await TitleRepo.season(tmdbId, season).episodes }
                catch { message = "Couldn't load episodes." }
            }
        }
    }

    private func episodesOf(_ season: Int) async throws -> [Episode] {
        if let e = episodes[season] { return e }
        let e = try await TitleRepo.season(tmdbId, season).episodes
        episodes[season] = e
        return e
    }

    /// Tap on an episode's check: unmark, mark, or ask about earlier unwatched episodes first.
    func tapEpisode(season: Int, _ ep: Episode) {
        let key = EpKey(season: season, episode: ep.number)
        if watched.contains(key) { write { try await self.setEpisodes(season, [ep.number], watched: false) }; return }
        guard Progress.isAired(ep) else { return }
        let earlier = (episodes[season] ?? [])
            .filter { $0.number < ep.number && Progress.isAired($0) && !watched.contains(EpKey(season: season, episode: $0.number)) }
            .map(\.number)
        if earlier.isEmpty {
            write { try await self.setEpisodes(season, [ep.number], watched: true); self.askEmotion(season, ep.number) }
        } else {
            earlierPrompt = EarlierPrompt(season: season, episode: ep.number, earlier: earlier)
        }
    }

    func answerEarlier(_ includeEarlier: Bool) {
        guard let p = earlierPrompt else { return }
        earlierPrompt = nil
        write { try await self.setEpisodes(p.season, includeEarlier ? p.earlier + [p.episode] : [p.episode], watched: true); self.askEmotion(p.season, p.episode) }
    }

    /// "Watched" on the Up next card: marks exactly that episode.
    func markNextUp() {
        guard let n = nextUp else { return }
        write { try await self.setEpisodes(n.season, [n.episode], watched: true); self.askEmotion(n.season, n.episode) }
    }

    /// Season check: marks every aired episode, or clears them all when all are watched.
    func toggleSeasonWatched(_ season: Int) {
        write {
            let aired = try await self.episodesOf(season).filter { Progress.isAired($0) }.map(\.number)
            guard !aired.isEmpty else { return }
            let all = aired.allSatisfy { self.watched.contains(EpKey(season: season, episode: $0)) }
            try await self.setEpisodes(season, all ? aired : aired.filter { !self.watched.contains(EpKey(season: season, episode: $0)) }, watched: !all)
        }
    }

    private func setEpisodes(_ season: Int, _ numbers: [Int], watched isWatched: Bool) async throws {
        guard let show else { return }
        if isWatched { try await TitleRepo.markEpisodes(userId, tmdbId, season: season, episodes: numbers) }
        else { try await TitleRepo.unmarkEpisodes(userId, tmdbId, season: season, episodes: numbers) }
        let keys = numbers.map { EpKey(season: season, episode: $0) }
        if isWatched { watched.formUnion(keys) } else { watched.subtract(keys) }
        // Like the web: unmarking only moves the pointer of a show that is still tracked.
        if isWatched || tracked {
            let ts = try await TitleRepo.syncShowPointer(userId, show: show, watched: watched)
            tracked = true
            nextUp = ts.mediaType == "tv" ? EpKey(season: ts.season, episode: ts.episode) : nil
            nextUpTitle = ts.title
        }
    }

    /// Track / stop tracking (the view confirms before stopping). Watch history is always kept.
    func toggleTracked() {
        write {
            if self.tracked {
                try await TitleRepo.untrack(self.userId, self.tmdbId)
                self.tracked = false; self.nextUp = nil
            } else if let show = self.show {
                let ts = try await TitleRepo.syncShowPointer(self.userId, show: show, watched: self.watched)
                self.tracked = true
                self.nextUp = ts.mediaType == "tv" ? EpKey(season: ts.season, episode: ts.episode) : nil
                self.nextUpTitle = ts.title
            } else if let movie = self.movie {
                try await TitleRepo.trackMovie(self.userId, movie, watched: self.movieWatched)
                self.tracked = true
            }
        }
    }

    func toggleMovieWatched() {
        write {
            guard let movie = self.movie else { return }
            let now = !self.movieWatched
            try await TitleRepo.setMovieWatched(self.userId, movie, watched: now, tracked: self.tracked)
            self.movieWatched = now
            if now { self.tracked = true }
        }
    }

    // MARK: Country, favourite, review

    func chooseCountry(_ code: String) {
        guard allProviders[code] != nil else { return }
        country = code
        Task { try? await SocialRepo.saveCountry(userId, code) }
    }

    func toggleFavourite() {
        let on = !favourite
        favourite = on
        write {
            do { try await SocialRepo.setFavourite(self.userId, self.tmdbId, self.type, on: on) }
            catch { self.favourite = !on; throw error }
        }
    }

    func saveReview() {
        write {
            try await SocialRepo.saveReview(self.userId, self.tmdbId, self.type, rating: self.rating, text: self.review)
            self.reviewSaved = self.rating > 0 || !self.review.trimmingCharacters(in: .whitespaces).isEmpty
            self.message = "Your review has been saved."
        }
    }

    // MARK: Community

    func loadComments() async {
        if let c = try? await SocialRepo.comments(tmdbId, type, userId: userId) { comments = c }
        if publicName == nil, let n = try? await SocialRepo.publicName(userId) { publicName = n }
    }

    func savePublicName(_ name: String) {
        guard !name.trimmingCharacters(in: .whitespaces).isEmpty else { return }
        write {
            try await SocialRepo.savePublicName(self.userId, name)
            self.publicName = String(name.trimmingCharacters(in: .whitespaces).prefix(40))
        }
    }

    func postComment(_ text: String, spoiler: Bool, done: @escaping () -> Void) {
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        write {
            try await SocialRepo.postComment(self.userId, self.tmdbId, self.type, text: text, spoiler: spoiler)
            done()
            await self.loadComments()
        }
    }

    func react(_ c: Comment, _ reaction: String) {
        let removing = c.mine == reaction
        comments = comments?.map { x in
            guard x.id == c.id else { return x }
            var y = x
            if let m = x.mine { y.counts[m] = max(0, (y.counts[m] ?? 1) - 1) }
            if !removing { y.counts[reaction, default: 0] += 1 }
            y.mine = removing ? nil : reaction
            return y
        }
        Task { try? await SocialRepo.react(userId, commentId: c.id, reaction: removing ? nil : reaction) }
    }

    func deleteComment(_ c: Comment) {
        write {
            try await SocialRepo.deleteComment(self.userId, commentId: c.id)
            self.comments = self.comments?.filter { $0.id != c.id }
        }
    }

    func report(_ c: Comment, reason: String) {
        write {
            try await SocialRepo.report(self.userId, commentId: c.id, reason: reason)
            self.message = "Thanks — we'll take a look."
        }
    }

    // MARK: Episode emotion

    private func askEmotion(_ season: Int, _ episode: Int) {
        if SocialRepo.shouldAskEmotion() { emotionPrompt = EmotionPrompt(season: season, episode: episode) }
    }

    /// nil = closed; "snooze" = don't ask for a week.
    func answerEmotion(_ emotion: String?) {
        guard let p = emotionPrompt else { return }
        emotionPrompt = nil
        Task {
            switch emotion {
            case nil: break
            case "snooze"?: try? await SocialRepo.snoozeEmotion()
            case let e?: try? await SocialRepo.setEmotion(userId, tmdbId, season: p.season, episode: p.episode, emotion: e)
            }
        }
    }

    private func write(_ block: @escaping () async throws -> Void) {
        guard !busy else { return }
        busy = true
        Task {
            do { try await block(); await onChanged() }
            catch { message = "Couldn't save. Check your connection and try again." }
            busy = false
        }
    }
}
