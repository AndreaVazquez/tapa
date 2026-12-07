import DeviceActivity
import FamilyControls
import ManagedSettings
import SwiftUI

// ═══════════ Uso ═══════════

/// Screen Time no deja que la app lea el uso: lo pinta la extensión TapaReport dentro de esta vista.
struct UsageView: View {
    @EnvironmentObject var model: Model
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text(L("Your usage")).font(.system(size: 30, weight: .medium)).foregroundStyle(C.text)
                Text(L("What gets measured gets changed")).font(.system(size: 15)).foregroundStyle(C.dim).padding(.top, 6)
                if model.authorized {
                    DeviceActivityReport(.usage, filter: ReportFilter.week).frame(minHeight: 900)
                } else {
                    Card(padding: 18) {
                        Image(systemName: "chart.bar").font(.system(size: 24)).foregroundStyle(C.accent)
                        Text(L("See where your time goes")).font(.system(size: 18, weight: .medium)).foregroundStyle(C.text).padding(.top, 14)
                        Text(L("Allow Screen Time. Everything stays on your iPhone.")).font(.system(size: 14)).foregroundStyle(C.dim).padding(.top, 6)
                        BigButton(label: L("Allow")) { Task { await model.requestAuthorization() } }.padding(.top, 18)
                    }
                    .padding(.top, 24)
                }
            }
            .padding(.horizontal, 20).padding(.top, 16).padding(.bottom, 40)
        }
        .background(C.bg)
    }
}

// ═══════════ Apps ═══════════

struct AppsView: View {
    @EnvironmentObject var model: Model
    @State private var pickLock = false
    @State private var pickPause = false
    @State private var pickLimit = false
    @State private var lockSel = FamilyActivitySelection()
    @State private var pauseSel = FamilyActivitySelection()
    @State private var newLimitSel = FamilyActivitySelection()
    @State private var limitMinutes: LimitDraft?

    private var s: Store { model.s }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text(L("Apps")).font(.system(size: 30, weight: .medium)).foregroundStyle(C.text)
                Text(L("Choose which apps get rules")).font(.system(size: 15)).foregroundStyle(C.dim).padding(.top, 6)

                SectionTitle(title: L("Lock with your key"), action: L("Choose")) { lockSel = s.lockSelection; pickLock = true }
                selectionCard(s.lockSelection, empty: L("They get covered while you’re in focus."))

                SectionTitle(title: L("Breathing pause"), action: L("Choose")) { pauseSel = s.pauseSelection; pickPause = true }
                selectionCard(s.pauseSelection, empty: L("Before opening them, a shield asks you to breathe. Cuts openings by up to 57%."))

                SectionTitle(title: L("Daily limits"), action: L("Add")) { newLimitSel = FamilyActivitySelection(); pickLimit = true }
                limits
            }
            .padding(.horizontal, 20).padding(.top, 16).padding(.bottom, 40)
            .id(model.revision)
        }
        .background(C.bg)
        .familyActivityPicker(isPresented: $pickLock, selection: $lockSel)
        .familyActivityPicker(isPresented: $pickPause, selection: $pauseSel)
        .familyActivityPicker(isPresented: $pickLimit, selection: $newLimitSel)
        .onChange(of: pickLock) { _, open in if !open { commit(old: s.lockSelection, new: lockSel, locked: model.state.locked) { s.lockSelection = $0 } } }
        .onChange(of: pickPause) { _, open in if !open { commit(old: s.pauseSelection, new: pauseSel, locked: model.state.locked) { s.pauseSelection = $0 } } }
        .onChange(of: pickLimit) { _, open in if !open, !newLimitSel.isEmptySelection { limitMinutes = LimitDraft(rule: LimitRule(selection: newLimitSel, minutes: 30), isNew: true) } }
        .sheet(item: $limitMinutes) { LimitSheet(draft: $0) }
    }

    /// Añadir siempre se puede; quitar algo es aflojar: bloqueado no, y con control parental pide el PIN.
    private func commit(old: FamilyActivitySelection, new: FamilyActivitySelection, locked: Bool, save: @escaping (FamilyActivitySelection) -> Void) {
        guard new != old else { return }
        if new.covers(old) { save(new); model.changed(); return }
        if locked { model.say(L("Locked: you can only add restrictions")); return }
        model.guarded { save(new); model.changed() }
    }

    @ViewBuilder private func selectionCard(_ sel: FamilyActivitySelection, empty: String) -> some View {
        Card(padding: sel.isEmptySelection ? 18 : 0) {
            if sel.isEmptySelection {
                Text(empty).font(.system(size: 14)).foregroundStyle(C.dim)
            } else {
                ForEach(Array(sel.applicationTokens.prefix(12)), id: \.self) { t in
                    Label(t).labelStyle(.titleAndIcon).padding(.horizontal, 18).padding(.vertical, 10)
                }
                ForEach(Array(sel.categoryTokens.prefix(6)), id: \.self) { t in
                    Label(t).labelStyle(.titleAndIcon).padding(.horizontal, 18).padding(.vertical, 10)
                }
                if sel.count > 18 { Text(L("and %d more", sel.count - 18)).font(.system(size: 13)).foregroundStyle(C.dim).padding(18) }
            }
        }
    }

    @ViewBuilder private var limits: some View {
        let list = s.limits
        let reached = s.reachedToday
        if list.isEmpty {
            Card(padding: 18) {
                Text(L("When you reach the time you chose, the app closes until tomorrow. Only your key gives you 15 more minutes."))
                    .font(.system(size: 14)).foregroundStyle(C.dim)
            }
        } else {
            Card {
                ForEach(Array(list.enumerated()), id: \.element.id) { i, r in
                    if i > 0 { Divider2() }
                    HStack(spacing: 12) {
                        VStack(alignment: .leading, spacing: 4) {
                            if let t = r.selection.applicationTokens.first { Label(t).labelStyle(.titleAndIcon) }
                            else if let c = r.selection.categoryTokens.first { Label(c).labelStyle(.titleAndIcon) }
                            if r.selection.count > 1 { Text(L("and %d more", r.selection.count - 1)).font(.system(size: 12)).foregroundStyle(C.dim) }
                        }
                        Spacer()
                        if reached.contains(r.id.uuidString) {
                            Button(L("+15 min with key")) {
                                model.scanKey { Engine.grantLimitPass(r.id); model.say(L("15 more minutes")); model.changed() }
                            }
                            .font(.system(size: 13, weight: .medium)).foregroundStyle(C.accent)
                        }
                        Text(Fmt.shortDur(r.minutes) + L("/day")).font(.system(size: 14, weight: .medium)).foregroundStyle(reached.contains(r.id.uuidString) ? C.accent : C.dim)
                    }
                    .padding(.horizontal, 18).padding(.vertical, 14)
                    .contentShape(Rectangle())
                    .onTapGesture { limitMinutes = LimitDraft(rule: r, isNew: false) }
                }
            }
        }
    }
}

struct LimitDraft: Identifiable {
    let id = UUID()
    var rule: LimitRule
    var isNew: Bool
}

struct LimitSheet: View {
    let draft: LimitDraft
    @EnvironmentObject var model: Model
    @Environment(\.dismiss) private var dismiss
    @State private var minutes = 30
    private let options = [15, 30, 45, 60, 90, 120, 180]

    var body: some View {
        SheetBox(title: L("Daily limit")) {
            Text(L("When you reach it, the app closes. Only your key gives you 15 more minutes.")).font(.system(size: 13)).foregroundStyle(C.dim).padding(.bottom, 16)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 3), spacing: 8) {
                ForEach(options, id: \.self) { m in
                    Button { minutes = m } label: {
                        Text(Fmt.shortDur(m)).font(.system(size: 14, weight: .medium))
                            .foregroundStyle(m == minutes ? C.bg : C.text)
                            .frame(maxWidth: .infinity).padding(.vertical, 13)
                            .background(m == minutes ? C.text : C.surface2, in: RoundedRectangle(cornerRadius: 12))
                    }
                    .buttonStyle(.plain)
                }
            }
            BigButton(label: L("Save")) { save() }.padding(.top, 24)
            if !draft.isNew {
                BigButton(label: L("Remove limit"), style: .ghost) { remove() }.padding(.top, 8)
            }
        }
        .presentationDetents([.medium, .large])
        .onAppear { minutes = draft.rule.minutes }
    }

    private func save() {
        // alargar un límite es aflojar
        let looser = !draft.isNew && minutes > draft.rule.minutes
        if looser && model.state.locked { model.say(L("Locked: you can only add restrictions")); return }
        let apply = {
            var l = Store.shared.limits
            var r = draft.rule; r.minutes = minutes
            if let i = l.firstIndex(where: { $0.id == r.id }) { l[i] = r } else { l.append(r) }
            Store.shared.limits = l
            Engine.syncLimits(); model.changed(); dismiss()
        }
        if looser { model.guarded { apply() } } else { apply() }
    }

    private func remove() {
        if model.state.locked { model.say(L("Locked: you can only add restrictions")); return }
        model.guarded {
            Store.shared.limits.removeAll { $0.id == draft.rule.id }
            Engine.syncLimits(); model.changed(); dismiss()
        }
    }
}
