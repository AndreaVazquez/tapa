import FamilyControls
import Foundation
import ManagedSettings

/// Los botones del escudo. En la pausa, «Abrir» sólo funciona tras unos segundos de respirar.
final class TapaShieldAction: ShieldActionDelegate {
    private let breath: TimeInterval = 6

    override func handle(action: ShieldAction, for application: ApplicationToken, completionHandler: @escaping (ShieldActionResponse) -> Void) {
        let s = Store.shared
        let paused = s.pauseSelection.applicationTokens.contains(application) && !Engine.state().locked
        switch action {
        case .primaryButtonPressed:
            if paused { s.addAvoided() }
            completionHandler(.close)
        case .secondaryButtonPressed:
            guard paused else { completionHandler(.close); return }
            let shown = s.pauseShownAt[Store.key(application)] ?? 0
            if Date().timeIntervalSince1970 - shown < breath {
                // aún no: el escudo se queda y vuelve a pedirse
                completionHandler(.defer)
                return
            }
            Engine.grantPausePass(application)
            completionHandler(.defer)
        @unknown default:
            completionHandler(.close)
        }
    }

    override func handle(action: ShieldAction, for webDomain: WebDomainToken, completionHandler: @escaping (ShieldActionResponse) -> Void) {
        completionHandler(.close)
    }

    override func handle(action: ShieldAction, for category: ActivityCategoryToken, completionHandler: @escaping (ShieldActionResponse) -> Void) {
        if action == .primaryButtonPressed { Store.shared.addAvoided() }
        completionHandler(.close)
    }
}
