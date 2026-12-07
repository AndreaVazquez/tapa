import DeviceActivity
import SwiftUI

/// Informes de uso que pinta la extensión TapaReport (los datos de Screen Time no salen de ella).
extension DeviceActivityReport.Context {
    /// Pestaña Uso: hoy, semana y apps más usadas.
    static let usage = Self("usage")
    /// Sólo el total de hoy, para la tarjeta de la pestaña Foco.
    static let todayTotal = Self("todayTotal")
}

enum ReportFilter {
    /// Los últimos 7 días, día a día.
    static var week: DeviceActivityFilter {
        let cal = Calendar.current
        let end = cal.date(byAdding: .day, value: 1, to: cal.startOfDay(for: .now))!
        let start = cal.date(byAdding: .day, value: -7, to: end)!
        return DeviceActivityFilter(segment: .daily(during: DateInterval(start: start, end: end)), users: .all, devices: .init([.iPhone]))
    }

    static var today: DeviceActivityFilter {
        let cal = Calendar.current
        let start = cal.startOfDay(for: .now)
        return DeviceActivityFilter(segment: .daily(during: DateInterval(start: start, end: cal.date(byAdding: .day, value: 1, to: start)!)), users: .all, devices: .init([.iPhone]))
    }
}
