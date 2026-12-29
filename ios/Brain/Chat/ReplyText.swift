import HermesKit
import SwiftUI

/// A reply with its Markdown drawn.
struct ReplyText: View {
    let text: String

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            ForEach(Array(MarkdownBlock.blocks(in: text).enumerated()), id: \.offset) { _, block in
                view(of: block)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .textSelection(.enabled)
    }

    @ViewBuilder private func view(of block: MarkdownBlock) -> some View {
        switch block {
        case .heading(let level, let text):
            Text(Self.inline(text))
                .font(level == 1 ? .title2.bold() : level == 2 ? .title3.bold() : .headline)
                .padding(.top, 6)
                .accessibilityAddTraits(.isHeader)
        case .paragraph(let text):
            Text(Self.inline(text)).lineSpacing(3)
        case .item(let marker, let depth, let text):
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(verbatim: marker).foregroundStyle(.secondary)
                Text(Self.inline(text)).lineSpacing(3)
            }
            .padding(.leading, CGFloat(depth) * 20)
        case .quote(let text):
            Text(Self.inline(text))
                .foregroundStyle(.secondary)
                .padding(.leading, 14)
                .overlay(alignment: .leading) { Capsule().fill(.quaternary).frame(width: 3) }
        case .code(let code):
            CodeBlock(code: code)
        case .rule:
            Divider().padding(.vertical, 4)
        }
    }

    /// Bold, italics, links and code inside a line. Text that is not valid Markdown stays as written.
    private static func inline(_ text: String) -> AttributedString {
        let options = AttributedString.MarkdownParsingOptions(interpretedSyntax: .inlineOnlyPreservingWhitespace)
        return (try? AttributedString(markdown: text, options: options)) ?? AttributedString(text)
    }
}

private struct CodeBlock: View {
    let code: String

    var body: some View {
        ScrollView(.horizontal) {
            Text(verbatim: code)
                .font(.footnote.monospaced())
                .padding(EdgeInsets(top: 14, leading: 14, bottom: 14, trailing: 52))
        }
        .scrollIndicators(.hidden)
        .background(Color(.quiet), in: .rect(cornerRadius: 14))
        .overlay(alignment: .topTrailing) {
            Button("Copy", systemImage: "doc.on.doc") { UIPasteboard.general.string = code }
                .labelStyle(.iconOnly)
                .font(.footnote)
                .foregroundStyle(.secondary)
                .frame(width: 44, height: 44)
                .background(Color(.quiet), in: .rect(cornerRadius: 14))
        }
    }
}
