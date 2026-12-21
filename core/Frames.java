package gr.fourthway.brainlink2;

import java.util.ArrayList;
import java.util.List;

/**
 * Full-protocol decoder for Macrotellect BrainLink Pro BLE packets:
 * - 0xAA 0xAA 0x04: 512 Hz signed 16-bit raw EEG
 * - 0xAA 0xAA 0x20 (+ optional 0x06/0x08 trailer to 36 or 46 bytes):
 *   poorSignal, attention, meditation, 8 EEG bands, ap, battery, hwVersion, grind, temperature, heartRate
 * - 0xAA 0xAA 0x07 + CRC16-XMODEM: 3-axis Gravity / head posture (X, Y, Z)
 * - 0xAA 0xBB <len> <payload>: HRV RR intervals (ms) and optional oxygen
 *
 * Uses idle-gated pending flush so split BLE notifications of 36/46-byte packets are never truncated.
 */
public final class Frames {
    public static final class Summary {
        /** Arrival of the length byte, before any wait for the optional trailer. */
        public long atMs = -1;
        public int poorSignal = -1;
        public int attention = -1;
        public int meditation = -1;
        public int[] bands;
        public int ap = -1;
        public int batteryCapacity = -1;
        public double hardwareVersion;
        public int grind = -1;
        public float temperatureC = Float.NaN;
        public int heartRate = -1;
    }

    public interface Listener {
        void raw(int value);
        void summary(Summary summary);
        void gravity(int x, int y, int z);
        void hrv(int[] rrMs, int oxygen);
    }

    private static final int SYNC = 0xaa;
    private static final int HRV_SYNC = 0xbb;

    private static final int S_SYNC1 = 0;
    private static final int S_SYNC2 = 1;
    private static final int S_LEN = 2;
    private static final int S_PAYLOAD = 3;
    private static final int S_CHK = 4;
    private static final int S_CRC16_LO = 5;
    private static final int S_EXT_36 = 6;
    private static final int S_EXT_46 = 7;
    private static final int S_HRV_LEN = 8;
    private static final int S_HRV_PAYLOAD = 9;

    private final Listener listener;
    private final int[] payload = new int[260];
    private int state;
    private int length;
    private int position;
    private int sum;
    private int crcHi;
    private float lastTemperatureC = Float.NaN;
    private long lastByteMs = -1;
    private long summaryAtMs = -1;

    private long rejected;
    private long rawFrames;
    private long summaryFrames;
    private long gravityFrames;
    private long hrvFrames;

    public Frames(Listener listener) {
        this.listener = listener;
    }

    public void reset() {
        resetParserState();
        lastTemperatureC = Float.NaN;
        rejected = 0;
        rawFrames = 0;
        summaryFrames = 0;
        gravityFrames = 0;
        hrvFrames = 0;
    }

    /** Resets only in-flight framing state (e.g. after a mid-session BLE drop) while keeping cumulative frame counters. */
    public void resetParserState() {
        state = S_SYNC1;
        length = 0;
        position = 0;
        sum = 0;
        crcHi = 0;
        lastByteMs = summaryAtMs = -1;
    }

    public long rejectedChecksums() { return rejected; }
    public long rawFrames() { return rawFrames; }
    public long summaryFrames() { return summaryFrames; }
    public long gravityFrames() { return gravityFrames; }
    public long hrvFrames() { return hrvFrames; }

    public void accept(byte[] bytes) {
        accept(bytes, -1);
    }

    public void accept(byte[] bytes, long nowMs) {
        if (bytes == null || bytes.length == 0) return;
        lastByteMs = nowMs >= 0 ? nowMs : -1;
        for (byte value : bytes) acceptByte(value & 255);
    }

    public void accept(int value) {
        lastByteMs = -1;
        acceptByte(value & 255);
    }

    private void acceptByte(int value) {
        switch (state) {
            case S_SYNC1:
                if (value == SYNC) state = S_SYNC2;
                return;

            case S_SYNC2:
                if (value == SYNC) state = S_LEN;
                else if (value == HRV_SYNC) state = S_HRV_LEN;
                else state = S_SYNC1;
                return;

            case S_LEN:
                if (value == SYNC) return;
                summaryAtMs = value == 32 ? lastByteMs : -1;
                if (value != 4 && value != 7 && value != 32) {
                    state = S_SYNC1;
                    return;
                }
                length = value;
                position = 0;
                sum = 0;
                state = S_PAYLOAD;
                return;

            case S_PAYLOAD:
                payload[position++] = value;
                sum += value;
                if (position == length) state = S_CHK;
                return;

            case S_CHK:
                if (length == 7) {
                    crcHi = value;
                    state = S_CRC16_LO;
                    return;
                }
                if (value != ((~sum) & 255)) {
                    rejected++;
                    state = (value == SYNC) ? S_SYNC2 : S_SYNC1;
                    return;
                }
                if (length == 4) {
                    state = S_SYNC1;
                    decodeRaw();
                } else {
                    state = S_EXT_36;
                }
                return;

            case S_CRC16_LO: {
                state = S_SYNC1;
                int expected = crc16Xmodem(payload, length);
                if (((expected >>> 8) & 255) == crcHi && (expected & 255) == value) {
                    decodeGravity();
                } else {
                    rejected++;
                    if (value == SYNC) state = S_SYNC2;
                }
                return;
            }

            case S_EXT_36:
                if (position == 32 && value != 6) {
                    state = S_SYNC1;
                    decodeSummary(32);
                    acceptByte(value);
                    return;
                }
                payload[position++] = value;
                length = position;
                if (position >= 36) state = S_EXT_46;
                return;

            case S_EXT_46:
                if (position == 36 && value != 8) {
                    state = S_SYNC1;
                    decodeSummary(36);
                    acceptByte(value);
                    return;
                }
                payload[position++] = value;
                length = position;
                if (position >= 46) {
                    state = S_SYNC1;
                    decodeSummary(46);
                }
                return;

            case S_HRV_LEN:
                if (value < 5 || value > 250) {
                    state = (value == SYNC) ? S_SYNC2 : S_SYNC1;
                    return;
                }
                length = value;
                position = 0;
                state = S_HRV_PAYLOAD;
                return;

            case S_HRV_PAYLOAD:
                payload[position++] = value;
                if (position >= length) {
                    state = S_SYNC1;
                    decodeHrv(length);
                }
                return;

            default:
                state = S_SYNC1;
        }
    }

    /**
     * Flushes a buffered 32- or 36-byte summary ONLY if no new BLE bytes arrived for at least minIdleMs.
     * Prevents periodic timers from splitting a fragmented 46-byte extended notification.
     */
    public void flushPendingIfIdle(long nowMs, long minIdleMs) {
        if (lastByteMs < 0 || nowMs - lastByteMs < minIdleMs) return;
        flushPending();
    }

    public void flushPending() {
        if (state == S_EXT_36 && position == 32) {
            state = S_SYNC1;
            decodeSummary(32);
        } else if (state == S_EXT_46 && position == 36) {
            state = S_SYNC1;
            decodeSummary(36);
        }
    }

    private void decodeRaw() {
        if (payload[0] == 0x80 && payload[1] == 2) {
            rawFrames++;
            listener.raw((short) ((payload[2] << 8) | payload[3]));
        }
    }

    private void decodeGravity() {
        if (length == 7 && payload[0] == 3) {
            short y = (short) ((payload[1] << 8) | payload[2]);
            short x = (short) ((payload[3] << 8) | payload[4]);
            short z = (short) ((payload[5] << 8) | payload[6]);
            gravityFrames++;
            listener.gravity(x, y, z);
        }
    }

    private void decodeSummary(int totalLen) {
        Summary out = new Summary();
        out.atMs = summaryAtMs;
        summaryAtMs = -1;
        int i = 0;
        int stdLimit = Math.min(32, totalLen);
        while (i < stdLimit) {
            int extensions = 0;
            while (i < stdLimit && payload[i] == 0x55) { extensions++; i++; }
            if (i >= stdLimit) break;
            int code = payload[i++];
            int size = 1;
            if (code >= 0x80) {
                if (i >= stdLimit) break;
                size = payload[i++];
            }
            if (i + size > stdLimit) break;
            if (extensions == 0) {
                switch (code) {
                    case 2: out.poorSignal = payload[i]; break;
                    case 3: out.heartRate = payload[i]; break;
                    case 4: out.attention = payload[i]; break;
                    case 5: out.meditation = payload[i]; break;
                    case 0x83:
                        if (size == 24) {
                            int[] bands = new int[8];
                            for (int j = 0; j < 8; j++) {
                                int off = i + j * 3;
                                bands[j] = (payload[off] << 16) | (payload[off + 1] << 8) | payload[off + 2];
                            }
                            out.bands = bands;
                        }
                        break;
                    default: break;
                }
            }
            i += size;
        }

        if (totalLen >= 36 && payload[32] == 6) {
            out.ap = payload[33];
            if (payload[34] == 7) out.batteryCapacity = payload[35];
        }
        if (totalLen >= 46 && payload[36] == 8) {
            int hwMajor = payload[37];
            out.grind = payload[38];
            int hwPatch = payload[39];
            double major = (hwMajor / 16) + ((hwMajor % 16) / 10.0);
            double patch = (((hwPatch / 16) * 10) + (hwPatch % 16)) / 1000.0;
            out.hardwareVersion = major + patch;

            float temp = payload[40] + (payload[41] / 10.0f);
            if (!Float.isNaN(lastTemperatureC) && temp >= 38.0f && Math.abs(lastTemperatureC - temp) >= 2.0f) {
                temp = lastTemperatureC;
            } else if (temp > 10.0f && temp < 50.0f) {
                lastTemperatureC = temp;
            }
            out.temperatureC = temp;

            int hr = payload[42];
            int hrFlag = payload[43];
            if (hr == 255) out.heartRate = -1;
            else if (hrFlag == 85) out.heartRate = hr;
            else out.heartRate = 0;
        }

        if (out.poorSignal >= 0 || out.attention >= 0 || out.meditation >= 0 || out.bands != null) {
            summaryFrames++;
            listener.summary(out);
        }
    }

    private void decodeHrv(int len) {
        if (len < 5) return;
        List<Integer> rrs = new ArrayList<>();
        int sumAcc = len;
        int idx = 0;
        int pairCount = 0;
        int oxygen = -1;
        while (idx < len - 3) {
            if (pairCount >= 4) {
                int b1 = payload[idx++];
                sumAcc += b1;
                if (idx < len - 3) {
                    oxygen = payload[idx++];
                    sumAcc += oxygen;
                }
            } else {
                pairCount++;
                if (idx + 1 >= len - 3) break;
                int hi = payload[idx++];
                int lo = payload[idx++];
                sumAcc += hi + lo;
                if (hi != 0 && lo != 0 && hi != 35 && lo != 35) {
                    rrs.add((hi << 8) | lo);
                }
            }
        }
        int expected = sumAcc & 255;
        int actual = payload[len - 3] & 255;
        if (expected != actual) {
            rejected++;
            return;
        }
        if (!rrs.isEmpty()) {
            int[] arr = new int[rrs.size()];
            for (int k = 0; k < arr.length; k++) arr[k] = rrs.get(k);
            hrvFrames++;
            listener.hrv(arr, oxygen);
        }
    }

    public static int crc16Xmodem(int[] data, int len) {
        int crc = 0;
        for (int i = 0; i < len; i++) {
            int a = (((crc << 8) | (crc >>> 8)) & 0xffff) ^ (data[i] & 0xff);
            int b = a ^ ((a & 0xff) >>> 4);
            int c = b ^ ((b << 12) & 0xffff);
            crc = c ^ (((c & 0xff) << 5) & 0xffff);
        }
        return crc & 0xffff;
    }
}
