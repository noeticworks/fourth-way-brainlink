"""Builds both apps with one command, from the Android SDK and a JDK, without Gradle (the first app's way).

  python app/build.py              build/apk/fourth-way-2.apk        the app, gr.fourthway.brainlink2
                                   build/apk/fourth-way-2-test.apk   the test build, gr.fourthway.brainlink2.test
  python app/build.py --new-key    also makes the signing key when there is none yet

The two differ only in the manifest: the test build has its own package name, name and icon, so it
installs beside the app and cannot be taken for it. The classes are the same, compiled once: the
service asks for its package name and gives the test build a stand-in headset.

After the build each file is read back, and the script stops unless it has its package name and
the nine permissions of the plan, and no other, and the reminders' receiver as planned.
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
APP = "gr.fourthway.brainlink2"
PERMISSIONS = sorted("android.permission." + p for p in (
    "BLUETOOTH_SCAN", "BLUETOOTH_CONNECT", "VIBRATE", "WAKE_LOCK", "FOREGROUND_SERVICE",
    "FOREGROUND_SERVICE_CONNECTED_DEVICE", "POST_NOTIFICATIONS", "RECEIVE_BOOT_COMPLETED", "INTERNET"))
TEST = (('android:label="Τέταρτος Δρόμος 2"', 'android:label="ΤΔ2 ΔΟΚΙΜΗ"'), ('"@drawable/icon"', '"@drawable/icon_test"'))


def sdk():
    """The platform's android.jar and the folder of the build tools."""
    home = Path.home()
    for place in (os.environ.get("ANDROID_SDK_ROOT"), os.environ.get("ANDROID_HOME"), home / "tools" / "android-sdk",
                  home / "AppData" / "Local" / "Android" / "Sdk", home / "Android" / "Sdk"):
        if place and (Path(place) / "platforms/android-35/android.jar").is_file() and (Path(place) / "build-tools/35.0.0/lib/d8.jar").is_file():
            return Path(place) / "platforms/android-35/android.jar", Path(place) / "build-tools/35.0.0"
    sys.exit("The Android SDK with platform 35 and build tools 35.0.0 was not found. Set ANDROID_HOME to its folder.")


def run(*command, **more):
    done = subprocess.run([str(c) for c in command], capture_output=True, text=True, encoding="utf-8", errors="replace", **more)
    if done.returncode:
        sys.exit("%s failed:\n%s%s" % (Path(str(command[0])).name, done.stdout, done.stderr))
    return done.stdout


def as_test(manifest):
    for old, new in TEST:
        if manifest.count(old) != 1:
            sys.exit("%s is not in the manifest exactly once" % old)
        manifest = manifest.replace(old, new)
    return manifest


def check(aapt2, apk, package, version):
    """Checks the package, version, permissions and reminders receiver in the finished APK."""
    badging = run(aapt2, "dump", "badging", apk)
    name = re.search(r"package: name='([^']+)'", badging).group(1)
    if not re.search(rf"^package: .*\bversionName='{re.escape(version)}'", badging, re.M):
        sys.exit(f"{apk.name}: expected versionName {version}")
    asked = sorted(re.findall(r"uses-permission: name='([^']+)'", badging))
    debuggable = "application-debuggable" in badging   # the test build only, so that a gate can read and damage its own files with run-as
    if name != package or asked != PERMISSIONS or debuggable != package.endswith(".test"):
        sys.exit("%s is not as planned: package %s, debuggable %s, permissions %s" % (apk.name, name, debuggable, ", ".join(asked)))
    # One unexported reminders receiver for boot, app updates and its own alarm.
    receivers = run(aapt2, "dump", "xmltree", "--file", "AndroidManifest.xml", apk).split("E: receiver")[1:]
    names = re.findall(r':name\([^)]*\)="([^"]+)"', receivers[0]) if len(receivers) == 1 else []   # its class, then its actions
    # The renamed test build holds the class's full name, the app its short one.
    if (names[:1] not in ([".ReminderReceiver"], [APP + ".ReminderReceiver"]) or not re.search(r":exported\([^)]*\)=false", receivers[0])
            or sorted(names[1:]) != sorted(("android.intent.action.BOOT_COMPLETED", "android.intent.action.MY_PACKAGE_REPLACED", APP + ".REMINDER"))):
        sys.exit("%s: the reminders' receiver is not as planned: %d receivers, names %s" % (apk.name, len(receivers), ", ".join(names)))


def versioned_manifest(manifest):
    match = re.search(r'android:versionName="([^"]+)"', manifest)
    if not match:
        sys.exit("Missing android:versionName in app/AndroidManifest.xml")
    version = match.group(1)
    try:
        sha = subprocess.check_output(["git", "rev-parse", "--short", "HEAD"], cwd=ROOT, stderr=subprocess.DEVNULL, text=True).strip()
        if sha:
            version += "-" + sha
            if subprocess.check_output(["git", "status", "--porcelain"], cwd=ROOT, stderr=subprocess.DEVNULL, text=True).strip():
                version += "-dirty"
    except (OSError, subprocess.CalledProcessError):
        pass
    return manifest[:match.start(1)] + version + manifest[match.end(1):], version


def main():
    manifest, version = versioned_manifest((ROOT / "app" / "AndroidManifest.xml").read_text(encoding="utf-8"))
    jar, tools = sdk()
    exe = ".exe" if os.name == "nt" else ""
    aapt2, zipalign, signer = tools / ("aapt2" + exe), tools / ("zipalign" + exe), tools / "lib" / "apksigner.jar"
    key = Path(os.environ.get("LOCALAPPDATA") or Path.home() / ".config") / "FourthWay2" / "local-debug.p12"
    env = dict(os.environ, FW2_STORE="android")
    if not key.exists():
        # An app signed with another key cannot be installed over the one on the phone, and removing
        # that one would take its recordings with it. So a new key is made only when asked for.
        if "--new-key" not in sys.argv[1:]:
            sys.exit("The signing key is missing: %s\nRestore it, or for the very first build run again with --new-key." % key)
        key.parent.mkdir(parents=True, exist_ok=True)
        run("keytool", "-genkeypair", "-alias", "fw2", "-keystore", key, "-storetype", "PKCS12", "-storepass:env", "FW2_STORE",
            "-keyalg", "RSA", "-keysize", "2048", "-validity", "3650", "-dname", "CN=Fourth Way 2 Local", env=env)
    out = ROOT / "build" / "apk"
    out.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="fw2-build-") as work:
        w = Path(work)
        run(aapt2, "compile", "--dir", ROOT / "app" / "res", "-o", w / "res.zip")
        dex = None
        for name, text, rename in (("fourth-way-2", manifest, []), ("fourth-way-2-test", as_test(manifest), ["--rename-manifest-package", APP + ".test"])):
            d = w / name
            d.mkdir()
            (d / "AndroidManifest.xml").write_text(text, encoding="utf-8")
            run(aapt2, "link", "-I", jar, "--manifest", d / "AndroidManifest.xml", *rename, *(["--debug-mode"] if rename else []),
                "--java", d / "gen", "-o", d / "app.apk", w / "res.zip")
            if dex is None:   # the classes, once: the core, the deciding parts of the app, and the Android side
                sources = [p for part in ("core", "app", "app/android") for p in sorted((ROOT / part).glob("*.java"))]
                (w / "classes").mkdir()
                run("javac", "-encoding", "UTF-8", "--release", "8", "-Xlint:-options", "-nowarn", "-classpath", jar,
                    "-d", w / "classes", *sources, *sorted((d / "gen").rglob("*.java")))
                with zipfile.ZipFile(w / "classes.jar", "w") as packed:
                    for f in (w / "classes").rglob("*.class"):
                        packed.write(f, f.relative_to(w / "classes").as_posix())
                run("java", "-cp", tools / "lib" / "d8.jar", "com.android.tools.r8.D8", "--min-api", "31", "--lib", jar, "--output", w, w / "classes.jar")
                dex = w / "classes.dex"
            with zipfile.ZipFile(d / "app.apk", "a") as apk:
                apk.write(dex, "classes.dex", compress_type=zipfile.ZIP_DEFLATED)
            run(zipalign, "-f", "4", d / "app.apk", d / "aligned.apk")
            run("java", "-jar", signer, "sign", "--ks", key, "--ks-key-alias", "fw2", "--ks-pass", "env:FW2_STORE",
                "--out", d / "signed.apk", d / "aligned.apk", env=env)
            run("java", "-jar", signer, "verify", d / "signed.apk")
            check(aapt2, d / "signed.apk", APP + (".test" if rename else ""), version)
            shutil.copyfile(d / "signed.apk", out / (name + ".apk"))
            print(out / (name + ".apk"))


if __name__ == "__main__":
    main()
