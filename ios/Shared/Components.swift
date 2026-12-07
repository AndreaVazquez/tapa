import SwiftUI

// ═══════════ Piezas de la interfaz (mismo aspecto que en Android) ═══════════

struct Card<Content: View>: View {
    var padding: CGFloat = 0
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(C.surface, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
    }
}

struct SectionTitle: View {
    let title: String
    var action: String?
    var onAction: (() -> Void)?
    var body: some View {
        HStack {
            Text(title.uppercased()).font(.system(size: 11, weight: .semibold)).kerning(1.3).foregroundStyle(C.dim)
            Spacer()
            if let action, let onAction {
                Button(action, action: onAction).font(.system(size: 14, weight: .medium)).foregroundStyle(C.accent)
            }
        }
        .padding(.horizontal, 4).padding(.top, 32).padding(.bottom, 12)
    }
}

/// Fila de ajustes: título, subtítulo y algo a la derecha.
struct Row<Trailing: View>: View {
    let title: String
    var sub: String?
    var action: (() -> Void)?
    @ViewBuilder var trailing: Trailing

    var body: some View {
        let content = HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 4) {
                Text(title).font(.system(size: 15)).foregroundStyle(C.text)
                if let sub { Text(sub).font(.system(size: 12)).foregroundStyle(C.dim) }
            }
            Spacer(minLength: 8)
            trailing
        }
        .padding(.horizontal, 18).padding(.vertical, 16)
        .contentShape(Rectangle())
        if let action { Button(action: action) { content }.buttonStyle(.plain) } else { content }
    }
}

extension Row where Trailing == AnyView {
    init(_ title: String, sub: String? = nil, chevron: Bool = true, action: (() -> Void)? = nil) {
        self.title = title; self.sub = sub; self.action = action
        self.trailing = AnyView(Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundStyle(C.faint).opacity(chevron ? 1 : 0))
    }
}

struct Divider2: View {
    var inset: CGFloat = 18
    var body: some View { Rectangle().fill(C.line).frame(height: 1).padding(.leading, inset) }
}

enum BtnStyle { case primary, secondary, ghost }

struct BigButton: View {
    let label: String
    var style: BtnStyle = .primary
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(label).font(.system(size: 16, weight: .medium))
                .frame(maxWidth: .infinity, minHeight: 52)
                .foregroundStyle(style == .primary ? C.bg : (style == .secondary ? C.text : C.dim))
                .background(style == .primary ? C.text : (style == .secondary ? C.surface2 : .clear), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}

/// Icono en una pastilla, título y explicación (bienvenida, guía de la llave).
struct Feature: View {
    let icon: String
    let title: String
    let sub: String
    var body: some View {
        HStack(alignment: .top, spacing: 16) {
            Image(systemName: icon).font(.system(size: 19, weight: .medium)).foregroundStyle(C.accent)
                .frame(width: 44, height: 44).background(C.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            VStack(alignment: .leading, spacing: 4) {
                Text(title).font(.system(size: 16, weight: .medium)).foregroundStyle(C.text)
                Text(sub).font(.system(size: 14)).foregroundStyle(C.dim).fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(.top, 24)
    }
}

/// Control segmentado: una sola barra, el elegido resaltado.
struct Segmented: View {
    let labels: [String]
    @Binding var selected: Int
    var onSelect: ((Int) -> Void)?
    var body: some View {
        HStack(spacing: 0) {
            ForEach(labels.indices, id: \.self) { i in
                Button {
                    selected = i; onSelect?(i)
                } label: {
                    Text(labels[i]).font(.system(size: 13, weight: .medium)).lineLimit(1).minimumScaleFactor(0.7)
                        .foregroundStyle(i == selected ? C.text : C.dim)
                        .frame(maxWidth: .infinity).padding(.vertical, 10)
                        .background(i == selected ? C.surface2 : .clear, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(3)
        .background(C.surface, in: RoundedRectangle(cornerRadius: 13, style: .continuous))
    }
}

/// Anillo de progreso con texto en medio y «respiración» opcional.
struct Ring: View {
    var progress: Double
    var color: Color
    var title: String
    var subtitle: String
    var pulsing = false
    @State private var pulse = false

    var body: some View {
        ZStack {
            if pulsing {
                Circle().fill(color.opacity(pulse ? 0.18 : 0.06)).scaleEffect(pulse ? 0.88 : 0.80)
                    .animation(.easeInOut(duration: 3).repeatForever(autoreverses: true), value: pulse)
            }
            Circle().stroke(C.surface2, lineWidth: 9)
            // vacío no se pinta: el extremo redondeado dejaría un punto suelto arriba
            Circle().trim(from: 0, to: max(0.001, progress)).stroke(color, style: StrokeStyle(lineWidth: 9, lineCap: .round))
                .rotationEffect(.degrees(-90)).opacity(progress > 0.001 ? 1 : 0).animation(.easeOut(duration: 0.7), value: progress)
            VStack(spacing: 10) {
                Text(title).font(.system(size: title.count > 7 ? 40 : (title.count > 5 ? 48 : 56), weight: .light)).foregroundStyle(C.text)
                    .monospacedDigit().lineLimit(1).minimumScaleFactor(0.5)
                if !subtitle.isEmpty {
                    Text(subtitle.uppercased()).font(.system(size: 11, weight: .medium)).kerning(1.6).foregroundStyle(C.dim)
                }
            }
            .padding(.horizontal, 24)
        }
        .onAppear { pulse = pulsing }
        .onChange(of: pulsing) { _, v in pulse = v }
    }
}

/// Panel con título arriba y botón de cerrar.
struct SheetBox<Content: View>: View {
    let title: String
    @Environment(\.dismiss) private var dismiss
    @ViewBuilder var content: Content
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text(title).font(.system(size: 24, weight: .medium)).foregroundStyle(C.text).padding(.bottom, 16)
                content
            }
            .padding(22)
        }
        .background(C.surface.ignoresSafeArea())
        .presentationDragIndicator(.visible)
    }
}

extension View {
    /// Aviso breve abajo, como los Toast de Android.
    func toast(_ message: Binding<String?>) -> some View {
        overlay(alignment: .bottom) {
            if let m = message.wrappedValue {
                Text(m).font(.system(size: 14, weight: .medium)).foregroundStyle(C.bg)
                    .padding(.horizontal, 18).padding(.vertical, 12)
                    .background(C.text, in: Capsule())
                    .padding(.bottom, 24)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                    .task {
                        try? await Task.sleep(for: .seconds(2.2))
                        withAnimation { message.wrappedValue = nil }
                    }
            }
        }
        .animation(.spring(duration: 0.3), value: message.wrappedValue)
    }
}
