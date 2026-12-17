package local.tvmirror;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NowPlayingTest {
    private static final long RATE = 44100;

    @Test
    public void unknownUntilTheSenderSays() {
        NowPlaying p = new NowPlaying();
        assertFalse(p.known());
        assertEquals(0, p.positionMs(5000));
    }

    @Test
    public void convertsRtpTimestamps() {
        NowPlaying p = new NowPlaying();
        long start = 1000;
        p.onProgress(start, start + 30 * RATE, start + 200 * RATE, 0);
        assertTrue(p.known());
        assertEquals(200_000, p.durationMs());
        assertEquals(30_000, p.positionMs(0));
    }

    @Test
    public void movesOnWhilePlaying() {
        NowPlaying p = new NowPlaying();
        p.onProgress(0, 10 * RATE, 100 * RATE, 1_000);
        assertEquals(15_000, p.positionMs(6_000));
    }

    @Test
    public void standsStillWhilePausedAndResumes() {
        NowPlaying p = new NowPlaying();
        p.onProgress(0, 10 * RATE, 100 * RATE, 0);
        p.onPause(4_000);                 // at 14 s
        assertEquals(14_000, p.positionMs(60_000));
        p.onSound(60_000);                // sound again: moves on from 14 s
        assertEquals(16_000, p.positionMs(62_000));
    }

    @Test
    public void stopsAtTheEnd() {
        NowPlaying p = new NowPlaying();
        p.onProgress(0, 95 * RATE, 100 * RATE, 0);
        assertEquals(100_000, p.positionMs(60_000));
    }

    @Test
    public void handlesTimestampsThatWrapAround() {
        NowPlaying p = new NowPlaying();
        long start = 0xffffffffL - 5 * RATE;            // 5 s before the 32-bit wrap
        long current = (start + 20 * RATE) & 0xffffffffL;
        long end = (start + 180 * RATE) & 0xffffffffL;
        p.onProgress(start, current, end, 0);
        assertEquals(180_000, p.durationMs());
        assertEquals(20_000, p.positionMs(0));
    }

    @Test
    public void formatsTimes() {
        assertEquals("0:00", NowPlaying.clock(0));
        assertEquals("0:07", NowPlaying.clock(7_400));
        assertEquals("3:05", NowPlaying.clock(185_000));
        assertEquals("1:02:03", NowPlaying.clock(3_723_000));
        assertEquals("0:00", NowPlaying.clock(-5));
    }
}
