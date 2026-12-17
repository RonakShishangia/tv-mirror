package local.tvmirror;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

public class DmapTest {
    private static byte[] item(String tag, byte[] value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(tag.getBytes(StandardCharsets.US_ASCII));
        int n = value.length;
        out.write(n >>> 24);
        out.write(n >>> 16);
        out.write(n >>> 8);
        out.write(n);
        out.writeBytes(value);
        return out.toByteArray();
    }

    private static byte[] text(String tag, String value) {
        return item(tag, value.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] p : parts) out.writeBytes(p);
        return out.toByteArray();
    }

    @Test
    public void readsTitleArtistAndAlbum() {
        byte[] body = concat(text("asal", "Kind of Blue"), item("caps", new byte[] {1}), text("minm", "So What"),
                text("asar", "Miles Davis"));
        Dmap.Track t = Dmap.parse(item("mlit", body));
        assertEquals("So What", t.title);
        assertEquals("Miles Davis", t.artist);
        assertEquals("Kind of Blue", t.album);
    }

    @Test
    public void readsUtf8() {
        Dmap.Track t = Dmap.parse(item("mlit", text("minm", "Tum Hi Ho — तुम ही हो")));
        assertEquals("Tum Hi Ho — तुम ही हो", t.title);
    }

    @Test
    public void missingFieldsAreEmpty() {
        Dmap.Track t = Dmap.parse(item("mlit", text("minm", "Untitled")));
        assertEquals("", t.artist);
        assertEquals("", t.album);
    }

    @Test
    public void keepsWhatWasReadWhenCutShort() {
        byte[] full = item("mlit", concat(text("minm", "First"), text("asar", "Somebody")));
        byte[] cut = java.util.Arrays.copyOf(full, full.length - 3);
        Dmap.Track t = Dmap.parse(cut);
        assertEquals("First", t.title);
        assertEquals("", t.artist);
    }

    @Test
    public void rejectsOtherData() {
        assertNull(Dmap.parse(null));
        assertNull(Dmap.parse(new byte[] {1, 2, 3}));
        assertNull(Dmap.parse(item("mlcl", text("minm", "x"))));
    }

    @Test
    public void ignoresNegativeLengths() {
        byte[] bad = concat("mlit".getBytes(StandardCharsets.US_ASCII), new byte[] {0, 0, 0, 12},
                "minm".getBytes(StandardCharsets.US_ASCII), new byte[] {(byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff});
        Dmap.Track t = Dmap.parse(bad);
        assertEquals("", t.title);
    }
}
