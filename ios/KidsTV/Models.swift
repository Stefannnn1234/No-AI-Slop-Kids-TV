import SwiftUI

struct Show: Identifiable, Hashable {
    let id: String
    let titleEn: String
    let titleSr: String
    let year: Int
    let color: Color
    let listEn: String?
    let listSr: String?
    let custom: Bool

    func title(_ lang: String) -> String { lang == "sr" ? titleSr : titleEn }
    func list(_ lang: String) -> String? { lang == "sr" ? listSr : listEn }
}

extension Color {
    init(hex: String) {
        var h = hex.trimmingCharacters(in: CharacterSet(charactersIn: "#"))
        if h.count != 6 { h = "5C6BC0" }
        let v = UInt32(h, radix: 16) ?? 0x5C6BC0
        self.init(red: Double((v >> 16) & 255) / 255, green: Double((v >> 8) & 255) / 255, blue: Double(v & 255) / 255)
    }
}

struct Episode: Identifiable, Hashable {
    let id: String
    let title: String
    let duration: String
}

enum ShowParser {
    static func validId(_ s: String) -> Bool {
        s.range(of: "^[A-Za-z0-9_-]{10,64}$", options: .regularExpression) != nil
    }

    /// A source object is {"playlist": id} or {"channel": "UC..."} (uploads playlist is UU...).
    static func list(from obj: [String: Any]?) -> String? {
        guard let obj = obj else { return nil }
        var list = obj["playlist"] as? String ?? ""
        if list.isEmpty, let ch = obj["channel"] as? String, ch.hasPrefix("UC"), ch.count > 2 {
            list = "UU" + ch.dropFirst(2)
        }
        return validId(list) ? list : nil
    }

    static func parse(_ data: Data, custom: Bool) -> [Show] {
        guard let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else { return [] }
        var out: [Show] = []
        for o in arr {
            let en = list(from: o["en"] as? [String: Any])
            let sr = list(from: o["sr"] as? [String: Any])
            if en == nil && sr == nil { continue }
            let tEn = (o["title_en"] as? String) ?? "Show"
            let tSr = (o["title_sr"] as? String) ?? tEn
            out.append(Show(id: "\(custom ? "c" : "b")-\(tEn)-\(en ?? "")-\(sr ?? "")",
                            titleEn: tEn, titleSr: tSr,
                            year: (o["year"] as? Int) ?? 0,
                            color: Color(hex: (o["color"] as? String) ?? "#5C6BC0"),
                            listEn: en, listSr: sr, custom: custom))
        }
        return out
    }

    /// Extracts a playlist id from a pasted YouTube link or id.
    static func source(from raw: String) -> String? {
        var s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if let r = s.range(of: "https?://\\S+", options: .regularExpression) { s = String(s[r]) }
        if let r = s.range(of: "[?&]list=([A-Za-z0-9_-]+)", options: .regularExpression) {
            let m = String(s[r]).dropFirst(6)
            return validId(String(m)) ? String(m) : nil
        }
        if let r = s.range(of: "/channel/UC[A-Za-z0-9_-]{22}", options: .regularExpression) {
            return "UU" + String(s[r]).dropFirst(11)
        }
        if s.range(of: "^UC[A-Za-z0-9_-]{22}$", options: .regularExpression) != nil { return "UU" + s.dropFirst(2) }
        if validId(s) && (s.hasPrefix("PL") || s.hasPrefix("UU") || s.hasPrefix("OL")) { return s }
        return nil
    }
}
