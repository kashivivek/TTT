import SwiftUI

/// Same palette as the website (tailwind.config.ts) and TttColors on Android.
enum Theme {
    static let bg = Color(hex: 0x141414)
    static let card = Color(hex: 0x1F1F1F)
    static let cardHigh = Color(hex: 0x2A2A2A)
    static let yellow = Color(hex: 0xFFD200)
    static let text = Color(hex: 0xF5F5F5)
    static let muted = Color(hex: 0xA3A3A3)
    static let error = Color(hex: 0xF87171)
}

struct YellowButton: ButtonStyle {
    var enabled = true
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.body.bold())
            .foregroundStyle(.black)
            .padding(.horizontal, 18).padding(.vertical, 11)
            .background(Theme.yellow.opacity(enabled ? (configuration.isPressed ? 0.8 : 1) : 0.4), in: Capsule())
    }
}

struct OutlineButton: ButtonStyle {
    var active = false
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.body.weight(.semibold))
            .foregroundStyle(active ? Theme.yellow : Theme.text)
            .padding(.horizontal, 16).padding(.vertical, 10)
            .background(Capsule().strokeBorder(active ? Theme.yellow : Color.white.opacity(0.2)))
            .opacity(configuration.isPressed ? 0.7 : 1)
    }
}

struct SectionTitle: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View {
        Text(text).font(.title3.bold()).foregroundStyle(Theme.text)
            .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 16).padding(.top, 20).padding(.bottom, 8)
    }
}

/// TMDB image with a dark placeholder.
struct Poster: View {
    let path: String?
    var size = "w342"
    var ratio: CGFloat = 2 / 3
    var body: some View {
        Color.clear.aspectRatio(ratio, contentMode: .fit)
            .overlay {
                AsyncImage(url: Backend.image(path, size)) { phase in
                    if let img = phase.image { img.resizable().scaledToFill() } else { Theme.card }
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 10))
    }
}

struct PosterRow<Item: Identifiable>: View {
    let items: [Item]
    let poster: (Item) -> String?
    let title: (Item) -> String
    var subtitle: (Item) -> String? = { _ in nil }
    let onTap: (Item) -> Void

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(alignment: .top, spacing: 10) {
                ForEach(items) { item in
                    Button { onTap(item) } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            Poster(path: poster(item)).frame(width: 104)
                            Text(title(item)).font(.caption).foregroundStyle(Theme.text).lineLimit(1)
                            if let s = subtitle(item) { Text(s).font(.caption2).foregroundStyle(Theme.yellow).lineLimit(1) }
                        }.frame(width: 104)
                    }.buttonStyle(.plain)
                }
            }.padding(.horizontal, 16)
        }
    }
}

/// Gold "★ PLUS · Free for a limited time" chip (PlusBadge on the web). Tapping explains Plus; nothing is locked.
struct PlusChip: View {
    var compact = false
    @State private var open = false
    var body: some View {
        Button { open = true } label: {
            HStack(spacing: 6) {
                Text("★ PLUS").font(.system(size: 10, weight: .heavy)).foregroundStyle(.black)
                    .padding(.horizontal, 5).background(Theme.yellow, in: Capsule())
                if !compact { Text(Plus.offer).font(.system(size: 11, weight: .bold)).foregroundStyle(Theme.yellow) }
            }
            .padding(.horizontal, 8).padding(.vertical, 3)
            .background(Theme.yellow.opacity(0.12), in: Capsule())
            .overlay(Capsule().strokeBorder(Theme.yellow.opacity(0.4)))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(Plus.name): \(Plus.offer). Learn more")
        .alert(Plus.sheetTitle, isPresented: $open) {
            Button("Enjoy it free", role: .cancel) {}
        } message: {
            Text(Plus.sheetBody + "\n\n" + Plus.features.map { "\($0.0): \($0.1)" }.joined(separator: "\n"))
        }
    }
}

/// Gold stars with half steps (StarRating.tsx). With onChange, the left half of a star gives .5.
struct StarRow: View {
    let rating: Double
    var size: CGFloat = 36
    var onChange: ((Double) -> Void)?

    var body: some View {
        HStack(spacing: 2) {
            ForEach(0..<5, id: \.self) { i in
                let fill = min(max(rating - Double(i), 0), 1)
                ZStack {
                    Image(systemName: "star.fill").foregroundStyle(Theme.muted.opacity(0.4))
                    Image(systemName: fill >= 1 ? "star.fill" : fill >= 0.5 ? "star.leadinghalf.filled" : "star")
                        .foregroundStyle(fill > 0 ? Theme.yellow : .clear)
                    if let onChange {
                        HStack(spacing: 0) {
                            Color.clear.contentShape(Rectangle()).onTapGesture { onChange(Double(i) + 0.5) }
                                .accessibilityLabel("\(Double(i) + 0.5) stars")
                            Color.clear.contentShape(Rectangle()).onTapGesture { onChange(Double(i) + 1) }
                                .accessibilityLabel("\(i + 1) stars")
                        }
                    }
                }
                .font(.system(size: size * 0.7))
                .frame(width: size, height: size)
            }
            if onChange != nil || rating > 0 {
                Text(rating == 0 ? "No rating" : String(format: "%.1f / 5", rating)).font(.caption).foregroundStyle(Theme.muted).padding(.leading, 6)
            }
        }
    }
}

struct Card<Content: View>: View {
    @ViewBuilder let content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 10) { content }
            .padding(16).frame(maxWidth: .infinity, alignment: .leading)
            .background(Theme.card, in: RoundedRectangle(cornerRadius: 14))
            .padding(.horizontal, 16)
    }
}

/// Dark text field matching the Android/web fields.
struct TTTField: View {
    let placeholder: String
    @Binding var text: String
    var secure = false
    var axis: Axis = .horizontal
    var body: some View {
        Group {
            if secure { SecureField(placeholder, text: $text) }
            else { TextField(placeholder, text: $text, axis: axis) }
        }
        .padding(12)
        .background(Color.black.opacity(0.25), in: RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(Color.white.opacity(0.15)))
        .foregroundStyle(Theme.text)
    }
}
