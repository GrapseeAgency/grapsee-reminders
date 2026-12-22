import SwiftUI

@main struct GrapseeRemindersApp: App {
    @StateObject private var store = ReminderStore()
    var body: some Scene { WindowGroup { ReminderList().environmentObject(store) } }
}

private actor ReminderWriter {
    private func disk() throws -> ReminderDisk {
        guard let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first else { throw BookError.invalidFile }
        return ReminderDisk(file: dir.appendingPathComponent("GrapseeReminders/reminders.json"))
    }
    func read() throws -> [Reminder] { try disk().read() }
    func update(_ old: [Reminder], _ new: [Reminder]) throws { try disk().update(expected: old, next: new) }
}

@MainActor private final class ReminderStore: ObservableObject {
    @Published var rows: [Reminder]?
    @Published var busy = false
    @Published var issue: String?
    private let writer = ReminderWriter()
    func reload() async {
        guard !busy else { return }
        issue = nil; busy = true; defer { busy = false }
        do { rows = try await writer.read() }
        catch { rows = nil; issue = "Couldn’t read your reminders. Your saved file was left untouched." }
    }
    func apply(_ f: ([Reminder]) throws -> [Reminder]) async -> Bool {
        guard !busy, let old = rows else { return false }
        issue = nil; busy = true; defer { busy = false }
        do {
            let next = try f(old); try await writer.update(old, next); rows = next; return true
        } catch { issue = "Couldn’t save this change. Reload and try again."; return false }
    }
}

private struct Selection: Identifiable {
    let id = UUID()
    let prior: Reminder?
}
private struct ReminderList: View {
    @EnvironmentObject private var store: ReminderStore
    @State private var done = false
    @State private var editor: Selection?
    var body: some View {
        NavigationStack {
            List {
                if let rows = store.rows {
                    Section {
                        Picker("List", selection: $done) {
                            Text("Open (\(rows.filter { !$0.completed }.count))").tag(false)
                            Text("Completed (\(rows.filter(\.completed).count))").tag(true)
                        }.pickerStyle(.segmented)
                    }
                    Section {
                        let visible = done ? rows.filter(\.completed) : ReminderBook.open(rows)
                        if visible.isEmpty {
                            Text(done ? "Completed reminders will appear here." : "Nothing on your list. Add a reminder when you need one.").foregroundStyle(.secondary)
                        }
                        ForEach(visible) { row in
                            HStack(spacing: 12) {
                                Button {
                                    Task { _ = await store.apply { try ReminderBook.modified($0, id: row.id, completed: !row.completed) } }
                                } label: {
                                    Image(systemName: row.completed ? "checkmark.circle.fill" : "circle")
                                        .font(.title2).frame(minWidth: 44, minHeight: 44)
                                }.buttonStyle(.borderless)
                                .accessibilityLabel((row.completed ? "Reopen " : "Complete ") + row.title)
                                Button { editor = Selection(prior: row) } label: {
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(row.title).font(.headline).foregroundStyle(.primary)
                                        Text(row.due?.formatted(date: .abbreviated, time: .shortened) ?? "No due time")
                                            .font(.subheadline).foregroundStyle(.secondary)
                                    }.frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
                                }.buttonStyle(.borderless)
                            }
                        }
                    } header: { Text(done ? "Completed" : "Open reminders") }
                    if rows.count >= ReminderBook.limit { Text("Limit of 500 reminders. Delete an old reminder to add another.") }
                }
                if store.busy && store.rows == nil { ProgressView("Opening reminders") }
                if let issue = store.issue {
                    Section { Text(issue); Button("Reload list") { Task { await store.reload() } } }
                }
            }
            .disabled(store.busy)
            .navigationTitle("Reminders")
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button { editor = Selection(prior: nil) } label: { Label("Add reminder", systemImage: "plus") }
                        .disabled(store.busy || store.rows == nil || (store.rows?.count ?? 0) >= ReminderBook.limit)
                }
            }
            .sheet(item: $editor) { selected in ReminderEditor(prior: selected.prior).environmentObject(store) }
            .task { if store.rows == nil { await store.reload() } }
        }
    }
}

private struct ReminderEditor: View {
    @EnvironmentObject private var store: ReminderStore
    @Environment(\.dismiss) private var dismiss
    let prior: Reminder?
    @State private var title: String
    @State private var hasDue: Bool
    @State private var date: Date
    @State private var confirmDelete = false
    init(prior: Reminder?) {
        self.prior = prior; _title = State(initialValue: prior?.title ?? "")
        _hasDue = State(initialValue: prior?.due != nil)
        let defaultDate = Date(timeIntervalSince1970: (Date().addingTimeInterval(3600).timeIntervalSince1970 / 60).rounded(.down) * 60)
        _date = State(initialValue: prior?.due ?? defaultDate)
    }
    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("What needs doing?", text: $title)
                } footer: { Text("Up to 120 characters") }
                Section {
                    Toggle("Set due time", isOn: $hasDue)
                    if hasDue {
                        DatePicker("Due", selection: $date, in: Date(timeIntervalSince1970: -2208988800)...Date(timeIntervalSince1970: 7258118399), displayedComponents: [.date, .hourAndMinute])
                    }
                } footer: { if hasDue { Text("Due times organize your list. This app doesn’t send alerts.") } }
                if let issue = store.issue { Section { Text(issue); Button("Reload list") { Task { await store.reload() } } } }
                if prior != nil { Section { Button("Delete reminder", role: .destructive) { confirmDelete = true } } }
            }
            .navigationTitle(prior == nil ? "New reminder" : "Edit reminder")
            .navigationBarTitleDisplayMode(.inline)
            .disabled(store.busy)
            .interactiveDismissDisabled(store.busy)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() }.disabled(store.busy) }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        let ms = hasDue ? Int64((date.timeIntervalSince1970 * 1000).rounded()) : nil
                        Task {
                            if await store.apply({ try ReminderBook.saved($0, editID: prior?.id, title: title, due: ms) }) { dismiss() }
                        }
                    }.disabled(store.busy || store.rows == nil || ReminderBook.clean(title) == nil)
                }
            }
            .confirmationDialog("Delete this reminder?", isPresented: $confirmDelete, titleVisibility: .visible) {
                Button("Delete reminder", role: .destructive) {
                    guard let id = prior?.id else { return }
                    Task { if await store.apply({ try ReminderBook.modified($0, id: id, completed: nil) }) { dismiss() } }
                }
                Button("Keep reminder", role: .cancel) {}
            } message: { Text(prior?.title ?? "") }
        }
    }
}
