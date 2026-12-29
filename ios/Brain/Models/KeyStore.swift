import Foundation
import Security

/// The person's keys for the model providers, in the Keychain of this iPhone alone: they are in no backup and
/// reach no other device.
enum KeyStore {
    struct Failure: LocalizedError {
        var status: OSStatus
        var errorDescription: String? { SecCopyErrorMessageString(status, nil) as String? }
    }

    static func key(for provider: String) -> String? {
        var query = item(provider)
        query[kSecReturnData as String] = true
        var found: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &found) == errSecSuccess, let data = found as? Data else { return nil }
        return String(decoding: data, as: UTF8.self)
    }

    static func save(_ key: String, for provider: String) throws {
        remove(for: provider)
        var item = item(provider)
        item[kSecValueData as String] = Data(key.utf8)
        // The agent may finish an answer while the phone is locked.
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        let status = SecItemAdd(item as CFDictionary, nil)
        guard status == errSecSuccess else { throw Failure(status: status) }
    }

    static func remove(for provider: String) {
        SecItemDelete(item(provider) as CFDictionary)
    }

    private static func item(_ provider: String) -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "model-provider-key",
            kSecAttrAccount as String: provider,
        ]
    }
}
