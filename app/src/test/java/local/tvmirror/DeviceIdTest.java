package local.tvmirror;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Random;

import org.junit.Test;

public class DeviceIdTest {
    @Test
    public void looksLikeAMacAddress() {
        String id = MirrorService.deviceIdFrom(new byte[] {(byte) 0xff, 0x00, 0x11, (byte) 0xab, 0x7f, 0x01});
        assertEquals("fe:00:11:ab:7f:01", id);   // first byte: locally administered (bit 1 set), unicast (bit 0 clear)
    }

    @Test
    public void isAlwaysLocallyAdministeredAndUnicast() {
        Random r = new Random(42);
        for (int i = 0; i < 1000; i++) {
            byte[] b = new byte[6];
            r.nextBytes(b);
            String id = MirrorService.deviceIdFrom(b);
            assertTrue(id, id.matches("[0-9a-f]{2}(:[0-9a-f]{2}){5}"));
            int first = Integer.parseInt(id.substring(0, 2), 16);
            assertEquals(2, first & 0x03);
        }
    }
}
