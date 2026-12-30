import Foundation

/// Reads and writes days and times the way the agent's tools do, "2026-11-20" and "09:30", in the phone's time zone.
public struct DayAndTime: Sendable {
    public struct Unreadable: LocalizedError {
        public let errorDescription: String?
    }

    /// The agent's dates are Gregorian, whatever calendar the person uses.
    public let calendar: Calendar

    public init(timeZone: TimeZone = .current) {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        self.calendar = calendar
    }

    /// Midnight of the day.
    public func day(_ text: String) throws -> Date {
        let parts = numbers(in: text, separatedBy: "-")
        if parts.count == 3 {
            let components = DateComponents(calendar: calendar, year: parts[0], month: parts[1], day: parts[2])
            if components.isValidDate, let day = calendar.date(from: components) { return day }
        }
        throw Unreadable(errorDescription: "\(text) is not a day. Write it as YYYY-MM-DD.")
    }

    public func moment(_ time: String, on day: Date) throws -> Date {
        let parts = numbers(in: time, separatedBy: ":")
        if parts.count >= 2, 0..<24 ~= parts[0], 0..<60 ~= parts[1],
           let moment = calendar.date(bySettingHour: parts[0], minute: parts[1], second: 0, of: day) { return moment }
        throw Unreadable(errorDescription: "\(time) is not a time. Write it as HH:MM.")
    }

    public func dayText(_ date: Date) -> String {
        let parts = calendar.dateComponents([.year, .month, .day], from: date)
        return "\(padded(parts.year, to: 4))-\(padded(parts.month))-\(padded(parts.day))"
    }

    public func timeText(_ date: Date) -> String {
        let parts = calendar.dateComponents([.hour, .minute], from: date)
        return "\(padded(parts.hour)):\(padded(parts.minute))"
    }

    private func numbers(in text: String, separatedBy separator: Character) -> [Int] {
        text.split(separator: separator, omittingEmptySubsequences: false).compactMap { Int($0) }
    }

    private func padded(_ number: Int?, to length: Int = 2) -> String {
        let digits = String(number ?? 0)
        return String(repeating: "0", count: max(0, length - digits.count)) + digits
    }
}
