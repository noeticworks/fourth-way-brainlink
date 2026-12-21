package gr.fourthway.brainlink2;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/**
 * The bell at the start and at the end of a sitting: the first app's strike, made here from 432 Hz
 * and two overtones with a soft start and a slow decay, so the app carries no sound file. It is
 * played as alarm audio: a phone on silent still sounds it, at the alarm volume.
 */
final class Bell {
    private static final int RATE = 22_050, LENGTH_MS = 2000;

    static void strike() {
        Thread player = new Thread(Bell::play, "fw2-bell");
        player.setDaemon(true);
        player.start();
    }

    private static short[] samples() {
        short[] pcm = new short[RATE * LENGTH_MS / 1000];
        double decay = LENGTH_MS / 3200.0;
        for (int i = 0; i < pcm.length; i++) {
            double t = i / (double) RATE, left = (pcm.length - 1 - i) / (double) RATE;
            double envelope = Math.min(1.0, t / 0.025) * Math.exp(-t / decay) * Math.min(1.0, left / 0.06);   // no click at either end
            double wave = 0.65 * Math.sin(2 * Math.PI * 432.0 * t)
                + 0.24 * Math.sin(2 * Math.PI * 432.0 * 2.003 * t) * Math.exp(-t / (decay * 0.65))
                + 0.11 * Math.sin(2 * Math.PI * 432.0 * 2.998 * t) * Math.exp(-t / (decay * 0.40));
            pcm[i] = (short) Math.round(wave * envelope * 0.55 * 28_000.0);
        }
        return pcm;
    }

    private static void play() {
        short[] pcm = samples();
        AudioTrack track = null;
        try {
            track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(pcm.length * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build();
            track.write(pcm, 0, pcm.length);
            track.play();
            Thread.sleep(LENGTH_MS + 80L);
        } catch (RuntimeException | InterruptedException noSound) {
            // the vibration that goes with the bell still tells him
        } finally {
            if (track != null) {
                try { track.release(); } catch (RuntimeException gone) { /* nothing left to free */ }
            }
        }
    }

    private Bell() { }
}
