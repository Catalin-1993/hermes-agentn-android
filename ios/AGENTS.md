# iPhone app

`README.md` says how to build and test. The root `AGENTS.md` applies here too; this file adds what is specific.

| Folder | Holds |
|---|---|
| `Packages/HermesKit/` | Logic without UI: the chat API client, the stream decoder, models. Builds and tests on Linux. |
| `Brain/` | The SwiftUI app. `Agent/` starts Python and the agent, `Phone/` is its Calendar and Reminders; each screen has its own folder. |
| `BrainTests/` | Tests that run inside the app, with the real agent and a scripted model. |
| `python/brain_ios/` | The Python that Swift calls, and the plugin that gives the core its iPhone tools. |
| `scripts/` | What builds, embeds and tests. |

- **The core is shared, never copied or patched.** iPhone differences live in `python/brain_ios/` and
  `python/core-excludes.txt`. The desktop and Android versions read the same files.
- **Swift talks to the agent only through `GatewayClient`**, so a linked Mac can take its place. The two calls
  that go straight to Python are `agent_server.start` and `agent_server.use_model`.
- **Python reaches Swift only through `brain_ios.app.ask`,** which `AppDoor` answers. It may wait for a person.
- **Every change waits for the person.** A tool that changes something needs a rule in
  `hermes_android/change_approval.py` and words in `ChangeWords.swift`.
- **The agent's files are the Library,** a folder the person sees in the app and in Files. `library.py` lets
  nothing reach outside it.
- **iOS allows no child processes.** Tools that need a shell stay out of `TOOLSETS` in `agent_server.py`.
- **Keys never reach a file.** They live in the Keychain and in memory; `config.yaml` names a variable instead.
- **Calls into Python go through `PythonThread.run`**, never on the main thread.
- The Android app is the reference for colors, words and behavior. Its Kotlin tests are the cases to port.
- Every visible text is in `Localizable.xcstrings`, in English, German and Romanian.
- Files added to `Brain/` or `BrainTests/` join the project by themselves; `project.pbxproj` rarely needs a change.
- The fixtures in `HermesKitTests/Fixtures/` are recorded from the real chat server. Record them again when its
  answers change; do not edit them by hand.
