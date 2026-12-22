import Foundation
import Supabase
import SwiftUI

/// Trivia Party, wire-compatible with the website (src/lib/trivia/types.ts + room.ts) and Trivia.kt:
/// one Supabase Realtime channel "trivia:<CODE>", the host broadcasts "state", phones send "hello" and
/// "answer", presence = who is in the room. The iPhone joins games; hosting is on the TV or tvtime.online/party.
enum Trivia {
    static let codeChars = Array("ABCDEFGHJKMNPQRSTUVWXYZ") // no I, L, O: easy to read out loud

    /// Answer colours + shapes, so colour is never the only cue (same order as the web).
    static let optionColors: [Color] = [Color(hex: 0x338CED), Color(hex: 0xE76624), Color(hex: 0x00A888), Color(hex: 0xD28E05)]
    static let optionShapes = ["▲", "◆", "●", "■"]
    private static let playerColors: [Color] = [Color(hex: 0x338CED), Color(hex: 0xE76624), Color(hex: 0x00A888), Color(hex: 0xD28E05), Color(hex: 0xE24D8B), Color(hex: 0x9887EF)]

    static func cleanCode(_ v: String) -> String { String(v.uppercased().filter { codeChars.contains($0) }.prefix(4)) }

    /// Same hash as colorFor() on the web, so a player has the same colour on every screen.
    static func colorFor(_ id: String) -> Color {
        var h: UInt64 = 0
        for u in id.utf16 { h = (h &* 31 &+ UInt64(u)) & 0xFFFF_FFFF }
        return playerColors[Int(h % UInt64(playerColors.count))]
    }

    // MARK: Messages (field names match the web's HostState / AnswerMsg)

    struct PublicQuestion: Codable, Hashable { var kind: String?; var prompt: String; var image: String?; var blur: Bool?; var options: [String] }
    struct Standing: Codable, Hashable, Identifiable { var id: String; var name: String; var color: String?; var score: Int; var delta: Int?; var choice: Int? }
    struct Reveal: Codable, Hashable { var answer: Int; var counts: [Int]? }
    struct HostState: Codable, Hashable {
        var phase: String // lobby | question | reveal | final
        var pack: String?
        var title: String?
        var index: Int
        var total: Int
        var question: PublicQuestion?
        var durationMs: Double?
        var remainingMs: Double?
        var answered: Int?
        var reveal: Reveal?
        var standings: [Standing]?
    }
    struct AnswerMsg: Codable { let id: String; let index: Int; let choice: Int }
    struct Hello: Codable { let id: String }
}

extension Color {
    init(hex: UInt32) { self.init(red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255) }
}

/// Phone controller, same flow as src/app/play/page.tsx and TriviaPlayViewModel.kt.
@MainActor
final class TriviaPlayModel: ObservableObject {
    enum Status { case form, joining, joined, notFound, error }

    @Published var code: String
    @Published var name: String
    @Published var status: Status = .form
    @Published var host: Trivia.HostState?
    @Published var picked: (index: Int, choice: Int)?
    @Published var deadline = Date()

    let me: String
    private var channel: RealtimeChannelV2?
    private var listener: Task<Void, Never>?

    init(code: String?, accountName: String) {
        let d = UserDefaults.standard
        if let id = d.string(forKey: "trivia.player") { me = id } else { me = UUID().uuidString.lowercased(); d.set(me, forKey: "trivia.player") }
        self.code = Trivia.cleanCode(code ?? "")
        self.name = String((d.string(forKey: "trivia.name") ?? accountName).prefix(16))
    }

    func join() {
        let code = Trivia.cleanCode(code)
        let name = String(name.trimmingCharacters(in: .whitespaces).prefix(16))
        guard code.count == 4, !name.isEmpty else { return }
        UserDefaults.standard.set(name, forKey: "trivia.name")
        status = .joining
        Task {
            await leave()
            let ch = Backend.supabase.channel("trivia:\(code)") {
                $0.broadcast.receiveOwnBroadcasts = false
                $0.broadcast.acknowledgeBroadcasts = false
                $0.presence.key = me
            }
            let states = ch.broadcastStream(event: "state")
            listener = Task { [weak self] in
                for await msg in states {
                    guard let payload = msg["payload"],
                          let data = try? JSONEncoder().encode(payload),
                          let h = try? JSONDecoder().decode(Trivia.HostState.self, from: data) else { continue }
                    await MainActor.run {
                        guard let self else { return }
                        self.status = .joined
                        self.host = h
                        if h.phase == "question" { self.deadline = Date().addingTimeInterval((h.remainingMs ?? 20000) / 1000) }
                    }
                }
            }
            await ch.subscribe()
            do {
                try await ch.track(["name": name])
                try await ch.broadcast(event: "hello", message: Trivia.Hello(id: me))
            } catch {
                status = .error
                return
            }
            channel = ch
            try? await Task.sleep(for: .seconds(6))
            if host == nil, status == .joining { status = .notFound; await leave() }
        }
    }

    func answer(_ choice: Int) {
        guard let h = host, h.phase == "question", picked?.index != h.index else { return }
        picked = (h.index, choice)
        let msg = Trivia.AnswerMsg(id: me, index: h.index, choice: choice)
        Task { try? await channel?.broadcast(event: "answer", message: msg) }
    }

    func leave() async {
        listener?.cancel(); listener = nil
        if let ch = channel {
            await ch.unsubscribe()
            await Backend.supabase.removeChannel(ch)
        }
        channel = nil
    }

    func reset() {
        Task { await leave() }
        host = nil; picked = nil; status = .form
    }
}
