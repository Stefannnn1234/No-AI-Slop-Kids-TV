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

    static var lastError = ""

    static func post(_ body: [String: Any]) async -> Any? {
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36", forHTTPHeaderField: "User-Agent")
        req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            if code != 200 { lastError = "YouTube answered HTTP \(code)"; return nil }
            return try? JSONSerialization.jsonObject(with: data)
        } catch {
            lastError = "Network error: \(error.localizedDescription)"
            return nil
        }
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
            if let l = o["lockupViewModel"] as? [String: Any],
               (l["contentType"] as? String ?? "").contains("VIDEO"),
               let id = l["contentId"] as? String,
               id.range(of: "^[A-Za-z0-9_-]{11}$", options: .regularExpression) != nil {
                let title = (((l["metadata"] as? [String: Any])?["lockupMetadataViewModel"] as? [String: Any])?["title"] as? [String: Any])?["content"] as? String ?? ""
                out.append(Episode(id: id, title: title.isEmpty ? "Episode" : title, duration: findDuration(l) ?? ""))
                return nil
            }
            if let cc = o["continuationCommand"] as? [String: Any], let t = cc["token"] as? String, !t.isEmpty { token = t }
            for (_, v) in o { if let t = walk(v, &out) { token = t } }
        } else if let a = node as? [Any] {
            for v in a { if let t = walk(v, &out) { token = t } }
        }
        return token
    }

    /// Finds a badge like "12:34" anywhere inside a node.
    static func findDuration(_ node: Any?) -> String? {
        if let s = node as? String {
            return s.range(of: "^\\d{1,2}(:\\d{2}){1,2}$", options: .regularExpression) != nil ? s : nil
        }
        if let o = node as? [String: Any] { for (_, v) in o { if let d = findDuration(v) { return d } } }
        if let a = node as? [Any] { for v in a { if let d = findDuration(v) { return d } } }
        return nil
    }

    /// Fallback: the playlist's public RSS feed (latest 15 videos, no key needed).
    static func rss(_ list: String) async -> [Episode] {
        guard let u = URL(string: "https://www.youtube.com/feeds/videos.xml?playlist_id=\(list)"),
              let (data, resp) = try? await URLSession.shared.data(from: u),
              (resp as? HTTPURLResponse)?.statusCode == 200,
              let xml = String(data: data, encoding: .utf8),
              let entry = try? NSRegularExpression(pattern: "<entry>(.*?)</entry>", options: [.dotMatchesLineSeparators]),
              let vid = try? NSRegularExpression(pattern: "<yt:videoId>([A-Za-z0-9_-]{11})</yt:videoId>"),
              let ttl = try? NSRegularExpression(pattern: "<title>(.*?)</title>", options: [.dotMatchesLineSeparators])
        else { return [] }
        var out: [Episode] = []
        let ns = xml as NSString
        for m in entry.matches(in: xml, range: NSRange(location: 0, length: ns.length)) {
            let block = ns.substring(with: m.range(at: 1)) as NSString
            let r = NSRange(location: 0, length: block.length)
            guard let v = vid.firstMatch(in: block as String, range: r) else { continue }
            var title = ttl.firstMatch(in: block as String, range: r).map { block.substring(with: $0.range(at: 1)) } ?? "Episode"
            for (a, b) in [("&amp;", "&"), ("&quot;", "\""), ("&#39;", "'"), ("&lt;", "<"), ("&gt;", ">")] {
                title = title.replacingOccurrences(of: a, with: b)
            }
            out.append(Episode(id: block.substring(with: v.range(at: 1)), title: title, duration: ""))
        }
        return out
    }

    static func fetch(_ list: String, maxPages: Int = 9) async -> [Episode] {
        let r = await fetchInnertube(list, maxPages: maxPages)
        if !r.isEmpty { return r }
        let f = await rss(list)
        if f.isEmpty && lastError.isEmpty { lastError = "YouTube returned no videos for this list" }
        return f
    }

    static func fetchInnertube(_ list: String, maxPages: Int) async -> [Episode] {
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
