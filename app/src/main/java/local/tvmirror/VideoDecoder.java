package local.tvmirror;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.util.Log;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Decodes the mirrored H.264 stream with the TV's hardware decoder, straight onto a Surface.
 * Input: Annex-B access units as UxPlay delivers them (SPS and PPS prepended to key frames).
 * Frames are shown as soon as they are decoded: lowest delay, like any screen-mirroring receiver.
 */
final class VideoDecoder implements Runnable {
    private static final String TAG = "TVMirror/video";
    private static final int MAX_QUEUED = 120;   // 2 to 4 s of video: beyond that, drop and wait for a key frame

    interface SizeListener {
        void onVideoSize(int width, int height);
    }

    private final Surface surface;
    private final SizeListener sizeListener;
    private final LinkedBlockingQueue<byte[]> queue = new LinkedBlockingQueue<>();
    private final Thread thread;
    private volatile boolean running = true;

    private MediaCodec codec;
    private byte[] sps, pps;
    private volatile boolean waitForKeyFrame = true;
    private long frameCount;

    VideoDecoder(Surface surface, SizeListener sizeListener) {
        this.surface = surface;
        this.sizeListener = sizeListener;
        thread = new Thread(this, "TVMirror-video");
        thread.setPriority(Thread.MAX_PRIORITY);
        thread.start();
    }

    void queue(byte[] accessUnit) {
        if (queue.size() >= MAX_QUEUED) {
            Log.w(TAG, "decoder falling behind: dropping queued frames until the next key frame");
            queue.clear();
            waitForKeyFrame = true;
        }
        queue.offer(accessUnit);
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

    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

    @Override
    public void run() {
        try {
            while (running) {
                byte[] au = queue.poll(10, TimeUnit.MILLISECONDS);
                if (au != null) {
                    handle(au);
                }
                drain(info);
            }
        } catch (InterruptedException ignored) {
            // released
        } catch (Exception e) {
            Log.e(TAG, "video decoder stopped", e);
        } finally {
            stopCodec();
        }
    }

    private void handle(byte[] au) {
        boolean keyFrame = false;
        byte[] newSps = null, newPps = null;
        for (int[] nal : Nals.find(au)) {
            int type = au[nal[0]] & 0x1f;
            if (type == 7) newSps = Arrays.copyOfRange(au, nal[0], nal[1]);
            else if (type == 8) newPps = Arrays.copyOfRange(au, nal[0], nal[1]);
            else if (type == 5) keyFrame = true;
        }
        if (newSps != null && newPps != null && (!Arrays.equals(newSps, sps) || !Arrays.equals(newPps, pps))) {
            sps = newSps;
            pps = newPps;
            startCodec();   // first stream, or the sender changed resolution (for example the phone turned)
            waitForKeyFrame = true;
        }
        if (codec == null) return;
        if (waitForKeyFrame) {
            if (!keyFrame) return;
            waitForKeyFrame = false;
        }
        // Wait for a free input buffer, emptying finished frames meanwhile. Never skip a frame here: senders
        // rarely send key frames while mirroring, so every frame lost would leave the picture broken or frozen.
        int index = -1;
        long deadline = System.nanoTime() + 2_000_000_000L;
        try {
            while (running) {
                index = codec.dequeueInputBuffer(5_000);
                if (index >= 0 || System.nanoTime() > deadline) break;
                drain(info);
            }
        } catch (IllegalStateException e) {
            Log.e(TAG, "dequeueInputBuffer", e);
            startCodec();
            return;
        }
        if (index < 0) {
            Log.w(TAG, "decoder took no input for 2 s: frame dropped");
            return;
        }
        ByteBuffer in = codec.getInputBuffer(index);
        if (in == null || in.capacity() < au.length) {
            codec.queueInputBuffer(index, 0, 0, 0, 0);
            Log.w(TAG, "frame larger than decoder buffer (" + au.length + " bytes): dropped");
            return;
        }
        in.clear();
        in.put(au);
        long pts = System.nanoTime() / 1000;
        codec.queueInputBuffer(index, 0, au.length, pts, keyFrame ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
    }

    private void drain(MediaCodec.BufferInfo info) {
        if (codec == null) return;
        while (true) {
            int index;
            try {
                index = codec.dequeueOutputBuffer(info, 0);
            } catch (IllegalStateException e) {
                return;
            }
            if (index >= 0) {
                codec.releaseOutputBuffer(index, true);
                if (++frameCount == 1) Log.i(TAG, "first frame on screen");
            } else if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                MediaFormat f = codec.getOutputFormat();
                int w = f.getInteger(MediaFormat.KEY_WIDTH);
                int h = f.getInteger(MediaFormat.KEY_HEIGHT);
                if (f.containsKey("crop-right") && f.containsKey("crop-left")) {
                    w = f.getInteger("crop-right") - f.getInteger("crop-left") + 1;
                }
                if (f.containsKey("crop-bottom") && f.containsKey("crop-top")) {
                    h = f.getInteger("crop-bottom") - f.getInteger("crop-top") + 1;
                }
                Log.i(TAG, "decoded picture " + w + "x" + h);
                sizeListener.onVideoSize(w, h);
            } else {
                return;   // INFO_TRY_AGAIN_LATER (or the deprecated buffers-changed)
            }
        }
    }

    private void startCodec() {
        stopCodec();
        int[] size = Nals.spsSize(sps);
        int w = size != null ? size[0] : 1920;
        int h = size != null ? size[1] : 1080;
        try {
            MediaFormat format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
            format.setByteBuffer("csd-0", ByteBuffer.wrap(withStartCode(sps)));
            format.setByteBuffer("csd-1", ByteBuffer.wrap(withStartCode(pps)));
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 2 * 1024 * 1024);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, 60);   // a hint: senders send up to the TV's setting
            codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            codec.configure(format, surface, null, 0);
            codec.start();
            Log.i(TAG, "decoder " + codec.getName() + " started for " + w + "x" + h);
            sizeListener.onVideoSize(w, h);
        } catch (Exception e) {
            Log.e(TAG, "could not start the H.264 decoder", e);
            stopCodec();
        }
    }

    private void stopCodec() {
        if (codec == null) return;
        try {
            codec.stop();
        } catch (Exception ignored) {
        }
        try {
            codec.release();
        } catch (Exception ignored) {
        }
        codec = null;
    }

    private static byte[] withStartCode(byte[] nal) {
        byte[] out = new byte[nal.length + 4];
        out[3] = 1;
        System.arraycopy(nal, 0, out, 4, nal.length);
        return out;
    }
}
