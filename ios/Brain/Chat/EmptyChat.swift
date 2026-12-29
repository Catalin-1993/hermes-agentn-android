import SwiftUI

/// A new conversation, before its first message.
struct EmptyChat: View {
    @Environment(ModelStore.self) private var models
    let chooseModel: () -> Void

    var body: some View {
        VStack(spacing: 8) {
            Text(Self.greeting(at: Calendar.current.component(.hour, from: .now)))
                .font(.title.bold())
            if models.choice == nil {
                Text("Choose the model that answers. You need a key from its provider.")
                    .foregroundStyle(.secondary)
                Button("Choose a model", action: chooseModel)
                    .buttonStyle(.borderedProminent)
                    .controlSize(.large)
                    .padding(.top, 16)
            } else {
                Text("What are we working on?")
                    .foregroundStyle(.secondary)
            }
        }
        .multilineTextAlignment(.center)
        .padding(24)
    }

    private static func greeting(at hour: Int) -> LocalizedStringResource {
        switch hour {
        case 5..<12: "Good morning"
        case 12..<18: "Good day"
        case 18..<23: "Good evening"
        default: "Up late?"
        }
    }
}
