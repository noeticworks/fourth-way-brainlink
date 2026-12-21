"""Reference results for Research: standalone synthetic Research sessions and v2.1 frozen verdicts.

  py -3.12 reference/research.py               regenerates sessions in temp, runs pc/research.py, compares with frozen files
  py -3.12 reference/research.py --make <dir>  writes the deterministic synthetic Research sessions into <dir>
  py -3.12 reference/research.py --write [--force]  writes recordings/research/, expected-research/ and RESEARCH.sha256

Needs numpy. Self-contained: generates synthetic 512 Hz forehead EEG sessions directly and evaluates
them through core's ResearchTable and pc/research.py with zero external sibling dependencies.
"""
import argparse
import hashlib
import json
import os
import shutil
import sys
import tempfile
from pathlib import Path

import numpy as np

sys.dont_write_bytecode = True

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parent
SESSIONS = PROJECT / "recordings" / "research"
EXPECTED = HERE / "expected-research"
MANIFEST = HERE / "RESEARCH.sha256"

sys.path.insert(0, str(PROJECT / "pc"))
import research as pc_research  # noqa: E402

FS = 512
ORDERS = (
    ("effort", "usual", "usual", "effort", "effort", "usual"),
    ("usual", "effort", "effort", "usual", "usual", "effort"),
    ("effort", "usual", "effort", "usual", "usual", "effort"),
    ("usual", "effort", "usual", "effort", "effort", "usual"),
)

# Which sessions go into each verdict, and with how many relabellings. The suite runs the
# quick ones on every test run and the full one on request.
VERDICTS = {
    "effect": (["a0", "a1", "a2", "a3", "b0", "b1", "b2", "b3", "stopped", "poor", "noraw", "trial", "one",
                "holes", "nocue", "gap", "exposure", "shifted"], 50),
    "nothing": (["n0", "n1", "n2", "n3"], 50),
    "few": (["a0", "a1", "a2", "b0"], 50),
    "four": (["f0", "f1", "f2", "f3", "b0", "b1"], 50),
    "flat": (["a0", "a1", "a2", "flat"], 50),
    "effect-1000": (["a0", "a1", "a2", "a3", "b0", "b1", "b2", "b3"], 1000),
}

DIM = 639       # with poor contact after this second the clean share is 69%; one second later it is 70%


def make_research_session(directory, stem, kind="A", order=ORDERS[0], effect=0.3, presses=(), seed=0,
                          lead_in_ms=20_000, block_ms=150_000, finish=True, poor_from_s=None, gain=1.0):
    """
    A research session as the app writes it, with a synthetic 512 Hz forehead signal whose answer is
    known: while the effort is made (inside an "effort" stretch, except the 12 s before a press) the
    10 Hz rhythm is stronger, the 6 Hz one weaker and the blinks fewer, by as much as `effect` says.
    With effect 0 nothing in the signal follows the instruction.
    """
    rng = np.random.default_rng(seed)
    total_ms = lead_in_ms + len(order) * block_ms
    seconds = (total_ms if finish else lead_in_ms + 2 * block_ms + 30_000) // 1000
    n = seconds * FS
    t = np.arange(n) / FS

    made = np.zeros(n)
    for i, asked in enumerate(order):
        if asked == "effort":
            made[(lead_in_ms + i * block_ms) * FS // 1000: min(n, (lead_in_ms + (i + 1) * block_ms) * FS // 1000)] = 1.0
    for at in presses:
        made[max(0, (at - 12_000) * FS // 1000): min(n, at * FS // 1000)] = 0.0

    signal = (rng.normal(0.0, 40.0, n)
              + (60.0 + 45.0 * effect * made) * np.sin(2 * np.pi * 10.0 * t)
              + (60.0 - 25.0 * effect * made) * np.sin(2 * np.pi * 6.0 * t + 1.0))
    width = int(0.09 * FS)
    bump = np.exp(-0.5 * (np.arange(-3 * width, 3 * width + 1) / width) ** 2) * 700.0
    blinks = np.zeros(seconds, dtype=int)
    for sec in range(1, seconds - 1):
        rate = 0.40 - 0.22 * effect * made[sec * FS + FS // 2]
        if rng.random() < rate:
            at = sec * FS + int(rng.integers(3 * width, FS - 3 * width))
            signal[at - 3 * width: at + 3 * width + 1] += bump
            blinks[sec] += 1
    raw = np.clip(np.round(signal * gain), -32000, 32000).astype("<i2")

    rows = [{
        "type": "start", "elapsed_ms": 0,
        "data": {
            "schema": 2, "app_version": "0.6.0", "session_uuid": f"uuid-{stem}", "wall_unix_ms": 1795860000000 + seed * 86_400_000,
            "exercise": f"research_{kind.lower()}_koilia", "title": f"Έρευνα {kind} · Κοιλιά", "category": "research",
            "body_point": "Κοιλιά", "activity": "Ανάγνωση" if kind == "B" else "Κάθισμα", "feedback_mode": "blind",
            "has_raw16": True, "raw_sample_rate_nominal": 512, "posture_units": "deg", "head_motion_units": "deg_per_s",
            "research": {"kind": kind, "body_place": "Κοιλιά", "lead_in_ms": lead_in_ms, "block_ms": block_ms,
                         "blocks": len(order), "seed": seed, "order": list(order),
                         "cue_effort": "1x900ms_alarm", "cue_usual": "2x300ms_alarm"},
        },
    }]
    yaw = -57.0
    for sec in range(1, seconds + 1):
        chunk = raw[(sec - 1) * FS: sec * FS].astype(np.float64)
        turned = float(rng.random() < 0.25)
        yaw += turned * float(rng.choice([-1.0, 1.0]))
        rows.append({
            # 7 ms late, as on the phone: the one-second buckets never fall exactly on the stretches
            "type": "eeg_window", "elapsed_ms": sec * 1000 + 7,
            "data": {
                "duration_ms": 1000, "subscribed": True, "raw_count": FS, "raw_persisted_count": FS,
                "raw_offset_samples": (sec - 1) * FS, "raw_write_ok": True, "summary_count": 1,
                "poor_signal": 200 if (poor_from_s is not None and sec > poor_from_s) else 0,
                "attention": 50, "meditation": 50, "blinks": int(blinks[sec - 1]), "grind": 0,
                "raw_rms": round(float(np.sqrt(np.mean(chunk ** 2))), 2),
                "emg_proxy": round(float(np.mean(np.abs(np.diff(chunk)))), 2),
                "bands": [10, 20, 30, 40, 30, 20, 10, 5],
                "gravity": {"x": -5, "y": int(yaw), "z": 6, "motion": turned, "pitch_deg": -5.0, "yaw_deg": yaw,
                            "roll_deg": 6.0, "frames": 3},
            },
        })
    for i, asked in enumerate(order):
        begin = lead_in_ms + i * block_ms
        if begin + 2 < seconds * 1000:
            rows.append({"type": "block", "elapsed_ms": begin + 2,
                         "data": {"index": i, "condition": asked, "planned_start_ms": begin, "start_ms": begin + 2,
                                  "planned_end_ms": begin + block_ms}})
    for at in presses:
        if at < seconds * 1000:
            i = (at - lead_in_ms) // block_ms
            rows.append({"type": "catch", "elapsed_ms": at,
                         "data": {"at_ms": at, "block_index": int(i), "condition": order[int(i)],
                                  "ms_into_block": int(at - lead_in_ms - i * block_ms), "source": "volume_key"}})
    rows.sort(key=lambda r: r["elapsed_ms"])
    rows.append({"type": "end", "elapsed_ms": seconds * 1000 + 12,
                 "data": {"reason": "research_complete" if finish else "participant", "observations": 0,
                          "catches": len(presses), "raw_samples_received": int(n), "raw_samples_persisted": int(n),
                          "raw_samples_total": int(n), "raw_file_bytes": int(n) * 2, "raw_complete": True, "partial": False}})
    path = Path(directory) / f"{stem}.jsonl"
    path.write_bytes("\n".join(json.dumps(r, ensure_ascii=False) for r in rows).encode("utf-8"))
    path.with_suffix(".raw16").write_bytes(raw.tobytes())
    return path


def presses_in_effort(order, seconds_into_stretch=(40, 75, 110), lead_in_ms=20_000, block_ms=150_000):
    """Presses at the same moments of every "effort" stretch, far enough apart to give clean before/after pairs."""
    return [lead_in_ms + i * block_ms + s * 1000
            for i, asked in enumerate(order) if asked == "effort" for s in seconds_into_stretch]


def sha(path):
    p = Path(path)
    data = p.read_bytes()
    if p.suffix in (".json", ".jsonl"):
        data = data.replace(b"\r\n", b"\n")
    return hashlib.sha256(data).hexdigest()


def rewrite(path, change):
    rows = [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]
    rows = change(rows) or rows
    path.write_bytes("\n".join(json.dumps(r, ensure_ascii=False) for r in rows).encode("utf-8"))


def seconds_between(rows, first, last):
    return [r for r in rows if r["type"] == "eeg_window" and first <= r["elapsed_ms"] // 1000 <= last]


def make(folder, force=False):
    """Stage the full set first, so a collision on the last file leaves every target untouched."""
    folder = Path(folder)
    folder.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=folder) as work:
        _generate(Path(work))
        sources = sorted(Path(work).iterdir())
        if not force:
            for source in sources:
                target = folder / source.name
                if target.exists() or target.is_symlink():
                    raise SystemExit(f"already exists: {target}. Use --force to overwrite")
        for source in sources:
            with source.open("rb") as src, (folder / source.name).open("wb" if force else "xb") as dst:
                shutil.copyfileobj(src, dst)
        return [folder / p.name for p in sources if p.suffix == ".jsonl"]


def _generate(folder):
    """Every synthetic Research session, the same bytes each time (the generator is seeded)."""
    orders, press = ORDERS, presses_in_effort
    # Base test set: an effect in A and in B, and no effect in A.
    for i in range(4):
        make_research_session(folder, "a%d" % i, "A", orders[i], effect=0.3, seed=i, presses=press(orders[i]), gain=0.7 + 0.2 * i)
        make_research_session(folder, "b%d" % i, "B", orders[3 - i], effect=0.3, seed=20 + i, presses=press(orders[3 - i]), gain=1.3 - 0.15 * i)
        make_research_session(folder, "n%d" % i, "A", orders[i], effect=0.0, seed=40 + i, presses=press(orders[i]), gain=0.7 + 0.2 * i)
    # Sessions that do not count, and a session with presses in odd places.
    make_research_session(folder, "stopped", "A", orders[0], finish=False)
    make_research_session(folder, "poor", "A", orders[1], poor_from_s=500)
    make_research_session(folder, "noraw", "B", orders[2]).with_suffix(".raw16").unlink()
    trial = make_research_session(folder, "trial", "A", orders[0])
    rewrite(trial, lambda rows: rows[0]["data"]["research"].update(test_run=True))
    make_research_session(folder, "one", "A", orders[0], presses=[80_000, 245_000, 640_000, 650_000])

    # "holes": seconds with poor contact, with too few samples, missing, late samples that arrive
    # in the next second, and a head that turns past 180 degrees.
    def holes(rows):
        for r in seconds_between(rows, 100, 104):
            r["data"]["poor_signal"] = 200
        for r in seconds_between(rows, 300, 302):
            r["data"]["raw_count"] = 300
        for r in seconds_between(rows, 380, 380):
            r["data"]["raw_count"] = 300
            r["data"]["grind"] = 1
        for r in seconds_between(rows, 381, 381):
            r["data"]["raw_count"] = 724
            r["data"]["raw_offset_samples"] -= 212
        for r in seconds_between(rows, 450, 470):
            r["data"]["gravity"]["yaw_deg"] = (r["data"]["gravity"]["yaw_deg"] + 350.0 + 9.0 * (r["elapsed_ms"] // 1000 - 450)) % 360.0 - 180.0
            r["data"]["gravity"]["pitch_deg"] = -5.0 + 0.3 * (r["elapsed_ms"] // 1000 % 7)
            r["data"]["gravity"]["roll_deg"] = 6.0 - 0.7 * (r["elapsed_ms"] // 1000 % 5)
        for r in seconds_between(rows, 600, 640):
            r["data"]["summary_count"] = 0
        return [r for r in rows if not (r["type"] == "eeg_window" and r["elapsed_ms"] // 1000 in (200, 520, 521, 522))]
    rewrite(make_research_session(folder, "holes", "A", orders[1], effect=0.3, seed=61, presses=press(orders[1])), holes)

    # "nocue": the vibration of one stretch was not given. "gap": a hole in the timetable.
    # "exposure": live feedback was shown. "shifted": a stretch began late, inside the limit.
    def nocue(rows):
        rows.insert(len(rows) - 1, {"type": "cue", "elapsed_ms": 320_005, "data": {"index": 2, "condition": "effort", "dispatched": False, "reason": "no_vibrator"}})
        rows.insert(len(rows) - 1, {"type": "cue", "elapsed_ms": 470_005, "data": {"index": 3, "condition": "usual", "dispatched": True}})
    rewrite(make_research_session(folder, "nocue", "B", orders[1], effect=0.3, seed=62, presses=press(orders[1])), nocue)
    rewrite(make_research_session(folder, "gap", "A", orders[2], seed=63),
            lambda rows: rows.insert(len(rows) - 1, {"type": "research_timing_gap", "elapsed_ms": 500_000, "data": {"gap_ms": 21_000}}))
    rewrite(make_research_session(folder, "exposure", "A", orders[3], seed=64),
            lambda rows: rows.insert(len(rows) - 1, {"type": "feedback_exposure", "elapsed_ms": 400_000, "data": {"at_ms": 400_000}}))

    def shifted(rows):
        for r in rows:
            if r["type"] == "block" and r["data"]["index"] == 1:
                r["data"]["start_ms"] = r["data"]["planned_start_ms"] + 10_000
            if r["type"] == "block" and r["data"]["index"] == 4:
                del r["data"]["planned_end_ms"], r["data"]["start_ms"]
    rewrite(make_research_session(folder, "shifted", "B", orders[0], effect=0.3, seed=65, presses=[100_000, 104_000, 400_000, 700_000]), shifted)

    # Boundary cases: "edges", "late", "missing", "dim69", "dim70".
    def edges(rows):
        for r in seconds_between(rows, 496, 505):
            r["data"]["raw_count"] = 370
        for r in seconds_between(rows, 516, 525):
            r["data"]["raw_count"] = 430
    rewrite(make_research_session(folder, "edges", "A", orders[2], effect=0.3, seed=66, presses=[57_002, 356_500, 430_600]), edges)

    def late(rows):
        for r in rows:
            if r["type"] == "block" and r["data"]["index"] == 2:
                r["data"]["start_ms"] = r["data"]["planned_start_ms"] + 10_001
    rewrite(make_research_session(folder, "late", "A", orders[3], seed=67), late)
    rewrite(make_research_session(folder, "missing", "B", orders[0], seed=68),
            lambda rows: [r for r in rows if not (r["type"] == "block" and r["data"]["index"] == 3)])
    make_research_session(folder, "dim69", "A", orders[1], seed=69, poor_from_s=DIM)
    make_research_session(folder, "dim70", "A", orders[1], seed=70, poor_from_s=DIM + 1)

    # Replaced waveforms: "flat" (zero signal) and "slow" (7.5 Hz peak).
    flat = make_research_session(folder, "flat", "A", orders[3], seed=71, presses=press(orders[3])).with_suffix(".raw16")
    flat.write_bytes(bytes(flat.stat().st_size))
    slow = make_research_session(folder, "slow", "B", orders[3], seed=72).with_suffix(".raw16")
    n = slow.stat().st_size // 2
    wave = np.random.default_rng(72).normal(0.0, 40.0, n) + 90.0 * np.sin(2 * np.pi * 7.5 * np.arange(n) / 512.0)
    slow.write_bytes(np.round(wave).astype("<i2").tobytes())

    # "afterend", "f0".."f3" (4 stretches), "quick", "quicklate", "q20", "q20late".
    rewrite(make_research_session(folder, "afterend", "A", orders[0], seed=73),
            lambda rows: rows.append({"type": "link", "elapsed_ms": rows[-1]["elapsed_ms"] + 1, "data": {}}))
    for i, block in enumerate((145_000, 145_000, 55_000, 100_000)):
        at = [s for s in (40, 75, 110) if (s + 14) * 1000 <= block] or [30]
        make_research_session(folder, "f%d" % i, "A", orders[i][:4], effect=0.3, seed=80 + i, block_ms=block,
                              presses=press(orders[i][:4], at, block_ms=block), gain=0.8 + 0.15 * i)
    for name, delay, block in (("quick", 1_500, 4_000), ("quicklate", 1_501, 4_000), ("q20", 5_000, 20_000), ("q20late", 5_001, 20_000)):
        def begins_late(rows, delay=delay):
            for r in rows:
                if r["type"] == "block" and r["data"]["index"] == 1:
                    r["data"]["start_ms"] = r["data"]["planned_start_ms"] + delay
        rewrite(make_research_session(folder, name, "A", orders[0][:4], seed=75, lead_in_ms=2_000, block_ms=block), begins_late)

    # "fast" (13.5 Hz peak), "quickx" (unknown kind), "both1", "both2".
    fast = make_research_session(folder, "fast", "B", orders[2], seed=76).with_suffix(".raw16")
    n = fast.stat().st_size // 2
    wave = np.random.default_rng(76).normal(0.0, 40.0, n) + 90.0 * np.sin(2 * np.pi * 13.5 * np.arange(n) / 512.0)
    fast.write_bytes(np.round(wave).astype("<i2").tobytes())
    rewrite(make_research_session(folder, "quickx", "A", orders[0][:4], seed=77, lead_in_ms=2_000, block_ms=4_000),
            lambda rows: rows[0]["data"]["research"].update(kind="x"))
    make_research_session(folder, "both1", "A", orders[0], seed=78, finish=False).with_suffix(".raw16").unlink()
    rewrite(make_research_session(folder, "both2", "A", orders[1], seed=79, poor_from_s=500),
            lambda rows: rows.insert(len(rows) - 1, {"type": "feedback_exposure", "elapsed_ms": 400_000, "data": {"at_ms": 400_000}}))

    # "odd": combined edge cases across stretches, bucket durations, head posture, and window gates.
    def odd(rows):
        def second(sec):
            return next(r for r in rows if r["type"] == "eeg_window" and r["elapsed_ms"] == sec * 1000 + 7)
        for r in seconds_between(rows, 90, 94) + seconds_between(rows, 504, 504):
            r["data"]["poor_signal"] = 200
        second(201)["data"].update(duration_ms=2000, raw_count=1024, raw_offset_samples=199 * 512)
        second(232)["data"].update(duration_ms=3000, raw_count=1536, raw_offset_samples=229 * 512)
        pieces = []
        for k in range(10):
            piece = json.loads(json.dumps(second(356)))
            piece["elapsed_ms"] = 356_907 + k * 2160
            piece["data"].update(duration_ms=1900, raw_count=972, raw_offset_samples=355 * 512 + k * 972)
            pieces.append(piece)
        for r in seconds_between(rows, 426, 434)[2:]:
            del r["data"]["gravity"]
        for i, r in enumerate(seconds_between(rows, 496, 503)):
            r["data"]["gravity"]["motion"] = 1.73 if i else 0
        second(850)["data"]["raw_offset_samples"] = 919 * 512 + 100
        del second(300)["data"]["blinks"]
        for sec in (387, 388, 397, 407):
            second(sec)["data"]["poor_signal"] = 200
        for sec in (390, 400):
            second(sec)["data"].update(duration_ms=600, raw_count=307)
        for r in seconds_between(rows, 866, 874):
            r["data"]["raw_count"] = 422
        for r in seconds_between(rows, 886, 894):
            r["data"]["raw_count"] = 421
        for r in rows:
            if r["type"] == "block" and r["data"].get("index") == 1:
                r["data"]["start_ms"] = 170_250
            if r["type"] == "block" and r["data"].get("index") == 2:
                del r["data"]["index"]
        gone = {200, 230, 231} | set(range(356, 378))
        kept = [r for r in rows if not (r["type"] == "eeg_window" and r["elapsed_ms"] // 1000 in gone)]
        return sorted(kept[:-1] + pieces, key=lambda r: r["elapsed_ms"]) + kept[-1:]
    path = make_research_session(folder, "odd", "A", orders[0], effect=0.3, seed=74,
                                 presses=[5_000, 100_000, 157_000, 530_000, 580_000, 593_000, 680_000, 700_000])
    rewrite(path, odd)
    wave = np.frombuffer(path.with_suffix(".raw16").read_bytes(), dtype="<i2").copy()
    i = np.arange(11 * 512)
    wave[654 * 512: 665 * 512] = np.round(3000.0 * np.sin(2 * np.pi * 2.0 * i / 512.0))
    wave[804 * 512: 815 * 512] = (i % 16 == 0).astype("<i2") - (i % 16 == 8).astype("<i2")
    path.with_suffix(".raw16").write_bytes(wave.tobytes())


def dump(value):
    return (json.dumps(value, ensure_ascii=False, indent=1, sort_keys=True) + "\n").encode("utf-8")


def run(folder, out):
    """Writes the core's table of every session and pc/research.py's verdicts into out."""
    out = Path(out)
    out.mkdir(parents=True, exist_ok=True)
    by_name = {t["name"]: t for t in pc_research.tables([folder])}
    for stem in sorted(by_name):
        (out / (stem + ".json")).write_bytes(dump(by_name[stem]))
    for name, (names, relabellings) in VERDICTS.items():
        report = pc_research.analyze_research([pc_research.session(by_name[n]) for n in names], n_perm=relabellings)
        verdict = {"sessions": names, "relabellings": relabellings, "report": report, "text": pc_research.research_text(report)}
        (out / ("verdict-" + name + ".json")).write_bytes(dump(verdict))


def replace_bytes(target, data):
    """Publish a complete file on the same filesystem, without claiming a fixed temporary name."""
    temp = tempfile.NamedTemporaryFile(dir=target.parent, suffix=".tmp", delete=False)
    try:
        with temp:
            temp.write(data)
        os.replace(temp.name, target)
    finally:
        Path(temp.name).unlink(missing_ok=True)


def write(force=False):
    if MANIFEST.exists() and not force:
        sys.exit("already frozen; pass --write --force to overwrite")
    previous = set()
    if MANIFEST.exists():
        for line in MANIFEST.read_text(encoding="utf-8").splitlines():
            fields = line.split(None, 1)
            if len(fields) == 2 and len(fields[0]) == 64:
                previous.add(fields[1].strip())

    with tempfile.TemporaryDirectory(prefix="fw2-freeze-") as work:
        stage_s, stage_e = Path(work) / "sessions", Path(work) / "expected"
        logs = make(stage_s)
        run(stage_s, stage_e)
        required = {p.stem + ".json" for p in logs} | {"verdict-" + name + ".json" for name in VERDICTS}
        if not logs or {p.name for p in stage_e.glob("*.json")} != required:
            raise RuntimeError("incomplete Research results")

        staged = {SESSIONS / p.name: p for p in sorted(stage_s.iterdir())}
        staged.update({EXPECTED / p.name: p for p in sorted(stage_e.glob("*.json"))})
        lines = ["# Reference results for Research. Written by reference/research.py --write.",
                 "numpy  " + np.__version__, "python  " + sys.version.split()[0]]
        for target, source in staged.items():
            lines.append("%s  %s" % (sha(source), target.relative_to(PROJECT).as_posix()))

        for folder in (SESSIONS, EXPECTED):
            folder.mkdir(parents=True, exist_ok=True)
        for target, source in staged.items():
            replace_bytes(target, source.read_bytes())
        # Match direct children only. Never follow a path supplied by an old manifest.
        for folder in (SESSIONS, EXPECTED):
            for target in folder.iterdir():
                if target not in staged and target.relative_to(PROJECT).as_posix() in previous and target.is_file():
                    target.unlink()
        replace_bytes(MANIFEST, ("\n".join(lines) + "\n").encode("utf-8"))
    print("frozen: %d sessions, %d verdicts" % (len(logs), len(VERDICTS)))


def check():
    if not MANIFEST.exists():
        sys.exit("not frozen yet")
    frozen, problems = {}, []
    for line in MANIFEST.read_text(encoding="utf-8").splitlines():
        if line.startswith("#") or not line.strip():
            continue
        digest, name = line.split(None, 1)
        if digest in ("numpy", "python"):
            now = np.__version__ if digest == "numpy" else sys.version.split()[0]
            if now != name.strip():
                print("note: %s is %s, the reference was frozen with %s" % (digest, now, name.strip()))
        elif digest != "old-analysis":
            frozen[name.strip()] = digest
    work = Path(tempfile.mkdtemp(prefix="fw2-research-"))
    try:
        SESSIONS.mkdir(parents=True, exist_ok=True)
        (work / "sessions").mkdir()
        make(work / "sessions")
        for p in sorted((work / "sessions").iterdir()):
            name = "recordings/research/" + p.name
            if frozen.get(name) != sha(p):
                problems.append("the generator now makes a different file: " + p.name)
            elif not (SESSIONS / p.name).is_file():
                shutil.copy2(p, SESSIONS / p.name)
                print("put back: " + name)
        for name, digest in frozen.items():
            if not (PROJECT / name).is_file():
                problems.append("missing: " + name)
            elif sha(PROJECT / name) != digest:
                problems.append("changed since the freeze: " + name)
        run(work / "sessions", work / "out")
        expected = sorted(EXPECTED.glob("*.json"))
        same = sum(1 for p in expected
                   if (work / "out" / p.name).is_file() and (work / "out" / p.name).read_bytes() == p.read_bytes().replace(b"\r\n", b"\n"))
        problems += ["the analysis now gives a different result: " + p.name for p in expected
                     if not (work / "out" / p.name).is_file() or (work / "out" / p.name).read_bytes() != p.read_bytes().replace(b"\r\n", b"\n")]
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print("%d of %d frozen Research results reproduced byte for byte" % (same, len(expected)))
    for line in problems:
        print("PROBLEM " + line)
    print("PASS" if not problems else "FAIL")
    return 0 if not problems else 1


def main():
    ap = argparse.ArgumentParser(description="Standalone synthetic Research sessions and frozen v2.1 verdicts.")
    ap.add_argument("--make", metavar="DIR", help="generate the synthetic Research sessions into DIR")
    ap.add_argument("--write", action="store_true", help="regenerate recordings/research/, expected-research/ and RESEARCH.sha256")
    ap.add_argument("--force", action="store_true", help="allow overwriting generated session files with --make or the freeze with --write")
    args = ap.parse_args()
    if args.make:
        paths = make(args.make, force=args.force)
        print("made: %d sessions in %s" % (len(paths), args.make))
    elif args.write:
        write(force=args.force)
    else:
        sys.exit(check())


if __name__ == "__main__":
    main()
