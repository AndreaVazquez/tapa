import AppIntents
import SwiftUI
import WidgetKit

@main
struct TapaWidgets: WidgetBundle {
    var body: some Widget {
        StatusWidget()
        QuickWidget()
        FocusWidget()
        LockScreenWidget()
    }
}

// ═══════════ Estilo de cada widget (Editar widget) ═══════════

enum ThemeOption: String, AppEnum {
    case app, graphite, paper, phosphor, amber, ice, sakura, glass
    static var typeDisplayRepresentation: TypeDisplayRepresentation = "Theme"
    static var caseDisplayRepresentations: [ThemeOption: DisplayRepresentation] = [
        .app: "App style", .graphite: "Graphite", .paper: "Paper", .phosphor: "Phosphor",
        .amber: "Amber", .ice: "Ice", .sakura: "Sakura", .glass: "Glass",
    ]
}

enum ShapeOption: String, AppEnum {
    case app, dots, pixels
    static var typeDisplayRepresentation: TypeDisplayRepresentation = "Dot shape"
    static var caseDisplayRepresentations: [ShapeOption: DisplayRepresentation] = [.app: "App style", .dots: "Dots", .pixels: "Pixels"]
}

struct StyleIntent: WidgetConfigurationIntent {
    static var title: LocalizedStringResource = "Widget style"
    static var description = IntentDescription("Theme and dot shape")
    @Parameter(title: "Theme", default: .app) var theme: ThemeOption
    @Parameter(title: "Dot shape", default: .app) var shape: ShapeOption
}

// ═══════════ Datos ═══════════

struct Entry: TimelineEntry {
    let date: Date
    let snap: WidgetSnapshot
    let theme: WTheme
    let square: Bool
}

struct Provider: AppIntentTimelineProvider {
    private func style(_ c: StyleIntent) -> (WTheme, Bool) {
        let s = Store.shared
        let theme = WTheme.get(c.theme == .app ? s.widgetTheme : c.theme.rawValue)
        let square = c.shape == .app ? s.widgetSquare : c.shape == .pixels
        return (theme, square)
    }

    func placeholder(in context: Context) -> Entry {
        Entry(date: .now, snap: .sample, theme: .get(nil), square: false)
    }

    func snapshot(for c: StyleIntent, in context: Context) async -> Entry {
        let (t, sq) = style(c)
        return Entry(date: .now, snap: context.isPreview ? .sample : .current(), theme: t, square: sq)
    }

    /// Bloqueado: una entrada por minuto para que corra la cuenta. Libre: cada 15 min.
    func timeline(for c: StyleIntent, in context: Context) async -> Timeline<Entry> {
        let (t, sq) = style(c)
        let now = Date()
        let snap = WidgetSnapshot.current(now)
        guard snap.locked else {
            return Timeline(entries: [Entry(date: now, snap: snap, theme: t, square: sq)], policy: .after(now.addingTimeInterval(15 * 60)))
        }
        let end = snap.span?.end ?? now.addingTimeInterval(60 * 60)
        let minutes = max(1, min(60, Int(end.timeIntervalSince(now) / 60) + 1))
        let entries = (0..<minutes).map { i -> Entry in
            var s = snap
            s.now = now.addingTimeInterval(Double(i) * 60)
            return Entry(date: s.now, snap: s, theme: t, square: sq)
        }
        return Timeline(entries: entries, policy: .atEnd)
    }
}

// ═══════════ Vistas ═══════════

struct DotWidgetView: View {
    let entry: Entry
    let art: (DotPainter, WidgetSnapshot) -> Void
    var body: some View {
        Canvas { ctx, size in art(DotPainter(ctx: ctx, size: size, theme: entry.theme, square: entry.square), entry.snap) }
            .containerBackground(for: .widget) {
                if entry.theme.clear { Rectangle().fill(.ultraThinMaterial) } else { entry.theme.bg }
            }
    }
}

struct StatusWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "status", intent: StyleIntent.self, provider: Provider()) { DotWidgetView(entry: $0, art: WidgetArt.status) }
            .configurationDisplayName(L("Status"))
            .description(L("Free or in focus, with the time left"))
            .supportedFamilies([.systemSmall])
            .contentMarginsDisabled()
    }
}

struct FocusWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "focus", intent: StyleIntent.self, provider: Provider()) { DotWidgetView(entry: $0, art: WidgetArt.focus) }
            .configurationDisplayName(L("Focus"))
            .description(L("Focus time, avoided openings and your week"))
            .supportedFamilies([.systemSmall])
            .contentMarginsDisabled()
    }
}

/// Estado a la izquierda y tres botones: 30 min, 1 h y hasta la llave.
struct QuickWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "quick", intent: StyleIntent.self, provider: Provider()) { entry in
            DotWidgetView(entry: entry, art: WidgetArt.quick)
                .overlay {
                    if !entry.snap.locked {
                        HStack(spacing: 0) {
                            Color.clear.frame(maxWidth: .infinity).layoutPriority(2)
                            ForEach([30, 60, 0], id: \.self) { m in
                                Button(intent: LockIntent(minutes: m)) { Color.clear.contentShape(Rectangle()) }
                                    .buttonStyle(.plain).frame(maxWidth: .infinity)
                            }
                        }
                    }
                }
        }
        .configurationDisplayName(L("Quick lock"))
        .description(L("30 min, 1 h or until your key, without opening the app"))
        .supportedFamilies([.systemMedium])
        .contentMarginsDisabled()
    }
}

/// Pantalla de bloqueo: un anillo o una línea con el estado.
struct LockScreenWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "lockscreen", provider: LockProvider()) { entry in
            LockScreenView(entry: entry).containerBackground(for: .widget) { Color.clear }
        }
        .configurationDisplayName("Tapa")
        .description(L("Free or in focus, with the time left"))
        .supportedFamilies([.accessoryCircular, .accessoryRectangular])
    }
}

struct LockProvider: TimelineProvider {
    private let p = Provider()
    func placeholder(in context: Context) -> Entry { p.placeholder(in: context) }
    func getSnapshot(in context: Context, completion: @escaping (Entry) -> Void) { completion(Entry(date: .now, snap: .current(), theme: .get(nil), square: false)) }
    func getTimeline(in context: Context, completion: @escaping (Timeline<Entry>) -> Void) {
        Task { completion(await p.timeline(for: StyleIntent(), in: context)) }
    }
}

struct LockScreenView: View {
    let entry: Entry
    @Environment(\.widgetFamily) private var family

    var body: some View {
        let d = entry.snap
        let left = d.span.map { $0.end.timeIntervalSince(d.now) }
        let progress = d.span.map { max(0, min(1, $0.end.timeIntervalSince(d.now) / max($0.end.timeIntervalSince($0.from), 1))) } ?? (d.locked ? 1 : 0)
        switch family {
        case .accessoryCircular:
            Gauge(value: progress) {
                Image(systemName: d.locked ? "lock.fill" : "lock.open")
            } currentValueLabel: {
                Text(d.locked ? (left.map { Fmt.hm($0 + 59) } ?? "∞") : "–")
            }
            .gaugeStyle(.accessoryCircular)
        default:
            VStack(alignment: .leading, spacing: 2) {
                Text(d.locked ? L("In focus") : "Tapa").font(.system(size: 12, weight: .semibold)).textCase(.uppercase)
                Text(d.locked ? (left.map { Fmt.hm($0 + 59) } ?? L("until your key")) : L("Free")).font(.system(size: 22, weight: .semibold, design: .monospaced))
                Text(L("Focus today") + " " + Fmt.hm(d.focusWeek[6])).font(.system(size: 11)).opacity(0.7)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}
