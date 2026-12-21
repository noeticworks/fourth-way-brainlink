package gr.fourthway.brainlink2;

import java.io.ByteArrayOutputStream;

/**
 * The headset of the test build: no Bluetooth, a made-up signal at the real pace. It answers the
 * link as a radio does, always through the recording thread. Every 20 ms it hands over the samples
 * that are due by the clock (512 a second), and after every 512 samples the chip's summary with
 * good contact. There is no Android here, so the suite runs it on the PC.
 */
final class Standin implements Link.Radio {
    private final RecordingThread.Clock clock;
    private RecordingThread thread;
    private Link link;
    private volatile int open;   // the number of the connection that is up, or 0

    Standin(RecordingThread.Clock clock) {
        this.clock = clock;
    }

    /** The link and the thread are made after their radio; they are named here, before the first call. */
    void attach(Link link, RecordingThread thread) {
        this.link = link;
        this.thread = thread;
    }

    @Override public boolean known() { return true; }
    @Override public void scan() { }   // never asked for: the stand-in is always known
    @Override public void stopScan() { }
    @Override public void close() { open = 0; }
    @Override public void write(Link.Command command) { }

    @Override public void open(int id) {
        open = id;
        thread.post(() -> link.subscribed(id, clock.now()));
        Thread pump = new Thread(() -> pump(id), "fw2-standin");
        pump.setDaemon(true);
        pump.start();
    }

    private void pump(int id) {
        long started = clock.now(), sent = 0;
        try {
            while (open == id) {
                Thread.sleep(20L);
                long due = (clock.now() - started) * 512L / 1000L;
                ByteArrayOutputStream packet = new ByteArrayOutputStream();
                for (; sent < due; sent++) {
                    byte[] frame = sample(sent);
                    packet.write(frame, 0, frame.length);
                    if (sent % 512L == 511L) packet.write(SUMMARY, 0, SUMMARY.length);
                }
                byte[] bytes = packet.toByteArray();
                long at = clock.now();
                if (bytes.length > 0) thread.post(() -> link.bytes(id, bytes, at));
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    /** One sample of the 512 Hz signal as the headset frames it: a 10 Hz rhythm, a little 6 Hz and 21 Hz, and noise. */
    static byte[] sample(long n) {
        double t = n / 512.0;
        long noise = (n * 1103515245L + 12345L) >> 16 & 15L;
        int value = (int) Math.round(40 * Math.sin(2 * Math.PI * 10 * t) + 15 * Math.sin(2 * Math.PI * 6 * t) + 10 * Math.sin(2 * Math.PI * 21 * t)) + (int) noise - 8;
        int hi = (value >> 8) & 255, lo = value & 255;
        return new byte[]{(byte) 0xAA, (byte) 0xAA, 4, (byte) 0x80, 2, (byte) hi, (byte) lo, (byte) ~(0x80 + 2 + hi + lo)};
    }

    /** The chip's one-per-second packet in its short form: contact good, eight bands, attention and meditation. */
    static final byte[] SUMMARY = summary();

    private static byte[] summary() {
        byte[] out = new byte[36];
        out[0] = out[1] = (byte) 0xAA;
        out[2] = 32;
        out[3] = 2;      // contact: 0 is good
        out[5] = (byte) 0x83;
        out[6] = 24;
        for (int i = 0; i < 24; i++) out[7 + i] = (byte) (i % 3 == 1 ? 40 + i : 0);
        out[31] = 4;
        out[32] = 50;
        out[33] = 5;
        out[34] = 50;
        int sum = 0;
        for (int i = 3; i < 35; i++) sum += out[i] & 255;
        out[35] = (byte) ~sum;
        return out;
    }
}
