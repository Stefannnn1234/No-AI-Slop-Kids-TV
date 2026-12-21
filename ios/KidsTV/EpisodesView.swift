import SwiftUI

struct EpisodesView: View {
    @EnvironmentObject var store: Store
    let show: Show
    @State private var episodes: [Episode] = []
    @State private var loading = true
    @State private var play: PlayRequest?

    struct PlayRequest: Identifiable {
        let id = UUID()
        let ids: [String]
    }

    var body: some View {
        let list = show.list(store.lang) ?? ""
        ZStack {
            LinearGradient(colors: [show.color.opacity(0.8), Color(white: 0.04)], startPoint: .top, endPoint: .bottom)
                .ignoresSafeArea()
            if loading {
                ProgressView(store.lang == "sr" ? "Učitavam epizode..." : "Loading episodes...")
                    .tint(.white).foregroundStyle(.white)
            } else if episodes.isEmpty {
                VStack(spacing: 8) {
                    Text(store.lang == "sr" ? "Nema epizoda. Probaj ponovo kasnije." : "No episodes found. Try again later.")
                    if !YouTubeList.lastError.isEmpty {
                        Text(YouTubeList.lastError).font(.footnote).foregroundStyle(.white.opacity(0.7))
                    }
                }
                .foregroundStyle(.white).padding()
            } else {
                ScrollView {
                    GlassGroup(spacing: 12) {
                        LazyVStack(spacing: 12) {
                            ForEach(Array(episodes.enumerated()), id: \.element.id) { i, ep in
                                Button { play = PlayRequest(ids: Array(episodes[i...].prefix(200)).map { $0.id }) } label: {
                                    EpisodeRow(index: i, episode: ep)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                    .padding(16)
                }
            }
        }
        .navigationTitle(show.title(store.lang))
        .navigationBarTitleDisplayMode(.large)
        .toolbarColorScheme(.dark, for: .navigationBar)
        .task(id: list) {
            loading = true
            YouTubeList.lastError = ""
            episodes = EpisodeFilter.apply(await YouTubeList.fetch(list), to: show)
            loading = false
        }
        .fullScreenCover(item: $play) { r in
            PlayerScreen(ids: r.ids)
        }
    }
}

struct EpisodeRow: View {
    let index: Int
    let episode: Episode

    var body: some View {
        HStack(spacing: 14) {
            AsyncImage(url: URL(string: "https://i.ytimg.com/vi/\(episode.id)/mqdefault.jpg")) { phase in
                switch phase {
                case .success(let img): img.resizable().scaledToFill()
                default: Color.white.opacity(0.1)
                }
            }
            .frame(width: 140, height: 79)
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

            VStack(alignment: .leading, spacing: 4) {
                Text(episode.title).font(.headline).foregroundStyle(.white).lineLimit(2).multilineTextAlignment(.leading)
                Text("\(index + 1)" + (episode.duration.isEmpty ? "" : "  •  \(episode.duration)"))
                    .font(.subheadline).foregroundStyle(.white.opacity(0.75))
            }
            Spacer(minLength: 0)
            Image(systemName: "play.fill").foregroundStyle(.white.opacity(0.9))
        }
        .padding(10)
        .glassRect(20, interactive: true)
    }
}
