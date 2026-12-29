import Foundation
import Testing
@testable import HermesKit

@Suite struct ChatTurnTests {
    private let start = Date(timeIntervalSince1970: 1_000)

    private func turn(after events: [ChatEvent]) -> ChatTurn {
        var turn = ChatTurn(id: "t", question: "Bake bread", askedAt: start)
        for (second, event) in events.enumerated() { turn.apply(event, at: start + Double(second)) }
        return turn
    }

    @Test func wordsBeforeAToolAreARemarkAndTheRestIsTheReply() {
        let turn = turn(after: [
            .replyDelta("Let me "), .replyDelta("look."),
            .toolStarted(name: "session_search", preview: "", input: .object(["query": .string("bread")])),
            .toolFinished(name: "session_search", failed: false),
            .replyDelta("\n\nFound "), .replyDelta("it."), .replyCompleted("Found it."), .runEnded(.completed), .done,
        ])
        #expect(turn.steps.map(\.kind) == [.thinking, .memory])
        #expect(turn.steps.map(\.detail) == ["Let me look.", "bread"])
        #expect(turn.steps[1].duration == 1)
        #expect(turn.reply == "Found it.")
        #expect(turn.state == .finished)
    }

    @Test func aTurnEndsOnceAndLeavesNothingRunning() {
        var turn = turn(after: [.toolStarted(name: "memory", preview: "note", input: nil), .replyDelta("Half")])
        turn.end(.stopped, at: start + 5)
        turn.apply(.runEnded(.completed), at: start + 6)
        #expect(turn.state == .stopped)
        #expect(turn.reply == "Half")
        #expect(turn.steps.allSatisfy { !$0.isRunning && $0.failed })
        #expect(turn.endedAt == start + 5)
    }

    @Test(arguments: [
        ([ChatEvent.runEnded(.completed)], ChatTurn.State.failed(reason: "")),
        ([.failed(message: "No credit"), .done], .failed(reason: "No credit")),
        ([.replyDelta("Half"), .runEnded(.cancelled)], .stopped),
        ([.replyCompleted("HTTP 401: Incorrect API key"), .runEnded(.failed)], .failed(reason: "HTTP 401: Incorrect API key")),
    ])
    func aTurnWithoutAReplySaysWhy(events: [ChatEvent], state: ChatTurn.State) {
        #expect(turn(after: events).state == state)
    }

    @Test func theStoredConversationAddsWhatTheStreamDoesNotSay() throws {
        let rows = """
        [{"id": 1, "role": "user", "content": "Bake bread", "timestamp": 1000},
         {"id": 2, "role": "assistant", "content": "Let me look.", "reasoning": "I need the recipe.", "timestamp": 1002,
          "tool_calls": [{"id": "a", "function": {"name": "todo_list", "arguments": "{\\"todos\\": [{\\"content\\": \\"Mix\\"}]}"}},
                         {"id": "b", "function": {"name": "skill_view", "arguments": "{\\"name\\": \\"bread\\"}"}}]},
         {"id": 3, "role": "tool", "tool_call_id": "b", "content": "{\\"success\\": false, \\"error\\": \\"No such skill\\"}", "timestamp": 1005},
         {"id": 4, "role": "tool", "tool_call_id": "a", "timestamp": 1004,
          "content": "{\\"todos\\": [{\\"content\\": \\"Mix\\", \\"status\\": \\"completed\\"}]}"},
         {"id": 5, "role": "user", "content": "A note the agent wrote", "display_kind": "hidden", "timestamp": 1006},
         {"id": 6, "role": "assistant", "content": "Mix first.", "timestamp": 1007},
         {"id": 7, "role": "user", "content": "And then?", "timestamp": 1007},
         {"id": 8, "role": "user", "content": "And then?", "timestamp": 1008},
         {"id": 9, "role": "user", "content": "Wait", "timestamp": 1009},
         {"id": 10, "role": "assistant", "content": "Operation interrupted.", "timestamp": 1010}]
        """
        let turns = ChatTurn.turns(from: try JSONDecoder().decode([StoredMessage].self, from: Data(rows.utf8)))
        #expect(turns.map(\.question) == ["Bake bread", "And then?", "Wait"])
        #expect(turns.map(\.state) == [.finished, .interrupted, .stopped])
        #expect(turns.last?.reply == "")

        let first = try #require(turns.first)
        #expect(first.reply == "Mix first.")
        #expect(first.steps.map(\.kind) == [.thinking, .thinking, .plan, .skill])
        #expect(first.steps[2].plan == [PlanItem(text: "Mix", status: .completed)])
        #expect(first.steps[3].failed)
        #expect(first.steps[3].duration == 3)
        #expect(first.steps[3].result.contains("No such skill"))

        var live = turn(after: [
            .toolStarted(name: "skill_view", preview: "", input: nil), .replyDelta("Mix first."), .runEnded(.failed),
        ])
        live.complete(from: first)
        #expect(live.id == "t")
        #expect(live.state == .finished)
        #expect(live.reply == "Mix first.")
        #expect(live.steps == first.steps)
    }

    @Test func aStepReadsLikeWordsNotLikeCode() {
        var step = WorkStep.call("memory", input: JSONValue(text: #"{"target": "user", "count": 2, "content": "Likes tea\nand rain"}"#),
                                 id: 0, at: start)
        #expect(step.detail == "Likes tea")
        #expect(step.input == "content: Likes tea\nand rain\ncount: 2\ntarget: user")
        step.finish(at: start, answer: #"{"output": "done\n", "exit_code": 1, "error": "disk full"}"#)
        #expect(step.result == "done\n\ndisk full")
        #expect(step.failed)
    }
}

@Suite struct WorkTrailTests {
    private func step(_ tool: String, id: Int, failed: Bool = false, plan: String = "{}") -> WorkStep {
        var step = WorkStep.call(tool, input: JSONValue(text: plan), id: id, at: .distantPast)
        step.finish(at: .distantPast + 2, failed: failed)
        return step
    }

    @Test func neighboursOfOneKindShareALineButAFailureStandsAlone() {
        let trail = WorkTrail([
            step("web_search", id: 0), step("web_search", id: 1), step("web_search", id: 2, failed: true),
            step("web_search", id: 3), .thought("Hm", id: 4, at: .distantPast), .thought("So", id: 5, at: .distantPast),
            step("read_file", id: 6),
        ])
        #expect(trail.groups.map { $0.steps.map(\.id) } == [[0, 1], [2], [3], [4], [5], [6]])
        #expect(trail.groups[0].duration == 4)
    }

    @Test func theLatestPlanIsShownApart() {
        let trail = WorkTrail([
            step("todo_list", id: 0, plan: #"{"todos": [{"content": "Mix", "status": "in_progress"}]}"#),
            step("todo_list", id: 1, plan: #"{"todos": [{"content": "Mix", "status": "completed"}, {"content": "Bake"}]}"#),
            step("todo_list", id: 2),
        ])
        #expect(trail.groups.isEmpty)
        #expect(trail.plan == [PlanItem(text: "Mix", status: .completed), PlanItem(text: "Bake", status: .pending)])
    }
}
