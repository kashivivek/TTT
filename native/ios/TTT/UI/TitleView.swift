import SwiftUI

/// Show or movie page (PhoneTitle.kt): header, track/watched, favourite, up next, about, where to watch,
/// seasons and episodes, cast, your review, community.
struct TitleView: View {
    @EnvironmentObject var app: AppModel
    @StateObject private var m: TitleModel
    @State private var confirmUntrack = false
    @State private var pickCountry = false

    init(userId: String, type: String, tmdbId: Int) {
        _m = StateObject(wrappedValue: TitleModel(userId: userId, type: type, tmdbId: tmdbId))
    }

    var body: some View {
        Group {
            if m.loading && m.show == nil && m.movie == nil {
                ProgressView().tint(Theme.yellow).frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if let e = m.error, m.show == nil, m.movie == nil {
                VStack(spacing: 12) {
                    Text(e).foregroundStyle(Theme.muted)
                    Button("Try again") { Task { await m.load() } }
                }.frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                content
            }
        }
        .background(Theme.bg.ignoresSafeArea())
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(.hidden, for: .navigationBar)
        .task {
            m.onChanged = { [weak app] in await app?.refresh() }
            if m.show == nil && m.movie == nil { await m.load() }
            Analytics.screen(m.type == "movie" ? "/movie" : "/show")
        }
        .confirmationDialog("Stop tracking \(m.title)?", isPresented: $confirmUntrack, titleVisibility: .visible) {
            Button("Stop tracking", role: .destructive) { m.toggleTracked() }
        } message: { Text("Your watch history is kept.") }
        .alert("Mark earlier episodes too?", isPresented: Binding(get: { m.earlierPrompt != nil }, set: { if !$0 { m.earlierPrompt = nil } })) {
            if let p = m.earlierPrompt {
                Button("Mark all \(p.earlier.count + 1)") { m.answerEarlier(true) }
                Button("Just this one") { m.answerEarlier(false) }
                Button("Cancel", role: .cancel) { m.earlierPrompt = nil }
            }
        } message: {
            if let p = m.earlierPrompt { Text("You haven't watched \(p.earlier.count) earlier episode\(p.earlier.count == 1 ? "" : "s") of season \(p.season).") }
        }
        .sheet(item: $m.emotionPrompt, onDismiss: { m.answerEmotion(nil) }) { _ in
            EmotionSheet { m.answerEmotion($0) }.presentationDetents([.height(360)])
        }
        .sheet(isPresented: $pickCountry) {
            CountryPicker(codes: m.countryCodes, current: m.country) { m.chooseCountry($0) }
        }
        .overlay(alignment: .bottom) {
            if let msg = m.message {
                Text(msg).padding(12).background(Theme.cardHigh, in: RoundedRectangle(cornerRadius: 12)).padding(.bottom, 20)
                    .task { try? await Task.sleep(for: .seconds(3)); m.message = nil }
            }
        }
    }

    private var content: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                header
                actions
                if m.show != nil, m.tracked, let next = m.nextUp { nextUpCard(next) }
                if !m.overview.isEmpty { OverviewText(text: m.overview) }
                whereToWatch
                if let show = m.show { seasons(show) }
                if !m.cast.isEmpty { castRow }
                SectionTitle("Your review")
                ReviewSection(m: m)
                SectionTitle("Community")
                CommunitySection(m: m)
            }.padding(.bottom, 32)
        }
        .ignoresSafeArea(edges: .top)
    }

    private var header: some View {
        ZStack(alignment: .bottomLeading) {
            Poster(path: m.backdrop, size: "w1280", ratio: 16 / 10).clipShape(Rectangle())
            LinearGradient(stops: [.init(color: .clear, location: 0.35), .init(color: Theme.bg, location: 1)], startPoint: .top, endPoint: .bottom)
            VStack(alignment: .leading, spacing: 4) {
                Text(m.title).font(.largeTitle.weight(.heavy)).foregroundStyle(.white)
                let meta = [
                    m.year.isEmpty ? nil : m.year,
                    m.show.map { "\($0.mainSeasons.count) season\($0.mainSeasons.count == 1 ? "" : "s")" },
                    m.movie?.runtime.flatMap { $0 > 0 ? "\($0 / 60)h \($0 % 60)m" : nil },
                    m.genres.isEmpty ? nil : m.genres,
                ].compactMap { $0 }.joined(separator: " · ")
                if !meta.isEmpty { Text(meta).font(.footnote).foregroundStyle(Theme.muted).lineLimit(2) }
            }.padding(.horizontal, 16)
        }
    }

    private var actions: some View {
        HStack(spacing: 10) {
            let isShow = m.show != nil
            if m.tracked {
                Button { confirmUntrack = true } label: { Label(isShow ? "Tracking" : "In my movies", systemImage: "checkmark") }
                    .buttonStyle(OutlineButton(active: true))
            } else {
                Button { m.toggleTracked() } label: { Label(isShow ? "Track show" : "Add to watchlist", systemImage: "plus") }
                    .buttonStyle(YellowButton())
            }
            if !isShow {
                if m.movieWatched {
                    Button { m.toggleMovieWatched() } label: { Label("Watched", systemImage: "checkmark") }.buttonStyle(OutlineButton(active: true))
                } else {
                    Button("Mark as watched") { m.toggleMovieWatched() }.buttonStyle(YellowButton())
                }
            }
            Button { m.toggleFavourite() } label: {
                Image(systemName: m.favourite ? "heart.fill" : "heart").foregroundStyle(m.favourite ? .red : Theme.text)
                    .frame(width: 44, height: 44).background(m.favourite ? Color.red.opacity(0.2) : Theme.card, in: Circle())
            }
            .accessibilityLabel(m.favourite ? "Remove from favourites" : "Add to favourites")
        }
        .disabled(m.busy)
        .padding(.horizontal, 16).padding(.vertical, 12)
    }

    private func nextUpCard(_ next: EpKey) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text("UP NEXT").font(.caption2.bold()).foregroundStyle(Theme.yellow)
                Text("S\(next.season) E\(next.episode)" + ((m.nextUpTitle ?? "").isEmpty ? "" : " · \(m.nextUpTitle!)")).font(.subheadline.weight(.semibold)).lineLimit(2)
            }
            Spacer()
            Button { m.markNextUp() } label: { Label("Watched", systemImage: "checkmark") }.buttonStyle(YellowButton()).disabled(m.busy)
        }
        .padding(14)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(Theme.yellow.opacity(0.4)))
        .padding(.horizontal, 16).padding(.vertical, 4)
    }

    @ViewBuilder private var whereToWatch: some View {
        if !m.providerList.isEmpty {
            HStack {
                SectionTitle("Where to watch")
                if let c = m.country {
                    Button("\(Countries.flag(c)) \(Countries.name(c)) ▾") { pickCountry = true }
                        .font(.subheadline).foregroundStyle(Theme.text).padding(.trailing, 16).padding(.top, 12)
                }
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 10) {
                    ForEach(m.providerList, id: \.provider.id) { item in
                        Button {
                            Streaming.open(provider: item.provider.name, title: m.title, links: m.links, fallback: m.providers?.link)
                        } label: {
                            VStack(spacing: 4) {
                                Poster(path: item.provider.logoPath, size: "w92", ratio: 1).frame(width: 56)
                                Text(item.provider.name).font(.caption2).lineLimit(1)
                                Text(item.tier).font(.caption2).foregroundStyle(Theme.muted)
                            }.frame(width: 76)
                        }.buttonStyle(.plain)
                    }
                }.padding(.horizontal, 16)
            }
            Text("Streaming availability by JustWatch.").font(.caption2).foregroundStyle(Theme.muted).padding(.horizontal, 16).padding(.vertical, 6)
        }
    }

    @ViewBuilder private func seasons(_ show: ShowDetails) -> some View {
        SectionTitle("Episodes")
        ForEach(show.mainSeasons, id: \.number) { season in
            let name = season.name.isEmpty ? "Season \(season.number)" : season.name
            let w = m.watchedIn(season.number)
            let done = season.episodeCount > 0 && w >= season.episodeCount
            VStack(spacing: 0) {
                HStack {
                    Button { m.toggleSeason(season.number) } label: {
                        VStack(alignment: .leading) {
                            Text(name).font(.headline)
                            Text("\(w) of \(season.episodeCount) watched").font(.caption).foregroundStyle(Theme.muted)
                        }.frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
                    }.buttonStyle(.plain)
                    CheckCircle(checked: done, enabled: !m.busy, label: done ? "Mark \(name) unwatched" : "Mark \(name) watched") { m.toggleSeasonWatched(season.number) }
                    Image(systemName: m.expandedSeason == season.number ? "chevron.up" : "chevron.down").foregroundStyle(Theme.muted)
                }.padding(.leading, 16).padding(.trailing, 10).padding(.vertical, 10)
                if season.episodeCount > 0 {
                    ProgressView(value: min(Double(w) / Double(season.episodeCount), 1)).tint(Theme.yellow).scaleEffect(x: 1, y: 0.6)
                }
            }
            .background(Theme.card, in: RoundedRectangle(cornerRadius: 12))
            .padding(.horizontal, 16).padding(.vertical, 4)

            if m.expandedSeason == season.number {
                if let eps = m.episodes[season.number] {
                    ForEach(eps) { ep in episodeRow(season.number, ep) }
                } else {
                    ProgressView().tint(Theme.yellow).frame(maxWidth: .infinity).padding(8)
                }
            }
        }
    }

    private func episodeRow(_ season: Int, _ ep: Episode) -> some View {
        let aired = Progress.isAired(ep)
        let watched = m.watched.contains(EpKey(season: season, episode: ep.number))
        return HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text("\(ep.number). \(ep.title)").font(.subheadline.weight(.semibold))
                Text(ep.airDate.map { aired ? $0 : "Airs \($0)" } ?? "Date not announced").font(.caption).foregroundStyle(Theme.muted)
            }
            Spacer()
            CheckCircle(checked: watched, enabled: !m.busy && (aired || watched),
                        label: watched ? "Mark episode \(ep.number) unwatched" : aired ? "Mark episode \(ep.number) watched" : "Not aired yet") {
                m.tapEpisode(season: season, ep)
            }
        }
        .padding(.leading, 28).padding(.trailing, 20).padding(.vertical, 6)
    }

    private var castRow: some View {
        VStack(alignment: .leading, spacing: 0) {
            SectionTitle("Cast")
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 12) {
                    ForEach(m.cast) { c in
                        VStack(spacing: 4) {
                            AsyncImage(url: Backend.image(c.profilePath, "w185")) { p in
                                if let i = p.image { i.resizable().scaledToFill() } else { Theme.card }
                            }.frame(width: 72, height: 72).clipShape(Circle())
                            Text(c.name).font(.caption.weight(.medium)).lineLimit(1)
                            if let ch = c.character { Text(ch).font(.caption2).foregroundStyle(Theme.muted).lineLimit(1) }
                        }.frame(width: 84)
                    }
                }.padding(.horizontal, 16)
            }
        }
    }
}

struct CheckCircle: View {
    let checked: Bool
    let enabled: Bool
    let label: String
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Image(systemName: "checkmark").font(.system(size: 14, weight: .bold))
                .foregroundStyle(checked ? .black : Theme.muted.opacity(enabled ? 1 : 0.3))
                .frame(width: 30, height: 30)
                .background(checked ? Theme.yellow : Color.white.opacity(enabled ? 0.1 : 0.04), in: Circle())
                .frame(width: 44, height: 44)
        }
        .buttonStyle(.plain).disabled(!enabled).accessibilityLabel(label)
    }
}

struct OverviewText: View {
    let text: String
    @State private var expanded = false
    var body: some View {
        Text(text).font(.callout).lineLimit(expanded ? nil : 4)
            .padding(.horizontal, 16).padding(.vertical, 8)
            .onTapGesture { withAnimation { expanded.toggle() } }
    }
}
