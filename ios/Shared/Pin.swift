import CommonCrypto
import Foundation

/// PIN del control parental. No se guarda el PIN, sólo su hash PBKDF2-SHA256 con sal.
enum Pin {
    static let length = 4
    /// Tras acertar, unos minutos sin volver a pedirlo.
    static let passTime: TimeInterval = 3 * 60
    private static let rounds: UInt32 = 20_000
    private static let freeTries = 5

    enum Check { case ok, wrong(triesLeft: Int), wait(TimeInterval) }

    private static func hash(_ pin: String, _ salt: Data) -> Data {
        var out = Data(count: 32)
        out.withUnsafeMutableBytes { o in
            salt.withUnsafeBytes { s in
                _ = CCKeyDerivationPBKDF(
                    CCPBKDFAlgorithm(kCCPBKDF2), pin, pin.utf8.count,
                    s.bindMemory(to: UInt8.self).baseAddress, salt.count,
                    CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256), rounds,
                    o.bindMemory(to: UInt8.self).baseAddress, 32
                )
            }
        }
        return out
    }

    static func set(_ pin: String) {
        var salt = Data(count: 16)
        _ = salt.withUnsafeMutableBytes { SecRandomCopyBytes(kSecRandomDefault, 16, $0.baseAddress!) }
        let s = Store.shared
        s.pinSalt = salt.base64EncodedString()
        s.pinHash = hash(pin, salt).base64EncodedString()
        s.pinFails = 0
        s.pinWaitUntil = nil
    }

    static func clear() {
        let s = Store.shared
        s.pinHash = nil; s.pinSalt = nil; s.pinPassUntil = nil; s.denyRemoval = false
        Engine.apply()
    }

    /// Cada 5 fallos seguidos hay que esperar: 1 min, 2, 4… hasta 1 h.
    static func check(_ pin: String) -> Check {
        let s = Store.shared
        let now = Date()
        if let w = s.pinWaitUntil, now < w { return .wait(w.timeIntervalSince(now)) }
        guard let saltB64 = s.pinSalt, let salt = Data(base64Encoded: saltB64), let stored = s.pinHash.flatMap({ Data(base64Encoded: $0) }) else { return .ok }
        // comparación en tiempo constante
        let h = hash(pin, salt)
        let same = h.count == stored.count && zip(h, stored).reduce(0) { $0 | ($1.0 ^ $1.1) } == 0
        if same {
            s.pinFails = 0
            s.pinPassUntil = now.addingTimeInterval(passTime)
            return .ok
        }
        let fails = s.pinFails + 1
        s.pinFails = fails
        s.log = [LogEntry(type: "pin", at: now)] + s.log
        if fails % freeTries == 0 {
            let wait = min(60.0 * pow(2, Double(min(fails / freeTries - 1, 6))), 3600)
            s.pinWaitUntil = now.addingTimeInterval(wait)
            return .wait(wait)
        }
        return .wrong(triesLeft: freeTries - fails % freeTries)
    }

    /// Hay control parental y no se acaba de introducir el PIN.
    static var needed: Bool {
        let s = Store.shared
        return s.parental && (s.pinPassUntil ?? .distantPast) <= Date()
    }
}
