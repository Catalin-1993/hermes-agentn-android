import Testing
@testable import HermesKit

@Suite struct EventStreamDecoderTests {
    private func frames(_ text: String) -> [EventStreamFrame] {
        var decoder = EventStreamDecoder()
        return decoder.append(text.utf8)
    }

    @Test func anEmptyLineEndsAFrame() {
        #expect(frames("event: a\ndata: 1\n\nevent: b\ndata: 2\n\n") == [
            EventStreamFrame(name: "a", data: "1"), EventStreamFrame(name: "b", data: "2"),
        ])
    }

    @Test func keepAlivesAndUnfinishedFramesAreNotEvents() {
        #expect(frames(": keepalive\n\nevent: a\ndata: 1\n").isEmpty)
    }

    @Test func dataLinesAreJoinedAndWindowsLineEndingsRead() {
        #expect(frames("data: one\r\ndata: two\r\n\r\n") == [EventStreamFrame(name: "message", data: "one\ntwo")])
    }

    @Test func aStreamCutAnywhereReadsTheSame() {
        let text = "event: assistant.delta\ndata: {\"delta\": \"Bună, țară 🌍\"}\n\n"
        for cut in 1..<text.utf8.count {
            var decoder = EventStreamDecoder()
            let read = decoder.append(text.utf8.prefix(cut)) + decoder.append(text.utf8.dropFirst(cut))
            #expect(read == frames(text), "cut at byte \(cut)")
        }
    }
}
