package local.tvmirror;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.util.Log;

import java.nio.ByteBuffer;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Plays AirPlay sound through an AudioTrack. Screen mirroring sends AAC-ELD (ct 8), some senders AAC-LC (ct 4):
 * those are decoded with Android's MediaCodec. Music-only AirPlay sends Apple Lossless (ct 2), which Android can't
 * decode: tvmirror_jni.c decodes it with Apple's decoder and hands over 16-bit stereo PCM, written as it is.
 */
final class AudioPlayer implements Runnable {
    private static final String TAG = "TVMirror/audio";
    private static final int RATE = 44100;
    static final int CT_PCM_FROM_ALAC = 2;
    private static final int MAX_QUEUED = 40;   // about 0.4 s of AAC-ELD: beyond that, drop to keep the delay low
    private static final int MAX_QUEUED_MUSIC = 150;   // about 1.2 s of 352-sample packets: music isn't lip-synced

    private final int ct;
    private final LinkedBlockingQueue<byte[]> queue = new LinkedBlockingQueue<>();
    private final Thread thread;
    private volatile boolean running = true;
    private volatile float gain = 1f;
    private volatile boolean flushRequested;

    private MediaCodec codec;
    private AudioTrack track;

    static boolean supports(int ct) {
        return ct == CT_PCM_FROM_ALAC || ct == 4 || ct == 8;
    }

    private boolean isPcm() {
        return ct == CT_PCM_FROM_ALAC;
    }

    AudioPlayer(int ct) {
        this.ct = ct;
        thread = new Thread(this, "TVMirror-audio");
        thread.setPriority(Thread.MAX_PRIORITY);
        thread.start();
    }

    void queue(byte[] packet) {
        if (queue.size() >= (isPcm() ? MAX_QUEUED_MUSIC : MAX_QUEUED)) {
            queue.poll();   // drop the oldest: the delay stays bounded
        }
        queue.offer(packet);
    }

    /** AirPlay volume in dB: -30 (quietest) to 0 (full), -144 = mute. */
    void setVolumeDb(float db) {
        float g;
        if (db <= -144f) g = 0f;
        else if (db >= 0f) g = 1f;
        else g = (float) Math.pow(10.0, Math.max(db, -30f) / 20.0);
        gain = g;
        AudioTrack t = track;
        if (t != null) t.setVolume(g);
    }

    void flush() {
        queue.clear();
        flushRequested = true;
    }

    void release() {
        running = false;
        thread.interrupt();
        try {
            thread.join(1500);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void run() {
        try {
            start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            while (running) {
                byte[] packet = queue.poll(20, TimeUnit.MILLISECONDS);
                if (flushRequested) {
                    flushRequested = false;
                    if (codec != null) codec.flush();
                    track.pause();
                    track.flush();
                    track.play();
                }
                if (packet != null) {
                    if (isPcm()) track.write(packet, 0, packet.length, AudioTrack.WRITE_BLOCKING);
                    else feed(packet);
                }
                if (codec != null) drain(info);
            }
        } catch (InterruptedException ignored) {
            // released
        } catch (Exception e) {
            Log.e(TAG, "audio stopped", e);
        } finally {
            stop();
        }
    }

    private void start() throws Exception {
        if (!isPcm()) startDecoder();
        int min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(isPcm() ? AudioAttributes.CONTENT_TYPE_MUSIC
                                : AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build())
                .setBufferSizeInBytes(Math.max(min * (isPcm() ? 4 : 2), 8192))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();
        track.setVolume(gain);
        track.play();
        Log.i(TAG, "audio started: " + (isPcm() ? "Apple Lossless" : ct == 8 ? "AAC-ELD" : "AAC-LC")
                + (codec != null ? " via " + codec.getName() : ""));
    }

    private void startDecoder() throws Exception {
        MediaFormat format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2);
        // AudioSpecificConfig, as UxPlay's GStreamer caps give it: AAC-ELD 44.1 kHz stereo 480 samples, or AAC-LC.
        byte[] asc = ct == 8 ? new byte[] {(byte) 0xf8, (byte) 0xe8, 0x50, 0x00} : new byte[] {0x12, 0x10};
        format.setByteBuffer("csd-0", ByteBuffer.wrap(asc));
        format.setInteger(MediaFormat.KEY_IS_ADTS, 0);
        codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        codec.configure(format, null, null, 0);
        codec.start();
    }

    private void feed(byte[] packet) {
        int index = codec.dequeueInputBuffer(10_000);
        if (index < 0) return;
        ByteBuffer in = codec.getInputBuffer(index);
        if (in == null || in.capacity() < packet.length) {
            codec.queueInputBuffer(index, 0, 0, 0, 0);
            return;
        }
        in.clear();
        in.put(packet);
        codec.queueInputBuffer(index, 0, packet.length, System.nanoTime() / 1000, 0);
    }

    private void drain(MediaCodec.BufferInfo info) {
        while (true) {
            int index = codec.dequeueOutputBuffer(info, 0);
            if (index >= 0) {
                ByteBuffer out = codec.getOutputBuffer(index);
                if (out != null && info.size > 0) {
                    out.position(info.offset);
                    out.limit(info.offset + info.size);
                    track.write(out, info.size, AudioTrack.WRITE_BLOCKING);
                }
                codec.releaseOutputBuffer(index, false);
            } else if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                Log.i(TAG, "decoder output " + codec.getOutputFormat());
            } else {
                return;
            }
        }
    }

    private void stop() {
        if (codec != null) {
            try {
                codec.stop();
            } catch (Exception ignored) {
            }
            codec.release();
            codec = null;
        }
        if (track != null) {
            try {
                track.stop();
            } catch (Exception ignored) {
            }
            track.release();
            track = null;
        }
    }
}
