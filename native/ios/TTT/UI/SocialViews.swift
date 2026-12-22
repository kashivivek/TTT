import SwiftUI

/// "Your review": stars + text, saved to user_ratings (ReviewEditor.tsx).
struct ReviewSection: View {
    @ObservedObject var m: TitleModel
    var body: some View {
        Card {
            if m.reviewSaved && (m.rating > 0 || !m.review.isEmpty) {
                HStack {
                    Text("Your review").font(.headline)
                    Spacer()
                    Button("Edit") { m.reviewSaved = false }
                }
                if m.rating > 0 { StarRow(rating: m.rating, size: 26) }
                if !m.review.isEmpty { Text(m.review) }
            } else {
                Text("Rate and review").font(.headline)
                StarRow(rating: m.rating, size: 40) { m.rating = $0 }
                TTTField(placeholder: "Share your thoughts...", text: Binding(get: { m.review }, set: { m.review = String($0.prefix(MAX_COMMENT)) }), axis: .vertical)
                    .lineLimit(3...8)
                HStack {
                    Text("You can change it anytime.").font(.caption).foregroundStyle(Theme.muted)
                    Spacer()
                    let ok = !m.busy && (m.rating > 0 || !m.review.trimmingCharacters(in: .whitespaces).isEmpty)
                    Button("Save review") { m.saveReview() }.buttonStyle(YellowButton(enabled: ok)).disabled(!ok)
                }
            }
        }
    }
}

/// Community comments with reactions, spoilers, delete and report (CommunityTab.tsx).
struct CommunitySection: View {
    @ObservedObject var m: TitleModel
    @State private var draft = ""
    @State private var spoiler = false
    @State private var nameDraft = ""
    @State private var revealed: Set<String> = []
    @State private var deleting: Comment?
    @State private var reporting: Comment?
    @State private var reason = ""

    var body: some View {
        VStack(spacing: 10) {
            Card {
                if m.publicName == "" {
                    Text("Pick a display name").font(.headline)
                    Text("This is how other viewers will see you. Your email is never shown.").font(.caption).foregroundStyle(Theme.muted)
                    HStack {
                        TTTField(placeholder: "e.g. BingeQueen", text: Binding(get: { nameDraft }, set: { nameDraft = String($0.prefix(40)) }))
                        Button("Save") { m.savePublicName(nameDraft) }.buttonStyle(YellowButton(enabled: !nameDraft.isEmpty)).disabled(nameDraft.isEmpty || m.busy)
                    }
                } else {
                    Text("Join the discussion").font(.headline)
                    TTTField(placeholder: "What did you think of this title?", text: Binding(get: { draft }, set: { draft = String($0.prefix(MAX_COMMENT)) }), axis: .vertical)
                        .lineLimit(3...8)
                    HStack {
                        Toggle(isOn: $spoiler) { Text("Contains spoilers").font(.caption) }.toggleStyle(CheckboxStyle())
                        Spacer()
                        let ok = !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !m.busy
                        Button("Post") { m.postComment(draft, spoiler: spoiler) { draft = ""; spoiler = false } }
                            .buttonStyle(YellowButton(enabled: ok)).disabled(!ok)
                    }
                }
            }

            if let list = m.comments {
                if list.isEmpty { Text("No comments yet. Be the first to post.").foregroundStyle(Theme.muted).padding() }
                ForEach(list) { c in commentCard(c) }
            } else {
                Text("Loading comments...").foregroundStyle(Theme.muted).padding()
            }
        }
        .confirmationDialog("Delete this comment?", isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } }), titleVisibility: .visible) {
            Button("Delete", role: .destructive) { if let c = deleting { m.deleteComment(c) }; deleting = nil }
        }
        .alert("Report this comment", isPresented: Binding(get: { reporting != nil }, set: { if !$0 { reporting = nil } })) {
            TextField("Spam, abuse, spoiler without tag…", text: $reason)
            Button("Report") { if let c = reporting { m.report(c, reason: reason) }; reason = ""; reporting = nil }
            Button("Cancel", role: .cancel) { reporting = nil }
        }
    }

    private func commentCard(_ c: Comment) -> some View {
        let mine = c.userId == m.userId
        return Card {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(c.author + (mine ? "  (you)" : "")).font(.subheadline.weight(.semibold))
                    Text(Dates.parse(c.createdAt)?.formatted(date: .abbreviated, time: .shortened) ?? "").font(.caption2).foregroundStyle(Theme.muted)
                }
                Spacer()
                Button(mine ? "Delete" : "Report") { if mine { deleting = c } else { reporting = c } }.font(.caption).foregroundStyle(Theme.muted)
            }
            if c.spoiler && !mine && !revealed.contains(c.id) {
                Button { revealed.insert(c.id) } label: {
                    Text("⚠️ Spoiler — tap to reveal").foregroundStyle(Theme.muted).frame(maxWidth: .infinity).padding(12)
                        .background(Color.black.opacity(0.3), in: RoundedRectangle(cornerRadius: 12))
                }.buttonStyle(.plain)
            } else {
                Text(c.text)
            }
            HStack(spacing: 6) {
                ForEach(REACTIONS, id: \.id) { r in
                    let n = c.counts[r.id] ?? 0
                    let on = c.mine == r.id
                    Button { m.react(c, r.id) } label: {
                        Text(n > 0 ? "\(r.emoji) \(n)" : r.emoji).font(.caption)
                            .padding(.horizontal, 12).padding(.vertical, 6)
                            .background(on ? Theme.yellow.opacity(0.1) : .clear, in: Capsule())
                            .overlay(Capsule().strokeBorder(on ? Theme.yellow : Color.white.opacity(0.12)))
                    }.buttonStyle(.plain)
                }
            }
        }
    }
}

/// "How did this episode make you feel?" (EmotionMatrix.tsx), with "Snooze for 1 week".
struct EmotionSheet: View {
    let onAnswer: (String?) -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("How did this episode make you feel?").font(.headline)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 4), spacing: 10) {
                ForEach(EMOTIONS, id: \.label) { e in
                    Button { onAnswer(e.label) } label: {
                        VStack(spacing: 4) {
                            Text(e.emoji).font(.system(size: 30))
                            Text(e.label).font(.caption2).foregroundStyle(Theme.muted)
                        }.frame(maxWidth: .infinity).padding(.vertical, 10)
                            .background(Color.white.opacity(0.06), in: RoundedRectangle(cornerRadius: 14))
                    }.buttonStyle(.plain)
                }
            }
            Button("Snooze for 1 week") { onAnswer("snooze") }.foregroundStyle(Theme.muted).frame(maxWidth: .infinity)
        }
        .padding(20)
        .presentationBackground(Theme.card)
    }
}

struct CountryPicker: View {
    let codes: [String]
    let current: String?
    let onPick: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List(codes, id: \.self) { code in
                Button {
                    onPick(code); dismiss()
                } label: {
                    HStack {
                        Text(Countries.flag(code)).font(.title3)
                        Text(Countries.name(code)).fontWeight(code == current ? .bold : .regular)
                        Spacer()
                        if code == current { Image(systemName: "checkmark").foregroundStyle(Theme.yellow) }
                    }
                }.foregroundStyle(Theme.text)
            }
            .navigationTitle("Where are you watching?")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}
