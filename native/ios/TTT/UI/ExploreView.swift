import SwiftUI

/// Explore (AI suggestions, "For me", trending, Trivia Party) and Search, like ExploreViewModel.kt.
@MainActor
final class ExploreModel: ObservableObject {
    let userId: String
    @Published var prompt = ""
    @Published var heading = "Trending this week"
    @Published var results: [TmdbItem] = []
    @Published var trending: [TmdbItem] = []
    @Published var loading = false
    @Published var error: String?

    @Published var query = ""
    @Published var searchResults: [TmdbItem] = []
    @Published var searching = false
    @Published var searchError: String?
    private var searchTask: Task<Void, Never>?

    init(userId: String) { self.userId = userId }

    func loadTrending() async {
        if trending.isEmpty, let t = try? await ExploreRepo.trending() { trending = t }
    }

    func askAi() { run(heading: "Suggestions for “\(prompt.trimmingCharacters(in: .whitespaces))”") { try await ExploreRepo.suggest(self.prompt) } }
    func suggestForMe() { run(heading: "Picked for you") { try await ExploreRepo.suggestForMe(self.userId) } }

    private func run(heading: String, _ fetch: @escaping () async throws -> [TmdbItem]) {
        loading = true; error = nil
        Task {
            do {
                let r = try await fetch()
                if r.isEmpty { results = []; self.heading = "Trending this week"; error = "No suggestions matched. Showing trending picks." }
                else { results = r; self.heading = heading }
            } catch let e as APIError where e.status == 429 {
                error = "You've hit the suggestion limit. Try again in a bit."
            } catch {
                self.error = "Suggestions are unavailable right now."
            }
            loading = false
        }
    }

    /// Search as you type, after a short pause.
    func search(_ q: String) {
        query = q
        searchTask?.cancel()
        let text = q.trimmingCharacters(in: .whitespaces)
        guard text.count >= 2 else { searchResults = []; searchError = nil; searching = false; return }
        searching = true
        searchTask = Task {
            try? await Task.sleep(for: .milliseconds(350))
            if Task.isCancelled { return }
            do { let r = try await ExploreRepo.search(text); if !Task.isCancelled { searchResults = r; searchError = nil } }
            catch { if !Task.isCancelled { searchError = "Search failed. Check your connection." } }
            if !Task.isCancelled { searching = false }
        }
    }
}

struct ExploreView: View {
    @ObservedObject var model: ExploreModel
    @EnvironmentObject var app: AppModel
    @FocusState private var focused: Bool

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Explore").font(.largeTitle.weight(.heavy)).padding(.horizontal, 16)

                Button { app.triviaCode = nil; app.showTrivia = true } label: {
                    HStack(spacing: 14) {
                        Text("🎮").font(.largeTitle)
                        VStack(alignment: .leading, spacing: 2) {
                            HStack { Text("Trivia Party").font(.headline); PlusChip(compact: true) }
                            Text("Join a movie and TV quiz on the TV with the room code.").font(.caption).foregroundStyle(Theme.muted)
                        }
                        Spacer()
                        Text("→").foregroundStyle(Theme.yellow)
                    }
                    .padding(16).background(Theme.card, in: RoundedRectangle(cornerRadius: 20))
                }.buttonStyle(.plain).padding(.horizontal, 16)

                Card {
                    HStack {
                        Image(systemName: "sparkles").foregroundStyle(Theme.yellow)
                        Text("TTT Suggestions").font(.headline)
                        PlusChip()
                    }
                    Text("Ask for a mood, genre or vibe.").font(.caption).foregroundStyle(Theme.muted)
                    TTTField(placeholder: "Something scary and binge-worthy…", text: $model.prompt, axis: .vertical)
                        .lineLimit(2...4).focused($focused).submitLabel(.send)
                        .onSubmit { focused = false; model.askAi() }
                    HStack(spacing: 10) {
                        let ok = !model.prompt.trimmingCharacters(in: .whitespaces).isEmpty && !model.loading
                        Button("Get suggestions") { focused = false; model.askAi() }.buttonStyle(YellowButton(enabled: ok)).disabled(!ok)
                        Button("✨ For me") { focused = false; model.suggestForMe() }.buttonStyle(OutlineButton()).disabled(model.loading)
                    }
                }

                if model.loading { ProgressView().tint(Theme.yellow).frame(maxWidth: .infinity).padding() }
                if let e = model.error { Text(e).font(.callout).foregroundStyle(Theme.muted).padding(.horizontal, 16) }

                Text(model.results.isEmpty ? "Trending this week" : model.heading).font(.title3.bold()).padding(.horizontal, 16)
                PosterGrid(items: model.results.isEmpty ? model.trending : model.results) { app.push(.of(type: $0.mediaType ?? "tv", id: $0.id), on: .explore) }
            }.padding(.vertical, 12)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(Theme.bg)
        .toolbar(.hidden, for: .navigationBar)
        .task { await model.loadTrending() }
    }
}

struct SearchView: View {
    @ObservedObject var model: ExploreModel
    @EnvironmentObject var app: AppModel

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if model.searching { ProgressView().tint(Theme.yellow).frame(maxWidth: .infinity).padding() }
                if let e = model.searchError { Text(e).foregroundStyle(Theme.muted).padding(.horizontal, 16) }
                if model.query.trimmingCharacters(in: .whitespaces).count >= 2, !model.searching, model.searchResults.isEmpty, model.searchError == nil {
                    Text("No results for “\(model.query)”.").foregroundStyle(Theme.muted).padding(.horizontal, 16)
                }
                PosterGrid(items: model.searchResults) { app.push(.of(type: $0.mediaType ?? "tv", id: $0.id), on: .search) }
            }.padding(.vertical, 8)
        }
        .background(Theme.bg)
        .navigationTitle("Search")
        .searchable(text: Binding(get: { model.query }, set: { model.search($0) }), placement: .navigationBarDrawer(displayMode: .always), prompt: "Shows and movies")
        .onAppear { Analytics.screen("/search") }
    }
}

struct PosterGrid: View {
    let items: [TmdbItem]
    let onTap: (TmdbItem) -> Void
    var body: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 104), spacing: 10)], spacing: 14) {
            ForEach(items) { item in
                Button { onTap(item) } label: {
                    VStack(alignment: .leading, spacing: 4) {
                        Poster(path: item.posterPath)
                        Text(item.displayName).font(.caption).lineLimit(1)
                        if !item.year.isEmpty { Text(item.year).font(.caption2).foregroundStyle(Theme.muted) }
                    }
                }.buttonStyle(.plain)
            }
        }.padding(.horizontal, 16)
    }
}
