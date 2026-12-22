import SwiftUI

/// Join a Trivia Party from the iPhone (native version of /play, like PhoneTrivia.kt).
struct TriviaJoinView: View {
    @StateObject private var m: TriviaPlayModel
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    init(code: String?) {
        _m = StateObject(wrappedValue: TriviaPlayModel(code: code, accountName: ProfileRepo.displayName()))
    }

    var body: some View {
        NavigationStack {
            Group {
                if let h = m.host, m.status == .joined { game(h) } else { form }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Theme.bg.ignoresSafeArea())
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { Task { await m.leave() }; dismiss() } } }
        }
        .onAppear {
            Analytics.screen("/play")
            if m.code.count == 4, !m.name.isEmpty { m.join() }
        }
        .onDisappear { Task { await m.leave() } }
    }

    private var form: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("TTT TRIVIA PARTY").font(.caption.bold()).foregroundStyle(Theme.yellow)
                Text("Join the game").font(.largeTitle.weight(.black))
                Text("Room code (on the TV)").font(.subheadline).foregroundStyle(Theme.muted)
                TextField("ABCD", text: Binding(get: { m.code }, set: { m.code = Trivia.cleanCode($0) }))
                    .font(.system(size: 40, weight: .black, design: .monospaced)).multilineTextAlignment(.center)
                    .textInputAutocapitalization(.characters).autocorrectionDisabled()
                    .padding(12).background(Color.black.opacity(0.25), in: RoundedRectangle(cornerRadius: 14))
                Text("Your name").font(.subheadline).foregroundStyle(Theme.muted)
                TTTField(placeholder: "Your name", text: Binding(get: { m.name }, set: { m.name = String($0.prefix(16)) }))
                    .submitLabel(.join).onSubmit { m.join() }
                switch m.status {
                case .notFound: errorBox("No game found with that code. Check the code on the TV.")
                case .error: errorBox("Couldn't connect. Check your internet and try again.")
                default: EmptyView()
                }
                let ok = m.code.count == 4 && !m.name.trimmingCharacters(in: .whitespaces).isEmpty && m.status != .joining
                Button { m.join() } label: {
                    Text(m.status == .joining ? "Joining…" : "Join").font(.title3.weight(.black)).frame(maxWidth: .infinity, minHeight: 34)
                }.buttonStyle(YellowButton(enabled: ok)).disabled(!ok)

                Card {
                    Text("Hosting a game?").font(.headline)
                    Text("Open TTT on your Android TV, or go to tvtime.online/party on a TV or laptop. Friends join with the code.")
                        .font(.caption).foregroundStyle(Theme.muted)
                    Button("Open tvtime.online/party") { openURL(URL(string: Config.siteURL + "/party")!) }.font(.subheadline.weight(.semibold))
                }.padding(.horizontal, -16).padding(.top, 10)
            }.padding(20)
        }
    }

    private func errorBox(_ text: String) -> some View {
        Text(text).font(.callout).foregroundStyle(Theme.error).padding(12).frame(maxWidth: .infinity, alignment: .leading)
            .background(Theme.error.opacity(0.1), in: RoundedRectangle(cornerRadius: 12))
    }

    @ViewBuilder private func game(_ h: Trivia.HostState) -> some View {
        let mine = h.standings?.first { $0.id == m.me }
        switch h.phase {
        case "lobby":
            center("🎬", "You're in!", "Look at the TV. The game starts when the host is ready.")
        case "question":
            question(h)
        case "reveal":
            let answer = h.reveal?.answer ?? -1
            let myChoice = m.picked?.index == h.index ? m.picked?.choice : nil
            let right = myChoice != nil && myChoice == answer
            center(right ? "🎉" : myChoice == nil ? "⏱️" : "😬",
                   right ? "Correct!" : myChoice == nil ? "Too slow" : "Not this time",
                   right ? "+\(mine?.delta ?? 0) points" : h.question.flatMap { answer >= 0 && answer < $0.options.count ? "Answer: \($0.options[answer])" : nil } ?? "")
                .background((right ? Color.green : Color.red).opacity(0.15).ignoresSafeArea())
        default:
            let rank = (h.standings ?? []).firstIndex { $0.id == m.me }
            center("🏆", rank.map { "You finished #\($0 + 1)" } ?? "Game over",
                   (mine.map { "\($0.score.formatted()) points\n\n" } ?? "") + "The host can start another round. Stay on this screen.")
        }
    }

    private func question(_ h: Trivia.HostState) -> some View {
        let locked = m.picked?.index == h.index
        return VStack(spacing: 16) {
            HStack {
                Text("Question \(h.index + 1) of \(h.total)").font(.subheadline).foregroundStyle(Theme.muted)
                Spacer()
                TimelineView(.periodic(from: .now, by: 0.5)) { _ in
                    Text("\(max(0, Int(ceil(m.deadline.timeIntervalSinceNow))))s").font(.headline.monospacedDigit()).foregroundStyle(Theme.yellow)
                }
            }
            if let q = h.question { Text(q.prompt).font(.title3.bold()).multilineTextAlignment(.center) }
            if locked {
                Spacer()
                Text("🔒").font(.system(size: 60))
                Text("Locked in").font(.title2.weight(.black))
                Text("Waiting for everyone…").foregroundStyle(Theme.muted)
                Spacer()
            } else {
                LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 12) {
                    ForEach(Array((h.question?.options ?? []).enumerated()), id: \.offset) { i, option in
                        Button {
                            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                            m.answer(i)
                        } label: {
                            VStack(spacing: 8) {
                                Text(Trivia.optionShapes[i % 4]).font(.title)
                                Text(option).font(.headline).multilineTextAlignment(.center).lineLimit(3)
                            }
                            .foregroundStyle(.white).frame(maxWidth: .infinity, minHeight: 130).padding(8)
                            .background(Trivia.optionColors[i % 4], in: RoundedRectangle(cornerRadius: 18))
                        }.buttonStyle(.plain)
                    }
                }
                Spacer()
            }
        }.padding(20)
    }

    private func center(_ emoji: String, _ title: String, _ body: String) -> some View {
        VStack(spacing: 12) {
            Text(emoji).font(.system(size: 64))
            Text(title).font(.largeTitle.weight(.black)).multilineTextAlignment(.center)
            Text(body).foregroundStyle(Theme.muted).multilineTextAlignment(.center)
        }.padding(24).frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}
