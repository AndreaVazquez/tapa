import FamilyControls
import SwiftUI
import WidgetKit

/// Estado de la app para las vistas. La verdad vive en Store (App Group); esto lo refresca cada segundo.
@MainActor
final class Model: ObservableObject {
    @Published var now = Date()
    @Published var state = Engine.state()
    @Published var toast: String?
    @Published var onboarded = { _ = RootView.debugTab; return Store.shared.onboarded }()
    @Published var authorized = AuthorizationCenter.shared.authorizationStatus == .approved
    /// Cambia cuando algo del Store cambia (para repintar listas).
    @Published var revision = 0
    /// PIN parental pendiente (lo enseña RootView).
    @Published var pinRequest: PinRequest?

    private var timer: Timer?
    let s = Store.shared

    init() {
        timer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.tick() }
        }
    }

    func tick() {
        now = Date()
        state = Engine.state(now)
        authorized = AuthorizationCenter.shared.authorizationStatus == .approved
    }

    func changed() {
        revision += 1
        state = Engine.apply()
    }

    func say(_ m: String) { toast = m }

    // ── Permisos ──

    func requestAuthorization(child: Bool = false) async {
        do {
            try await AuthorizationCenter.shared.requestAuthorization(for: child ? .child : .individual)
            if child { s.childAuth = true }
        } catch {
            say(L("Screen Time permission wasn’t granted"))
        }
        tick()
    }

    // ── Bloqueo ──

    var canLock: Bool { !s.lockSelection.isEmptySelection }

    func lock(minutes: Int) {
        guard canLock else { say(L("First choose which apps to block")); return }
        if minutes == 0 {
            guard s.tagId != nil else { say(L("Pair your key first")); return }
            Engine.startManual()
        } else {
            Engine.addTimer(minutes: minutes)
        }
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        changed()
    }

    /// Pasa la llave: desbloquea (o vincula, si aún no hay ninguna).
    func scanKey(onMatch: @escaping () -> Void) {
        NFCReader.shared.scan(prompt: L("Hold the top of your iPhone to your key")) { [weak self] id in
            guard let self, let id else { return }
            if id == self.s.tagId { UINotificationFeedbackGenerator().notificationOccurred(.success); onMatch() }
            else { UINotificationFeedbackGenerator().notificationOccurred(.error); self.say(L("That’s not your key")) }
        }
    }

    func unlockWithKey() {
        scanKey { [weak self] in
            Engine.unlockAll()
            self?.say(L("Unlocked"))
            self?.changed()
        }
    }

    func pairKey(done: (() -> Void)? = nil) {
        guard !state.locked else { say(L("You can’t change your key while locked")); return }
        NFCReader.shared.scan(prompt: L("Hold the top of your iPhone to your new key")) { [weak self] id in
            guard let self, let id else { return }
            self.s.tagId = id
            UINotificationFeedbackGenerator().notificationOccurred(.success)
            self.say(L("Key paired"))
            self.changed()
            done?()
        }
    }
}
