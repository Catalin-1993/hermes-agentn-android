import Foundation
import Testing
@testable import HermesKit

struct DayAndTimeTests {
    private let dates = DayAndTime(timeZone: TimeZone(identifier: "Europe/Berlin")!)

    @Test func whatTheAgentWritesReadsBackTheSame() throws {
        for (day, time) in [("2026-11-20", "09:30"), ("2028-02-29", "00:00"), ("2026-03-29", "23:59")] {
            let moment = try dates.moment(time, on: dates.day(day))
            #expect(dates.dayText(moment) == day)
            #expect(dates.timeText(moment) == time)
        }
    }

    @Test(arguments: ["", "2026-02-30", "20.11.2026", "2026-11", "tomorrow"])
    func whatIsNotADayIsRefused(text: String) {
        #expect(throws: DayAndTime.Unreadable.self) { try dates.day(text) }
    }

    @Test(arguments: ["", "24:00", "9", "9:75", "noon"])
    func whatIsNotATimeIsRefused(text: String) throws {
        let day = try dates.day("2026-11-20")
        #expect(throws: DayAndTime.Unreadable.self) { try dates.moment(text, on: day) }
    }
}
