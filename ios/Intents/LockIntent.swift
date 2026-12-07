import AppIntents
import Foundation

/**
 * Botones del widget «Bloqueo rápido». Es un LiveActivityIntent para que se ejecute en el proceso de la app,
 * que es la que tiene permiso de Screen Time para poner los escudos.
 */
struct LockIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Lock"
    static var isDiscoverable = false

    /// 0 = hasta pasar la llave
    @Parameter(title: "Minutes") var minutes: Int

    init() { minutes = 0 }
    init(minutes: Int) { self.minutes = minutes }

    func perform() async throws -> some IntentResult {
        let s = Store.shared
        guard !s.lockSelection.isEmptySelection else { return .result() }
        if minutes == 0 {
            if s.tagId != nil { Engine.startManual() }
        } else {
            Engine.addTimer(minutes: minutes)
        }
        return .result()
    }
}
