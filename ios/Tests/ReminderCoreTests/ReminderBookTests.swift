import Foundation
import XCTest
@testable import ReminderCore

final class ReminderBookTests: XCTestCase {
    private func fresh() -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir.appendingPathComponent("reminders.json")
    }
    func testCreateEditCompleteReopenReloadAndDelete() throws {
        let url = fresh(), disk = ReminderDisk(file: url)
        XCTAssertEqual(try disk.read(), [])
        let added = try ReminderBook.saved([], editID: nil, title: "  চা বানাও 🍵  ", due: 1800000000000)
        try disk.update(expected: [], next: added)
        let id = try XCTUnwrap(added.first?.id)
        let done = try ReminderBook.modified(disk.read(), id: id, completed: true)
        try disk.update(expected: added, next: done)
        let edit = try ReminderBook.saved(done, editID: id, title: "Buy tea", due: nil)
        try disk.update(expected: done, next: edit)
        XCTAssertTrue(try ReminderDisk(file: url).read()[0].completed)
        let open = try ReminderBook.modified(edit, id: id, completed: false)
        try disk.update(expected: edit, next: open)
        XCTAssertEqual(ReminderBook.open(try disk.read()).map(\.id), [id])
        let removed = try ReminderBook.modified(open, id: id, completed: nil)
        try disk.update(expected: open, next: removed)
        XCTAssertEqual(try disk.read(), [])
    }
    func testOrdersOpenByInstantThenUndatedAndKeepsInputOrderForTies() throws {
        var rows: [Reminder] = []
        for (s, due) in [("Undated", nil as Int64?), ("Later", 1800000010000), ("First", 1800000000000), ("Second", 1800000000000)] {
            rows = try ReminderBook.saved(rows, editID: nil, title: s, due: due)
        }
        XCTAssertEqual(ReminderBook.open(rows).map(\.title), ["First", "Second", "Later", "Undated"])
    }
    func testOnlyCocoaMissingFileCodesStartAnEmptyList() {
        // FileHandle has produced code 4 on macOS and 260 in swift-corelibs.
        for code in [4, 260] {
            XCTAssertTrue(ReminderDisk.isAbsent(NSError(domain: NSCocoaErrorDomain, code: code)), "Missing file: \(code)")
        }
        for code in [NSFileReadNoPermissionError, NSFileReadCorruptFileError, NSFileReadUnknownError, 9999] {
            XCTAssertFalse(ReminderDisk.isAbsent(NSError(domain: NSCocoaErrorDomain, code: code)))
        }
        XCTAssertFalse(ReminderDisk.isAbsent(NSError(domain: NSPOSIXErrorDomain, code: 4)))
        XCTAssertFalse(ReminderDisk.isAbsent(NSError(domain: "other", code: 260)))
    }
    func testCorruptOrUnsupportedFileNeverReplaced() throws {
        let file = fresh(), disk = ReminderDisk(file: file)
        try FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        for bad in ["bad", "{\"version\":2,\"reminders\":[]}", "{\"version\":1,\"reminders\":[{}]}"] {
            let initial = Data(bad.utf8); try initial.write(to: file)
            XCTAssertThrowsError(try disk.update(expected: [], next: [])); XCTAssertEqual(try Data(contentsOf: file), initial)
        }
    }
    func testRejectsStaleEditAndInvalidRows() throws {
        let disk = ReminderDisk(file: fresh()), a = try ReminderBook.saved([], editID: nil, title: "Walk", due: nil)
        try disk.update(expected: [], next: a)
        XCTAssertThrowsError(try disk.update(expected: [], next: []))
        XCTAssertEqual(try disk.read(), a)
        XCTAssertThrowsError(try ReminderBook.validate(a + a))
        XCTAssertThrowsError(try ReminderBook.saved([], editID: nil, title: "too soon", due: -2208988800001))
        XCTAssertNil(ReminderBook.clean("")); XCTAssertNil(ReminderBook.clean("a\nb"))
        XCTAssertNotNil(ReminderBook.clean(String(repeating: "🪴", count: 120)))
        XCTAssertNil(ReminderBook.clean(String(repeating: "🪴", count: 121)))
    }
}
