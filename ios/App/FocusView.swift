import DeviceActivity
import SwiftUI

struct FocusView: View {
    @EnvironmentObject var model: Model
    @Binding var tab: Int
    @State private var minutes = 0          // 0 = hasta pasar la llave
    @State private var seg = 0
    @State private var customPicker = false
    @State private var editing: ScheduleEdit?
    @State private var emergencyAsk = false
    private let modes = [0, 30, 60, 120, -1]

    private var s: Store { model.s }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text(greeting).font(.system(size: 30, weight: .medium)).foregroundStyle(C.text)
                Text(model.now.formatted(.dateTime.weekday(.wide).day().month(.wide)).capitalizedFirst)
                    .font(.system(size: 15)).foregroundStyle(C.dim).padding(.top, 6)
                alerts
                ring.frame(width: 264, height: 264).frame(maxWidth: .infinity).padding(.top, 28).padding(.bottom, 24)
                if model.state.locked { lockedControls } else { freeControls }
                SectionTitle(title: L("Today"), action: L("See usage")) { tab = 1 }
                stats
                SectionTitle(title: L("Schedules"), action: L("Add")) { editing = ScheduleEdit(index: -1, schedule: Schedule(start: 22 * 60, end: 7 * 60, days: 0x7F)) }
                schedules
            }
            .padding(.horizontal, 20).padding(.top, 16).padding(.bottom, 40)
        }
        .background(C.bg)
        .sheet(isPresented: $customPicker) { DurationSheet(initial: 60) { m in minutes = m; seg = 4 } }
        .sheet(item: $editing) { ScheduleSheet(edit: $0) }
        .confirmationDialog(L("Do you really need it?"), isPresented: $emergencyAsk, titleVisibility: .visible) {
            Button(L("Start countdown")) { Engine.startEmergency(); model.changed() }
            Button(L("Better not"), role: .cancel) {}
        } message: {
            Text(L("Your iPhone will unlock in 10 minutes. The wait is there to let the urge pass; you can cancel it whenever you want."))
        }
    }

    private var greeting: String {
        let h = Calendar.current.component(.hour, from: model.now)
        return h < 6 ? L("Good night") : h < 13 ? L("Good morning") : h < 20 ? L("Good afternoon") : L("Good evening")
    }

    // ── Avisos: sólo lo que falta para que Tapa funcione ──

    @ViewBuilder private var alerts: some View {
        let list: [(String, String, () -> Void)] = [
            model.authorized ? nil : (L("Allow Screen Time"), L("Without it, Tapa can’t block anything"), { Task { await model.requestAuthorization() } }),
            s.tagId != nil ? nil : (L("Pair your key"), L("So you can unlock"), { model.pairKey() }),
            !s.lockSelection.isEmptySelection ? nil : (L("Choose apps"), L("The ones that get locked"), { tab = 2 }),
        ].compactMap { $0 }
        if !list.isEmpty {
            Card {
                ForEach(list.indices, id: \.self) { i in
                    if i > 0 { Divider2(inset: 42) }
                    Button(action: list[i].2) {
                        HStack(spacing: 16) {
                            Circle().fill(C.accent).frame(width: 8, height: 8)
                            VStack(alignment: .leading, spacing: 3) {
                                Text(list[i].0).font(.system(size: 15, weight: .medium)).foregroundStyle(C.text)
                                Text(list[i].1).font(.system(size: 12)).foregroundStyle(C.dim)
                            }
                            Spacer()
                            Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundStyle(C.faint)
                        }
                        .padding(.horizontal, 18).padding(.vertical, 14).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.top, 20)
            .id(model.revision)
        }
    }

    // ── Anillo ──

    private var ring: some View {
        let st = model.state, now = model.now
        var progress = 0.0, title = L("Free"), sub = L("%d apps on the list", s.lockSelection.count), pulsing = false
        if st.locked {
            if let t = st.timerUntil {
                progress = t.timeIntervalSince(now) / max(t.timeIntervalSince(s.timerFrom ?? now), 1)
                title = Fmt.clock(t.timeIntervalSince(now)); sub = L("left")
            } else if let e = st.scheduleEnd, !st.manual {
                let from = s.lockedSince ?? now
                progress = e.timeIntervalSince(now) / max(e.timeIntervalSince(from), 1)
                title = Fmt.clock(e.timeIntervalSince(now)); sub = L("schedule")
            } else {
                progress = 1; pulsing = true
                title = Fmt.clock(now.timeIntervalSince(s.lockedSince ?? now)); sub = L("in focus")
            }
        }
        return Button {
            if st.locked { model.unlockWithKey() } else { model.lock(minutes: minutes) }
        } label: {
            Ring(progress: progress, color: st.locked ? C.accent : C.text, title: title, subtitle: sub, pulsing: pulsing)
        }
        .buttonStyle(.plain)
    }

    // ── Libre: duración y botón ──

    @ViewBuilder private var freeControls: some View {
        Text(L("Duration").uppercased()).font(.system(size: 11, weight: .semibold)).kerning(1.3).foregroundStyle(C.dim).padding(.leading, 4).padding(.bottom, 10)
        Segmented(labels: [L("Key"), "30 min", "1 h", "2 h", seg == 4 && !modes.contains(minutes) ? Fmt.shortDur(minutes) : L("Other")], selected: $seg) { i in
            if modes[i] == -1 { customPicker = true } else { minutes = modes[i] }
        }
        Text(minutes == 0 ? L("Only unlocks when you tap your key.") : L("Unlocks by itself in %@, or earlier with your key.", Fmt.shortDur(minutes)))
            .font(.system(size: 13)).foregroundStyle(C.dim).padding(.horizontal, 4).padding(.top, 12).padding(.bottom, 20)
        BigButton(label: minutes == 0 ? L("Lock") : L("Lock for %@", Fmt.shortDur(minutes))) { model.lock(minutes: minutes) }
    }

    // ── Bloqueado: llave, +15 min, emergencia o PIN de adulto ──

    @ViewBuilder private var lockedControls: some View {
        BigButton(label: s.tagId != nil ? L("Tap your key to unlock") : L("Locked"), style: .secondary) { model.unlockWithKey() }
        HStack(spacing: 10) {
            if model.state.timerUntil != nil {
                BigButton(label: "+15 min", style: .secondary) { Engine.addTimer(minutes: 15); model.changed() }
            }
            BigButton(label: emergencyLabel, style: .ghost) {
                if s.emergencyAt != nil { Engine.cancelEmergency(); model.changed() }
                else if s.parental { model.guarded(L("Unlock with PIN")) { Engine.unlockAll(); model.say(L("Unlocked")); model.changed() } }
                else { emergencyAsk = true }
            }
        }
        .padding(.top, 10)
    }

    private var emergencyLabel: String {
        if let e = s.emergencyAt { return L("Cancel · %@", Fmt.clock(e.timeIntervalSince(model.now))) }
        return s.parental ? L("Adult PIN") : L("Emergency")
    }

    // ── Hoy ──

    private var stats: some View {
        Card(padding: 16) {
            HStack(spacing: 0) {
                VStack(spacing: 6) {
                    DeviceActivityReport(.todayTotal, filter: ReportFilter.today).frame(height: 30)
                    Text(L("on screen")).font(.system(size: 12)).foregroundStyle(C.dim)
                }
                .frame(maxWidth: .infinity)
                Rectangle().fill(C.line).frame(width: 1, height: 36)
                stat("\(s.avoidedToday + s.attemptsToday)", L("stopped"))
                Rectangle().fill(C.line).frame(width: 1, height: 36)
                stat(Fmt.dur(s.focus(daysAgo: 0) + (s.lockedSince.map { model.now.timeIntervalSince($0) } ?? 0)), L("in focus"))
            }
        }
    }

    private func stat(_ v: String, _ k: String) -> some View {
        VStack(spacing: 6) {
            Text(v).font(.system(size: 22, weight: .medium)).foregroundStyle(C.text).lineLimit(1).minimumScaleFactor(0.6).frame(height: 30)
            Text(k).font(.system(size: 12)).foregroundStyle(C.dim)
        }
        .frame(maxWidth: .infinity)
    }

    // ── Horarios ──

    @ViewBuilder private var schedules: some View {
        let list = s.schedules
        if list.isEmpty {
            Card(padding: 18) {
                Text(L("Lock only at certain times, without having to remember.")).font(.system(size: 14)).foregroundStyle(C.dim)
                HStack(spacing: 8) {
                    BigButton(label: L("Night 23–07"), style: .secondary) { add(Schedule(start: 23 * 60, end: 7 * 60, days: 0x7F)) }
                    BigButton(label: L("Work 9–14"), style: .secondary) { add(Schedule(start: 9 * 60, end: 14 * 60, days: 0x1F)) }
                }
                .padding(.top, 14)
            }
            .id(model.revision)
        } else {
            Card {
                ForEach(Array(list.enumerated()), id: \.offset) { i, sc in
                    if i > 0 { Divider2() }
                    let active = Engine.scheduleEnd([sc], model.now) != nil
                    Button {
                        if model.state.locked { model.say(L("You can’t change schedules while locked")); return }
                        model.guarded { editing = ScheduleEdit(index: i, schedule: sc) }
                    } label: {
                        HStack(spacing: 14) {
                            Image(systemName: sc.start > sc.end ? "moon" : "lock").foregroundStyle(active ? C.accent : C.dim).frame(width: 20)
                            VStack(alignment: .leading, spacing: 4) {
                                Text("\(Fmt.hhmm(sc.start)) – \(Fmt.hhmm(sc.end))").font(.system(size: 17, weight: .medium)).foregroundStyle(C.text)
                                Text(sc.daysLabel + (active ? "  ·  " + L("active now") : "")).font(.system(size: 12)).foregroundStyle(active ? C.accent : C.dim)
                            }
                            Spacer()
                            Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundStyle(C.faint)
                        }
                        .padding(.horizontal, 18).padding(.vertical, 16).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
            .id(model.revision)
        }
    }

    private func add(_ sc: Schedule) {
        s.schedules += [sc]
        Engine.syncSchedules()
        model.changed()
        model.say(L("Schedule added"))
    }
}

// ═══════════ Paneles ═══════════

struct ScheduleEdit: Identifiable {
    let id = UUID()
    var index: Int
    var schedule: Schedule
}

struct ScheduleSheet: View {
    let edit: ScheduleEdit
    @EnvironmentObject var model: Model
    @Environment(\.dismiss) private var dismiss
    @State private var from = Date()
    @State private var to = Date()
    @State private var days = 0x7F

    var body: some View {
        SheetBox(title: edit.index < 0 ? L("New schedule") : L("Edit schedule")) {
            DatePicker(L("From"), selection: $from, displayedComponents: .hourAndMinute).foregroundStyle(C.dim)
            DatePicker(L("To"), selection: $to, displayedComponents: .hourAndMinute).foregroundStyle(C.dim).padding(.top, 8)
            Text(L("Days").uppercased()).font(.system(size: 11, weight: .semibold)).kerning(1.3).foregroundStyle(C.dim).padding(.top, 24).padding(.bottom, 10)
            HStack(spacing: 0) {
                ForEach(0..<7, id: \.self) { i in
                    let on = (days >> i) & 1 == 1
                    Button { days ^= 1 << i } label: {
                        VStack(spacing: 6) {
                            Text(Schedule.letters[i]).font(.system(size: 15, weight: .medium)).foregroundStyle(on ? C.text : C.faint)
                            Capsule().fill(on ? C.accent : .clear).frame(width: 14, height: 2)
                        }
                        .frame(maxWidth: .infinity).padding(.vertical, 10)
                    }
                    .buttonStyle(.plain)
                }
            }
            .background(C.surface2, in: RoundedRectangle(cornerRadius: 14))
            BigButton(label: L("Save")) { save() }.padding(.top, 24)
            if edit.index >= 0 {
                BigButton(label: L("Delete schedule"), style: .ghost) {
                    var l = Store.shared.schedules
                    l.remove(at: edit.index)
                    Store.shared.schedules = l
                    done()
                }
                .padding(.top, 8)
            }
        }
        .presentationDetents([.medium, .large])
        .onAppear {
            from = date(edit.schedule.start); to = date(edit.schedule.end); days = edit.schedule.days
        }
    }

    private func date(_ m: Int) -> Date { Calendar.current.date(bySettingHour: m / 60, minute: m % 60, second: 0, of: .now)! }
    private func minute(_ d: Date) -> Int { let c = Calendar.current.dateComponents([.hour, .minute], from: d); return c.hour! * 60 + c.minute! }

    private func save() {
        let sc = Schedule(start: minute(from), end: minute(to), days: days)
        guard days != 0, sc.start != sc.end else { model.say(L("Pick at least one day and two different times")); return }
        var l = Store.shared.schedules
        if edit.index < 0 { l.append(sc) } else { l[edit.index] = sc }
        Store.shared.schedules = l
        done()
    }

    private func done() {
        Engine.syncSchedules()
        model.changed()
        dismiss()
    }
}

/// Horas y minutos (de 5 en 5).
struct DurationSheet: View {
    var title = L("How long?")
    let initial: Int
    let onPick: (Int) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var h = 1
    @State private var m = 0

    var body: some View {
        SheetBox(title: title) {
            HStack {
                Picker("h", selection: $h) { ForEach(0..<24, id: \.self) { Text("\($0) h") } }.pickerStyle(.wheel)
                Picker("min", selection: $m) { ForEach(0..<12, id: \.self) { Text(String(format: "%02d min", $0 * 5)) } }.pickerStyle(.wheel)
            }
            BigButton(label: L("Choose")) {
                let total = h * 60 + m * 5
                guard total > 0 else { return }
                onPick(total); dismiss()
            }
            .padding(.top, 16)
        }
        .presentationDetents([.medium])
        .onAppear { h = initial / 60; m = (initial % 60) / 5 }
    }
}

extension String {
    var capitalizedFirst: String { prefix(1).uppercased() + dropFirst() }
}
