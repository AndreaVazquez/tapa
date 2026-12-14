import Foundation
import DeviceActivity
import FamilyControls
import ManagedSettings
import WidgetKit

struct LockState {
    var manual: Bool
    var timerUntil: Date?
    var scheduleEnd: Date?
    var emergencyAt: Date?
    var locked: Bool { manual || timerUntil != nil || scheduleEnd != nil }
}

extension ManagedSettingsStore.Name {
    /// Apps tapadas mientras estás en foco.
    static let lock = Self("lock")
    /// Apps con el límite diario agotado.
    static let limits = Self("limits")
    /// Apps con pausa para respirar.
    static let pause = Self("pause")
    /// Control parental: no se pueden borrar apps.
    static let guardian = Self("guardian")
}

extension DeviceActivityName {
    static let timer = Self("timer")
    static let emergency = Self("emergency")
    /// Versión antigua: un solo día para todos los límites.
    static let daily = Self("daily")
    /// Un día de la semana (0 = lunes), con un evento por límite que tenga tiempo ese día.
    static func day(_ d: Int) -> Self { Self("daily.\(d)") }
    static let pausePass = Self("pass.pause")
    static let limitPass = Self("pass.limit")
    static func schedule(_ i: Int) -> Self { Self("schedule.\(i)") }
}

/**
 * Las mismas reglas que en Android, con Screen Time: ManagedSettings pone los escudos y DeviceActivity
 * despierta a la extensión TapaMonitor cuando acaba un temporizador, empieza un horario o se agota un límite.
 */
enum Engine {
    static let emergencyWait: TimeInterval = 10 * 60
    /// Pase tras la pausa para respirar. iOS no deja tramos de DeviceActivity de menos de 15 min.
    static let passTime: TimeInterval = 15 * 60
    /// Lo que da la llave con el límite agotado; después vuelve el límite.
    static let limitPassTime: TimeInterval = 10 * 60

    // ═══════════ Estado ═══════════

    @discardableResult
    static func state(_ now: Date = .now) -> LockState {
        let s = Store.shared
        if let e = s.emergencyAt, e <= now { clearLock(s, now) }
        if let t = s.timerUntil, t <= now { s.timerUntil = nil }
        let end = scheduleEnd(s.schedules, now)
        let skipping = s.skipUntil.map { now < $0 } ?? false
        let st = LockState(manual: s.manual, timerUntil: s.timerUntil, scheduleEnd: skipping ? nil : end, emergencyAt: s.emergencyAt)
        // contabilidad del tiempo de foco
        if st.locked, s.lockedSince == nil { s.lockedSince = now }
        if !st.locked, let since = s.lockedSince { s.addFocus(now.timeIntervalSince(since)); s.lockedSince = nil }
        return st
    }

    /// Si ahora mismo cae dentro de algún horario, devuelve cuándo termina.
    static func scheduleEnd(_ list: [Schedule], _ now: Date) -> Date? {
        let cal = Calendar.current
        let c = cal.dateComponents([.hour, .minute, .weekday], from: now)
        let minute = (c.hour ?? 0) * 60 + (c.minute ?? 0)
        let today = ((c.weekday ?? 1) + 5) % 7   // lunes = 0
        let yesterday = (today + 6) % 7
        func at(_ dayOffset: Int, _ m: Int) -> Date {
            let day = cal.date(byAdding: .day, value: dayOffset, to: cal.startOfDay(for: now))!
            return cal.date(bySettingHour: m / 60, minute: m % 60, second: 0, of: day)!
        }
        var best: Date?
        for sc in list {
            var end: Date?
            if sc.start < sc.end {
                if sc.has(today), minute >= sc.start, minute < sc.end { end = at(0, sc.end) }
            } else if sc.start > sc.end {   // cruza la medianoche
                if sc.has(today), minute >= sc.start { end = at(1, sc.end) }
                else if sc.has(yesterday), minute < sc.end { end = at(0, sc.end) }
            }
            if let e = end, best == nil || e > best! { best = e }
        }
        return best
    }

    // ═══════════ Acciones ═══════════

    static func startManual() {
        Store.shared.manual = true
        apply()
    }

    static func addTimer(minutes: Int) {
        let s = Store.shared
        let now = Date()
        if (s.timerUntil ?? .distantPast) <= now { s.timerFrom = now }
        s.timerUntil = max(s.timerUntil ?? now, now).addingTimeInterval(TimeInterval(minutes * 60))
        apply()
        syncOneShots()
    }

    static func unlockAll(_ now: Date = .now) {
        clearLock(Store.shared, now)
        apply(now)
        syncOneShots()
    }

    private static func clearLock(_ s: Store, _ now: Date) {
        s.manual = false
        s.timerUntil = nil
        s.emergencyAt = nil
        if let e = scheduleEnd(s.schedules, now) { s.skipUntil = e }
    }

    static func startEmergency() {
        Store.shared.emergencyAt = Date().addingTimeInterval(emergencyWait)
        syncOneShots()
    }

    static func cancelEmergency() {
        Store.shared.emergencyAt = nil
        syncOneShots()
    }

    /// La pausa ya se respiró: la app queda libre un rato.
    static func grantPausePass(_ token: ApplicationToken) {
        let s = Store.shared
        var p = s.pausePasses
        p[Store.key(token)] = Date().addingTimeInterval(passTime).timeIntervalSince1970
        s.pausePasses = p
        var shown = s.pauseShownAt
        shown[Store.key(token)] = nil
        s.pauseShownAt = shown
        applyPause()
        syncOneShots()
    }

    /// Límite agotado y has pasado la llave: 15 min más.
    static func grantLimitPass(_ ruleId: UUID) {
        let s = Store.shared
        var p = s.limitPasses
        p[ruleId.uuidString] = Date().addingTimeInterval(limitPassTime).timeIntervalSince1970
        s.limitPasses = p
        applyLimits()
        syncOneShots()
    }

    // ═══════════ Escudos ═══════════

    /// Pone o quita todos los escudos según el estado. Lo llaman la app, el monitor y los widgets.
    @discardableResult
    static func apply(_ now: Date = .now) -> LockState {
        let st = state(now)
        let s = Store.shared
        let lock = ManagedSettingsStore(named: .lock)
        if st.locked {
            shield(lock, s.lockSelection)
            lock.application.denyAppRemoval = s.strict ? true : nil
        } else {
            lock.clearAllSettings()
        }
        applyPause(now)
        applyLimits(now)
        ManagedSettingsStore(named: .guardian).application.denyAppRemoval = (s.parental && s.denyRemoval) ? true : nil
        WidgetCenter.shared.reloadAllTimelines()
        return st
    }

    static func applyPause(_ now: Date = .now) {
        let s = Store.shared
        let live = s.pausePasses.filter { $0.value > now.timeIntervalSince1970 }
        if live.count != s.pausePasses.count { s.pausePasses = live }
        shield(ManagedSettingsStore(named: .pause), s.pauseSelection, except: Set(live.keys.compactMap(Store.token)))
    }

    static func applyLimits(_ now: Date = .now) {
        let s = Store.shared
        let reached = s.reachedToday
        let passes = s.limitPasses.filter { $0.value > now.timeIntervalSince1970 }
        if passes.count != s.limitPasses.count { s.limitPasses = passes }
        var sel = FamilyActivitySelection()
        for r in s.limits where reached.contains(r.id.uuidString) && passes[r.id.uuidString] == nil {
            sel.applicationTokens.formUnion(r.selection.applicationTokens)
            sel.categoryTokens.formUnion(r.selection.categoryTokens)
            sel.webDomainTokens.formUnion(r.selection.webDomainTokens)
        }
        shield(ManagedSettingsStore(named: .limits), sel)
    }

    private static func shield(_ store: ManagedSettingsStore, _ sel: FamilyActivitySelection, except: Set<ApplicationToken> = []) {
        let apps = sel.applicationTokens.subtracting(except)
        store.shield.applications = apps.isEmpty ? nil : apps
        store.shield.applicationCategories = sel.categoryTokens.isEmpty ? nil : .specific(sel.categoryTokens, except: except)
        store.shield.webDomains = sel.webDomainTokens.isEmpty ? nil : sel.webDomainTokens
    }

    // ═══════════ Avisos programados (DeviceActivity) ═══════════

    /// Un aviso por horario. Se repite cada día; el monitor comprueba si ese día de la semana toca.
    static func syncSchedules() {
        let c = DeviceActivityCenter()
        c.stopMonitoring(c.activities.filter { $0.rawValue.hasPrefix("schedule.") })
        for (i, sc) in Store.shared.schedules.enumerated() {
            let schedule = DeviceActivitySchedule(
                intervalStart: DateComponents(hour: sc.start / 60, minute: sc.start % 60),
                intervalEnd: DateComponents(hour: sc.end / 60, minute: sc.end % 60),
                repeats: true
            )
            try? c.startMonitoring(.schedule(i), during: schedule)
        }
    }

    /**
     * Siete días que se repiten cada semana, cada uno con los límites de ese día: así un límite puede
     * ser distinto el sábado. Al llegar al tiempo, el monitor tapa esas apps.
     */
    static func syncLimits() {
        let c = DeviceActivityCenter()
        c.stopMonitoring([.daily] + (0..<7).map(DeviceActivityName.day))
        let limits = Store.shared.limits
        guard !limits.isEmpty else { return }
        for d in 0..<7 {
            var events: [DeviceActivityEvent.Name: DeviceActivityEvent] = [:]
            for r in limits {
                let m = r.minutes(on: d)
                guard m > 0 else { continue }
                let name = DeviceActivityEvent.Name("limit.\(r.id.uuidString)")
                // includesPastActivity: si se vuelve a programar a media tarde, cuenta lo ya usado hoy
                if #available(iOS 17.4, *) {
                    events[name] = DeviceActivityEvent(applications: r.selection.applicationTokens, categories: r.selection.categoryTokens,
                                                       webDomains: r.selection.webDomainTokens, threshold: DateComponents(minute: m), includesPastActivity: true)
                } else {
                    events[name] = DeviceActivityEvent(applications: r.selection.applicationTokens, categories: r.selection.categoryTokens,
                                                       webDomains: r.selection.webDomainTokens, threshold: DateComponents(minute: m))
                }
            }
            guard !events.isEmpty else { continue }
            let weekday = (d + 1) % 7 + 1   // Calendar: 1 = domingo, 2 = lunes…
            let schedule = DeviceActivitySchedule(
                intervalStart: DateComponents(hour: 0, minute: 0, weekday: weekday),
                intervalEnd: DateComponents(hour: 23, minute: 59, second: 59, weekday: weekday),
                repeats: true
            )
            try? c.startMonitoring(.day(d), during: schedule, events: events)
        }
    }

    /// Fin del temporizador, de la emergencia y de los pases.
    static func syncOneShots(_ now: Date = .now) {
        let s = Store.shared
        let c = DeviceActivityCenter()
        oneShot(c, .timer, s.timerUntil, now)
        oneShot(c, .emergency, s.emergencyAt, now)
        oneShot(c, .pausePass, s.pausePasses.values.filter { $0 > now.timeIntervalSince1970 }.min().map(Date.init(timeIntervalSince1970:)), now)
        oneShot(c, .limitPass, s.limitPasses.values.filter { $0 > now.timeIntervalSince1970 }.min().map(Date.init(timeIntervalSince1970:)), now)
    }

    private static func oneShot(_ c: DeviceActivityCenter, _ name: DeviceActivityName, _ end: Date?, _ now: Date) {
        c.stopMonitoring([name])
        guard let end, end > now else { return }
        // iOS pide tramos de 15 min como mínimo: si acaba antes, el tramo empieza en el pasado
        let start = min(now, end.addingTimeInterval(-passTime - 60))
        let parts: Set<Calendar.Component> = [.year, .month, .day, .hour, .minute, .second]
        let cal = Calendar.current
        let schedule = DeviceActivitySchedule(
            intervalStart: cal.dateComponents(parts, from: start),
            intervalEnd: cal.dateComponents(parts, from: end),
            repeats: false
        )
        try? c.startMonitoring(name, during: schedule)
    }

    static func syncAll() {
        syncSchedules()
        syncLimits()
        syncOneShots()
        apply()
    }
}
