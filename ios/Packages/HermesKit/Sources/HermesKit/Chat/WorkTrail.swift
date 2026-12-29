/// A turn's steps as a person follows them.
public struct WorkTrail: Equatable, Sendable {
    /// Steps in a row of the same kind, shown as one line: "Searched the web · 3".
    public struct Group: Equatable, Identifiable, Sendable {
        public var steps: [WorkStep]

        public var id: Int { steps[0].id }
        public var kind: WorkStep.Kind { steps[0].kind }
        public var isRunning: Bool { steps.contains(where: \.isRunning) }
        public var failed: Bool { steps.contains(where: \.failed) }
        public var duration: Double? {
            let known = steps.compactMap(\.duration)
            return known.isEmpty ? nil : known.reduce(0, +)
        }

        /// A failure is never hidden among successes, and every thought stands alone.
        fileprivate func takes(_ step: WorkStep) -> Bool {
            kind == step.kind && kind != .thinking && steps[0].tool == step.tool && !failed && !step.failed
        }
    }

    /// Without the plan's own calls: the plan is shown apart.
    public var groups: [Group] = []
    /// The latest to-do list, empty when the agent made none.
    public var plan: [PlanItem] = []

    public init(_ steps: [WorkStep]) {
        for step in steps {
            if step.kind == .plan {
                if !step.plan.isEmpty { plan = step.plan }
                continue
            }
            if groups.last?.takes(step) == true {
                groups[groups.count - 1].steps.append(step)
            } else {
                groups.append(Group(steps: [step]))
            }
        }
    }
}
