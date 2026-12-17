package local.tvmirror;

import java.nio.charset.StandardCharsets;

/**
 * Reads the track details an AirPlay sender sends with music: a DMAP "listing item" (mlit) holding tagged fields,
 * each a 4-letter tag, a 4-byte big-endian length and the value. Only the text fields shown on the TV are kept.
 */
final class Dmap {
    private Dmap() {}

    static final class Track {
        final String title, artist, album;

        Track(String title, String artist, String album) {
            this.title = title;
            this.artist = artist;
            this.album = album;
        }
    }

    /** The track in {@code data}, or null if it isn't a DMAP listing item. Missing fields are empty strings. */
    static Track parse(byte[] data) {
        if (data == null || data.length < 8 || !"mlit".equals(tag(data, 0))) return null;
        int end = Math.min(data.length, 8 + length(data, 4));
        String title = "", artist = "", album = "";
        int i = 8;
        while (i + 8 <= end) {
            String tag = tag(data, i);
            int len = length(data, i + 4);
            int start = i + 8;
            if (len < 0 || start + len > end) break;   // cut short: keep what was read so far
            String value = new String(data, start, len, StandardCharsets.UTF_8).trim();
            switch (tag) {
                case "minm": title = value; break;     // item name
                case "asar": artist = value; break;    // song artist
                case "asal": album = value; break;     // song album
                default: break;
            }
            i = start + len;
        }
        return new Track(title, artist, album);
    }

    private static String tag(byte[] b, int at) {
        return new String(b, at, 4, StandardCharsets.US_ASCII);
    }

    private static int length(byte[] b, int at) {
        return ((b[at] & 0xff) << 24) | ((b[at + 1] & 0xff) << 16) | ((b[at + 2] & 0xff) << 8) | (b[at + 3] & 0xff);
    }
}
