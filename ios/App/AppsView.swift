import DeviceActivity
import FamilyControls
import ManagedSettings
import SwiftUI

// ═══════════ Uso ═══════════

/// Tiempo de uso no deja que la app lea el uso: lo pinta la extensión TapaReport dentro de esta vista.
struct UsageView: View {
    @EnvironmentObject var model: Model
    @State private var mode = 0
    @State private var goalSheet = false
    /// Cambia al tocar el objetivo para que el informe se vuelva a pintar con él.
    @State private var version = 0

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(L("Your usage")).font(.system(size: 30, weight: .medium)).foregroundStyle(C.text)
            Text(L("What gets measured gets changed")).font(.system(size: 15)).foregroundStyle(C.dim).padding(.top, 6)
            if model.authorized {
                Segmented(labels: [L("Day"), L("Week"), L("Month")], selected: $mode).padding(.top, 20)
                Button { goalSheet = true } label: {
                    let g = Store.shared.screenGoal
                    Text(g > 0 ? L("Daily goal: %@", Fmt.shortDur(g)) : L("Set a daily goal"))
                        .font(.system(size: 14, weight: .medium)).foregroundStyle(C.accent)
                }
                .padding(.top, 12).padding(.horizontal, 4)
                Group {
                    switch mode {
                    case 0: DeviceActivityReport(.day, filter: ReportFilter.day)
                    case 1: DeviceActivityReport(.week, filter: ReportFilter.week)
                    default: DeviceActivityReport(.month, filter: ReportFilter.month)
                    }
                }
                .id("\(mode)-\(version)")
                .frame(maxHeight: .infinity)
            } else {
                Card(padding: 18) {
                    Image(systemName: "chart.bar").font(.system(size: 24)).foregroundStyle(C.accent)
                    Text(L("See where your time goes")).font(.system(size: 18, weight: .medium)).foregroundStyle(C.text).padding(.top, 14)
                    Text(L("Allow Screen Time. Everything stays on your iPhone.")).font(.system(size: 14)).foregroundStyle(C.dim).padding(.top, 6)
                    BigButton(label: L("Allow")) { Task { await model.requestAuthorization() } }.padding(.top, 18)
                }
                .padding(.top, 24)
                Spacer()
            }
        }
        .padding(.horizontal, 20).padding(.top, 16)
        .background(C.bg)
        .sheet(isPresented: $goalSheet) { GoalSheet { version += 1 } }
    }
}

/// Objetivo diario de pantalla: el informe lo compara con cada día y cuenta las rachas.
struct GoalSheet: View {
    var onChange: () -> Void
    @Environment(\.dismiss) private var dismiss
    private let options = [60, 90, 120, 180, 240, 300]

    var body: some View {
        SheetBox(title: L("Daily screen-time goal")) {
            Text(L("Tapa compares each day with it and counts how many days in a row you stay under it.")).font(.system(size: 14)).foregroundStyle(C.dim).padding(.bottom, 16)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 3), spacing: 8) {
                ForEach(options, id: \.self) { m in
                    let on = Store.shared.screenGoal == m
                    Button { pick(m) } label: {
                        Text(Fmt.shortDur(m)).font(.system(size: 14, weight: .medium)).foregroundStyle(on ? C.bg : C.text)
                            .frame(maxWidth: .infinity).padding(.vertical, 13)
                            .background(on ? C.text : C.surface2, in: RoundedRectangle(cornerRadius: 12))
                    }
                    .buttonStyle(.plain)
                }
            }
            if Store.shared.screenGoal > 0 {
                BigButton(label: L("Remove goal"), style: .ghost) { pick(0) }.padding(.top, 16)
            }
        }
        .presentationDetents([.medium])
    }

    private func pick(_ m: Int) {
        Store.shared.screenGoal = m
        onChange()
        dismiss()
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
                Text(L("When you reach the time you chose, the app closes. Your key gives you 10 more minutes, then the limit is back. You can give each day of the week its own limit."))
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
                            Button(L("+10 min with key")) {
                                model.scanKey { Engine.grantLimitPass(r.id); model.say(L("10 more minutes")); model.changed() }
                            }
                            .font(.system(size: 13, weight: .medium)).foregroundStyle(C.accent)
                        }
                        Text(r.variesByDay ? (r.today > 0 ? L("%@ today", Fmt.shortDur(r.today)) : L("no limit today")) : Fmt.shortDur(r.minutes) + L("/day")).font(.system(size: 14, weight: .medium)).foregroundStyle(reached.contains(r.id.uuidString) ? C.accent : C.dim)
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
    @State private var days: [Int: Int] = [:]
    private let options = [15, 30, 45, 60, 90, 120, 180]

    var body: some View {
        SheetBox(title: L("Daily limit")) {
            Text(L("When you reach it, the app closes. Your key gives you 10 more minutes, then the limit is back.")).font(.system(size: 13)).foregroundStyle(C.dim).padding(.bottom, 16)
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

            // excepciones por día: «más tiempo los sábados»
            Text(L("By day").uppercased()).font(.system(size: 11, weight: .semibold)).kerning(1.3).foregroundStyle(C.dim).padding(.top, 24).padding(.bottom, 4)
            Text(L("Tap a day to give it a different limit, such as more time on Saturdays.")).font(.system(size: 12)).foregroundStyle(C.dim).padding(.bottom, 12)
            HStack(spacing: 0) {
                ForEach(0..<7, id: \.self) { d in
                    Menu {
                        Button(L("As usual")) { days[d] = nil }
                        Button(L("No limit")) { days[d] = 0 }
                        ForEach(options, id: \.self) { m in Button(Fmt.shortDur(m)) { days[d] = m } }
                    } label: {
                        VStack(spacing: 4) {
                            Text(Schedule.letters[d]).font(.system(size: 14, weight: .medium)).foregroundStyle(d == weekdayIndex() ? C.text : C.dim)
                            Text(days[d].map { $0 == 0 ? L("None") : Fmt.shortDur($0) } ?? "·")
                                .font(.system(size: 11, weight: .medium)).foregroundStyle(days[d] == nil ? C.faint : C.accent).lineLimit(1).minimumScaleFactor(0.7)
                        }
                        .frame(maxWidth: .infinity).padding(.vertical, 10)
                    }
                }
            }
            .background(C.surface2, in: RoundedRectangle(cornerRadius: 14))

            BigButton(label: L("Save")) { save() }.padding(.top, 24)
            if !draft.isNew {
                BigButton(label: L("Remove limit"), style: .ghost) { remove() }.padding(.top, 8)
            }
        }
        .presentationDetents([.large])
        .onAppear { minutes = draft.rule.minutes; days = draft.rule.days ?? [:] }
    }

    /// Pasar de un límite a otro afloja si lo quita o lo alarga.
    private func looser(_ from: Int, _ to: Int) -> Bool { from != 0 && (to == 0 || to > from) }

    /**
     * Endurecer siempre se puede. Aflojar no se puede con el bloqueo puesto, pide el PIN con control
     * parental y, si el límite de hoy ya se ha cumplido, pide además la llave.
     */
    private func change(to new: LimitRule?) {
        let old = draft.rule
        let today = weekdayIndex()
        let newOn = { (d: Int) in new?.minutes(on: d) ?? 0 }
        let anyLooser = !draft.isNew && (0..<7).contains { looser(old.minutes(on: $0), newOn($0)) }
        let todayLooser = !draft.isNew && looser(old.today, newOn(today))
        if anyLooser && model.state.locked { model.say(L("Locked: you can only add restrictions")); return }
        let commit = {
            var l = Store.shared.limits
            if let r = new {
                if let i = l.firstIndex(where: { $0.id == r.id }) { l[i] = r } else { l.append(r) }
            } else {
                l.removeAll { $0.id == old.id }
            }
            Store.shared.limits = l
            // aflojado con la llave: deja de contar como agotado hasta que se llegue al nuevo límite
            if todayLooser { Store.shared.unmarkReached(old.id.uuidString) }
            Engine.syncLimits(); model.changed(); dismiss()
        }
        let withPin = { if anyLooser { model.guarded { commit() } } else { commit() } }
        if todayLooser && Store.shared.reachedToday.contains(old.id.uuidString) {
            guard Store.shared.tagId != nil else { model.say(L("Today’s limit is used up. Without a paired key it can’t be loosened until tomorrow.")); return }
            model.say(L("Today’s limit is used up: tap your key to loosen it"))
            model.scanKey { withPin() }
        } else {
            withPin()
        }
    }

    private func save() {
        var r = draft.rule
        r.minutes = minutes
        r.days = days.isEmpty ? nil : days
        change(to: r)
    }

    private func remove() { change(to: nil) }
}
