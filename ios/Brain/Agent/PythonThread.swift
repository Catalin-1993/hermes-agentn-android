import Foundation

enum PythonThread {
    /// Runs `work` away from the main thread, with the stack Python gives its own threads. The half megabyte
    /// other threads get is too little for the agent's imports.
    static func run<Value: Sendable>(_ work: @escaping @Sendable () throws -> Value) async throws -> Value {
        try await withCheckedThrowingContinuation { continuation in
            let thread = Thread { continuation.resume(with: Result(catching: work)) }
            thread.name = "Python call"
            thread.stackSize = 16 * 1024 * 1024
            thread.start()
        }
    }
}
