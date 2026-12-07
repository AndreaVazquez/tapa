import FamilyControls
import SwiftUI

@main
struct TapaApp: App {
    @StateObject private var model = Model()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .preferredColorScheme(.dark)
                .tint(C.accent)
        }
        .onChange(of: phase) { _, p in
            // al volver a la app, los escudos se ponen al día por si se perdió algún aviso
            if p == .active { model.changed() }
            if p == .background { Store.shared.pinPassUntil = nil }
        }
    }
}

struct RootView: View {
    @EnvironmentObject var model: Model
    @State private var tab = RootView.debugTab

    var body: some View {
        Group {
            if model.onboarded {
                TabView(selection: $tab) {
                    FocusView(tab: $tab).tabItem { Label(L("Focus"), systemImage: "circle.inset.filled") }.tag(0)
                    UsageView().tabItem { Label(L("Usage"), systemImage: "chart.bar.fill") }.tag(1)
                    AppsView().tabItem { Label(L("Apps"), systemImage: "square.grid.2x2.fill") }.tag(2)
                    SettingsView().tabItem { Label(L("Settings"), systemImage: "slider.horizontal.3") }.tag(3)
                }
            } else {
                OnboardingView()
            }
        }
        .background(C.bg.ignoresSafeArea())
        .toast($model.toast)
        .sheet(item: $model.pinRequest) { PinSheet(request: $0) }
        .onAppear { Engine.syncAll() }
    }

    /// Sólo depuración (capturas en el simulador): -tab N salta la bienvenida y abre esa pestaña.
    static var debugTab: Int {
        #if DEBUG
        if let i = CommandLine.arguments.firstIndex(of: "-tab"), i + 1 < CommandLine.arguments.count, let t = Int(CommandLine.arguments[i + 1]) {
            Store.shared.onboarded = true
            return t
        }
        #endif
        return 0
    }
}

// ═══════════ Bienvenida ═══════════

struct OnboardingView: View {
    @EnvironmentObject var model: Model
    @State private var page = 0
    @State private var picking = false
    @State private var selection = Store.shared.lockSelection
    private let pages = 6

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 6) {
                ForEach(0..<pages, id: \.self) { i in
                    Capsule().fill(i == page ? C.accent : C.surface2).frame(width: i == page ? 22 : 6, height: 6)
                }
            }
            .padding(.top, 20).padding(.bottom, 8)
            ScrollView {
                VStack(alignment: .leading, spacing: 0) { content }
                    .padding(.horizontal, 24).padding(.bottom, 24)
                    .id(page)
                    .transition(.opacity.combined(with: .move(edge: .bottom)))
            }
            VStack(spacing: 8) { footer }.padding(.horizontal, 24).padding(.bottom, 20)
        }
        .background(C.bg.ignoresSafeArea())
        .animation(.easeOut(duration: 0.25), value: page)
        .familyActivityPicker(isPresented: $picking, selection: $selection)
    }

    private func title(_ s: String, center: Bool = false) -> some View {
        Text(s).font(.system(size: 28, weight: .medium)).foregroundStyle(C.text).padding(.top, 20)
            .frame(maxWidth: .infinity, alignment: center ? .center : .leading).multilineTextAlignment(center ? .center : .leading)
    }

    private func sub(_ s: String, center: Bool = false) -> some View {
        Text(s).font(.system(size: 15)).foregroundStyle(C.dim).padding(.top, 10)
            .frame(maxWidth: .infinity, alignment: center ? .center : .leading).multilineTextAlignment(center ? .center : .leading)
    }

    @ViewBuilder private var content: some View {
        switch page {
        case 0:
            Image("Logo").resizable().frame(width: 72, height: 72).padding(.top, 24)
            title(L("Hi, this is Tapa"))
            sub(L("It locks the apps that hook you. To open them again you’ll have to get up and fetch your key."))
            Feature(icon: "lock", title: L("Locked with a key"), sub: L("Only comes off when you hold your iPhone to your key."))
            Feature(icon: "wind", title: L("A pause to breathe"), sub: L("A few seconds before opening an app. Enough to think twice."))
            Feature(icon: "chart.bar", title: L("Daily limits"), sub: L("When you reach the time you chose, the app closes until tomorrow."))
        case 1:
            title(L("One permission"))
            sub(L("Tapa uses Apple’s Screen Time to block apps. Everything stays on your iPhone: Apple doesn’t even let Tapa know which apps you use."))
            Card {
                Row(title: L("Screen Time"), sub: L("Required · To block the apps you choose"), action: model.authorized ? nil : { Task { await model.requestAuthorization() } }) {
                    Text(model.authorized ? L("Done") : L("Allow")).font(.system(size: 14, weight: .medium)).foregroundStyle(model.authorized ? C.ok : C.accent)
                }
            }
            .padding(.top, 28)
            Card(padding: 16) {
                Text(L("Is this iPhone for a child?")).font(.system(size: 15, weight: .medium)).foregroundStyle(C.text)
                Text(L("If the child’s Apple Account is in your Family Sharing, authorise Tapa with yours instead: then Tapa can’t be deleted or switched off without you.")).font(.system(size: 13)).foregroundStyle(C.dim).padding(.top, 6)
                Button(L("Authorise with Family Sharing")) { Task { await model.requestAuthorization(child: true) } }
                    .font(.system(size: 14, weight: .medium)).foregroundStyle(C.accent).padding(.top, 12)
            }
            .padding(.top, 12)
        case 2:
            title(L("Your key"))
            sub(L("Any NFC tag works as a key. You don’t need to write anything to it: Tapa only reads its serial number."))
            KeyGuideContent()
        case 3:
            let paired = Store.shared.tagId != nil
            ZStack {
                Ring(progress: paired ? 1 : 0, color: paired ? C.ok : C.accent, title: "", subtitle: "", pulsing: !paired)
                Image(systemName: paired ? "checkmark" : "wave.3.right").font(.system(size: 44)).foregroundStyle(paired ? C.ok : C.text)
            }
            .frame(width: 170, height: 170).frame(maxWidth: .infinity).padding(.top, 24)
            title(paired ? L("Key paired") : L("Pair your key"), center: true)
            sub(paired ? L("Only this key can unlock your iPhone. Scan another one to replace it.")
                : (NFCReader.available ? L("Tap the button and hold the top of your iPhone to the tag.") : L("This device can’t read NFC tags.")), center: true)
        case 4:
            title(L("Which apps hook you?"))
            sub(L("They get locked when you press Lock. You can change them any time."))
            Card(padding: 16) {
                Text(selection.isEmptySelection ? L("Nothing chosen yet") : L("%d apps, categories or websites", selection.count))
                    .font(.system(size: 15)).foregroundStyle(C.text)
                Button(L("Choose apps")) { picking = true }.font(.system(size: 14, weight: .medium)).foregroundStyle(C.accent).padding(.top, 10)
            }
            .padding(.top, 24)
        default:
            ZStack {
                Ring(progress: 1, color: C.accent, title: "", subtitle: "")
                Image(systemName: "checkmark").font(.system(size: 44)).foregroundStyle(C.text)
            }
            .frame(width: 150, height: 150).frame(maxWidth: .infinity).padding(.top, 24)
            title(L("All set"), center: true)
            sub(L("Here’s how it works:"), center: true)
            Feature(icon: "lock", title: L("Lock"), sub: L("Choose how long and press Lock."))
            Feature(icon: "wave.3.right", title: L("Unlock"), sub: L("Press “Tap your key” and hold your iPhone to it."))
            Feature(icon: "square.grid.2x2", title: L("Fine-tune"), sub: L("In Apps you can add a breathing pause or a daily limit."))
        }
    }

    @ViewBuilder private var footer: some View {
        switch page {
        case 0: BigButton(label: L("Get started")) { page = 1 }
        case 1: BigButton(label: model.authorized ? L("Next") : L("I’ll do it later"), style: model.authorized ? .primary : .secondary) { page = 2 }
        case 2:
            BigButton(label: L("I have one")) { page = 3 }
            BigButton(label: L("I don’t have a key yet"), style: .ghost) { page = 4 }
        case 3:
            if Store.shared.tagId == nil, NFCReader.available {
                BigButton(label: L("Scan my key")) { model.pairKey() }
                BigButton(label: L("I don’t have a key yet"), style: .ghost) { page = 4 }
            } else {
                BigButton(label: L("Next")) { page = 4 }
            }
        case 4:
            BigButton(label: selection.isEmptySelection ? L("Skip for now") : L("Save"), style: selection.isEmptySelection ? .secondary : .primary) {
                Store.shared.lockSelection = selection
                page = 5
            }
        default:
            BigButton(label: L("Go to Tapa")) {
                Store.shared.onboarded = true
                model.onboarded = true
                Engine.syncAll()
            }
        }
    }
}

// ═══════════ Guía de la llave ═══════════

struct KeyGuideContent: View {
    var body: some View {
        Feature(icon: "wave.3.right.circle", title: L("NFC stickers (NTAG213 or NTAG215)"),
                sub: L("The cheapest option: a few cents each in packs of 10 or 20. Search for “NTAG215 NFC stickers 25 mm”. They work on every phone, Android included."))
        Feature(icon: "key", title: L("NFC keyring or card"), sub: L("The same chip in another shape. Check that it says NTAG or NFC 13.56 MHz."))
        Feature(icon: "cube", title: L("Print a Tapa"), sub: L("A 3D model with a slot for a 25 mm sticker. Free on GitHub."))
        Link(L("See the 3D models"), destination: AppGroup.repoURL.appendingPathComponent("tree/main/stl"))
            .font(.system(size: 14, weight: .medium)).foregroundStyle(C.accent).padding(.leading, 60).padding(.top, 10)
        VStack(alignment: .leading, spacing: 6) {
            Text(L("These won’t work")).font(.system(size: 14, weight: .medium)).foregroundStyle(C.text)
            Text(L("Bank cards and phones (they change their number on every read) and 125 kHz RFID fobs (old garage or gym keys). Got a transit or hotel card? Try it: many of them work."))
                .font(.system(size: 13)).foregroundStyle(C.dim)
        }
        .padding(16).frame(maxWidth: .infinity, alignment: .leading)
        .background(C.accent.opacity(0.11), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .padding(.top, 24)
        Feature(icon: "moon", title: L("Where to keep it"), sub: L("Far from where you use your phone: another room, by the front door, in a drawer. What works is having to get up."))
        Feature(icon: "iphone.gen3", title: L("Where to hold it"), sub: L("On iPhone the NFC reader is at the top edge, next to the camera."))
    }
}

struct KeyGuideSheet: View {
    var body: some View {
        SheetBox(title: L("Your key")) {
            Text(L("Any NFC tag works as a key. You don’t need to write anything to it: Tapa only reads its serial number.")).font(.system(size: 14)).foregroundStyle(C.dim)
            KeyGuideContent()
        }
    }
}
