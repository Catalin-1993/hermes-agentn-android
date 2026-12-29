import Testing
@testable import HermesKit

@Suite struct MarkdownBlockTests {
    @Test func aReplyIsCutWhereAPersonWouldCutIt() {
        let reply = """
        ## Bread
        Mix the **flour**
        with water.

        1. Rest
           for an hour
        - Bake
          - [x] Heat the oven
        > Careful,
        > hot.
        ---
        | Time | Heat |
        |---|---|
        ```swift
        let a = 1

        - not a list
        ```
        Done.
        """
        #expect(MarkdownBlock.blocks(in: reply) == [
            .heading(level: 2, text: "Bread"),
            .paragraph("Mix the **flour**\nwith water."),
            .item(marker: "1.", depth: 0, text: "Rest\nfor an hour"),
            .item(marker: "•", depth: 0, text: "Bake"),
            .item(marker: "☑", depth: 1, text: "Heat the oven"),
            .quote("Careful,\nhot."),
            .rule,
            .code("| Time | Heat |\n|---|---|"),
            .code("let a = 1\n\n- not a list"),
            .paragraph("Done."),
        ])
    }

    @Test(arguments: [
        ("Half a **thou", [MarkdownBlock.paragraph("Half a **thou")]),
        ("```\nlet a", [.code("let a")]),
        ("**Bold** start", [.paragraph("**Bold** start")]),
        ("", []),
    ])
    func aReplyThatIsStillGrowingNeverBreaks(text: String, blocks: [MarkdownBlock]) {
        #expect(MarkdownBlock.blocks(in: text) == blocks)
    }
}
