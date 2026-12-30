# Contributing to Dictus

Thanks for your interest in contributing! This guide covers everything you need to build and contribute to the project.

## Prerequisites

- JDK 17
- Android SDK (API 36 target, API 29 minimum)
- `jq`, `git` and `bash` on the `PATH` (the unit tests run the release scripts)
- Android NDK 27.2 (required for whisper.cpp and sherpa-onnx native builds)

## Build

```bash
git clone https://github.com/getdictus/dictus-android.git
cd dictus-android
tools/init-submodules.sh
./gradlew assembleDebug
```

`tools/init-submodules.sh` checks out whisper.cpp, like `git submodule update --init`. Run it in every new git worktree too: it copies the objects the main clone already has instead of downloading them again, and the worktree does not depend on the main clone's copy afterwards.

Debug builds target ARM devices (arm64-v8a, armeabi-v7a). To run the app on an x86_64 emulator, add `-Pdictus.emulatorAbi=true`: whisper.cpp and the keyboard trie are then also built for x86_64, and sherpa-onnx's x86_64 libraries are packaged if `tools/fetch-sherpa-onnx-x86_64.sh` has downloaded them, so Parakeet runs too (debug only). The sherpa-onnx libraries and Kotlin API come from an upstream release, see [`docs/sherpa-onnx-provenance.md`](docs/sherpa-onnx-provenance.md).

Native libraries must support 16 KB memory pages (Google Play, Android 15+). `:whisper` and `:trie` link their 64-bit libraries with 16 KB LOAD segments, and `assemble*` / `bundle*` fail when a 64-bit `.so` in the APK or AAB is aligned below 16 KB, or is compressed in the APK (`checkDebugApkNativeAlignment`, report in `app/build/reports/native-alignment/`). A new native dependency has to ship 16 KB aligned libraries.

## Module Map

| Module | Purpose | Key entry point |
|--------|---------|-----------------|
| `app` | Main app UI, onboarding, settings, model manager | `MainActivity.kt` |
| `ime` | System keyboard, suggestion bar, recording UI | `DictusImeService.kt` |
| `core` | Shared models, design system, STT interface | `SttProvider.kt` |
| `whisper` | Whisper.cpp JNI bridge and native libs | `WhisperProvider.kt` |
| `asr` | Sherpa-onnx Kotlin API and Parakeet provider | `ParakeetProvider.kt` |

## Testing

- Run unit tests: `./gradlew test` (debug and release variants; `:app` runs debug only)
- CI runs lint, the unit tests and a debug build on every PR. A new push cancels the PR's previous run: re-run it from the Actions tab if you need the result of an older commit, this does not stop the run of the current one
- When you change the Robolectric version or the Android version of a test (`sdk =` in a `@Config` or a `robolectric.properties`), update the list of jars in `.github/scripts/fetch-robolectric-jars.sh`. After a local test run, the jars Robolectric used are in `~/.m2/repository/org/robolectric/android-all-instrumented`; take each SHA-256 from the jar on Maven Central
- To test the keyboard on a device: enable Dictus in **Settings > System > Languages & input > On-screen keyboard > Manage on-screen keyboards**, then switch to it in any text field

## Contributing Guidelines

- Branch naming: `type/description` (e.g., `fix/keyboard-crash`, `feat/emoji-search`)
- Commit messages: Conventional Commits suggested (`feat:`, `fix:`, `docs:`) but not enforced
- Code language: English for comments and variable names; UI strings bilingual FR+EN via `strings.xml`
- All PRs require maintainer review or a documented delegated review before merge. Validation evidence must follow [`docs/testing-validation-policy-research.md`](docs/testing-validation-policy-research.md).
