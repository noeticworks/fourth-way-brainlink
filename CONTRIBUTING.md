# Contributing to Fourth Way BrainLink

Thank you for your interest in contributing to **Fourth Way BrainLink** (maintained by **Noetic Works** under the Apache License 2.0).

This project aims to combine **clean, zero-bloat Android/desktop engineering** with **honest, reproducible single-channel EEG signal analysis**. Contributions from Android engineers, DSP/EEG researchers, statisticians, and practitioners are very welcome.

## Guiding Principles

1. **Keep `core/` pure Java 8 with zero Android or third-party dependencies.** Signal processing, window classification, and recording parsers live in `core/` so phone and desktop always compute the exact same numbers.
2. **No Gradle, no heavy dependency trees.** The entire Android app compiles directly with `javac`, `aapt2`, `d8`, `zipalign`, and `apksigner` via `app/build.py`.
3. **Respect size budgets.** `tests/SizeSuite.java` enforces tight line limits across `core/`, `app/`, and `pc/` so the codebase remains small enough to read and audit end to end.
4. **Scientific honesty first.** Every signal metric, artifact filter, and statistical claim must be reproducible on synthetic data with leakage-free cross-validation. Never claim clinical or diagnostic capability for single-channel consumer forehead EEG.
5. **Never commit private data or secrets.** Keep personal recordings (`recordings/`), derived personal pages (`data/`), signing keys (`.p12`/`.jks`), and API keys strictly outside Git.

## Local Development Setup

### Prerequisites
- **JDK 17+** (or any JDK supporting `--release 8`)
- **Python 3.12+** with `numpy` (`pip install numpy`)
- *(Optional, for building APKs and running `ble_faults.py`)* **Android SDK** with `platforms;android-35` and `build-tools;35.0.0` (`ANDROID_HOME` set)

### Running Tests
Run all 15 suites with one command. CI runs the same command on Ubuntu and Windows. The tests generate synthetic recordings and Bluetooth packets on a fresh checkout. Additional comparisons run automatically when the corresponding local reference data is present.

```sh
python tests/run.py
```

The separate Ubuntu Android job runs the Bluetooth fault tests from a clean checkout and builds both APKs. With Android SDK 35 installed, you can run the same checks locally.

```sh
python tests/ble_faults.py
python app/build.py --new-key
```

> **Testing without a headset:** `build/apk/fourth-way-2-test.apk` (`gr.fourthway.brainlink2.test`) includes a built-in stand-in headset so you can exercise every screen, timer, inspector chart, and Research workflow on any Android 12+ phone or emulator without hardware.

## Device and Research checks

- On Android 14 and 15, grant Nearby devices access including `BLUETOOTH_CONNECT` before starting the app’s Bluetooth `connectedDevice` foreground service. Its manifest declaration alone does not grant runtime access.
- The PC Research command prints Greek text and writes the English machine-readable report to `research.json`. Use `python reference/research.py` to check the 49 frozen synthetic outputs. Only use `--write --force` after reviewing an intended change to those results. Generating sessions with `--make DIR` also protects existing targets unless you pass `--force`.
- Decide the sample size and analysis time before inspecting results. Repeatedly checking after each session and stopping at the first positive result increases the Type I error rate. Treat unscheduled looks as exploratory or use a prespecified sequential testing procedure.
- Follow [the private reporting instructions](SECURITY.md) for security issues.

## Submitting Pull Requests

1. Fork the repository and create a focused branch from `main`.
2. Add or update automated tests in `tests/` (TDD preferred: verify the test fails before your fix and passes after).
3. Ensure all standalone Java suites, PC suites (`pull`, `page`, `research`), and size checks pass locally.
4. For DSP or statistical changes in `core/` or `pc/research.py`, clearly state the mathematical rationale, affected metrics, and synthetic validation results in your PR description.
5. All contributions are licensed under the **Apache License 2.0** (see [LICENSE](LICENSE)).
