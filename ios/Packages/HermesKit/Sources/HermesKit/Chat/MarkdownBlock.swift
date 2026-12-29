import Foundation

/// A piece of a reply that is drawn on its own. The text inside may still hold inline Markdown.
public enum MarkdownBlock: Equatable, Sendable {
    case heading(level: Int, text: String)
    case paragraph(String)
    case item(marker: String, depth: Int, text: String)
    case quote(String)
    /// Kept as it is, line by line. Tables come as code too, so their columns stay aligned.
    case code(String)
    case rule

    /// Reads text that may still be growing: an unclosed code block runs to the end.
    public static func blocks(in text: String) -> [MarkdownBlock] {
        var blocks: [MarkdownBlock] = []
        var fence: String?
        var code: [Substring] = []
        /// The next plain line goes on with the block before it.
        var goesOn = false

        for line in text.split(separator: "\n", omittingEmptySubsequences: false) {
            let content = line.trimmingCharacters(in: .whitespaces)
            if let open = fence {
                if content.hasPrefix(open), content.allSatisfy({ $0 == open.first }) {
                    blocks.append(.code(code.joined(separator: "\n")))
                    (fence, code) = (nil, [])
                } else {
                    code.append(line)
                }
                continue
            }
            if let mark = ["```", "~~~"].first(where: content.hasPrefix) {
                fence = mark
                goesOn = false
            } else if content.isEmpty {
                goesOn = false
            } else if let heading = content.wholeMatch(of: /(#{1,6})\s+(.*)/) {
                blocks.append(.heading(level: heading.1.count, text: String(heading.2)))
                goesOn = false
            } else if content.wholeMatch(of: /(-\s*){3,}|(\*\s*){3,}|(_\s*){3,}/) != nil {
                blocks.append(.rule)
                goesOn = false
            } else if content.hasPrefix("|") {
                if goesOn, case .code(let rows) = blocks.last {
                    blocks[blocks.count - 1] = .code(rows + "\n" + content)
                } else {
                    blocks.append(.code(content))
                }
                goesOn = true
            } else if let quote = content.wholeMatch(of: />\s?(.*)/) {
                if goesOn, case .quote(let before) = blocks.last {
                    blocks[blocks.count - 1] = .quote(before + "\n" + quote.1)
                } else {
                    blocks.append(.quote(String(quote.1)))
                }
                goesOn = true
            } else if let item = content.wholeMatch(of: /([-*+]|\d+[.)])\s+(?:\[([ xX])\]\s+)?(.*)/) {
                let marker = item.2.map { $0 == " " ? "☐" : "☑" } ?? (item.1.first!.isNumber ? String(item.1) : "•")
                let indent = line.prefix(while: \.isWhitespace).reduce(0) { $0 + ($1 == "\t" ? 4 : 1) }
                blocks.append(.item(marker: marker, depth: min(indent / 2, 4), text: String(item.3)))
                goesOn = true
            } else {
                switch goesOn ? blocks.last : nil {
                case .paragraph(let before):
                    blocks[blocks.count - 1] = .paragraph(before + "\n" + content)
                case .item(let marker, let depth, let before):
                    blocks[blocks.count - 1] = .item(marker: marker, depth: depth, text: before + "\n" + content)
                default:
                    blocks.append(.paragraph(content))
                }
                goesOn = true
            }
        }
        if fence != nil { blocks.append(.code(code.joined(separator: "\n"))) }
        return blocks
    }
}
