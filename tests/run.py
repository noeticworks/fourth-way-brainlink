"""Compiles the core, the app's plain Java and the tests with one javac and runs the suites.

  python tests/run.py            all suites
  python tests/run.py engine     one suite

The suites of the PC tools ("pull", "page" and "research") are in pc_suite.py. Each of them runs as a
process of its own beside the Java suites, and what each printed is shown when all have ended. The
suite "research" needs numpy: it runs with this Python when it has numpy, otherwise with py -3.12.

Class files go to build/ (not kept in version control).
"""
import os
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BUILD = ROOT / "build" / "classes"


def with_numpy():
    """A Python that has numpy, which the Research statistics need."""
    for python in ([sys.executable], ["py", "-3.12"]):
        try:
            if subprocess.run(python + ["-c", "import numpy"], capture_output=True).returncode == 0:
                return python
        except OSError:
            pass
    sys.exit("the suite research needs numpy: neither this Python nor py -3.12 has it")


def main():
    started = time.time()
    shutil.rmtree(BUILD, ignore_errors=True)
    BUILD.mkdir(parents=True, exist_ok=True)
    # The core and the deciding parts of the app are compiled with no Android and no library on the
    # class path: they must stand alone.
    sources = [str(p) for part in ("core", "app", "tests") for p in sorted((ROOT / part).glob("*.java"))]
    c = subprocess.run(["javac", "-encoding", "UTF-8", "--release", "8", "-Xlint:-options", "-nowarn",
                        "-d", str(BUILD), *sources], capture_output=True, text=True)
    if c.returncode:
        sys.exit("javac failed:\n" + c.stdout + c.stderr)
    wanted = sys.argv[1:]
    unknown = [name for name in wanted if name not in ("frames", "seconds", "engine", "recorder", "today", "practice", "live", "journal", "inspector", "insights", "ai", "size", "pull", "page", "research")]
    if unknown:
        sys.exit("no such suite: " + ", ".join(unknown))
    pc = [name for name in wanted if name in ("pull", "page", "research")]
    java = [name for name in wanted if name not in pc]
    commands = []
    if java or not wanted:
        commands.append(["java", "-Dfile.encoding=UTF-8", "-cp", str(BUILD), "gr.fourthway.brainlink2.Suites", str(ROOT), *java])
    # The page's engine is the core that was compiled a moment ago: one javac for the whole run.
    commands += [(with_numpy() if name == "research" else [sys.executable]) + [str(ROOT / "tests" / "pc_suite.py"), name]
                 for name in (pc if wanted else ["pull", "page", "research"])]
    running = []
    for command in commands:
        printed = tempfile.TemporaryFile()
        running.append((subprocess.Popen(command, stdout=printed, stderr=subprocess.STDOUT, env=dict(os.environ, FW2_CLASSES=str(BUILD))), printed))
    failed = 0
    for process, printed in running:
        failed |= process.wait()
        printed.seek(0)
        sys.stdout.buffer.write(printed.read())
        sys.stdout.flush()
        printed.close()
    print("whole run, with the compile: %.1f s" % (time.time() - started))
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
