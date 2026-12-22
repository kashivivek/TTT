import SwiftUI

struct RootView: View {
    @EnvironmentObject var app: AppModel

    var body: some View {
        Group {
            switch app.session {
            case .loading: ProgressView().tint(Theme.yellow).frame(maxWidth: .infinity, maxHeight: .infinity)
            case .signedOut: AuthView()
            case .signedIn(let userId, _): MainTabs(userId: userId)
            }
        }
        .background(Theme.bg.ignoresSafeArea())
        .foregroundStyle(Theme.text)
    }
}

/// Five tabs, like the Android phone app: Shows, Upcoming, Explore, Search, Profile.
struct MainTabs: View {
    let userId: String
    @EnvironmentObject var app: AppModel
    @StateObject private var profile: ProfileModel
    @StateObject private var explore: ExploreModel

    init(userId: String) {
        self.userId = userId
        _profile = StateObject(wrappedValue: ProfileModel(userId: userId))
        _explore = StateObject(wrappedValue: ExploreModel(userId: userId))
    }

    var body: some View {
        TabView(selection: $app.tab) {
            stack(.shows) { HomeView() }
                .tabItem { Label("Shows", systemImage: "tv") }.tag(Tab.shows)
            stack(.upcoming) { UpcomingView(model: profile) }
                .tabItem { Label("Upcoming", systemImage: "calendar") }.tag(Tab.upcoming)
            stack(.explore) { ExploreView(model: explore) }
                .tabItem { Label("Explore", systemImage: "sparkles") }.tag(Tab.explore)
            stack(.search) { SearchView(model: explore) }
                .tabItem { Label("Search", systemImage: "magnifyingglass") }.tag(Tab.search)
            stack(.profile) { ProfileView(model: profile) }
                .tabItem { Label("Profile", systemImage: "person.crop.circle") }.tag(Tab.profile)
        }
        .toolbarBackground(Theme.card, for: .tabBar)
        .toolbarBackground(.visible, for: .tabBar)
        .sheet(isPresented: $app.showTrivia) { TriviaJoinView(code: app.triviaCode) }
        .alert("What's new in TTT", isPresented: $app.showWhatsNew) {
            Button("Got it") { app.markWhatsNewSeen() }
        } message: {
            Text(WhatsNew.items.joined(separator: "\n"))
        }
        .onChange(of: app.tab, initial: true) { _, tab in Analytics.screen(Self.screenKey(tab)) }
    }

    private func stack<V: View>(_ tab: Tab, @ViewBuilder _ root: () -> V) -> some View {
        NavigationStack(path: app.path(tab)) {
            root()
                .navigationDestination(for: Destination.self) { dest in
                    switch dest {
                    case .show(let id): TitleView(userId: userId, type: "tv", tmdbId: id)
                    case .movie(let id): TitleView(userId: userId, type: "movie", tmdbId: id)
                    }
                }
        }
    }

    /// Same screen keys as the web's pageKey() and Analytics.pageKey on Android.
    static func screenKey(_ tab: Tab) -> String {
        switch tab {
        case .shows: "/dashboard/shows"
        case .upcoming: "/calendar"
        case .explore: "/dashboard/explore"
        case .search: "/search"
        case .profile: "/profile"
        }
    }
}

/// Home: Up next, Waiting for new episodes, Movies, Trending (PhoneHome.kt).
struct HomeView: View {
    @EnvironmentObject var app: AppModel

    private var upNext: [TrackedShow] { app.tracked.filter { $0.mediaType == "tv" } }
    private var waiting: [TrackedShow] { app.tracked.filter { $0.mediaType == "awaiting" } }
    private var movies: [TrackedShow] { app.tracked.filter { $0.mediaType == "movie" } }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                HStack {
                    Text("TTT").font(.system(size: 30, weight: .black)).foregroundStyle(Theme.yellow)
                    Spacer()
                    Button { app.tab = .profile } label: { Image(systemName: "person.crop.circle").font(.title2) }
                        .accessibilityLabel("Profile")
                }.padding(.horizontal, 16).padding(.top, 8)

                if let e = app.homeError { Text(e).foregroundStyle(Theme.muted).padding(16) }
                if app.homeLoading && app.tracked.isEmpty { ProgressView().tint(Theme.yellow).frame(maxWidth: .infinity).padding(40) }

                if !upNext.isEmpty {
                    SectionTitle("Up next")
                    ScrollView(.horizontal, showsIndicators: false) {
                        LazyHStack(spacing: 12) {
                            ForEach(upNext) { s in
                                NavigationLink(value: Destination.show(s.tmdbId)) { BackdropCard(show: s) }.buttonStyle(.plain)
                            }
                        }.padding(.horizontal, 16)
                    }
                }
                if !waiting.isEmpty {
                    SectionTitle("Waiting for new episodes")
                    trackedRow(waiting)
                }
                if !movies.isEmpty {
                    SectionTitle("Movies")
                    trackedRow(movies)
                }
                if app.tracked.isEmpty && !app.homeLoading && app.homeError == nil {
                    Card {
                        Text("Start tracking").font(.headline)
                        Text("Search for a show or movie and tap Track. Your next episodes will show up here.").foregroundStyle(Theme.muted)
                        Button("Find something to watch") { app.tab = .search }.buttonStyle(YellowButton())
                    }.padding(.top, 16)
                }
                if !app.trending.isEmpty {
                    SectionTitle("Trending this week")
                    PosterRow(items: app.trending, poster: \.posterPath, title: \.displayName) { item in
                        app.push(.of(type: item.mediaType ?? "tv", id: item.id), on: .shows)
                    }
                }
            }.padding(.bottom, 24)
        }
        .refreshable { await app.refresh() }
        .background(Theme.bg)
        .toolbar(.hidden, for: .navigationBar)
    }

    private func trackedRow(_ list: [TrackedShow]) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(spacing: 12) {
                ForEach(list) { s in
                    NavigationLink(value: s.isMovie ? Destination.movie(s.tmdbId) : Destination.show(s.tmdbId)) {
                        VStack(alignment: .leading, spacing: 4) {
                            Poster(path: s.backdropPath, size: "w780", ratio: 16 / 9).frame(width: 220)
                            Text(s.name).font(.subheadline.bold()).lineLimit(1)
                            Text(s.subtitle).font(.caption).foregroundStyle(Theme.muted).lineLimit(1)
                        }.frame(width: 220)
                    }.buttonStyle(.plain)
                }
            }.padding(.horizontal, 16)
        }
    }
}

struct BackdropCard: View {
    let show: TrackedShow
    var body: some View {
        ZStack(alignment: .bottomLeading) {
            Poster(path: show.backdropPath, size: "w780", ratio: 16 / 9)
            LinearGradient(colors: [.clear, .black.opacity(0.85)], startPoint: .center, endPoint: .bottom).clipShape(RoundedRectangle(cornerRadius: 10))
            VStack(alignment: .leading, spacing: 2) {
                Text(show.name).font(.headline).foregroundStyle(.white).lineLimit(1)
                Text(show.subtitle).font(.caption).foregroundStyle(Theme.yellow).lineLimit(1)
            }.padding(12)
        }.frame(width: 300)
    }
}
