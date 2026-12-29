import Foundation

/// A service that runs models. The person brings a key for it.
public struct ModelProvider: Decodable, Equatable, Hashable, Identifiable, Sendable {
    public var id: String
    public var name: String
    public var address: String
    /// Empty when the provider has no obvious first choice.
    public var suggestedModel: String
    /// Where the person makes a key.
    public var keyPage: URL?
    /// Popular ones are offered first.
    public var popular: Bool

    /// The ones the app knows. `tests/ios` checks that the agent reaches each with the person's key.
    public static let known: [ModelProvider] = {
        let file = Bundle.module.url(forResource: "providers", withExtension: "json")!
        return try! JSONDecoder().decode([ModelProvider].self, from: Data(contentsOf: file))
    }()

    /// Any address that speaks the OpenAI format. The person fills in the address.
    public static let custom = ModelProvider(id: "custom", name: "", address: "", suggestedModel: "", popular: false)
}

/// The model that answers.
public struct ModelChoice: Codable, Equatable, Sendable {
    public var provider: String
    public var model: String
    public var address: String

    public init(provider: String, model: String, address: String) {
        self.provider = provider
        self.model = model
        self.address = address
    }
}
