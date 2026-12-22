# Fourth Way BrainLink — Technical Architecture & Partner Guide (v2.1.0)

Maintained by **Noetic Works** under the [Apache License 2.0](LICENSE).

This document gives engineers, neuroscientists, and research collaborators an honest, code-cited technical map of **Fourth Way BrainLink (`v2.1.0`)**: what is built, what v2.1.0 upgraded beyond legacy v1 parity, what is verified by automated tests, and what hardware/engineering caveats remain open for community collaboration.

---

## 1. Architecture & Codebase Budgets

| Module | Lines | Budget | Role | External Dependencies |
| --- | ---: | ---: | --- | --- |
| `core/` | 4,387 | 4,500 | ThinkGear BLE framing, per-second stats, 512 Hz Welch FFT, artifact rejection, window classification, session summaries, Research tables, CLI | None (pure Java 8) |
| `app/` | 11,813 | 12,000 | Recording state machine, BLE link manager, Practice/Day/Research/Live/History/Inspector/Insights/Journal/AI-report logic & Android UI | Android SDK (API 31–35), no Gradle, no third-party libraries |
| `pc/` | 1,300 | 1,300 | Desktop USB transfer (`pull.py`), offline HTML session viewer (`page.py`), strictly in-fold LOSO Research evaluation (`research.py`) | Python 3 + `numpy` |
| `tests/` | 8,822 | — | 15 automated Java + Python suites and Android BLE fault and History cache checks (`ble_faults.py`) | JDK (`--release 8`), Python 3, `numpy`, Android SDK (for `ble_faults.py`) |
| `reference/` | — | — | Self-contained synthetic Research session generator and frozen v2.1 expectations (`expected-research/`, `RESEARCH.sha256`) | Python 3 + `numpy` |

**Android manifest & privacy posture (`app/AndroidManifest.xml`, `app/build.py`):**
- `minSdk` 31 (Android 12), `targetSdk` 35 (Android 15), `versionCode` 2, `versionName` `2.1.0-<sha>`.
- Exact 9 permissions: `BLUETOOTH_SCAN` (`neverForLocation`), `BLUETOOTH_CONNECT`, `VIBRATE`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `INTERNET`.
- For the Bluetooth `connectedDevice` foreground service on Android 14 and 15, ensure Nearby devices access including runtime `BLUETOOTH_CONNECT` is granted before starting a recording. This app takes foreground status even for a sitting that begins without a headset. Check permission denial and revocation during device testing.
- 1 unexported receiver (`.ReminderReceiver`, 3 actions: `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `gr.fourthway.brainlink2.REMINDER`).
- `android:allowBackup="false"` and `app/res/xml/data_extraction_rules.xml` excluding `root`, `sharedpref`, `file`, `database`, and `external` from both `<cloud-backup>` and `<device-transfer>`.
- Optional AI analysis stores API keys in Android Keystore (AES-256-GCM), binds keys per origin, enforces explicit per-origin consent, refuses HTTP redirects, and uses the observation captured at Send. A Bearer key requires HTTPS or loopback. Loopback requests check every resolved address and bypass the system proxy. LAN HTTP without a key warns that the measurements and notes travel in cleartext.

---

## 2. Scientific & Engineering Upgrades Completed in v2.1.0

1. **Full spectral analysis for >15 min & >60 min sessions (`core/Windows.java:132`):**
   - Lifted `maxRawPerWindow` from 8,192 samples (16 s) to 64,000 samples (125 s), so 30 s (>15 min) and 60 s (>60 min) windows analyze **100% of clean 512 Hz samples** instead of capping clean analyzed time at ~53.3% / ~26.7%.
   - Verified in `tests/AiSuite.java` (`fullLongWindows`: synthetic 16-min and 61-min clean sessions both achieve >=95% `analyzedCleanPercent`) and `tests/EngineSuite.java` (short references account for the inclusive 45 Hz boundary and whole-recording percentage denominator, long sessions use the full windows, and streaming matches in-memory analysis).
2. **Cross-validation and permutation tests** (`pc/research.py`)
   - Each leave-one-session-out fold screens features using its training sessions alone. The footprint uses the corresponding held-out model. Transfer screens only the source sessions. Coverage includes every retained window, and permutations need scores for both classes to enter the p-value.
   - Step 1 retains a randomized pair only when each instruction has at least one clean window. Swapping the labels within any pair preserves session eligibility. Catch exclusions apply at matching relative times on both sides, including overlaps across block boundaries.
   - Step 1 excludes the interval from 12 s before each press to 13 s after it (`NEAR_AFTER_MS = HELD_TO`, 13 s). Neither the lost window (−12 to −2 s) nor the held window (+3 to +13 s) enters Step 1 normalization or training. The footprint scores both windows with the session's Step 1 scale and the model trained on other sessions.
   - Step 2 pools the finite raw readings from both sides of every accepted pair within each session. The classifier and the reported after-minus-before differences use this same mean and population standard deviation per signal. Swapping labels leaves the scale unchanged.
   - Step 2 requires at least 20 press pairs and six evaluated sessions. All press pairs in a session swap labels together. The footprint test likewise draws one sign per session and applies it to the sum of its after-minus-before differences, preserving the mean per press.
   - Verified by dedicated anti-leakage tests in `tests/pc_suite.py` (`anti_leakage_checks`) covering Step 1, Step 2, footprint, transfer, and signal groups.
3. **Unified phone and desktop Research eligibility** (`core/ResearchTable.java`, `app/Insights.java`, `pc/research.py`)
   - A session counts when it has no fault and at least one eligible pair. Each clean 10 s window needs a valid spectrum from contiguous samples. The table counts discarded one-sided windows under `left_out.unpaired_stretch`. See `tests/InsightsSuite.java`.
   - All waveform features use only contiguous pieces of at least 1,024 samples inside the window. Spectrum slices, moving averages and peak merging stay within each piece. `countSwings(pieces)` sets one threshold per window. The blink detector starts fresh for each piece.
   - `slow_events_10s` and `blinks_10s` use the total examined duration (retained samples divided by 512 Hz). `raw_rms` and `emg_proxy` are medians over complete, non-overlapping 512-sample chunks within each piece. Each chunk supplies its RMS and the mean absolute difference across its 511 adjacent sample pairs.
   - Only rows fully inside the window (`from >= start` and `until <= end`) contribute contact time, waveform samples or sensor readings. Contact must have been measured at or after the start (`elapsed_ms - quality_age_ms >= start`). Rows without `quality_age_ms` require `summary_count > 0`.
   - `Frames.Summary.atMs` preserves the arrival time of the length byte across split packets and delayed flushes. The recorder uses it for both contact and grind ages. Both counts in `grind_frac` require a recorded value, `grind_count > 0` in that row and `elapsed_ms - grind_age_ms >= start`. Older rows without these fields use `summary_count > 0` and a recorded grind value.
   - Head angles require `gravity.frames > 0`. If the frame count is absent, pitch or motion indicates a gravity reading. The first such row contributes angles only, since its motion can include a delta from before the window. Later rows with fresh gravity supply `head_motion_mean`.
   - `tests/InsightsSuite.java` compares all 22 Step 1 features bit for bit after changing excluded readings. Packet tests cover buffered and split summaries, one or nine short summaries without grind, and the eight-second contact threshold. `tests/LiveSuite.java` checks the ages saved by the recorder.
4. **Session UUID deduplication in Insights and on the desktop** (`app/Insights.java`, `core/Cli.java`, `pc/page.py`)
   - Insights and desktop summaries group recordings by lowercased `session_uuid` or uppercase filename when the UUID is absent. A complete copy wins, with ties going to the later filename. Insights uses the same winner for counts, clean time, activity profiles, personal signatures and Research progress. The desktop Research tool prioritizes usable sessions before comparing completeness and filenames.
   - Deletes stale loser `.json` summaries safely across both Windows (case-insensitive) and Linux (case-sensitive) filesystems, and passes exact winning stems via `Cli summaries --list` so deduplicated copies never double-count or emit false `"left out for now"` warnings.
5. **100% standalone synthetic test suite & CI (`reference/research.py`, `.github/workflows/ci.yml`):**
   - Deterministic 512 Hz synthetic Research generator lives directly inside `reference/research.py` with zero external sibling repository dependency and a `--write --force` overwrite guard.
   - Run `python tests/run.py` for all 15 standalone suites. GitHub Actions runs this on Ubuntu and Windows with JDK 17, Python 3.12 and NumPy. Local private data enables additional golden comparisons.
   - A separate Ubuntu job runs `python tests/ble_faults.py` with no previous build and `python app/build.py --new-key` with Android SDK 35. Both APKs undergo signature and manifest checks.
   - Run `python reference/research.py` to reproduce the 49 reference files. The generator refuses to overwrite target files in `--make DIR` unless `--force` is explicit.
6. **Prior v2.0.0 hardening preserved in v2.1.0:**
   - Fast-reconnect sensor clearing in `core/SecondStats.java:154-164` (clears brain/contact/posture/artifact state while keeping 30 s `batteryPct` capture parity, masked on `Live` via `heard = 0`).
   - Trailing and sandwiched record integrity in `core/Recording.java:89–90, 158–160, 270, 285` (`trailing_records_after_end`).
   - Neutral muted gray for `Windows.UNAVAILABLE` in `MultiChannelChartView.java:109-111`, `.corrupt-*` companion deletion in `History.java:187-197`, deleted-file AI abort with `null`-error sentinel in `AiReportCard.java:103-145`, and Android 15 `WindowInsets.Type.ime()` + `configChanges` in `MainActivity.java:194` & `AndroidManifest.xml:15`.

---

## Interpreting a Research result

The terminal prints a Greek summary. The English fields and status codes in `research.json` give the analysis, exclusions, coverage and permutation results for downstream use. A flat waveform contributes no clean windows. Both instructions must have clean windows within the same randomized pair for a session to count.

Choose the number of sessions and a decision point in advance. Repeated looks at accumulating results followed by stopping at the first pass inflate the Type I error rate. The reported permutation p-value applies to a single analysis. Label interim findings exploratory or prespecify a sequential testing method that controls the overall error rate.

## 3. Open Caveats & Collaboration Opportunities

Every item below is transparent and open for community issues or pull requests:

1. **Single-channel consumer hardware physics:** BrainLink Lite/Pro uses one forehead dry electrode (512 Hz). Forehead EMG, head motion, blinks, and eyes-closed alpha (~8–13 Hz) are strong and measurable; discriminating subtle eyes-open cognitive states on a single dry forehead channel remains an open empirical question that the Research A/B protocol is specifically designed to test honestly.
2. **BLE pairing and recovery.** A search for a new headset takes one whose announced name starts with "BrainLink" at once, and any other device with the same serial service after 3 seconds. A unit that leaves the serial service out of what it announces is found only under the exact name "BrainLink_Pro". The app remembers a peripheral after a valid ThinkGear raw sample passes checksum and decoding. A silent stream triggers a start-command resend after 8 seconds and a reconnect after 16 seconds. A new device that has still sent no sample 16 seconds after that reconnect is let go, and the app says that no headset was found; while a recording runs it is kept, so that the lost-signal alert goes on, and it is let go when the recording ends. Test first pairing, sustained loss of range and locked-screen Volume-Up catches on physical devices.
3. **Insights scan cost for large Research archives** (`app/Insights.java`). Checking for clean windows under both instructions requires reading the waveform. The result is reused while no recording changes, and worked out again after a change or a restart of the app. The History card cache could also store Research eligibility.
4. **Journal backup boundary (`app/Today.java`, `pc/pull.py`):** Daily aims, passages and Journal notes live in internal SQLite (`today.db`). Export on the Today screen writes all three to `daily_work_export.json`. `pc/pull.py` copies the session files only, so this backup needs a tap. Fetching the export with the pull is a welcome future PR.
5. **Android UI instrumentation tests:** The suites cover core signal processing, persistence, AI requests, BLE failures and desktop tools. Android screens still require visual checks on a device.
6. **Desktop HTML viewer (`pc/page.py`):** Displays `Contact`, `Captured`, and `Clean` (analyzed windows) without a separate `Waveform` column (unlike the phone Inspector).
7. **Research window edges.** Chip summaries keep the time their first bytes arrived. A raw or head-angle frame split across two Bluetooth packets counts in the second in which it completes, which can move it across a window edge by the gap between the two packets: usually under 20 ms, longer when the radio stalls (300 ms was tried). A reading stamped at exactly the first millisecond of a window can count for both neighbouring windows. Windows are 10 seconds long.
8. **All-Day activity averages** (`app/Insights.java`, `ActivityProfile`). The EMG, attention and meditation of an activity are averaged over its recordings by all their windows, as in the first app, so windows without a signal give their recording weight. With much lost signal the average leans towards that recording. Weighing by measured windows would change a pinned test value and is open for a decision.
9. **Large exports.** Export always writes the file first. A text of several hundred thousand characters can be too large for Android's share sheet, which then may not open; the file is still in the app's folder.
