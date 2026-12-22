"""Copy closed recordings and their companions to the PC and renew the page.
  python pc/pull.py (--usb [--test] [--serial PHONE] | PHONE_FOLDER) [--to PC_FOLDER] [--data FOLDER] [--no-page]
The phone is read-only. Stage and verify both companions before publishing a closed log.
"""
import argparse
import errno
import hashlib
import json
import math
import os
import re
import shutil
import subprocess
import tempfile
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PC_FOLDER = ROOT / "recordings" / "v2"
TEST_FOLDER = ROOT / "recordings" / "v2-test"
LOCK = ".pull.lock"
EXTRAS = (".review.json", ".analysis.json", ".local_report.json")
PHONE_FOLDER = "/sdcard/Android/data/gr.fourthway.brainlink2%s/files/sessions"


class Folder:
    def __init__(self, path):
        self.path = Path(path)

    def names(self):
        return sorted(p.name for p in self.path.iterdir() if p.is_file())

    def sha256(self, name):
        return sha256(self.path / name)

    def exists(self, name):
        return (self.path / name).is_file()

    def tail(self, name, count=1 << 20):
        """The end of the file in whole lines: a piece of a line that starts before the tail is left out."""
        with open(self.path / name, "rb") as f:
            f.seek(0, os.SEEK_END)
            size = f.tell()
            f.seek(max(0, size - count - 1))   # one byte more: it tells whether the tail starts a line
            data = f.read()
        return data if size <= count + 1 else data[data.find(b"\n") + 1:] if b"\n" in data else b""

    def copy(self, name, target):
        shutil.copyfile(self.path / name, target)
        made = os.stat(self.path / name)
        os.utime(target, ns=(made.st_atime_ns, made.st_mtime_ns))   # the file's date goes with it, and nothing else


class Phone:
    def __init__(self, folder, adb=("adb",), limit=30, copy_limit=600):
        self.folder, self.adb, self.limit, self.copy_limit = folder, list(adb), limit, copy_limit

    def run(self, *words, limit=None):
        with tempfile.TemporaryFile() as out, tempfile.TemporaryFile() as err:
            try:
                code = subprocess.run(self.adb + list(words), stdin=subprocess.DEVNULL, stdout=out, stderr=err,
                                      timeout=limit or self.limit).returncode
            except subprocess.TimeoutExpired:
                raise OSError("the phone did not answer within %d s (adb %s)" % (limit or self.limit, words[0]))
            out.seek(0)
            err.seek(0)
            answer, complaint = out.read(), err.read()
        if code:
            raise OSError("adb %s failed: %s" % (words[0], (complaint or answer).decode("utf-8", "replace").strip()))
        return answer

    def shell(self, command, name):
        """Runs a command of the phone's shell on one file. The name is quoted: the phone's shell reads the line."""
        return self.run("shell", command % ("'" + (self.folder + "/" + name).replace("'", "'\\''") + "'"))

    def names(self):
        return sorted(line.strip() for line in self.shell("ls -1 %s", "").decode("utf-8", "replace").splitlines() if line.strip())

    def sha256(self, name):
        found = re.match(rb"[0-9a-f]{64}\b", self.shell("sha256sum %s", name))
        if not found:
            raise OSError("the phone gave no SHA-256 for " + name)
        return found.group().decode()

    def exists(self, name):
        answer = self.shell("[ -f %s ] && echo yes || echo no", name).strip()
        if answer not in (b"yes", b"no"):
            raise OSError("the phone did not say whether %s is there" % name)
        return answer == b"yes"

    def tail(self, name, count=1 << 20):
        data = self.shell("tail -c " + str(count + 1) + " %s", name)
        return data if len(data) <= count else data[data.find(b"\n") + 1:] if b"\n" in data else b""

    def copy(self, name, target):
        self.run("pull", "-a", self.folder + "/" + name, str(target), limit=self.copy_limit)   # -a: the file's date goes with it


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            h.update(block)
    return h.hexdigest()


def number(word):
    """A number as the core takes it: NaN, Infinity and a number too large to hold are refused."""
    value = float(word)
    if not math.isfinite(value):
        raise ValueError(word + " is not a number of JSON")
    return int(word) if word.lstrip("-").isdigit() else value


def end_data(tail):
    blank = "".join(map(chr, range(33)))   # the core counts every byte up to the space as blank
    lines = [line.strip(blank) for line in tail.decode("utf-8", "replace").split("\n")]
    last = next((line for line in reversed(lines) if line), "")
    try:
        record, _ = json.JSONDecoder(parse_constant=number, parse_float=number, parse_int=number).raw_decode(last)
    except (ValueError, RecursionError):
        return None
    if (isinstance(record, dict) and record.get("type") == "end" and "elapsed_ms" in record
            and isinstance(record.get("data"), dict)):
        return record["data"]


def closed(tail):
    return end_data(tail) is not None


def only_one(to):
    held = open(to / LOCK, "a+b")
    try:
        held.seek(0)
        if os.name == "nt":
            import msvcrt
            msvcrt.locking(held.fileno(), msvcrt.LK_NBLCK, 1)
        else:
            import fcntl
            fcntl.flock(held, fcntl.LOCK_EX | fcntl.LOCK_NB)
        return held
    except OSError:
        held.close()
        return None


def differs(source, name, to, say):
    target = to / name
    if target.exists() and sha256(target) != source.sha256(name):
        say("REFUSED %s: the PC already has a different file with this name. Nothing was overwritten." % name)
        return True
    return False


def stage(source, name, to, say):
    """A checked copy of one file under a name of its own. Returns its path, or None after saying why."""
    part = to / ("%s.%d.part" % (name, os.getpid()))
    try:
        source.copy(name, part)
        if sha256(part) != source.sha256(name):
            say("REFUSED %s: the copy does not match the phone's SHA-256. The copy was removed." % name)
        elif name.endswith(".jsonl") and not closed(Folder(to).tail(part.name)):
            say("REFUSED %s: the file changed on the phone during the pull and its copy has no end record. The copy was removed." % name)
        else:
            return part
    except OSError as error:
        say("REFUSED %s: %s" % (name, error))
    discard(part, say)
    return None


def discard(file, say):
    try:
        if file.exists():
            file.unlink()
    except OSError as error:
        say("        %s could not be removed: %s" % (file.name, error))


def place(part, target):
    """Gives a checked copy its final name in a way that fails when the name exists: nothing is ever replaced."""
    if os.name == "nt":
        os.rename(part, target)
    else:
        try:
            os.link(part, target)
        except OSError as error:
            if error.errno not in (errno.EPERM, errno.EOPNOTSUPP, errno.EXDEV):
                raise
            stamp = part.stat()
            fd = os.open(target, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o644)
            try:
                with os.fdopen(fd, "wb") as out, part.open("rb") as src:
                    shutil.copyfileobj(src, out)
                os.utime(target, ns=(stamp.st_atime_ns, stamp.st_mtime_ns))
            except BaseException:
                target.unlink()
                raise


def take(source, stem, to, say):
    """One closed recording. Returns "taken", "same" or "refused"."""
    name, wave = stem + ".jsonl", stem + ".raw16"
    # The waveform is looked for now and not in the listing: it may have come after the listing was read.
    files = [n for n in (wave, name) if n == name or source.exists(n)]
    if wave not in files and (to / wave).exists() and not (to / name).exists():
        say("REFUSED %s: the PC has a waveform with this name and the phone has none. Nothing was copied." % name)
        return "refused"
    if any([differs(source, n, to, say) for n in files]):   # a name that is taken: nothing of it is copied
        return "refused"
    parts, placed, whole = {}, [], False
    try:
        for n in files:
            if not (to / n).exists():
                parts[n] = stage(source, n, to, say)
                if parts[n] is None:
                    return "refused"   # nothing has a final name yet
        data = end_data(Folder(to).tail(parts.get(name, to / name).name))
        bad = data is None
        if not bad and data.get("raw_complete") is True:
            keys = ("raw_file_bytes", "raw_samples_persisted", "raw_samples_total")
            bad = any(type(data[k]) is not int or data[k] < 0 for k in keys if k in data)
            if not bad:
                size, persisted, total = map(data.get, keys)
                samples = persisted if persisted is not None else total
                want = size if size is not None else (2 * samples if samples is not None else None)
                have = parts.get(wave, to / wave).stat().st_size if wave in files else 0
                bad = have != want or have % 2 != 0 or any(have != 2 * n for n in (persisted, total) if n is not None)
        if bad:
            raise OSError("invalid end record or missing or wrong-sized waveform")
        for n, part in parts.items():   # the waveform first
            try:
                place(part, to / n)
                placed.append(n)
            except FileExistsError:   # it came here during the copy
                if differs(source, n, to, say):
                    return "refused"
        whole = True
        return "taken" if placed else "same"
    finally:
        if not whole and wave in placed:
            say("        %s, placed a moment ago, is removed again." % wave)
            discard(to / wave, say)
        for part in parts.values():
            if part is not None:
                discard(part, say)


def pull_extras(source, stem, to, say):
    refused = 0
    for ext in EXTRAS:
        name = stem + ext
        try:
            if not source.exists(name):
                continue
            want, target = source.sha256(name), to / name
            if target.exists():
                if sha256(target) == want:
                    continue
                target = to / ("%s.%s%s" % (stem, want[:8], ext))
                if target.exists() and sha256(target) == want:
                    continue
            part = stage(source, name, to, say)
            if part is None:
                refused += 1
                continue
            try:
                if sha256(part) != want:
                    raise OSError("the companion changed during the pull")
                place(part, target)
                say("extra   %s" % target.name)
            except FileExistsError:
                if sha256(target) != want:
                    raise
            finally:
                discard(part, say)
        except OSError as error:
            say("REFUSED %s: %s" % (name, error))
            refused += 1
    return refused


def pull(source, to, say=print):
    """Takes every closed recording that is not on the PC yet. Returns the counts, or None when another pull holds the folder."""
    to = Path(to)
    to.mkdir(parents=True, exist_ok=True)
    counts = {"taken": 0, "same": 0, "open": 0, "refused": 0}
    held = only_one(to)
    if held is None:
        say("REFUSED: another pull is writing to %s. Nothing was copied." % to)
        return None
    try:
        for name in source.names():
            if "/" in name or "\\" in name or ".." in name or Path(name).name != name:
                say("REFUSED unsafe file name")
                counts["refused"] += 1
                continue
            if not name.endswith(".jsonl") or name == ".jsonl":
                continue
            stem = name[:-6]
            try:
                result = take(source, stem, to, say) if closed(source.tail(name)) else "open"
                if result in ("taken", "same"):
                    counts["refused"] += pull_extras(source, stem, to, say)
            except OSError as error:   # one recording that cannot be read or placed does not stop the others
                say("REFUSED %s: %s" % (name, error))
                result = "refused"
            if result == "open":
                say("open    %s: no end record yet, not taken" % stem)
            elif result == "taken":
                say("taken   %s" % stem)
            counts[result] += 1
    finally:
        held.close()
    say("pull: %(taken)d taken, %(same)d already here, %(open)d not closed yet, %(refused)d refused" % counts)
    return counts


def asked(words=None):
    ap = argparse.ArgumentParser(description="Copy closed recordings from the phone to the PC.")
    ap.add_argument("phone_folder", nargs="?", help="a folder of this PC that holds the phone's files")
    ap.add_argument("--usb", action="store_true", help="read the phone itself over USB")
    ap.add_argument("--test", action="store_true", help="with --usb: the recordings of the test build, kept apart")
    ap.add_argument("--serial", help="with --usb: which phone, when more than one is connected")
    ap.add_argument("--adb", default="adb", help="with --usb: the adb program (default adb)")
    ap.add_argument("--to", help="the PC folder (default recordings/v2, with --test recordings/v2-test)")
    ap.add_argument("--data", help="where the summaries and the page go (default data, with --test or --to none)")
    ap.add_argument("--no-page", action="store_true", help="do not renew the summaries and the page")
    args = ap.parse_args(words)
    if args.usb == bool(args.phone_folder):
        ap.error("name a folder of this PC, or --usb for the phone itself")
    if args.test and not args.usb:
        ap.error("--test goes with --usb")
    test = args.test
    if args.usb:
        source = Phone(PHONE_FOLDER % (".test" if test else ""), [args.adb] + (["-s", args.serial] if args.serial else []))
    elif Path(args.phone_folder).is_dir():
        source = Folder(args.phone_folder)
    else:
        sys.exit("no such folder: " + args.phone_folder)
    to = Path(args.to or (TEST_FOLDER if test else PC_FOLDER))
    return source, to, None if args.no_page or ((test or args.to) and not args.data) else Path(args.data or ROOT / "data")


def main():
    source, to, data = asked()
    try:
        counts = pull(source, to)
    except OSError as error:   # the list of the phone's files could not be read
        sys.exit("The phone could not be read: %s\nNothing was copied." % error)
    if counts is None:
        sys.exit(1)   # the other pull renews the page
    if data is not None:
        sys.path.insert(0, str(Path(__file__).resolve().parent))
        import page
        print("page: " + str(page.build([to] if getattr(source, "folder", "") == PHONE_FOLDER % ".test" else [ROOT / "recordings" / "old-app", to], data)))
    sys.exit(1 if counts["refused"] else 0)


if __name__ == "__main__":
    main()
