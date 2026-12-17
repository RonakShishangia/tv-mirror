package local.tvmirror;

import java.util.ArrayList;
import java.util.List;

/** Small H.264 helpers: split an Annex-B access unit into NAL units, and read the picture size from an SPS. */
final class Nals {
    private Nals() {}

    /** Returns [start, end) of each NAL unit's payload (start codes excluded). */
    static List<int[]> find(byte[] b) {
        List<int[]> out = new ArrayList<>();
        int start = -1;
        int i = 0;
        while (i + 2 < b.length) {
            if (b[i] == 0 && b[i + 1] == 0 && b[i + 2] == 1) {
                if (start >= 0) {
                    int end = i;
                    if (end > start && b[end - 1] == 0) end--;   // 4-byte start code
                    out.add(new int[] {start, end});
                }
                i += 3;
                start = i;
            } else {
                i++;
            }
        }
        if (start >= 0 && start < b.length) out.add(new int[] {start, b.length});
        return out;
    }

    /** Width and height (after cropping) from an SPS NAL unit (header byte included), or null. */
    static int[] spsSize(byte[] sps) {
        if (sps == null || sps.length < 4) return null;
        try {
            Bits r = new Bits(unescape(sps, 1));
            int profile = r.u(8);
            r.u(16);   // constraint flags, level
            r.ue();    // seq_parameter_set_id
            int chroma = 1;
            if (profile == 100 || profile == 110 || profile == 122 || profile == 244 || profile == 44
                    || profile == 83 || profile == 86 || profile == 118 || profile == 128 || profile == 138
                    || profile == 139 || profile == 134 || profile == 135) {
                chroma = r.ue();
                if (chroma == 3) r.u(1);
                r.ue();
                r.ue();
                r.u(1);
                if (r.u(1) == 1) {   // scaling matrices
                    for (int i = 0; i < (chroma != 3 ? 8 : 12); i++) {
                        if (r.u(1) == 1) skipScalingList(r, i < 6 ? 16 : 64);
                    }
                }
            }
            r.ue();   // log2_max_frame_num_minus4
            int pocType = r.ue();
            if (pocType == 0) {
                r.ue();
            } else if (pocType == 1) {
                r.u(1);
                r.se();
                r.se();
                int n = r.ue();
                for (int i = 0; i < n; i++) r.se();
            }
            r.ue();   // max_num_ref_frames
            r.u(1);
            int wMbs = r.ue() + 1;
            int hMap = r.ue() + 1;
            int frameMbsOnly = r.u(1);
            if (frameMbsOnly == 0) r.u(1);
            r.u(1);
            int width = wMbs * 16;
            int height = (2 - frameMbsOnly) * hMap * 16;
            if (r.u(1) == 1) {   // frame cropping
                int cl = r.ue(), cr = r.ue(), ct = r.ue(), cb = r.ue();
                int cx = chroma == 0 || chroma == 3 ? 1 : 2;
                int cy = (chroma == 1 ? 2 : 1) * (2 - frameMbsOnly);
                width -= cx * (cl + cr);
                height -= cy * (ct + cb);
            }
            return width > 0 && height > 0 ? new int[] {width, height} : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void skipScalingList(Bits r, int size) {
        int last = 8, next = 8;
        for (int j = 0; j < size; j++) {
            if (next != 0) next = (last + r.se() + 256) % 256;
            last = next == 0 ? last : next;
        }
    }

    /** Removes emulation-prevention bytes (00 00 03 -> 00 00). */
    private static byte[] unescape(byte[] in, int from) {
        byte[] out = new byte[in.length];
        int n = 0, zeros = 0;
        for (int i = from; i < in.length; i++) {
            int v = in[i] & 0xff;
            if (zeros >= 2 && v == 3) {
                zeros = 0;
                continue;
            }
            out[n++] = (byte) v;
            zeros = v == 0 ? zeros + 1 : 0;
        }
        byte[] trimmed = new byte[n];
        System.arraycopy(out, 0, trimmed, 0, n);
        return trimmed;
    }

    private static final class Bits {
        private final byte[] d;
        private int pos;

        Bits(byte[] d) {
            this.d = d;
        }

        int u(int n) {
            int v = 0;
            for (int i = 0; i < n; i++) {
                int bit = (d[pos >> 3] >> (7 - (pos & 7))) & 1;
                pos++;
                v = (v << 1) | bit;
            }
            return v;
        }

        int ue() {
            int zeros = 0;
            while (u(1) == 0) {
                if (++zeros > 31) throw new IllegalStateException("bad exp-Golomb code");
            }
            return zeros == 0 ? 0 : ((1 << zeros) - 1) + u(zeros);
        }

        int se() {
            int k = ue();
            return (k & 1) == 1 ? (k + 1) / 2 : -(k / 2);
        }
    }
}
