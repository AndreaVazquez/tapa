import SwiftUI

/// Petición de PIN pendiente: al acertar se ejecuta action.
struct PinRequest: Identifiable {
    let id = UUID()
    var title = L("Parental PIN")
    var create = false
    let action: () -> Void
}

extension Model {
    /// Con control parental, lo que afloja las reglas pide antes el PIN.
    func guarded(_ title: String = L("Parental PIN"), _ action: @escaping () -> Void) {
        if Pin.needed { pinRequest = PinRequest(title: title, action: action) } else { action() }
    }
}

/// Teclado numérico con los puntos del PIN encima.
struct PinPad: View {
    var message: String
    var error: Bool
    let onComplete: (String) -> Void
    @State private var typed = ""
    @State private var shake = false

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 18) {
                ForEach(0..<Pin.length, id: \.self) { i in
                    Circle().fill(i < typed.count ? C.text : C.surface2).frame(width: 14, height: 14)
                }
            }
            .offset(x: shake ? 10 : 0)
            .animation(shake ? .default.repeatCount(3, autoreverses: true).speed(4) : .default, value: shake)
            .padding(.bottom, 12)
            Text(message).font(.system(size: 13)).foregroundStyle(error ? C.accent : C.dim).frame(minHeight: 20).padding(.bottom, 16)
            ForEach([["1", "2", "3"], ["4", "5", "6"], ["7", "8", "9"], ["", "0", "⌫"]], id: \.self) { keys in
                HStack(spacing: 20) {
                    ForEach(keys, id: \.self) { k in
                        Button { press(k) } label: {
                            Group {
                                if k == "⌫" { Image(systemName: "delete.left").font(.system(size: 22)) }
                                else { Text(k).font(.system(size: 28, weight: .light)) }
                            }
                            .foregroundStyle(C.text)
                            .frame(width: 72, height: 72)
                            .background(k.isEmpty ? .clear : C.surface2, in: Circle())
                        }
                        .buttonStyle(.plain).disabled(k.isEmpty)
                    }
                }
                .padding(.vertical, 6)
            }
        }
        .onChange(of: message) { _, _ in
            typed = ""
            if error { shake = true; UINotificationFeedbackGenerator().notificationOccurred(.error); DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { shake = false } }
        }
    }

    private func press(_ k: String) {
        if k == "⌫" { typed = String(typed.dropLast()); return }
        guard typed.count < Pin.length else { return }
        typed += k
        if typed.count == Pin.length {
            let pin = typed
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.12) { onComplete(pin); typed = "" }
        }
    }
}

/// Pide el PIN (o lo crea, tecleándolo dos veces).
struct PinSheet: View {
    let request: PinRequest
    @Environment(\.dismiss) private var dismiss
    @State private var message = ""
    @State private var error = false
    @State private var first: String?
    /// Para que onChange salte aunque el mensaje se repita.
    @State private var bump = 0

    var body: some View {
        VStack(spacing: 0) {
            Text(request.create ? L("Create a PIN") : request.title).font(.system(size: 24, weight: .medium)).foregroundStyle(C.text).padding(.top, 28)
            Text(request.create ? (first == nil ? L("4 digits that only you know.") : L("Enter it again")) : L("Ask an adult to enter it."))
                .font(.system(size: 14)).foregroundStyle(C.dim).padding(.top, 8).padding(.bottom, 24)
            PinPad(message: message + String(repeating: "\u{200B}", count: bump % 2), error: error) { pin in check(pin) }
            Button(L("Cancel")) { dismiss() }.foregroundStyle(C.dim).padding(.top, 16)
            Spacer()
        }
        .frame(maxWidth: .infinity)
        .background(C.surface.ignoresSafeArea())
        .presentationDetents([.large])
    }

    private func check(_ pin: String) {
        bump += 1
        if request.create {
            if first == nil { first = pin; error = false; message = ""; return }
            if first == pin { Pin.set(pin); dismiss(); request.action() }
            else { first = nil; error = true; message = L("They don’t match. Start again.") }
            return
        }
        switch Pin.check(pin) {
        case .ok: dismiss(); request.action()
        case .wrong(let left): error = true; message = L("Wrong PIN. Tries left: %d", left)
        case .wait(let t): error = true; message = L("Too many tries. Wait %@", Fmt.clock(t))
        }
    }
}
