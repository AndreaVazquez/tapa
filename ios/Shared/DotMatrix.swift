import SwiftUI

/// Lienzo de matriz de puntos (el mismo diseño que DotMatrix.kt). Las medidas van en puntos de pantalla.
struct DotPainter {
    var ctx: GraphicsContext
    let size: CGSize
    let theme: WTheme
    var square = false

    var w: CGFloat { size.width }
    var h: CGFloat { size.height }

    /// Fuente de puntos 5×7 (algunos signos más estrechos).
    private static let font: [Character: [String]] = [
        "0": [".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###."],
        "1": ["..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###."],
        "2": [".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####"],
        "3": ["#####", "...#.", "..#..", "...#.", "....#", "#...#", ".###."],
        "4": ["...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."],
        "5": ["#####", "#....", "####.", "....#", "....#", "#...#", ".###."],
        "6": ["..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###."],
        "7": ["#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#..."],
        "8": [".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."],
        "9": [".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##.."],
        "A": [".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"],
        "B": ["####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."],
        "C": [".###.", "#...#", "#....", "#....", "#....", "#...#", ".###."],
        "D": ["####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####."],
        "E": ["#####", "#....", "#....", "####.", "#....", "#....", "#####"],
        "F": ["#####", "#....", "#....", "####.", "#....", "#....", "#...."],
        "G": [".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".####"],
        "H": ["#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"],
        "I": ["###", ".#.", ".#.", ".#.", ".#.", ".#.", "###"],
        "J": ["..###", "...#.", "...#.", "...#.", "...#.", "#..#.", ".##.."],
        "K": ["#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#"],
        "L": ["#....", "#....", "#....", "#....", "#....", "#....", "#####"],
        "M": ["#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"],
        "N": ["#...#", "#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#"],
        "Ñ": ["#####", ".....", "#...#", "##..#", "#.#.#", "#..##", "#...#"],
        "O": [".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."],
        "P": ["####.", "#...#", "#...#", "####.", "#....", "#....", "#...."],
        "Q": [".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#"],
        "R": ["####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"],
        "S": [".####", "#....", "#....", ".###.", "....#", "....#", "####."],
        "T": ["#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."],
        "U": ["#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."],
        "V": ["#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#.."],
        "W": ["#...#", "#...#", "#...#", "#.#.#", "#.#.#", "#.#.#", ".#.#."],
        "X": ["#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#"],
        "Y": ["#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."],
        "Z": ["#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"],
        ":": [".", ".", "#", ".", ".", "#", "."],
        ".": [".", ".", ".", ".", ".", ".", "#"],
        "-": ["...", "...", "...", "###", "...", "...", "..."],
        "+": [".....", "..#..", "..#..", "#####", "..#..", "..#..", "....."],
        "%": ["##...", "##..#", "...#.", "..#..", ".#...", "#..##", "...##"],
        "/": ["....#", "....#", "...#.", "..#..", ".#...", "#....", "#...."],
        " ": ["..", "..", "..", "..", "..", "..", ".."],
    ]

    private static func glyph(_ c: Character) -> [String] {
        if let g = font[c] { return g }
        // sin tilde: Á → A
        let plain = String(c).folding(options: .diacriticInsensitive, locale: nil).first ?? " "
        return font[plain] ?? font[" "]!
    }

    func background() {
        if theme.clear { return }
        ctx.fill(Path(CGRect(origin: .zero, size: size)), with: .color(theme.bg))
    }

    func dot(_ x: CGFloat, _ y: CGFloat, _ r: CGFloat, _ color: Color) {
        if square {
            let half = r * 0.92
            ctx.fill(Path(roundedRect: CGRect(x: x - half, y: y - half, width: half * 2, height: half * 2), cornerRadius: half * 0.25), with: .color(color))
        } else {
            ctx.fill(Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)), with: .color(color))
        }
    }

    // ── Texto de puntos ──

    func cols(_ s: String) -> Int { s.uppercased().reduce(0) { $0 + Self.glyph($1)[0].count + 1 } - 1 }

    func fit(_ s: String, maxW: CGFloat, maxH: CGFloat) -> CGFloat { min(maxW / CGFloat(max(cols(s), 1)), maxH / 7) }

    @discardableResult
    func dots(_ s: String, x: CGFloat, y: CGFloat, pitch: CGFloat, color: Color? = nil) -> CGFloat {
        var cx = x
        let r = pitch * 0.42
        for c in s.uppercased() {
            let g = Self.glyph(c)
            for (row, line) in g.enumerated() {
                for (col, ch) in line.enumerated() where ch == "#" {
                    dot(cx + CGFloat(col) * pitch + pitch / 2, y + CGFloat(row) * pitch + pitch / 2, r, color ?? theme.on)
                }
            }
            cx += CGFloat(g[0].count + 1) * pitch
        }
        return CGFloat(cols(s)) * pitch
    }

    func dotsCentered(_ s: String, cx: CGFloat, y: CGFloat, pitch: CGFloat, color: Color? = nil) {
        dots(s, x: cx - CGFloat(cols(s)) * pitch / 2, y: y, pitch: pitch, color: color)
    }

    // ── Etiquetas pequeñas (monoespaciada en mayúsculas); encoge y, si aun así no cabe, recorta ──

    enum Align { case left, center, right }

    func label(_ s: String, x: CGFloat, baseline: CGFloat, color: Color? = nil, size: CGFloat = 10, align: Align = .left, maxW: CGFloat = .infinity) {
        let margin: CGFloat = 14
        let room = max(10, min(maxW, {
            switch align {
            case .left: return w - margin - x
            case .right: return x - margin
            case .center: return 2 * min(x, w - x) - 2 * margin
            }
        }()))
        var text = s.uppercased()
        var fontSize = size
        func resolved() -> GraphicsContext.ResolvedText {
            ctx.resolve(Text(text).font(.system(size: fontSize, weight: .bold, design: .monospaced)).kerning(fontSize * 0.08).foregroundColor(color ?? theme.label))
        }
        var r = resolved()
        while r.measure(in: CGSize(width: 2000, height: 100)).width > room && fontSize > 6.5 { fontSize -= 0.25; r = resolved() }
        while text.count > 1 && r.measure(in: CGSize(width: 2000, height: 100)).width > room { text = String(text.dropLast(2)) + "…"; r = resolved() }
        let anchor: UnitPoint = align == .left ? .bottomLeading : (align == .right ? .bottomTrailing : .bottom)
        ctx.draw(r, at: CGPoint(x: x, y: baseline + fontSize * 0.2), anchor: anchor)
    }

    // ── Piezas ──

    /// Anillo de n puntos empezando arriba, en sentido horario.
    func ring(cx: CGFloat, cy: CGFloat, radius: CGFloat, n: Int, r: CGFloat, color: (Int) -> Color) {
        for i in 0..<n {
            let a = -Double.pi / 2 + 2 * Double.pi * Double(i) / Double(n)
            dot(cx + radius * CGFloat(cos(a)), cy + radius * CGFloat(sin(a)), r, color(i))
        }
    }

    /// Columna vertical de puntos desde abajo (yBottom = centro del punto más bajo).
    func column(x: CGFloat, yBottom: CGFloat, pitch: CGFloat, rows: Int, lit: Int, on: Color, off: Color? = nil) {
        for i in 0..<rows { dot(x, yBottom - CGFloat(i) * pitch, pitch * 0.38, i < lit ? on : (off ?? theme.off)) }
    }
}

/// Datos que enseñan los widgets de iOS (Screen Time no deja leer el uso fuera de su informe).
struct WidgetSnapshot {
    var now: Date
    var locked: Bool
    /// Fin y comienzo del bloqueo, si tiene fin (temporizador u horario).
    var span: (end: Date, from: Date)?
    var lockedSince: Date?
    var timerActive: Bool
    var blocked: Int
    /// 7 días de foco: [0] = hace 6 días … [6] = hoy.
    var focusWeek: [TimeInterval]
    var avoided: Int
    var attempts: Int

    static func current(_ now: Date = .now) -> WidgetSnapshot {
        let s = Store.shared
        let st = Engine.state(now)
        var span: (Date, Date)?
        if let t = st.timerUntil { span = (t, s.timerFrom ?? now) }
        else if let e = st.scheduleEnd, !st.manual { span = (e, s.lockedSince ?? now) }
        let live = s.lockedSince.map { now.timeIntervalSince($0) } ?? 0
        let week = (0..<7).map { i in s.focus(daysAgo: 6 - i) + (i == 6 ? live : 0) }
        return WidgetSnapshot(now: now, locked: st.locked, span: span, lockedSince: s.lockedSince, timerActive: st.timerUntil != nil,
                              blocked: s.lockSelection.count, focusWeek: week, avoided: s.avoidedToday, attempts: s.attemptsToday)
    }

    static let sample = WidgetSnapshot(
        now: .now, locked: true, span: (Date().addingTimeInterval(83 * 60), Date().addingTimeInterval(-37 * 60)),
        lockedSince: Date().addingTimeInterval(-37 * 60), timerActive: true, blocked: 5,
        focusWeek: [0.5, 1.2, 0.8, 2.0, 1.1, 0.4, 1.08].map { $0 * 3600 }, avoided: 7, attempts: 12
    )
}

/// Cómo se pinta cada widget. Lo usan WidgetKit y la vista previa de estilos de la app.
enum WidgetArt {
    /// 2×2: anillo de puntos con etiqueta, cifra grande y pie.
    static func status(_ p: DotPainter, _ d: WidgetSnapshot) {
        p.background()
        let cx = p.w / 2, cy = p.h / 2
        let radius = min(p.w, p.h) / 2 - 14
        let dotR = min(p.w, p.h) * 0.019
        func dial(_ top: String, _ topColor: Color, _ big: String, _ bottom: String, _ color: (Int) -> Color) {
            p.ring(cx: cx, cy: cy, radius: radius, n: 40, r: dotR, color: color)
            p.label(top, x: cx, baseline: cy - radius * 0.40, color: topColor, size: 9, align: .center, maxW: radius * 1.6)
            let pitch = p.fit(big, maxW: radius * 1.25, maxH: radius * 0.40)
            p.dotsCentered(big, cx: cx, y: cy - 3.5 * pitch, pitch: pitch)
            p.label(bottom, x: cx, baseline: cy + radius * 0.52, size: 8.5, align: .center, maxW: radius * 1.6)
        }
        if !d.locked {
            dial("Tapa", p.theme.label, L("Free"), L("%d apps listed", d.blocked)) { $0 == 0 ? p.theme.accent : p.theme.off }
        } else if let span = d.span {
            let total = max(span.end.timeIntervalSince(span.from), 1)
            let lit = Int((span.end.timeIntervalSince(d.now) / total * 40).rounded(.up))
            dial(L("In focus"), p.theme.accent, Fmt.hm(span.end.timeIntervalSince(d.now) + 59), d.timerActive ? L("left") : L("schedule")) {
                $0 < lit ? p.theme.accent : p.theme.off
            }
        } else {
            dial(L("In focus"), p.theme.accent, Fmt.hm(d.now.timeIntervalSince(d.lockedSince ?? d.now)), L("until your key")) { _ in p.theme.accent }
        }
    }

    /// 4×2: estado a la izquierda (el 40 %) y tres botones (30 min, 1 h, llave) a la derecha.
    static func quick(_ p: DotPainter, _ d: WidgetSnapshot) {
        p.background()
        let pad: CGFloat = 18
        let leftW = p.w * 0.4
        p.label(d.locked ? L("In focus") : "Tapa", x: pad, baseline: p.h * 0.34, color: d.locked ? p.theme.accent : p.theme.label, size: 9, maxW: leftW - pad)
        let big = !d.locked ? L("Free") : (d.span.map { Fmt.hm($0.end.timeIntervalSince(d.now) + 59) } ?? Fmt.hm(d.now.timeIntervalSince(d.lockedSince ?? d.now)))
        let pitch = p.fit(big, maxW: leftW - pad - 8, maxH: p.h * 0.30)
        p.dots(big, x: pad, y: p.h * 0.42, pitch: pitch)
        if d.locked {
            p.label(d.span != nil ? L("or tap your key") : L("Tap your key"), x: p.w - pad, baseline: p.h * 0.5, color: p.theme.on, size: 10, align: .right, maxW: p.w - leftW - pad)
            return
        }
        for (i, t) in ["30M", "1H", L("Key")].enumerated() {
            let cx = p.w * (0.5 + 0.2 * CGFloat(i)), cy = p.h / 2
            let rad = min(p.w * 0.2, p.h) * 0.36
            if i < 2 {
                p.ring(cx: cx, cy: cy, radius: rad, n: 20, r: 1.5) { _ in p.theme.on }
                p.label(t, x: cx, baseline: cy + 4, color: p.theme.on, size: 11, align: .center, maxW: rad * 1.7)
            } else {
                p.dot(cx, cy, rad + 1.5, p.theme.accent)
                p.label(t, x: cx, baseline: cy + 3.5, color: p.theme.onAccent, size: 9, align: .center, maxW: rad * 1.8)
            }
        }
    }

    /// 2×2: foco de hoy en grande, evitadas y frenadas, y la semana en 7 columnas.
    static func focus(_ p: DotPainter, _ d: WidgetSnapshot) {
        p.background()
        let pad: CGFloat = 16
        p.label(L("Focus today"), x: pad, baseline: pad + 8, color: p.theme.accent, size: 9)
        let big = Fmt.hm(d.focusWeek[6])
        let pitch = p.fit(big, maxW: p.w - 2 * pad, maxH: p.h * 0.22)
        p.dots(big, x: pad, y: pad + 18, pitch: pitch)
        let statsY = pad + 18 + 7 * pitch + 16
        p.label(L("%d avoided · %d stopped", d.avoided, d.attempts), x: pad, baseline: statsY, size: 8.5)
        let top = statsY + 10, bottom = p.h - pad
        let step = min((p.w - 2 * pad) / 13, (bottom - top) / 5)
        let mx = max(d.focusWeek.max() ?? 1, 1)
        for i in 0..<7 {
            let v = d.focusWeek[i]
            let lit = v > 0 ? max(1, Int((v / mx * 5).rounded(.up))) : 0
            p.column(x: pad + CGFloat(i) * 2 * step + step / 2, yBottom: bottom - step / 2, pitch: step, rows: 5, lit: lit, on: i == 6 ? p.theme.accent : p.theme.on)
        }
    }
}

/// Vista de un widget de puntos (para la app: vista previa de estilos).
struct DotArtView: View {
    let theme: WTheme
    var square = false
    var snapshot = WidgetSnapshot.sample
    let art: (DotPainter, WidgetSnapshot) -> Void

    var body: some View {
        Canvas { ctx, size in art(DotPainter(ctx: ctx, size: size, theme: theme, square: square), snapshot) }
            .background {
                if theme.clear {
                    LinearGradient(colors: [Color(hex: 0x3A4E7A), Color(hex: 0x8A5A7A)], startPoint: .topLeading, endPoint: .bottomTrailing)
                        .overlay(.ultraThinMaterial)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
    }
}
