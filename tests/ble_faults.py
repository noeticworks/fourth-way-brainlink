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
            "ScanCallback": "package android.bluetooth.le; public class ScanCallback { public void onScanResult(int type, ScanResult result) {} }",
            # A radio that hears what the check says: enough of Android for one search.
            "ScanResult": """package android.bluetooth.le;
                public class ScanResult {
                    final android.bluetooth.BluetoothDevice device; final ScanRecord record;
                    public ScanResult(String address, String name) { device = new android.bluetooth.BluetoothDevice(address); record = new ScanRecord(name); }
                    public android.bluetooth.BluetoothDevice getDevice() { return device; }
                    public ScanRecord getScanRecord() { return record; }
                }""",
            "ScanRecord": """package android.bluetooth.le;
                public class ScanRecord { final String name; ScanRecord(String name) { this.name = name; } public String getDeviceName() { return name; } }""",
            "ScanFilter": """package android.bluetooth.le;
                public class ScanFilter { public static class Builder {
                    public Builder setServiceUuid(android.os.ParcelUuid id) { return this; }
                    public Builder setDeviceName(String name) { return this; }
                    public ScanFilter build() { return new ScanFilter(); } } }""",
            "ScanSettings": """package android.bluetooth.le;
                public class ScanSettings { public static class Builder {
                    public Builder setScanMode(int mode) { return this; }
                    public ScanSettings build() { return new ScanSettings(); } } }""",
            "BluetoothLeScanner": """package android.bluetooth.le;
                public class BluetoothLeScanner {
                    public static ScanCallback on;
                    public void startScan(java.util.List<ScanFilter> filters, ScanSettings settings, ScanCallback heard) { on = heard; }
                    public void stopScan(ScanCallback heard) {}
                }""",
            "BluetoothManager": "package android.bluetooth; public class BluetoothManager { public BluetoothAdapter getAdapter() { return new BluetoothAdapter(); } }",
            "BluetoothAdapter": """package android.bluetooth;
                public class BluetoothAdapter {
                    public boolean isEnabled() { return true; }
                    public android.bluetooth.le.BluetoothLeScanner getBluetoothLeScanner() { return new android.bluetooth.le.BluetoothLeScanner(); }
                }""",
            "BluetoothDevice": """package android.bluetooth;
                public class BluetoothDevice {
                    public static String joined;
                    final String address;
                    public BluetoothDevice(String address) { this.address = address; }
                    public String getAddress() { return address; }
                    public BluetoothGatt connectGatt(android.content.Context c, boolean auto, BluetoothGattCallback heard, int transport) { joined = address; return null; }
                }""",
            "ParcelUuid": "package android.os; public class ParcelUuid { public ParcelUuid(java.util.UUID id) {} }",
            "Looper": "package android.os; public class Looper { public static Looper getMainLooper() { return null; } }",
            "Handler": """package android.os;
                public class Handler {
                    public static final java.util.List<Runnable> later = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
                    public Handler(Looper looper) {}
                    public boolean postDelayed(Runnable work, long ms) { later.add(work); return true; }
                }""",
            "BleFirst": """package gr.fourthway.brainlink2;
                import android.bluetooth.*;
                import android.bluetooth.le.*;
                import android.os.Handler;
                public class BleFirst {
                    static volatile long now;
                    static RecordingThread thread;
                    static LiveSuite.Rig rig;
                    static Ble radio;

                    static void settle() throws Exception {
                        for (int i = 0; i < 3; i++) {   // an answer may hand on another
                            java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
                            thread.post(done::countDown);
                            if (!done.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("recording thread stands");
                        }
                    }
                    static void hear(long at, String address, String name) throws Exception {
                        now = at;
                        BluetoothLeScanner.on.onScanResult(1, new ScanResult(address, name));
                        settle();
                    }
                    static void search() throws Exception {
                        now = 0;
                        Handler.later.clear();
                        BluetoothDevice.joined = null;
                        rig = new LiveSuite.Rig(new java.io.File("."), 0);
                        rig.known = false;
                        rig.link.connect(0);
                        thread = new RecordingThread(() -> now, rig.link);
                        radio = new Ble(new android.content.Context(), () -> now);
                        radio.attach(rig.link, thread);
                        thread.start();
                    }
                    static void is(Link.State state, String address, String what) throws Exception {
                        java.lang.reflect.Field f = Ble.class.getDeclaredField("address");
                        f.setAccessible(true);
                        if (rig.link.state() != state || !address.equals(f.get(radio))) throw new AssertionError(what + ": " + rig.link.state() + " " + f.get(radio));
                    }
                    public static void main(String[] args) {
                        try { run(); } catch (Throwable failed) { failed.printStackTrace(); System.exit(1); }   // the recording thread would keep a failed check alive
                    }
                    static void run() throws Exception {
                        android.content.Context.system = new BluetoothManager();
                        search();
                        radio.scan();
                        hear(500, "watch", null);
                        is(Link.State.SCANNING, "paired", "a nameless device is not taken at once");
                        hear(1200, "headset", "BrainLink_Pro");
                        is(Link.State.CONNECTING, "headset", "the headset that comes after it is");
                        thread.quit();

                        search();
                        radio.scan();
                        hear(500, "unnamed", null);   // reported once and never again
                        now = 3000;
                        for (Runnable work : new java.util.ArrayList<>(Handler.later)) work.run();
                        settle();
                        is(Link.State.CONNECTING, "unnamed", "with no named one near, the first device heard is taken after 3 s");
                        thread.quit();

                        search();
                        radio.open(rig.attempt);   // the remembered headset: its address decides, never its name
                        hear(10, "watch", "BrainLink_Pro");
                        if (BluetoothDevice.joined != null) throw new AssertionError("another unit joined");
                        hear(20, "paired", null);
                        if (!"paired".equals(BluetoothDevice.joined)) throw new AssertionError("the remembered headset waits for a name");
                        thread.quit();
                    }
                }""",
            "BluetoothGattCallback": "package android.bluetooth; public class BluetoothGattCallback {}",
            "Context": """package android.content;
                public class Context {
                    public static Object system;
                    public Context getApplicationContext() { return this; }
                    public SharedPreferences getSharedPreferences(String key, int mode) {
                        return (SharedPreferences)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                            new Class[]{SharedPreferences.class}, (p,m,a) -> "paired");
                    }
                    public Object getSystemService(Class<?> type) {
                        if (system == null) throw new IllegalStateException("Binder");
                        return system;
                    }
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
        if subprocess.run(["java", "-cp", cp, "gr.fourthway.brainlink2.BleFirst"]).returncode:
            failed.append("first pairing")
        if failed:
            sys.exit("BLE failed: " + ", ".join(failed))
        print("BLE PASS (5 checks)")


if __name__ == "__main__":
    main()
