@preconcurrency import EventKit
import Foundation
import HermesKit

/// The phone's own Reminders, as the agent's `brain_reminders` tool uses them.
actor PhoneReminders {
    static let shared = PhoneReminders()

    /// What `calendar_tools.py` sends. An empty text on an update clears the field.
    struct Request: Decodable, Sendable {
        enum Action: String, Decodable { case list, create, update, delete, describe }

        var action: Action
        var id, title, date, time, details: String?
        var done: Bool?
    }

    struct Answer: Encodable, Sendable {
        struct Reminder: Encodable, Sendable {
            var id, title, list: String
            var date, time, details: String?
            var done: Bool
        }

        var reminders: [Reminder]?
        var reminder: Reminder?
        var deleted: String?
        /// More reminders than fit in one answer.
        var more: Bool?
    }

    private static let mostListed = 200
    private let store = EKEventStore()
    private let dates = DayAndTime()

    func answer(_ request: Request) async throws -> Answer {
        guard try await store.requestFullAccessToReminders() else { throw PhoneProblem.notAllowed("Reminders") }
        switch request.action {
        case .list:
            let found = await list(done: request.done ?? false)
            return Answer(
                reminders: Array(found.prefix(Self.mostListed)), more: found.count > Self.mostListed ? true : nil)
        case .create:
            guard let list = store.defaultCalendarForNewReminders() else { throw PhoneProblem.nowhereToSave("reminder list") }
            let reminder = EKReminder(eventStore: store)
            reminder.calendar = list
            return try save(reminder, with: request)
        case .describe:
            return Answer(reminder: Self.described(try find(request), dates))
        case .update:
            return try save(try find(request), with: request)
        case .delete:
            let reminder = try find(request)
            let title = reminder.title ?? ""
            try store.remove(reminder, commit: true)
            return Answer(deleted: title)
        }
    }

    /// The open ones, or those done in the last 30 days.
    private func list(done: Bool) async -> [Answer.Reminder] {
        let predicate = done
            ? store.predicateForCompletedReminders(
                withCompletionDateStarting: .now.addingTimeInterval(-30 * 86400), ending: .now, calendars: nil)
            : store.predicateForIncompleteReminders(withDueDateStarting: nil, ending: nil, calendars: nil)
        let dates = dates
        let found = await withCheckedContinuation { answer in
            store.fetchReminders(matching: predicate) { reminders in
                answer.resume(returning: (reminders ?? []).map { Self.described($0, dates) })
            }
        }
        // Those without a day come last.
        return found.sorted { ($0.date ?? "9", $0.time ?? "") < ($1.date ?? "9", $1.time ?? "") }
    }

    private func find(_ request: Request) throws -> EKReminder {
        guard let id = request.id, let reminder = store.calendarItem(withIdentifier: id) as? EKReminder else {
            throw PhoneProblem.notFound("reminder")
        }
        return reminder
    }

    private func save(_ reminder: EKReminder, with request: Request) throws -> Answer {
        if let title = request.title.nonEmpty { reminder.title = title }
        if let details = request.details { reminder.notes = details.nonEmpty }
        if let done = request.done { reminder.isCompleted = done }
        if request.date != nil || request.time != nil { try changeDue(of: reminder, to: request) }
        if reminder.title.nonEmpty == nil { throw PhoneProblem.missing("title") }
        try store.save(reminder, commit: true)
        return Answer(reminder: Self.described(reminder, dates))
    }

    /// What the call leaves out stays as it is. Without a day there is no time either.
    private func changeDue(of reminder: EKReminder, to request: Request) throws {
        let now = Self.due(of: reminder, dates)
        reminder.alarms = nil
        reminder.dueDateComponents = nil
        guard let day = (request.date ?? now.date).nonEmpty else {
            if request.time.nonEmpty != nil { throw PhoneProblem.missing("date") }
            return
        }
        let start = try dates.day(day)
        guard let time = (request.time ?? now.time).nonEmpty else {
            reminder.dueDateComponents = dates.calendar.dateComponents([.year, .month, .day], from: start)
            return
        }
        let moment = try dates.moment(time, on: start)
        reminder.dueDateComponents = dates.calendar.dateComponents([.year, .month, .day, .hour, .minute], from: moment)
        // Reminders notifies at an alarm, not at the time due.
        reminder.addAlarm(EKAlarm(absoluteDate: moment))
    }

    private static func due(of reminder: EKReminder, _ dates: DayAndTime) -> (date: String?, time: String?) {
        guard let due = reminder.dueDateComponents, let date = dates.calendar.date(from: due) else { return (nil, nil) }
        return (dates.dayText(date), due.hour == nil ? nil : dates.timeText(date))
    }

    private static func described(_ reminder: EKReminder, _ dates: DayAndTime) -> Answer.Reminder {
        let due = due(of: reminder, dates)
        return Answer.Reminder(
            id: reminder.calendarItemIdentifier, title: reminder.title ?? "", list: reminder.calendar?.title ?? "",
            date: due.date, time: due.time, details: reminder.notes.nonEmpty.map { String($0.prefix(500)) },
            done: reminder.isCompleted)
    }
}
