@preconcurrency import EventKit
import Foundation
import HermesKit

/// The phone's own Calendar, as the agent's `brain_calendar` tool uses it.
actor PhoneCalendar {
    static let shared = PhoneCalendar()

    /// What `calendar_tools.py` sends. An empty text on an update clears the field.
    struct Request: Decodable, Sendable {
        enum Action: String, Decodable { case list, create, update, delete, describe }
        enum Scope: String, Decodable { case this, following, all }
        enum Rhythm: String, Decodable { case none, daily, weekdays, weekly, monthly, yearly }

        var action: Action
        var id, title, date, endDate, startTime, endTime, location, description, repeatUntil, onDate, from, to: String?
        var allDay: Bool?
        var `repeat`: Rhythm?
        var repeatEvery: Int?
        /// Minutes before the start.
        var reminders: [Int]?
        var scope: Scope?
    }

    struct Answer: Encodable, Sendable {
        struct Event: Encodable, Sendable {
            var id, title, date, calendar: String
            var startTime, endDate, endTime, location, description: String?
            var repeats: Bool
        }

        var events: [Event]?
        var event: Event?
        var deleted: String?
        /// More events than fit in one answer.
        var more: Bool?
    }

    private static let mostListed = 200
    private let store = EKEventStore()
    private let dates = DayAndTime()

    func answer(_ request: Request) async throws -> Answer {
        guard try await store.requestFullAccessToEvents() else { throw PhoneProblem.notAllowed("Calendar") }
        switch request.action {
        case .list:
            return try list(request)
        case .create:
            guard let calendar = store.defaultCalendarForNewEvents else { throw PhoneProblem.nowhereToSave("calendar") }
            let event = EKEvent(eventStore: store)
            event.calendar = calendar
            try change(event, to: request)
            try store.save(event, span: .thisEvent)
            return Answer(event: described(event))
        case .describe:
            return Answer(event: described(try find(request).event))
        case .update:
            let (event, span) = try find(request)
            try change(event, to: request)
            try store.save(event, span: span)
            return Answer(event: described(event))
        case .delete:
            let (event, span) = try find(request)
            let title = event.title ?? ""
            try store.remove(event, span: span)
            return Answer(deleted: title)
        }
    }

    private func list(_ request: Request) throws -> Answer {
        let first = try (request.from ?? request.date).nonEmpty.map(dates.day) ?? dates.calendar.startOfDay(for: .now)
        let last = try (request.to ?? request.date).nonEmpty.map(dates.day)
        let end = dates.calendar.date(byAdding: .day, value: last == nil ? 7 : 1, to: last ?? first)!
        let events = store.events(matching: store.predicateForEvents(withStart: first, end: end, calendars: nil))
            .sorted { $0.compareStartDate(with: $1) == .orderedAscending }
        return Answer(
            events: events.prefix(Self.mostListed).map(described), more: events.count > Self.mostListed ? true : nil)
    }

    /// The event a call means. One that repeats needs the day as well, unless every one is meant.
    private func find(_ request: Request) throws -> (event: EKEvent, span: EKSpan) {
        guard let id = request.id, let first = store.event(withIdentifier: id) else {
            throw PhoneProblem.notFound("event")
        }
        guard first.hasRecurrenceRules else { return (first, .thisEvent) }
        guard let scope = request.scope else { throw PhoneProblem.repeats }
        guard scope != .all else { return (first, .futureEvents) }
        guard let day = try request.onDate.nonEmpty.map(dates.day) else { throw PhoneProblem.repeats }
        let next = dates.calendar.date(byAdding: .day, value: 1, to: day)!
        let thatDay = store.events(matching: store.predicateForEvents(withStart: day, end: next, calendars: [first.calendar]))
        guard let event = thatDay.first(where: { $0.eventIdentifier == id }) else { throw PhoneProblem.notFound("event") }
        return (event, scope == .this ? .thisEvent : .futureEvents)
    }

    private func change(_ event: EKEvent, to request: Request) throws {
        if let title = request.title.nonEmpty { event.title = title }
        if let location = request.location { event.location = location.nonEmpty }
        if let notes = request.description { event.notes = notes.nonEmpty }
        try changeTime(of: event, to: request)
        if let minutes = request.reminders {
            event.alarms = minutes.map { EKAlarm(relativeOffset: TimeInterval(-60 * $0)) }
        }
        if let rhythm = request.repeat { event.recurrenceRules = try rule(rhythm, request).map { [$0] } }
        if event.title.nonEmpty == nil { throw PhoneProblem.missing("title") }
    }

    /// What the call leaves out stays as it is; a new event lasts an hour, or all day without a start.
    private func changeTime(of event: EKEvent, to request: Request) throws {
        let isNew = event.startDate == nil
        guard isNew || [request.date, request.endDate, request.startTime, request.endTime].contains(where: { $0.nonEmpty != nil })
            || request.allDay != nil else { return }
        guard var day = try isNew ? request.date.nonEmpty.map(dates.day) : dates.calendar.startOfDay(for: event.startDate) else {
            throw PhoneProblem.missing("date")
        }
        let length = isNew ? 3600 : event.endDate.timeIntervalSince(event.startDate)
        let days = isNew ? 0 : dates.calendar.dateComponents(
            [.day], from: day, to: dates.calendar.startOfDay(for: event.endDate)).day ?? 0
        let time = isNew || event.isAllDay ? nil : dates.timeText(event.startDate)
        if !isNew, let date = try request.date.nonEmpty.map(dates.day) {
            // Moving one day of a series that changes as a whole moves every day by as much.
            let from = try request.scope == .all ? request.onDate.nonEmpty.map(dates.day) ?? day : day
            let moved = dates.calendar.dateComponents([.day], from: from, to: date).day ?? 0
            day = dates.calendar.date(byAdding: .day, value: moved, to: day)!
        }
        let lastDay = try request.endDate.nonEmpty.map(dates.day)
        let startTime = request.startTime.nonEmpty ?? (request.allDay == true ? nil : time)
        event.isAllDay = startTime == nil
        guard let startTime else {
            event.startDate = day
            event.endDate = lastDay ?? dates.calendar.date(byAdding: .day, value: days, to: day)
            return
        }
        let start = try dates.moment(startTime, on: day)
        event.startDate = start
        if let endTime = request.endTime.nonEmpty {
            event.endDate = try dates.moment(endTime, on: lastDay ?? day)
        } else {
            event.endDate = start.addingTimeInterval(time == nil ? 3600 : length)
        }
        if event.endDate < start { throw PhoneProblem.endsFirst }
    }

    private func rule(_ rhythm: Request.Rhythm, _ request: Request) throws -> EKRecurrenceRule? {
        let frequency: EKRecurrenceFrequency
        switch rhythm {
        case .none: return nil
        case .daily: frequency = .daily
        case .weekdays, .weekly: frequency = .weekly
        case .monthly: frequency = .monthly
        case .yearly: frequency = .yearly
        }
        let workdays: [EKWeekday] = [.monday, .tuesday, .wednesday, .thursday, .friday]
        // The end is a moment, and the last day still counts.
        let end = try request.repeatUntil.nonEmpty.map { try dates.moment("23:59", on: dates.day($0)) }
        return EKRecurrenceRule(
            recurrenceWith: frequency, interval: max(1, request.repeatEvery ?? 1),
            daysOfTheWeek: rhythm == .weekdays ? workdays.map { EKRecurrenceDayOfWeek($0) } : nil,
            daysOfTheMonth: nil, monthsOfTheYear: nil, weeksOfTheYear: nil, daysOfTheYear: nil, setPositions: nil,
            end: end.map { EKRecurrenceEnd(end: $0) })
    }

    private func described(_ event: EKEvent) -> Answer.Event {
        let start = dates.dayText(event.startDate), end = dates.dayText(event.endDate)
        return Answer.Event(
            id: event.eventIdentifier ?? "", title: event.title ?? "", date: start, calendar: event.calendar.title,
            startTime: event.isAllDay ? nil : dates.timeText(event.startDate), endDate: end == start ? nil : end,
            endTime: event.isAllDay ? nil : dates.timeText(event.endDate), location: event.location.nonEmpty,
            description: event.notes.nonEmpty.map { String($0.prefix(500)) }, repeats: event.hasRecurrenceRules)
    }
}
