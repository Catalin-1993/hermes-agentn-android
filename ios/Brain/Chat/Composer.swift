import SwiftUI

/// Where the person writes. The same button sends and stops.
struct Composer: View {
    @Bindable var conversation: Conversation
    let send: () -> Void

    var body: some View {
        HStack(alignment: .bottom, spacing: 8) {
            TextField("Message", text: $conversation.draft, axis: .vertical)
                .lineLimit(1...6)
                .padding(.vertical, 7)
            Group {
                if conversation.isWorking {
                    Button("Stop", systemImage: "stop.fill", action: conversation.stop)
                } else {
                    Button("Send", systemImage: "arrow.up", action: send)
                        .disabled(conversation.isLoading || conversation.draft.allSatisfy(\.isWhitespace))
                }
            }
            .labelStyle(.iconOnly)
            .buttonStyle(RoundButtonStyle(fill: .accentColor, icon: .white))
        }
        .padding(EdgeInsets(top: 10, leading: 20, bottom: 10, trailing: 10))
        .background(.background, in: .rect(cornerRadius: 28))
        .shadow(color: .black.opacity(0.08), radius: 12, y: 4)
    }
}

struct RoundButtonStyle: ButtonStyle {
    let fill: Color
    let icon: Color
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.body.weight(.semibold))
            .foregroundStyle(isEnabled ? icon : .secondary)
            .frame(width: 36, height: 36)
            .background(isEnabled ? fill : Color(.quiet), in: .circle)
            .opacity(configuration.isPressed ? 0.7 : 1)
            // A finger needs more room than the circle takes.
            .contentShape(Circle().inset(by: -6))
    }
}
