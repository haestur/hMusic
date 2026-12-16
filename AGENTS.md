# AGENTS.md — hAudio (Android)

## 1. Project Overview & Execution Scope
You are building **hAudio**, a high-resolution, modular Android music player written in **Kotlin** (Jetpack Compose, Material Design 3) with a **C++20 NDK** audio engine (Oboe, FFmpeg, custom USB DAC output, TagLib).

The full product specification is located in `docs/TZ.md`. Always consult it as the source of truth for feature requirements.

### Strict Phased Development Rule
- **Phase 1 (Current Active Scope):** Local library, C++ audio engine, USB DAC Bit-Perfect output, 20-band Graphic EQ + Parametric EQ, track analyzer (spectrogram/DR/signal path), tag editor, SMB/WebDAV/Radio, Android Auto, Material 3 UI.
- **Phase 2 (Locked until Phase 1 sign-off):** External streaming providers (Navidrome/OpenSubsonic, Jellyfin, YT Music, SoundCloud, VK). Do NOT implement Phase 2 provider logic during Phase 1, except for defining the clean `AudioSourceProvider` interface in `:core:source-api`.

---

## 2. Module Architecture & Strict Boundaries

Follow **Clean Architecture + MVI** across a multi-module Gradle (Kotlin DSL) workspace (base package: `com.haudio`):

- `:app` — Application entry point, Hilt setup, navigation host, `MediaLibraryService` (Android Auto & Media3).
- `:core:model` — Pure Kotlin domain models (`AudioTrack`, `SignalPath`, `EqBand`, `StreamDescriptor`). **Zero Android dependencies.**
- `:core:source-api` — Contracts (`AudioSourceProvider`, `LibraryScanner`) for local, network, and future streaming sources.
- `:core:audio-engine` — C++20 NDK engine (Oboe, FFmpeg, libsoxr, 64-bit float DSP, USB Host UAC1/UAC2 driver) + Kotlin JNI bridge.
- `:core:tags` — TagLib C++ JNI wrapper for safe, atomic metadata reading and writing.
- `:core:database` — Room DB entities, DAOs, migrations.
- `:core:network` — Ktor Client, SMBJ, WebDAV clients.
- `:core:designsystem` — Material Design 3 theme, Dynamic Color extraction, reusable Compose primitives.
- `:feature:player` — Full-screen player, mini-player, Signal Path dialog, queue management.
- `:feature:library` — Tracks, Albums, Artists, Folders, Playlists, Search.
- `:feature:dsp` — Graphic EQ, Parametric EQ, AutoEQ importer, Crossfeed, Limiter UI.
- `:feature:analyzer` — Audio properties viewer, FFT spectrogram renderer, DR meter.
- `:feature:tageditor` — Single and batch tag editing UI.
- `:feature:settings` — App appearance (`Material 3` / `Liquid Glass`), library & playback preferences UI (`DataStore`).

### Architectural Constraints (HARD RULES)
1. **No cross-feature dependencies:** `:feature:*` modules must NEVER depend on each other. Navigate via `:app` routes.
2. **No business logic in UI:** Composable functions must be stateless and render `StateFlow<UiState>` from a ViewModel, emitting sealed `UiIntent` events.
3. **Real-Time Audio Thread Safety (C++):** Inside the Oboe/USB audio callback thread, **NEVER** allocate memory (`new`/`malloc`), acquire mutexes/locks, perform file/network I/O, or make JNI calls. Use lock-free ring buffers (SPSC) and atomic parameters exclusively.
4. **Atomic File Operations:** Tag editing MUST write to a temporary file in the same directory and atomically rename/replace the target to prevent audio file corruption.
5. **No Main Thread Blocking:** All database queries, file I/O, FFT analysis, and JNI tag/decoder calls must run on `Dispatchers.IO` or `Dispatchers.Default`.
6. **Hardware Disconnect Safety:** USB DAC unplugging or Bluetooth disconnect must gracefully pause playback and release the native USB file descriptor without crashing or emitting noise bursts.

---

## 3. Code Style & Standards

### Kotlin & Compose
- Follow the **Official Kotlin Coding Conventions** enforced by `ktlint` and `detekt`.
- Use explicit visibility modifiers for public APIs in `:core:*` modules.
- Prefer `ImmutableList` (from `kotlinx.collections.immutable`) and `@Immutable` / `@Stable` annotations on UI state models to prevent unnecessary Compose recompositions.
- **Material Design 3 Strictness:** Use `MaterialTheme.colorScheme`, `MaterialTheme.typography`, and `MaterialTheme.shapes`. Hardcoded hex colors and arbitrary font sizes are forbidden (except for scientific visualizations like the FFT spectrogram color map).
- Support **Edge-to-Edge** (`enableEdgeToEdge()`) and handle `WindowInsets` properly on all screens.
- Avoid `!!` (non-null assertion operator) and `GlobalScope`.

### C++ / NDK
- Standard: **C++20**.
- Use RAII (`std::unique_ptr`, custom deleters for `AVFormatContext`, `AVCodecContext`, `AVFrame`) to guarantee zero memory leaks in FFmpeg/TagLib wrappers.
- Prefix JNI exported functions clearly and validate all JNI pointers/exceptions before returning to Kotlin.

---

## 4. Testing & Verification Instructions

Before marking any task or feature as complete, execute and verify the following:

1. **Unit Tests (Mandatory for every PR/task):**
   - Run `./gradlew testDebugUnitTest`.
   - Every `ViewModel`, `UseCase`, CUE parser, AutoEQ parser, and MVI reducer MUST have unit tests using JUnit 5, MockK, and Turbine (for `Flow` verification).
2. **Native DSP Tests:**
   - DSP math (biquad filter coefficients for PEQ, ReplayGain gain calculation, 64-bit float clamping/dithering, FFT bin mapping) must be verified with deterministic C++ unit tests (GoogleTest) runnable on host Linux during CI.
3. **Static Analysis & Lint:**
   - Run `./gradlew lintDebug` and ensure zero new errors or critical warnings.
4. **Build Verification:**
   - Ensure `./gradlew assembleDebug` succeeds cleanly.
   - Never commit local absolute paths (e.g., `local.properties`, hardcoded NDK paths) or signing keystores to Git.

---

## 5. Agent Workflow Protocol
- Before writing code for a new module or subsystem, briefly outline the files to be created/modified and verify they respect the module dependency graph.
- Keep commits atomic and scoped to a single feature or bugfix using Conventional Commits (`feat(dsp):`, `fix(usb-dac):`, `refactor(library):`, `ci:`).
- If a requirement is ambiguous or requires a hardware/API trade-off not covered in `AGENTS.md` or `docs/TZ.md`, ask the user before implementing.