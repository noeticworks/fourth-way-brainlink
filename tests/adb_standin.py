"""A stand-in for adb in the suite "pull": it answers the few calls of pc/pull.py from a folder of this PC.

  python tests/adb_standin.py <folder> <mode> <adb words ...>

The folder stands at /phone. Modes: "ok"; "hang" never answers a sha256sum; "hold" does not either, and
leaves a helper behind that keeps its output open, as adb's own server may; "hangpull" never finishes a copy;
"mute" answers nothing when asked whether a file is there; "gone" is a phone that is not there.
"""
import hashlib
import shlex
import shutil
import subprocess
import sys
import time
from pathlib import Path


def main():
    folder, mode, verb, *rest = sys.argv[1:]
    if mode == "gone":
        sys.exit("adb: no devices/emulators found")

    def local(remote):
        return Path(folder) / remote[len("/phone/"):]

    out = sys.stdout.buffer
    if verb == "pull":   # pull [-a] <phone file> <PC file>; with -a the file's date goes with it
        if mode == "hangpull":
            time.sleep(20)
        (shutil.copy2 if rest[0] == "-a" else shutil.copyfile)(local(rest[-2]), rest[-1])
        return
    words = shlex.split(rest[0])   # the phone's shell reads the line
    if words[0] == "ls":
        out.write("".join(p.name + "\n" for p in sorted(local(words[2]).iterdir())).encode("utf-8"))
    elif words[0] == "sha256sum":
        if mode == "hold":
            subprocess.Popen([sys.executable, "-c", "import time; time.sleep(12)"])   # it holds this call's output open
        if mode in ("hang", "hold"):
            time.sleep(20)
        out.write(("%s  %s\n" % (hashlib.sha256(local(words[1]).read_bytes()).hexdigest(), words[1])).encode("utf-8"))
    elif words[0] == "tail":
        out.write(local(words[3]).read_bytes()[-int(words[2]):])
    elif words[0] == "[":
        if mode != "mute":
            out.write(b"yes\n" if local(words[2]).is_file() else b"no\n")
    else:
        sys.exit("the stand-in does not know: " + rest[0])


if __name__ == "__main__":
    main()
