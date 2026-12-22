"""The suites "pull", "page" and "research": the PC tools, run on stand-in folders, on the 16 real
recordings and on the synthetic Research sessions.

  python tests/pc_suite.py [pull] [page] [research]     (tests/run.py runs them beside the other suites)
  py -3.12 tests/pc_suite.py research-full              the verdict with 1,000 relabellings, about two minutes
"""
import errno
from unittest.mock import patch
import hashlib
import html
import importlib.util
import json
import math
import os
import shutil
import struct
import subprocess
import sys
import tempfile
import time
from concurrent.futures import ThreadPoolExecutor
from html.parser import HTMLParser
from pathlib import Path
from statistics import median

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "pc"))
import page  # noqa: E402
import pull  # noqa: E402

OLD = ROOT / "recordings" / "old-app"
checks = failures = 0


def check(ok, what):
    global checks, failures
    checks += 1
    if not ok:
        failures += 1
        print("  FAIL " + what)


def snapshot(*folders):
    """Every file under the folders: its bytes and the moment it was last written."""
    found = {}
    for folder in folders:
        for p in sorted(Path(folder).rglob("*")):
            if p.is_file():
                found[str(p)] = (hashlib.sha256(p.read_bytes()).hexdigest(), p.stat().st_mtime_ns)
    return found


def files(folder):
    """The names in a PC folder, without the pull's own lock file."""
    return sorted(p.name for p in Path(folder).iterdir() if p.name != pull.LOCK)


def run_pull(phone, pc, data, *more):
    r = subprocess.run([sys.executable, str(ROOT / "pc" / "pull.py"), str(phone), "--to", str(pc), "--data", str(data), *more],
                       capture_output=True, text=True)
    return r.returncode, r.stdout + r.stderr


def companion_backups(tmp):
    phone, pc = tmp / "extra-phone", tmp / "extra-pc"
    phone.mkdir()
    (phone / "s.jsonl").write_bytes(b'{"type":"end","elapsed_ms":5,"data":{}}\n')
    (phone / "open.jsonl").write_bytes(b'{"type":"start","elapsed_ms":0,"data":{}}\n')
    (phone / "open.review.json").write_bytes(b'{}')
    originals = {"s.review.json": b'{"comment":"first"}', "s.analysis.json": b'{"ai":1}',
                 "s.local_report.json": b'{"offline":2}'}
    for name, data in originals.items():
        (phone / name).write_bytes(data)
    code, out = run_pull(phone, pc, tmp, "--no-page")
    check(code == 0 and files(pc) == sorted(["s.jsonl", *originals])
          and all(pull.sha256(pc / name) == hashlib.sha256(data).hexdigest() for name, data in originals.items()),
          "all three companions of the closed recording match their phone hashes")
    class NoCopy(pull.Folder):
        def copy(self, name, target):
            raise AssertionError("already backed up: " + name)
    before = snapshot(pc)
    counts = pull.pull(NoCopy(phone), pc, lambda line: None)
    check(counts["same"] == 1 and counts["refused"] == 0 and snapshot(pc) == before,
          "pulling unchanged companions again leaves every copy untouched")

    edited = b'{"comment":"edited"}'
    (phone / "s.review.json").write_bytes(edited)
    version = pc / ("s.%s.review.json" % hashlib.sha256(edited).hexdigest()[:8])
    code, out = run_pull(phone, pc, tmp, "--no-page")
    check(code == 0 and "extra   " + version.name in out and version.read_bytes() == edited
          and (pc / "s.review.json").read_bytes() == originals["s.review.json"],
          "an edited review gets its hash suffix beside the original")
    before = snapshot(pc)
    counts = pull.pull(NoCopy(phone), pc, lambda line: None)
    check(counts["refused"] == 0 and snapshot(pc) == before,
          "a previously backed-up revision is also skipped")
    version.write_bytes(b"occupied")
    code, out = run_pull(phone, pc, tmp, "--no-page")
    check(code == 1 and "REFUSED s.review.json:" in out and version.read_bytes() == b"occupied"
          and not list(pc.glob("*.part")), "a different file at the hash-suffixed name is preserved and reported")

    class DamagedReview(pull.Folder):
        def copy(self, name, target):
            super().copy(name, target)
            if name == "s.review.json":
                target.write_bytes(b"damaged in transit")
    other = tmp / "extra-damaged"
    said = []
    counts = pull.pull(DamagedReview(phone), other, said.append)
    check(counts["taken"] == 1 and counts["refused"] == 1 and any("does not match" in line for line in said)
          and files(other) == ["s.analysis.json", "s.jsonl", "s.local_report.json"],
          "a bad companion checksum refuses only that copy and leaves no part file")
    (other / "s.review.json").mkdir()
    code, out = run_pull(phone, other, tmp, "--no-page")
    check(code == 1 and "REFUSED s.review.json:" in out and "1 refused" in out,
          "a companion I/O failure reaches the pull's exit status")


def make_synthetic_recording(folder, stem, uuid=None, category="sitting", seconds=20, hz=10.0, close=True, with_raw=True):
    """Creates a deterministic schema-2 synthetic recording with no external dependencies."""
    folder = Path(folder)
    folder.mkdir(parents=True, exist_ok=True)
    one_sec = [int(round(45.0 * math.sin(2.0 * math.pi * hz * i / 512.0) + 12.0 * math.sin(2.0 * math.pi * 6.0 * i / 512.0)))
               for i in range(512)]
    raw_bytes = struct.pack("<512h", *one_sec) * seconds
    start = {
        "schema": 2, "wall_unix_ms": 1795860000000, "title": stem, "category": category,
        "eyes": "closed", "posture": "sitting", "has_raw16": True, "raw_sample_rate_nominal": 512,
    }
    if uuid is not None:
        start["session_uuid"] = uuid
    rows = [{"type": "start", "elapsed_ms": 0, "data": start}]
    for sec in range(seconds):
        rows.append({
            "type": "eeg_window", "elapsed_ms": (sec + 1) * 1000,
            "data": {
                "duration_ms": 1000, "subscribed": True, "poor_signal": 0, "raw_count": 512,
                "raw_offset_samples": sec * 512, "summary_count": 1, "blinks": 0, "emg_proxy": 12.0,
                "attention": 55, "meditation": 65,
                "gravity": {"motion": 0.5, "pitch_deg": 0.0, "yaw_deg": 0.0, "roll_deg": 0.0},
            },
        })
    if close:
        rows.append({
            "type": "end", "elapsed_ms": seconds * 1000,
            "data": {
                "reason": "participant", "raw_samples_received": seconds * 512,
                "raw_samples_persisted": seconds * 512, "raw_samples_total": seconds * 512,
                "raw_file_bytes": len(raw_bytes), "raw_complete": True, "partial": False,
            },
        })
    jsonl = folder / (stem + ".jsonl")
    jsonl.write_text("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in rows), encoding="utf-8")
    if with_raw:
        (folder / (stem + ".raw16")).write_bytes(raw_bytes)
    return jsonl


def synthetic_pull_checks(tmp):
    phone, pc, data = tmp / "syn-phone", tmp / "syn-pc", tmp / "syn-data"
    make_synthetic_recording(phone, "20270101-100000-closed", uuid="syn-1", seconds=20)
    open_rec = make_synthetic_recording(phone, "20270101-110000-open", uuid="syn-2", seconds=20, close=False)
    code, out = run_pull(phone, pc, data)
    check(code == 0 and "1 taken, 0 already here, 1 not closed yet, 0 refused" in out
          and files(pc) == ["20270101-100000-closed.jsonl", "20270101-100000-closed.raw16"],
          "synthetic pull takes closed recording and skips open one")
    # Corrupt waveform during transfer leaves nothing behind.
    class CorruptWave(pull.Folder):
        def copy(self, name, target):
            buf = bytearray((self.path / name).read_bytes())
            if name.endswith(".raw16"):
                buf[0] ^= 0xff
            Path(target).write_bytes(bytes(buf))
    said = []
    counts = pull.pull(CorruptWave(phone), tmp / "syn-corrupt", said.append)
    check(counts["taken"] == 0 and counts["refused"] == 1 and files(tmp / "syn-corrupt") == []
          and any("does not match" in line for line in said),
          "synthetic corrupt waveform transfer is refused cleanly")
    # Closing the open recording lets a subsequent pull resume and take it.
    make_synthetic_recording(phone, open_rec.stem, uuid="syn-2", seconds=20, close=True)
    code, out = run_pull(phone, pc, data)
    check(code == 0 and "1 taken, 1 already here, 0 not closed yet, 0 refused" in out
          and len(files(pc)) == 4 and 'data-rec="20270101-110000-open"' in (data / "recordings.html").read_text(encoding="utf-8"),
          "synthetic open recording is pulled and rendered once closed")


def storage_checks(tmp):
    class Unsafe:
        def names(self):
            return ["sub/file.jsonl", "sub\\file.jsonl", "a..b.jsonl", "../file.jsonl"]
        def tail(self, name):
            touched.append(name)
            return b""
    touched = []
    counts = pull.pull(Unsafe(), tmp / "unsafe", lambda line: None)
    check(counts["refused"] == 4 and not touched, "untrusted names refused before any access")
    phone, target = tmp / "declared", tmp / "verified"
    make_synthetic_recording(phone, "missing", with_raw=False)
    make_synthetic_recording(phone, "truncated").with_suffix(".raw16").write_bytes(b"xx")
    make_synthetic_recording(phone, "exact")
    for stem, data in (("empty", {"raw_complete": True, "raw_file_bytes": 0}),
                       ("old", {"raw_file_bytes": 10}), ("partial", {"raw_complete": False, "raw_file_bytes": 12})):
        (phone / (stem + ".jsonl")).write_text(json.dumps({"type": "end", "elapsed_ms": 1, "data": data}), encoding="utf-8")
    counts = pull.pull(pull.Folder(phone), target, lambda line: None)
    check(counts["taken"] == 4 and counts["refused"] == 2 and files(target) ==
          ["empty.jsonl", "exact.jsonl", "exact.raw16", "old.jsonl", "partial.jsonl"],
          "declared complete nonempty waveforms must be present at their exact size")
    for case, declaration, byte_count, valid in (
        ("short", {"raw_file_bytes": 1024}, 2, False),
        ("unexpected", {"raw_file_bytes": 0}, 2, False),
        ("negative", {"raw_file_bytes": -1}, None, False),
        ("samples-only", {"raw_samples_persisted": 512}, None, False),
        ("legacy-missing", {"raw_samples_total": 512}, None, False),
        ("legacy-match", {"raw_samples_total": 512}, 1024, True),
        ("legacy-size-conflict", {"raw_file_bytes": 2, "raw_samples_total": 2}, 2, False),
        ("sample-conflict", {"raw_samples_persisted": 1, "raw_samples_total": 2}, 2, False),
        ("odd", {"raw_file_bytes": 3}, 3, False),
        ("boolean-total", {"raw_samples_total": True}, 2, False),
        ("negative-total", {"raw_samples_total": -1}, None, False),
        ("null-total", {"raw_samples_total": None, "raw_file_bytes": 2}, 2, False),
        ("no-declaration", {}, None, False),
        ("conflict", {"raw_file_bytes": 1024, "raw_samples_persisted": 1024}, 1024, False),
        ("boolean", {"raw_file_bytes": True}, 2, False),
        ("fraction", {"raw_samples_persisted": 1.0}, 2, False),
        ("string", {"raw_samples_persisted": "1"}, 2, False),
        ("negative-samples", {"raw_samples_persisted": -1}, None, False),
        ("zero", {"raw_file_bytes": 0}, None, True),
        ("samples-match", {"raw_samples_persisted": 512}, 1024, True),
    ):
        src, dst = tmp / ("phone-" + case), tmp / ("pc-" + case)
        src.mkdir()
        end = {"type": "end", "elapsed_ms": 1, "data": dict(declaration, raw_complete=True)}
        (src / "s.jsonl").write_text(json.dumps(end), encoding="utf-8")
        if byte_count is not None:
            (src / "s.raw16").write_bytes(bytes(byte_count))
        counts = pull.pull(pull.Folder(src), dst, lambda line: None)
        check(counts["taken" if valid else "refused"] == 1 and files(dst) == (files(src) if valid else []),
              "complete waveform declaration and cleanup: " + case)
    for code in (errno.EPERM, errno.EOPNOTSUPP, errno.EXDEV):
        part, dest = tmp / "part", tmp / ("fallback-%d" % code)
        part.write_bytes(b"abc")
        os.utime(part, (1767268800, 1767268800))
        with patch.object(pull.os, "name", "posix"), patch.object(pull.os, "link", side_effect=OSError(code, "no links")):
            try:
                pull.place(part, dest)
            except OSError:
                check(False, "exclusive copy on unsupported hard links %d" % code)
                continue
            check(dest.read_bytes() == b"abc" and dest.stat().st_mtime == 1767268800, "fallback keeps content and date")
            part.write_bytes(b"changed")
            try:
                pull.place(part, dest)
                check(False, "fallback overwrote a destination")
            except FileExistsError:
                check(dest.read_bytes() == b"abc", "fallback never overwrites")


def pull_suite(tmp):
    storage_checks(tmp)
    companion_backups(tmp)
    synthetic_pull_checks(tmp)
    real_files = sorted(OLD.glob("*.jsonl")) if OLD.is_dir() else []
    if len(real_files) >= 4:
        src_dir = OLD
        short = sorted((p.stem for p in real_files), key=lambda s: (OLD / (s + ".raw16")).stat().st_size)[:4]
    else:
        src_dir = tmp / "standin-src"
        short = ["src-%d" % (i + 1) for i in range(4)]
        for i, stem in enumerate(short):
            make_synthetic_recording(src_dir, stem, uuid="uuid-" + stem, seconds=20 + 10 * i)
    phone, pc, data = tmp / "phone", tmp / "pc", tmp / "data"
    phone.mkdir()
    # Four short recordings under new names, as if the new app had made them.
    stems = ["2027010%d-120000-standin" % (i + 1) for i in range(4)]
    for stem, real in zip(stems, short):
        for ext in (".jsonl", ".raw16"):
            shutil.copyfile(src_dir / (real + ext), phone / (stem + ext))
    # The fourth is still being recorded: its end record is not written yet.
    running = stems[3]
    lines = (phone / (running + ".jsonl")).read_bytes().splitlines(keepends=True)
    (phone / (running + ".jsonl")).write_bytes(b"".join(lines[:-1]))
    closed = stems[:3]
    for p in phone.iterdir():
        os.utime(p, (1767268800, 1767268800))   # an old date: 1 Jan 2026
    before = snapshot(phone)

    code, out = run_pull(phone, pc, data)
    check(code == 0 and "3 taken, 0 already here, 1 not closed yet, 0 refused" in out, "the first pull takes the 3 closed recordings: " + (" | ".join(line for line in out.splitlines() if "REFUSED" in line or "taken" in line or "Error" in line) or out.strip()[-300:])[:400])
    check(files(pc) == sorted(s + e for s in closed for e in (".jsonl", ".raw16")),
          "the PC has exactly their files, and no part of the open one")
    check(all((pc / (s + e)).read_bytes() == (phone / (s + e)).read_bytes() for s in closed for e in (".jsonl", ".raw16")),
          "every copy equals the phone's file")
    check(snapshot(phone) == before, "the phone's folder is only read")
    check(all(int((pc / (s + e)).stat().st_mtime) == 1767268800 for s in closed for e in (".jsonl", ".raw16")), "a copy keeps the phone file's date")
    text = (data / "recordings.html").read_text(encoding="utf-8")
    check(all('data-rec="%s"' % s in text for s in closed) and 'data-rec="%s"' % running not in text, "the page shows the pulled recordings")

    state = snapshot(pc, data)
    code, out = run_pull(phone, pc, data)
    check(code == 0 and "0 taken, 3 already here" in out, "a second pull takes nothing")
    check(snapshot(pc, data) == state, "a second pull changes no file: recordings, summaries and page")

    for ext in (".jsonl", ".raw16"):
        (phone / (closed[0] + ext)).unlink()
    code, out = run_pull(phone, pc, data)
    check(code == 0 and snapshot(pc, data) == state, "a recording deleted on the phone stays on the PC")

    # The phone's file and the PC's file with the same name differ.
    target = phone / (closed[1] + ".jsonl")
    original = target.read_bytes()
    target.write_bytes(original + b'{"type":"end","elapsed_ms":1,"data":{}}\n')
    code, out = run_pull(phone, pc, data, "--no-page")
    check(code == 1 and "REFUSED " + closed[1] + ".jsonl" in out, "a file that differs from the PC's copy is refused and reported")
    check(snapshot(pc, data) == state, "and the PC's copy is not overwritten")
    target.write_bytes(original)

    # The waveform's copy arrives damaged: nothing of the recording is kept, not even its .jsonl.
    class Damaging(pull.Folder):
        def copy(self, name, target):
            data = bytearray((self.path / name).read_bytes())
            if name.endswith(".raw16"):
                data[len(data) // 2] ^= 1
            Path(target).write_bytes(bytes(data))
    said = []
    counts = pull.pull(Damaging(phone), tmp / "pc-damaged", said.append)
    check(counts["refused"] == 2 and counts["taken"] == 0 and any("does not match" in line for line in said),
          "a copy whose SHA-256 differs from the phone's is refused and reported")
    check(files(tmp / "pc-damaged") == [], "and nothing of that recording is left on the PC")

    # The copy stops half way.
    class Stopping(pull.Folder):
        def copy(self, name, target):
            Path(target).write_bytes((self.path / name).read_bytes()[:1000])
            raise OSError("the cable was pulled")
    said = []
    counts = pull.pull(Stopping(phone), tmp / "pc-stopped", said.append)
    check(counts["refused"] == 2 and files(tmp / "pc-stopped") == [] and any("the cable was pulled" in line for line in said),
          "a copy that stops half way is reported and leaves no file")

    # A file with the same name appears on the PC while the copy is running.
    class Racing(pull.Folder):
        def copy(self, name, target):
            super().copy(name, target)
            (Path(target).parent / name).write_bytes(b"someone else's file")
    counts = pull.pull(Racing(phone), tmp / "pc-raced", lambda line: None)
    check(counts["taken"] == 0 and counts["refused"] == 2 and all((tmp / "pc-raced" / n).read_bytes() == b"someone else's file" for n in files(tmp / "pc-raced")),
          "a file that appears during the copy is not replaced")

    # The PC has another recording under the same name, without a waveform: nothing is put beside it.
    foreign = tmp / "pc-foreign"
    foreign.mkdir()
    (foreign / (closed[1] + ".jsonl")).write_bytes(b'{"type":"end","elapsed_ms":1,"data":{}}\n')
    counts = pull.pull(pull.Folder(phone), foreign, lambda line: None)
    check(counts["refused"] == 1 and not (foreign / (closed[1] + ".raw16")).exists(), "no waveform is placed beside a foreign recording of the same name")

    # The recording ends: now it is taken.
    (phone / (running + ".jsonl")).write_bytes(b"".join(lines))
    code, out = run_pull(phone, pc, data, "--no-page")
    check(code == 0 and "1 taken" in out and (pc / (running + ".jsonl")).read_bytes() == b"".join(lines)
          and (pc / (running + ".raw16")).is_file(), "the open recording is taken once it is closed")
    check(not list(pc.glob("*.part")), "no half copy is left behind")

    end = b'{"type":"end","elapsed_ms":5,"data":{}}'
    check(pull.closed(end) and pull.closed(end + b'\r\n\n ') and pull.closed(end + b'\n\x00\x00') and pull.closed(end + b'trailing')
          and not pull.closed(end + b'\n{"type":"eeg_window","da') and not pull.closed(b""),
          "closed means: the last line with text is a whole end record")
    check(not pull.closed(b'{"type":"end"}') and not pull.closed(b'{"type":"end","data":{}}')
          and not pull.closed(b'{"type":"end","elapsed_ms":5}') and not pull.closed(b'{"type":"end","elapsed_ms":5,"data":[]}')
          and not pull.closed(b'{"type":"end","elapsed_ms":NaN,"data":{}}') and not pull.closed(b'{"type":"end","elapsed_ms":-Infinity,"data":{}}')
          and not pull.closed(b'{"type":"end","elapsed_ms":1e999,"data":{}}') and pull.closed(b'{"type":"end","elapsed_ms":1.5e3,"data":{}}')
          and not pull.closed(b'{"type":"end","elapsed_ms":1' + b"0" * 309 + b',"data":{}}'),
          "an end record without its time or its data does not close a recording, as in the core")
    # A long last line whose end looks like an end record: the tail is read in whole lines only.
    (tmp / "long.jsonl").write_bytes(b'{"type":"note","elapsed_ms":1,"data":{"inner":' + end)
    (tmp / "lines.jsonl").write_bytes(b'{"type":"note","elapsed_ms":1,"data":{}}\n' + end + b"\n")
    check(not pull.closed(pull.Folder(tmp).tail("long.jsonl", len(end))) and pull.closed(pull.Folder(tmp).tail("lines.jsonl", len(end) + 5))
          and pull.closed(pull.Folder(tmp).tail("lines.jsonl", len(end) + 1)) and pull.closed(pull.Folder(tmp).tail("lines.jsonl")), "a piece of a longer line at the start of the tail is not read as a record")

    # The .jsonl's copy arrives damaged, after its waveform's copy was good: the waveform does not stay behind.
    class DamagingRecord(pull.Folder):
        def copy(self, name, target):
            data = bytearray((self.path / name).read_bytes())
            if name.endswith(".jsonl"):
                data[len(data) // 2] ^= 1
            Path(target).write_bytes(bytes(data))
    counts = pull.pull(DamagingRecord(phone), tmp / "pc-half", lambda line: None)
    check(counts["refused"] == 3 and counts["taken"] == 0 and files(tmp / "pc-half") == [],
          "a recording whose .jsonl copy is refused leaves no waveform on the PC")

    # Someone else's .jsonl appears after both copies were checked: the waveform placed a moment before is removed again.
    class RacingRecord(pull.Folder):
        def copy(self, name, target):
            super().copy(name, target)
            if name.endswith(".jsonl"):
                (Path(target).parent / name).write_bytes(b"someone else's file")
    said = []
    counts = pull.pull(RacingRecord(phone), tmp / "pc-raced-late", said.append)
    left = files(tmp / "pc-raced-late")
    check(counts["refused"] == 3 and left == sorted(s + ".jsonl" for s in stems[1:]) and any("removed again" in line for line in said),
          "a waveform is not left beside someone else's recording of the same name: " + str(left))

    # A waveform alone on the PC, and the phone's recording of that name has none: it is not given to that recording.
    class NoWave(pull.Folder):
        def exists(self, name):
            return not name.endswith(".raw16") and super().exists(name)
    orphan = tmp / "pc-orphan"
    orphan.mkdir()
    (orphan / (closed[1] + ".raw16")).write_bytes(b"\x01\x02\x03\x04")
    said = []
    # Use headset-free ends here. A declared positive byte count is tested separately.
    free = tmp / "free"
    free.mkdir()
    for stem in stems[1:]:
        (free / (stem + ".jsonl")).write_bytes(end)
    counts = pull.pull(NoWave(free), orphan, said.append)
    check(counts["refused"] == 1 and counts["taken"] == 2 and not (orphan / (closed[1] + ".jsonl")).exists()
          and any("the phone has none" in line for line in said), "a recording without a waveform is not placed beside a waveform that is not its own")

    # The waveform came to the phone's folder after the listing was read: it is taken all the same.
    class Late(pull.Folder):
        def names(self):
            return [n for n in super().names() if not n.endswith(".raw16")]
    counts = pull.pull(Late(phone), tmp / "pc-late", lambda line: None)
    check(counts["taken"] == 3 and all((tmp / "pc-late" / (s + ".raw16")).is_file() for s in stems[1:]),
          "a waveform that is not in the listing is looked for and taken")

    # The phone puts a new, open file under the name after the pull read the end of the closed one.
    class Swapped(pull.Folder):
        OPEN = b'{"type":"start","elapsed_ms":0,"data":{}}\n'

        def copy(self, name, target):
            if name.endswith(".jsonl"):
                Path(target).write_bytes(self.OPEN)
            else:
                super().copy(name, target)

        def sha256(self, name):
            return hashlib.sha256(self.OPEN).hexdigest() if name.endswith(".jsonl") else super().sha256(name)
    said = []
    counts = pull.pull(Swapped(phone), tmp / "pc-swapped", said.append)
    check(counts["refused"] == 3 and files(tmp / "pc-swapped") == [] and any("has no end record" in line for line in said),
          "a copy that is itself not closed gets no final name, whatever the phone's file said a moment before")

    # The phone's files are read-only. A copy does not carry that over, so a refused copy can still be removed.
    class Mismatch(pull.Folder):
        def sha256(self, name):
            return "0" * 64 if name.endswith(".raw16") else super().sha256(name)
    for p in phone.iterdir():
        os.chmod(p, 0o444)
    said = []
    counts = pull.pull(RacingRecord(phone), tmp / "pc-readonly", said.append)
    counts2 = pull.pull(Mismatch(phone), tmp / "pc-readonly-2", said.append)
    for p in phone.iterdir():
        os.chmod(p, 0o666)
    check(counts["refused"] == 3 and files(tmp / "pc-readonly") == sorted(s + ".jsonl" for s in stems[1:])
          and counts2["refused"] == 3 and files(tmp / "pc-readonly-2") == [] and not any("could not be removed" in line for line in said),
          "copies of read-only phone files are removed like any other when their recording is refused")

    # Something on the PC that cannot be read stands under a recording's name: that recording is refused, the others are taken.
    blocked = tmp / "pc-blocked"
    (blocked / (closed[1] + ".jsonl")).mkdir(parents=True)
    said = []
    counts = pull.pull(pull.Folder(phone), blocked, said.append)
    check(counts["refused"] == 1 and counts["taken"] == 2 and not (blocked / (closed[1] + ".raw16")).exists()
          and any(line.startswith("REFUSED " + closed[1]) for line in said), "a name the pull cannot read is refused and does not stop the other recordings")

    # One pull at a time: while another holds the folder, a pull copies nothing and says so.
    state = snapshot(pc)
    held = pull.only_one(pc)
    said = []
    counts = pull.pull(pull.Folder(phone), tmp / "pc", said.append)
    code, out = run_pull(phone, pc, tmp / "data-second")
    held.close()
    check(held is not None and counts is None and any("another pull" in line for line in said) and snapshot(pc) == state
          and code == 1 and "another pull" in out and not (tmp / "data-second").exists(),
          "a second pull at the same time is refused, and it makes no page either: " + out.strip()[-80:])

    # The PC's own copy of a waveform went bad: the pull says so and leaves it, and does not call it "already here".
    rotten = tmp / "pc-rotten"
    shutil.copytree(pc, rotten)
    bad = bytearray((rotten / (closed[1] + ".raw16")).read_bytes())
    bad[len(bad) // 2] ^= 1
    (rotten / (closed[1] + ".raw16")).write_bytes(bytes(bad))
    said = []
    counts = pull.pull(pull.Folder(phone), rotten, said.append)
    check(counts["refused"] == 1 and counts["same"] == 2 and (rotten / (closed[1] + ".raw16")).read_bytes() == bytes(bad)
          and any(line.startswith("REFUSED " + closed[1] + ".raw16") for line in said), "a PC waveform that no longer equals the phone's is reported")
    check(pull.pull(pull.Folder(phone), pc, lambda line: None) == {"taken": 0, "same": 3, "open": 0, "refused": 0}, "and the next one runs as usual")

    # The phone itself over USB, with a stand-in for adb: one closed recording, whose name the phone's shell must not split, and one open.
    usb = tmp / "usb-phone"
    usb.mkdir()
    for stem, real in (("20270105-120000-o'neil x", short[0]), ("20270106-120000-open", short[1])):
        for ext in (".jsonl", ".raw16"):
            shutil.copyfile(src_dir / (real + ext), usb / (stem + ext))
    lines = (usb / "20270106-120000-open.jsonl").read_bytes().splitlines(keepends=True)
    (usb / "20270106-120000-open.jsonl").write_bytes(b"".join(lines[:-1]))
    (usb / "20270107-120000-no wave.jsonl").write_bytes(end)  # headset-free, no declared waveform
    for p in usb.iterdir():
        os.utime(p, (1767268800, 1767268800))
    before = snapshot(usb)

    def adb(mode, folder=usb):
        return [sys.executable, str(ROOT / "tests" / "adb_standin.py"), str(folder), mode]

    def content(folder):
        return {n: ((folder / n).read_bytes(), int((folder / n).stat().st_mtime)) for n in files(folder)}
    said, said_folder = [], []
    counts = pull.pull(pull.Phone("/phone", adb("ok")), tmp / "pc-usb", said.append)
    check(counts == pull.pull(pull.Folder(usb), tmp / "pc-folder", said_folder.append) and counts["taken"] == 2 and counts["open"] == 1
          and said == said_folder and content(tmp / "pc-usb") == content(tmp / "pc-folder") and len(files(tmp / "pc-usb")) == 3 and snapshot(usb) == before,
          "over USB the pull gives what it gives from a folder: the same files, dates and messages: " + str(counts))
    # The end of a long file: both sources give whole lines only, the same ones.
    name = "20270105-120000-o'neil x.jsonl"
    last = (usb / name).read_bytes().splitlines(keepends=True)[-2:]
    for count, wanted in ((len(b"".join(last)), b"".join(last)), (len(b"".join(last)) + 10, b"".join(last)), (len(last[1]) - 1, b""),
                          (1 << 20, (usb / name).read_bytes())):
        check(pull.Phone("/phone", adb("ok")).tail(name, count) == wanted == pull.Folder(usb).tail(name, count),
              "the last %d bytes of a recording are read in whole lines, over USB as from a folder" % count)
    # What a command line asks for: the phone's folder, the adb words, the PC folder and where the page goes.
    app = "/sdcard/Android/data/gr.fourthway.brainlink2%s/files/sessions"
    source, to, where = pull.asked(["--usb"])
    check((source.folder, source.adb, to, where) == (app % "", ["adb"], ROOT / "recordings" / "v2", ROOT / "data"),
          "--usb reads the app's folder with adb, into recordings/v2, and renews the page in data")
    source, to, where = pull.asked(["--usb", "--test", "--serial", "ZX1", "--adb", "tool"])
    check((source.folder, source.adb, to, where) == (app % ".test", ["tool", "-s", "ZX1"], ROOT / "recordings" / "v2-test", None),
          "--test reads the test build's folder on the named phone, into recordings/v2-test, and makes no page")
    check(pull.asked(["--usb", "--test", "--to", "t", "--data", "d"])[1:] == (Path("t"), Path("d")) and pull.asked(["--usb", "--no-page"])[2] is None,
          "folders that are named are used, and --no-page makes none")
    check(pull.asked(["--usb", "--to", "t"])[1:] == (Path("t"), None) and pull.asked(["--usb", "--to", "t", "--data", "d"])[1:] == (Path("t"), Path("d")),
          "a pull into another folder leaves the page of data as it is, unless --data names one")
    shown, kept = [], (pull.asked, pull.pull, page.build)
    try:
        pull.pull, page.build = lambda source, to: {"refused": 0}, lambda folders, data: shown.append([Path(f).name for f in folders])
        for words in (["--usb", "--test", "--data", "d"], ["--usb"]):
            pull.asked = lambda words=words: kept[0](words)
            try:
                pull.main()
            except SystemExit:
                pass
    finally:
        pull.asked, pull.pull, page.build = kept
    check(shown == [["v2-test"], ["old-app", "v2"]], "the test build's page holds its own recordings only, the main page the old app's too: %s" % shown)
    r = subprocess.run([sys.executable, str(ROOT / "pc" / "pull.py"), str(usb), "--test", "--no-page", "--to", str(tmp / "never")], capture_output=True)
    check(r.returncode == 2 and b"--usb" in r.stderr and not (tmp / "never").exists(),
          "--test without --usb is refused: a folder of this PC has no test build, and its files would land among his own")
    # Four phones that fail on their one closed recording, each in its own way; the four pulls wait at the same time.
    one = tmp / "usb-one"
    one.mkdir()
    for ext in (".jsonl", ".raw16"):
        shutil.copy2(usb / ("20270105-120000-o'neil x" + ext), one)

    def stuck(case):
        said, started = [], time.time()
        counts = pull.pull(pull.Phone("/phone", adb(case[0], one), **case[1]), tmp / ("pc-" + case[0]), said.append)
        return counts, said, time.time() - started
    late = "did not answer within 2 s"
    cases = (("hang", {"limit": 2}, late, "a phone that stops answering ends the call at its time limit, and nothing of that recording is kept"),
             ("hold", {"limit": 2}, late, "the time limit holds also when a helper of adb keeps the call's output open"),
             ("hangpull", {"copy_limit": 2}, late, "and a copy that does not finish ends at its own limit"),
             ("mute", {}, "did not say whether", "a phone that does not say whether the waveform is there gets nothing copied"))
    with ThreadPoolExecutor(len(cases)) as pool:
        for case, (counts, said, took) in zip(cases, pool.map(stuck, cases)):
            check(counts["refused"] == 1 and counts["taken"] == 0 and files(tmp / ("pc-" + case[0])) == [] and any(case[2] in line for line in said)
                  and took < 8, case[3] + ": %.1f s" % took)
    said = []
    try:
        stopped = pull.pull(pull.Phone("/phone", adb("gone")), tmp / "pc-gone", said.append) and False
    except OSError as error:
        stopped = "no devices" in str(error)
    check(stopped and files(tmp / "pc-gone") == [] and pull.pull(pull.Folder(usb), tmp / "pc-gone", lambda line: None)["taken"] == 2,
          "a phone that is not there stops the pull with adb's message, and the PC folder is free for the next pull")
    state = snapshot(pc)
    code, out = run_pull("--usb", pc, tmp / "data-usb", "--adb", str(tmp / "no-adb-here"))
    check(code == 1 and "The phone could not be read" in out and snapshot(pc) == state and not (tmp / "data-usb").exists()
          and run_pull(phone, pc, tmp / "data-usb", "--usb", "--adb", str(tmp / "no-adb-here"))[0] == 2, "the tool says that the phone could not be read, copies nothing and makes no page")


class Cells(HTMLParser):
    """For each recording on the page: the text of every cell that carries a number, and the states of its strip."""

    def __init__(self):
        super().__init__()
        self.recordings, self.order, self.key, self.in_row, self.head = {}, [], None, False, None

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        if tag == "details":
            self.order.append(a["data-rec"])
            self.recordings[a["data-rec"]] = {"states": []}
        elif tag == "summary":
            self.in_row = True
        elif tag == "div" and a.get("class") == "grid head":
            self.head = []
        elif tag == "span" and self.head is not None and not self.order:
            self.head.append("")
        elif tag == "i" and self.in_row and a.get("class", "").startswith("s-"):
            self.recordings[self.order[-1]]["states"].append(a["class"][2:])
        elif "data-k" in a and self.order:
            self.key = a["data-k"]
            self.recordings[self.order[-1]][self.key] = ""

    def handle_endtag(self, tag):
        if tag == "summary":
            self.in_row = False
        self.key = None

    def handle_data(self, data):
        if self.key:
            self.recordings[self.order[-1]][self.key] += data
        elif self.head and not self.order:
            self.head[-1] += data


def missing(value):
    """ "No value" is null in the summary and the text NaN in the frozen file."""
    return value is None or value == "NaN" or (isinstance(value, float) and math.isnan(value))


def same(a, b):
    if missing(a) or missing(b):
        return missing(a) and missing(b)
    if isinstance(a, dict) and isinstance(b, dict):
        return a.keys() == b.keys() and all(same(a[k], b[k]) for k in a)
    if isinstance(a, list) and isinstance(b, list):
        return len(a) == len(b) and all(same(x, y) for x, y in zip(a, b))
    return a == b


def shown(value, unit="", signed=False):
    """How a number of the frozen reference must read on the page."""
    if missing(value):
        return "–"
    return ("+" if signed and value > 0 else "") + ("%g" % value) + unit


def length(ms):
    seconds = ms // 1000
    return "%d:%02d:%02d" % (seconds // 3600, seconds % 3600 // 60, seconds % 60) if seconds >= 3600 else "%d:%02d" % (seconds // 60, seconds % 60)


def page_presentation():
    light = "--steady:#366942;--change:#8a5a24;--drowsy:#345d85;--noisy:#a83e32;--little:#c4c4c4"
    dark = "--steady:#7da371;--change:#cca870;--drowsy:#6e94bd;--noisy:#cc6e5e;--little:#555"
    day, night = page.CSS.split("@media (prefers-color-scheme:dark)", 1)
    check(light in day and dark in night, "PC phase colours match the light and dark phone skins")
    for key, label in (("body_point", "Point in the body"), ("control_usual", "Comparison"), ("custom", "My own")):
        html = page.recording("example", {"category": key})
        check('data-k="category">%s</span>' % label in html, "readable exercise name for " + key)


def _check_page_row(stem, ref, got, order, percent, bands):
    want = {k: shown(ref[k], "%") for k in percent}
    want["medianAlphaTheta"] = shown(ref["medianAlphaTheta"])
    want["medianIafHz"] = shown(ref["medianIafHz"], " Hz")
    want.update({k: shown(ref[k], " dB", signed=True) for k in bands})
    want["category"] = {"sitting": "Sitting", "day_monitor": "Day", "research": "Research"}[ref["category"]]
    want["durationMs"] = length(ref["durationMs"])
    want["when"] = stem
    if stem[:8].isdigit() and stem[8] == "-" and stem[9:15].isdigit():
        want["when"] = "%d %s %d, %s:%s" % (int(stem[6:8]), "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split()[int(stem[4:6]) - 1],
                                           int(stem[:4]), stem[9:11], stem[11:13])
    want["baselineSource"] = {"pre_session": "its own reference, taken right before the recording",
                              "saved_context": "a saved reference from an earlier day",
                              "session_self": "none taken, so the recording is compared with its own average"}[ref["baselineSource"]]
    for i, a in enumerate(ref["activitySummaries"]):
        want["activity%d.label" % i] = a["label"]
        want["activity%d.durationMs" % i] = length(a["durationMs"])
        want["activity%d.windows" % i] = "%d of %d" % (a["cleanWindows"], a["totalWindows"])
        want["activity%d.meanAlphaTheta" % i] = shown(a["meanAlphaTheta"])
    if not ref["complete"]:
        want["flag"] = "\u26a0 incomplete"
    check([k for k in got if k in order] == order and ("flag" in got) == (not ref["complete"])
          and len([k for k in got if k.startswith("activity")]) == 4 * len(ref["activitySummaries"]),
          stem + ": the row's cells stand under their headings, with the incomplete mark and the activities only where they belong")
    got_copy = dict(got)
    got_copy["when"] = got_copy.get("when", "").strip()
    wrong = {k: (got_copy.get(k), v) for k, v in want.items() if got_copy.get(k) != v}
    check(not wrong, stem + ": the page shows the numbers of the summary; (shown, summary) differ in " + str(wrong))
    check(got_copy.get("states") == [p["state"] for p in ref["phases"]], stem + ": the strip shows the summary's states in order")


def _copy_with_distinct_uuid(src_jsonl, dst_dir, new_uuid):
    raw = src_jsonl.read_bytes()
    nl = raw.find(b"\n")
    first = json.loads(raw[:nl].decode("utf-8")) if nl >= 0 else json.loads(raw.decode("utf-8"))
    first["data"]["session_uuid"] = new_uuid
    head = json.dumps(first, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    (dst_dir / src_jsonl.name).write_bytes(head + (raw[nl:] if nl >= 0 else b""))
    raw16 = src_jsonl.with_suffix(".raw16")
    if raw16.is_file():
        shutil.copyfile(raw16, dst_dir / raw16.name)


def adjusted_short_reference(frozen, summary, elapsed):
    # Keep the same strict comparison as EngineSuite for every unaffected field.
    carried = {k: v for k, v in frozen.items() if k not in ("notes", "review")}
    unclean = {"noisy", "spectrum_unavailable", "no_signal"}
    states = {w["state"] for w in frozen["windows"]}
    if "noisy" in states and states <= unclean:
        chip = [w for w in frozen["windows"] if not w["hasRawSpectrum"] and w["state"] not in ("noisy", "no_signal")]
        for field, target, scale in (("alphaTheta", "medianAlphaTheta", 100),
                                     ("betaAlpha", "medianBetaAlpha", 100),
                                     ("spectralEntropy", "medianEntropy", 1000)):
            values = [v for v in (w.get(field) for w in chip)
                      if not missing(v) and isinstance(v, (int, float)) and math.isfinite(v)]
            carried[target] = math.floor(median(values) * scale + 0.5) / scale if values else None

    gamma = []
    covered = 0
    for w, got in zip(carried["windows"], summary["windows"]):
        covered += w["endMs"] - w["startMs"]
        if not w["hasRawSpectrum"]:
            continue
        value = got["rhythmLowGamma"]
        others = sum(w["rhythm" + b] for b in ("Theta", "LowAlpha", "HighAlpha", "LowBeta", "HighBeta"))
        check(value >= w["rhythmLowGamma"] and abs(others + value - 1) <= .00003001, "gamma completes the band sum")
        w["rhythmLowGamma"] = value
        if w["state"] not in unclean:
            gamma.append(value)
    if gamma:
        check(abs(sum(gamma) / len(gamma) - summary["meanLowGammaShare"]) <= .00050001, "rounded mean gamma share")
        carried["meanLowGammaShare"] = summary["meanLowGammaShare"]
    if 0 < covered < elapsed:
        for key in ("signal", "clean", "analyzedClean", "noisy", "unavailable", "settled", "active", "drowsy"):
            field = key + "Percent"
            # Both old and new shares have already been rounded to tenths.
            check(abs(carried[field] * covered - summary[field] * elapsed) <= .05 * (covered + elapsed) + 1e-6,
                  "window percentage uses the full recording duration")
            carried[field] = summary[field]
    return carried


def page_suite(tmp):
    page_presentation()
    windows = [dict(startMs=i * 10000, endMs=(i + 1) * 10000, hasRawSpectrum=False,
                    state="noisy" if i == 0 else "spectrum_unavailable",
                    alphaTheta=1 + .25 * i, betaAlpha=2 - .25 * i, spectralEntropy=.5 + .125 * i)
               for i in range(3)]
    frozen = dict(windows=windows, medianAlphaTheta=1.25, medianBetaAlpha=1.75, medianEntropy=.625)
    adjusted = adjusted_short_reference(frozen, {"windows": windows}, 30000)
    check((adjusted["medianAlphaTheta"], adjusted["medianBetaAlpha"], adjusted["medianEntropy"]) == (1.38, 1.63, .688),
          "frozen chip medians exclude the first noisy window")

    spec = importlib.util.spec_from_file_location("apk_build", ROOT / "app" / "build.py")
    build = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(build)
    with patch.object(subprocess, "check_output", side_effect=["ab12345", ""]):
        check(build.versioned_manifest('<manifest android:versionName="9.8.7" />') ==
              ('<manifest android:versionName="9.8.7-ab12345" />', '9.8.7-ab12345'),
              "build derives its base version from the manifest")
    try:
        build.versioned_manifest("<manifest />")
        check(False, "missing manifest version must stop the build")
    except SystemExit as exc:
        check("versionName" in str(exc), "missing manifest version is diagnosed")
    case = tmp / "uuid-case"
    make_synthetic_recording(case, "aa", uuid="ABC-DEF")
    make_synthetic_recording(case, "zz", uuid="abc-def")
    out = tmp / "uuid-case-page"
    page.build([case], out, say=lambda line: None)
    check(files(out / "summaries") == ["zz.json"], "UUID matching ignores case")
    order = ["category", "durationMs", "contactPercent", "capturedPercent", "cleanPercent", "noisyPercent", "settledPercent",
             "activePercent", "drowsyPercent", "medianAlphaTheta", "medianIafHz"]
    percent = ["contactPercent", "capturedPercent", "cleanPercent", "noisyPercent", "settledPercent", "activePercent", "drowsyPercent"]
    bands = ["meanDThetaDb", "meanDLowAlphaDb", "meanDHighAlphaDb", "meanDLowBetaDb", "meanDHighBetaDb"]

    # Standalone UUID-deduplication: (a) same session_uuid with one incomplete (missing .raw16, even with a later filename)
    # and one complete keeps the complete copy regardless of folder order.
    dup_inc, dup_cmp = tmp / "dup-inc", tmp / "dup-cmp"
    make_synthetic_recording(dup_inc, "20270101-100000-inc", uuid="uuid-same-1", seconds=20, with_raw=False)
    make_synthetic_recording(dup_cmp, "20270101-090000-cmp", uuid="uuid-same-1", seconds=30, with_raw=True)
    for label, folders in (("inc-first", [dup_inc, dup_cmp]), ("cmp-first", [dup_cmp, dup_inc])):
        out_dup = tmp / ("page-dup-" + label)
        said_dup = []
        dup_cells = Cells()
        dup_cells.feed(page.build(folders, out_dup, say=said_dup.append).read_text(encoding="utf-8"))
        built = sorted(p.name for p in (out_dup / "summaries").glob("*.json"))
        kept_doc = json.loads((out_dup / "summaries" / "20270101-090000-cmp.json").read_text(encoding="utf-8")) if "20270101-090000-cmp.json" in built else {}
        check(built == ["20270101-090000-cmp.json"] and kept_doc.get("complete") is True and kept_doc.get("durationMs") == 30000
              and dup_cells.order == ["20270101-090000-cmp"],
              "same session_uuid keeps complete copy over incomplete copy (%s): %s" % (label, built))
        check(not any("left out for now" in line for line in said_dup),
              "fresh UUID deduplication prints no false missing-summary warning (%s): %s" % (label, said_dup))

    # Incremental UUID deduplication: stale loser summary from an earlier run is deleted when a better copy arrives.
    out_inc = tmp / "page-dup-incremental"
    inc_cells = Cells()
    inc_cells.feed(page.build([dup_inc], out_inc, say=lambda line: None).read_text(encoding="utf-8"))
    check(sorted(p.name for p in (out_inc / "summaries").glob("*.json")) == ["20270101-100000-inc.json"]
          and inc_cells.order == ["20270101-100000-inc"] and "flag" in inc_cells.recordings.get("20270101-100000-inc", {}),
          "initial build with incomplete copy writes its summary and shows 1 incomplete row")
    said_inc = []
    upgraded_cells = Cells()
    upgraded_cells.feed(page.build([dup_inc, dup_cmp], out_inc, say=said_inc.append).read_text(encoding="utf-8"))
    built_inc = sorted(p.name for p in (out_inc / "summaries").glob("*.json"))
    check(built_inc == ["20270101-090000-cmp.json"] and upgraded_cells.order == ["20270101-090000-cmp"]
          and "flag" not in upgraded_cells.recordings.get("20270101-090000-cmp", {})
          and not any("left out for now" in line for line in said_inc),
          "incremental UUID dedup deletes stale loser summary and shows 1 complete row: " + str(built_inc))

    if os.name == "nt":
        stale = out_inc / "summaries" / "20270101-100000-inc.json"
        stale.write_bytes(b"{}")
        os.chmod(stale, 0o444)
        try:
            warnings = []
            text = page.build([dup_inc, dup_cmp], out_inc, say=warnings.append).read_text(encoding="utf-8")
            check(any("could not remove stale summary" in line for line in warnings)
                  and "20270101-090000-cmp" in text and "20270101-100000-inc" not in text,
                  "read-only stale summaries warn and cannot hide or duplicate the winner")
        finally:
            if stale.exists():
                os.chmod(stale, 0o666)

    # Case-variant completeness winner: complete lowercase copy in second folder beats incomplete uppercase copy in first folder.
    mix_a, mix_b = tmp / "mix-a", tmp / "mix-b"
    make_synthetic_recording(mix_a, "20270202-120000-Mix", uuid="uuid-mix-a", seconds=20, with_raw=False)
    make_synthetic_recording(mix_b, "20270202-120000-mix", uuid="uuid-mix-b", seconds=35, with_raw=True)
    for label, prebuild in (("fresh", False), ("incremental", True)):
        out_mix = tmp / ("page-mix-" + label)
        if prebuild:
            page.build([mix_a], out_mix, say=lambda line: None)
        said_mix = []
        mix_cells = Cells()
        mix_cells.feed(page.build([mix_a, mix_b], out_mix, say=said_mix.append).read_text(encoding="utf-8"))
        built_mix = sorted(p.name for p in (out_mix / "summaries").glob("*.json"))
        check(built_mix == ["20270202-120000-mix.json"] and mix_cells.order == ["20270202-120000-mix"]
              and "flag" not in mix_cells.recordings.get("20270202-120000-mix", {})
              and mix_cells.recordings.get("20270202-120000-mix", {}).get("durationMs") == length(35_000)
              and not any("left out for now" in line for line in said_mix),
              "case-variant completeness winner uses winning lowercase stem (%s): %s / %s" % (label, built_mix, mix_cells.order))

    # (b) Two complete copies with the same session_uuid keep the later filename regardless of folder order.
    tie_a, tie_b = tmp / "tie-a", tmp / "tie-b"
    make_synthetic_recording(tie_a, "20270102-090000-early", uuid="uuid-same-2", seconds=20, with_raw=True)
    make_synthetic_recording(tie_b, "20270102-110000-later", uuid="uuid-same-2", seconds=40, with_raw=True)
    for label, folders in (("early-first", [tie_a, tie_b]), ("later-first", [tie_b, tie_a])):
        out_tie = tmp / ("page-tie-" + label)
        tie_cells = Cells()
        tie_cells.feed(page.build(folders, out_tie, say=lambda line: None).read_text(encoding="utf-8"))
        built = sorted(p.name for p in (out_tie / "summaries").glob("*.json"))
        kept_doc = json.loads((out_tie / "summaries" / "20270102-110000-later.json").read_text(encoding="utf-8")) if "20270102-110000-later.json" in built else {}
        check(built == ["20270102-110000-later.json"] and kept_doc.get("durationMs") == 40000
              and tie_cells.order == ["20270102-110000-later"],
              "two complete copies with same session_uuid keep later filename (%s): %s" % (label, built))

    # (c) Distinct session_uuids whose filenames differ only in letter case produce 1 summary without overwriting.
    ms = [20_000, 40_000]
    names = ("20270201-120000-Case", "20270201-120000-case"), ("20270201-130000-ΟΣ", "20270201-130000-Οσ")
    for i, folder in enumerate(("case-a", "case-b")):
        for j, pair in enumerate(names):
            make_synthetic_recording(tmp / folder, pair[i], uuid="uuid-%s-%d" % (folder, j), seconds=ms[i] // 1000)
    (tmp / "case-a" / "20270301-120000-dir.jsonl").mkdir()
    make_synthetic_recording(tmp / "case-b", "20270301-120000-dir", uuid="uuid-dir-b", seconds=ms[1] // 1000)
    cased_html = page.build([tmp / "case-a", tmp / "case-b"], tmp / "page-case", say=lambda line: None).read_text(encoding="utf-8")
    cased = Cells()
    cased.feed(cased_html)
    check(not any(mark in cased_html for mark in ("<script", "<link", "<img", "<iframe", "src=", "href=", "@import", "url(", "http")),
          "the page has no script and loads nothing")
    check([h.strip() for h in cased.head] == ["When", "Kind", "Length", "Contact", "Captured", "Clean", "Noise", "Steady", "Change", "Drowsy",
                         "Alpha/theta", "IAF", "States over time"], "the headings stand in this order: " + str(cased.head))
    readme = (ROOT / "README.md").read_text(encoding="utf-8")
    if "## 5." in readme and "## 6." in readme:
        meanings = [line.split("|")[1:3] for line in readme.split("## 5.")[1].split("## 6.")[0].splitlines() if line.startswith("| ") and "---" not in line][1:]
        check(len(meanings) == 10 and all("<td>%s</td><td>%s</td>" % (html.escape(a.strip()), html.escape(b.strip())) in cased_html for a, b in meanings),
              "each number's meaning is on the page in the README's words")
    kept = {p.stem: json.loads(p.read_text(encoding="utf-8"))["durationMs"] for p in (tmp / "page-case" / "summaries").iterdir()}
    check(cased.order == ["20270301-120000-dir", names[1][0], names[0][0]] and len(kept) == 3
          and [cased.recordings[s]["durationMs"] for s in cased.order] == [length(ms[1]), length(ms[0]), length(ms[0])]
          and sorted(kept.values()) == sorted([ms[1], ms[0], ms[0]]),
          "names that differ only in letter case give one row with the first recording's numbers, and a folder is no recording: " + str(cased.order))

    one = tmp / "one-research"
    make_synthetic_recording(one, "a0", uuid="uuid-research-a0", category="research", seconds=20)
    research_cells = Cells()
    research_cells.feed(page.build([one], tmp / "page-research", say=lambda line: None).read_text(encoding="utf-8"))
    check(research_cells.recordings.get("a0", {}).get("category") == "Research", "a Research session is named as such on the page")
    empty = tmp / "empty"
    empty.mkdir()
    (empty / "NOTES.JSONL").write_text("not a recording")
    (empty / ".jsonl").write_text("not a recording")
    (empty / "20270101-000000-folder.jsonl").mkdir()
    check("0 recordings" in page.build([empty, tmp / "missing"], tmp / "page-empty", say=lambda line: None).read_text(encoding="utf-8"),
          "a folder without recordings gives an empty page")

    # Another program holds a recording's file for a moment (a virus scan does). Its numbers stay as they were,
    # and the page is not changed. (On Windows: a region lock makes reads of that part fail. The first byte is left free.)
    if os.name == "nt":
        import msvcrt
        state = snapshot(tmp / "page-case")
        for stem, other, ext in ((names[0][0], names[1][0], ".raw16"), (names[0][0], names[1][0], ".jsonl"), (names[1][0], names[0][0], ".raw16")):
            held_name = stem + ext
            with open(tmp / "case-a" / held_name, "rb") as held:
                held.seek(1)
                msvcrt.locking(held.fileno(), msvcrt.LK_NBLCK, os.path.getsize(tmp / "case-a" / held_name) - 1)
                said = []
                page.build([tmp / "case-a", tmp / "case-b"], tmp / "page-case", say=said.append)
                fresh = page.build([tmp / "case-a"], tmp / "page-held", say=said.append).read_text(encoding="utf-8")
                one_cmd = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", str(page.engine()), page.PACKAGE + ".Cli", "summary",
                                          str(tmp / "case-a" / (names[0][0] + ".jsonl"))], capture_output=True, text=True, encoding="utf-8")
                if stem != names[0][0]:
                    one_cmd = None   # its name has Greek letters, which a command line of this PC may not carry: the page run above covers it
                held.seek(1)
                msvcrt.locking(held.fileno(), msvcrt.LK_UNLCK, os.path.getsize(tmp / "case-a" / held_name) - 1)
            check(one_cmd is None or (one_cmd.returncode != 0 and one_cmd.stdout == "" and "cannot be read now" in one_cmd.stderr),
                  "the one-recording command prints no numbers for it either")
            check(snapshot(tmp / "page-case") == state and any("could not be read now" in line and stem in line for line in said),
                  "a file that cannot be read for a moment does not change its recording's numbers: " + held_name)
            check('data-rec="%s"' % stem not in fresh and 'data-rec="%s"' % other in fresh and any("left out for now" in line for line in said),
                  "and a recording that has no summary yet is left out until it can be read")
            shutil.rmtree(tmp / "page-held")

    # The engine's one-recording command prints its result and writes no file, so it cannot write over one.
    wave = tmp / "case-a" / "20270201-120000-Case.raw16"
    was = wave.read_bytes()
    command = ["java", "-Dfile.encoding=UTF-8", "-cp", str(page.engine()), page.PACKAGE + ".Cli", "summary", str(tmp / "case-a" / "20270201-120000-Case.jsonl")]
    r = subprocess.run(command, capture_output=True, text=True, encoding="utf-8")
    check(r.returncode == 0 and json.loads(r.stdout)["durationMs"] == ms[0], "the summary of one recording is printed")
    for output in (wave, tmp / "case-a" / "other.json"):
        r = subprocess.run(command + [str(output)], capture_output=True, text=True, encoding="utf-8")
        check(r.returncode != 0 and "usage" in r.stderr and wave.read_bytes() == was and not (tmp / "case-a" / "other.json").exists(),
              "with a second name it stops and writes nothing: " + output.name)
    plain_cmd = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", str(page.engine()), page.PACKAGE + ".Cli",
                                "summaries", str(tmp / "plain-out"), str(dup_inc), str(dup_cmp)], capture_output=True, text=True, encoding="utf-8")
    check(plain_cmd.returncode == 0 and plain_cmd.stdout.strip() == "summaries: 1 written, 0 unchanged",
          "plain Cli summaries without --list stays backwards-compatible: " + plain_cmd.stdout.strip())
    absent = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", str(page.engine()), page.PACKAGE + ".Cli",
                             "summaries", str(tmp / "plain-out"), str(tmp / "no-such-folder")], capture_output=True, text=True, encoding="utf-8")
    check(absent.returncode == 2 and "no such folder" in absent.stderr and len(files(tmp / "plain-out")) == 1,
          "a folder that cannot be listed stops the summaries, as it stops research, and what is there stays")
    nested = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", str(page.engine()), page.PACKAGE + ".Cli",
                             "summaries", str(tmp / "misspelt" / "out"), str(tmp / "misspelt")], capture_output=True, text=True, encoding="utf-8")
    check(nested.returncode == 2 and "no such folder" in nested.stderr and not (tmp / "misspelt").exists(),
          "an output folder inside a missing input does not make that input")
    kept_page = tmp / "kept-page"
    kept_page.mkdir()
    (kept_page / "recordings.html").write_bytes(b"the page of before")
    typed = subprocess.run([sys.executable, str(ROOT / "pc" / "page.py"), str(tmp / "misspelt"), "--out", str(kept_page)], capture_output=True, text=True, encoding="utf-8", errors="replace")
    check(typed.returncode == 1 and "no such folder" in typed.stderr and (kept_page / "recordings.html").read_bytes() == b"the page of before",
          "a misspelt folder does not put an empty page over the one that is there: %s" % typed.stderr)

    # Full 20-recording checks when local developer recordings are present.
    variants = ROOT / "recordings" / "variants"
    if OLD.is_dir() and any(OLD.glob("*.jsonl")) and variants.is_dir() and (ROOT / "reference" / "expected").is_dir():
        var_copy = tmp / "variants-distinct"
        var_copy.mkdir()
        for p in sorted(variants.glob("*.jsonl")):
            _copy_with_distinct_uuid(p, var_copy, "uuid-" + p.stem)
        out = tmp / "page-data"
        target = page.build([OLD, var_copy], out, say=lambda line: None)
        text = target.read_text(encoding="utf-8")
        cells = Cells()
        cells.feed(text)
        real = sorted((p.stem for p in OLD.glob("*.jsonl")), reverse=True)
        stems = sorted(real + [p.stem for p in var_copy.glob("*.jsonl")], reverse=True)
        check(len(real) == 16 and len(stems) == 20 and cells.order == stems, "the page lists the 16 recordings and the 4 variants, newest first")
        for stem in stems:
            frozen = json.loads((ROOT / "reference" / "expected" / (stem + ".json")).read_text(encoding="utf-8"))["report"]
            summary = json.loads((out / "summaries" / (stem + ".json")).read_text(encoding="utf-8"))
            if frozen["windowSizeMs"] <= 10_000:
                source = (OLD if stem in real else var_copy) / (stem + ".jsonl")
                with source.open(encoding="utf-8") as stream:
                    row_ms = 0
                    for line in stream:
                        try:
                            row = json.loads(line)
                        except ValueError:
                            continue  # one variant is cut off mid-record
                        if row.get("type") == "eeg_window":
                            row_ms += max(0, row["data"].get("duration_ms", 1000))
                carried = adjusted_short_reference(frozen, summary, max(frozen["durationMs"], row_ms))
                check(same(summary, carried), stem + ": <=15m summary file holds every value of the frozen reference")
                _check_page_row(stem, carried, cells.recordings.get(stem, {}), order, percent, bands)
            else:
                check(summary["durationMs"] == frozen["durationMs"] and summary["windowSizeMs"] == frozen["windowSizeMs"]
                      and summary["complete"] == frozen["complete"] and len(summary["windows"]) == len(frozen["windows"])
                      and summary["baselineSource"] == frozen["baselineSource"],
                      stem + ": >15m summary matches frozen structural metadata")
                if stem in ("20261201-185341-40d26245", "variant-long-20261202-192549"):
                    check(summary["cleanPercent"] > frozen["cleanPercent"] + 10.0,
                          stem + ": >15m cleanPercent exceeds old v1 16 s cap")
                _check_page_row(stem, summary, cells.recordings.get(stem, {}), order, percent, bands)
        state = snapshot(out)
        page.build([OLD, var_copy], out, say=lambda line: None)
        check(snapshot(out) == state, "making the page again changes no file")


def every_class(tmp):
    """The core, the app's plain Java and the tests, compiled: tests/run.py names the classes it has just made; alone, this suite makes its own."""
    if os.environ.get("FW2_CLASSES"):
        return os.environ["FW2_CLASSES"]
    sources = [str(p) for part in ("core", "app", "tests") for p in sorted((ROOT / part).glob("*.java"))]
    subprocess.run(["javac", "-encoding", "UTF-8", "--release", "8", "-Xlint:-options", "-nowarn", "-d", str(tmp / "classes"), *sources], check=True, capture_output=True)
    return str(tmp / "classes")


def null_press_sessions():
    """Four sessions in each direction. Each side has 24 zeros and 24 ones."""
    def signal(x, y):
        return {"rhythm_low_alpha": x, "rhythm_high_alpha": y}

    for i in range(8):
        before, after = (0., 1.) if i < 4 else (1., 0.)
        pairs, windows = [], []
        for k in range(6):
            catch = 27_000 + k * 25_000
            held = signal(after, after)
            pairs.append({"catch_ms": catch, "lost": signal(before, before), "held": held})
            # Simulate the old overlap. Only held enters Step 1, shrinking a different
            # feature's spread in each direction against the same (.9, .1) background.
            t = catch / 1000 + 3
            windows.append(dict(block=0, condition="effort", t0=t, features=held))
            windows.append(dict(block=1, condition="usual", t0=t + 180, features=signal(.9, .1)))
        yield dict(id="null%d" % i, windows=windows, pairs=pairs, pair_drops={})


def check_disjoint(tables):
    # Compare half-open intervals in milliseconds, including non-integer press times.
    def outside(start, press):
        return start + 10_000 <= press - 12_000 or start >= press + 13_000
    check(all(outside(round(w["t0"] * 1000), p["catch_ms"])
              for t in tables for w in t["windows"] for p in t["pairs"]),
          "no Step 1 window overlaps either side of any accepted press")


def anti_leakage_checks(research):
    """Strict in-fold feature screening: test-fold features never leak into training folds or transfer."""
    import numpy as np
    from collections import Counter

    def make_sess(sid, kind, n_per_block, feat_fn):
        windows = []
        for idx, cond in enumerate(("effort", "usual")):
            for k in range(n_per_block):
                windows.append({
                    "block": idx, "pair": 0, "condition": cond, "t0": float(idx * 150 + 15 + k * 10),
                    "session_id": sid, "public": {}, "features": feat_fn(cond == "effort", k),
                })
        pairs = [{
            "catch_ms": 60_000 + p * 40_000, "session_id": sid,
            "lost": feat_fn(False, p), "held": feat_fn(True, p),
        } for p in range(2)]
        return {
            "id": sid, "name": sid, "kind": kind, "fault": None,
            "blocks": [{"index": 0, "condition": "effort"}, {"index": 1, "condition": "usual"}],
            "windows": windows, "pairs": pairs,
            "left_out": Counter(), "pair_drops": Counter(), "catches_in": Counter({"effort": 2}),
        }

    # In each of four sessions only early effort and late usual survive, in different
    # randomized pairs. A classifier can identify time, even with no condition effect.
    drift = []
    for i in range(4):
        table = make_sess("drift%d" % i, "A", 8, lambda early, k: {
            "rhythm_low_alpha": float(early) + .01 * k, "rhythm_high_alpha": 2 * float(early) + .01 * k})
        table["blocks"] = [{"index": j, "condition": cond} for j, cond in enumerate(("effort", "usual", "usual", "effort"))]
        for w in table["windows"]:
            if w["condition"] == "usual":
                w.update(block=2, pair=1, t0=w["t0"] + 150)
        table["pairs"] = []
        drift.append(research.session(table))
    result = research.analyze_research(drift, n_perm=200)["kinds"]["A"]
    check(result["sessions_counted"] == 0 and result["first_check"]["status"] == "collecting"
          and result["windows_left_out"].get("unpaired_stretch") == 64,
          "clean windows in blocks 0 and 2 alone cannot turn time drift into a Step 1 pass")

    null = list(null_press_sessions())
    for s in null:
        research._normalise_research_session(s)
    footprint_pairs = json.dumps([s["pairs"] for s in null])
    second = research._research_step2(null, 1000, np.random.default_rng(11))
    check(second["status"] == "not_passed" and second.get("randomisation_p", 0) >= .5,
          "a held-only overlap cannot turn a balanced raw null into a Step 2 pass")
    check(len(second.get("signals", [])) == 2 and all(row["after_minus_before"] == 0 and row["pairs_higher_after"] == 24
          for row in second["signals"]), "Step 2 descriptive signals use both sides of each session equally")
    check(json.dumps([s["pairs"] for s in null]) == footprint_pairs, "Step 2 leaves Step 1 footprint z-scores untouched")

    # A feature with one missing side still uses every finite reading from its own session.
    name = "rhythm_low_alpha"
    raw = [{"lost": {name: a}, "held": {name: b}} for a, b in ((1., 3.), (5., math.nan), (math.inf, None))]
    scaled = research._research_scaler(pairs=raw)
    swapped = research._research_scaler(pairs=[dict(held=p["lost"], lost=p["held"]) for p in raw])
    check(all(scaled(d) == swapped(d) for p in raw for d in p.values())
          and scaled({name: 3.}) == {name: 0.} and scaled({name: 5.}) == {name: 2 / math.sqrt(8 / 3)}
          and all(scaled({name: v}) == {} for v in (math.nan, math.inf, None)),
          "Step 2 pools finite raw readings across both sides and is invariant to label swaps")

    # All presses in a sitting share one direction. Repeating it cannot create more sessions.
    for count, presses in ((4, 5), (5, 4)):
        correlated = []
        for i in range(count):
            s = make_sess("shared%d" % i, "A", 5, lambda eff, k: {
                "rhythm_low_alpha": float(eff), "rhythm_high_alpha": 2 * float(eff)})
            s["pairs"] = [dict(s["pairs"][0], catch_ms=30000 + 25000 * k) for k in range(presses)]
            research._normalise_research_session(s)
            correlated.append(s)
        second = research._research_step2(correlated, 200, np.random.default_rng(11))
        check(second["pairs"] == 20 and second["status"] == "collecting" and second["sessions_needed"] == 6,
              "%d correlated presses in each of %d sessions cannot pass Step 2" % (presses, count))
        if count == 4:
            _, fitted = research._research_step1(correlated, 0, np.random.default_rng(7))
            foot = research._research_footprint(correlated, fitted, 200, np.random.default_rng(8))
            check(foot.get("pairs_that_rose") == 20 and foot["p_value"] >= .05,
                  "footprint uses four shared signs for twenty concordant presses")
            rows = [p[key] for s in correlated for p in s["pairs"] for key in ("held_z", "lost_z")]
            groups = np.repeat(np.arange(4), 10)
            p = research._relabelled_p_rows(rows, np.tile([1., 0.], 20), research._folds(groups),
                                            groups, 1., 200, np.random.default_rng(11))
            check(p is not None and p >= .05, "four session flips preserve within-session dependence")

    # Six 40-window sessions. A second feature is present on only 60% of the rows
    # in three sessions. Holding out any one of those gives 84% training coverage,
    # versus 76% when a dense session is held out.
    sparse = []
    for i in range(6):
        def partial(eff, k):
            z = {"rhythm_low_alpha": float(eff)}
            if i >= 3 or k < 12:
                z["rhythm_high_alpha"] = float(eff)
            return z
        s = make_sess("sparse%d" % i, "A", 20, partial)
        research._normalise_research_session(s)
        sparse.append(s)
    first, _ = research._research_step1(sparse, 10, np.random.default_rng(14))
    check(first.get("windows") == 240 and first.get("folds") == 3 and first.get("coverage") == .5
          and first["status"] == "provisional", "skipped folds reduce coverage and cannot provide a final decision")
    for i, s in enumerate(sparse):
        s["pairs"] = [{"held_z": w["z"], "lost_z": v["z"]}
                      for w, v in zip(s["windows"][:20], s["windows"][20:])]
        research._normalise_research_session(s)
    second = research._research_step2(sparse, 10, np.random.default_rng(15))
    check(second["status"] == "collecting" and second.get("reason") == "too_few_signals"
          and second["pairs"] == 120 and second["sessions_with_pairs"] == 6, "step 2 needs six evaluated folds")
    for w in sparse[0]["windows"]:
        w["z"].pop("rhythm_high_alpha", None)
    first, _ = research._research_step1(sparse, 10, np.random.default_rng(16))
    check(first["status"] == "collecting" and first.get("reason") == "too_few_signals", "fewer than three evaluated sessions")
    rows = [{"rhythm_low_alpha": i % 2, "rhythm_high_alpha": i % 2} for i in range(8)]
    y = np.array([i % 2 for i in range(8)], dtype=float)
    folds = research._folds(np.repeat(np.arange(4), 2))
    class Flips:
        def integers(self, low, high, size):
            # First column makes every label zero. The second leaves the labels intact.
            return np.column_stack((y, np.zeros_like(y)))[:, :size[1]]
    for n, want in ((1, None), (2, 1.0)):
        p = research._relabelled_p_rows(rows, y, folds, np.arange(8), 1.0, n, Flips())
        check(p == want, "only permutations scoring both labels enter p (%s)" % n)

    # 4 sessions: s0..s2 have constant grind_frac=0.0 and <80% raw_iaf_hz (23/30 = 76.7%);
    # held-out s3 has varying grind_frac and 100% raw_iaf_hz (globally 33/40 = 82.5% >= 80%).
    sessions = []
    for idx in range(4):
        def feats(is_eff, k, idx=idx):
            sign = 1.0 if is_eff else -1.0
            d = {
                "rhythm_low_alpha": 0.5 + 0.2 * sign + 0.01 * k,
                "rhythm_high_alpha": 0.4 + 0.15 * sign + 0.01 * k,
                "grind_frac": (0.5 + 0.4 * sign) if idx == 3 else 0.0,
            }
            # In s0..s2 omit raw_iaf_hz on 7 of 30 windows (k == 0 in all 3 -> 6, plus idx==0,is_eff,k==1 -> 7 omitted -> 23/30).
            if idx == 3 or not (k == 0 or (idx == 0 and is_eff and k == 1)):
                d["raw_iaf_hz"] = 10.0 + 0.5 * sign + 0.02 * k
            return d
        s = make_sess("leak-s%d" % idx, "A", 5, feats)
        research._normalise_research_session(s)
        sessions.append(s)

    step1, fitted = research._research_step1(sessions, 20, np.random.default_rng(7))
    held_s3 = fitted["order"]["leak-s3"] if fitted and "order" in fitted else None
    model_s3 = fitted["models"].get(held_s3) if fitted and "models" in fitted else None
    check(fitted is not None and "features" not in fitted and model_s3 is not None and len(model_s3) == 5
          and tuple(model_s3[0]) == ("rhythm_low_alpha", "rhythm_high_alpha"),
          "step 1 fold holding out s3 excludes features constant or <80% in training folds: " + str(model_s3[0] if model_s3 else fitted))
    foot = research._research_footprint(sessions, fitted, 20, np.random.default_rng(8))
    check(foot.get("pairs") == 8 and "rise" in foot and "p_value" in foot,
          "footprint scores each held-out session strictly with its own fold's screened features")

    # In-fold by_signal_group signal count: emg_proxy is 80% present (8/10) in s0..s2 (so Fold 3 trains on it)
    # and absent (0/10) in s3 (globally 24/40 = 60% < 80%), while eyes/head have 0 in-fold signals.
    grp_sessions = []
    for idx in range(4):
        def grp_feats(is_eff, k, idx=idx):
            sign = 1.0 if is_eff else -1.0
            d = {"rhythm_low_alpha": 0.5 + 0.2 * sign + 0.01 * k, "rhythm_high_alpha": 0.4 + 0.15 * sign + 0.01 * k, "grind_frac": 0.0}
            if idx < 3 and k < 4:
                d["emg_proxy"] = 12.0 + 4.0 * sign + 0.1 * k
            return d
        gs = make_sess("grp-s%d" % idx, "A", 5, grp_feats)
        research._normalise_research_session(gs)
        grp_sessions.append(gs)
    grp_step1, _ = research._research_step1(grp_sessions, 10, np.random.default_rng(9))
    check(grp_step1.get("by_signal_group", {}).get("tension", {}).get("signals") == 1
          and set(grp_step1.get("by_signal_group", {})) == {"rhythm", "tension"},
          "by_signal_group counts signals from in-fold group_models rather than pooled rows: " + str(grp_step1.get("by_signal_group")))

    # Step 2 across 6 sessions x 4 pairs = 24 pairs. Only held-out p3 has varying grind_frac.
    step2_sessions = []
    for idx in range(6):
        def pair_feats(is_held, k, idx=idx):
            sign = 1.0 if is_held else -1.0
            return {
                "rhythm_low_alpha": 0.5 + 0.25 * sign + 0.01 * k,
                "rhythm_high_alpha": 0.4 + 0.20 * sign + 0.01 * k,
                "grind_frac": (0.5 + 0.4 * sign) if idx == 3 else 0.0,
            }
        ps = make_sess("p-s%d" % idx, "A", 5, pair_feats)
        ps["pairs"] = [{"catch_ms": 40_000 + p * 20_000, "session_id": ps["id"],
                        "lost": pair_feats(False, p), "held": pair_feats(True, p)} for p in range(4)]
        research._normalise_research_session(ps)
        step2_sessions.append(ps)
    with patch.object(research, "_relabelled_p_rows", wraps=research._relabelled_p_rows) as relabel:
        step2_res = research._research_step2(step2_sessions, 200, np.random.default_rng(research.RESEARCH_SEED))
        p_rows, p_y, p_folds, p_groups = relabel.call_args.args[:4]
        check(relabel.call_count == 1 and np.array_equal(p_groups, np.repeat(np.arange(6), 8)),
              "Step 2 flips every press from a held-out session together")
    _, p_models = research._loso_rows(p_rows, p_y, p_folds, keep_models=True)
    check(step2_res.get("status") == "passed" and tuple(p_models[3][0]) == ("rhythm_low_alpha", "rhythm_high_alpha"),
          "step 2 LOSO fold holding out p3 excludes features constant in training pairs: " + str(p_models.get(3, (None,))[0]))

    # Transfer anti-leakage: source A has only 1 varying feature while target B has 2 varying features.
    a_only1 = [make_sess("tr-a%d" % i, "A", 5, lambda eff, k: {
        "rhythm_low_alpha": (0.6 if eff else 0.2) + 0.01 * k, "grind_frac": 0.0,
    }) for i in range(2)]
    b_two = [make_sess("tr-b%d" % i, "B", 10, lambda eff, k: {
        "rhythm_low_alpha": (0.6 if eff else 0.2) + 0.01 * k, "grind_frac": (0.8 if eff else 0.1) + 0.01 * k,
    }) for i in range(2)]
    for s in a_only1 + b_two:
        research._normalise_research_session(s)
    tr = research._research_transfer({"A": a_only1, "B": b_two})
    check(tr["A->B"] == {"status": "collecting", "reason": "too_few_signals"}
          and tr["B->A"].get("status") == "measured",
          "transfer screens features on source training kind only without leaking target features: " + str(tr))

    # All-constant signals across 3 sessions cleanly report too_few_signals.
    const_sessions = [make_sess("const-%d" % i, "A", 4, lambda eff, k: {"rhythm_low_alpha": 1.0, "grind_frac": 0.0})
                      for i in range(3)]
    const_rep = research.analyze_research(const_sessions, n_perm=10)
    check(const_rep["kinds"]["A"]["first_check"] == {"status": "collecting", "sessions": 3, "reason": "too_few_signals"},
          "sessions with fewer than 2 non-constant features in every fold report too_few_signals")


def drift_sessions(folder):
    # Both conditions within a pair have identical time courses. Two ancillary
    # channels vary between pairs, so matched windows still have trainable features.
    for i, order in enumerate(("eueu", "euue", "ueeu", "ueue")):
        conditions = ["effort" if c == "e" else "usual" for c in order]
        f = make_synthetic_recording(folder, "Drift%d" % i, uuid="CASE%d" % i if i else None, category="research", seconds=260)
        rows = [json.loads(line) for line in f.read_text(encoding="utf-8").splitlines()]
        rows[0]["data"]["research"] = {"kind": "A", "blocks": 4, "block_ms": 60000, "order": conditions}
        rows[-1]["data"]["reason"] = "research_complete"
        wave = bytearray()
        for sec, row in enumerate(rows[1:-1]):
            block, within = divmod(sec - 20, 60)
            hz = 6 if within < 50 else 10
            wave.extend(struct.pack("<512h", *(round(45 * math.sin(2 * math.pi * hz * k / 512)) for k in range(512))))
            row["data"]["emg_proxy"] = 10 + block // 2
            row["data"]["gravity"]["motion"] = 1 + block // 2
        for j, condition in enumerate(conditions):
            start = 20000 + 60000 * j
            rows.append({"type": "block", "elapsed_ms": start, "data": {"index": j, "condition": condition}})
            if condition == "effort":
                rows.append({"type": "catch", "elapsed_ms": start + 27000, "data": {"at_ms": start + 27000}})
        rows.sort(key=lambda row: row["elapsed_ms"])
        f.write_bytes(b"".join((json.dumps(r) + "\n").encode() for r in rows))
        f.with_suffix(".raw16").write_bytes(wave)


def freeze_checks(tmp, ref):
    root = tmp / "freeze"
    sessions, expected = root / "recordings/research", root / "reference/expected-research"
    manifest = root / "reference/RESEARCH.sha256"
    for folder in (sessions, expected):
        folder.mkdir(parents=True)
        (folder / "keep.txt").write_bytes(b"unrelated")
    old = [sessions / "old.raw16", sessions / "new.jsonl", expected / "old.json"]
    for path in old:
        path.write_bytes(b"previous")
    manifest.write_text("".join(f"{ref.sha(p)}  {p.relative_to(root).as_posix()}\n" for p in old), encoding="utf-8")
    before = snapshot(root)

    def generate(folder):
        (folder / "new.jsonl").write_bytes(b"session")

    def analyze(folder, out):
        out.mkdir(exist_ok=True)
        (out / "new.json").write_bytes(b"{}")

    with patch.multiple(ref, PROJECT=root, SESSIONS=sessions, EXPECTED=expected, MANIFEST=manifest,
                        VERDICTS={}, _generate=generate, run=analyze):
        for stage in ("make", "run"):
            with patch.object(ref, stage, side_effect=RuntimeError("generation failed")):
                try:
                    ref.write(force=True)
                    check(False, "a failed freeze must stop")
                except RuntimeError:
                    check(snapshot(root) == before, "failed " + stage + " leaves the previous freeze and unrelated files intact")
        with patch.object(ref, "run", return_value=None):
            try:
                ref.write(force=True)
                check(False, "a missing table must stop publication")
            except RuntimeError:
                check(snapshot(root) == before, "a missing staged table leaves all targets untouched")
        ref.write(force=True)
        check(files(sessions) == ["keep.txt", "new.jsonl"] and files(expected) == ["keep.txt", "new.json"]
              and all((d / "keep.txt").read_bytes() == b"unrelated" for d in (sessions, expected)),
              "forced freeze prunes only obsolete generated files from the old manifest")
        lines = manifest.read_text(encoding="utf-8").splitlines()
        check((sessions / "new.jsonl").read_bytes() == b"session" and
              lines[3:] == [f"{ref.sha(p)}  {p.relative_to(root).as_posix()}" for p in (sessions / "new.jsonl", expected / "new.json")],
              "new manifest covers only the successfully staged outputs")


def research_suite(tmp, full=False):
    import research   # it needs numpy: tests/run.py gives this suite a Python that has it
    anti_leakage_checks(research)
    drift = tmp / "drift"
    drift_sessions(drift)
    tables = research.tables([drift])
    check({t["id"] for t in tables} == {"name:DRIFT0", "uuid:case1", "uuid:case2", "uuid:case3"}, "normalized Research IDs")
    check(len(tables) == 4 and all([w["t0"] for w in t["windows"]] == [60,70,120,130,180,190,240,250] for t in tables),
          "press exclusions are symmetric in all four orders")
    check(all(len(t["pairs"]) == 2 for t in tables), "both effort presses per session yield a clean pair")
    check_disjoint(tables)
    first = research.analyze_research([research.session(t) for t in tables], n_perm=50)["kinds"]["A"]["first_check"]
    check(first["status"] == "not_passed" and abs(first["balanced_acc_all_windows"] - .5) < .001,
          "identical signal with within-block drift stays at chance")
    log = drift / "Drift1.jsonl"
    (drift / "Duplicate.jsonl").write_bytes(log.read_bytes().replace(b"CASE1", b"case1"))
    check(research.tables([drift]) == tables, "incomplete mixed-case UUID duplicate cannot hide a complete Research session")
    spec = importlib.util.spec_from_file_location("reference_research", ROOT / "reference" / "research.py")
    ref_research = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(ref_research)
    freeze_checks(tmp, ref_research)

    protected = tmp / "protected"
    protected.mkdir()
    collision = protected / "a1.raw16"
    collision.write_bytes(b"existing")
    def tiny(folder):
        (folder / "a0.jsonl").write_bytes(b"first")
        (folder / "a1.raw16").write_bytes(b"last")
    with patch.object(ref_research, "_generate", tiny):
        try:
            ref_research.make(protected)
            refused = False
        except (SystemExit, FileExistsError):
            refused = True
        check(refused and collision.read_bytes() == b"existing" and files(protected) == ["a1.raw16"],
              "preflight refuses later waveform collisions before writing any sessions")
        paths = ref_research.make(protected, force=True)
        check(collision.read_bytes() == b"last" and paths == [protected / "a0.jsonl"], "explicit force replaces the targets")
    guard_manifest = tmp / "guard.sha256"
    guard_manifest.write_text("frozen\n", encoding="utf-8")
    orig_refs = (ref_research.MANIFEST, ref_research.SESSIONS, ref_research.EXPECTED, ref_research.make, ref_research.run)
    try:
        ref_research.MANIFEST, ref_research.SESSIONS, ref_research.EXPECTED = guard_manifest, tmp / "guard-s", tmp / "guard-e"
        ref_research.make, ref_research.run = (lambda folder: []), (lambda folder, out: None)
        try:
            ref_research.write()
            refused = False
        except SystemExit as exc:
            refused = "already frozen" in str(exc)
        check(refused and guard_manifest.read_text(encoding="utf-8") == "frozen\n" and not (tmp / "guard-s").exists(),
              "reference/research.py write() refuses to overwrite an existing freeze without force=True")
    finally:
        ref_research.MANIFEST, ref_research.SESSIONS, ref_research.EXPECTED, ref_research.make, ref_research.run = orig_refs

    sessions = ROOT / "recordings" / "research"
    if not sessions.is_dir() or not any(sessions.glob("*.jsonl")):
        sessions = tmp / "research-sessions"
        ref_research.make(sessions)

    frozen = {}
    for line in (ROOT / "reference" / "RESEARCH.sha256").read_text(encoding="utf-8").splitlines():
        if line.strip() and not line.startswith("#") and line.split()[0] not in ("old-analysis", "numpy", "python"):
            frozen[line.split(None, 1)[1].strip()] = line.split()[0]

    def frozen_file(rel):
        return (sessions / Path(rel).name) if rel.startswith("recordings/research/") else (ROOT / rel)

    def frozen_sha(p):
        data = p.read_bytes()
        if p.suffix in (".json", ".jsonl"):
            data = data.replace(b"\r\n", b"\n")
        return hashlib.sha256(data).hexdigest()

    changed = [name for name, digest in frozen.items()
               if not frozen_file(name).is_file() or frozen_sha(frozen_file(name)) != digest]
    check(len(frozen) == 133 and not changed,
          "the synthetic Research sessions and frozen results match RESEARCH.sha256: " + ", ".join(changed[:3]))
    expected = {p.stem: json.loads(p.read_text(encoding="utf-8")) for p in (ROOT / "reference" / "expected-research").glob("*.json")}

    def copies(folder, stems, exts=(".jsonl", ".raw16")):
        folder.mkdir()
        for stem in stems:
            for ext in exts:
                shutil.copyfile(sessions / (stem + ext), folder / (stem + ext))
        return folder

    def without_live(report):
        """Strips legacy v1-only keys if present."""
        out = json.loads(json.dumps(report))
        out["limits"].pop("sessions_for_a_live_model", None)
        for kind in out["kinds"].values():
            kind["first_check"].pop("phone_signals_only", None)
        return out

    def tool(folder, *more):
        """The tool run on a folder: its exit code, the report that is there afterwards, and all it printed, as lines."""
        r = subprocess.run([sys.executable, str(ROOT / "pc" / "research.py"), str(folder), "--out", str(tmp / "out"), *more], capture_output=True)
        return r.returncode, json.loads((tmp / "out" / "research.json").read_text(encoding="utf-8")), r.stdout.decode("utf-8").split("\n")

    if full:    # 1,000 relabellings, which is what the tool does when it is given no number
        want = expected["verdict-effect-1000"]
        code, made, said = tool(copies(tmp / "all", want["sessions"]))
        check(code == 0 and made == without_live(want["report"]) and said == want["text"] + [""],
              "the tool's verdict with 1,000 relabellings matches the frozen reference, value for value and line for line")
        return

    # The table: the stretches, the presses and the 22 signals of every clean 10-second window, from the core.
    listed = research.tables([sessions, tmp / "none", sessions])
    check_disjoint(listed)
    tables = {t["name"]: t for t in listed}
    wrong = sorted(name for name, table in expected.items() if not name.startswith("verdict-") and tables.get(name) != table)
    check(tables["odd"]["fault"] != "incomplete_recording", "an out-of-bounds row does not trigger overlap")
    signals = sum(len(w["features"]) for t in tables.values() for w in t["windows"])
    # Mirroring catches also removes windows on the partner side. Check the entire frozen feature count.
    frozen_signals = sum(len(w["features"]) for name, t in expected.items() if not name.startswith("verdict-") for w in t["windows"])
    check(len(listed) == 43 and not wrong and signals == frozen_signals > 0,
          "the core's table of each Research session matches the frozen reference, and a duplicate session counts once: "
          "%d sessions, %d signals, different: %s" % (len(tables), signals, ", ".join(wrong) or "none"))

    # Verdicts and structural checks across all quick scenarios.
    expected_statuses = {
        "effect": ("passed", "passed"),
        "nothing": ("not_passed", "collecting"),
        "few": ("provisional", "collecting"),
        "four": ("passed", "collecting"),
        "flat": ("provisional", "collecting"),
    }
    for name, want_ab in expected_statuses.items():
        want = expected["verdict-" + name]
        report = research.analyze_research([research.session(tables[n]) for n in want["sessions"]], n_perm=want["relabellings"])
        got_ab = tuple(report["kinds"][kind]["first_check"].get("status") for kind in ("A", "B"))
        check(got_ab == want_ab, "structural verdict for '%s' is %s (got %s)" % (name, "/".join(want_ab), "/".join(map(str, got_ab))))
        if name == "flat":
            kind = report["kinds"]["A"]
            check(not tables["flat"]["windows"] and kind["sessions_counted"] == 3
                  and {"id": "flat", "reason": "no_clean_windows"} in kind["sessions_not_counted"],
                  "flat waveform has no clean windows and cannot count toward a first check")
        check(json.loads(json.dumps(report)) == without_live(want["report"]) and research.research_text(report) == want["text"],
              "the verdict over the sessions of '%s' matches expected-research, value for value and line for line" % name)

    # Exercise the writer with synthetic packets or the local capture set.
    v2 = tmp / "v2"
    made = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", every_class(tmp), page.PACKAGE + ".Suites", str(ROOT), "research-files", str(v2)], capture_output=True)
    mine = json.loads(json.dumps(research.tables([v2])))
    kinds = [sorted({w["condition"] for w in t["windows"]}) for t in mine]
    check(made.returncode == 0 and [(t["kind"], t["fault"]) for t in mine] == [("A", None), ("B", "test_run")] and len(mine[0]["blocks"]) == 4
          and kinds[0] == ["effort", "usual"],
          "version 2's own Research A is counted, with clean windows of both kinds, and its short test run is left out")
    # The tool itself: it reads a folder, writes the report and prints its text.
    want = expected["verdict-nothing"]
    folder = copies(tmp / "nothing", want["sessions"])
    (folder / "a-sitting.jsonl").write_text('{"type": "start", "elapsed_ms": 0, "data": {"schema": 2}}\n{"type": "end", "elapsed_ms": 9, "data": {}}\n', encoding="utf-8")
    code, made, said = tool(folder, "--relabellings", "50")
    check(code == 0 and made == without_live(want["report"]) and said == want["text"] + [""],
          "the tool leaves a recording that is no Research session out, and writes and prints the verdict over the others")
    code, kept, said = tool(tmp / "none")
    check(code == 2 and kept == made and said == [""], "a folder that is not there is refused, and the report that is there stays")
    code, made, said = tool(copies(tmp / "empty", []))
    check(code == 0 and made["sessions_found"] == 0 and said == ["Έρευνα: δεν υπάρχει ακόμη καμία συνεδρία έρευνας.", ""]
          and research.tables([tmp / "none"]) == [], "with no Research session to read, the tool says that there is none yet, and with no folder at all there is no table")

    # Of two copies of a recording the whole one is taken, whichever folder comes first.
    half, whole = copies(tmp / "half", ["a0"], (".jsonl",)), copies(tmp / "whole", ["a0"])
    check(research.tables([half, whole]) == research.tables([whole, half]) == [tables["a0"]], "a copy without its waveform does not hide the whole copy")
    # Of two equal copies under two names the later file name is taken, as the first app does: the name decides the order of the sessions.
    twin, dash, part = copies(tmp / "twin", []), copies(tmp / "dash", []), copies(tmp / "part", [])
    for folder, name, exts in ((twin, "z-a0", (".jsonl", ".raw16")), (dash, "a0-copy", (".jsonl", ".raw16")), (part, "z-a0", (".jsonl",))):
        for ext in exts:
            shutil.copyfile(sessions / ("a0" + ext), folder / (name + ext))
    check(research.tables([whole, twin]) == research.tables([twin, whole, half]) == [dict(tables["a0"], name="z-a0")], "of two equal copies the one with the later name is listed")
    check(research.tables([whole, dash]) == research.tables([dash, whole]) == research.tables([whole, part]) == research.tables([part, whole]) == [tables["a0"]],
          "the names are compared as file names (a0.jsonl comes after a0-copy.jsonl), and a whole copy comes before a later name")

    # Another program holds a file for a moment: no table is printed, so no session is left out without a word.
    for ext in (".jsonl", ".raw16") if os.name == "nt" else ():
        import msvcrt
        with open(whole / ("a0" + ext), "rb") as held:
            held.seek(1)
            msvcrt.locking(held.fileno(), msvcrt.LK_NBLCK, 1000)
            r = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", str(page.engine()), page.PACKAGE + ".Cli", "research", str(whole)], capture_output=True)
            held.seek(1)
            msvcrt.locking(held.fileno(), msvcrt.LK_UNLCK, 1000)
        check(r.returncode != 0 and r.stdout == b"" and b"cannot be read now" in r.stderr, "a Research session whose file cannot be read now stops the command: " + ext)


def main():
    wanted = sys.argv[1:] or ["pull", "page", "research"]
    failed = False
    for name, suite in (("pull", pull_suite), ("page", page_suite), ("research", research_suite),
                        ("research-full", lambda tmp: research_suite(tmp, full=True))):
        if name not in wanted:
            continue
        global checks, failures
        checks = failures = 0
        started = time.time()
        tmp = Path(tempfile.mkdtemp(prefix="fw2-" + name + "-"))
        try:
            suite(tmp)
        finally:
            shutil.rmtree(tmp, ignore_errors=True)
        print("%-8s %s  (%d checks, %.1f s)" % (name, "FAIL" if failures else "PASS", checks, time.time() - started))
        failed = failed or failures > 0
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
