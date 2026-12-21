"""Run the Android BLE fault checks and History cache checks against the SDK on the PC."""
import os
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from app.build import sdk


def main():
    jar, _ = sdk()
    classes = os.environ.get("FW2_CLASSES")
    with tempfile.TemporaryDirectory() as tmp:
        ready = classes and all((Path(classes) / "gr/fourthway/brainlink2" / c).is_file()
                                for c in ("Link.class", "LiveSuite$Rig.class", "RecordingThread.class"))
        cp = os.pathsep.join(map(str, (tmp, classes, jar) if ready else (tmp, jar)))
        javac = ["javac", "-encoding", "UTF-8", "--release", "8", "-nowarn", "-cp", cp, "-d", tmp]
        sources = [] if ready else [p for d in ("core", "app", "tests") for p in sorted((ROOT / d).glob("*.java"))]
        # The SDK's callback constructors throw "Stub!" on a desktop JVM.
        stubs = {
            "ScanCallback": "package android.bluetooth.le; public class ScanCallback {}",
            "BluetoothGattCallback": "package android.bluetooth; public class BluetoothGattCallback {}",
            "Context": """package android.content;
                public class Context {
                    public Context getApplicationContext() { return this; }
                    public SharedPreferences getSharedPreferences(String key, int mode) {
                        return (SharedPreferences)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                            new Class[]{SharedPreferences.class}, (p,m,a) -> "paired");
                    }
                    public Object getSystemService(Class<?> type) { throw new IllegalStateException("Binder"); }
                }""",
            "BluetoothGatt": """package android.bluetooth;
                public class BluetoothGatt {
                    public boolean discoverServices() { throw new IllegalStateException("GATT"); }
                }""",
            "BleFaults": """package gr.fourthway.brainlink2;
                import android.bluetooth.BluetoothGatt;
                import java.lang.reflect.*;
                public class BleFaults {
                    public static void main(String[] args) throws Exception {
                        LiveSuite.Rig rig = new LiveSuite.Rig(new java.io.File("."),0);
                        rig.link.keep(true,0);
                        rig.link.subscribed(rig.attempt,0);
                        RecordingThread thread = new RecordingThread(() -> 0,rig.link);
                        Ble radio = new Ble(android.content.Context.class.getDeclaredConstructor().newInstance(),() -> 0);
                        radio.attach(rig.link,thread);
                        String op = args[0];
                        if (op.equals("look")) radio.open(rig.attempt);
                        else if (op.equals("join")) {
                            Method join = Ble.class.getDeclaredMethod("join",int.class);
                            join.setAccessible(true);
                            join.invoke(radio,rig.attempt);
                        } else {
                            Class<?> heard = Class.forName(Ble.class.getName()+"$Heard");
                            Constructor<?> ctor = heard.getDeclaredConstructor(Ble.class,int.class);
                            ctor.setAccessible(true);
                            Object callback = ctor.newInstance(radio,rig.attempt);
                            Method change = heard.getDeclaredMethod("onConnectionStateChange",BluetoothGatt.class,int.class,int.class);
                            change.setAccessible(true);
                            BluetoothGatt source = BluetoothGatt.class.getDeclaredConstructor().newInstance();
                            Field current = Ble.class.getDeclaredField("gatt");
                            current.setAccessible(true);
                            current.set(radio,source);
                            change.invoke(callback,op.equals("stale") ? BluetoothGatt.class.getDeclaredConstructor().newInstance() : source,0,2);
                        }
                        boolean[] alive = {false};
                        thread.post(() -> alive[0] = true);
                        thread.start();
                        thread.quit();
                        if (!alive[0]) throw new AssertionError("recording thread died during " + op);
                        if (op.equals("stale") ? rig.link.state() != Link.State.STREAMING
                            : rig.link.state() != Link.State.RECONNECTING || rig.link.due() != 2500)
                            throw new AssertionError(op);
                    }
                }""",
        }
        files = []
        for name, source in stubs.items():
            path = Path(tmp, name + ".java")
            path.write_text(source, encoding="utf-8")
            if name == "BleFaults":
                sources.append(path)
            else:
                files.append(path)
        # Use the real Android classes for both checks. The generated icon ID is unused here.
        icon = Path(tmp, "R.java")
        icon.write_text("package gr.fourthway.brainlink2; class R { static class drawable { static int note; } }")
        subprocess.run([*javac, *sources, icon, *sorted((ROOT / "app/android").glob("*.java")),
                        ROOT / "tests/android/HistoryCacheTest.java"], check=True)
        subprocess.run(["java", "-cp", cp, "gr.fourthway.brainlink2.HistoryCacheTest", tmp], check=True)
        # Stub only the BLE calls at runtime.
        subprocess.run([*javac, *files], check=True)
        failed = [op for op in ("look", "join", "callback", "stale")
                  if subprocess.run(["java", "-cp", cp, "gr.fourthway.brainlink2.BleFaults", op]).returncode]
        if failed:
            sys.exit("BLE failed: " + ", ".join(failed))
        print("BLE PASS (4 checks)")


if __name__ == "__main__":
    main()
