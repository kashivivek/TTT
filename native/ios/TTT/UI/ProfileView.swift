import SwiftUI

/// Profile and Upcoming tabs (one model, like ProfileViewModel.kt).
@MainActor
final class ProfileModel: ObservableObject {
    let userId: String
    @Published var loading = true
    @Published var name = ""
    @Published var stats: Stats?
    @Published var history: [HistoryItem] = []
    @Published var insights: InsightsData?
    @Published var favourites: [SavedTitle] = []
    @Published var reviews: [SavedTitle] = []
    @Published var emailAlerts = false
    @Published var pushAlerts = false
    @Published var message: String?

    @Published var calendar: CalendarData?
    @Published var calendarLoading = true
    @Published var calendarError: String?

    init(userId: String) { self.userId = userId }

    func load() async {
        loading = true
        name = ProfileRepo.displayName()
        async let s = try? await ProfileRepo.stats(userId)
        async let h = try? await ProfileRepo.recentHistory(userId)
        async let p = try? await ProfileRepo.notificationPrefs(userId)
        async let i = try? await Insights.load(userId)
        async let f = try? await SocialRepo.favourites(userId)
        async let r = try? await SocialRepo.reviews(userId)
        stats = await s
        history = await h ?? []
        let prefs = await p
        emailAlerts = prefs?.email_enabled == true
        let allowed = await Push.hasPermission()
        pushAlerts = prefs?.push_enabled == true && allowed
        insights = await i
        favourites = await f ?? []
        reviews = await r ?? []
        loading = false
    }

    func loadCalendar() async {
        calendarLoading = true
        do { calendar = try await ProfileRepo.calendar(userId); calendarError = nil }
        catch { calendarError = "Couldn't load upcoming episodes. Check your connection." }
        calendarLoading = false
    }

    func setEmailAlerts(_ on: Bool) {
        emailAlerts = on
        Task { do { try await ProfileRepo.savePrefs(userId, email: on) } catch { emailAlerts = !on; message = "Couldn't save. Try again." } }
    }

    func setPushAlerts(_ on: Bool) {
        Task {
            if on {
                guard Push.available else { message = "Notifications aren't set up in this build yet."; return }
                if await Push.enable() {
                    pushAlerts = true
                    try? await ProfileRepo.savePrefs(userId, push: true)
                } else {
                    pushAlerts = false
                    message = "Turn on notifications for TTT in Settings to get new-episode alerts."
                }
            } else {
                pushAlerts = false
                await Push.removeToken()
                try? await ProfileRepo.savePrefs(userId, push: false)
            }
        }
    }

    func sendTestPush() {
        struct Empty: Encodable {}
        struct R: Decodable { var delivered: Int? }
        Task {
            do {
                let r: R = try await Backend.apiPost("/api/push/test", body: Empty())
                message = (r.delivered ?? 1) > 0 ? "Test notification sent." : "No device got it. Turn notifications off and on again."
            } catch { message = "Couldn't send a test notification." }
        }
    }

    var recapShare: (text: String, url: URL)? {
        guard let i = insights else { return nil }
        return (Insights.recapText(i.recap), Insights.recapURL(name: name, recap: i.recap, longestStreak: i.streak.longest))
    }
}

struct ProfileView: View {
    @ObservedObject var model: ProfileModel
    @EnvironmentObject var app: AppModel
    @Environment(\.openURL) private var openURL
    @State private var confirmSignOut = false

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 14) {
                    Text(String(model.name.prefix(1)).uppercased()).font(.title.weight(.black)).foregroundStyle(.black)
                        .frame(width: 56, height: 56).background(Theme.yellow, in: Circle())
                    VStack(alignment: .leading) {
                        Text(model.name).font(.title3.bold())
                        if let e = app.email { Text(e).font(.footnote).foregroundStyle(Theme.muted) }
                    }
                }.padding(16)

                SectionTitle("Stats")
                if let st = model.stats {
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                        statBox("📺 TV time", st.tvTime.text)
                        statBox("📋 Episodes", st.episodes.formatted())
                        statBox("🎬 Movie time", st.movieTime.text)
                        statBox("🎥 Movies", st.movies.formatted())
                    }.padding(.horizontal, 16)
                } else {
                    Group { if model.loading { ProgressView().tint(Theme.yellow) } else { Text("Couldn't load stats").foregroundStyle(Theme.muted) } }
                        .frame(maxWidth: .infinity, minHeight: 100)
                }

                if let i = model.insights {
                    insightsCards(i).padding(.top, 12)
                    SectionTitle("Badges")
                    badges(i)
                }
                if !model.history.isEmpty {
                    SectionTitle("Recently watched")
                    PosterRow(items: model.history, poster: \.posterPath, title: \.name) { app.push(.of(type: $0.mediaType, id: $0.tmdbId), on: .profile) }
                }
                if !model.favourites.isEmpty {
                    SectionTitle("Favourites")
                    PosterRow(items: model.favourites, poster: \.posterPath, title: \.name) { app.push(.of(type: $0.mediaType, id: $0.tmdbId), on: .profile) }
                }
                if !model.reviews.isEmpty {
                    SectionTitle("My reviews")
                    PosterRow(items: model.reviews, poster: \.posterPath, title: \.name,
                              subtitle: { $0.rating.flatMap { $0 > 0 ? String(format: "★ %.1f", $0) : nil } }) {
                        app.push(.of(type: $0.mediaType, id: $0.tmdbId), on: .profile)
                    }
                }

                SectionTitle("New episode alerts")
                Card {
                    Toggle("Push notifications", isOn: Binding(get: { model.pushAlerts }, set: { model.setPushAlerts($0) }))
                    if model.pushAlerts { Button("Send test notification") { model.sendTestPush() } }
                    Toggle("Email digest", isOn: Binding(get: { model.emailAlerts }, set: { model.setEmailAlerts($0) }))
                }.tint(Theme.yellow)

                SectionTitle("More")
                Card {
                    link("Send feedback", "/contact")
                    link("Privacy policy", "/privacy")
                    link("Terms of service", "/terms")
                    link("Delete my account", "/account-deletion")
                    Button("Sign out", role: .destructive) { confirmSignOut = true }
                }
                Text("TTT \(Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "") (\(Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? ""))")
                    .font(.caption).foregroundStyle(Theme.muted).padding(16)
            }.padding(.bottom, 24)
        }
        .refreshable { await model.load() }
        .background(Theme.bg)
        .toolbar(.hidden, for: .navigationBar)
        .task { if model.stats == nil { await model.load() } }
        .confirmationDialog("Sign out of TTT?", isPresented: $confirmSignOut, titleVisibility: .visible) {
            Button("Sign out", role: .destructive) { Task { await app.signOut() } }
        }
        .alert(model.message ?? "", isPresented: Binding(get: { model.message != nil }, set: { if !$0 { model.message = nil } })) { Button("OK") {} }
    }

    private func link(_ title: String, _ path: String) -> some View {
        Button { openURL(URL(string: Config.siteURL + path)!) } label: {
            HStack { Text(title).foregroundStyle(Theme.text); Spacer(); Image(systemName: "arrow.up.right").foregroundStyle(Theme.muted) }
        }
    }

    private func statBox(_ label: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label).font(.caption).foregroundStyle(Theme.muted)
            Text(value).font(.title3.weight(.black)).foregroundStyle(Theme.yellow)
        }.padding(14).frame(maxWidth: .infinity, alignment: .leading).background(Theme.card, in: RoundedRectangle(cornerRadius: 12))
    }

    private func plural(_ n: Int, _ w: String) -> String { "\(n) \(w)\(n == 1 ? "" : "s")" }

    /// Streak and "Your year so far" with Share (ProfileInsights.tsx).
    private func insightsCards(_ i: InsightsData) -> some View {
        VStack(spacing: 10) {
            HStack(spacing: 14) {
                Text(i.streak.current > 0 ? "🔥" : "🕯️").font(.system(size: 34))
                VStack(alignment: .leading, spacing: 2) {
                    Text("WATCH STREAK").font(.caption2).foregroundStyle(Theme.muted)
                    Text(plural(i.streak.current, "day")).font(.title2.weight(.heavy))
                    Text("Best: \(plural(i.streak.longest, "day"))" + (i.streak.current == 0 ? " · Watch an episode today to start one" : ""))
                        .font(.caption).foregroundStyle(Theme.muted)
                }
                Spacer()
            }.padding(16).background(Theme.card, in: RoundedRectangle(cornerRadius: 14))

            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    HStack { Text("YOUR \(String(i.recap.year)) SO FAR").font(.caption2).foregroundStyle(Theme.muted); PlusChip(compact: true) }
                    Text("\(i.recap.episodes) eps · \(i.recap.movies) movies").font(.title2.weight(.heavy))
                    Text("\(i.recap.hours) hours" + (i.recap.topShows.isEmpty ? "" : " · Top: \(i.recap.topShows.joined(separator: ", "))"))
                        .font(.caption).foregroundStyle(Theme.muted).lineLimit(2)
                }
                Spacer()
                if let share = model.recapShare {
                    ShareLink(item: share.url, subject: Text("My year in TV"), message: Text(share.text)) { Text("Share") }
                        .buttonStyle(YellowButton())
                }
            }
            .padding(16)
            .background(LinearGradient(colors: [Theme.yellow.opacity(0.2), Color.orange.opacity(0.1)], startPoint: .topLeading, endPoint: .bottomTrailing), in: RoundedRectangle(cornerRadius: 14))
            .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(Theme.yellow.opacity(0.2)))
        }.padding(.horizontal, 16)
    }

    /// Earned badges first, then the ones still to earn (BadgesTab.tsx).
    private func badges(_ i: InsightsData) -> some View {
        let earned = Set(i.badges.map(\.name))
        let tiles = i.badges.map { ($0.name, badgeEmoji($0.name), String($0.earnedAt.prefix(10)), true) }
            + BADGES.filter { !earned.contains($0.name) }.map { ($0.name, $0.emoji, $0.description, false) }
        return ScrollView(.horizontal, showsIndicators: false) {
            HStack(alignment: .top, spacing: 10) {
                ForEach(tiles, id: \.0) { name, emoji, sub, got in
                    VStack(spacing: 6) {
                        Text(emoji).font(.title2).frame(width: 48, height: 48)
                            .background(got ? Theme.yellow.opacity(0.25) : Color.white.opacity(0.05), in: Circle())
                        Text(name).font(.caption.bold()).multilineTextAlignment(.center).lineLimit(2)
                        Text(sub).font(.system(size: 10)).foregroundStyle(Theme.muted).multilineTextAlignment(.center).lineLimit(2)
                    }
                    .padding(10).frame(width: 112)
                    .background(Theme.card.opacity(got ? 1 : 0.5), in: RoundedRectangle(cornerRadius: 14))
                    .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(got ? Theme.yellow.opacity(0.3) : Color.white.opacity(0.08)))
                    .opacity(got ? 1 : 0.7)
                }
            }.padding(.horizontal, 16)
        }
    }
}

/// Upcoming episodes from tracked shows, grouped by day (src/app/calendar/page.tsx).
struct UpcomingView: View {
    @ObservedObject var model: ProfileModel
    @EnvironmentObject var app: AppModel

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                Text("Upcoming").font(.largeTitle.weight(.heavy)).padding(.horizontal, 16)
                Text("New episodes from shows you track").foregroundStyle(Theme.muted).padding(.horizontal, 16).padding(.bottom, 8)
                if let d = model.calendar {
                    if d.tracked == 0 {
                        Text("Track shows to see their new episodes here.").foregroundStyle(Theme.muted).padding(16)
                    } else {
                        if d.upcoming.isEmpty { Text("Nothing airing in the next 60 days.").foregroundStyle(Theme.muted).padding(16) }
                        let days = Dictionary(grouping: d.upcoming, by: { $0.episode.airDate ?? "" })
                        ForEach(days.keys.sorted(), id: \.self) { day in
                            dayHeader(ProfileRepo.formatDay(day))
                            ForEach(days[day] ?? []) { row($0) }
                        }
                        if !d.recent.isEmpty {
                            dayHeader("Recently aired")
                            ForEach(d.recent) { row($0) }
                        }
                    }
                } else if model.calendarLoading {
                    ProgressView().tint(Theme.yellow).frame(maxWidth: .infinity).padding(40)
                } else if let e = model.calendarError {
                    Text(e).foregroundStyle(Theme.muted).padding(16)
                }
            }.padding(.vertical, 12)
        }
        .refreshable { await model.loadCalendar() }
        .background(Theme.bg)
        .toolbar(.hidden, for: .navigationBar)
        .task { if model.calendar == nil { await model.loadCalendar() } }
    }

    private func dayHeader(_ text: String) -> some View {
        Text(text).font(.subheadline.bold()).foregroundStyle(Theme.yellow).padding(.horizontal, 16).padding(.top, 18).padding(.bottom, 6)
    }

    private func row(_ e: CalendarEntry) -> some View {
        Button { app.push(.show(e.tmdbId), on: .upcoming) } label: {
            HStack(spacing: 12) {
                Poster(path: e.backdrop, size: "w300", ratio: 16 / 9).frame(width: 120)
                VStack(alignment: .leading, spacing: 2) {
                    Text(e.showName).font(.subheadline.bold()).lineLimit(1)
                    Text("S\(e.episode.season) E\(e.episode.episode)" + (e.episode.name.isEmpty ? "" : " · \(e.episode.name)"))
                        .font(.caption).foregroundStyle(Theme.muted).lineLimit(2)
                }
                Spacer()
            }.padding(.horizontal, 16).padding(.vertical, 6)
        }.buttonStyle(.plain)
    }
}
