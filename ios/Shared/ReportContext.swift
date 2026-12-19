import DeviceActivity
import SwiftUI

/// Informes de uso que pinta la extensión TapaReport (los datos de Tiempo de uso no salen de ella).
extension DeviceActivityReport.Context {
    /// Vista de día: hoy por horas, comparado con los 7 días anteriores.
    static let day = Self("day")
    /// Vista de semana: 14 días por horas (la semana y la anterior, para comparar).
    static let week = Self("week")
    /// Vista de mes: 60 días, día a día (los últimos 30 y los 30 anteriores).
    static let month = Self("month")
    /// Sólo el total de hoy, para la tarjeta de la pestaña Foco.
    static let todayTotal = Self("todayTotal")
}

enum ReportFilter {
    private static func days(_ n: Int, hourly: Bool) -> DeviceActivityFilter {
        let cal = Calendar.current
        let end = cal.date(byAdding: .day, value: 1, to: cal.startOfDay(for: .now))!
        let start = cal.date(byAdding: .day, value: -n, to: end)!
        let interval = DateInterval(start: start, end: end)
        return DeviceActivityFilter(segment: hourly ? .hourly(during: interval) : .daily(during: interval), users: .all, devices: .init([.iPhone]))
    }

    static var day: DeviceActivityFilter { days(8, hourly: true) }
    static var week: DeviceActivityFilter { days(14, hourly: true) }
    static var month: DeviceActivityFilter { days(60, hourly: false) }
    static var today: DeviceActivityFilter { days(1, hourly: false) }
}
