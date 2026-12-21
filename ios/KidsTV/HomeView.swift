import SwiftUI

struct HomeView: View {
    @EnvironmentObject var store: Store
    @Environment(\.horizontalSizeClass) private var sizeClass
    @State private var focusID: String?
    @State private var gate = Gate()
    @State private var showAdd = false
    @State private var showOnline = false
    @State private var toast: String?

    private var cardW: CGFloat { sizeClass == .regular ? 270 : 190 }
    private var cardH: CGFloat { cardW * 1.45 }

    private var current: Show? {
        let v = store.visible
        return v.first { $0.id == focusID } ?? v.first
    }

    var body: some View {
        ZStack {
            LinearGradient(colors: [(current?.color ?? .indigo).opacity(0.85), Color(white: 0.04)],
                           startPoint: .top, endPoint: .bottom)
                .ignoresSafeArea()
                .animation(.easeInOut(duration: 0.4), value: current?.id)

            VStack(alignment: .leading, spacing: 0) {
                topBar
                Spacer(minLength: 12)
                hero
                posterRow
            }
            .padding(.bottom, 24)

            if let t = toast {
                VStack {
                    Spacer()
                    Text(t).font(.callout.weight(.semibold)).foregroundStyle(.white)
                        .padding(.horizontal, 20).padding(.vertical, 12).glassCapsule(interactive: false)
                        .padding(.bottom, 40)
                }
                .transition(.opacity)
            }
        }
        .navigationBarHidden(true)
        .parentGate($gate)
        .sheet(isPresented: $showAdd) { AddShowSheet().environmentObject(store) }
        .sheet(isPresented: $showOnline) { OnlineListSheet(onResult: say).environmentObject(store) }
    }

    private func say(_ s: String) {
        guard !s.isEmpty else { return }
        withAnimation { toast = s }
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) { withAnimation { toast = nil } }
    }

    private var topBar: some View {
        HStack {
            Text("Kids TV").font(.system(size: 34, weight: .heavy, design: .rounded)).foregroundStyle(.white)
            Spacer()
            GlassGroup(spacing: 16) {
                HStack(spacing: 10) {
                    GlassButton(systemImage: "globe", title: store.lang == "sr" ? "SR" : "EN") {
                        store.lang = store.lang == "sr" ? "en" : "sr"
                    }
                    GlassButton(systemImage: "plus", title: nil) { gate.ask { showAdd = true } }
                    GlassButton(systemImage: "link", title: nil) { gate.ask { showOnline = true } }
                }
            }
        }
        .padding(.horizontal, 24)
        .padding(.top, 8)
    }

    private var hero: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(store.lang == "sr" ? "SRPSKI" : "ENGLISH" + (current.map { $0.year > 0 ? "  •  \($0.year)" : "" } ?? ""))
                .font(.subheadline.weight(.bold)).tracking(2).foregroundStyle(.white.opacity(0.8))
            Text(current?.title(store.lang) ?? "")
                .font(.system(size: sizeClass == .regular ? 64 : 40, weight: .heavy, design: .rounded))
                .foregroundStyle(.white).lineLimit(2).minimumScaleFactor(0.6)
                .shadow(radius: 8)
        }
        .padding(.horizontal, 24).padding(.bottom, 16)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var posterRow: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(spacing: 18) {
                ForEach(store.visible) { show in
                    NavigationLink {
                        EpisodesView(show: show)
                    } label: {
                        PosterCard(show: show, width: cardW, height: cardH)
                    }
                    .buttonStyle(.plain)
                    .id(show.id)
                    .contextMenu {
                        if show.custom {
                            Button(role: .destructive) { gate.ask { store.removeCustom(show) } } label: {
                                Label("Remove", systemImage: "trash")
                            }
                        }
                    }
                }
            }
            .scrollTargetLayout()
            .padding(.horizontal, 24)
            .padding(.vertical, 20)
        }
        .scrollPosition(id: $focusID)
        .scrollTargetBehavior(.viewAligned)
        .frame(height: cardH + 40)
    }
}

struct PosterCard: View {
    @EnvironmentObject var store: Store
    let show: Show
    let width: CGFloat
    let height: CGFloat

    var body: some View {
        let list = show.list(store.lang) ?? ""
        ZStack(alignment: .bottomLeading) {
            if let img = store.covers[list] {
                Image(uiImage: img).resizable().scaledToFill()
                    .frame(width: width, height: height).clipped()
            } else {
                LinearGradient(colors: [show.color.opacity(0.95), show.color.opacity(0.45)],
                               startPoint: .topLeading, endPoint: .bottomTrailing)
            }
            LinearGradient(colors: [.clear, .black.opacity(0.75)], startPoint: .center, endPoint: .bottom)
            VStack(alignment: .leading, spacing: 2) {
                Text(show.title(store.lang)).font(.headline.weight(.heavy)).foregroundStyle(.white).lineLimit(2)
                if show.year > 0 { Text(String(show.year)).font(.caption).foregroundStyle(.white.opacity(0.8)) }
            }
            .padding(.horizontal, 14).padding(.vertical, 10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .glassRect(16)
            .padding(10)
        }
        .frame(width: width, height: height)
        .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
        .shadow(color: .black.opacity(0.35), radius: 12, y: 8)
        .task(id: list) { if !list.isEmpty { await store.loadCover(list) } }
    }
}
