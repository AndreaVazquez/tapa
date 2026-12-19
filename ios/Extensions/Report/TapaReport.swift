import Charts
import DeviceActivity
import ManagedSettings
import SwiftUI

/// Los datos de Tiempo de uso sólo se pueden leer y pintar aquí dentro; la app sólo enseña la vista.
@main
struct TapaReport: DeviceActivityReportExtension {
    var body: some DeviceActivityReportScene {
        DayScene { DayReportView(m: $0) }
        WeekScene { WeekReportView(m: $0) }
        MonthScene { MonthReportView(m: $0) }
        TodayScene { TodayTotalView(text: $0) }
    }
}

// ═══════════ Datos ═══════════

/// Uso de una app en un periodo.
struct AppUse: Identifiable {
    var id: String { name }
    let name: String
    let token: ApplicationToken?
    var time: TimeInterval = 0
    var pickups = 0
    var notifications = 0
}

/// Lo que se saca de los tramos (de una hora o de un día) que da Tiempo de uso.
struct Collected {
    /// Inicio del tramo → tiempo total del tramo
    var segments: [(start: Date, total: TimeInterval)] = []
    /// Por día (inicio del día) → apps
    var appsByDay: [Date: [String: AppUse]] = [:]
    /// Por día → categorías (nombre → tiempo)
    var catsByDay: [Date: [String: TimeInterval]] = [:]
    var pickupsByDay: [Date: Int] = [:]
    var notificationsByDay: [Date: Int] = [:]
    var firstPickupByDay: [Date: Date] = [:]
    var longestByDay: [Date: TimeInterval] = [:]

    static func from(_ data: DeviceActivityResults<DeviceActivityData>) async -> Collected {
        var c = Collected()
        let cal = Calendar.current
        for await d in data {
            for await seg in d.activitySegments {
                let start = seg.dateInterval.start
                let day = cal.startOfDay(for: start)
                c.segments.append((start, seg.totalActivityDuration))
                c.pickupsByDay[day, default: 0] += seg.totalPickupsWithoutApplicationActivity
                if let f = seg.firstPickup { c.firstPickupByDay[day] = min(c.firstPickupByDay[day] ?? f, f) }
                if let l = seg.longestActivity { c.longestByDay[day] = max(c.longestByDay[day] ?? 0, l.duration) }
                for await cat in seg.categories {
                    let cname = cat.category.localizedDisplayName ?? L("Other")
                    c.catsByDay[day, default: [:]][cname, default: 0] += cat.totalActivityDuration
                    for await a in cat.applications {
                        let name = a.application.localizedDisplayName ?? a.application.bundleIdentifier ?? "?"
                        var u = c.appsByDay[day]?[name] ?? AppUse(name: name, token: a.application.token)
                        u.time += a.totalActivityDuration
                        u.pickups += a.numberOfPickups
                        u.notifications += a.numberOfNotifications
                        c.appsByDay[day, default: [:]][name] = u
                        c.pickupsByDay[day, default: 0] += a.numberOfPickups
                        c.notificationsByDay[day, default: 0] += a.numberOfNotifications
                    }
                }
            }
        }
        return c
    }

    func total(_ day: Date) -> TimeInterval {
        let cal = Calendar.current
        return segments.filter { cal.isDate($0.start, inSameDayAs: day) }.reduce(0) { $0 + $1.total }
    }

    func hourly(_ day: Date) -> [TimeInterval] {
        let cal = Calendar.current
        var h = Array(repeating: 0.0, count: 24)
        for s in segments where cal.isDate(s.start, inSameDayAs: day) { h[cal.component(.hour, from: s.start)] += s.total }
        return h
    }

    func apps(_ days: [Date]) -> [AppUse] {
        var m: [String: AppUse] = [:]
        for d in days { for (k, u) in appsByDay[d] ?? [:] {
            var t = m[k] ?? AppUse(name: u.name, token: u.token)
            t.time += u.time; t.pickups += u.pickups; t.notifications += u.notifications
            m[k] = t
        } }
        return m.values.filter { $0.time >= 5 }.sorted { $0.time > $1.time }
    }

    func cats(_ days: [Date]) -> [(String, TimeInterval)] {
        var m: [String: TimeInterval] = [:]
        for d in days { for (k, v) in catsByDay[d] ?? [:] { m[k, default: 0] += v } }
        return m.filter { $0.value > 0 }.sorted { $0.value > $1.value }
    }
}

/// Días hacia atrás desde hoy: [hace n-1 … hoy].
private func lastDays(_ n: Int, endingAgo: Int = 0) -> [Date] {
    let cal = Calendar.current
    let today = cal.startOfDay(for: .now)
    return (0..<n).reversed().map { cal.date(byAdding: .day, value: -($0 + endingAgo), to: today)! }
}

/// Color estable de una categoría: el mismo nombre, el mismo color (paleta oscura validada).
private let palette: [Color] = [0x3987e5, 0xd95926, 0x199e70, 0xc98500, 0xd55181, 0x008300, 0x9085e9, 0xe66767].map { Color(hex: $0) }
private func catColor(_ name: String) -> Color {
    var h: UInt32 = 5381
    for b in name.utf8 { h = (h &* 33) &+ UInt32(b) }
    return palette[Int(h % UInt32(palette.count))]
}

private func change(_ now: TimeInterval, _ before: TimeInterval) -> Int? { before > 0 ? Int((now - before) / before * 100) : nil }
private func pct(_ part: TimeInterval, _ whole: TimeInterval) -> Int { whole > 0 ? Int(part / whole * 100) : 0 }
/// Duración con segundos por debajo de un minuto.
private func dur(_ t: TimeInterval) -> String { t > 0 && t < 60 ? "\(Int(t)) s" : Fmt.dur(t) }

// ═══════════ Escenas ═══════════

struct DayModel {
    var c: Collected
    var today: Date
    var previous: [Date]
}

struct DayScene: DeviceActivityReportScene {
    let context: DeviceActivityReport.Context = .day
    let content: (DayModel) -> DayReportView
    func makeConfiguration(representing data: DeviceActivityResults<DeviceActivityData>) async -> DayModel {
        let days = lastDays(8)
        return DayModel(c: await Collected.from(data), today: days.last!, previous: Array(days.dropLast()))
    }
}

struct WeekModel {
    var c: Collected
    var week: [Date]
    var previous: [Date]
}

struct WeekScene: DeviceActivityReportScene {
    let context: DeviceActivityReport.Context = .week
    let content: (WeekModel) -> WeekReportView
    func makeConfiguration(representing data: DeviceActivityResults<DeviceActivityData>) async -> WeekModel {
        WeekModel(c: await Collected.from(data), week: lastDays(7), previous: lastDays(7, endingAgo: 7))
    }
}

struct MonthModel {
    var c: Collected
    var month: [Date]
    var previous: [Date]
}

struct MonthScene: DeviceActivityReportScene {
    let context: DeviceActivityReport.Context = .month
    let content: (MonthModel) -> MonthReportView
    func makeConfiguration(representing data: DeviceActivityResults<DeviceActivityData>) async -> MonthModel {
        MonthModel(c: await Collected.from(data), month: lastDays(30), previous: lastDays(30, endingAgo: 30))
    }
}

struct TodayScene: DeviceActivityReportScene {
    let context: DeviceActivityReport.Context = .todayTotal
    let content: (String) -> TodayTotalView
    func makeConfiguration(representing data: DeviceActivityResults<DeviceActivityData>) async -> String {
        var total: TimeInterval = 0
        for await d in data { for await seg in d.activitySegments { total += seg.totalActivityDuration } }
        let m = Int(total / 60)
        return m >= 60 ? "\(m / 60)h \(m % 60)m" : "\(m) min"
    }
}

struct TodayTotalView: View {
    let text: String
    var body: some View {
        Text(text).font(.system(size: 22, weight: .medium)).foregroundStyle(C.text).lineLimit(1).minimumScaleFactor(0.6)
    }
}

// ═══════════ Piezas ═══════════

private struct Hero: View {
    let caption: String
    let total: TimeInterval
    var compare: (Int, String)?
    var detail: String?
    var goalUsed: TimeInterval?
    var goalAverage = false

    var body: some View {
        Card(padding: 22) {
            Text(caption.uppercased()).font(.system(size: 11, weight: .semibold)).kerning(1.3).foregroundStyle(C.dim)
            Text(dur(total)).font(.system(size: 46, weight: .light)).foregroundStyle(C.text).padding(.vertical, 8)
            if let (diff, text) = compare {
                HStack(spacing: 0) {
                    Text("\(diff > 0 ? "+" : "−")\(abs(diff)) %").font(.system(size: 14, weight: .medium)).foregroundStyle(diff <= 0 ? C.ok : C.accent)
                    Text("  " + text).font(.system(size: 14)).foregroundStyle(C.dim)
                }
            }
            if let detail { Text(detail).font(.system(size: 14)).foregroundStyle(C.dim).padding(.top, 6) }
            if let used = goalUsed, Store.shared.screenGoal > 0 {
                let limit = TimeInterval(Store.shared.screenGoal * 60)
                let over = used > limit
                GeometryReader { g in
                    ZStack(alignment: .leading) {
                        Capsule().fill(C.surface2)
                        Capsule().fill(over ? C.accent : C.text).frame(width: g.size.width * min(1, used / limit))
                    }
                }
                .frame(height: 6).padding(.top, 16)
                let goal = Fmt.shortDur(Store.shared.screenGoal)
                Text(goalAverage
                     ? (over ? L("Your daily average is %@ over your %@ goal", dur(used - limit), goal) : L("Your daily average is %@ under your %@ goal", dur(limit - used), goal))
                     : (over ? L("Goal %@ · %@ over", goal, dur(used - limit)) : L("Goal %@ · %@ left", goal, dur(limit - used))))
                    .font(.system(size: 13)).foregroundStyle(C.dim).padding(.top, 8)
            }
        }
        .padding(.top, 16)
    }
}

/// Rejilla de cifras de dos en dos.
private struct StatGrid: View {
    let items: [(String, String, String?)]
    var body: some View {
        LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)], spacing: 10) {
            ForEach(items.indices, id: \.self) { i in
                // la línea de detalle se reserva aunque esté vacía: todas las tarjetas miden lo mismo
                Card(padding: 16) {
                    Text(items[i].0).font(.system(size: 22, weight: .medium)).foregroundStyle(C.text).lineLimit(1).minimumScaleFactor(0.6)
                    Text(items[i].1).font(.system(size: 12)).foregroundStyle(C.dim).lineLimit(1).padding(.top, 6)
                    Text(items[i].2 ?? " ").font(.system(size: 12)).foregroundStyle(C.faint).lineLimit(1).padding(.top, 3)
                }
            }
        }
        .padding(.top, 10)
    }
}

/// Barras con media (línea discontinua) y objetivo; tocar una barra enseña su valor.
private struct Bars: View {
    let values: [TimeInterval]
    let labels: [String]
    var highlight: Int?
    var average: TimeInterval?
    var showGoal = false
    var tip: (Int) -> String
    @State private var selected: Int?

    var body: some View {
        Chart {
            ForEach(values.indices, id: \.self) { i in
                BarMark(x: .value("x", i), y: .value("min", values[i] / 60), width: .ratio(values.count > 12 ? 0.6 : 0.5))
                    .foregroundStyle(i == selected ? C.text : (i == highlight ? C.accent : Color(hex: 0x3A3A40)))
                    .clipShape(UnevenRoundedRectangle(topLeadingRadius: 4, topTrailingRadius: 4))
            }
            if let average, average > 0 {
                RuleMark(y: .value("avg", average / 60)).foregroundStyle(C.dim).lineStyle(StrokeStyle(lineWidth: 1, dash: [4, 4]))
                    .annotation(position: .top, alignment: .trailing) { Text(L("average")).font(.system(size: 10)).foregroundStyle(C.dim) }
            }
            if showGoal, Store.shared.screenGoal > 0 {
                RuleMark(y: .value("goal", Double(Store.shared.screenGoal))).foregroundStyle(C.ok).lineStyle(StrokeStyle(lineWidth: 1, dash: [4, 4]))
                    .annotation(position: .top, alignment: .leading) { Text(L("goal")).font(.system(size: 10)).foregroundStyle(C.ok) }
            }
            if let s = selected {
                RuleMark(x: .value("x", s)).foregroundStyle(.clear)
                    .annotation(position: .top, overflowResolution: .init(x: .fit, y: .disabled)) {
                        Text(tip(s)).font(.system(size: 12, weight: .medium)).foregroundStyle(C.text)
                            .padding(.horizontal, 8).padding(.vertical, 4).background(C.surface2, in: RoundedRectangle(cornerRadius: 8))
                    }
            }
        }
        .chartXAxis {
            AxisMarks(values: Array(values.indices)) { v in
                if let i = v.as(Int.self), i < labels.count, !labels[i].isEmpty {
                    AxisValueLabel { Text(labels[i]).font(.system(size: 11, weight: .medium)).foregroundStyle(i == highlight ? C.text : C.dim) }
                }
            }
        }
        .chartYAxis(.hidden)
        .chartXSelection(value: $selected)
        .frame(height: 170)
    }
}

private struct Categories: View {
    let cats: [(String, TimeInterval)]
    var body: some View {
        let total = cats.reduce(0) { $0 + $1.1 }
        Card(padding: 16) {
            GeometryReader { g in
                HStack(spacing: 2) {
                    ForEach(cats.indices, id: \.self) { i in
                        Rectangle().fill(catColor(cats[i].0)).frame(width: max(2, (g.size.width - CGFloat(cats.count - 1) * 2) * cats[i].1 / max(total, 1)))
                    }
                }
                .clipShape(Capsule())
            }
            .frame(height: 12)
            ForEach(cats.indices, id: \.self) { i in
                HStack {
                    Circle().fill(catColor(cats[i].0)).frame(width: 10, height: 10)
                    Text(cats[i].0).font(.system(size: 14)).foregroundStyle(C.text)
                    Spacer()
                    Text(dur(cats[i].1)).font(.system(size: 14, weight: .medium)).foregroundStyle(C.text)
                    Text("\(pct(cats[i].1, total)) %").font(.system(size: 13)).foregroundStyle(C.dim).frame(width: 48, alignment: .trailing)
                }
                .padding(.top, i == 0 ? 14 : 8)
            }
        }
    }
}

private struct AppList: View {
    let apps: [AppUse]
    var detail: (AppUse) -> String?
    @State private var all = false
    var body: some View {
        let total = apps.reduce(0) { $0 + $1.time }
        let top = apps.first?.time ?? 1
        Card {
            ForEach(Array((all ? apps : Array(apps.prefix(8))).enumerated()), id: \.element.id) { i, a in
                if i > 0 { Divider2(inset: 18) }
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        if let t = a.token { Label(t).labelStyle(.titleAndIcon) } else { Text(a.name).foregroundStyle(C.text) }
                        Spacer()
                        Text(dur(a.time)).font(.system(size: 13, weight: .medium)).foregroundStyle(C.text)
                    }
                    Text(([L("%d%%", pct(a.time, total))] + [detail(a)].compactMap { $0 }).joined(separator: "  ·  "))
                        .font(.system(size: 12)).foregroundStyle(C.dim)
                    GeometryReader { g in
                        ZStack(alignment: .leading) {
                            Capsule().fill(C.surface2)
                            Capsule().fill(C.text).frame(width: g.size.width * a.time / max(top, 1))
                        }
                    }
                    .frame(height: 5)
                }
                .padding(.horizontal, 18).padding(.vertical, 14)
            }
        }
        if apps.count > 8 && !all {
            Button(L("Show all %d apps", apps.count)) { all = true }.font(.system(size: 14, weight: .medium)).foregroundStyle(C.accent).padding(.top, 12)
        }
    }
}

private struct ReportLines: View {
    let lines: [(String, String)]
    var body: some View {
        Card(padding: 18) {
            ForEach(lines.indices, id: \.self) { i in
                HStack(alignment: .top, spacing: 14) {
                    Image(systemName: lines[i].0).font(.system(size: 15)).foregroundStyle(C.accent).frame(width: 20)
                    Text(lines[i].1).font(.system(size: 14)).foregroundStyle(C.text).fixedSize(horizontal: false, vertical: true)
                }
                .padding(.top, i == 0 ? 0 : 14)
            }
        }
    }
}

private func letter(_ d: Date) -> String { Schedule.letters[weekdayIndex(d)] }
private func dayLabel(_ d: Date, _ style: Date.FormatStyle) -> String { d.formatted(style) }

private struct Page<Content: View>: View {
    @ViewBuilder var content: Content
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) { content }.padding(.horizontal, 20).padding(.bottom, 40)
        }
        .scrollIndicators(.hidden)
        .background(C.bg)
        .preferredColorScheme(.dark)
    }
}

// ═══════════ Día ═══════════

struct DayReportView: View {
    let m: DayModel
    var body: some View {
        let c = m.c, d = m.today
        let total = c.total(d)
        let prev = m.previous.map { c.total($0) }.filter { $0 > 0 }
        let avg = prev.isEmpty ? 0 : prev.reduce(0, +) / Double(prev.count)
        let hours = c.hourly(d)
        let apps = c.apps([d])
        Page {
            if total == 0 {
                Card(padding: 18) { Text(L("No data for today yet.")).font(.system(size: 14)).foregroundStyle(C.dim) }.padding(.top, 16)
            } else {
                Hero(caption: L("Screen time today"), total: total, compare: change(total, avg).map { ($0, L("vs your average (%@)", dur(avg))) }, goalUsed: total)
                StatGrid(items: [
                    ("\(c.pickupsByDay[d] ?? 0)", L("pickups"), c.firstPickupByDay[d].map { L("first at %@", Fmt.hhmm($0)) }),
                    ("\(c.notificationsByDay[d] ?? 0)", L("notifications"), nil),
                    (dur(c.longestByDay[d] ?? 0), L("longest stretch"), L("without putting it down")),
                    (dur(hours.prefix(6).reduce(0, +)), L("night-time use"), L("from 00:00 to 06:00")),
                    ("\(Store.shared.attemptsToday)", L("stopped by Tapa"), L("%d avoided", Store.shared.avoidedToday)),
                    (dur(Store.shared.focus(daysAgo: 0)), L("in focus"), nil),
                ])
                let peak = hours.indices.max { hours[$0] < hours[$1] }
                SectionTitle(title: L("By hour"))
                if let p = peak, hours[p] > 0 {
                    Text(L("Peak at %@ (%@)", String(format: "%02d:00", p), dur(hours[p]))).font(.system(size: 13)).foregroundStyle(C.dim).padding(.horizontal, 4).padding(.bottom, 12)
                }
                Card(padding: 16) {
                    Bars(values: hours, labels: (0..<24).map { $0 % 6 == 0 ? String(format: "%02d", $0) : "" },
                         highlight: Calendar.current.component(.hour, from: .now), tip: { String(format: "%02d:00 · ", $0) + dur(hours[$0]) })
                }
                SectionTitle(title: L("Categories"))
                Categories(cats: c.cats([d]))
                SectionTitle(title: L("Apps"))
                AppList(apps: apps) { a in
                    [a.pickups > 0 ? L("%d pickups", a.pickups) : nil, a.notifications > 0 ? L("%d notifications", a.notifications) : nil].compactMap { $0 }.joined(separator: " · ").nilIfEmpty
                }
            }
        }
    }
}

// ═══════════ Semana ═══════════

struct WeekReportView: View {
    let m: WeekModel
    var body: some View {
        let c = m.c
        let totals = m.week.map { c.total($0) }
        let withData = totals.filter { $0 > 0 }
        let total = totals.reduce(0, +)
        let prevTotal = m.previous.map { c.total($0) }.reduce(0, +)
        let avg = withData.isEmpty ? 0 : total / Double(withData.count)
        let apps = c.apps(m.week)
        let prevApps = Dictionary(uniqueKeysWithValues: c.apps(m.previous).map { ($0.name, $0.time) })
        Page {
            if total == 0 {
                Card(padding: 18) { Text(L("No data for this week yet.")).font(.system(size: 14)).foregroundStyle(C.dim) }.padding(.top, 16)
            } else {
                Hero(caption: L("This week"), total: total, compare: change(total, prevTotal).map { ($0, L("vs the previous week")) },
                     detail: L("%@ a day on average", dur(avg)), goalUsed: avg, goalAverage: true)
                SectionTitle(title: L("Day by day"))
                Card(padding: 16) {
                    Bars(values: totals, labels: m.week.map(letter), highlight: totals.count - 1, average: avg, showGoal: true,
                         tip: { dayLabel(m.week[$0], .dateTime.weekday(.abbreviated).day()) + " · " + dur(totals[$0]) })
                }
                SectionTitle(title: L("When you use your phone"))
                Text(L("Each dot is an hour; the brighter, the more use.")).font(.system(size: 13)).foregroundStyle(C.dim).padding(.horizontal, 4).padding(.bottom, 12)
                Card(padding: 16) { Heatmap(days: m.week, c: c) }
                SectionTitle(title: L("Weekly report"))
                ReportLines(lines: report(totals: totals, apps: apps, prevApps: prevApps))
                SectionTitle(title: L("Categories"))
                Categories(cats: c.cats(m.week))
                SectionTitle(title: L("Apps"))
                AppList(apps: apps) { a in
                    guard let before = prevApps[a.name], let ch = change(a.time, before) else { return nil }
                    return "\(ch > 0 ? "↑" : "↓") \(abs(ch)) %"
                }
            }
        }
    }

    private func report(totals: [TimeInterval], apps: [AppUse], prevApps: [String: TimeInterval]) -> [(String, String)] {
        var out: [(String, String)] = []
        let done = Array(zip(m.week, totals).dropLast()).filter { $0.1 > 0 }   // hoy aún no ha terminado
        if done.count >= 2, let best = done.min(by: { $0.1 < $1.1 }), let worst = done.max(by: { $0.1 < $1.1 }) {
            out.append(("checkmark", L("Your best day: %@ (%@).", best.0.formatted(.dateTime.weekday(.wide)), dur(best.1))))
            out.append(("chart.bar", L("Your heaviest day: %@ (%@).", worst.0.formatted(.dateTime.weekday(.wide)), dur(worst.1))))
        }
        let total = apps.reduce(0) { $0 + $1.time }
        if let top = apps.first { out.append(("square.grid.2x2", L("The app you used most: %@, %@ (%d%% of the total).", top.name, dur(top.time), pct(top.time, total)))) }
        if !prevApps.isEmpty {
            let now = Dictionary(uniqueKeysWithValues: apps.map { ($0.name, $0.time) })
            let deltas = Set(now.keys).union(prevApps.keys).map { ($0, (now[$0] ?? 0) - (prevApps[$0] ?? 0)) }
            if let up = deltas.max(by: { $0.1 < $1.1 }), up.1 >= 600 { out.append(("arrow.up.right", L("Biggest increase: %@, %@ more than the previous week.", up.0, dur(up.1)))) }
            if let down = deltas.min(by: { $0.1 < $1.1 }), down.1 <= -600 { out.append(("arrow.down.right", L("Biggest drop: %@, %@ less than the previous week.", down.0, dur(-down.1)))) }
        }
        let pickups = m.week.compactMap { m.c.pickupsByDay[$0] }.filter { $0 > 0 }
        if !pickups.isEmpty { out.append(("iphone", L("You pick up your phone %d times a day on average.", pickups.reduce(0, +) / pickups.count))) }
        let night = m.week.map { m.c.hourly($0).prefix(6).reduce(0, +) }.reduce(0, +)
        if night >= 600 { out.append(("moon", L("Night-time use (00:00–06:00): %@ in total.", dur(night)))) }
        let s = Store.shared
        let stopped = (0..<7).map { s.attemptsOn($0) }.reduce(0, +), avoided = (0..<7).map { s.avoidedOn($0) }.reduce(0, +)
        let focus = (0..<7).map { s.focus(daysAgo: $0) }.reduce(0, +)
        if stopped + avoided > 0 || focus > 0 { out.append(("scope", L("Tapa stopped you %d times, you avoided %d openings and spent %@ in focus.", stopped, avoided, dur(focus)))) }
        if s.screenGoal > 0, !done.isEmpty {
            out.append(("target", L("Days under your goal: %d of %d.", done.filter { $0.1 <= TimeInterval(s.screenGoal * 60) }.count, done.count)))
        }
        return out
    }
}

/// Mapa de calor día × hora con puntos: más grande y más encendido cuanto más uso.
private struct Heatmap: View {
    let days: [Date]
    let c: Collected
    var body: some View {
        let grid = days.map { c.hourly($0) }
        let mx = max(grid.flatMap { $0 }.max() ?? 1, 1)
        VStack(spacing: 0) {
            ForEach(days.indices, id: \.self) { r in
                HStack(spacing: 0) {
                    Text(letter(days[r])).font(.system(size: 11, weight: .medium)).foregroundStyle(C.dim).frame(width: 18, alignment: .leading)
                    ForEach(0..<24, id: \.self) { h in
                        let t = grid[r][h] / mx
                        Circle()
                            .fill(grid[r][h] > 0 ? C.surface2.blended(with: C.accent, by: 0.25 + 0.75 * t) : C.surface2)
                            .frame(maxWidth: .infinity)
                            .scaleEffect(grid[r][h] > 0 ? 0.55 + 0.35 * t : 0.45)
                    }
                }
                .frame(height: 13)
            }
            HStack(spacing: 0) {
                Spacer().frame(width: 18)
                ForEach([0, 6, 12, 18], id: \.self) { h in
                    Text(String(format: "%02d", h)).font(.system(size: 10)).foregroundStyle(C.dim).frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .padding(.top, 6)
        }
    }
}

// ═══════════ Mes ═══════════

struct MonthReportView: View {
    let m: MonthModel
    var body: some View {
        let c = m.c
        let totals = m.month.map { c.total($0) }
        let withData = totals.filter { $0 > 0 }
        let total = totals.reduce(0, +)
        let avg = withData.isEmpty ? 0 : total / Double(withData.count)
        let prev = m.previous.map { c.total($0) }.filter { $0 > 0 }
        let prevAvg = prev.count >= 7 ? prev.reduce(0, +) / Double(prev.count) : 0
        Page {
            if total == 0 {
                Card(padding: 18) { Text(L("No data for this month yet.")).font(.system(size: 14)).foregroundStyle(C.dim) }.padding(.top, 16)
            } else {
                Hero(caption: L("Last 30 days"), total: total, compare: change(avg, prevAvg).map { ($0, L("daily average vs the previous 30 days")) },
                     detail: L("%@ a day on average, over %d days with data", dur(avg), withData.count), goalUsed: avg, goalAverage: true)
                SectionTitle(title: L("Calendar"))
                Text(L("The bigger and brighter the dot, the more screen time. A green ring means the day stayed under your goal."))
                    .font(.system(size: 13)).foregroundStyle(C.dim).padding(.horizontal, 4).padding(.bottom, 12)
                Card(padding: 16) { CalendarGrid(days: m.month, totals: totals) }
                if Store.shared.screenGoal > 0 {
                    let goal = TimeInterval(Store.shared.screenGoal * 60)
                    let past = Array(totals.dropLast())
                    let streak = past.reversed().prefix { $0 > 0 && $0 <= goal }.count
                    var best = 0, run = 0
                    let _ = past.forEach { if $0 > 0 && $0 <= goal { run += 1; best = max(best, run) } else { run = 0 } }
                    StatGrid(items: [
                        ("\(streak)", L("days in a row under %@", Fmt.shortDur(Store.shared.screenGoal)), L("current streak")),
                        ("\(best)", L("days: best streak this month"), nil),
                    ])
                }
                let byWeekday: [TimeInterval] = (0..<7).map { w in
                    let v = zip(m.month, totals).filter { weekdayIndex($0.0) == w && $0.1 > 0 }.map(\.1)
                    return v.isEmpty ? 0 : v.reduce(0, +) / Double(v.count)
                }
                let maxDay = byWeekday.indices.max { byWeekday[$0] < byWeekday[$1] }
                SectionTitle(title: L("By day of the week"))
                Card(padding: 16) {
                    Bars(values: byWeekday, labels: Schedule.letters, highlight: maxDay, tip: { Schedule.letters[$0] + " · " + dur(byWeekday[$0]) })
                }
                SectionTitle(title: L("Categories"))
                Categories(cats: c.cats(m.month))
                SectionTitle(title: L("Apps"))
                AppList(apps: c.apps(m.month)) { a in L("%@ a day", dur(a.time / Double(max(withData.count, 1)))) }
            }
        }
    }
}

private struct CalendarGrid: View {
    let days: [Date]
    let totals: [TimeInterval]
    var body: some View {
        let offset = weekdayIndex(days.first ?? .now)
        let mx = max(totals.max() ?? 1, 1)
        let goal = TimeInterval(Store.shared.screenGoal * 60)
        let cells: [Int?] = Array(repeating: nil, count: offset) + Array(days.indices)
        VStack(spacing: 6) {
            HStack(spacing: 0) { ForEach(0..<7, id: \.self) { Text(Schedule.letters[$0]).font(.system(size: 11, weight: .medium)).foregroundStyle(C.dim).frame(maxWidth: .infinity) } }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 0), count: 7), spacing: 8) {
                ForEach(cells.indices, id: \.self) { k in
                    if let i = cells[k] {
                        let v = totals[i], t = v / mx
                        ZStack {
                            Circle().fill(v > 0 ? C.surface2.blended(with: C.accent, by: 0.25 + 0.75 * t) : C.surface2).scaleEffect(v > 0 ? 0.45 + 0.4 * t : 0.4)
                            if goal > 0 && v > 0 && v <= goal { Circle().stroke(C.ok, lineWidth: 1.5).scaleEffect(0.9) }
                            if i == days.count - 1 { Circle().stroke(C.text, lineWidth: 1.5) }
                        }
                        .frame(height: 30)
                    } else {
                        Color.clear.frame(height: 30)
                    }
                }
            }
        }
    }
}

private extension String {
    var nilIfEmpty: String? { isEmpty ? nil : self }
}
