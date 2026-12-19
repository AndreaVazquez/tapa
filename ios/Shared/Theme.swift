import SwiftUI

extension Color {
    init(hex: UInt32, alpha: Double = 1) {
        self.init(.sRGB, red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255, opacity: alpha)
    }
}

/// Colores de la app (los mismos que en Android).
enum C {
    static let bg = Color(hex: 0x0B0B0C)
    static let surface = Color(hex: 0x151517)
    static let surface2 = Color(hex: 0x1E1E21)
    static let line = Color(hex: 0x2A2A2E)
    static let text = Color(hex: 0xF5F5F7)
    static let dim = Color(hex: 0x8E8E93)
    static let faint = Color(hex: 0x5A5A60)
    static let accent = Color(hex: 0xFF6A3D)
    static let ok = Color(hex: 0x34C759)
}

/**
 * Paleta de un widget de puntos (igual que Themes.kt en Android).
 * on: encendido · accent: lo importante (hoy, en foco) · off/faint: apagado · label: etiquetas.
 */
struct WTheme: Identifiable, Hashable {
    let id: String
    let name: String
    let bg: Color
    let on: Color
    let accent: Color
    let off: Color
    let faint: Color
    let label: Color
    /// Texto encima del acento
    let onAccent: Color
    /// Sin fondo propio: en iOS, cristal esmerilado.
    var clear = false

    static let defaultId = "graphite"

    static let all: [WTheme] = [
        WTheme(id: "graphite", name: L("Graphite"), bg: Color(hex: 0x1B1B1B), on: .white, accent: Color(hex: 0xD71921), off: Color(hex: 0x3A3A3A), faint: Color(hex: 0x262626), label: Color(hex: 0x8A8A8A), onAccent: .white),
        WTheme(id: "paper", name: L("Paper"), bg: Color(hex: 0xEFEDE8), on: Color(hex: 0x161616), accent: Color(hex: 0xD71921), off: Color(hex: 0xD3D0C9), faint: Color(hex: 0xE3E0DA), label: Color(hex: 0x77736C), onAccent: .white),
        WTheme(id: "phosphor", name: L("Phosphor"), bg: Color(hex: 0x050F07), on: Color(hex: 0x4BFF7E), accent: Color(hex: 0xE2FFE9), off: Color(hex: 0x123A1D), faint: Color(hex: 0x0B2213), label: Color(hex: 0x2FAF56), onAccent: Color(hex: 0x141414)),
        WTheme(id: "amber", name: L("Amber"), bg: Color(hex: 0x120B03), on: Color(hex: 0xFFB547), accent: Color(hex: 0xFF5E1A), off: Color(hex: 0x3A2709), faint: Color(hex: 0x231707), label: Color(hex: 0xB07A26), onAccent: .white),
        WTheme(id: "ice", name: L("Ice"), bg: Color(hex: 0x0B1220), on: Color(hex: 0xEAF2FF), accent: Color(hex: 0x4C9AFF), off: Color(hex: 0x1F2B45), faint: Color(hex: 0x151E33), label: Color(hex: 0x7083A8), onAccent: .white),
        WTheme(id: "sakura", name: L("Sakura"), bg: Color(hex: 0xFFF0F3), on: Color(hex: 0x3A1F2B), accent: Color(hex: 0xFF4F7B), off: Color(hex: 0xF2D3DB), faint: Color(hex: 0xF8E2E8), label: Color(hex: 0xA07784), onAccent: .white),
        WTheme(id: "glass", name: L("Glass"), bg: .clear, on: .white, accent: Color(hex: 0xFF4D4D), off: Color(hex: 0xFFFFFF, alpha: 0.35), faint: Color(hex: 0xFFFFFF, alpha: 0.18), label: Color(hex: 0xFFFFFF, alpha: 0.85), onAccent: .white, clear: true),
    ]

    static func get(_ id: String?) -> WTheme { all.first { $0.id == id } ?? all[0] }
}

extension Color {
    /// Mezcla con otro color (t = 0 → este, t = 1 → el otro). Color.mix sólo existe desde iOS 18.
    func blended(with other: Color, by t: Double) -> Color {
        var r1: CGFloat = 0, g1: CGFloat = 0, b1: CGFloat = 0, a1: CGFloat = 0
        var r2: CGFloat = 0, g2: CGFloat = 0, b2: CGFloat = 0, a2: CGFloat = 0
        UIColor(self).getRed(&r1, green: &g1, blue: &b1, alpha: &a1)
        UIColor(other).getRed(&r2, green: &g2, blue: &b2, alpha: &a2)
        let k = CGFloat(min(max(t, 0), 1))
        return Color(.sRGB, red: Double(r1 + (r2 - r1) * k), green: Double(g1 + (g2 - g1) * k), blue: Double(b1 + (b2 - b1) * k))
    }
}
