import Foundation
import Testing
@testable import HermesKit

@Suite struct ChangeRequestTests {
    @Test func aRecordedRequestKeepsTheAgentsOrder() throws {
        let file = try #require(Bundle.module.url(forResource: "Fixtures/change-request", withExtension: "json"))
        let request = try JSONDecoder().decode(ChangeRequest.self, from: Data(contentsOf: file))
        #expect(request.conversation == "api_1")
        #expect([request.tool, request.kind, request.target] == ["skill_manage", "update", "bread"])
        #expect(request.fields.map(\.name) == ["action", "name", "old_string", "new_string"])
        #expect(request.fields.last?.value == "Bake 40 min\nLet it rest")
        #expect(request.editable == ["new_string"])
    }

    @Test(arguments: [
        (ChangeAnswer.accept(), #"{"decision":"accept"}"#),
        (.accept(edits: ["content": "Tea"]), #"{"arguments":{"content":"Tea"},"decision":"accept"}"#),
        (.reject(), #"{"decision":"reject","reason":""}"#),
    ])
    func anAnswerReadsAsPythonExpects(answer: ChangeAnswer, json: String) throws {
        let encoder = JSONEncoder()
        encoder.outputFormatting = .sortedKeys
        #expect(try String(decoding: encoder.encode(answer), as: UTF8.self) == json)
    }
}

@Suite struct ModelProviderTests {
    @Test func everyKnownProviderCanBeSetUp() {
        #expect(Set(ModelProvider.known.map(\.id)).count == ModelProvider.known.count)
        #expect(ModelProvider.known.contains { $0.popular })
        #expect(ModelProvider.known.allSatisfy { $0.address.hasPrefix("https://") && $0.keyPage != nil })
    }
}
