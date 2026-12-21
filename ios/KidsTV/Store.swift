import SwiftUI

@MainActor
final class Store: ObservableObject {
    @Published var shows: [Show] = []
    @Published var lang: String = UserDefaults.standard.string(forKey: "lang") ?? "sr" {
        didSet { UserDefaults.standard.set(lang, forKey: "lang") }
    }
    @Published var covers: [String: UIImage] = [:]
    @Published var remoteURL: String = UserDefaults.standard.string(forKey: "remote_url") ?? ""

    private let d = UserDefaults.standard

    var visible: [Show] { shows.filter { $0.list(lang) != nil } }

    init() {
        reload()
        Task { await syncRemote() }
    }

    func reload() {
        var all: [Show] = []
        if let u = Bundle.main.url(forResource: "shows", withExtension: "json"), let data = try? Data(contentsOf: u) {
            all += ShowParser.parse(data, custom: false)
        }
        if let saved = d.data(forKey: "custom") { all += ShowParser.parse(saved, custom: true) }
        if let cache = d.data(forKey: "remote_cache") { all += ShowParser.parse(cache, custom: false) }
        shows = all
    }

    func addCustom(name: String, list: String, language: String) {
        var arr = (try? JSONSerialization.jsonObject(with: d.data(forKey: "custom") ?? Data("[]".utf8))) as? [[String: Any]] ?? []
        var o: [String: Any] = ["title_en": name, "title_sr": name, "year": 0, "color": "#5C6BC0"]
        if language != "sr" { o["en"] = ["playlist": list] }
        if language != "en" { o["sr"] = ["playlist": list] }
        arr.append(o)
        if let data = try? JSONSerialization.data(withJSONObject: arr) { d.set(data, forKey: "custom") }
        reload()
    }

    func removeCustom(_ show: Show) {
        var arr = (try? JSONSerialization.jsonObject(with: d.data(forKey: "custom") ?? Data("[]".utf8))) as? [[String: Any]] ?? []
        arr.removeAll { ($0["title_en"] as? String) == show.titleEn }
        if let data = try? JSONSerialization.data(withJSONObject: arr) { d.set(data, forKey: "custom") }
        reload()
    }

    func setRemote(_ url: String) async -> String {
        d.set(url, forKey: "remote_url")
        d.removeObject(forKey: "remote_cache")
        remoteURL = url
        reload()
        return await syncRemote(say: true)
    }

    @discardableResult
    func syncRemote(say: Bool = false) async -> String {
        guard let u = URL(string: remoteURL), remoteURL.hasPrefix("https://") else { return "" }
        do {
            let (data, _) = try await URLSession.shared.data(from: u)
            let n = ShowParser.parse(data, custom: false).count
            if n == 0 { return "No shows found at that link." }
            d.set(data, forKey: "remote_cache")
            reload()
            return "Synced \(n) shows"
        } catch {
            return "Couldn't download the list."
        }
    }

    // MARK: covers: thumbnail of the first video of the show's source

    func loadCover(_ list: String) async {
        if covers[list] != nil { return }
        var vid = d.string(forKey: "cov_" + list) ?? ""
        if vid.isEmpty {
            let eps = await YouTubeList.fetch(list, maxPages: 0)
            guard let first = eps.first else { return }
            vid = first.id
            d.set(vid, forKey: "cov_" + list)
        }
        if let u = URL(string: "https://i.ytimg.com/vi/\(vid)/hqdefault.jpg"),
           let (data, _) = try? await URLSession.shared.data(from: u), let img = UIImage(data: data) {
            covers[list] = img
        }
    }
}

enum YouTubeList {
    static let url = URL(string: "https://www.youtube.com/youtubei/v1/browse?key=AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8")!

    static func post(_ body: [String: Any]) async -> Any? {
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36", forHTTPHeaderField: "User-Agent")
        req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              (resp as? HTTPURLResponse)?.statusCode == 200 else { return nil }
        return try? JSONSerialization.jsonObject(with: data)
    }

    /// Walks any JSON shape collecting playlistVideoRenderer entries; returns a continuation token if found.
    static func walk(_ node: Any?, _ out: inout [Episode]) -> String? {
        var token: String? = nil
        if let o = node as? [String: Any] {
            if let r = o["playlistVideoRenderer"] as? [String: Any] {
                let id = r["videoId"] as? String ?? ""
                let playable = (r["isPlayable"] as? Bool) ?? true
                if playable, id.range(of: "^[A-Za-z0-9_-]{11}$", options: .regularExpression) != nil {
                    let t = r["title"] as? [String: Any]
                    var title = ""
                    if let runs = t?["runs"] as? [[String: Any]], let f = runs.first { title = f["text"] as? String ?? "" }
                    else { title = t?["simpleText"] as? String ?? "" }
                    let dur = (r["lengthText"] as? [String: Any])?["simpleText"] as? String ?? ""
                    out.append(Episode(id: id, title: title.isEmpty ? "Episode" : title, duration: dur))
                }
                return nil
            }
            if let cc = o["continuationCommand"] as? [String: Any], let t = cc["token"] as? String, !t.isEmpty { token = t }
            for (_, v) in o { if let t = walk(v, &out) { token = t } }
        } else if let a = node as? [Any] {
            for v in a { if let t = walk(v, &out) { token = t } }
        }
        return token
    }

    static func fetch(_ list: String, maxPages: Int = 9) async -> [Episode] {
        let ctx: [String: Any] = ["client": ["clientName": "WEB", "clientVersion": "2.20240101.00.00", "hl": "en", "gl": "US"]]
        var out: [Episode] = []
        var token = walk(await post(["context": ctx, "browseId": "VL" + list]), &out)
        var pages = 0
        while let t = token, pages < maxPages {
            let before = out.count
            token = walk(await post(["context": ctx, "continuation": t]), &out)
            pages += 1
            if out.count == before { break }
        }
        return out
    }
}
