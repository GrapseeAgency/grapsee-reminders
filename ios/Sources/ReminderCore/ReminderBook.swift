import Foundation

public enum BookError: Error { case invalidTitle, invalidRecord, invalidFile, stale }
public struct Reminder: Codable, Equatable, Identifiable, Sendable {
    public let id: String
    public var title: String
    public var dueEpochMs: Int64?
    public var completed: Bool
    enum CodingKeys: String, CodingKey { case id, title, dueEpochMs, completed }
    public init(id: String, title: String, dueEpochMs: Int64?, completed: Bool = false) {
        self.id = id; self.title = title; self.dueEpochMs = dueEpochMs; self.completed = completed
    }
    public init(from decoder: Decoder) throws {
        let x = try decoder.container(keyedBy: CodingKeys.self)
        guard x.contains(.dueEpochMs) else { throw BookError.invalidFile }
        id = try x.decode(String.self, forKey: .id)
        title = try x.decode(String.self, forKey: .title)
        dueEpochMs = try x.decodeIfPresent(Int64.self, forKey: .dueEpochMs)
        completed = try x.decode(Bool.self, forKey: .completed)
    }
    public func encode(to encoder: Encoder) throws {
        var x = encoder.container(keyedBy: CodingKeys.self)
        try x.encode(id, forKey: .id); try x.encode(title, forKey: .title)
        if let dueEpochMs { try x.encode(dueEpochMs, forKey: .dueEpochMs) } else { try x.encodeNil(forKey: .dueEpochMs) }
        try x.encode(completed, forKey: .completed)
    }
    public var due: Date? { dueEpochMs.map { Date(timeIntervalSince1970: Double($0) / 1000) } }
}

public enum ReminderBook {
    public static let limit = 500
    public static func clean(_ value: String) -> String? {
        let text = value.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, text.unicodeScalars.count <= 120,
              !text.unicodeScalars.contains(where: { $0.value <= 31 || (127...159).contains($0.value) }) else { return nil }
        return text
    }
    public static func validate(_ rows: [Reminder]) throws {
        guard rows.count <= limit, Set(rows.map(\.id)).count == rows.count,
              rows.allSatisfy({ row in
                  UUID(uuidString: row.id)?.uuidString.lowercased() == row.id &&
                  clean(row.title) == row.title &&
                  (row.dueEpochMs.map { $0 >= -2208988800000 && $0 < 7258118400000 } ?? true)
              }) else { throw BookError.invalidRecord }
    }
    public static func saved(_ rows: [Reminder], editID: String?, title: String, due: Int64?) throws -> [Reminder] {
        guard let title = clean(title) else { throw BookError.invalidTitle }
        var out = rows
        if let editID {
            guard let i = out.firstIndex(where: { $0.id == editID }) else { throw BookError.stale }
            out[i].title = title; out[i].dueEpochMs = due
        } else { out.append(Reminder(id: UUID().uuidString.lowercased(), title: title, dueEpochMs: due)) }
        try validate(out); return out
    }
    public static func modified(_ rows: [Reminder], id: String, completed: Bool?) throws -> [Reminder] {
        guard let index = rows.firstIndex(where: { $0.id == id }) else { throw BookError.stale }
        var out = rows
        if let completed { out[index].completed = completed } else { out.remove(at: index) }
        return out
    }
    public static func open(_ rows: [Reminder]) -> [Reminder] {
        rows.enumerated().filter { !$0.element.completed }.sorted { l, r in
            let a = l.element.dueEpochMs ?? .max, b = r.element.dueEpochMs ?? .max
            return a == b ? l.offset < r.offset : a < b
        }.map(\.element)
    }
}
private struct Envelope: Codable { let version: Int; let reminders: [Reminder] }

public struct ReminderDisk: Sendable {
    public let file: URL
    public init(file: URL) { self.file = file }
    static func isAbsent(_ e: NSError) -> Bool {
        guard e.domain == NSCocoaErrorDomain else { return false }
        return e.code == NSFileNoSuchFileError || e.code == NSFileReadNoSuchFileError
    }
    public func read() throws -> [Reminder] {
        let handle: FileHandle
        do { handle = try FileHandle(forReadingFrom: file) }
        catch let e as NSError where Self.isAbsent(e) { return [] }
        defer { try? handle.close() }
        // A read can be short. Loop until EOF rather than assuming short means complete.
        var data = Data()
        while let part = try handle.read(upToCount: 8192), !part.isEmpty {
            guard data.count + part.count <= 1_000_000 else { throw BookError.invalidFile }
            data.append(part)
        }
        let book = try JSONDecoder().decode(Envelope.self, from: data)
        guard book.version == 1 else { throw BookError.invalidFile }
        try ReminderBook.validate(book.reminders); return book.reminders
    }
    public func update(expected: [Reminder], next: [Reminder]) throws {
        try ReminderBook.validate(next)
        guard try read() == expected else { throw BookError.stale }
        let dir = file.deletingLastPathComponent()
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let data = try JSONEncoder().encode(Envelope(version: 1, reminders: next))
        try data.write(to: file, options: .atomic)
    }
}
