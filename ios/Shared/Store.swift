import Foundation
import FamilyControls
import ManagedSettings

/// Horario semanal. start/end en minutos desde las 00:00. days: bit 0 = lunes … bit 6 = domingo.
struct Schedule: Codable, Hashable {
    var start: Int
    var end: Int
    var days: Int

    func has(_ day: Int) -> Bool { (days >> day) & 1 == 1 }

    var daysLabel: String {
        switch days {
        case 0x7F: return L("Every day")
        case 0x1F: return L("Monday to Friday")
        case 0x60: return L("Weekend")
        default: return Schedule.letters.enumerated().filter { has($0.offset) }.map(\.element).joined(separator: " ")
        }
    }

    static var letters: [String] { L("M T W T F S S").split(separator: " ").map(String.init) }
}

/// Día de la semana: 0 = lunes … 6 = domingo.
func weekdayIndex(_ date: Date = .now) -> Int { (Calendar.current.component(.weekday, from: date) + 5) % 7 }

/// Límite diario para unas apps, con excepciones por día de la semana.
struct LimitRule: Codable, Identifiable, Equatable {
    var id = UUID()
    var selection: FamilyActivitySelection
    /// Límite general en minutos.
    var minutes: Int
    /// Excepciones por día (0 = lunes); un 0 quiere decir «sin límite ese día». Opcional para leer reglas antiguas.
    var days: [Int: Int]?

    /// Límite de un día (0 = sin límite).
    func minutes(on day: Int) -> Int { days?[day] ?? minutes }
    var today: Int { minutes(on: weekdayIndex()) }
    var variesByDay: Bool { !(days ?? [:]).isEmpty }

    static func == (a: LimitRule, b: LimitRule) -> Bool {
        a.id == b.id && a.minutes == b.minutes && (a.days ?? [:]) == (b.days ?? [:]) && a.selection == b.selection
    }
}

struct LogEntry: Codable, Identifiable {
    var id = UUID()
    /// "pin" = PIN incorrecto
    var type: String
    var at: Date
}

/// Todo el estado persistente, en el App Group para que lo vean las extensiones y los widgets.
final class Store {
    static let shared = Store()
    private let d = AppGroup.defaults

    // ── utilidades ──

    private func date(_ k: String) -> Date? {
        let t = d.double(forKey: k)
        return t > 0 ? Date(timeIntervalSince1970: t) : nil
    }
    private func setDate(_ k: String, _ v: Date?) {
        if let v { d.set(v.timeIntervalSince1970, forKey: k) } else { d.removeObject(forKey: k) }
    }
    private func decode<T: Decodable>(_ k: String, _ fallback: T) -> T {
        guard let data = d.data(forKey: k), let v = try? JSONDecoder().decode(T.self, from: data) else { return fallback }
        return v
    }
    private func encode<T: Encodable>(_ k: String, _ v: T) { d.set(try? JSONEncoder().encode(v), forKey: k) }

    static func dayKey(_ daysAgo: Int = 0, _ now: Date = .now) -> String {
        let day = Calendar.current.date(byAdding: .day, value: -daysAgo, to: now) ?? now
        let c = Calendar.current.dateComponents([.year, .month, .day], from: day)
        return String(format: "%04d%02d%02d", c.year ?? 0, c.month ?? 0, c.day ?? 0)
    }

    /// Clave estable de un token de app (los tokens son opacos, pero Codable).
    static func key(_ token: ApplicationToken) -> String {
        (try? JSONEncoder().encode(token))?.base64EncodedString() ?? ""
    }
    static func token(_ key: String) -> ApplicationToken? {
        Data(base64Encoded: key).flatMap { try? JSONDecoder().decode(ApplicationToken.self, from: $0) }
    }

    // ── bloqueo ──

    var tagId: String? { get { d.string(forKey: "tag") } set { d.set(newValue, forKey: "tag") } }
    var manual: Bool { get { d.bool(forKey: "manual") } set { d.set(newValue, forKey: "manual") } }
    var timerUntil: Date? { get { date("timerUntil") } set { setDate("timerUntil", newValue) } }
    var timerFrom: Date? { get { date("timerFrom") } set { setDate("timerFrom", newValue) } }
    /// Si desbloqueas con la llave en mitad de un horario, se salta hasta que ese tramo termine.
    var skipUntil: Date? { get { date("skipUntil") } set { setDate("skipUntil", newValue) } }
    var emergencyAt: Date? { get { date("emergencyAt") } set { setDate("emergencyAt", newValue) } }
    var lockedSince: Date? { get { date("lockedSince") } set { setDate("lockedSince", newValue) } }
    /// Mientras está bloqueado no se puede borrar ninguna app.
    var strict: Bool { get { d.bool(forKey: "strict") } set { d.set(newValue, forKey: "strict") } }
    var onboarded: Bool { get { d.bool(forKey: "onboarded") } set { d.set(newValue, forKey: "onboarded") } }

    var lockSelection: FamilyActivitySelection {
        get { decode("lockSel", FamilyActivitySelection()) } set { encode("lockSel", newValue) }
    }
    var pauseSelection: FamilyActivitySelection {
        get { decode("pauseSel", FamilyActivitySelection()) } set { encode("pauseSel", newValue) }
    }
    var limits: [LimitRule] { get { decode("limits", []) } set { encode("limits", newValue) } }
    var schedules: [Schedule] { get { decode("schedules", []) } set { encode("schedules", newValue) } }

    // ── contadores por día ──

    func focus(daysAgo: Int) -> TimeInterval { d.double(forKey: "focus_" + Store.dayKey(daysAgo)) }
    func addFocus(_ t: TimeInterval) {
        guard t > 0 else { return }
        let k = "focus_" + Store.dayKey()
        d.set(d.double(forKey: k) + t, forKey: k)
    }
    var attemptsToday: Int { d.integer(forKey: "att_" + Store.dayKey()) }
    func addAttempt() { let k = "att_" + Store.dayKey(); d.set(d.integer(forKey: k) + 1, forKey: k) }
    var avoidedToday: Int { d.integer(forKey: "avoid_" + Store.dayKey()) }
    func attemptsOn(_ daysAgo: Int) -> Int { d.integer(forKey: "att_" + Store.dayKey(daysAgo)) }
    func avoidedOn(_ daysAgo: Int) -> Int { d.integer(forKey: "avoid_" + Store.dayKey(daysAgo)) }
    /// Objetivo de tiempo de pantalla al día, en minutos (0 = ninguno). Lo lee también el informe.
    var screenGoal: Int { get { d.integer(forKey: "screenGoal") } set { d.set(newValue, forKey: "screenGoal") } }
    func addAvoided() { let k = "avoid_" + Store.dayKey(); d.set(d.integer(forKey: k) + 1, forKey: k) }

    /// Límites agotados hoy (ids de LimitRule).
    var reachedToday: Set<String> { Set(d.stringArray(forKey: "reached_" + Store.dayKey()) ?? []) }
    func markReached(_ id: String) {
        d.set(Array(reachedToday.union([id])), forKey: "reached_" + Store.dayKey())
    }
    /// Al aflojar con la llave un límite ya cumplido, deja de contar como agotado hasta que se llegue al nuevo.
    func unmarkReached(_ id: String) {
        d.set(Array(reachedToday.subtracting([id])), forKey: "reached_" + Store.dayKey())
    }

    /// Pases temporales: tras la pausa (clave = token) y tras pasar la llave con el límite agotado (clave = id del límite).
    var pausePasses: [String: Double] { get { decode("pausePasses", [:]) } set { encode("pausePasses", newValue) } }
    var limitPasses: [String: Double] { get { decode("limitPasses", [:]) } set { encode("limitPasses", newValue) } }
    /// Cuándo se enseñó por primera vez la pausa de cada app (para la espera de 6 s).
    var pauseShownAt: [String: Double] { get { decode("pauseShown", [:]) } set { encode("pauseShown", newValue) } }

    // ── control parental ──

    var pinHash: String? { get { d.string(forKey: "pinHash") } set { d.set(newValue, forKey: "pinHash") } }
    var pinSalt: String? { get { d.string(forKey: "pinSalt") } set { d.set(newValue, forKey: "pinSalt") } }
    var parental: Bool { pinHash != nil }
    var pinFails: Int { get { d.integer(forKey: "pinFails") } set { d.set(newValue, forKey: "pinFails") } }
    var pinWaitUntil: Date? { get { date("pinWaitUntil") } set { setDate("pinWaitUntil", newValue) } }
    var pinPassUntil: Date? { get { date("pinPassUntil") } set { setDate("pinPassUntil", newValue) } }
    /// Autorizado con la cuenta de un adulto en En familia: Tapa no se puede borrar sin él.
    var childAuth: Bool { get { d.bool(forKey: "childAuth") } set { d.set(newValue, forKey: "childAuth") } }
    /// Con control parental, no se puede borrar ninguna app (tampoco Tapa).
    var denyRemoval: Bool { get { d.bool(forKey: "denyRemoval") } set { d.set(newValue, forKey: "denyRemoval") } }
    var log: [LogEntry] { get { decode("log", []) } set { encode("log", Array(newValue.prefix(30))) } }

    // ── estilo de los widgets ──

    var widgetTheme: String { get { d.string(forKey: "wtheme") ?? WTheme.defaultId } set { d.set(newValue, forKey: "wtheme") } }
    var widgetSquare: Bool { get { d.bool(forKey: "wsquare") } set { d.set(newValue, forKey: "wsquare") } }
}

extension FamilyActivitySelection {
    var isEmptySelection: Bool { applicationTokens.isEmpty && categoryTokens.isEmpty && webDomainTokens.isEmpty }
    var count: Int { applicationTokens.count + categoryTokens.count + webDomainTokens.count }

    /// ¿Contiene todo lo de other? (para saber si un cambio sólo endurece las reglas)
    func covers(_ other: FamilyActivitySelection) -> Bool {
        applicationTokens.isSuperset(of: other.applicationTokens)
            && categoryTokens.isSuperset(of: other.categoryTokens)
            && webDomainTokens.isSuperset(of: other.webDomainTokens)
    }
}
