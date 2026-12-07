import DeviceActivity
import Foundation

/**
 * iOS despierta a esta extensión cuando empieza o acaba un tramo programado (horarios, temporizador,
 * emergencia, pases) o cuando se agota un límite diario. Aquí se ponen y se quitan los escudos.
 */
final class TapaMonitor: DeviceActivityMonitor {
    override func intervalDidStart(for activity: DeviceActivityName) {
        super.intervalDidStart(for: activity)
        // nuevo día: los límites agotados se guardan por fecha, así que basta con repintar
        Engine.apply()
    }

    override func intervalDidEnd(for activity: DeviceActivityName) {
        super.intervalDidEnd(for: activity)
        let s = Store.shared
        let soon = Date().addingTimeInterval(60)
        // el aviso puede llegar unos segundos antes de la hora exacta
        if activity == .timer, let t = s.timerUntil, t <= soon { s.timerUntil = nil }
        if activity == .emergency, let e = s.emergencyAt, e <= soon { Engine.unlockAll(); return }
        Engine.apply()
        if activity == .pausePass || activity == .limitPass { Engine.syncOneShots() }
    }

    override func eventDidReachThreshold(_ event: DeviceActivityEvent.Name, activity: DeviceActivityName) {
        super.eventDidReachThreshold(event, activity: activity)
        let name = event.rawValue
        guard name.hasPrefix("limit.") else { return }
        Store.shared.markReached(String(name.dropFirst("limit.".count)))
        Engine.applyLimits()
    }
}
