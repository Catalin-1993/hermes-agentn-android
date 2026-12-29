# Brain for iPhone

The Hermes agent runs inside the app: Python and the shared core are embedded, so no computer or server is
needed. The design is in [`docs/design/ios-app-architecture.md`](../docs/design/ios-app-architecture.md).

## Run it

On a Mac with Xcode 26, [rustup](https://rustup.rs) and Python 3.13 (`brew install python@3.13`):

```bash
ios/scripts/build-core.sh   # once; downloads and compiles what the app embeds, into ios/build/
open ios/Brain.xcodeproj    # pick an iPhone simulator, then Run
```

After changing Python code, `ios/scripts/build-core.sh core` refreshes only the agent, in seconds.

To put it on your own iPhone, connect the phone, choose your Apple ID as the team under *Signing & Capabilities*
and press Run. A free Apple ID works; the app then expires after 7 days and has to be installed again.

## Test it

```bash
swift test --package-path ios/Packages/HermesKit   # the logic, on macOS or Linux
ios/scripts/test-app.sh                            # the whole app in the simulator, with a scripted model
scripts/run_tests.sh tests/ios/                    # the Python side, on macOS or Linux
```
