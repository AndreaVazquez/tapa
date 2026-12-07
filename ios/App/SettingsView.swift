import FamilyControls
import SwiftUI
import WidgetKit

struct SettingsView: View {
    @EnvironmentObject var model: Model
    @State private var sheet: SettingsSheet?
    private var s: Store { model.s }

    enum SettingsSheet: String, Identifiable {
        case guide, parental, log, tips, style, gray, science
        var id: String { rawValue }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text(L("Settings")).font(.system(size: 30, weight: .medium)).foregroundStyle(C.text)

                SectionTitle(title: L("Key"))
                Card {
                    Row(title: L("Your key"), action: { s.tagId == nil ? model.pairKey() : model.guarded { model.pairKey() } }) {
                        Text(s.tagId.map { "···" + $0.suffix(4) } ?? L("Pair")).font(.system(size: 14)).foregroundStyle(C.dim)
                    }
                    Divider2()
                    Row(L("Which NFC tag to buy"), sub: L("Stickers, keyrings or a 3D-printed Tapa")) { sheet = .guide }
                    Divider2()
                    Row(title: L("Strict mode"), sub: L("While locked, no app can be deleted")) {
                        Toggle("", isOn: Binding(get: { s.strict }, set: { on in
                            if !on && model.state.locked { model.say(L("Unlock with your key first")); return }
                            if !on { model.guarded { s.strict = false; model.changed() } } else { s.strict = true; model.changed() }
                        })).labelsHidden()
                    }
                }

                SectionTitle(title: L("Parental control"))
                parental

                SectionTitle(title: L("Permissions"))
                Card {
                    Row(title: L("Screen Time"), sub: L("Needed to block apps"), action: model.authorized ? nil : { Task { await model.requestAuthorization() } }) {
                        Text(model.authorized ? L("Active") : L("Allow")).font(.system(size: 14, weight: .medium)).foregroundStyle(model.authorized ? C.ok : C.accent)
                    }
                    Divider2()
                    Row(title: "NFC", sub: L("To read your key")) {
                        Text(NFCReader.available ? L("Active") : L("Not available")).font(.system(size: 14, weight: .medium)).foregroundStyle(NFCReader.available ? C.ok : C.accent)
                    }
                }

                SectionTitle(title: L("Widgets"))
                Card {
                    Row(title: L("Widget style"), sub: L("Theme and dot shape"), action: { sheet = .style }) {
                        Image(systemName: "paintpalette").foregroundStyle(C.accent)
                    }
                }
                Text(L("To add them: long-press the Home Screen → Edit → Add Widget → Tapa. To give one widget its own style: long-press it → Edit Widget."))
                    .font(.system(size: 12)).foregroundStyle(C.faint).padding(.horizontal, 4).padding(.top, 10)

                SectionTitle(title: L("More"))
                Card {
                    Row(L("Grayscale screen"), sub: L("Cuts 20–40 min of phone a day")) { sheet = .gray }
                    Divider2()
                    Row(L("Why it works")) { sheet = .science }
                    Divider2()
                    Row(L("Show the welcome again")) {
                        model.guarded { s.onboarded = false; model.onboarded = false }
                    }
                    Divider2()
                    Row(L("Source code"), sub: L("Tapa %@ · free and open source (GPL-3.0)", Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "")) {
                        UIApplication.shared.open(AppGroup.repoURL)
                    }
                }
            }
            .padding(.horizontal, 20).padding(.top, 16).padding(.bottom, 40)
            .id(model.revision)
        }
        .background(C.bg)
        .sheet(item: $sheet) { which in
            switch which {
            case .guide: KeyGuideSheet()
            case .parental: ParentalIntro()
            case .log: ParentalLog()
            case .tips: TextSheet(title: L("How to make it airtight"), text: L("PARENTAL_TIPS_IOS"))
            case .style: WidgetStyleSheet()
            case .gray: TextSheet(title: L("Grayscale screen"), text: L("GRAYSCALE_IOS"))
            case .science: ScienceSheet()
            }
        }
    }

    // ── Control parental ──

    @ViewBuilder private var parental: some View {
        Card {
            if !s.parental {
                Row(title: L("Parental control"), sub: L("A PIN so a child can’t relax the rules"), action: { sheet = .parental }) {
                    Text(L("Turn on")).font(.system(size: 14, weight: .medium)).foregroundStyle(C.accent)
                }
            } else {
                Row(title: L("Parental control"), sub: L("Relaxing any rule asks for the PIN")) {
                    Text(L("Active")).font(.system(size: 14, weight: .medium)).foregroundStyle(C.ok)
                }
                Divider2()
                Row(title: L("Family Sharing"), sub: s.childAuth ? L("Tapa can’t be deleted without you") : L("Authorise with the adult’s Apple Account"),
                    action: s.childAuth ? nil : { Task { await model.requestAuthorization(child: true); model.changed() } }) {
                    Text(s.childAuth ? L("Active") : L("Turn on")).font(.system(size: 14, weight: .medium)).foregroundStyle(s.childAuth ? C.ok : C.accent)
                }
                Divider2()
                Row(title: L("Prevent deleting apps"), sub: L("No app can be deleted, Tapa included")) {
                    Toggle("", isOn: Binding(get: { s.denyRemoval }, set: { on in
                        if on { s.denyRemoval = true; model.changed() } else { model.guarded { s.denyRemoval = false; model.changed() } }
                    })).labelsHidden()
                }
                Divider2()
                Row(L("Log"), sub: L("Wrong PINs")) { sheet = .log }
                Divider2()
                Row(L("How to make it airtight")) { sheet = .tips }
                Divider2()
                Row(L("Change PIN")) { model.guarded { model.pinRequest = PinRequest(create: true) { model.say(L("PIN saved")); model.changed() } } }
                Divider2()
                Row(L("Remove parental control")) { model.guarded { Pin.clear(); model.say(L("Parental control removed")); model.changed() } }
            }
        }
    }
}

struct ParentalIntro: View {
    @EnvironmentObject var model: Model
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        SheetBox(title: L("Parental control")) {
            Text(L("For a child’s or teenager’s iPhone. Everything that relaxes the rules will ask for a PIN that only you know.")).font(.system(size: 14)).foregroundStyle(C.dim)
            Feature(icon: "lock", title: L("Nothing gets relaxed without the PIN"), sub: L("Removing apps from the list, lengthening limits, editing schedules or changing the key."))
            Feature(icon: "key", title: L("You keep the key"), sub: L("Instead of the 10-minute emergency countdown, an adult unlocks with the PIN."))
            Feature(icon: "person.2", title: L("With Family Sharing"), sub: L("If you authorise Tapa with your Apple Account, it can’t be deleted or switched off without you."))
            Feature(icon: "trash.slash", title: L("No deleting apps"), sub: L("Optional: while it’s on, no app can be deleted from the iPhone."))
            BigButton(label: L("Create PIN")) {
                dismiss()
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) {
                    model.pinRequest = PinRequest(create: true) { model.say(L("PIN saved")); model.changed() }
                }
            }
            .padding(.top, 28)
            BigButton(label: L("Not now"), style: .ghost) { dismiss() }.padding(.top, 8)
        }
    }
}

struct ParentalLog: View {
    var body: some View {
        SheetBox(title: L("Log")) {
            let log = Store.shared.log
            if log.isEmpty { Text(L("Nothing to report.")).font(.system(size: 14)).foregroundStyle(C.dim) }
            ForEach(log) { e in
                Text("• " + L("%@ · wrong PIN", e.at.formatted(date: .abbreviated, time: .shortened)))
                    .font(.system(size: 14)).foregroundStyle(C.text).padding(.vertical, 6)
            }
        }
    }
}

struct TextSheet: View {
    let title: String
    let text: String
    var body: some View {
        SheetBox(title: title) { Text(text).font(.system(size: 14)).foregroundStyle(C.dim) }
    }
}

struct ScienceSheet: View {
    var body: some View {
        SheetBox(title: L("Why it works")) {
            ForEach([
                (L("Pause before opening"), L("A short pause with the option not to open cut app openings by 57% after 6 weeks (Grüning et al., PNAS 2023). Turn it on in Apps.")),
                (L("Physical friction"), L("Having to go and get your key breaks the automatic habit of opening the app.")),
                (L("Grayscale screen"), L("20–40 min less phone a day in several studies.")),
                (L("No phone in bed"), L("Putting it away 30 min before bed improved sleep and mood (PLOS One 2020). Use a night schedule.")),
                (L("Measuring yourself"), L("Seeing your numbers every day helps you notice the habit.")),
            ], id: \.0) { t, d in
                Text(t).font(.system(size: 16, weight: .medium)).foregroundStyle(C.text).padding(.top, 14).padding(.bottom, 4)
                Text(d).font(.system(size: 14)).foregroundStyle(C.dim)
            }
        }
    }
}

/// Tema y forma de los puntos para todos los widgets. Cada widget puede elegir el suyo al editarlo.
struct WidgetStyleSheet: View {
    @State private var theme = Store.shared.widgetTheme
    @State private var square = Store.shared.widgetSquare
    @State private var shape = Store.shared.widgetSquare ? 1 : 0

    var body: some View {
        SheetBox(title: L("Widget style")) {
            Text(L("Applies to every widget set to “App style”. To give one widget its own style, long-press it → Edit Widget."))
                .font(.system(size: 13)).foregroundStyle(C.dim).padding(.bottom, 16)
            LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
                ForEach(WTheme.all) { t in
                    Button {
                        theme = t.id
                        Store.shared.widgetTheme = t.id
                        WidgetCenter.shared.reloadAllTimelines()
                    } label: {
                        VStack(spacing: 8) {
                            DotArtView(theme: t, square: square, art: WidgetArt.status).aspectRatio(1, contentMode: .fit)
                                .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).stroke(theme == t.id ? C.accent : .clear, lineWidth: 2))
                            Text(t.name).font(.system(size: 13, weight: .medium)).foregroundStyle(theme == t.id ? C.text : C.dim)
                        }
                    }
                    .buttonStyle(.plain)
                }
            }
            Text(L("Dot shape").uppercased()).font(.system(size: 11, weight: .semibold)).kerning(1.3).foregroundStyle(C.dim).padding(.top, 20).padding(.bottom, 10)
            Segmented(labels: [L("Dots"), L("Pixels")], selected: $shape) { i in
                square = i == 1
                Store.shared.widgetSquare = square
                WidgetCenter.shared.reloadAllTimelines()
            }
        }
    }
}
