import DeviceActivity
import ManagedSettings
import SwiftUI

/// Los datos de Screen Time sólo se pueden leer y pintar aquí dentro; la app sólo enseña la vista.
@main
struct TapaReport: DeviceActivityReportExtension {
    var body: some DeviceActivityReportScene {
        UsageScene { UsageReportView(data: $0) }
        TodayScene { TodayTotalView(text: $0) }
    }
}

struct UsageData {
    struct AppTime: Identifiable {
        let id = UUID()
        let token: ApplicationToken?
        let name: String
        let time: TimeInterval
    }
    /// 7 días, del más antiguo a hoy.
    var days: [(date: Date, total: TimeInterval)] = []
    var pickupsToday = 0
    var topToday: [AppTime] = []
    var today: TimeInterval { days.last?.total ?? 0 }
    var yesterday: TimeInterval { days.count > 1 ? days[days.count - 2].total : 0 }
}

struct UsageScene: DeviceActivityReportScene {
    let context: DeviceActivityReport.Context = .usage
    let content: (UsageData) -> UsageReportView

    func makeConfiguration(representing data: DeviceActivityResults<DeviceActivityData>) async -> UsageData {
        var byDay: [Date: TimeInterval] = [:]
        var apps: [String: (ApplicationToken?, TimeInterval)] = [:]
        var pickups = 0
        let today = Calendar.current.startOfDay(for: .now)
        for await d in data {
            for await seg in d.activitySegments {
                let day = Calendar.current.startOfDay(for: seg.dateInterval.start)
                byDay[day, default: 0] += seg.totalActivityDuration
                guard day == today else { continue }
                for await cat in seg.categories {
                    for await a in cat.applications {
                        let name = a.application.localizedDisplayName ?? a.application.bundleIdentifier ?? "?"
                        apps[name] = (a.application.token, (apps[name]?.1 ?? 0) + a.totalActivityDuration)
                        pickups += a.numberOfPickups
                    }
                }
            }
        }
        var out = UsageData()
        out.days = (0..<7).reversed().map { ago in
            let day = Calendar.current.date(byAdding: .day, value: -ago, to: today)!
            return (day, byDay[day] ?? 0)
        }
        out.pickupsToday = pickups
        out.topToday = apps.map { UsageData.AppTime(token: $0.value.0, name: $0.key, time: $0.value.1) }
            .sorted { $0.time > $1.time }.prefix(8).map { $0 }
        return out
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

/// La pestaña Uso: hoy, desbloqueos, semana y apps más usadas (como en Android).
struct UsageReportView: View {
    let data: UsageData

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Card(padding: 22) {
                Text(L("Screen time today").uppercased()).font(.system(size: 11, weight: .semibold)).kerning(1.3).foregroundStyle(C.dim)
                Text(Fmt.dur(data.today)).font(.system(size: 48, weight: .light)).foregroundStyle(C.text).padding(.vertical, 10)
                if data.yesterday > 0 {
                    let diff = Int((data.today - data.yesterday) / data.yesterday * 100)
                    HStack(spacing: 0) {
                        Text("\(diff > 0 ? "+" : "−")\(abs(diff)) %").font(.system(size: 14, weight: .medium)).foregroundStyle(diff <= 0 ? C.ok : C.accent)
                        Text("  " + L("vs yesterday (%@)", Fmt.dur(data.yesterday))).font(.system(size: 14)).foregroundStyle(C.dim)
                    }
                }
            }
            .padding(.top, 24)

            HStack(spacing: 10) {
                Card(padding: 16) {
                    Text("\(data.pickupsToday)").font(.system(size: 24, weight: .medium)).foregroundStyle(C.text)
                    Text(L("pickups")).font(.system(size: 12)).foregroundStyle(C.dim).padding(.top, 6)
                }
                Card(padding: 16) {
                    Text("\(data.topToday.count)").font(.system(size: 24, weight: .medium)).foregroundStyle(C.text)
                    Text(L("apps used")).font(.system(size: 12)).foregroundStyle(C.dim).padding(.top, 6)
                }
            }
            .padding(.top, 10)

            SectionTitle(title: L("Last 7 days"))
            week

            SectionTitle(title: L("Most used today"))
            Card {
                if data.topToday.isEmpty {
                    Text(L("No data for today yet.")).font(.system(size: 14)).foregroundStyle(C.dim).padding(18)
                }
                let top = data.topToday.first?.time ?? 1
                ForEach(Array(data.topToday.enumerated()), id: \.element.id) { i, a in
                    if i > 0 { Divider2() }
                    VStack(alignment: .leading, spacing: 10) {
                        HStack {
                            if let t = a.token { Label(t).labelStyle(.titleAndIcon) } else { Text(a.name).foregroundStyle(C.text) }
                            Spacer()
                            Text(Fmt.dur(a.time)).font(.system(size: 13, weight: .medium)).foregroundStyle(C.dim)
                        }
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
        }
        .preferredColorScheme(.dark)
    }

    private var week: some View {
        let past = data.days.dropLast().map(\.total).filter { $0 > 0 }
        let avg = past.isEmpty ? 0 : past.reduce(0, +) / Double(past.count)
        let mx = max(data.days.map(\.total).max() ?? 1, 1)
        return Card(padding: 18) {
            if avg > 0 { Text(L("Average %@ a day", Fmt.dur(avg))).font(.system(size: 13)).foregroundStyle(C.dim).padding(.bottom, 14) }
            HStack(alignment: .bottom, spacing: 0) {
                ForEach(Array(data.days.enumerated()), id: \.offset) { i, d in
                    let isToday = i == data.days.count - 1
                    VStack(spacing: 6) {
                        Text(d.total > 0 ? String(format: "%.1f", d.total / 3600) : "").font(.system(size: 10)).foregroundStyle(isToday ? C.text : C.faint)
                        RoundedRectangle(cornerRadius: 8).fill(isToday ? C.accent : C.surface2)
                            .frame(width: 26, height: max(4, 120 * d.total / mx))
                        Text(Schedule.letters[(Calendar.current.component(.weekday, from: d.date) + 5) % 7])
                            .font(.system(size: 12, weight: .medium)).foregroundStyle(isToday ? C.text : C.dim)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .frame(height: 166, alignment: .bottom)
        }
    }
}
