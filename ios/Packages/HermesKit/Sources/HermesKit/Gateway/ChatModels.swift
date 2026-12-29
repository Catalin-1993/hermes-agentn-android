/// Where an agent answers: the one inside this app, or a linked Mac.
public struct AgentEndpoint: Codable, Equatable, Sendable {
    public var address: String
    public var key: String

    public init(address: String, key: String) {
        self.address = address
        self.key = key
    }
}

/// One conversation the agent keeps.
public struct ChatSession: Equatable, Identifiable, Sendable {
    public var id: String
    public var title: String
    public var preview: String
    /// Seconds since 1970; nil when the agent did not say.
    public var lastActive: Double?
    public var messageCount: Int

    public init(id: String, title: String = "", preview: String = "", lastActive: Double? = nil, messageCount: Int = 0) {
        self.id = id
        self.title = title
        self.preview = preview
        self.lastActive = lastActive
        self.messageCount = messageCount
    }
}

/// One message of a conversation, reduced to what a person reads.
public struct ChatMessage: Equatable, Sendable {
    public enum Role: String, Sendable {
        case user, assistant
    }

    public var role: Role
    public var text: String

    public init(role: Role, text: String) {
        self.role = role
        self.text = text
    }
}

/// What the agent reports while it answers, in the order it happens.
public enum ChatEvent: Equatable, Sendable {
    public enum Outcome: String, Sendable {
        case completed, failed, cancelled
    }

    case runStarted(runID: String)
    case replyDelta(String)
    case commentary(String)
    case toolStarted(name: String, preview: String)
    case toolFinished(name: String, failed: Bool)
    case approvalRequested(ApprovalRequest)
    case replyCompleted(String)
    case runEnded(Outcome)
    case failed(message: String)
    case done
}

/// The agent waits for a person's yes or no before it goes on.
public struct ApprovalRequest: Equatable, Sendable {
    public var runID: String
    public var command: String
    public var summary: String
    public var choices: [String]

    public init(runID: String, command: String, summary: String, choices: [String]) {
        self.runID = runID
        self.command = command
        self.summary = summary
        self.choices = choices
    }
}

public enum GatewayError: Error, Equatable, Sendable {
    case invalidAddress(String)
    case keyRefused
    case notFound
    /// The turn a stop or an approval was meant for has already ended.
    case runEnded
    case busy
    case server(status: Int, message: String)
    case unreadableAnswer
}
