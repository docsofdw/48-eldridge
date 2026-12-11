package io.github.docsofdw.eldridgelive;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * A minimal protobuf wire-format reader, enough for GTFS-realtime: varints, length-delimited fields and the two
 * fixed widths, with everything else stepped over. No protobuf library in the APK, and nothing is allocated for
 * fields this add-on does not read. A field that runs past the end of its message throws, so a cut-off download
 * is refused instead of half read.
 */
final class Proto {
    private final byte[] buf;
    private int pos;
    private final int end;
    private int field;
    private int wire;

    Proto(byte[] buf) {
        this(buf, 0, buf.length);
    }

    private Proto(byte[] buf, int start, int end) {
        this.buf = buf;
        this.pos = start;
        this.end = end;
    }

    /** Reads the next tag; false at the end of this message. */
    boolean next() throws IOException {
        if (pos >= end) return false;
        long tag = varint();
        field = (int) (tag >>> 3);
        wire = (int) (tag & 7);
        if (field <= 0) throw new IOException("bad field number");
        return true;
    }

    int field() {
        return field;
    }

    long varint() throws IOException {
        long result = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            if (pos >= end) throw new IOException("truncated varint");
            byte b = buf[pos++];
            result |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return result;
        }
        throw new IOException("varint too long");
    }

    /** The current length-delimited field as a reader of its own. */
    Proto message() throws IOException {
        int len = length();
        Proto inner = new Proto(buf, pos, pos + len);
        pos += len;
        return inner;
    }

    String string() throws IOException {
        int len = length();
        String s = new String(buf, pos, len, StandardCharsets.UTF_8);
        pos += len;
        return s;
    }

    /** Steps over the current field, whatever its wire type. */
    void skip() throws IOException {
        switch (wire) {
            case 0:
                varint();
                break;
            case 1:
                advance(8);
                break;
            case 2:
                advance(length());
                break;
            case 5:
                advance(4);
                break;
            default:
                throw new IOException("unsupported wire type " + wire);
        }
    }

    private int length() throws IOException {
        if (wire != 2) throw new IOException("field " + field + " is not length-delimited");
        long len = varint();
        if (len < 0 || len > end - pos) throw new IOException("truncated field " + field);
        return (int) len;
    }

    private void advance(int n) throws IOException {
        if (n > end - pos) throw new IOException("truncated field " + field);
        pos += n;
    }
}
