package gr.fourthway.brainlink2;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import java.util.Arrays;
import java.util.UUID;

/**
 * The Bluetooth side of the link. It does what Link tells it and hands every answer to the
 * recording thread, also an immediate failure: it never calls the link from inside one of the
 * link's calls. The steps are the first app's (its Headband): connect, find the data channel,
 * switch its notifications on, ask for the fast connection, and give every packet its time of
 * arrival in the Bluetooth callback itself. Every field but the address is touched on the
 * recording thread only.
 *
 * A headset is connected as a search just gave it, never by its bare address. Measured on the
 * Motorola on 6 Dec: after Bluetooth off and on, every try by the bare address timed out. The
 * cause is inferred: Android then no longer knows what kind of address it is. So every try for
 * the remembered headset is a search first, and the device it gives is used for that one try.
 */
final class Ble implements Link.Radio {
    private static final UUID SERVICE = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e");
    private static final UUID SAMPLES = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e");
    private static final UUID COMMANDS = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e");
    private static final UUID CLIENT_CONFIG = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final String REMEMBERED = "headset";

    private final Context context;
    private final SharedPreferences prefs;
    private final RecordingThread.Clock clock;
    private Link link;
    private RecordingThread thread;
    private volatile String address;   // the headset that was found last
    private volatile boolean proven;   // its data came on once: it is remembered for the next Connect and the next run
    private BluetoothDevice found;     // the headset as the search just before gave it: for the one connection that follows
    private static final long[] LOOKS = new long[5];   // when the app's last five searches started; Android counts per app, so the service's end does not empty it
    private static int turn;           // the oldest of them; both are touched on a recording thread only, and there is one at a time
    private BluetoothGatt gatt;
    private BluetoothLeScanner scanner;
    private ScanCallback scanning;
    private boolean ready;             // the notifications are on: a command can be written
    private Link.Command waiting;      // a command that came before that

    Ble(Context context, RecordingThread.Clock clock) {
        this.context = context.getApplicationContext();
        this.clock = clock;
        prefs = this.context.getSharedPreferences("app", Context.MODE_PRIVATE);
        address = prefs.getString(REMEMBERED, null);
        proven = address != null;
    }

    /** The link and the thread are made after their radio; they are named here, before the first call. */
    void attach(Link link, RecordingThread thread) {
        this.link = link;
        this.thread = thread;
    }

    /** "Forget the headset" of the settings. On the recording thread, after the link's disconnect. */
    void forget() {
        address = null;
        found = null;
        proven = false;
        prefs.edit().remove(REMEMBERED).apply();
    }

    private BluetoothAdapter adapter() {
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        return manager == null ? null : manager.getAdapter();
    }

    @Override public boolean known() { return proven; }

    /** On the recording thread: this device sends the headset's data, so its address is kept for the next Connect. */
    @Override public void prove() {
        if (proven) return;
        proven = true;
        prefs.edit().putString(REMEMBERED, address).apply();
    }

    /** A search that cannot be made (Bluetooth off, no permission, Android refuses it) is reported as one that found nothing. */
    @Override public void scan() { look(-1); }

    /** With a number: the search for the remembered headset, which is connected as that try when it is heard. */
    private void look(int id) {
        stopScan();
        long from = clock.now();
        ScanCallback heard = new ScanCallback() {
            @Override public void onScanResult(int type, ScanResult result) {
                BluetoothDevice device = result == null ? null : result.getDevice();
                if (device == null) return;
                String name = result.getScanRecord() == null ? null : result.getScanRecord().getDeviceName();
                thread.post(() -> {
                    if (scanning != this || (id >= 0 && !device.getAddress().equals(address))) return;   // a search that is over, or another unit
                    long age = clock.now() - from;
                    if (id < 0 && !Link.takes(name, age)) {   // asked again when the named ones have had their time: Android may report a device only once
                        new Handler(Looper.getMainLooper()).postDelayed(() -> onScanResult(type, result), Link.NAME_FIRST_MS - age);
                        return;
                    }
                    found = device;
                    if (id >= 0) {
                        stopScan();
                        link.heard(id, clock.now());   // the connection gets its own time, not what the search left
                        join(id);
                        return;
                    }
                    address = device.getAddress();   // remembered only when its data comes on: other devices announce the same service
                    proven = false;
                    link.found(clock.now());
                });
            }

            @Override public void onScanFailed(int error) {
                thread.post(() -> { if (scanning == this) none(id); });
            }
        };
        try {
            BluetoothAdapter adapter = adapter();
            BluetoothLeScanner search = adapter != null && adapter.isEnabled() ? adapter.getBluetoothLeScanner() : null;
            if (search != null && mayLook()) {
                search.startScan(Arrays.asList(
                        new ScanFilter.Builder().setServiceUuid(new ParcelUuid(SERVICE)).build(),
                        new ScanFilter.Builder().setDeviceName("BrainLink_Pro").build()),   // a unit that leaves its service out of what it announces
                    new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), heard);
                LOOKS[turn] = clock.now();   // counted once the call has returned: a start that throws uses up none of the five (one that Android refuses afterwards does)
                turn = (turn + 1) % LOOKS.length;
                scanner = search;
                scanning = heard;
                return;
            }
        } catch (RuntimeException refused) {
            // no permission, or Bluetooth went off this moment
        }
        scanning = heard;   // so that this failure ends this search only, as a failure that Android reports
        thread.post(() -> { if (scanning == heard) none(id); });
    }

    /**
     * Android gives an app's sixth search within 30 s no results and does not say so. Such a search
     * is not started: the try ends as a search that could not be made, and the link's waits bring the next.
     */
    private boolean mayLook() {
        return LOOKS[turn] == 0L || clock.now() - LOOKS[turn] >= 31_000L;
    }

    private void none(int id) {
        if (id < 0) link.notFound(clock.now());
        else link.lost(id, clock.now());
    }

    @Override public void stopScan() {
        if (scanner != null && scanning != null) {
            try { scanner.stopScan(scanning); } catch (RuntimeException gone) { /* Bluetooth is off: there is nothing to stop */ }
        }
        scanner = null;
        scanning = null;
    }

    @Override public void open(int id) {
        close();
        if (found != null && found.getAddress().equals(address)) join(id);   // the link's own search has just found it
        else if (address != null) look(id);   // the remembered headset: heard first, in every try
        else thread.post(() -> link.lost(id, clock.now()));
    }

    private void join(int id) {
        BluetoothDevice device = found;
        found = null;   // for this one connection: the next try searches again
        try {
            BluetoothAdapter adapter = adapter();
            if (adapter != null && adapter.isEnabled()) {   // with Bluetooth off Android may never answer
                gatt = device.connectGatt(context, false, new Heard(id), BluetoothDevice.TRANSPORT_LE);
            }
        } catch (RuntimeException refused) {   // no permission
            gatt = null;
        }
        if (gatt == null) thread.post(() -> link.lost(id, clock.now()));
    }

    @Override public void close() {
        stopScan();   // the search for the remembered headset ends with its try
        ready = false;
        waiting = null;
        if (gatt == null) return;
        try { gatt.disconnect(); } catch (RuntimeException gone) { /* closed below */ }
        try { gatt.close(); } catch (RuntimeException gone) { /* nothing more to let go of */ }
        gatt = null;
    }

    /** Best effort. A command that comes before the notifications are on waits for them. */
    @Override public void write(Link.Command command) {
        if (!ready) {
            waiting = command;
            return;
        }
        waiting = null;
        try {
            BluetoothGattCharacteristic commands = channel(gatt, COMMANDS);
            if (commands == null) return;
            if (Build.VERSION.SDK_INT >= 33) {
                gatt.writeCharacteristic(commands, command.bytes(), BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
            } else {
                commands.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
                commands.setValue(command.bytes());
                gatt.writeCharacteristic(commands);
            }
        } catch (RuntimeException lostWrite) {
            // the next one comes in 20 s; the 512 Hz signal arrives either way
        }
    }

    private static BluetoothGattCharacteristic channel(BluetoothGatt source, UUID which) {
        BluetoothGattService service = source == null ? null : source.getService(SERVICE);
        return service == null ? null : service.getCharacteristic(which);
    }

    /** What Android reports about one connection. Each report goes to the recording thread and counts only while that connection is the current one. */
    private final class Heard extends BluetoothGattCallback {
        private final int id;

        Heard(int id) { this.id = id; }

        private void then(BluetoothGatt source, Runnable step) {
            thread.post(() -> {
                if (source != gatt) return;
                try {
                    step.run();
                } catch (RuntimeException lost) {   // permission withdrawn or GATT/Binder failure
                    link.lost(id, clock.now());
                }
            });
        }

        @Override public void onConnectionStateChange(BluetoothGatt source, int status, int state) {
            then(source, () -> {
                boolean failed = status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED;
                if (failed || (state == BluetoothProfile.STATE_CONNECTED && !source.discoverServices())) link.lost(id, clock.now());
            });
        }

        @Override public void onServicesDiscovered(BluetoothGatt source, int status) {
            then(source, () -> {
                BluetoothGattCharacteristic data = channel(source, SAMPLES);
                BluetoothGattDescriptor config = data == null ? null : data.getDescriptor(CLIENT_CONFIG);
                boolean asked = status == BluetoothGatt.GATT_SUCCESS && config != null
                    && (data.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 && source.setCharacteristicNotification(data, true);
                if (asked && Build.VERSION.SDK_INT >= 33) {
                    asked = source.writeDescriptor(config, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS;
                } else if (asked) {
                    config.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    asked = source.writeDescriptor(config);
                }
                if (!asked) link.lost(id, clock.now());
            });
        }

        @Override public void onDescriptorWrite(BluetoothGatt source, BluetoothGattDescriptor descriptor, int status) {
            then(source, () -> {
                if (!CLIENT_CONFIG.equals(descriptor.getUuid())) return;
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    link.lost(id, clock.now());
                    return;
                }
                ready = true;
                try { source.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH); } catch (RuntimeException bestEffort) { /* it streams without it */ }
                Link.Command held = waiting;
                link.subscribed(id, clock.now());   // the link's own start command goes out here, unless a packet brought the link up before
                if (held != null && source == gatt) write(held);
            });
        }

        private void packet(BluetoothGatt source, BluetoothGattCharacteristic from, byte[] value) {
            if (value == null || !SAMPLES.equals(from.getUuid())) return;
            long at = clock.now();   // the time of arrival, taken here in the Bluetooth callback
            byte[] copy = value.clone();
            thread.post(() -> {
                if (source != gatt) return;
                link.bytes(id, copy, at);
            });
        }

        @Override public void onCharacteristicChanged(BluetoothGatt source, BluetoothGattCharacteristic from) {
            if (Build.VERSION.SDK_INT < 33) packet(source, from, from.getValue());
        }

        @Override public void onCharacteristicChanged(BluetoothGatt source, BluetoothGattCharacteristic from, byte[] value) {
            packet(source, from, value);
        }
    }
}
