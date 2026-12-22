# Fourth Way BrainLink

**An open-source Android app and desktop research toolkit for single-channel BrainLink EEG recording, live signal inspection, self-observation practice, and leakage-free statistical evaluation.**

Maintained by **Noetic Works** · Licensed under the [Apache License 2.0](LICENSE)

---

## Why This Project Exists

Consumer single-channel EEG headsets (such as BrainLink Lite / Pro) are inexpensive and widely available, yet almost all companion software is closed-source, hides raw waveforms behind black-box "meditation/attention" scores, or makes unverified claims.

**Fourth Way BrainLink** takes the opposite approach:

- **Raw 512 Hz waveforms first:** Every session saves exact int16 raw EEG (`.raw16`) alongside structured per-second telemetry (`.jsonl`) and optional self-observation notes (`.review.json`).
- **One shared signal engine (`core/`):** Pure Java 8 with zero external dependencies. Phone and desktop compute the exact same Welch spectral bands (full 4–45 Hz inclusive), artifact checks, IAF, aperiodic slope, and session summaries.
- **Zero-bloat Android build (`app/`):** No Gradle, no third-party SDKs, no analytics, no cloud lock-in. Compiles directly with JDK + Android SDK (`app/build.py`), targeting Android 12–15 (API 31–35) with 9 minimal permissions and cloud-backup / device-transfer exclusion.
- **Scientific honesty (`pc/research.py`):** Includes a structured A/B Research protocol (`effort` vs `usual` stretches with randomized pair ordering, pair-matched catch-interval exclusion, and locked-screen Volume-Up event tagging) evaluated via **strictly in-fold Leave-One-Session-Out (LOSO) cross-validation** and **pair-level randomization tests** against chance. Full English structured metrics are written to `research.json`.
- **Built-in stand-in headset:** The companion test APK (`gr.fourthway.brainlink2.test`) simulates a live BrainLink stream so contributors can develop and test every screen without hardware.

---

## What Is New in v2.1.0

1. **Full-window spectral analysis for long sessions:** Lifted the legacy 16-second per-window FFT sampling cap — 30 s (>15 min) and 60 s (>60 min) windows now analyze 100% of clean 512 Hz samples, include the 45.0 Hz boundary bin, scale self-reference duration by true window length, exclude noisy windows from fallback medians, and use the full recording duration in percentage denominators.
2. **Leakage-free, drift-resistant Research cross-validation (`core/ResearchTable.java`, `pc/research.py`):** Feature screening runs strictly inside each training fold; catch exclusion intervals (`[-12 s, +13 s]`, including cross-boundary overlaps) are mirrored symmetrically across both sides of each randomized pair so Step-1 windows stay completely disjoint from both pre-press (`lost`) and post-press (`held`) intervals; Step-1 inclusion retains only balanced pairs (both `"effort"` and `"usual"` clean) so eligibility is invariant under pair flips; Step 2 normalizes symmetrically over paired `{lost, held}` observations within each session and both Step 2 (`>= 6` sessions) and footprint cluster permutation flips at the session level; block order, paired structure, contiguous non-overlapping raw offsets, and non-flat waveforms are verified; coverage counts every window across all sessions; and pass/fail gates require sufficient evaluated folds.
3. **Unified phone & desktop Research eligibility & UUID deduplication:** Android `History`, `SessionInspector`, `Insights`, and desktop `pc/research.py` share one Research eligibility rule (fault-free completed sessions with >=70% clean signal and balanced `"effort"`/`"usual"` clean windows), while `Insights`, `Cli summaries` (`pc/page.py`), and `pc/research.py` apply case-normalized `session_uuid` deduplication.
4. **Hardened BLE, recording, backup, and optional AI security:** the first pairing prefers a device that announces a BrainLink name, and BLE remembers a peripheral only after a checksum-verified BrainLink sample decodes; sitting alerts fire when contact summaries stall; button-press timestamps capture exact tap time; `pc/pull.py` validates filenames, declared waveform sizes/sample counts, and POSIX non-hardlink filesystems; and optional AI requests cap response size & JSON depth, freeze the observation captured at Send, preserve explicitly cleared fields, require HTTPS or verified direct-loopback (`Proxy.NO_PROXY`) for Bearer API keys, and warn on every keyless LAN HTTP send.
5. **100% standalone test suite & cross-platform CI:** All 15 Java + Python suites run out of the box on both Ubuntu Linux and Windows with zero private fixtures via `python tests/run.py`, alongside standalone `python tests/ble_faults.py` and `python app/build.py --new-key`.

---

## Repository Layout

| Path | Lines | Role | Dependencies |
| --- | ---: | --- | --- |
| `core/` | ~4,380 | ThinkGear BLE framing, per-second stats, 512 Hz Welch FFT, artifact rejection, window states, summaries, Research tables, CLI | Pure Java 8 (none) |
| `app/` | ~11,800 | Android UI (8 tabs: Today, Live, Day, Practice/Research, History, Insights, Journal, Settings), BLE manager, Keystore-encrypted optional AI/offline reports, APK builder | Android SDK 35 (no Gradle) |
| `pc/` | ~1,300 | USB session backup (`pull.py`), offline HTML session viewer (`page.py`), LOSO Research evaluation (`research.py`) | Python 3 + `numpy` |
| `tests/` | ~8,750 | All 15 automated Java + Python suites + Android BLE fault & History cache tests | JDK, Python 3, `numpy` |
| `reference/` | — | Deterministic synthetic Research session generator and frozen v2.1 expectations (`expected-research/`, `RESEARCH.sha256`) | Python 3 + `numpy` |

---

## Quick Start (30 Seconds, No Headset Needed)

### 1. Run all 15 standalone Java & Python suites
Requires Python 3.12+ with `numpy` (`pip install numpy`) and any JDK supporting `--release 8`:

```sh
python tests/run.py
```

This compiles `core/`, `app/`, and `tests/`, runs all 12 Java suites (including synthetic BLE packet framing, recording recovery, `Link`/`Recorder`, and full-window DSP), generates 43 deterministic synthetic 512 Hz Research sessions, runs in-fold LOSO cross-validation and anti-leakage checks, and verifies backup safety and HTML report generation.

### 2. Verify BLE fault handling & build the Android APKs locally
Requires JDK and Android SDK (`platforms;android-35` and `build-tools;35.0.0`, with `ANDROID_HOME` set):

```sh
python tests/ble_faults.py
python app/build.py --new-key
```

Outputs:
- `build/apk/fourth-way-2.apk` (`gr.fourthway.brainlink2`) — production app for real BrainLink BLE headsets.
- `build/apk/fourth-way-2-test.apk` (`gr.fourthway.brainlink2.test`) — debuggable stand-in headset build for hardware-free testing.

On first start, allow **Nearby devices**. Android requires it for the app's recording service, even for a sitting without a headset. **Export** on the Today screen saves your aims, passages and Journal notes to one JSON file; the app has no automatic backup of them.

*(Keep your local PKCS#12 signing key outside Git; reuse the same key to update existing phone installations, and create your own release keystore before distributing public APKs.)*

---

## Scientific Scope & Honest Limitations

- **Single-channel consumer forehead EEG:** A single dry forehead electrode at 512 Hz captures strong physiological markers (contact quality, forehead EMG/muscle tension, head motion, blinks, and eyes-closed ~8–13 Hz alpha rhythm), making it valuable for personal biofeedback, artifact-aware self-observation, and open methodological prototyping. It is **not** a medical, diagnostic, or clinical multi-channel EEG device.
- **Statistical checkpoints & observational limits:** `pc/research.py` writes full English machine-readable results to `research.json` alongside a concise Greek terminal summary. Pre-specify your evaluation session count (e.g., 4 or 8 sessions); repeatedly peeking at accumulating sessions and stopping at the first pass inflates the Type I error rate. While Step 1 uses randomized within-pair condition order, both Step 2 and the press footprint (`lost` before a press vs `held` after a press) are observational/temporal comparisons because pre-press always precedes post-press, so a significant shift can reflect motor/orientation effects of the press itself or short-term drift alongside any attention shift.
- **Privacy by design:** Recordings live locally on-device (`allowBackup="false"`, `<cloud-backup>` and `<device-transfer>` excluded). Optional remote AI summaries require explicit per-origin user consent, store API keys encrypted in Android Keystore (AES-256-GCM) restricted to HTTPS or loopback origins, and never transmit raw `.raw16` waveforms. Deterministic offline reports work with zero network access.
- **Open technical details:** See [PARTNER-HANDOVER.md](PARTNER-HANDOVER.md) for architecture details, Android 14/15 `connectedDevice` foreground-service notes, verified hardware caveats, and collaboration ideas.

---

## Contributing, Security & Trademarks

- Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a PR.
- Report suspected security issues privately following [SECURITY.md](SECURITY.md).
- Open an issue using the templates for **Bug Reports**, **Signal Processing / Research Proposals**, or **Feature Requests**.
- Never commit personal recordings (`recordings/`), derived personal HTML (`data/`), signing keys, or API keys.
- **Trademark & non-affiliation notice:** Fourth Way BrainLink is an independent open-source project by **Noetic Works**. *BrainLink* is a trademark of Macrotellect Ltd., and *ThinkGear* is a trademark of NeuroSky, Inc. This project is not affiliated with, endorsed by, or sponsored by Macrotellect or NeuroSky.

## License

Copyright 2026 **Noetic Works**. Licensed under the [Apache License, Version 2.0](LICENSE).
