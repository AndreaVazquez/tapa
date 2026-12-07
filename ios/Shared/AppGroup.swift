import Foundation

/// Lo que comparten la app y sus extensiones. El grupo sale de Info.plist (TapaAppGroup), que lo toma de project.yml.
enum AppGroup {
    static let id: String = Bundle.main.object(forInfoDictionaryKey: "TapaAppGroup") as? String ?? "group.app.tapa"
    static let defaults: UserDefaults = UserDefaults(suiteName: id) ?? .standard
    static let repoURL = URL(string: "https://github.com/andreavazquez/tapa")!
}

/// Texto traducido. La clave es el texto en inglés; el español está en es.lproj/Localizable.strings.
func L(_ key: String, _ args: CVarArg...) -> String {
    let format = NSLocalizedString(key, comment: "")
    return args.isEmpty ? format : String(format: format, locale: Locale.current, arguments: args)
}

enum Fmt {
    /// «1 h 5 min» / «35 min»
    static func dur(_ t: TimeInterval) -> String {
        let m = Int(max(0, t) / 60)
        return m >= 60 ? "\(m / 60) h \(m % 60) min" : "\(m) min"
    }

    /// «4:32» (horas:minutos) para los widgets de puntos.
    static func hm(_ t: TimeInterval) -> String {
        let m = Int(max(0, t) / 60)
        return String(format: "%d:%02d", m / 60, m % 60)
    }

    /// «1:05:09» / «4:32» (con segundos).
    static func clock(_ t: TimeInterval) -> String {
        let s = Int((max(0, t)).rounded(.up))
        let h = s / 3600, m = (s % 3600) / 60, sec = s % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, sec) : String(format: "%d:%02d", m, sec)
    }

    static func hhmm(_ minuteOfDay: Int) -> String { String(format: "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60) }

    static func hhmm(_ d: Date) -> String {
        let c = Calendar.current.dateComponents([.hour, .minute], from: d)
        return hhmm((c.hour ?? 0) * 60 + (c.minute ?? 0))
    }

    static func shortDur(_ m: Int) -> String { m < 60 ? "\(m) min" : (m % 60 == 0 ? "\(m / 60) h" : "\(m / 60) h \(m % 60)") }
}
