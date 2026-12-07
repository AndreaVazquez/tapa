import CoreNFC
import Foundation

/**
 * Lee el número de serie de cualquier etiqueta NFC (NTAG, MIFARE, ISO 15693, FeliCa).
 * En iPhone no hay lectura en segundo plano de etiquetas sin grabar: se lee con la hoja del sistema
 * («Acerca el iPhone a la etiqueta»), que se abre al tocar un botón.
 */
final class NFCReader: NSObject, NFCTagReaderSessionDelegate {
    static let shared = NFCReader()
    static var available: Bool { NFCTagReaderSession.readingAvailable }

    private var session: NFCTagReaderSession?
    private var completion: ((String?) -> Void)?

    /// Devuelve el identificador en hexadecimal, o nil si se cancela o falla.
    func scan(prompt: String, completion: @escaping (String?) -> Void) {
        guard NFCTagReaderSession.readingAvailable else { completion(nil); return }
        self.completion = completion
        session = NFCTagReaderSession(pollingOption: [.iso14443, .iso15693, .iso18092], delegate: self, queue: nil)
        session?.alertMessage = prompt
        session?.begin()
    }

    func tagReaderSessionDidBecomeActive(_ session: NFCTagReaderSession) {}

    func tagReaderSession(_ session: NFCTagReaderSession, didInvalidateWithError error: Error) {
        finish(nil)
    }

    func tagReaderSession(_ session: NFCTagReaderSession, didDetect tags: [NFCTag]) {
        guard let tag = tags.first else { return }
        session.connect(to: tag) { [weak self] error in
            guard error == nil else { session.invalidate(errorMessage: L("Couldn’t read it. Try again.")); return }
            let id: Data
            switch tag {
            case .miFare(let t): id = t.identifier
            case .iso7816(let t): id = t.identifier
            case .iso15693(let t): id = t.identifier
            case .feliCa(let t): id = t.currentIDm
            @unknown default: id = Data()
            }
            let hex = id.map { String(format: "%02X", $0) }.joined()
            self?.finish(hex.isEmpty ? nil : hex)
            session.alertMessage = L("Done")
            session.invalidate()
        }
    }

    private func finish(_ hex: String?) {
        guard let c = completion else { return }
        completion = nil
        DispatchQueue.main.async { c(hex) }
    }
}
