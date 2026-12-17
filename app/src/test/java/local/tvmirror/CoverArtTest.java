package local.tvmirror;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class CoverArtTest {
    @Test
    public void keepsTheLongerSideUnder1440() {
        assertEquals(1, MirrorEngine.sampleSize(600, 600));
        assertEquals(1, MirrorEngine.sampleSize(1400, 1400));
        assertEquals(2, MirrorEngine.sampleSize(1440, 1440));
        assertEquals(4, MirrorEngine.sampleSize(3000, 3000));   // 750 px
    }

    @Test
    public void aLongThinImageIsShrunkToo() {
        // 30000 x 100: shrinking only when both sides are large would decode it at full width
        assertEquals(32, MirrorEngine.sampleSize(30000, 100));   // 937 x 3
        assertEquals(32, MirrorEngine.sampleSize(100, 30000));
    }

    @Test
    public void refusesMissingAndAbsurdSizes() {
        assertEquals(0, MirrorEngine.sampleSize(0, 500));
        assertEquals(0, MirrorEngine.sampleSize(-1, -1));
        assertEquals(0, MirrorEngine.sampleSize(100_000, 100_000));
    }
}
