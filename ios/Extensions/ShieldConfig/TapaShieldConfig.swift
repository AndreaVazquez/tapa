import ManagedSettings
import ManagedSettingsUI
import FamilyControls
import UIKit

/// Lo que se ve al abrir una app tapada. Cambia según por qué está tapada: foco, límite o pausa.
final class TapaShieldConfig: ShieldConfigurationDataSource {
    private enum Mode { case lock, limit, pause }

    private let bg = UIColor(red: 0.043, green: 0.043, blue: 0.047, alpha: 1)
    private let accent = UIColor(red: 1, green: 0.416, blue: 0.239, alpha: 1)
    private let text = UIColor(red: 0.96, green: 0.96, blue: 0.97, alpha: 1)
    private let dim = UIColor(red: 0.557, green: 0.557, blue: 0.576, alpha: 1)

    override func configuration(shielding application: Application) -> ShieldConfiguration {
        make(name: application.localizedDisplayName, token: application.token, category: nil)
    }

    override func configuration(shielding application: Application, in category: ActivityCategory) -> ShieldConfiguration {
        make(name: application.localizedDisplayName, token: application.token, category: category.token)
    }

    override func configuration(shielding webDomain: WebDomain) -> ShieldConfiguration {
        make(name: webDomain.domain, token: nil, category: nil)
    }

    override func configuration(shielding webDomain: WebDomain, in category: ActivityCategory) -> ShieldConfiguration {
        make(name: webDomain.domain, token: nil, category: category.token)
    }

    private func mode(_ token: ApplicationToken?, _ category: ActivityCategoryToken?) -> Mode {
        let s = Store.shared
        func inSel(_ sel: FamilyActivitySelectionLike) -> Bool {
            (token.map { sel.apps.contains($0) } ?? false) || (category.map { sel.cats.contains($0) } ?? false)
        }
        if Engine.state().locked && inSel(.init(s.lockSelection)) { return .lock }
        let reached = s.reachedToday
        if s.limits.contains(where: { reached.contains($0.id.uuidString) && inSel(.init($0.selection)) }) { return .limit }
        if inSel(.init(s.pauseSelection)) { return .pause }
        return .lock
    }

    private func make(name: String?, token: ApplicationToken?, category: ActivityCategoryToken?) -> ShieldConfiguration {
        let s = Store.shared
        let app = name ?? L("This app")
        let m = mode(token, category)
        var title = "", sub = "", primary = L("Close"), secondary: String?
        switch m {
        case .lock:
            s.addAttempt()
            title = L("%@ is locked", app)
            sub = L("To unlock, open Tapa and tap your key.") + "\n" + L("Attempts today: %d", s.attemptsToday)
        case .limit:
            title = L("Today’s limit reached")
            sub = L("You’ve used up your time on %@. In Tapa, your key gives you 10 more minutes; then the limit is back.", app)
        case .pause:
            // la pausa: primero respira; el botón de abrir sólo funciona pasados unos segundos
            if let t = token {
                var shown = s.pauseShownAt
                let k = Store.key(t)
                if shown[k] == nil || Date().timeIntervalSince1970 - shown[k]! > 120 { shown[k] = Date().timeIntervalSince1970; s.pauseShownAt = shown }
            }
            title = L("Breathe")
            sub = L("You’re about to open %@. Breathe in, breathe out… still want to?", app) + "\n" + L("Avoided today: %d", s.avoidedToday)
            primary = L("Better not")
            secondary = L("Open for 15 min")
        }
        return ShieldConfiguration(
            backgroundBlurStyle: .systemUltraThinMaterialDark,
            backgroundColor: bg,
            icon: UIImage(named: "ShieldIcon"),
            title: .init(text: title, color: text),
            subtitle: .init(text: sub, color: dim),
            primaryButtonLabel: .init(text: primary, color: bg),
            primaryButtonBackgroundColor: m == .pause ? text : accent,
            secondaryButtonLabel: secondary.map { .init(text: $0, color: dim) }
        )
    }
}

/// Tokens de una selección, sin depender de FamilyControls en la comparación.
private struct FamilyActivitySelectionLike {
    let apps: Set<ApplicationToken>
    let cats: Set<ActivityCategoryToken>
    init(_ sel: FamilyActivitySelection) { apps = sel.applicationTokens; cats = sel.categoryTokens }
}
