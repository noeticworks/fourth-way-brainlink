package gr.fourthway.brainlink2;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The link to the headset: one state, and every decision about it. There is no Android here. The
 * radio (Bluetooth on the phone, a stand-in in the tests) does what it is told and reports back.
 * Every method is called on the recording thread.
 *
 * The behaviour is the first app's (its Headband and the stall recovery of its service):
 * the start command in a burst after connecting and then every 20 s, one more when the stream
 * stalls, and waits of 2.5 s, 10 s, 30 s and then 60 s between tries to reconnect.
 */
final class Link implements RecordingThread.Timed {
    enum State { OFF, SCANNING, CONNECTING, STREAMING, RECONNECTING }

    /**
     * The one command the app can send: appreciation index off, teeth grinding on, the 512 Hz
     * signal on, head angles on. No other command can be made, here or anywhere else: B20 puts the
     * headset into firmware mode, and nobody knows what B02 and B03 do.
     */
    static final class Command {
        static final Command START = new Command("B01:0111;");
        private final String text;

        private Command(String text) { this.text = text; }

        byte[] bytes() { return text.getBytes(StandardCharsets.US_ASCII); }
    }

    /**
     * What the Bluetooth side can be told. It answers through found(), heard(), subscribed(), lost() and bytes().
     * A radio never calls the link from inside one of these methods: every answer, also an immediate
     * failure, is handed to the recording thread and comes after the method has returned.
     */
    interface Radio {
        /** True when a headset is remembered or was found, so that open() has something to connect to. */
        boolean known();
        default void prove() {}
        void scan();
        void stopScan();
        /** Connects and asks for the data. The answer carries the same number. */
        void open(int attempt);
        void close();
        /** Best effort: a lost write breaks nothing. */
        void write(Command command);
    }

    interface Listener {
        void link(State state, long nowMs);
        void bytes(byte[] packet, long receivedMs);
    }

    static final long SCAN_MS = 6_500L;
    /** So long a search for a new headset takes only one that says its name; watches and boards announce the same service. */
    static final long NAME_FIRST_MS = 3_000L;
    static final long CONNECT_TIMEOUT_MS = 14_000L;
    static final int BURST = 4;
    static final long BURST_GAP_MS = 350L;
    static final long REFRESH_MS = 20_000L;
    /** No sample for this long while streaming: the start command once more. */
    static final long STALL_RESEND_MS = 8_000L;
    /** Still none: one new connection. Then nothing more until samples arrive again, but a new device that never sent one is let go: it is no headset. A recording keeps it, so that its alert goes on. */
    static final long STALL_RECONNECT_MS = 16_000L;
    private static final long NEVER = RecordingThread.NEVER;

    private final Radio radio;
    private Listener listener;
    private State state = State.OFF;
    /** Why the link went off by itself: "" (it did not), "not_found" or "lost". */
    private String why = "";
    private int attempt, provenAttempt = -1;
    private int heardIn;   // the try in which the radio heard the headset it searched for
    private int failures;
    private boolean keep;
    private boolean offByHim;
    private long timeoutAt = NEVER, retryAt = NEVER, commandAt = NEVER;
    private int burstLeft;
    private long streamingSince = -1L, lastSampleMs = -1L;
    private int stallSteps;

    Link(Radio radio) {
        this.radio = radio;
    }

    void listen(Listener listener) { this.listener = listener; }

    State state() { return state; }
    String why() { return why; }

    /** Whether a search for a new headset takes the device it heard, by the name it announced (or null) and the search's age. */
    static boolean takes(String name, long searchedMs) {
        return searchedMs >= NAME_FIRST_MS || (name != null && name.toLowerCase(Locale.ROOT).startsWith("brainlink"));
    }

    /** The wait before try number n to reconnect: quick at first, slow when the headset stays away. */
    static long reconnectWaitMs(int failures) {
        if (failures <= 6) return 2_500L;
        if (failures <= 18) return 10_000L;
        if (failures <= 30) return 30_000L;
        return 60_000L;
    }

    /** His tap on Connect. */
    void connect(long now) {
        offByHim = false;
        failures = 0;
        stallSteps = 0;
        drop();
        if (radio.known()) {
            open(now);
            state(State.CONNECTING, now);
        } else {
            radio.scan();
            timeoutAt = now + SCAN_MS;
            state(State.SCANNING, now);
        }
    }

    /** His tap on Disconnect. The link stays off until he connects again. */
    void disconnect(long now) {
        offByHim = true;
        drop();
        why = "";
        state(State.OFF, now);
    }

    /**
     * While a recording runs the link comes back by itself, and a headset that is known is looked
     * for even when the link was off at the start. His own disconnect is not undone.
     */
    void keep(boolean on, long now) {
        keep = on;
        if (on) {   // a stall before the recording does not use up the recording's recovery, and its waits start now
            stallSteps = 0;
            streamingSince = now;
        }
        if (!on) {
            failures = 0;
            if (state == State.RECONNECTING) {
                drop();
                why = "lost";
                state(State.OFF, now);
            }
        } else if (state == State.OFF && !offByHim && radio.known()) {
            failures = 0;
            open(now);
            state(State.RECONNECTING, now);
        }
    }

    /** The radio found the headset. */
    void found(long now) {
        if (state != State.SCANNING) return;
        radio.stopScan();
        open(now);
        state(State.CONNECTING, now);
    }

    /** The radio could not search (Bluetooth is off, no permission, Android refused), or the search found nothing in its time. */
    void notFound(long now) {
        if (state != State.SCANNING) return;
        drop();
        why = "not_found";
        state(State.OFF, now);
    }

    /**
     * The radio searched for the remembered headset, heard it and connects to it now: the connection
     * gets its own 14 s, once in a try, so that a headset heard late in the search is not cut off.
     */
    void heard(int id, long now) {
        if (id != attempt || id == heardIn || (state != State.CONNECTING && state != State.RECONNECTING)) return;
        heardIn = id;
        timeoutAt = now + CONNECT_TIMEOUT_MS;
    }

    /** The radio is connected and the data is switched on. */
    void subscribed(int id, long now) {
        if (id != attempt || (state != State.CONNECTING && state != State.RECONNECTING)) return;
        failures = 0;
        timeoutAt = NEVER;
        streamingSince = now;
        burstLeft = BURST;
        send(now);
        state(State.STREAMING, now);
    }

    /** The connection dropped, or could not be made. An answer of an older try is not heard. */
    void lost(int id, long now) {
        if (id != attempt || state == State.OFF || state == State.SCANNING) return;
        fail(now);
    }

    /**
     * A packet from the headset. Packets of an older connection are not passed on. A packet of the
     * connection that is being made means that it is up, also when the radio's own report comes a
     * moment later: so no packet of it is lost, and none is recorded while the link counts as away.
     */
    void bytes(int id, byte[] packet, long receivedMs) {
        if (id != attempt) return;
        subscribed(id, receivedMs);
        listener.bytes(packet, receivedMs);
    }

    /** A sample of the 512 Hz signal was read from a packet received at this time: the stream is alive. */
    void sample(long receivedMs) {
        if (provenAttempt != attempt) {
            radio.prove();
            provenAttempt = attempt;
        }
        lastSampleMs = receivedMs;
        stallSteps = 0;
    }

    @Override public long due() {
        return Math.min(Math.min(retryAt, timeoutAt), Math.min(commandAt, stallAt()));
    }

    @Override public void run(long now) {
        if (now >= timeoutAt) {
            if (state == State.SCANNING) notFound(now);
            else fail(now);
        } else if (now >= retryAt) {
            retryAt = NEVER;
            open(now);
        } else if (state == State.STREAMING && now >= stallAt()) {
            if (stallSteps++ == 0) {
                radio.write(Command.START);   // the refresh keeps its own time
            } else {
                drop();
                if (stallSteps > 2) {
                    why = "not_found";
                    state(State.OFF, now);
                    return;
                }
                open(now);
                state(State.RECONNECTING, now);
            }
        } else if (state == State.STREAMING && now >= commandAt) {
            send(now);
        }
    }

    private long stallAt() {
        if (state != State.STREAMING || stallSteps >= (keep || radio.known() ? 2 : 3)) return NEVER;
        return Math.max(lastSampleMs, streamingSince) + (stallSteps == 0 ? STALL_RESEND_MS : STALL_RECONNECT_MS);
    }

    /** One start command, and the time of the next: three more close together, then one every 20 s. */
    private void send(long now) {
        radio.write(Command.START);
        if (burstLeft > 0) burstLeft--;
        commandAt = now + (burstLeft > 0 ? BURST_GAP_MS : REFRESH_MS);
    }

    private void open(long now) {
        radio.open(++attempt);
        timeoutAt = now + CONNECT_TIMEOUT_MS;
    }

    /** Lets go of whatever is there. From here on no answer of the old connection is heard. */
    private void drop() {
        attempt++;
        if (state == State.SCANNING) radio.stopScan();
        radio.close();
        timeoutAt = retryAt = commandAt = NEVER;
    }

    private void fail(long now) {
        drop();
        if (keep && radio.known()) {
            failures++;
            retryAt = now + reconnectWaitMs(failures);
            state(State.RECONNECTING, now);
        } else {
            why = "lost";
            state(State.OFF, now);
        }
    }

    /** Always the last step of a method: the listener may call back into the link. */
    private void state(State next, long now) {
        if (next != State.OFF) why = "";
        if (state == next) return;
        state = next;
        if (listener != null) listener.link(next, now);
    }
}
