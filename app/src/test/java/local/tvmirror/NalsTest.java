package local.tvmirror;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public class NalsTest {
    // Annex-B: 4-byte and 3-byte start codes; NAL types 7 (SPS), 8 (PPS), 5 (IDR slice)
    private static final byte[] KEY_FRAME = {0, 0, 0, 1, 0x67, 0x42, 0, 0x1f, 0, 0, 1, 0x68, (byte) 0xce, 0x3c,
            0, 0, 0, 1, 0x65, (byte) 0x88, (byte) 0x84};
    private static final byte[] P_FRAME = {0, 0, 0, 1, 0x41, (byte) 0x9a, 0x02};

    @Test
    public void splitsAnAccessUnit() {
        List<int[]> nals = Nals.find(KEY_FRAME);
        assertEquals(3, nals.size());
        assertArrayEquals(new int[] {4, 8}, nals.get(0));
        assertEquals(0x67, KEY_FRAME[nals.get(0)[0]] & 0xff);
        assertEquals(0x68, KEY_FRAME[nals.get(1)[0]] & 0xff);
        assertEquals(0x65, KEY_FRAME[nals.get(2)[0]] & 0xff);
    }

    @Test
    public void findsKeyFrames() {
        assertTrue(MirrorEngine.hasKeyFrame(KEY_FRAME));
        assertFalse(MirrorEngine.hasKeyFrame(P_FRAME));
    }
}
